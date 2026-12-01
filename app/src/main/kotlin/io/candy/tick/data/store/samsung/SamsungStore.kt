package io.candy.tick.data.store.samsung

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

    private val samsungClient: OkHttpClient = httpClient.newBuilder().apply {
        interceptors().add(0, SamsungSessionCookieInterceptor())
    }.build()
    private val installId: String by lazy { loadOrCreateInstallId() }
    private val productIds = ConcurrentHashMap<String, String>()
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
                SamsungProtocol.parseUpdateResponse(response.body.string(), installedByPkg)
            }
            for ((pkg, entry) in batch) {
                if (entry.productId.isNotBlank()) productIds[pkg] = entry.productId
                result[pkg] = entry.release
            }
        }
        return result
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        val productId = productIds[app.packageName]
            ?: release.appId.takeIf { it > 0L }?.toString()?.padStart(12, '0')
            ?: throw SourceException(SourceError.NotFound)
        val endpoint = resolveEndpoint()
        val versioned = try {
            fetchDownload(endpoint, SamsungProtocol.buildDownloadXml(app, productId, installId), release.versionCode)
        } catch (e: StoreResponseException) {
            // ODC can reject the installed-version parameter. Other business errors are authoritative.
            if (e.code != 4002L) throw e
            null
        }
        val resolved = versioned
            ?: fetchDownload(endpoint, SamsungProtocol.buildDownloadXml(app, productId, installId, includeInstalledVersion = false), release.versionCode)
            ?: throw SourceException(SourceError.NotFound)
        return StoreDownloadSpec(
            url = resolved.url,
            sizeBytes = resolved.sizeBytes.takeIf { it > 0L } ?: release.sizeBytes,
            exactSizeBytes = resolved.exactSizeBytes,
        )
    }

    private suspend fun fetchDownload(
        endpoint: String,
        xml: String,
        expectedVersion: Long,
    ): SamsungProtocol.DownloadResult? {
        val request = Request.Builder()
            .url(SamsungProtocol.endpointUrl(SamsungProtocol.REQ_DOWNLOAD, endpoint))
            .header("Accept", "image/webp")
            .post(xml.toRequestBody(TEXT_MEDIA))
            .build()
        return executeEndpoint(endpoint, request) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            SamsungProtocol.parseDownloadResponse(response.body.string(), expectedVersion)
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
        if (e.error == SourceError.NetworkUnreachable) invalidateEndpoint(endpoint)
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
                    maxRetries = 1,
                    retryDelaysMs = retryDelaysMs,
                ) { response ->
                    if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
                    SamsungProtocol.parseCountrySearchResponse(response.body.string())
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
            stateDir?.let { dir -> runCatching { File(dir, FILE_COUNTRY_URL).delete() } }
        }
    }

    private fun loadOrCreateInstallId(): String {
        val file = stateDir?.let { File(it, FILE_INSTALL_ID) }
        val existing = file?.takeIf { it.isFile }?.let {
            runCatching { it.readText().trim().lowercase(Locale.ROOT) }.getOrNull()
        }?.takeIf { INSTALL_ID_REGEX.matches(it) }
        if (existing != null) return existing
        val generated = ByteArray(16).also(Random.Default::nextBytes).joinToString("") { "%02x".format(it) }
        if (file != null) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeText(generated)
            }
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
        runCatching {
            dir.mkdirs()
            File(dir, FILE_COUNTRY_URL).writeText(url)
        }
    }

    /** 仅在内存中按主机名维护会话 Cookie，避免依赖已被裁掉的 PublicSuffixDatabase。 */
    private class SamsungSessionCookieInterceptor : Interceptor {
        private val cookiesByHost = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            val host = original.url.host.lowercase(Locale.ROOT)
            val hostCookies = cookiesByHost[host]
            val outgoing = if (original.header("Cookie") == null && !hostCookies.isNullOrEmpty()) {
                val cookieHeader = hostCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                if (cookieHeader.isNotBlank()) original.newBuilder().header("Cookie", cookieHeader).build() else original
            } else {
                original
            }
            val response = chain.proceed(outgoing)
            val setCookies = response.headers("Set-Cookie")
            if (setCookies.isNotEmpty()) {
                val store = cookiesByHost.computeIfAbsent(host) { ConcurrentHashMap() }
                for (raw in setCookies) {
                    applySetCookie(store, raw)
                }
            }
            return response
        }

        private fun applySetCookie(store: ConcurrentHashMap<String, String>, raw: String) {
            val parts = raw.split(';')
            val pair = parts.firstOrNull()?.trim().orEmpty()
            val eq = pair.indexOf('=')
            if (eq <= 0) return
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()
            if (!isValidCookieName(name)) return
            val expired = parts.drop(1).any { attr ->
                val trimmed = attr.trim()
                if (!trimmed.startsWith("max-age=", ignoreCase = true)) return@any false
                val seconds = trimmed.substringAfter('=').trim().toLongOrNull()
                seconds != null && seconds <= 0L
            }
            if (expired || value.isEmpty()) {
                store.remove(name)
            } else if (isValidCookieValue(value) && (store.size < MAX_COOKIES_PER_HOST || store.containsKey(name))) {
                store[name] = value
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
