package io.candy.tick.data.store.huawei

import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.download.ExpectedHash
import io.candy.tick.data.download.HashAlgorithm
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadSpec
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreQuerySpeed
import io.candy.tick.data.store.StoreSource
import io.candy.tick.util.runQuietly
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 华为应用市场适配器：先通过 client.front2 握手拿会话签名（本地持久化缓存 24h），再批量走 client.diffUpgrade2。
 */
class HuaweiStore(
    private val stateDir: File? = null,
    private val httpClient: OkHttpClient = StoreHttp.client,
    internal var clockMillis: () -> Long = System::currentTimeMillis,
) : StoreSource {
    override val id: String = StoreCatalog.ID_HUAWEI
    override val speed: StoreQuerySpeed = StoreQuerySpeed.FAST_BATCH
    override val batchSize: Int = HuaweiProtocol.BATCH_SIZE

    private val signMutex = Mutex()
    @Volatile
    private var deviceId: String = ""
    @Volatile
    private var cachedSign: String = ""
    @Volatile
    private var cachedSignAtMs: Long = 0L
    private val cachedUrls = ConcurrentHashMap<String, Pair<Long, String>>()

    override fun clearMemoryCache() {
        cachedUrls.clear()
    }

    override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> {
        if (apps.isEmpty()) return emptyMap()
        val installedByPkg = apps.associateBy { it.packageName }
        val result = LinkedHashMap<String, StoreReleaseInfo>()
        for (chunk in apps.chunked(HuaweiProtocol.BATCH_SIZE)) {
            val entries = queryDiffUpgrade(chunk, installedByPkg)
            for ((pkg, entry) in entries) {
                if (entry.downloadUrl.isNotBlank()) cachedUrls[pkg] = entry.release.versionCode to entry.downloadUrl
                result[pkg] = entry.release
            }
        }
        return result
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        // 现查一次单应用以拿到未过期的直链，失败时回退到检查阶段缓存的直链
        val fresh = StoreHttp.runCatchingCancellable {
            queryDiffUpgrade(listOf(app), mapOf(app.packageName to app))[app.packageName]
        }.getOrNull()
        if (fresh != null && fresh.release.versionCode != release.versionCode) throw SourceException(SourceError.NotFound)
        val url = fresh?.downloadUrl?.takeIf { it.isNotBlank() }
            ?: cachedUrls[app.packageName]?.takeIf { it.first == release.versionCode }?.second
            ?: throw SourceException(SourceError.NotFound)
        val sha256 = fresh?.release?.checksum?.ifBlank { release.checksum } ?: release.checksum
        val size = fresh?.release?.sizeBytes?.takeIf { it > 0L } ?: release.sizeBytes
        return StoreDownloadSpec(
            url = url,
            sizeBytes = size,
            exactSizeBytes = (fresh?.release ?: release).exactSizeBytes,
            expectedHash = sha256.takeIf { it.isNotBlank() }?.let { ExpectedHash(HashAlgorithm.SHA256, it) },
        )
    }

    private suspend fun queryDiffUpgrade(
        apps: List<LocalInstalledApp>,
        installedByPkg: Map<String, LocalInstalledApp>,
    ): Map<String, HuaweiProtocol.UpdateEntry> {
        val sign = ensureSessionSign(failedSign = null)
        val firstBody = try {
            postGzip(HuaweiProtocol.buildDiffUpgradeFields(apps, deviceId, sign))
        } catch (e: SourceException) {
            val http = e.error as? SourceError.Http
            if (http != null && (http.code == 401 || http.code == 403)) {
                val refreshed = ensureSessionSign(failedSign = sign)
                val retryBody = postGzip(HuaweiProtocol.buildDiffUpgradeFields(apps, deviceId, refreshed))
                return HuaweiProtocol.parseDiffUpgradeResponse(retryBody, installedByPkg)
            }
            throw e
        }
        if (HuaweiProtocol.isSessionExpired(firstBody)) {
            val refreshed = ensureSessionSign(failedSign = sign)
            val retryBody = postGzip(HuaweiProtocol.buildDiffUpgradeFields(apps, deviceId, refreshed))
            return HuaweiProtocol.parseDiffUpgradeResponse(retryBody, installedByPkg)
        }
        return HuaweiProtocol.parseDiffUpgradeResponse(firstBody, installedByPkg)
    }

    private suspend fun ensureSessionSign(failedSign: String?): String = signMutex.withLock {
        val now = clockMillis()
        if (failedSign == null) {
            if (cachedSign.isBlank()) loadPersistedSession()
            if (cachedSign.isNotBlank() && deviceId.isNotBlank() && now - cachedSignAtMs in 0L until SESSION_TTL_MS) {
                return cachedSign
            }
        } else if (cachedSign.isNotBlank() && cachedSign != failedSign && now - cachedSignAtMs in 0L until SESSION_TTL_MS) {
            // Another coroutine already refreshed the session sign while we waited on signMutex.
            return cachedSign
        }
        val activeDeviceId = deviceId.ifBlank {
            HuaweiProtocol.deriveDeviceId(UUID.randomUUID().toString()).also { deviceId = it }
        }
        val body = postGzip(HuaweiProtocol.buildFrontFields(activeDeviceId, now))
        val sign = HuaweiProtocol.parseSessionSign(body)
            ?: throw SourceException(SourceError.NotFound)
        cachedSign = sign
        cachedSignAtMs = now
        savePersistedSession(activeDeviceId, sign, now)
        return sign
    }

    private fun loadPersistedSession() {
        val file = stateDir?.let { File(it, FILE_SESSION) } ?: return
        if (!file.isFile) return
        val lines = runCatching { file.readLines() }.getOrNull() ?: return
        if (lines.size < 3) return
        val savedDevice = lines[0].trim().lowercase(Locale.ROOT)
        val savedSign = lines[1].trim()
        val savedAt = lines[2].trim().toLongOrNull() ?: return
        if (savedDevice.length == 64 && savedSign.isNotBlank()) {
            deviceId = savedDevice
            cachedSign = savedSign
            cachedSignAtMs = savedAt
        }
    }

    private fun savePersistedSession(id: String, sign: String, ts: Long) {
        val dir = stateDir ?: return
        runQuietly {
            dir.mkdirs()
            val target = File(dir, FILE_SESSION)
            val tmp = File.createTempFile("$FILE_SESSION.", ".tmp", dir)
            try {
                tmp.writeText("$id\n$sign\n$ts")
                try {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    private suspend fun postGzip(fields: Map<String, String>): String {
        val payload = HuaweiProtocol.gzipEncodeForm(fields)
        val request = Request.Builder()
            .url(HuaweiProtocol.GATEWAY_URL)
            .header("Content-Encoding", "gzip")
            .header("Accept", "application/json")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", HuaweiProtocol.USER_AGENT)
            .header("X-Traffic-Retry", "0")
            .post(payload.toRequestBody(GZIP_MEDIA))
            .build()
        return StoreHttp.execute(request, httpClient) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            val raw = StoreHttp.readBytesBounded(response)
            // 华为接口即使收到 Accept-Encoding: identity 仍可能直接返回 GZIP 压缩体，需按魔数自动解压
            val decoded = if (raw.size >= 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) {
                StoreHttp.gunzipBounded(raw)
            } else {
                raw
            }
            decoded.toString(Charsets.UTF_8)
        }
    }

    companion object {
        private val GZIP_MEDIA = "application/x-gzip".toMediaType()
        private const val FILE_SESSION = "session-cache"
        internal const val SESSION_TTL_MS = 24L * 60L * 60L * 1_000L
    }
}
