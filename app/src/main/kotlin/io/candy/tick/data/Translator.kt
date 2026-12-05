package io.candy.tick.data

import io.candy.tick.data.model.TranslationConfig
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * 一线官方模型厂商预设（均原生支持标准 OpenAI `/v1/chat/completions` 兼容协议）。
 */
data class TranslationPreset(
    val id: String,
    val baseUrl: String,
    val defaultModel: String,
    val supportsBalance: Boolean = false,
)

object TranslationPresets {
    const val ID_DEEPSEEK = "deepseek"
    const val ID_QWEN = "qwen"
    const val ID_ZHIPU = "zhipu"
    const val ID_OPENAI = "openai"
    const val ID_GEMINI = "gemini"
    const val ID_CUSTOM = "custom"

    val all: List<TranslationPreset> = listOf(
        TranslationPreset(
            id = ID_DEEPSEEK,
            baseUrl = "https://api.deepseek.com/v1",
            defaultModel = "deepseek-chat",
            supportsBalance = true,
        ),
        TranslationPreset(
            id = ID_QWEN,
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            defaultModel = "qwen-turbo",
        ),
        TranslationPreset(
            id = ID_ZHIPU,
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            defaultModel = "glm-4-flash",
        ),
        TranslationPreset(
            id = ID_OPENAI,
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o-mini",
        ),
        TranslationPreset(
            id = ID_GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            defaultModel = "gemini-2.5-flash-lite",
        ),
        TranslationPreset(
            id = ID_CUSTOM,
            baseUrl = "",
            defaultModel = "",
        ),
    )

    fun find(id: String): TranslationPreset =
        all.firstOrNull { it.id == id } ?: all.last()
}

/**
 * BYOK OpenAI 兼容翻译引擎（纯 OkHttp + 本地两级缓存 + 按块流式翻译 + DeepSeek 余额查询）。
 * 零第三方 SDK 依赖；API Key 仅由 [TranslationKeyStore] 硬件加密保存在本机 `noBackupFilesDir`。
 */
class Translator(
    private val configProvider: () -> TranslationConfig = { TranslationConfig() },
    private val apiKeyProvider: () -> String? = { null },
    val isConfigured: StateFlow<Boolean> = MutableStateFlow(false),
    cacheDir: File? = null,
    private val onTokensUsed: (Long) -> Unit = {},
) {

    sealed interface VerifyResult {
        data object Valid : VerifyResult
        data object InvalidKey : VerifyResult
        data object ModelNotFound : VerifyResult
        data object RateLimited : VerifyResult
        data class NetworkError(val code: String) : VerifyResult
    }

    @Volatile
    var lastErrorCode: String? = null
        private set

    private val cache = TranslationCache(cacheDir)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
        .build()

    private val quickClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    fun clearMemoryCache() {
        cache.clearMemory()
    }

    /** 根据应用内语言设置推导目标语言码 */
    fun resolveTargetLanguage(appLanguage: String): String = when (appLanguage.lowercase(Locale.ROOT)) {
        "zh" -> "zh-CN"
        "en" -> "en"
        else -> {
            val sys = Locale.getDefault().language.lowercase(Locale.ROOT)
            if (sys == "zh") "zh-CN" else sys.ifBlank { "en" }
        }
    }

    fun getCached(text: String, targetLang: String): String? {
        val model = configProvider().model
        return cache.peek(targetLang, model, text)
    }

    /** 验证 API Key + Base URL + Model 连通性（极轻 4 token 探测请求） */
    suspend fun verifyConfig(baseUrl: String, model: String, apiKey: String): VerifyResult =
        withContext(Dispatchers.IO) {
            val endpoint = chatCompletionsUrl(baseUrl) ?: return@withContext VerifyResult.NetworkError("E-URL")
            val body = buildJsonObject {
                put("model", model.trim())
                put("max_tokens", 4)
                put("temperature", 0)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", "Hi")
                    })
                })
            }.toString().toRequestBody(jsonMediaType)

            try {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("Authorization", "Bearer ${apiKey.trim()}")
                    .header("Accept", "application/json")
                    .post(body)
                    .build()
                executeAsync(request, quickClient) { response ->
                    when (response.code) {
                        in 200..299 -> {
                            val ok = runCatching {
                                val root = json.parseToJsonElement(response.body.string()).jsonObject
                                root["choices"]?.jsonArray?.isNotEmpty() == true
                            }.getOrDefault(false)
                            if (ok) VerifyResult.Valid else VerifyResult.NetworkError("E-PARSE")
                        }
                        401, 403 -> VerifyResult.InvalidKey
                        404 -> VerifyResult.ModelNotFound
                        429 -> VerifyResult.RateLimited
                        else -> VerifyResult.NetworkError("HTTP ${response.code}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IllegalArgumentException) {
                VerifyResult.InvalidKey
            } catch (_: InterruptedIOException) {
                VerifyResult.NetworkError("E-TIME")
            } catch (_: IOException) {
                VerifyResult.NetworkError("E-NET")
            } catch (_: Exception) {
                VerifyResult.NetworkError("E-TR")
            }
        }

    /**
     * 查余额（当前仅 DeepSeek 官方端点提供公开 API Key 级余额接口 `GET /user/balance`；
     * 严格校验 host 为 `api.deepseek.com`，防止代理 Key 被误发往官方；异常静默返回 null）。
     */
    suspend fun fetchBalance(providerId: String, baseUrl: String, apiKey: String): String? {
        val host = baseUrl.trim().toHttpUrlOrNull()?.host
        if (!host.equals("api.deepseek.com", ignoreCase = true) || apiKey.isBlank()) return null
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("https://api.deepseek.com/user/balance")
                    .header("Authorization", "Bearer ${apiKey.trim()}")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                executeAsync(request, quickClient) { response ->
                    if (response.code !in 200..299) return@executeAsync null
                    parseDeepSeekBalance(response.body.string())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    /** 单条文本翻译（命中缓存直接返回；失败返回 null） */
    suspend fun translateText(text: String, targetLang: String): String? {
        if (text.isBlank()) return text
        val cfg = activeCredentials() ?: return null
        cache.get(targetLang, cfg.model, text)?.let { return it }
        val systemPrompt = buildTextSystemPrompt(targetLang, preserveMarkdown = false)
        val outcome = callChatCompletion(cfg, systemPrompt, text)
        val translated = (outcome as? CallOutcome.Success)?.text ?: return null
        cache.put(targetLang, cfg.model, text, translated)
        return translated
    }

    /** 批量短文本翻译（用于 Commit 列表与版本标题，JSON 键值映射一次返回） */
    suspend fun translateBatch(texts: List<String>, targetLang: String): Map<String, String> {
        val unique = texts.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return emptyMap()
        val cfg = activeCredentials() ?: return emptyMap()
        val result = LinkedHashMap<String, String>()
        val missing = ArrayList<String>()
        for (item in unique) {
            val hit = cache.get(targetLang, cfg.model, item)
            if (hit != null) result[item] = hit else missing.add(item)
        }
        if (missing.isEmpty()) return result

        var idx = 0
        while (idx < missing.size) {
            val chunk = ArrayList<String>()
            var chars = 0
            while (idx < missing.size && chunk.size < BATCH_MAX_ITEMS) {
                val next = missing[idx]
                if (chunk.isNotEmpty() && chars + next.length > BATCH_MAX_CHARS) break
                chunk.add(next)
                chars += next.length
                idx++
            }
            val payload = buildJsonObject {
                chunk.forEachIndexed { i, s -> put(i.toString(), s) }
            }.toString()
            val outcome = callChatCompletion(cfg, buildJsonMapPrompt(targetLang, isHtml = false), payload)
            if (outcome is CallOutcome.Failure) {
                if (isFatalError(outcome.code)) break
                continue
            }
            val map = parseIndexedJsonMap((outcome as CallOutcome.Success).text)
            for (i in chunk.indices) {
                val translated = map[i]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                cache.put(targetLang, cfg.model, chunk[i], translated)
                result[chunk[i]] = translated
            }
        }
        return result
    }

    /** Markdown 保结构翻译（用于 Release Notes） */
    suspend fun translateMarkdown(markdown: String, targetLang: String): String? {
        if (markdown.isBlank()) return markdown
        val cfg = activeCredentials() ?: return null
        cache.get(targetLang, cfg.model, markdown)?.let { return it }
        val systemPrompt = buildTextSystemPrompt(targetLang, preserveMarkdown = true)
        val outcome = callChatCompletion(cfg, systemPrompt, markdown)
        val translated = (outcome as? CallOutcome.Success)?.text ?: return null
        cache.put(targetLang, cfg.model, markdown, translated)
        return translated
    }

    /**
     * README HTML 块级逐段流式翻译：
     * 1) 命中缓存的块 0ms 立即通过 [onChunkTranslated] 回填；
     * 2) 其余块按约 1800 字符 / 5 块分批请求，每完成一批立即回调上屏并落盘缓存；
     * 3) 保留所有内联 HTML 标签（`<code>`/`<a>`/`<strong>` 等），不再把句子拆碎。
     */
    suspend fun translateHtmlBlocks(
        blocks: List<Pair<Int, String>>,
        targetLang: String,
        onChunkTranslated: suspend (Map<Int, String>) -> Unit,
    ): Boolean {
        if (blocks.isEmpty()) return false
        val cfg = activeCredentials() ?: return false

        val cachedHits = LinkedHashMap<Int, String>()
        val missing = ArrayList<Pair<Int, String>>()
        for ((id, html) in blocks) {
            if (html.isBlank()) continue
            val hit = cache.get(targetLang, cfg.model, html)
            if (hit != null) cachedHits[id] = hit else missing.add(id to html)
        }
        var anySucceeded = false
        if (cachedHits.isNotEmpty()) {
            anySucceeded = true
            onChunkTranslated(cachedHits)
        }
        if (missing.isEmpty()) return anySucceeded

        var idx = 0
        while (idx < missing.size) {
            val chunk = ArrayList<Pair<Int, String>>()
            var chars = 0
            while (idx < missing.size && chunk.size < HTML_CHUNK_MAX_BLOCKS) {
                val next = missing[idx]
                if (chunk.isNotEmpty() && chars + next.second.length > HTML_CHUNK_MAX_CHARS) break
                chunk.add(next)
                chars += next.second.length
                idx++
            }
            val payload = buildJsonObject {
                chunk.forEach { (id, html) -> put(id.toString(), html) }
            }.toString()
            val outcome = callChatCompletion(cfg, buildJsonMapPrompt(targetLang, isHtml = true), payload)
            if (outcome is CallOutcome.Failure) {
                if (isFatalError(outcome.code)) break
            } else {
                val parsed = parseIndexedJsonMap((outcome as CallOutcome.Success).text)
                val delivered = LinkedHashMap<Int, String>()
                for ((id, origHtml) in chunk) {
                    val translated = parsed[id]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    cache.put(targetLang, cfg.model, origHtml, translated)
                    delivered[id] = translated
                }
                if (delivered.isNotEmpty()) {
                    anySucceeded = true
                    onChunkTranslated(delivered)
                }
            }
        }
        return anySucceeded
    }

    private data class ActiveCreds(val baseUrl: String, val model: String, val apiKey: String)

    private fun activeCredentials(): ActiveCreds? {
        val key = apiKeyProvider()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cfg = configProvider()
        val url = cfg.baseUrl.trim().takeIf { it.isNotEmpty() } ?: return null
        val model = cfg.model.trim().takeIf { it.isNotEmpty() } ?: return null
        return ActiveCreds(url, model, key)
    }

    private sealed interface CallOutcome {
        data class Success(val text: String) : CallOutcome
        data class Failure(val code: String) : CallOutcome
    }

    private suspend fun callChatCompletion(
        creds: ActiveCreds,
        systemPrompt: String,
        userContent: String,
    ): CallOutcome = withContext(Dispatchers.IO) {
        val endpoint = chatCompletionsUrl(creds.baseUrl) ?: run {
            lastErrorCode = "E-URL"
            return@withContext CallOutcome.Failure("E-URL")
        }
        val body = buildJsonObject {
            put("model", creds.model)
            put("temperature", 0.2)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userContent)
                })
            })
        }.toString().toRequestBody(jsonMediaType)

        try {
            val request = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer ${creds.apiKey}")
                .header("Accept", "application/json")
                .post(body)
                .build()
            executeAsync(request, client) { response ->
                if (response.code !in 200..299) {
                    val code = "HTTP ${response.code}"
                    lastErrorCode = code
                    return@executeAsync CallOutcome.Failure(code)
                }
                val text = response.body.string()
                val root = json.parseToJsonElement(text).jsonObject
                val tokens = root["usage"]?.jsonObject?.get("total_tokens")?.jsonPrimitive?.longOrNull
                if (tokens != null && tokens > 0L) {
                    onTokensUsed(tokens)
                }
                val content = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                    ?.trim()
                if (content.isNullOrEmpty()) {
                    lastErrorCode = "E-PARSE"
                    CallOutcome.Failure("E-PARSE")
                } else {
                    lastErrorCode = null
                    CallOutcome.Success(content)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            lastErrorCode = "E-KEY"
            CallOutcome.Failure("E-KEY")
        } catch (_: InterruptedIOException) {
            lastErrorCode = "E-TIME"
            CallOutcome.Failure("E-TIME")
        } catch (_: IOException) {
            lastErrorCode = "E-NET"
            CallOutcome.Failure("E-NET")
        } catch (_: Exception) {
            lastErrorCode = "E-TR"
            CallOutcome.Failure("E-TR")
        }
    }

    private suspend fun <T> executeAsync(
        request: Request,
        httpClient: OkHttpClient,
        read: (Response) -> T,
    ): T = suspendCancellableCoroutine { cont ->
        val call = httpClient.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val result = response.use(read)
                    cont.resume(result)
                } catch (e: Exception) {
                    cont.resumeWithException(e)
                }
            }
        })
    }

    internal companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private const val TIMEOUT_S = 15L
        private const val READ_TIMEOUT_S = 45L
        private const val CALL_TIMEOUT_S = 60L
        private const val BATCH_MAX_ITEMS = 12
        private const val BATCH_MAX_CHARS = 1800
        private const val HTML_CHUNK_MAX_BLOCKS = 5
        private const val HTML_CHUNK_MAX_CHARS = 1800

        private fun isFatalError(code: String?): Boolean =
            code in setOf("HTTP 401", "HTTP 403", "HTTP 404", "HTTP 429", "E-URL", "E-NET", "E-KEY")

        internal fun chatCompletionsUrl(baseUrl: String): String? {
            val parsedBase = baseUrl.trim().toHttpUrlOrNull() ?: return null
            if (parsedBase.scheme != "http" && parsedBase.scheme != "https") return null
            val trimmedPath = parsedBase.encodedPath.trimEnd('/')
            if (trimmedPath.endsWith("/chat/completions", ignoreCase = true)) {
                return parsedBase.newBuilder().encodedPath(trimmedPath).build().toString()
            }
            val segments = parsedBase.pathSegments.filter { it.isNotEmpty() }
            return parsedBase.newBuilder()
                .encodedPath("/")
                .apply {
                    segments.forEach(::addPathSegment)
                    addPathSegment("chat")
                    addPathSegment("completions")
                }
                .build()
                .toString()
        }

        internal fun parseDeepSeekBalance(body: String): String? = runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            val infos = root["balance_infos"]?.jsonArray ?: return null
            val first = infos.firstOrNull()?.jsonObject ?: return null
            val amount = first["total_balance"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return null
            val currency = first["currency"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT)
            val symbol = when (currency) {
                "CNY" -> "¥"
                "USD" -> "$"
                else -> currency?.let { "$it " } ?: ""
            }
            "$symbol$amount"
        }.getOrNull()

        internal fun parseIndexedJsonMap(raw: String): Map<Int, String> {
            val cleaned = stripCodeFence(raw)
            val obj = runCatching {
                val start = cleaned.indexOf('{')
                val end = cleaned.lastIndexOf('}')
                if (start < 0 || end <= start) return emptyMap()
                json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonObject
            }.getOrNull() ?: return emptyMap()
            return buildMap {
                for ((k, v) in obj) {
                    val id = k.toIntOrNull() ?: continue
                    val value = (v as? JsonPrimitive)?.contentOrNull ?: continue
                    put(id, value)
                }
            }
        }

        private fun stripCodeFence(raw: String): String {
            val t = raw.trim()
            if (!t.startsWith("```")) return t
            val firstNl = t.indexOf('\n')
            val lastFence = t.lastIndexOf("```")
            if (firstNl < 0 || lastFence <= firstNl) return t
            return t.substring(firstNl + 1, lastFence).trim()
        }

        private fun languageName(targetLang: String): String = when {
            targetLang.startsWith("zh", ignoreCase = true) -> "Simplified Chinese"
            targetLang.startsWith("en", ignoreCase = true) -> "English"
            else -> targetLang
        }

        private fun buildTextSystemPrompt(targetLang: String, preserveMarkdown: Boolean): String = buildString {
            append("You are a concise technical translator for GitHub software projects. ")
            append("Translate the user's text naturally into ").append(languageName(targetLang)).append(". ")
            if (preserveMarkdown) {
                append("Preserve all Markdown syntax, fenced code blocks, inline code, URLs, and version numbers exactly. ")
            } else {
                append("Keep code identifiers, package names, and version numbers intact. ")
            }
            append("Output ONLY the translation without explanations or extra quotes.")
        }

        private fun buildJsonMapPrompt(targetLang: String, isHtml: Boolean): String = buildString {
            append("You are a concise technical translator for GitHub software projects. ")
            append("The user sends a JSON object mapping numeric string keys to ")
            append(if (isHtml) "HTML snippets. " else "short strings. ")
            append("Translate every value naturally into ").append(languageName(targetLang)).append(". ")
            if (isHtml) {
                append("Keep all HTML tags (such as <code>, <a>, <strong>, <em>, <kbd>, <br>) and their attributes untouched; do NOT translate text inside <code> or <kbd>. ")
            } else {
                append("Keep code identifiers, package names, and version numbers intact. ")
            }
            append("Return ONLY a valid JSON object with the exact same keys and translated string values, with no markdown fences or commentary.")
        }
    }
}
