package io.candy.tick.data.store.taptap

import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.download.ExpectedHash
import io.candy.tick.data.download.HashAlgorithm
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDevice
import io.candy.tick.data.store.StoreDownloadSpec
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreQuerySpeed
import io.candy.tick.data.store.StoreSource
import java.util.UUID
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * TapTap 商店适配器：批量查询游戏与应用更新，下载时现取 APK 直链。
 */
class TapTapStore : StoreSource {
    override val id: String = StoreCatalog.ID_TAPTAP
    override val speed: StoreQuerySpeed = StoreQuerySpeed.FAST_BATCH
    override val batchSize: Int = TapTapProtocol.BATCH_SIZE

    private val uid: String = UUID.randomUUID().toString()
    private val xUa: String = TapTapProtocol.buildXUa(uid)

    override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> {
        if (apps.isEmpty()) return emptyMap()
        val installedByPkg = apps.associateBy { it.packageName }
        val result = LinkedHashMap<String, StoreReleaseInfo>()
        for (chunk in apps.chunked(TapTapProtocol.BATCH_SIZE)) {
            val fields = TapTapProtocol.signForm(
                params = mapOf("identifiers" to chunk.joinToString(",") { it.packageName }),
                xUa = xUa,
            )
            val request = Request.Builder()
                .url(TapTapProtocol.buildUrl(TapTapProtocol.BATCH_UPDATE_PATH, xUa))
                .header("User-Agent", TapTapProtocol.USER_AGENT)
                .post(TapTapProtocol.encodeForm(fields).toRequestBody(FORM_MEDIA))
                .build()
            val batch = StoreHttp.execute(request) { response ->
                if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
                TapTapProtocol.parseBatchUpdateResponse(StoreHttp.readTextBounded(response), installedByPkg)
            }
            result.putAll(batch)
        }
        return result
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        if (release.appId <= 0L) throw SourceException(SourceError.NotFound)
        var firstBusinessError: io.candy.tick.data.store.StoreResponseException? = null
        var info = try {
            fetchApkDetail(release.appId, release.versionCode)
        } catch (e: io.candy.tick.data.store.StoreResponseException) {
            firstBusinessError = e
            null
        }
        if (info == null) {
            // apk_id 可能已更新或过期，补查一次单包 mini-multi-get 刷新 apk_id 后重试
            val probeApp = if (release.versionCode <= app.versionCode) app.copy(versionCode = 0L) else app
            val refreshed = StoreHttp.runCatchingCancellable {
                checkUpdates(listOf(probeApp))[app.packageName]
            }.getOrNull()
            if (refreshed != null && refreshed.versionCode == release.versionCode &&
                refreshed.appId > 0L && refreshed.appId != release.appId
            ) {
                info = fetchApkDetail(refreshed.appId, release.versionCode)
            }
        }
        val resolved = info ?: throw (firstBusinessError ?: SourceException(SourceError.NotFound))
        val md5 = resolved.md5.ifBlank { release.checksum }
        return StoreDownloadSpec(
            url = resolved.url,
            sizeBytes = resolved.sizeBytes.takeIf { it > 0L } ?: release.sizeBytes,
            exactSizeBytes = resolved.sizeBytes.takeIf { it > 0L },
            expectedHash = md5.takeIf { it.isNotBlank() }?.let { ExpectedHash(HashAlgorithm.MD5, it) },
        )
    }

    private suspend fun fetchApkDetail(apkId: Long, expectedVersion: Long): TapTapProtocol.ApkDownloadInfo? {
        val fields = TapTapProtocol.signForm(
            params = mapOf(
                "node" to uid,
                "referer" to "search",
                "end_point" to "d1",
                "auto_download" to "0",
                "sandbox" to "1",
                "abi" to StoreDevice.primaryAbi,
                "id" to apkId.toString(),
                "screen_densities" to deviceDensity(),
            ),
            xUa = xUa,
        )
        val request = Request.Builder()
            .url(TapTapProtocol.buildUrl(TapTapProtocol.APK_DETAIL_PATH, xUa))
            .header("User-Agent", TapTapProtocol.USER_AGENT)
            .post(TapTapProtocol.encodeForm(fields).toRequestBody(FORM_MEDIA))
            .build()
        return StoreHttp.execute(request) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            TapTapProtocol.parseApkDetailResponse(StoreHttp.readTextBounded(response), expectedVersion)
        }
    }

    private fun deviceDensity(): String = when (StoreDevice.densityDpi) {
        in 1..140 -> "ldpi"
        in 141..200 -> "mdpi"
        in 201..280 -> "hdpi"
        in 281..400 -> "xhdpi"
        in 401..560 -> "xxhdpi"
        else -> "xxxhdpi"
    }

    companion object {
        private val FORM_MEDIA = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()
    }
}
