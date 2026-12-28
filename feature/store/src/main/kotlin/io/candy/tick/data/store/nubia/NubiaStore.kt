package io.candy.tick.data.store.nubia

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
 * 努比亚应用中心适配器：匿名只读逐包查询（并发 4），下载前重新按包名取新鲜直链与 MD5。
 */
class NubiaStore(
    private val httpClient: OkHttpClient = StoreHttp.client,
) : StoreSource {
    override val id: String = StoreCatalog.ID_NUBIA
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
        val fresh = StoreHttp.runCatchingCancellable { queryPackage(app.packageName) }.getOrNull()
        if (fresh != null && fresh.versionCode != release.versionCode) {
            throw SourceException(SourceError.NotFound)
        }
        val effective = fresh ?: release
        val url = effective.downloadUrl.takeIf { it.isNotBlank() } ?: throw SourceException(SourceError.NotFound)
        return StoreDownloadSpec(
            url = url,
            sizeBytes = effective.sizeBytes,
            expectedHash = NubiaProtocol.expectedMd5(effective.checksum),
            headers = mapOf("User-Agent" to NubiaProtocol.USER_AGENT),
            exactSizeBytes = effective.exactSizeBytes,
        )
    }

    private suspend fun queryPackage(packageName: String): StoreReleaseInfo? {
        if (packageName.isBlank()) return null
        val req = Request.Builder()
            .url(NubiaProtocol.PACKAGE_INFO_URL)
            .header("User-Agent", NubiaProtocol.USER_AGENT)
            .post(NubiaProtocol.buildPackageForm(packageName))
            .build()
        return StoreHttp.execute(req, httpClient, retryDns = false) { resp ->
            if (resp.code == 404) return@execute null
            if (!resp.isSuccessful) throw SourceException(SourceError.Http(resp.code))
            NubiaProtocol.parsePackageResponse(StoreHttp.readTextBounded(resp), packageName)
        }
    }
}
