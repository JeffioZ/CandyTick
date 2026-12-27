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
        val fresh = StoreHttp.runCatchingCancellable { queryPackage(app.packageName) }.getOrNull() ?: release
        val url = fresh.downloadUrl.takeIf { it.isNotBlank() }
            ?: LenovoProtocol.downloadUrl(app.packageName)
        return StoreDownloadSpec(
            url = url,
            sizeBytes = fresh.sizeBytes,
            exactSizeBytes = null,
            headers = mapOf("User-Agent" to LenovoProtocol.USER_AGENT),
        )
    }

    private suspend fun queryPackage(packageName: String): StoreReleaseInfo? {
        if (packageName.isBlank()) return null
        val req = Request.Builder()
            .url(LenovoProtocol.detailUrl(packageName))
            .header("User-Agent", LenovoProtocol.USER_AGENT)
            .get()
            .build()
        return StoreHttp.execute(req, httpClient, retryDns = false) { resp ->
            // 联想详情页对未收录包名实测返回空体 500 或 404，直接判定未收录且不触发重试。
            if (resp.code == 404 || resp.code == 500) return@execute null
            if (!resp.isSuccessful) throw SourceException(SourceError.Http(resp.code))
            LenovoProtocol.parseDetailPage(StoreHttp.readTextBounded(resp), packageName)
        }
    }
}
