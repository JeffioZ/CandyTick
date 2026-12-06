package io.candy.tick.data.store.xiaomi

import io.candy.tick.util.runQuietly
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.errorCode
import io.candy.tick.data.model.StoreAppUpdate
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadSpec
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreQueryResult
import io.candy.tick.data.store.StoreQuerySpeed
import io.candy.tick.data.store.StoreSource
import io.candy.tick.data.store.storeCheckErrorCode
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 小米应用商店适配器。持久化设备级 instanceId 稳定灰度分桶；批量响应遗漏既有系统更新包时定向复核。
 */
class XiaomiStore(
    private val stateDir: File? = null,
    private val httpClient: OkHttpClient = StoreHttp.client,
    private val previousUpdates: () -> Map<String, StoreAppUpdate>,
) : StoreSource {
    override val id: String = StoreCatalog.ID_XIAOMI
    override val speed: StoreQuerySpeed = StoreQuerySpeed.FAST_BATCH

    private val instanceId: String by lazy { loadOrCreateInstanceId() }
    private val dctxMutex = Mutex()
    @Volatile
    private var dctx: String = ""

    override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> =
        checkBatch(apps).updates

    override suspend fun checkBatch(apps: List<LocalInstalledApp>): StoreQueryResult {
        if (apps.isEmpty()) return StoreQueryResult(emptyMap())
        ensureDctx()
        val first = requestUpdates(apps)
        if (apps.size == 1) return StoreQueryResult(first.updates)

        val previous = previousUpdates()
        val missing = apps.filter { app ->
            val old = previous[app.packageName]
            app.isSystemApp && app.packageName !in first.recognizedPackages &&
                old != null && old.installedVersionCode == app.versionCode &&
                old.candidates.any { it.storeId == id && it.versionCode > app.versionCode }
        }
        if (missing.isEmpty()) return StoreQueryResult(first.updates)

        val realAnchor = apps.firstOrNull { it.packageName == XiaomiProtocol.MIUI_ANCHOR_PKG }
        val reason = try {
            // The two initial HTTP calls have 30s limits. Leave room in the 90s full-check budget.
            val confirmed = withTimeoutOrNull(12_000L) { requestUpdates(missing, realAnchor) }
            if (confirmed != null) return StoreQueryResult(first.updates + confirmed.updates)
            SourceError.Timeout.errorCode
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.storeCheckErrorCode()
        }
        return StoreQueryResult(first.updates, missing.mapTo(mutableSetOf()) { it.packageName }, error = reason)
    }

    private suspend fun requestUpdates(
        apps: List<LocalInstalledApp>,
        installedAnchor: LocalInstalledApp? = null,
    ): XiaomiProtocol.UpdateResult {
        val fields = XiaomiProtocol.buildUpdateFields(apps, instanceId, dctx, installedAnchor = installedAnchor)
        XiaomiProtocol.signFormForUrl(XiaomiProtocol.UPDATE_URL, fields)
        val body = XiaomiProtocol.encodeForm(fields).toRequestBody(FORM_MEDIA)
        val request = Request.Builder()
            .url(XiaomiProtocol.UPDATE_URL)
            .header("User-Agent", XiaomiProtocol.userAgent())
            .post(body)
            .build()
        return StoreHttp.execute(request, httpClient = httpClient) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            XiaomiProtocol.parseUpdateResult(StoreHttp.readTextBounded(response), apps.associateBy { it.packageName })
        }
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        if (release.appId <= 0L) throw SourceException(SourceError.NotFound, detailCode = "MI:NO_APP_ID")
        ensureDctx()
        val currentDctx = dctx
        val primary = try {
            fetchDownloadSpec(
                metaUrl = XiaomiProtocol.buildDownloadMetaUrl(app, release, instanceId, dctx = currentDctx),
                expectedVersion = release.versionCode,
                ref = "upgrade",
            )
        } catch (e: SourceException) {
            if (e.error == SourceError.NotFound || e.error == SourceError.Http(404)) {
                XiaomiProtocol.DownloadSpecResult.Failed("HTTP_404")
            } else {
                throw e
            }
        }
        if (primary is XiaomiProtocol.DownloadSpecResult.Ok) {
            return primary.spec.withFallbackSize(release.sizeBytes)
        }
        // 小米系统应用或部分升级接口走 upgrade 场景常返回空 apks[] 或 404，回退到 detail 场景再取完整包体
        val detail = fetchDownloadSpec(
            metaUrl = XiaomiProtocol.buildDetailDownloadMetaUrl(app, release, instanceId, dctx = currentDctx),
            expectedVersion = release.versionCode,
            ref = "detail",
        )
        return when (detail) {
            is XiaomiProtocol.DownloadSpecResult.Ok -> detail.spec.withFallbackSize(release.sizeBytes)
            is XiaomiProtocol.DownloadSpecResult.Failed -> throw SourceException(SourceError.NotFound, detailCode = "MI:${detail.reason}")
        }
    }

    private fun StoreDownloadSpec.withFallbackSize(releaseSize: Long): StoreDownloadSpec =
        if (sizeBytes > 0L || extraParts.isNotEmpty()) this else copy(sizeBytes = releaseSize)

    private suspend fun ensureDctx() {
        if (dctx.isNotBlank()) return
        dctxMutex.withLock {
            if (dctx.isNotBlank()) return@withLock
            StoreHttp.runCatchingCancellable {
                val params = LinkedHashMap(XiaomiProtocol.commonParams(instanceId)).apply {
                    put("xmsfVersion", "70005022")
                }
                val url = XiaomiProtocol.signUrl("${XiaomiProtocol.MARKET_BASE}/expId?${XiaomiProtocol.encodeForm(params)}")
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", XiaomiProtocol.userAgent())
                    .get()
                    .build()
                StoreHttp.execute(request, httpClient = httpClient) { response ->
                    if (!response.isSuccessful) return@execute
                    val text = StoreHttp.readTextBounded(response)
                    val match = Regex(""""dctx"\s*:\s*"([^"]+)"""").find(text)
                    match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { dctx = it }
                }
            }
        }
    }

    private suspend fun fetchDownloadSpec(
        metaUrl: String,
        expectedVersion: Long,
        ref: String,
    ): XiaomiProtocol.DownloadSpecResult {
        val ua = XiaomiProtocol.userAgent()
        val request = Request.Builder()
            .url(metaUrl)
            .header("User-Agent", ua)
            .get()
            .build()
        val headers = mapOf(
            "User-Agent" to ua,
            "ref" to ref,
        )
        return StoreHttp.execute(request, httpClient = httpClient) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            XiaomiProtocol.parseDownloadSpecResult(StoreHttp.readTextBounded(response), headers = headers, expectedVersion = expectedVersion)
        }
    }

    private fun loadOrCreateInstanceId(): String {
        val file = stateDir?.let { File(it, FILE_INSTANCE_ID) }
        val existing = if (file != null && file.isFile) {
            runCatching { file.readText().trim() }.getOrNull()
        } else {
            null
        }?.takeIf { INSTANCE_ID_REGEX.matches(it) }
        if (existing != null) return existing
        val generated = ByteArray(16).also(Random.Default::nextBytes).joinToString("") { "%02x".format(it) }
        if (file != null) {
            runQuietly {
                file.parentFile?.mkdirs()
                file.writeText(generated)
            }
        }
        return generated
    }

    companion object {
        private val INSTANCE_ID_REGEX = Regex("^[0-9a-f]{32}$")
        private const val FILE_INSTANCE_ID = "instance-id"
        private val FORM_MEDIA = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()
    }
}
