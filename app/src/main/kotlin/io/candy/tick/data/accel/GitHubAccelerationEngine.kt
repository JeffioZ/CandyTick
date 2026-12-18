package io.candy.tick.data.accel

import android.os.SystemClock
import io.candy.tick.data.AppStateStore
import io.candy.tick.data.model.AccelNode
import io.candy.tick.data.model.AccelNodeSource
import io.candy.tick.data.model.AccelRoutingMode
import io.candy.tick.data.model.AccelScope
import io.candy.tick.data.model.GitHubAccelerationPreferences
import io.candy.tick.data.model.normalizeAccelNodeUrl
import io.candy.tick.data.model.parseAccelJsonUrls
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

enum class AccelProbeStatus {
    UNTESTED,
    AVAILABLE,
    TIMEOUT,
    BLOCKED,
    COOLING,
}

data class AccelProbeResult(
    val status: AccelProbeStatus = AccelProbeStatus.UNTESTED,
    val latencyMs: Int? = null,
    val testedAtMs: Long = 0L,
)

data class AccelRuntimeState(
    val testing: Boolean = false,
    val testDone: Int = 0,
    val testTotal: Int = 0,
    val hasEverTested: Boolean = false,
    val directProbe: AccelProbeResult = AccelProbeResult(),
    val nodeProbes: Map<String, AccelProbeResult> = emptyMap(),
    val cooldownUntilMs: Map<String, Long> = emptyMap(),
) {
    fun effectiveProbe(nodeId: String, nowMs: Long = SystemClock.elapsedRealtime()): AccelProbeResult {
        val cooldown = cooldownUntilMs[nodeId]
        if (cooldown != null && cooldown > nowMs) {
            return AccelProbeResult(status = AccelProbeStatus.COOLING, latencyMs = null)
        }
        return nodeProbes[nodeId] ?: AccelProbeResult()
    }
}

/**
 * GitHub 公开静态资源与安装包加速引擎（App 级单例）：
 * - 严格白名单：仅代理 `github.com`（/releases/download/、/raw/、/archive/）与 `raw.githubusercontent.com`；
 * - 严禁代理 `api.github.com`、任何携带 `Authorization` 头的请求、302 签名域及应用商店链接；
 * - 使用 `GET + Range: bytes=0-511` 真实探针防假 80ms 与异常 HTML 页；
 * - 运行时下载/加载失败自动顺延并触发 10 分钟临时冷却。
 */
class GitHubAccelerationEngine internal constructor(
    private val prefsProvider: () -> GitHubAccelerationPreferences,
    private val scope: CoroutineScope,
    baseClient: OkHttpClient,
    private val clockMs: () -> Long = SystemClock::elapsedRealtime,
) {
    constructor(
        stateStore: AppStateStore,
        scope: CoroutineScope,
        baseClient: OkHttpClient,
    ) : this(
        prefsProvider = { stateStore.state.value.settings.githubAccel },
        scope = scope,
        baseClient = baseClient,
    )

    private val probeClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(PROBE_TIMEOUT_MS + 1_000L, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    private val subscriptionClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private val _runtime = MutableStateFlow(AccelRuntimeState())
    val runtime: StateFlow<AccelRuntimeState> = _runtime.asStateFlow()

    @Volatile
    private var speedTestJob: Job? = null

    fun currentPrefs(): GitHubAccelerationPreferences = prefsProvider()

    /** 根据当前偏好与实时测速状态返回当前最快的已启用可用节点（供设置入口摘要、直连对照条与选路复用）。 */
    fun fastestAvailableNode(
        prefs: GitHubAccelerationPreferences = currentPrefs(),
        rt: AccelRuntimeState = _runtime.value,
        nowMs: Long = clockMs(),
    ): Pair<AccelNode, Int>? = prefs.nodes
        .asSequence()
        .filter { it.enabled }
        .mapNotNull { node ->
            val probe = rt.effectiveProbe(node.id, nowMs)
            val ms = probe.latencyMs
            if (probe.status == AccelProbeStatus.AVAILABLE && ms != null) node to ms else null
        }
        .minByOrNull { it.second }

    /** 返回供 UI 展示排序后的节点列表（已启用可用按延迟升序 → 未测/冷却 → 已禁用 → 超时/拦截）。 */
    fun orderedNodesForDisplay(
        prefs: GitHubAccelerationPreferences = currentPrefs(),
        rt: AccelRuntimeState = _runtime.value,
        nowMs: Long = clockMs(),
    ): List<AccelNode> {
        if (!rt.hasEverTested && rt.nodeProbes.isEmpty() && rt.cooldownUntilMs.isEmpty()) {
            return prefs.nodes
        }
        return prefs.nodes.withIndex().sortedWith(
            compareBy<IndexedValue<AccelNode>>(
                { (_, node) ->
                    val probe = rt.effectiveProbe(node.id, nowMs)
                    when {
                        node.enabled && probe.status == AccelProbeStatus.AVAILABLE -> 0
                        node.enabled && probe.status == AccelProbeStatus.UNTESTED -> 1
                        node.enabled && probe.status == AccelProbeStatus.COOLING -> 2
                        !node.enabled && probe.status == AccelProbeStatus.AVAILABLE -> 3
                        !node.enabled && probe.status == AccelProbeStatus.UNTESTED -> 4
                        node.enabled -> 5
                        else -> 6
                    }
                },
                { (_, node) ->
                    rt.effectiveProbe(node.id, nowMs).latencyMs ?: Int.MAX_VALUE
                },
                { (idx, _) -> idx },
            ),
        ).map { it.value }
    }

    /** 计算某次请求应依次尝试的加速节点列表（空列表表示直接直连）。 */
    fun candidateNodesForRequest(
        prefs: GitHubAccelerationPreferences = currentPrefs(),
        rt: AccelRuntimeState = _runtime.value,
        nowMs: Long = clockMs(),
    ): List<AccelNode> {
        if (!prefs.enabled) return emptyList()
        return when (prefs.routingMode) {
            AccelRoutingMode.FIXED_NODE -> {
                val fixed = prefs.nodes.find { it.id == prefs.fixedNodeId }
                    ?: fastestAvailableNode(prefs, rt, nowMs)?.first
                    ?: prefs.nodes.firstOrNull { it.enabled }
                listOfNotNull(fixed)
            }
            AccelRoutingMode.AUTO_FASTEST -> {
                val enabled = prefs.nodes.filter { it.enabled }
                if (enabled.isEmpty()) return emptyList()
                val available = enabled
                    .mapNotNull { n ->
                        val p = rt.effectiveProbe(n.id, nowMs)
                        if (p.status == AccelProbeStatus.AVAILABLE && p.latencyMs != null) n to p.latencyMs else null
                    }
                    .sortedBy { it.second }
                    .map { it.first }
                val untested = enabled.filter { rt.effectiveProbe(it.id, nowMs).status == AccelProbeStatus.UNTESTED }
                val healthy = available + untested
                if (healthy.isNotEmpty()) {
                    healthy
                } else {
                    // 全部都在冷却或已测失败：优先尝试冷却中的节点，仍不阻塞用户
                    enabled.filter { rt.effectiveProbe(it.id, nowMs).status == AccelProbeStatus.COOLING }
                }
            }
        }
    }

    /** 首次开启总开关且从未测速过时，自动触发一次并发测速。 */
    fun triggerAutoTestIfFirstEnable() {
        val rt = _runtime.value
        if (!rt.hasEverTested && !rt.testing) {
            startSpeedTest()
        }
    }

    fun startSpeedTest() {
        if (_runtime.value.testing) return
        val nodes = currentPrefs().nodes
        val total = nodes.size + 1
        _runtime.update {
            it.copy(
                testing = true,
                testDone = 0,
                testTotal = total,
                hasEverTested = true,
                cooldownUntilMs = emptyMap(),
            )
        }
        val job = scope.launch(Dispatchers.IO) {
            try {
                val semaphore = Semaphore(PROBE_CONCURRENCY)
                coroutineScope {
                    val directDeferred = async {
                        semaphore.withPermit {
                            val res = probeUrl(PROBE_TARGET_URL)
                            _runtime.update { cur ->
                                cur.copy(
                                    directProbe = res,
                                    testDone = (cur.testDone + 1).coerceAtMost(cur.testTotal),
                                )
                            }
                        }
                    }
                    val nodeDeferreds = nodes.map { node ->
                        async {
                            semaphore.withPermit {
                                val target = buildAcceleratedUrl(node.url, PROBE_TARGET_URL)
                                val res = probeUrl(target)
                                _runtime.update { cur ->
                                    cur.copy(
                                        nodeProbes = cur.nodeProbes + (node.id to res),
                                        testDone = (cur.testDone + 1).coerceAtMost(cur.testTotal),
                                    )
                                }
                            }
                        }
                    }
                    directDeferred.await()
                    nodeDeferreds.awaitAll()
                }
            } finally {
                _runtime.update { it.copy(testing = false) }
            }
        }
        speedTestJob = job
        job.invokeOnCompletion {
            if (speedTestJob === job) speedTestJob = null
        }
    }

    fun stopSpeedTest() {
        speedTestJob?.cancel()
        speedTestJob = null
        _runtime.update { it.copy(testing = false) }
    }

    suspend fun testSingleNode(nodeId: String): AccelProbeResult = withContext(Dispatchers.IO) {
        val node = currentPrefs().nodes.find { it.id == nodeId } ?: return@withContext AccelProbeResult()
        _runtime.update { it.copy(cooldownUntilMs = it.cooldownUntilMs - nodeId) }
        val res = probeUrl(buildAcceleratedUrl(node.url, PROBE_TARGET_URL))
        _runtime.update {
            it.copy(
                hasEverTested = true,
                nodeProbes = it.nodeProbes + (nodeId to res),
            )
        }
        res
    }

    fun reportNodeSuccess(nodeId: String) {
        _runtime.update { cur ->
            if (nodeId !in cur.cooldownUntilMs) cur
            else cur.copy(cooldownUntilMs = cur.cooldownUntilMs - nodeId)
        }
    }

    /** 编辑节点 URL 后清空该节点的历史测速与冷却状态，避免旧地址故障态残留。 */
    fun clearNodeRuntime(nodeId: String) {
        _runtime.update { cur ->
            if (nodeId !in cur.nodeProbes && nodeId !in cur.cooldownUntilMs) cur
            else cur.copy(
                nodeProbes = cur.nodeProbes - nodeId,
                cooldownUntilMs = cur.cooldownUntilMs - nodeId,
            )
        }
    }

    internal fun setProbeResultForTest(nodeId: String, result: AccelProbeResult) {
        _runtime.update { cur -> cur.copy(hasEverTested = true, nodeProbes = cur.nodeProbes + (nodeId to result)) }
    }

    fun reportNodeFailure(nodeId: String, blockedHtml: Boolean = false) {
        val now = clockMs()
        _runtime.update { cur ->
            if (blockedHtml) {
                cur.copy(
                    nodeProbes = cur.nodeProbes + (nodeId to AccelProbeResult(AccelProbeStatus.BLOCKED, null, now)),
                    cooldownUntilMs = cur.cooldownUntilMs - nodeId,
                )
            } else {
                cur.copy(
                    cooldownUntilMs = cur.cooldownUntilMs + (nodeId to (now + COOLDOWN_MS)),
                )
            }
        }
    }

    /** 拉取远程 JSON 订阅源（仅解析结构化 JSON 并校验 HTTPS 域名，绝不执行脚本）。 */
    suspend fun fetchRemoteSubscription(rawUrl: String): Result<List<AccelNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawUrl.trim()
            require(trimmed.startsWith("https://", ignoreCase = true)) { "Subscription URL must use HTTPS" }
            val parsedUrl = trimmed.toHttpUrlOrNull() ?: throw IllegalArgumentException("Invalid subscription URL")
            val request = Request.Builder().url(parsedUrl).get().build()
            subscriptionClient.newCall(request).execute().use { response ->
                require(response.isSuccessful) { "HTTP ${response.code}" }
                val contentType = response.header("Content-Type").orEmpty()
                require(!contentType.startsWith("text/html", ignoreCase = true)) { "Unexpected HTML response" }
                val contentLength = response.body.contentLength()
                require(contentLength <= MAX_SUBSCRIPTION_BYTES) { "Subscription payload too large" }
                val bodyBytes = readBoundedBytes(response.body.byteStream(), MAX_SUBSCRIPTION_BYTES)
                    ?: throw IllegalArgumentException("Subscription payload too large")
                val bodyText = bodyBytes.toString(Charsets.UTF_8)
                val urls = parseAccelJsonUrls(bodyText)
                    ?.mapNotNull(::normalizeAccelNodeUrl)
                    ?.distinct()
                    .orEmpty()
                require(urls.isNotEmpty()) { "No valid HTTPS nodes in JSON" }
                urls.map { url ->
                    AccelNode(
                        id = "sub_${UUID.nameUUIDFromBytes(url.toByteArray(Charsets.UTF_8))}",
                        url = url,
                        source = AccelNodeSource.SUBSCRIPTION,
                        enabled = true,
                    )
                }
            }
        }
    }

    /**
     * 供 Coil 图片加载与 RulesUpdater 复用的透明加速拦截器：
     * - 仅拦截白名单内的 GET 请求（且不含 Authorization）；
     * - 按节点优先级依次尝试，拦截非预期的 text/html 响应并顺延下一个节点；
     * - 节点全失败时按 `fallbackToDirect` 决定是否回退直连。
     */
    fun interceptor(): Interceptor = Interceptor { chain ->
        val original = chain.request()
        if (original.method != "GET" ||
            !isAcceleratableUrl(original.url, hasAuthHeader = original.header("Authorization") != null)
        ) {
            return@Interceptor chain.proceed(original)
        }
        val prefs = currentPrefs()
        if (!prefs.enabled || prefs.scope != AccelScope.ALL) {
            return@Interceptor chain.proceed(original)
        }
        val candidates = candidateNodesForRequest(prefs)
        if (candidates.isEmpty()) {
            return@Interceptor chain.proceed(original)
        }
        val originalUrlStr = original.url.toString()
        var lastException: IOException? = null
        var lastBadResponse: Response? = null
        val maxAttempts = candidates.take(MAX_INTERCEPTOR_ATTEMPTS)
        for (node in maxAttempts) {
            val accelUrl = buildAcceleratedUrl(node.url, originalUrlStr).toHttpUrlOrNull() ?: continue
            val accelReq = original.newBuilder().url(accelUrl).build()
            try {
                val resp = chain.proceed(accelReq)
                val isHtml = resp.header("Content-Type")?.startsWith("text/html", ignoreCase = true) == true
                if ((resp.isSuccessful || resp.code == 304) && !isHtml) {
                    reportNodeSuccess(node.id)
                    lastBadResponse?.close()
                    return@Interceptor resp
                }
                // 404 可能是上游资源本身不存在，不直接将健康节点打入 10 分钟冷却，仍继续顺延或回退直连确认
                if (isHtml || resp.code != 404) {
                    reportNodeFailure(node.id, blockedHtml = isHtml)
                }
                lastBadResponse?.close()
                lastBadResponse = resp
            } catch (e: IOException) {
                reportNodeFailure(node.id, blockedHtml = false)
                lastException = e
            }
        }
        if (prefs.fallbackToDirect) {
            lastBadResponse?.close()
            return@Interceptor chain.proceed(original)
        }
        lastBadResponse?.let { return@Interceptor it }
        throw lastException ?: IOException("All GitHub acceleration nodes failed")
    }

    private fun probeUrl(url: String): AccelProbeResult {
        val parsed = url.toHttpUrlOrNull() ?: return AccelProbeResult(AccelProbeStatus.BLOCKED)
        val req = Request.Builder()
            .url(parsed)
            .header("Range", "bytes=0-511")
            .header("Cache-Control", "no-cache")
            .get()
            .build()
        val startMs = clockMs()
        return try {
            probeClient.newCall(req).execute().use { resp ->
                val elapsed = (clockMs() - startMs).toInt().coerceAtLeast(1)
                val contentType = resp.header("Content-Type").orEmpty()
                if (contentType.startsWith("text/html", ignoreCase = true)) {
                    return AccelProbeResult(AccelProbeStatus.BLOCKED, null, clockMs())
                }
                if (resp.code != 200 && resp.code != 206) {
                    return AccelProbeResult(AccelProbeStatus.TIMEOUT, null, clockMs())
                }
                val bytes = readPrefixBytes(resp.body.byteStream(), PROBE_MAX_READ_BYTES)
                if (bytes.isEmpty() || !bytes.toString(Charsets.UTF_8).contains(PROBE_EXPECTED_MARKER)) {
                    return AccelProbeResult(AccelProbeStatus.BLOCKED, null, clockMs())
                }
                AccelProbeResult(AccelProbeStatus.AVAILABLE, elapsed, clockMs())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            AccelProbeResult(AccelProbeStatus.TIMEOUT, null, clockMs())
        }
    }

    companion object {
        private const val PROBE_TARGET_URL = "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/LICENSE"
        private const val PROBE_EXPECTED_MARKER = "GNU GENERAL PUBLIC LICENSE"
        private const val PROBE_TIMEOUT_MS = 5_000L
        private const val PROBE_CONCURRENCY = 4
        private const val COOLDOWN_MS = 10L * 60 * 1000
        private const val MAX_SUBSCRIPTION_BYTES = 512 * 1024
        private const val PROBE_MAX_READ_BYTES = 4096
        private const val MAX_INTERCEPTOR_ATTEMPTS = 3

        /** API 29+ 兼容的限长读取：超过 maxBytes 立即停止并返回 null，防止大响应体 OOM。 */
        internal fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
            val out = ByteArrayOutputStream(minOf(maxBytes, 8192))
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        /** 读取至多 maxBytes 前缀字节（用于探针校验，防止忽略 Range 的大文件 OOM）。 */
        internal fun readPrefixBytes(input: InputStream, maxBytes: Int): ByteArray {
            val out = ByteArrayOutputStream(minOf(maxBytes, 4096))
            val buf = ByteArray(1024)
            var remaining = maxBytes
            while (remaining > 0) {
                val n = input.read(buf, 0, minOf(buf.size, remaining))
                if (n < 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
            return out.toByteArray()
        }

        /**
         * 严格域名白名单：
         * - 仅允许 `raw.githubusercontent.com`；
         * - 或 `github.com` 下的 `/releases/download/`、`/raw/`、`/archive/` 公开静态路径；
         * - 拒绝任何携带 Authorization 请求头、api.github.com、302 签名域及第三方商店域。
         */
        fun isAcceleratableUrl(url: HttpUrl, hasAuthHeader: Boolean): Boolean {
            if (hasAuthHeader || !url.isHttps) return false
            val host = url.host.lowercase()
            if (host == "raw.githubusercontent.com") return true
            if (host != "github.com") return false
            val segments = url.pathSegments
            if (segments.size < 4) return false
            val section = segments[2]
            return when (section) {
                "releases" -> segments.size >= 5 && segments[3] == "download"
                "raw", "archive" -> true
                else -> false
            }
        }

        fun buildAcceleratedUrl(nodePrefix: String, originalUrl: String): String =
            "${nodePrefix.trimEnd('/')}/$originalUrl"
    }
}
