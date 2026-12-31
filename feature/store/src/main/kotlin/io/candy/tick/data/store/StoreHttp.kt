package io.candy.tick.data.store

import io.candy.tick.util.runQuietly
import android.util.Log
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.errorCode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class StoreRequestBucket(
    val bucket: StoreHttp.CooldownBucket,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<StoreRequestBucket>
}

/**
 * 商店网络请求共享工具：统一超时、瞬断重试、主机级扫描冷却与协程取消语义，避免每个商店重复写 OkHttp 回调。
 */
object StoreHttp {
    enum class CooldownBucket { SCAN, DOWNLOAD }

    private const val CONNECT_TIMEOUT_S = 15L
    private const val READ_TIMEOUT_S = 20L
    private const val WRITE_TIMEOUT_S = 15L
    private const val CALL_TIMEOUT_S = 30L
    private const val MIN_COOLDOWN_S = 5L
    private const val DEFAULT_COOLDOWN_S = 60L
    private const val DEFAULT_503_COOLDOWN_S = 30L
    private const val MAX_COOLDOWN_S = 300L
    private const val CF_CHALLENGE_COOLDOWN_S = 300L
    const val DEFAULT_MAX_RETRIES = 0
    val DEFAULT_RETRY_DELAYS_MS = longArrayOf(500L, 1500L)
    const val DEFAULT_MAX_RESPONSE_BYTES = 8 * 1024 * 1024
    const val DEFAULT_MAX_GUNZIP_BYTES = 16 * 1024 * 1024

    private val hostCooldowns = ConcurrentHashMap<Pair<String, CooldownBucket>, Long>()
    @Volatile var clockMillis: () -> Long = System::currentTimeMillis

    fun clearCooldowns() {
        hostCooldowns.clear()
    }

    private fun activeCooldownUntil(host: String, bucket: CooldownBucket): Long? {
        val key = host.lowercase(Locale.ROOT) to bucket
        val until = hostCooldowns[key] ?: return null
        val now = clockMillis()
        if (until <= now) {
            hostCooldowns.remove(key, until)
            return null
        }
        return until
    }

    private fun recordCooldown(host: String, bucket: CooldownBucket, seconds: Long): Instant {
        val clamped = seconds.coerceIn(MIN_COOLDOWN_S, MAX_COOLDOWN_S)
        val until = clockMillis() + clamped * 1_000L
        val key = host.lowercase(Locale.ROOT) to bucket
        hostCooldowns.merge(key, until) { old, incoming -> maxOf(old, incoming) }
        return Instant.ofEpochMilli(until)
    }

    private fun parseRetryAfterSeconds(header: String?): Long? {
        val raw = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        raw.toLongOrNull()?.let { sec -> return sec.takeIf { it >= 0L } }
        return runCatching {
            val target = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            (target - clockMillis()).takeIf { it >= 0L }?.div(1_000L)
        }.getOrNull()
    }

    /** 带上限读取响应体文本，防止异常超大响应触发 OOM。 */
    fun readTextBounded(response: Response, maxBytes: Int = DEFAULT_MAX_RESPONSE_BYTES): String {
        val charset = response.body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        return String(readBytesBounded(response, maxBytes), charset)
    }

    /** 带上限读取响应体，防止异常超大响应触发 OOM。 */
    fun readBytesBounded(response: Response, maxBytes: Int = DEFAULT_MAX_RESPONSE_BYTES): ByteArray {
        val declared = response.body.contentLength()
        if (declared > maxBytes) {
            throw SourceException(SourceError.NetworkUnreachable, detailCode = "BODY_TOO_LARGE")
        }
        return response.body.byteStream().use { input ->
            readStreamBounded(input, maxBytes)
        }
    }

    /** 带上限 GZIP 解压，防止高压缩比异常包触发 OOM。 */
    fun gunzipBounded(bytes: ByteArray, maxBytes: Int = DEFAULT_MAX_GUNZIP_BYTES): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            readStreamBounded(input, maxBytes)
        }

    private fun readStreamBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw SourceException(SourceError.NetworkUnreachable, detailCode = "BODY_TOO_LARGE")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    @Volatile private var baseClient: OkHttpClient? = null
    @Volatile private var baseClientProvider: (() -> OkHttpClient)? = null

    /** 由 AppContainer 在首次访问商店源前注入根 OkHttpClient，共享连接池与线程池。 */
    fun installBaseClient(client: OkHttpClient) {
        baseClient = client
    }

    fun installBaseClientProvider(provider: () -> OkHttpClient) {
        baseClientProvider = provider
    }

    val client: OkHttpClient by lazy {
        val root = baseClient ?: baseClientProvider?.invoke()
        (root?.newBuilder() ?: OkHttpClient.Builder())
            .followSslRedirects(false)
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_S, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }

    /**
     * 仅用于手动读取 302 Location 并显式升级 HTTPS 的探针客户端：
     * 禁用自动重定向并移除根客户端上的降级阻断网络拦截器，避免在读取 Location 升级前就被提前拦截。
     */
    fun noRedirectClient(base: OkHttpClient = client): OkHttpClient =
        base.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .apply { networkInterceptors().clear() }
            .build()

    /** 协程安全的 runCatching：遇到 CancellationException 立即重抛，避免吞掉协程取消信号。 */
    inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }

    suspend fun <T> execute(
        request: Request,
        httpClient: OkHttpClient = client,
        maxRetries: Int = DEFAULT_MAX_RETRIES,
        retryDns: Boolean = true,
        retryDelaysMs: LongArray = DEFAULT_RETRY_DELAYS_MS,
        cooldownBucket: CooldownBucket? = null,
        read: (Response) -> T,
    ): T {
        val bucket = cooldownBucket ?: currentCoroutineContext()[StoreRequestBucket]?.bucket
        val host = request.url.host
        if (bucket == CooldownBucket.SCAN) {
            activeCooldownUntil(host, bucket)?.let { until ->
                throw SourceException(SourceError.RateLimited(Instant.ofEpochMilli(until)), detailCode = "HOST_COOLDOWN")
            }
        }
        val retries = maxRetries.coerceAtLeast(0)
        var attempt = 0
        while (true) {
            try {
                val enforceScanCooldown = bucket == CooldownBucket.SCAN
                val isLastAttempt = attempt >= retries
                return executeOnce(request, httpClient) { response ->
                    if (enforceScanCooldown) {
                        checkScanCooldown(host, response, isLastAttempt)
                    } else if (response.code == 429) {
                        val seconds = parseRetryAfterSeconds(response.header("retry-after"))
                        val retryAt = seconds?.let { Instant.ofEpochMilli(clockMillis() + it * 1_000L) }
                        throw SourceException(SourceError.RateLimited(retryAt))
                    }
                    read(response)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SourceException) {
                if (attempt < retries && request.body?.isOneShot() != true && isRetryable(e, retryDns)) {
                    logWarn("$host attempt ${attempt + 1}/${retries + 1} failed (${e.error.errorCode}: ${describeCause(e)}); retrying")
                    val waitMs = retryDelaysMs.getOrElse(attempt) { retryDelaysMs.lastOrNull() ?: 0L }
                    if (waitMs > 0L) delay(waitMs)
                    attempt++
                    continue
                }
                logWarn("$host failed after ${attempt + 1} attempt(s) (${e.error.errorCode}: ${describeCause(e)})")
                throw e
            }
        }
    }

    /** 适用于大文件流式落盘（如 F-Droid index-v2.json）：在调用方 Dispatchers.IO 线程执行，避免长期占用 OkHttp Dispatcher 线程池。 */
    suspend fun <T> executeBlocking(
        request: Request,
        httpClient: OkHttpClient = client,
        cooldownBucket: CooldownBucket? = null,
        read: (Response) -> T,
    ): T = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val bucket = cooldownBucket ?: currentCoroutineContext()[StoreRequestBucket]?.bucket
        val host = request.url.host
        if (bucket == CooldownBucket.SCAN) {
            activeCooldownUntil(host, bucket)?.let { until ->
                throw SourceException(SourceError.RateLimited(Instant.ofEpochMilli(until)), detailCode = "HOST_COOLDOWN")
            }
        }
        val call = httpClient.newCall(request)
        val handle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        try {
            call.execute().use { response ->
                if (bucket == CooldownBucket.SCAN) {
                    checkScanCooldown(host, response, isLastAttempt = true)
                } else if (response.code == 429) {
                    val seconds = parseRetryAfterSeconds(response.header("retry-after"))
                    val retryAt = seconds?.let { Instant.ofEpochMilli(clockMillis() + it * 1_000L) }
                    throw SourceException(SourceError.RateLimited(retryAt))
                }
                read(response)
            }
        } catch (e: IOException) {
            kotlinx.coroutines.currentCoroutineContext().let { ctx ->
                if (ctx[kotlinx.coroutines.Job]?.isCancelled == true) {
                    throw CancellationException("Store request cancelled", e)
                }
            }
            throw mapIoException(e)
        } finally {
            handle?.dispose()
        }
    }

    private fun checkScanCooldown(host: String, response: Response, isLastAttempt: Boolean) {
        val cfMitigated = response.header("cf-mitigated")
        if ((response.code == 403 || response.code == 503) && cfMitigated.equals("challenge", ignoreCase = true)) {
            val until = recordCooldown(host, CooldownBucket.SCAN, CF_CHALLENGE_COOLDOWN_S)
            throw SourceException(SourceError.RateLimited(until), detailCode = "CF_CHALLENGE")
        }
        when (response.code) {
            429 -> {
                val seconds = parseRetryAfterSeconds(response.header("retry-after")) ?: DEFAULT_COOLDOWN_S
                val until = recordCooldown(host, CooldownBucket.SCAN, seconds)
                throw SourceException(SourceError.RateLimited(until))
            }
            503 -> {
                val retryAfter = parseRetryAfterSeconds(response.header("retry-after"))
                if (retryAfter != null) {
                    val until = recordCooldown(host, CooldownBucket.SCAN, retryAfter)
                    throw SourceException(SourceError.RateLimited(until))
                }
                if (isLastAttempt) {
                    val until = recordCooldown(host, CooldownBucket.SCAN, DEFAULT_503_COOLDOWN_S)
                    throw SourceException(SourceError.RateLimited(until), detailCode = "HTTP_503")
                }
            }
        }
    }

    private suspend fun <T> executeOnce(
        request: Request,
        httpClient: OkHttpClient,
        read: (Response) -> T,
    ): T = suspendCancellableCoroutine { cont ->
        val call = httpClient.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isActive) return
                cont.resumeWith(Result.failure(mapIoException(e)))
            }

            override fun onResponse(call: Call, response: Response) {
                if (!cont.isActive) {
                    response.close()
                    return
                }
                try {
                    val value = response.use(read)
                    if (cont.isActive) cont.resumeWith(Result.success(value))
                } catch (e: IOException) {
                    if (cont.isActive) cont.resumeWith(Result.failure(mapIoException(e)))
                } catch (t: Throwable) {
                    if (cont.isActive) cont.resumeWith(Result.failure(t))
                }
            }
        })
    }

    private fun mapIoException(e: IOException): SourceException {
        val err = if (e is InterruptedIOException) SourceError.Timeout else SourceError.NetworkUnreachable
        return SourceException(err, e)
    }

    private fun isRetryable(e: SourceException, retryDns: Boolean): Boolean = when (val err = e.error) {
        SourceError.Timeout -> true
        SourceError.NetworkUnreachable -> retryDns || !hasCause<UnknownHostException>(e)
        is SourceError.Http -> err.code == 408 || err.code in 500..599
        else -> false
    }

    private inline fun <reified T : Throwable> hasCause(throwable: Throwable): Boolean {
        var cur: Throwable? = throwable
        while (cur != null) {
            if (cur is T) return true
            cur = cur.cause
        }
        return false
    }

    private fun describeCause(e: SourceException): String {
        val root = e.cause ?: e
        val msg = root.message.orEmpty().take(120)
        return if (msg.isBlank()) root.javaClass.simpleName else "${root.javaClass.simpleName}: $msg"
    }

    private fun logWarn(msg: String) {
        runQuietly { Log.w("StoreHttp", msg) }
        io.candy.tick.data.DiagnosticLog.record("StoreHttp", msg)
    }

    fun upgradeToHttps(raw: String): String {
        val trimmed = raw.trim()
        val candidate = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> return ""
        }
        val parsed = okhttp3.HttpUrl.run { candidate.toHttpUrlOrNull() } ?: return ""
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return ""
        return if (parsed.isHttps) {
            parsed.toString()
        } else {
            if (parsed.port != 80) return ""
            parsed.newBuilder().scheme("https").port(443).build().toString()
        }
    }
}
