package io.candy.tick.data.store.lenovo

import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.StoreCatalog
import java.net.URLEncoder

/**
 * 联想应用商店网页查询协议：按包名拉取移动详情页解析版本号与体积，下载入口按包名 302 到签名直链。
 */
object LenovoProtocol {
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    private const val DETAIL_BASE = "https://3g.lenovomm.com/redsea/"
    private const val DOWNLOAD_BASE = "https://3g.lenovomm.com/w3g/yydownload/"

    private val detailVersionCodeRegex = Regex("""dlvc=(\d+)""")
    private val detailSizeRegex = Regex("""dlsize=(\d+)""")
    private val detailNameRegex = Regex("""dlname=([^&"']+)""")
    private val detailVersionNameRegex = Regex("""当前版本：</span>\s*<span class="text">\s*([^<]+?)\s*</span>""")
    private val numericHtmlEntityRegex = Regex("&#(x?)([0-9A-Fa-f]+);")

    fun detailUrl(packageName: String): String =
        DETAIL_BASE + URLEncoder.encode(packageName.trim(), Charsets.UTF_8.name())

    fun downloadUrl(packageName: String): String =
        "$DOWNLOAD_BASE${URLEncoder.encode(packageName.trim(), Charsets.UTF_8.name())}/17071"

    fun parseDetailPage(html: String, packageName: String): StoreReleaseInfo? {
        val versionCode = detailVersionCodeRegex.find(html)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        if (versionCode <= 0L) return null
        val name = detailNameRegex.find(html)?.groupValues?.get(1)?.trim().orEmpty()
        if (name.isEmpty()) return null
        val versionName = detailVersionNameRegex.find(html)?.groupValues?.get(1)
            ?.trim()
            ?.let(::decodeHtmlEntities)
            .orEmpty()
            .ifBlank { versionCode.toString() }
        val sizeBytes = detailSizeRegex.find(html)?.groupValues?.get(1)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        return StoreReleaseInfo(
            storeId = StoreCatalog.ID_LENOVO,
            versionCode = versionCode,
            versionName = versionName,
            sizeBytes = sizeBytes,
            downloadUrl = downloadUrl(packageName),
        )
    }

    internal fun decodeHtmlEntities(value: String): String {
        val named = value
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        return numericHtmlEntityRegex.replace(named) { match ->
            val radix = if (match.groupValues[1].isEmpty()) 10 else 16
            val code = match.groupValues[2].toIntOrNull(radix)
            code?.takeIf { it in 0..0x10FFFF }?.let { cp ->
                if (cp <= 0xFFFF) {
                    cp.toChar().toString()
                } else {
                    val adjusted = cp - 0x10000
                    charArrayOf(
                        ((adjusted ushr 10) + 0xD800).toChar(),
                        ((adjusted and 0x3FF) + 0xDC00).toChar(),
                    ).concatToString()
                }
            } ?: match.value
        }
    }
}
