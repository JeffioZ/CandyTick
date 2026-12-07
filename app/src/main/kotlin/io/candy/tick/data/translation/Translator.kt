package io.candy.tick.data.translation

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
    baseClient: OkHttpClient = OkHttpClient(),
) {

    sealed interface VerifyResult {
        data object Valid : VerifyResult
        data object InvalidKey : VerifyResult
        data object ModelNotFound : VerifyResult
        data object RateLimited : VerifyResult
        data class NetworkError(val code: String) : VerifyResult
    }

    data class BatchResult(
        val translations: Map<String, String>,
        val errorCode: String? = null,
    )

    data class MarkdownResult(
        val text: String?,
        val errorCode: String? = null,
    )

    data class BlocksResult(
        val succeeded: Boolean,
        val errorCode: String? = null,
    )

    private val cache = TranslationCache(cacheDir)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    /** 已探测不支持 temperature 参数的推理模型键（baseUrl|model），避免每次翻译先吃一次 400 */
    private val noTemperatureModels = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val client = baseClient.newBuilder()
        .connectTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
        .build()

    private val quickClient = baseClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()

    fun clearMemoryCache() {
        cache.clearMemory()
    }

    /** 根据应用内语言设置推导目标语言码 */
    fun resolveTargetLanguage(appLanguage: String): String = when (appLanguage.lowercase(Locale.ROOT)) {
        "zh" -> "zh-CN"
        "en" -> "en"
        else -> {
            val sys = (runCatching { android.content.res.Resources.getSystem().configuration.locales[0] }.getOrNull()
                ?: Locale.getDefault()).language.lowercase(Locale.ROOT)
            if (sys == "zh") "zh-CN" else sys.ifBlank { "en" }
        }
    }

    fun getCached(text: String, targetLang: String): String? {
        val model = configProvider().model.trim()
        if (model.isEmpty()) return null
        return cache.peek(targetLang, model, text)
    }

    /** 验证 API Key + Base URL + Model 连通性（极轻探测请求；兼容推理模型参数限制） */
    suspend fun verifyConfig(baseUrl: String, model: String, apiKey: String): VerifyResult =
        withContext(Dispatchers.IO) {
            val endpoint = chatCompletionsUrl(baseUrl) ?: return@withContext VerifyResult.NetworkError("E-URL")
            val trimmedModel = model.trim()
            val trimmedKey = apiKey.trim()
            val firstAttempt = sendVerifyProbe(endpoint, trimmedModel, trimmedKey, minimalPayload = false)
            if (firstAttempt is VerifyProbeOutcome.RetryMinimal) {
                return@withContext sendVerifyProbe(endpoint, trimmedModel, trimmedKey, minimalPayload = true).toResult()
            }
            firstAttempt.toResult()
        }

    private sealed interface VerifyProbeOutcome {
        data class Done(val result: VerifyResult) : VerifyProbeOutcome
        data object RetryMinimal : VerifyProbeOutcome

        fun toResult(): VerifyResult = when (this) {
            is Done -> result
            RetryMinimal -> VerifyResult.NetworkError("HTTP 400")
        }
    }

    private suspend fun sendVerifyProbe(
        endpoint: String,
        model: String,
        apiKey: String,
        minimalPayload: Boolean,
    ): VerifyProbeOutcome {
        val body = buildJsonObject {
            put("model", model)
            if (!minimalPayload) {
                put("max_tokens", 4)
                put("temperature", 0)
            }
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", "Hi")
                })
            })
        }.toString().toRequestBody(jsonMediaType)

        return try {
            val request = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .post(body)
                .build()
            executeAsync(request, quickClient) { response ->
                val rawBody = runCatching { response.body.string() }.getOrDefault("")
                when (response.code) {
                    in 200..299 -> {
                        val ok = runCatching {
                            val root = json.parseToJsonElement(rawBody).jsonObject
                            root["choices"]?.jsonArray?.isNotEmpty() == true
                        }.getOrDefault(false)
                        VerifyProbeOutcome.Done(
                            if (ok) VerifyResult.Valid else VerifyResult.NetworkError("E-PARSE"),
                        )
                    }
                    400 -> {
                        val errHint = extractErrorHint(rawBody)
                        when {
                            !minimalPayload && isUnsupportedParamError(errHint) -> VerifyProbeOutcome.RetryMinimal
                            isModelNotFoundError(errHint) -> VerifyProbeOutcome.Done(VerifyResult.ModelNotFound)
                            else -> VerifyProbeOutcome.Done(VerifyResult.NetworkError("HTTP 400"))
                        }
                    }
                    401, 403 -> VerifyProbeOutcome.Done(VerifyResult.InvalidKey)
                    404 -> VerifyProbeOutcome.Done(VerifyResult.ModelNotFound)
                    429 -> VerifyProbeOutcome.Done(VerifyResult.RateLimited)
                    else -> VerifyProbeOutcome.Done(VerifyResult.NetworkError("HTTP ${response.code}"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            VerifyProbeOutcome.Done(VerifyResult.InvalidKey)
        } catch (_: InterruptedIOException) {
            VerifyProbeOutcome.Done(VerifyResult.NetworkError("E-TIME"))
        } catch (_: IOException) {
            VerifyProbeOutcome.Done(VerifyResult.NetworkError("E-NET"))
        } catch (_: Exception) {
            VerifyProbeOutcome.Done(VerifyResult.NetworkError("E-TR"))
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

    /** 批量短文本翻译（用于 Commit 列表与版本标题，JSON 键值映射一次返回） */
    suspend fun translateBatch(texts: List<String>, targetLang: String): BatchResult {
        val unique = texts.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return BatchResult(emptyMap())
        val cfg = activeCredentials() ?: return BatchResult(emptyMap(), errorCode = "E-CFG")
        val result = LinkedHashMap<String, String>()
        val missing = ArrayList<String>()
        for (item in unique) {
            val hit = cache.get(targetLang, cfg.model, item)
            if (hit != null) result[item] = hit else missing.add(item)
        }
        if (missing.isEmpty()) return BatchResult(result)

        var lastErr: String? = null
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
                lastErr = outcome.code
                if (isFatalError(outcome.code)) break
                continue
            }
            val map = parseIndexedJsonMap((outcome as CallOutcome.Success).text)
            if (map.isEmpty()) {
                lastErr = "E-PARSE"
                continue
            }
            var matched = false
            for (i in chunk.indices) {
                val translated = map[i]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                matched = true
                cache.put(targetLang, cfg.model, chunk[i], translated)
                result[chunk[i]] = translated
            }
            if (!matched) {
                lastErr = "E-PARSE"
            }
        }
        return BatchResult(result, errorCode = if (result.isEmpty()) lastErr else null)
    }

    /** Markdown 保结构翻译（用于 Release Notes；超长文本自动按安全段落边界分块） */
    suspend fun translateMarkdown(markdown: String, targetLang: String): MarkdownResult {
        if (markdown.isBlank()) return MarkdownResult(markdown)
        val cfg = activeCredentials() ?: return MarkdownResult(null, errorCode = "E-CFG")
        cache.get(targetLang, cfg.model, markdown)?.let { return MarkdownResult(it) }
        val systemPrompt = buildMarkdownSystemPrompt(targetLang)
        val chunks = splitMarkdownChunks(markdown, MARKDOWN_CHUNK_MAX_CHARS)
        if (chunks.size <= 1) {
            return when (val outcome = callChatCompletion(cfg, systemPrompt, markdown)) {
                is CallOutcome.Success -> {
                    cache.put(targetLang, cfg.model, markdown, outcome.text)
                    MarkdownResult(outcome.text)
                }
                is CallOutcome.Failure -> MarkdownResult(null, errorCode = outcome.code)
            }
        }
        val translatedParts = ArrayList<String>(chunks.size)
        for (part in chunks) {
            val cached = cache.get(targetLang, cfg.model, part)
            if (cached != null) {
                translatedParts.add(cached)
                continue
            }
            when (val outcome = callChatCompletion(cfg, systemPrompt, part)) {
                is CallOutcome.Success -> {
                    cache.put(targetLang, cfg.model, part, outcome.text)
                    translatedParts.add(outcome.text)
                }
                is CallOutcome.Failure -> return MarkdownResult(null, errorCode = outcome.code)
            }
        }
        val joined = translatedParts.joinToString("\n\n")
        cache.put(targetLang, cfg.model, markdown, joined)
        return MarkdownResult(joined)
    }

    /**
     * README HTML 块级逐段流式翻译：
     * 1) 命中缓存的块 0ms 立即通过 [onChunkTranslated] 回填；
     * 2) 其余块按 HTML 内容去重后，按约 1800 字符 / 5 块分批请求，每完成一批立即回调上屏并落盘缓存；
     * 3) 保留所有内联 HTML 标签（`<code>`/`<a>`/`<strong>` 等），不再把句子拆碎。
     */
    suspend fun translateHtmlBlocks(
        blocks: List<Pair<Int, String>>,
        targetLang: String,
        onChunkTranslated: suspend (Map<Int, String>) -> Unit,
    ): BlocksResult {
        if (blocks.isEmpty()) return BlocksResult(succeeded = false)
        val cfg = activeCredentials() ?: return BlocksResult(succeeded = false, errorCode = "E-CFG")

        val cachedHits = LinkedHashMap<Int, String>()
        val missingByHtml = LinkedHashMap<String, MutableList<Int>>()
        for ((id, html) in blocks) {
            if (html.isBlank()) continue
            val hit = cache.get(targetLang, cfg.model, html)
            if (hit != null) {
                cachedHits[id] = hit
            } else {
                missingByHtml.getOrPut(html) { ArrayList() }.add(id)
            }
        }
        var anySucceeded = false
        if (cachedHits.isNotEmpty()) {
            anySucceeded = true
            onChunkTranslated(cachedHits)
        }
        if (missingByHtml.isEmpty()) return BlocksResult(succeeded = anySucceeded)

        val uniqueMissing = missingByHtml.entries.toList()
        var lastErr: String? = null
        var idx = 0
        while (idx < uniqueMissing.size) {
            val chunk = ArrayList<Map.Entry<String, MutableList<Int>>>()
            var chars = 0
            while (idx < uniqueMissing.size && chunk.size < HTML_CHUNK_MAX_BLOCKS) {
                val next = uniqueMissing[idx]
                if (chunk.isNotEmpty() && chars + next.key.length > HTML_CHUNK_MAX_CHARS) break
                chunk.add(next)
                chars += next.key.length
                idx++
            }
            val payload = buildJsonObject {
                chunk.forEachIndexed { i, entry -> put(i.toString(), entry.key) }
            }.toString()
            val outcome = callChatCompletion(cfg, buildJsonMapPrompt(targetLang, isHtml = true), payload)
            if (outcome is CallOutcome.Failure) {
                lastErr = outcome.code
                if (isFatalError(outcome.code)) break
            } else {
                val parsed = parseIndexedJsonMap((outcome as CallOutcome.Success).text)
                if (parsed.isEmpty()) {
                    lastErr = "E-PARSE"
                    continue
                }
                val delivered = LinkedHashMap<Int, String>()
                chunk.forEachIndexed { i, (origHtml, ids) ->
                    val translated = parsed[i]?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEachIndexed
                    cache.put(targetLang, cfg.model, origHtml, translated)
                    for (id in ids) delivered[id] = translated
                }
                if (delivered.isNotEmpty()) {
                    anySucceeded = true
                    onChunkTranslated(delivered)
                } else {
                    lastErr = "E-PARSE"
                }
            }
        }
        return BlocksResult(succeeded = anySucceeded, errorCode = if (anySucceeded) null else lastErr)
    }

    private data class ActiveCreds(val baseUrl: String, val model: String, val apiKey: String)

    private suspend fun activeCredentials(): ActiveCreds? = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext null
        val cfg = configProvider()
        val url = cfg.baseUrl.trim().takeIf { it.isNotEmpty() } ?: return@withContext null
        val model = cfg.model.trim().takeIf { it.isNotEmpty() } ?: return@withContext null
        ActiveCreds(url, model, key)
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
        val endpoint = chatCompletionsUrl(creds.baseUrl) ?: return@withContext CallOutcome.Failure("E-URL")
        val modelKey = "${creds.baseUrl}|${creds.model}"
        val omitTemp = modelKey in noTemperatureModels
        val first = sendChatCompletion(endpoint, creds, systemPrompt, userContent, omitTemperature = omitTemp)
        if (first is ChatCompletionAttempt.RetryWithoutTemperature && !omitTemp) {
            noTemperatureModels += modelKey
            return@withContext sendChatCompletion(endpoint, creds, systemPrompt, userContent, omitTemperature = true).toOutcome()
        }
        first.toOutcome()
    }

    private sealed interface ChatCompletionAttempt {
        data class Done(val outcome: CallOutcome) : ChatCompletionAttempt
        data object RetryWithoutTemperature : ChatCompletionAttempt

        fun toOutcome(): CallOutcome = when (this) {
            is Done -> outcome
            RetryWithoutTemperature -> CallOutcome.Failure("HTTP 400")
        }
    }

    private suspend fun sendChatCompletion(
        endpoint: String,
        creds: ActiveCreds,
        systemPrompt: String,
        userContent: String,
        omitTemperature: Boolean,
    ): ChatCompletionAttempt {
        val body = buildJsonObject {
            put("model", creds.model)
            if (!omitTemperature) put("temperature", 0.2)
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

        return try {
            val request = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer ${creds.apiKey}")
                .header("Accept", "application/json")
                .post(body)
                .build()
            executeAsync(request, client) { response ->
                if (response.code == 400 && !omitTemperature) {
                    val rawBody = runCatching { response.body.string() }.getOrDefault("")
                    if (isUnsupportedParamError(extractErrorHint(rawBody))) {
                        return@executeAsync ChatCompletionAttempt.RetryWithoutTemperature
                    }
                    return@executeAsync ChatCompletionAttempt.Done(CallOutcome.Failure("HTTP 400"))
                }
                if (response.code !in 200..299) {
                    return@executeAsync ChatCompletionAttempt.Done(CallOutcome.Failure("HTTP ${response.code}"))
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
                    ChatCompletionAttempt.Done(CallOutcome.Failure("E-PARSE"))
                } else {
                    ChatCompletionAttempt.Done(CallOutcome.Success(content))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            ChatCompletionAttempt.Done(CallOutcome.Failure("E-KEY"))
        } catch (_: InterruptedIOException) {
            ChatCompletionAttempt.Done(CallOutcome.Failure("E-TIME"))
        } catch (_: IOException) {
            ChatCompletionAttempt.Done(CallOutcome.Failure("E-NET"))
        } catch (_: Exception) {
            ChatCompletionAttempt.Done(CallOutcome.Failure("E-TR"))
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
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (!cont.isActive) {
                    response.close()
                    return
                }
                try {
                    val result = response.use(read)
                    if (cont.isActive) cont.resume(result)
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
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
        internal const val MARKDOWN_CHUNK_MAX_CHARS = 3500

        private fun isFatalError(code: String?): Boolean =
            code in setOf("HTTP 401", "HTTP 403", "HTTP 404", "HTTP 429", "E-URL", "E-NET", "E-KEY", "E-CFG")

        internal fun extractErrorHint(rawBody: String): String {
            if (rawBody.isBlank()) return ""
            val parsed = runCatching {
                val err = json.parseToJsonElement(rawBody).jsonObject["error"]?.jsonObject
                listOfNotNull(
                    err?.get("code")?.jsonPrimitive?.contentOrNull,
                    err?.get("type")?.jsonPrimitive?.contentOrNull,
                    err?.get("param")?.jsonPrimitive?.contentOrNull,
                    err?.get("message")?.jsonPrimitive?.contentOrNull,
                ).joinToString(" ")
            }.getOrNull()
            return (parsed ?: rawBody.take(300)).lowercase(Locale.ROOT)
        }

        internal fun isUnsupportedParamError(hint: String): Boolean =
            hint.contains("max_tokens") || hint.contains("max_completion_tokens") || hint.contains("temperature")

        internal fun isModelNotFoundError(hint: String): Boolean =
            hint.contains("model_not_found") ||
                hint.contains("model not found") ||
                hint.contains("invalid model") ||
                (hint.contains("model") && (hint.contains("does not exist") || hint.contains("not exist") || hint.contains("unknown")))

        /** 按安全段落边界切分超长 Markdown，绝不在围栏代码块（``` / ~~~）中间截断。 */
        internal fun splitMarkdownChunks(markdown: String, maxChars: Int = MARKDOWN_CHUNK_MAX_CHARS): List<String> {
            val trimmed = markdown.trim()
            if (trimmed.length <= maxChars) return listOf(markdown)
            val lines = markdown.lines()
            val blocks = ArrayList<String>()
            val currentBlock = StringBuilder()
            var inFence = false
            var fenceChar = '`'
            for (line in lines) {
                val t = line.trimStart()
                if (t.startsWith("```") || t.startsWith("~~~")) {
                    val ch = t[0]
                    if (!inFence) {
                        inFence = true
                        fenceChar = ch
                    } else if (ch == fenceChar) {
                        inFence = false
                    }
                }
                if (!inFence && line.isBlank() && currentBlock.isNotEmpty()) {
                    blocks.add(currentBlock.toString())
                    currentBlock.setLength(0)
                } else {
                    if (currentBlock.isNotEmpty()) currentBlock.append('\n')
                    currentBlock.append(line)
                }
            }
            if (currentBlock.isNotEmpty()) blocks.add(currentBlock.toString())
            if (blocks.size <= 1) return listOf(markdown)

            val chunks = ArrayList<String>()
            val acc = StringBuilder()
            for (block in blocks) {
                if (acc.isNotEmpty() && acc.length + 2 + block.length > maxChars) {
                    chunks.add(acc.toString())
                    acc.setLength(0)
                }
                if (acc.isNotEmpty()) acc.append("\n\n")
                acc.append(block)
            }
            if (acc.isNotEmpty()) chunks.add(acc.toString())
            return chunks
        }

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

        private fun buildMarkdownSystemPrompt(targetLang: String): String = buildString {
            append("You are a concise technical translator for GitHub software projects. ")
            append("Translate the user's text naturally into ").append(languageName(targetLang)).append(". ")
            append("Preserve all Markdown syntax, fenced code blocks, inline code, URLs, and version numbers exactly. ")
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
