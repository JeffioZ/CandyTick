package io.candy.tick.data.store.lenovo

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
 * 联想应用商店适配器：匿名只读逐包查询（并发 4），未收录返回 404/500 直接跳过，下载入口 302 现取直链。
 */
class LenovoStore(
    private val httpClient: OkHttpClient = StoreHttp.client,
) : StoreSource {
    override val id: String = StoreCatalog.ID_LENOVO
    override val speed: StoreQuerySpeed = StoreQuerySpeed.SLOW_PER_APP

    private val noRedirectClient: OkHttpClient by lazy {
        StoreHttp.noRedirectClient(httpClient)
    }

    override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> = buildMap {
        for (local in apps) {
            val release = queryPackage(local.packageName) ?: continue
            if (release.versionCode > local.versionCode) {
                put(local.packageName, release)
            }
        }
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        val fresh = StoreHttp.runCatchingCancellable { queryPackage(app.packageName) }.getOrNull()
        if (fresh != null && fresh.versionCode != release.versionCode) {
            throw SourceException(SourceError.NotFound)
        }
        val effective = fresh ?: release
        val entryUrl = effective.downloadUrl.takeIf { it.isNotBlank() }
            ?: LenovoProtocol.downloadUrl(app.packageName)
        val finalUrl = resolveRedirectHttps(entryUrl)
        return StoreDownloadSpec(
            url = finalUrl,
            sizeBytes = effective.sizeBytes,
            exactSizeBytes = null,
            headers = mapOf("User-Agent" to LenovoProtocol.USER_AGENT),
        )
    }

    /** 探测联想下载入口的 302 跳转并升级为 HTTPS，兼容根 OkHttpClient 禁用的 HTTPS->HTTP 降级拦截。 */
    private suspend fun resolveRedirectHttps(entryUrl: String): String {
        val req = Request.Builder()
            .url(entryUrl)
            .header("User-Agent", LenovoProtocol.USER_AGENT)
            .get()
            .build()
        return try {
            StoreHttp.execute(req, noRedirectClient, retryDns = false) { resp ->
                if (resp.code == 404 || resp.code == 500) {
                    throw SourceException(SourceError.NotFound)
                }
                if (resp.isRedirect) {
                    val location = resp.header("Location")?.trim().orEmpty()
                    val resolved = location.takeIf { it.isNotEmpty() }?.let { req.url.resolve(it)?.toString() }
                    if (!resolved.isNullOrBlank()) {
                        val upgraded = StoreHttp.upgradeToHttps(resolved)
                        if (upgraded.isNotBlank()) return@execute upgraded
                    }
                }
                entryUrl
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SourceException) {
            if (e.error == SourceError.NotFound) throw e
            entryUrl
        } catch (_: Exception) {
            entryUrl
        }
    }

    private suspend fun queryPackage(packageName: String): StoreReleaseInfo? {
        if (packageName.isBlank()) return null
        val req = Request.Builder()
            .url(LenovoProtocol.detailUrl(packageName))
            .header("User-Agent", LenovoProtocol.USER_AGENT)
            .get()
            .build()
        return StoreHttp.execute(req, httpClient, maxRetries = 2, retryDns = false) { resp ->
            // 联想详情页对未收录包名实测返回空体 500 或 404，直接判定未收录且不触发重试。
            if (resp.code == 404 || resp.code == 500) return@execute null
            if (!resp.isSuccessful) throw SourceException(SourceError.Http(resp.code))
            if (resp.priorResponse != null && !resp.request.url.encodedPath.contains("/redsea/", ignoreCase = true)) {
                return@execute null
            }
            LenovoProtocol.parseDetailPage(StoreHttp.readTextBounded(resp), packageName)
        }
    }
}
