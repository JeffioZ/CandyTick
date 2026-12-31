package io.candy.tick.data.store.samsung

import io.candy.tick.util.runQuietly
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadSpec
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreQuerySpeed
import io.candy.tick.data.store.StoreResponseException
import io.candy.tick.data.store.StoreSource
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * 三星应用商店适配器：支持国区节点发现（countrySearchEx / 2300）、批量 XML 检查更新，下载时通过 downloadEx2 现取直链。
 */
class SamsungStore(
    private val stateDir: File? = null,
    httpClient: OkHttpClient = StoreHttp.client,
    private val retryDelaysMs: LongArray = StoreHttp.DEFAULT_RETRY_DELAYS_MS,
) : StoreSource {
    override val id: String = StoreCatalog.ID_SAMSUNG
    override val speed: StoreQuerySpeed = StoreQuerySpeed.FAST_BATCH
    override val batchSize: Int = SamsungProtocol.BATCH_SIZE

    private val cookieInterceptor = SamsungSessionCookieInterceptor()
    private val samsungClient: OkHttpClient = httpClient.newBuilder().apply {
        interceptors().add(0, cookieInterceptor)
    }.build()
    private val installId: String by lazy { loadOrCreateInstallId() }
    private data class CachedMeta(
        val productId: String,
        val linkProduct: Boolean,
        val tencentLastInterface: String,
    )

    private val cachedMeta = ConcurrentHashMap<String, CachedMeta>()

    override fun clearMemoryCache() {
        cachedMeta.clear()
        cookieInterceptor.clearAll()
    }
    private val endpointMutex = Mutex()
    @Volatile
    private var cachedEndpoint: String? = null

    override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> {
        if (apps.isEmpty()) return emptyMap()
        val installedByPkg = apps.associateBy { it.packageName }
        val result = LinkedHashMap<String, StoreReleaseInfo>()
        val endpoint = resolveEndpoint()
        for (chunk in apps.chunked(SamsungProtocol.BATCH_SIZE)) {
            val xml = SamsungProtocol.buildUpdateXml(chunk, installId)
            val request = Request.Builder()
                .url(SamsungProtocol.endpointUrl(SamsungProtocol.REQ_UPDATE_LIST, endpoint))
                .header("Accept", "image/webp")
                .post(xml.toRequestBody(TEXT_MEDIA))
                .build()
            val batch = executeEndpoint(endpoint, request) { response ->
                if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
                SamsungProtocol.parseUpdateResponse(StoreHttp.readTextBounded(response), installedByPkg)
            }
            for ((pkg, entry) in batch) {
                if (entry.productId.isNotBlank() || entry.linkProduct) {
                    cachedMeta[pkg] = CachedMeta(entry.productId, entry.linkProduct, entry.tencentLastInterface)
                }
                result[pkg] = entry.release
            }
        }
        return result
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        val meta = cachedMeta[app.packageName]
        val productId = meta?.productId?.takeIf { it.isNotBlank() }
            ?: release.appId.takeIf { it > 0L }?.toString()?.padStart(12, '0')
            ?: ""
        val endpoint = resolveEndpoint()
        if (meta?.linkProduct == true) {
            val tencent = fetchTencentDownload(endpoint, app, productId, release.versionCode, meta.tencentLastInterface)
                ?: throw SourceException(SourceError.NotFound)
            return StoreDownloadSpec(
                url = tencent.url,
                sizeBytes = tencent.sizeBytes.takeIf { it > 0L } ?: release.sizeBytes,
                exactSizeBytes = tencent.exactSizeBytes,
            )
        }
        val fromOdc = if (productId.isNotBlank()) {
            val versioned = try {
                fetchDownload(endpoint, SamsungProtocol.REQ_DOWNLOAD, SamsungProtocol.buildDownloadXml(app, productId, installId), release.versionCode)
            } catch (_: StoreResponseException) {
                // ODC 可能因预装/授权/版本状态拒绝有状态 2311，统一尝试无状态完整包下载
                null
            }
            versioned
                ?: try {
                    fetchDownload(
                        endpoint,
                        SamsungProtocol.REQ_DOWNLOAD,
                        SamsungProtocol.buildDownloadXml(app, productId, installId, includeInstalledVersion = false),
                        release.versionCode,
                    )
                } catch (_: StoreResponseException) {
                    null
                }
                ?: try {
                    fetchDownload(
                        endpoint,
                        SamsungProtocol.REQ_DOWNLOAD_RESTORE,
                        SamsungProtocol.buildRestoreDownloadXml(app, productId, installId),
                        release.versionCode,
                    )
                } catch (_: StoreResponseException) {
                    null
                }
        } else null
        val resolved = fromOdc
            ?: try {
                fetchTencentDownloadInfo(endpoint, app.packageName, meta?.tencentLastInterface.orEmpty(), release.versionCode)
            } catch (_: StoreResponseException) {
                null
            }
            ?: throw SourceException(SourceError.NotFound)
        return StoreDownloadSpec(
            url = resolved.url,
            sizeBytes = resolved.sizeBytes.takeIf { it > 0L } ?: release.sizeBytes,
            exactSizeBytes = resolved.exactSizeBytes,
        )
    }

    private suspend fun fetchTencentDownload(
        endpoint: String,
        app: LocalInstalledApp,
        productId: String,
        expectedVersion: Long,
        lastInterface: String,
    ): SamsungProtocol.DownloadResult? {
        val info = fetchTencentDownloadInfo(endpoint, app.packageName, lastInterface, expectedVersion) ?: return null
        if (productId.isNotBlank()) {
            StoreHttp.runCatchingCancellable {
                val orderXml = SamsungProtocol.buildTencentOrderXml(app, productId, expectedVersion, installId)
                val orderReq = Request.Builder()
                    .url(SamsungProtocol.endpointUrl(SamsungProtocol.REQ_TENCENT_CREATE_ORDER, endpoint))
                    .header("Accept", "image/webp")
                    .post(orderXml.toRequestBody(TEXT_MEDIA))
                    .build()
                executeEndpoint(endpoint, orderReq, maxRetries = 0) { response ->
                    if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
                    StoreHttp.readTextBounded(response)
                }
            }
        }
        return info
    }

    private suspend fun fetchTencentDownloadInfo(
        endpoint: String,
        packageName: String,
        lastInterface: String,
        expectedVersion: Long,
    ): SamsungProtocol.DownloadResult? {
        val xml = SamsungProtocol.buildTencentDownloadInfoXml(packageName, installId, lastInterface)
        val request = Request.Builder()
            .url(SamsungProtocol.endpointUrl(SamsungProtocol.REQ_TENCENT_DOWNLOAD_INFO, endpoint))
            .header("Accept", "image/webp")
            .post(xml.toRequestBody(TEXT_MEDIA))
            .build()
        return executeEndpoint(endpoint, request) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            SamsungProtocol.parseDownloadResponse(StoreHttp.readTextBounded(response), expectedVersion)
        }
    }

    private suspend fun fetchDownload(
        endpoint: String,
        reqId: String,
        xml: String,
        expectedVersion: Long,
    ): SamsungProtocol.DownloadResult? {
        val request = Request.Builder()
            .url(SamsungProtocol.endpointUrl(reqId, endpoint))
            .header("Accept", "image/webp")
            .post(xml.toRequestBody(TEXT_MEDIA))
            .build()
        return executeEndpoint(endpoint, request) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            SamsungProtocol.parseDownloadResponse(StoreHttp.readTextBounded(response), expectedVersion)
        }
    }

    private suspend fun <T> executeEndpoint(
        endpoint: String,
        request: Request,
        maxRetries: Int = StoreHttp.DEFAULT_MAX_RETRIES,
        read: (Response) -> T,
    ): T = try {
        StoreHttp.execute(
            request = request,
            httpClient = samsungClient,
            maxRetries = maxRetries,
            retryDelaysMs = retryDelaysMs,
            read = read,
        )
        } catch (e: SourceException) {
            val err = e.error
            val shouldInvalidate = err == SourceError.NetworkUnreachable ||
                err == SourceError.Timeout ||
                (err is SourceError.Http && err.code in 500..599)
            if (shouldInvalidate) {
                invalidateEndpoint(endpoint)
                cookieInterceptor.clearHost(request.url.host)
            }
            throw e
        }

    private suspend fun resolveEndpoint(): String {
        cachedEndpoint?.let { return it }
        return endpointMutex.withLock {
            cachedEndpoint?.let { return@withLock it }
            readSavedEndpoint()?.let { saved ->
                cachedEndpoint = saved
                return@withLock saved
            }
            val discovered = StoreHttp.runCatchingCancellable {
                val xml = SamsungProtocol.buildCountrySearchXml(installId)
                val request = Request.Builder()
                    .url(SamsungProtocol.endpointUrl(SamsungProtocol.REQ_COUNTRY_SEARCH))
                    .header("Accept", "image/webp")
                    .post(xml.toRequestBody(TEXT_MEDIA))
                    .build()
                StoreHttp.execute(
                    request = request,
                    httpClient = samsungClient,
                    retryDelaysMs = retryDelaysMs,
                ) { response ->
                    if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
                    SamsungProtocol.parseCountrySearchResponse(StoreHttp.readTextBounded(response))
                }
            }.getOrNull()
            if (discovered != null) {
                saveEndpoint(discovered)
                cachedEndpoint = discovered
                return@withLock discovered
            }
            SamsungProtocol.ENDPOINT_BASE.also { cachedEndpoint = it }
        }
    }

    private suspend fun invalidateEndpoint(failedEndpoint: String) = endpointMutex.withLock {
        if (cachedEndpoint == failedEndpoint) {
            cachedEndpoint = null
            stateDir?.let { dir -> runQuietly { File(dir, FILE_COUNTRY_URL).delete() } }
        }
    }

    private fun loadOrCreateInstallId(): String {
        val file = stateDir?.let { File(it, FILE_INSTALL_ID) }
        val existing = file?.takeIf { it.isFile }?.let {
            runCatching { it.readText().trim().lowercase(Locale.ROOT) }.getOrNull()
        }?.takeIf { INSTALL_ID_REGEX.matches(it) }
        if (existing != null) return existing
        val generated = io.candy.tick.util.HexEncoding.encodeLower(ByteArray(16).also(Random.Default::nextBytes))
        if (file != null) {
            writeTextAtomically(file, generated)
        }
        return generated
    }

    private fun readSavedEndpoint(): String? {
        val file = stateDir?.let { File(it, FILE_COUNTRY_URL) } ?: return null
        if (!file.isFile) return null
        val saved = runCatching { file.readText().trim() }.getOrNull().orEmpty()
        return saved.takeIf(SamsungProtocol::isValidEndpointUrl)
    }

    private fun saveEndpoint(url: String) {
        val dir = stateDir ?: return
        writeTextAtomically(File(dir, FILE_COUNTRY_URL), url)
    }

    private fun writeTextAtomically(target: File, text: String) {
        runQuietly { io.candy.tick.core.data.AtomicFiles.writeTextAtomically(target, text) }
    }

    /** 仅在内存中按主机名维护会话 Cookie，避免依赖已被裁掉的 PublicSuffixDatabase。 */
    private class SamsungSessionCookieInterceptor : Interceptor {
        private data class StoredCookie(val value: String, val expiresAtMs: Long?)
        private val cookiesByHost = ConcurrentHashMap<String, ConcurrentHashMap<String, StoredCookie>>()

        fun clearHost(host: String) {
            cookiesByHost.remove(host.lowercase(Locale.ROOT))
        }

        fun clearAll() {
            cookiesByHost.clear()
        }

        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            val reqHost = original.url.host.lowercase(Locale.ROOT)
            val hostCookies = cookiesByHost[reqHost]
            val outgoing = if (original.header("Cookie") == null && !hostCookies.isNullOrEmpty()) {
                val nowMs = System.currentTimeMillis()
                val cookieHeader = buildString {
                    val iter = hostCookies.entries.iterator()
                    while (iter.hasNext()) {
                        val entry = iter.next()
                        val exp = entry.value.expiresAtMs
                        if (exp != null && exp <= nowMs) {
                            hostCookies.remove(entry.key, entry.value)
                            continue
                        }
                        if (isNotEmpty()) append("; ")
                        append(entry.key).append('=').append(entry.value.value)
                    }
                }
                if (cookieHeader.isNotEmpty()) original.newBuilder().header("Cookie", cookieHeader).build() else original
            } else {
                original
            }
            val response = chain.proceed(outgoing)
            val setCookies = response.headers("Set-Cookie")
            if (setCookies.isNotEmpty()) {
                val respHost = response.request.url.host.lowercase(Locale.ROOT)
                val store = cookiesByHost.computeIfAbsent(respHost) { ConcurrentHashMap() }
                for (raw in setCookies) {
                    applySetCookie(store, raw)
                }
            }
            return response
        }

        private fun applySetCookie(store: ConcurrentHashMap<String, StoredCookie>, raw: String) {
            val parts = raw.split(';')
            val pair = parts.firstOrNull()?.trim().orEmpty()
            val eq = pair.indexOf('=')
            if (eq <= 0) return
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()
            if (!isValidCookieName(name)) return
            val nowMs = System.currentTimeMillis()
            var expiresAtMs: Long? = null
            var hasMaxAge = false
            var expired = false
            for (i in 1 until parts.size) {
                val trimmed = parts[i].trim()
                when {
                    trimmed.startsWith("max-age=", ignoreCase = true) -> {
                        val seconds = trimmed.substringAfter('=').trim().toLongOrNull()
                        if (seconds != null) {
                            hasMaxAge = true
                            if (seconds <= 0L) {
                                expired = true
                            } else {
                                expired = false
                                expiresAtMs = nowMs + seconds.coerceAtMost(365L * 86_400L) * 1000L
                            }
                        }
                    }
                    !hasMaxAge && trimmed.startsWith("expires=", ignoreCase = true) -> {
                        val rawDate = trimmed.substringAfter('=').trim()
                        val parsedMs = runCatching {
                            java.time.ZonedDateTime.parse(rawDate, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                                .toInstant().toEpochMilli()
                        }.getOrNull() ?: runCatching {
                            java.time.ZonedDateTime.parse(
                                rawDate,
                                java.time.format.DateTimeFormatter.ofPattern("EEE, dd-MMM-yyyy HH:mm:ss zzz", java.util.Locale.US),
                            ).toInstant().toEpochMilli()
                        }.getOrNull()
                        if (parsedMs != null) {
                            if (parsedMs <= nowMs) expired = true
                            else expiresAtMs = parsedMs
                        }
                    }
                }
            }
            if (expired || value.isEmpty()) {
                store.remove(name)
            } else if (isValidCookieValue(value) && (store.size < MAX_COOKIES_PER_HOST || store.containsKey(name))) {
                store[name] = StoredCookie(value, expiresAtMs)
            }
        }

        private fun isValidCookieName(name: String): Boolean =
            name.isNotEmpty() && name.all { ch -> ch in '\u0021'..'\u007e' && ch != '=' && ch != ';' && ch != ',' }

        private fun isValidCookieValue(value: String): Boolean =
            value.all { ch -> ch in '\u0021'..'\u007e' }
    }

    companion object {
        private val TEXT_MEDIA = "text/plain; charset=utf-8".toMediaType()
        private val INSTALL_ID_REGEX = Regex("^[0-9a-f]{32}$")
        private const val FILE_INSTALL_ID = "install-id"
        private const val FILE_COUNTRY_URL = "country-url"
        private const val MAX_COOKIES_PER_HOST = 32
    }
}
