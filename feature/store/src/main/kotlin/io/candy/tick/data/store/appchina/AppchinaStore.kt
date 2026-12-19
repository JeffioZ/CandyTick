package io.candy.tick.data.store.appchina

import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadSpec
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreQuerySpeed
import io.candy.tick.data.store.StoreSource
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 应用汇适配器：逐包查询（并发 4），下载前解析详情页最新直链并将网关 302 明文跳转升级为 HTTPS。
 */
class AppchinaStore(
    private val httpClient: OkHttpClient = StoreHttp.client,
) : StoreSource {
    override val id: String = StoreCatalog.ID_APPCHINA
    override val speed: StoreQuerySpeed = StoreQuerySpeed.SLOW_PER_APP

    private val noRedirectClient: OkHttpClient = httpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> = buildMap {
        for (local in apps) {
            val release = queryPackage(local.packageName) ?: continue
            if (release.versionCode > local.versionCode) {
                val enriched = fetchDetailPage(local.packageName, release)
                put(local.packageName, enriched)
            }
        }
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        val fresh = fetchDetailPage(app.packageName, release)
        val rawUrl = fresh.downloadUrl.takeIf { it.isNotBlank() } ?: throw SourceException(SourceError.NotFound)
        val upgradedUrl = resolveGatewayRedirect(rawUrl)
        val headers = if (upgradedUrl != null) {
            mapOf("User-Agent" to AppchinaProtocol.USER_AGENT)
        } else {
            mapOf(
                "User-Agent" to AppchinaProtocol.USER_AGENT,
                "Referer" to AppchinaProtocol.WEB_BASE + "/",
            )
        }
        return StoreDownloadSpec(
            url = upgradedUrl ?: rawUrl,
            sizeBytes = fresh.sizeBytes,
            exactSizeBytes = null,
            headers = headers,
        )
    }

    /** 应用汇对 HEAD 只返回文件大小，仅 GET 才返回带签名的 302 跳转地址。 */
    private suspend fun resolveGatewayRedirect(rawUrl: String): String? {
        if (!AppchinaProtocol.isDownloadGateway(rawUrl)) return null
        val req = Request.Builder()
            .url(rawUrl)
            .header("User-Agent", AppchinaProtocol.USER_AGENT)
            .header("Referer", AppchinaProtocol.WEB_BASE + "/")
            .get()
            .build()
        return StoreHttp.runCatchingCancellable {
            StoreHttp.execute(req, noRedirectClient, retryDns = false) { resp ->
                if (resp.code != 302) return@execute null
                AppchinaProtocol.upgradeGatewayRedirect(rawUrl, resp.header("Location"))
            }
        }.getOrNull()
    }

    private suspend fun fetchDetailPage(packageName: String, fallback: StoreReleaseInfo): StoreReleaseInfo {
        val req = Request.Builder()
            .url(AppchinaProtocol.detailUrl(packageName))
            .header("User-Agent", AppchinaProtocol.USER_AGENT)
            .header("Referer", AppchinaProtocol.WEB_BASE + "/")
            .get()
            .build()
        return StoreHttp.runCatchingCancellable {
            StoreHttp.execute(req, httpClient, retryDns = false) { resp ->
                if (!resp.isSuccessful) throw SourceException(SourceError.Http(resp.code))
                AppchinaProtocol.parseDetailPage(StoreHttp.readTextBounded(resp), fallback)
            }
        }.getOrDefault(fallback)
    }

    private suspend fun queryPackage(packageName: String): StoreReleaseInfo? {
        val req = Request.Builder()
            .url(AppchinaProtocol.searchUrl(packageName))
            .header("User-Agent", AppchinaProtocol.USER_AGENT)
            .header("Referer", AppchinaProtocol.WEB_BASE + "/")
            .header("Accept", "application/json")
            .get()
            .build()
        return StoreHttp.execute(req, httpClient, retryDns = false) { resp ->
            if (resp.code == 404) return@execute null
            if (!resp.isSuccessful) throw SourceException(SourceError.Http(resp.code))
            AppchinaProtocol.parseSearchMatch(StoreHttp.readTextBounded(resp), packageName)
        }
    }
}
