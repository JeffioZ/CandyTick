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
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * 商店网络请求共享工具：统一超时、瞬断重试与协程取消语义，避免每个商店重复写 OkHttp 回调。
 */
internal object StoreHttp {
    private const val CONNECT_TIMEOUT_S = 15L
    private const val READ_TIMEOUT_S = 20L
    private const val WRITE_TIMEOUT_S = 15L
    private const val CALL_TIMEOUT_S = 30L
    const val DEFAULT_MAX_RETRIES = 0
    val DEFAULT_RETRY_DELAYS_MS = longArrayOf(500L, 1500L)
    const val DEFAULT_MAX_RESPONSE_BYTES = 8 * 1024 * 1024
    const val DEFAULT_MAX_GUNZIP_BYTES = 16 * 1024 * 1024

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

    /** 由 AppContainer 在首次访问商店源前注入根 OkHttpClient，共享连接池与线程池。 */
    fun installBaseClient(client: OkHttpClient) {
        baseClient = client
    }

    val client: OkHttpClient by lazy {
        (baseClient?.newBuilder() ?: OkHttpClient.Builder())
            .followSslRedirects(false)
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_S, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }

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
        read: (Response) -> T,
    ): T {
        val retries = maxRetries.coerceAtLeast(0)
        var attempt = 0
        while (true) {
            try {
                return executeOnce(request, httpClient, read)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SourceException) {
                if (attempt < retries && request.body?.isOneShot() != true && isRetryable(e, retryDns)) {
                    logWarn("${request.url.host} attempt ${attempt + 1}/${retries + 1} failed (${e.error.errorCode}: ${describeCause(e)}); retrying")
                    val waitMs = retryDelaysMs.getOrElse(attempt) { retryDelaysMs.lastOrNull() ?: 0L }
                    if (waitMs > 0L) delay(waitMs)
                    attempt++
                    continue
                }
                logWarn("${request.url.host} failed after ${attempt + 1} attempt(s) (${e.error.errorCode}: ${describeCause(e)})")
                throw e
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
                    cont.resumeWith(Result.success(value))
                } catch (e: IOException) {
                    cont.resumeWith(Result.failure(mapIoException(e)))
                } catch (e: Exception) {
                    cont.resumeWith(Result.failure(e))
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
    }

    fun upgradeToHttps(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> ""
        }
    }
}
