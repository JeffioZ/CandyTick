package io.candy.tick.data.model

import java.net.URI
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
enum class AccelRoutingMode { AUTO_FASTEST, FIXED_NODE }

@Serializable
enum class AccelScope { ALL, DOWNLOADS_ONLY }

@Serializable
enum class AccelNodeSource { BUILT_IN, CUSTOM, SUBSCRIPTION }

@Serializable
data class AccelNode(
    val id: String,
    val url: String,
    val source: AccelNodeSource,
    val enabled: Boolean = true,
) {
    val host: String
        get() = runCatching { URI(url).host?.lowercase(Locale.US) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: url.removePrefix("https://").substringBefore('/')
}

@Serializable
data class GitHubAccelerationPreferences(
    val enabled: Boolean = false,
    val scope: AccelScope = AccelScope.ALL,
    val routingMode: AccelRoutingMode = AccelRoutingMode.AUTO_FASTEST,
    val fallbackToDirect: Boolean = true,
    val fixedNodeId: String? = null,
    val subscriptionUrl: String = "",
    val nodes: List<AccelNode> = defaultBuiltInAccelNodes(),
    val builtInRevision: Int = 0,
) {
    /** 预置节点是否与出厂默认状态完全一致（用于「恢复默认节点」防空弹确认框）。 */
    fun isBuiltInAtDefault(): Boolean {
        val defaults = defaultBuiltInAccelNodes()
        val currentById = nodes.associateBy { it.id }
        return defaults.all { def ->
            val cur = currentById[def.id]
            cur != null && cur.url == def.url && cur.enabled == def.enabled && cur.source == AccelNodeSource.BUILT_IN
        } && nodes.count { it.source == AccelNodeSource.BUILT_IN } == defaults.size
    }

    /** 是否需要自动将旧版预置节点迁移到当前最新内置列表。 */
    fun needsBuiltInMigration(): Boolean = builtInRevision < CURRENT_BUILTIN_ACCEL_REVISION

    /**
     * 平滑升级旧版内置节点列表：
     * - 保留用户自定义与远程订阅节点；
     * - 保留同域名（含旧 *.gh-proxy.com → *.gh-proxy.org 升级）已配置过的开关状态；
     * - 自动清理失效的 fixedNodeId。
     */
    fun withMigratedBuiltInNodes(): GitHubAccelerationPreferences {
        if (!needsBuiltInMigration()) return this
        if (isBuiltInAtDefault()) return copy(builtInRevision = CURRENT_BUILTIN_ACCEL_REVISION)
        val oldBuiltInEnabledByUrl = nodes
            .filter { it.source == AccelNodeSource.BUILT_IN }
            .associate { it.url to it.enabled }
        val nonBuiltIn = nodes.filter { it.source != AccelNodeSource.BUILT_IN }
        val freshBuiltIn = defaultBuiltInAccelNodes().map { def ->
            val preservedEnabled = oldBuiltInEnabledByUrl[def.url]
                ?: oldBuiltInEnabledByUrl[def.url.replace(".gh-proxy.org/", ".gh-proxy.com/")]
                ?: true
            def.copy(enabled = preservedEnabled)
        }
        val oldFixedUrl = fixedNodeId?.let { id -> nodes.find { it.id == id }?.url }
        val builtInUrls = freshBuiltIn.map { it.url }.toSet()
        val dedupedNonBuiltIn = nonBuiltIn.filterNot { it.url in builtInUrls }
        val nextNodes = dedupedNonBuiltIn + freshBuiltIn
        val nextFixed = remapFixedNodeId(oldFixedUrl, nextNodes)
        return copy(
            nodes = nextNodes,
            fixedNodeId = nextFixed,
            builtInRevision = CURRENT_BUILTIN_ACCEL_REVISION,
        )
    }

    /** 保留用户手动添加的自定义与订阅节点，仅重置预置节点及其启用状态。 */
    fun withRestoredBuiltInNodes(): GitHubAccelerationPreferences {
        val oldFixedUrl = fixedNodeId?.let { id -> nodes.find { it.id == id }?.url }
        val nonBuiltIn = nodes.filter { it.source != AccelNodeSource.BUILT_IN }
        val restoredBuiltIn = defaultBuiltInAccelNodes()
        val builtInUrls = restoredBuiltIn.map { it.url }.toSet()
        val dedupedNonBuiltIn = nonBuiltIn.filterNot { it.url in builtInUrls }
        val nextNodes = dedupedNonBuiltIn + restoredBuiltIn
        return copy(
            nodes = nextNodes,
            fixedNodeId = remapFixedNodeId(oldFixedUrl, nextNodes),
            builtInRevision = CURRENT_BUILTIN_ACCEL_REVISION,
        )
    }

    private fun remapFixedNodeId(oldFixedUrl: String?, nextNodes: List<AccelNode>): String? {
        if (fixedNodeId == null) return null
        if (oldFixedUrl != null) {
            val upgradedUrl = oldFixedUrl.replace(".gh-proxy.com/", ".gh-proxy.org/")
            val matched = nextNodes.find { it.url == oldFixedUrl }
                ?: nextNodes.find { it.url == upgradedUrl }
            if (matched != null) return matched.id
        }
        return nextNodes.firstOrNull { it.enabled }?.id ?: nextNodes.firstOrNull()?.id
    }
}

const val CURRENT_BUILTIN_ACCEL_REVISION = 2

/**
 * 精选内置公益加速节点（实测筛选，剔除已失效、返回 HTML 广告页及长期 403/429 的节点）：
 * - 直接指向 *.gh-proxy.org 省去一次 302 跳转，并补充社区稳定节点 tvv.tw / gh.nxnow.top；
 * - 全部仅用于公开安装包与静态资源，安装前仍由本机校验签名。
 */
private val BUILT_IN_ACCEL_URLS = listOf(
    "https://edgeone.gh-proxy.org/",
    "https://hk.gh-proxy.org/",
    "https://cdn.gh-proxy.org/",
    "https://gh-proxy.com/",
    "https://gh-proxy.org/",
    "https://gh.monlor.com/",
    "https://tvv.tw/",
    "https://ghproxy.vip/",
    "https://gh.nxnow.top/",
)

fun defaultBuiltInAccelNodes(): List<AccelNode> = BUILT_IN_ACCEL_URLS.mapIndexed { idx, url ->
    AccelNode(
        id = "builtin_${idx + 1}",
        url = url,
        source = AccelNodeSource.BUILT_IN,
        enabled = true,
    )
}

/** 校验加速节点或订阅源主机名是否为非本地公网地址（拒绝 localhost、内网/回环/链路本地 IP）。 */
fun isPublicAccelHost(rawHost: String): Boolean {
    val host = rawHost.trim().lowercase(Locale.US).removePrefix("[").removeSuffix("]")
    if (host.isEmpty()) return false
    if (host == "localhost" || host.endsWith(".local") || host.endsWith(".localhost")) return false
    // IPv6 字面量（含回环 ::1、ULA fc00::/7、链路本地 fe80::/10、IPv4 映射 ::ffff:...）
    if (':' in host) {
        if (host == "::" || host == "::1" || host.startsWith("fe80:") ||
            host.startsWith("fc") || host.startsWith("fd") || host.startsWith("::ffff:")
        ) return false
        return true
    }
    if (!host.contains('.')) return false
    // IPv4 字面量
    val parts = host.split('.')
    if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
        val a = parts[0].toInt()
        val b = parts[1].toInt()
        if (a == 0 || a == 10 || a == 127) return false
        if (a == 169 && b == 254) return false
        if (a == 172 && b in 16..31) return false
        if (a == 192 && b == 168) return false
        if (a == 100 && b in 64..127) return false
    }
    return true
}

/**
 * 校验并规范化加速节点前缀 URL：
 * - 仅接受 https:// 与合法非本地公网主机名；
 * - 拒绝 query / fragment / 用户凭据；
 * - 统一规范化为以 `/` 结尾。
 */
fun normalizeAccelNodeUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || !trimmed.startsWith("https://", ignoreCase = true)) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (!uri.userInfo.isNullOrEmpty() || !uri.query.isNullOrEmpty() || !uri.fragment.isNullOrEmpty()) return null
    val host = uri.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return null
    if (!isPublicAccelHost(host)) return null
    val portPart = if (uri.port in 1..65535 && uri.port != 443) ":${uri.port}" else ""
    val rawPath = uri.rawPath.orEmpty()
    val normalizedPath = when {
        rawPath.isEmpty() || rawPath == "/" -> "/"
        rawPath.endsWith("/") -> rawPath
        else -> "$rawPath/"
    }
    return "https://$host$portPart$normalizedPath"
}

/**
 * 解析批量粘贴文本或导入文件（支持 JSON 数组 / 对象中的 urls/nodes/lines/mirrors 字段，以及按行/逗号分隔的纯文本）。
 */
fun parseAccelNodeInputs(rawText: String): Pair<List<String>, Int> {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) return emptyList<String>() to 0
    val candidates = if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
        parseAccelJsonUrls(trimmed) ?: splitPlainAccelLines(trimmed)
    } else {
        splitPlainAccelLines(trimmed)
    }
    val valid = LinkedHashSet<String>()
    var skipped = 0
    for (item in candidates) {
        val normalized = normalizeAccelNodeUrl(item)
        if (normalized == null || !valid.add(normalized)) {
            skipped++
        }
    }
    return valid.toList() to skipped
}

private fun splitPlainAccelLines(text: String): List<String> = text
    .split('\n', '\r', ',', ';')
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("#") }

fun parseAccelJsonUrls(jsonText: String): List<String>? {
    val element = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull() ?: return null
    return when (element) {
        is JsonArray -> extractUrlsFromArray(element)
        is JsonObject -> {
            val listKeys = listOf("nodes", "lines", "mirrors", "urls", "proxies", "data")
            for (key in listKeys) {
                val arr = element[key] as? JsonArray ?: continue
                return extractUrlsFromArray(arr)
            }
            null
        }
        else -> null
    }
}

private fun extractUrlsFromArray(array: JsonArray): List<String> = buildList {
    for (item in array) {
        when (item) {
            is JsonPrimitive -> item.contentOrNull?.let(::add)
            is JsonObject -> {
                val url = (item["url"] as? JsonPrimitive)?.contentOrNull
                    ?: (item["prefix"] as? JsonPrimitive)?.contentOrNull
                    ?: (item["baseUrl"] as? JsonPrimitive)?.contentOrNull
                    ?: (item["host"] as? JsonPrimitive)?.contentOrNull?.let { h ->
                        if (h.startsWith("https://", ignoreCase = true)) h else "https://$h/"
                    }
                if (!url.isNullOrBlank()) add(url)
            }
            else -> Unit
        }
    }
}
