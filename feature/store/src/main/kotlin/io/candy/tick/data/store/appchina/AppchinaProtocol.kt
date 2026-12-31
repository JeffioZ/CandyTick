package io.candy.tick.data.store.appchina

import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreHttp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 应用汇网页查询协议：按包名搜索获取 versionCode，下载时从详情页提取直链。
 */
object AppchinaProtocol {
    const val WEB_BASE = "https://m.appchina.com"
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    private const val DOWNLOAD_GATEWAY_HOST = "mobile.d.appchina.com"
    private const val DOWNLOAD_CDN_HOST = "qn.yingyonghui.com"
    private const val DOWNLOAD_CDN_PATH_PREFIX = "/apk/"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val pkgVerRegex = Regex("""package_(\d+)(?:[./]|$)""")
    private val downloadRegex = Regex("""class="normal-down-btn"[^>]*href="([^"]+)"""")
    private val versionMetaRegex = Regex("""最新版本:</span>\s*<span class="fl">([^<]+)</span>""")
    private val versionFallbackRegex = Regex("""<span>\s*版本\s*([^<]+)</span>""")
    private val changeLogRegex = Regex("""App_Update">\s*<span>([\s\S]*?)</span>""")
    private val sizeRegex = Regex("""([\d,.]+)\s*([KMGT])B?""", RegexOption.IGNORE_CASE)
    private val htmlBreak = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val htmlTag = Regex("<[^>]+>")

    fun searchUrl(packageName: String): String =
        "$WEB_BASE/ajax/search/${java.net.URLEncoder.encode(packageName.trim(), Charsets.UTF_8.name())}/1"

    fun detailUrl(packageName: String): String =
        "$WEB_BASE/app/${java.net.URLEncoder.encode(packageName.trim(), Charsets.UTF_8.name())}"

    fun isDownloadGateway(url: String): Boolean {
        val parsed = url.trim().toHttpUrlOrNull() ?: return false
        return parsed.scheme == "https" &&
            parsed.host.equals(DOWNLOAD_GATEWAY_HOST, ignoreCase = true) &&
            parsed.port == 443 &&
            parsed.username.isEmpty() &&
            parsed.password.isEmpty()
    }

    /**
     * 应用汇下载网关（mobile.d.appchina.com）对 GET 返回 302 指向明文七牛 CDN（http://qn.yingyonghui.com/apk/...）。
     * 仅对白名单网关到白名单 CDN 的跳转做受限 HTTPS 升级，完整保留签名查询参数。
     */
    fun upgradeGatewayRedirect(gatewayUrl: String, location: String?): String? {
        if (!isDownloadGateway(gatewayUrl)) return null
        val target = location?.trim()?.takeIf { it.isNotEmpty() }?.toHttpUrlOrNull() ?: return null
        if (!target.host.equals(DOWNLOAD_CDN_HOST, ignoreCase = true) ||
            !target.encodedPath.startsWith(DOWNLOAD_CDN_PATH_PREFIX) ||
            target.username.isNotEmpty() ||
            target.password.isNotEmpty()
        ) return null
        return when {
            target.scheme == "http" && target.port == 80 ->
                target.newBuilder().scheme("https").port(443).build().toString()
            target.scheme == "https" && target.port == 443 ->
                target.toString()
            else -> null
        }
    }

    fun parseSearchMatch(rawJson: String, packageName: String): StoreReleaseInfo? {
        val resp = json.decodeFromString<SearchResp>(rawJson)
        for (item in resp.list) {
            if (!item.packageName.equals(packageName, ignoreCase = true) ||
                item.offShelf ||
                item.prePublish.equals("true", ignoreCase = true)
            ) continue
            val apkUrl = StoreHttp.upgradeToHttps(item.apkUrl)
            val versionCode = pkgVerRegex.find(apkUrl)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            if (versionCode <= 0L) continue
            return StoreReleaseInfo(
                storeId = StoreCatalog.ID_APPCHINA,
                versionCode = versionCode,
                versionName = versionCode.toString(),
                sizeBytes = parseSize(item.size),
                downloadUrl = apkUrl,
            )
        }
        return null
    }

    fun parseDetailPage(html: String, fallback: StoreReleaseInfo): StoreReleaseInfo {
        val extractedUrl = downloadRegex.find(html)?.groupValues?.get(1)
            ?.replace("&amp;", "&")
            ?.let(StoreHttp::upgradeToHttps)
        if (extractedUrl != null) {
            val detailVer = pkgVerRegex.find(extractedUrl)?.groupValues?.get(1)?.toLongOrNull()
            if (detailVer != null && detailVer != fallback.versionCode) {
                return fallback
            }
        }
        val url = extractedUrl
            ?.takeIf { pkgVerRegex.find(it)?.groupValues?.get(1)?.toLongOrNull() == fallback.versionCode }
            ?: fallback.downloadUrl
        val verName = versionMetaRegex.find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
            ?: versionFallbackRegex.find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
            ?: fallback.versionName
        val log = changeLogRegex.find(html)?.groupValues?.get(1)
            ?.replace(htmlBreak, "\n")
            ?.replace(htmlTag, "")
            ?.replace("&nbsp;", " ")
            ?.replace("&amp;", "&")
            ?.replace("&quot;", "\"")
            ?.replace("&#39;", "'")
            ?.replace("&lt;", "<")
            ?.replace("&gt;", ">")
            ?.trim()
            .orEmpty()
        return fallback.copy(
            versionName = verName,
            changelog = log.ifBlank { fallback.changelog },
            downloadUrl = url,
        )
    }

    private fun parseSize(raw: String): Long {
        val m = sizeRegex.find(raw.trim()) ?: return 0L
        val v = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return 0L
        val mul = when (m.groupValues[2].uppercase()) {
            "K" -> 1024.0
            "M" -> 1024.0 * 1024
            "G" -> 1024.0 * 1024 * 1024
            "T" -> 1024.0 * 1024 * 1024 * 1024
            else -> 1.0
        }
        return (v * mul).toLong()
    }

    @Serializable
    private data class SearchResp(val list: List<SearchItem> = emptyList())

    @Serializable
    private data class SearchItem(
        val packageName: String = "",
        val size: String = "",
        val apkUrl: String = "",
        val offShelf: Boolean = false,
        val prePublish: String = "false",
    )
}
