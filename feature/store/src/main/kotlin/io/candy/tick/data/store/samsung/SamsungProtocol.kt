package io.candy.tick.data.store.samsung

import android.os.Build
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDevice
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreResponseException
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.TreeMap
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 三星应用商店 XML 协议：节点发现（countrySearchEx / 2300）、批量检查更新（getUpdateList / 2389）与下载解析（downloadEx2 / 2311）。
 */
object SamsungProtocol {

    const val ENDPOINT_BASE = "https://cn-ms.galaxyappstore.com/ods.as"
    const val REQ_COUNTRY_SEARCH = "2300"
    const val REQ_UPDATE_LIST = "2389"
    const val REQ_DOWNLOAD = "2311"
    const val REQ_DOWNLOAD_RESTORE = "2316"
    const val REQ_TENCENT_DOWNLOAD_INFO = "2801"
    const val REQ_TENCENT_CREATE_ORDER = "3013"
    const val BATCH_SIZE = 120

    private const val STDUK_SALT = "kjk3syk6wkj5"
    private const val TX_SALT = "GalaxyApps"
    // 三星国区 ODC 的 transactionId 使用东八区（UTC+8）日期与小时窗口。
    private val cstOffset: ZoneOffset = ZoneOffset.ofHours(8)
    private val dayFmt = DateTimeFormatter.ofPattern("d").withZone(cstOffset)
    private val hourFmt = DateTimeFormatter.ofPattern("yyyyMMddHH").withZone(cstOffset)

    fun endpointUrl(reqId: String, baseUrl: String = ENDPOINT_BASE): String =
        baseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.setQueryParameter("reqId", reqId)
            ?.setQueryParameter("ot", "01")
            ?.setQueryParameter("ct", "B")
            ?.build()
            ?.toString()
            ?: "$baseUrl?reqId=$reqId&ot=01&ct=B"

    fun computeStduk(installId: String): String = sha256Hex(installId + STDUK_SALT)

    fun computeTransactionId(stduk: String, epochMillis: Long = System.currentTimeMillis()): String {
        val instant = Instant.ofEpochMilli(epochMillis)
        val day = dayFmt.format(instant)
        val hour = hourFmt.format(instant)
        return day + sha256Hex(stduk + hour + TX_SALT).take(7)
    }

    fun buildCountrySearchXml(
        installId: String,
        epochMillis: Long = System.currentTimeMillis(),
    ): String {
        val stduk = computeStduk(installId)
        return buildEnvelope(
            reqId = REQ_COUNTRY_SEARCH,
            name = "countrySearchEx",
            installId = installId,
            stduk = stduk,
            epochMillis = epochMillis,
            params = listOf(
                "accountCountry" to "",
                "accountMcc" to "",
                "latestCountryCode" to "460",
                "whoAmI" to "odc",
            ),
        )
    }

    fun parseCountrySearchResponse(xml: String): String? {
        val raw = responseRows(xml).firstOrNull()?.get("countryURL").orEmpty().trim()
        if (raw.isBlank()) return null
        val upgraded = StoreHttp.upgradeToHttps(raw)
        return upgraded.takeIf(::isValidEndpointUrl)
    }

    fun isValidEndpointUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.scheme.equals("https", ignoreCase = true)) return false
        val host = parsed.host
        return host.equals("galaxyappstore.com", ignoreCase = true) ||
            host.endsWith(".galaxyappstore.com", ignoreCase = true) ||
            host.equals("samsungapps.com", ignoreCase = true) ||
            host.endsWith(".samsungapps.com", ignoreCase = true)
    }

    fun buildUpdateXml(
        apps: List<LocalInstalledApp>,
        installId: String,
        epochMillis: Long = System.currentTimeMillis(),
    ): String {
        val stduk = computeStduk(installId)
        val loadApp = apps.joinToString("||") { app ->
            if (app.isSystemApp) "${app.packageName}@@${app.versionCode}@0@@N"
            else "${app.packageName}@@${app.versionCode}@1@N"
        }
        return buildEnvelope(
            reqId = REQ_UPDATE_LIST,
            name = "getUpdateList",
            installId = installId,
            stduk = stduk,
            epochMillis = epochMillis,
            params = listOf(
                "imgWidth" to "135",
                "imgHeight" to "135",
                "loadApp" to loadApp,
                "predeployed" to "0",
                "justForCount" to "N",
                "autoUpdateYN" to "N",
                "imei" to installId,
                "stduk" to stduk,
                "extuk" to installId,
            ),
        )
    }

    fun buildDownloadXml(
        app: LocalInstalledApp,
        productId: String,
        installId: String,
        epochMillis: Long = System.currentTimeMillis(),
        includeInstalledVersion: Boolean = true,
    ): String {
        val stduk = computeStduk(installId)
        return buildEnvelope(
            reqId = REQ_DOWNLOAD,
            name = "downloadEx2",
            installId = installId,
            stduk = stduk,
            epochMillis = epochMillis,
            params = listOfNotNull(
                "GUID" to app.packageName,
                "imei" to installId,
                "stduk" to stduk,
                "extuk" to installId,
                "dowloadType" to "new",
                "autoUpdateYN" to "N",
                "deepLinkSource" to "N",
                if (includeInstalledVersion) "versionCode" to app.versionCode.toString() else null,
                "predeployed" to if (includeInstalledVersion && app.isSystemApp) "1" else "0",
                "resumeYN" to "N",
                if (includeInstalledVersion) "loadType" to (if (app.isSystemApp) "0" else "1") else null,
                "productID" to productId,
            ),
        )
    }

    /** downloadEx2 (2311) 被拒时的恢复下载兜底（downloadForRestore / 2316，注意参数名为 downloadType） */
    fun buildRestoreDownloadXml(
        app: LocalInstalledApp,
        productId: String,
        installId: String,
        epochMillis: Long = System.currentTimeMillis(),
    ): String {
        val stduk = computeStduk(installId)
        return buildEnvelope(
            reqId = REQ_DOWNLOAD_RESTORE,
            name = "downloadForRestore",
            installId = installId,
            stduk = stduk,
            epochMillis = epochMillis,
            params = listOf(
                "GUID" to app.packageName,
                "productID" to productId,
                "imei" to installId,
                "stduk" to stduk,
                "extuk" to installId,
                "autoUpdateYN" to "N",
                "predeployed" to "0",
                "resumeYN" to "N",
                "downloadType" to "new",
                "triggeredFrom" to "DETAIL_PAGE",
                "deepLinkSource" to "",
            ),
        )
    }

    private fun buildEnvelope(
        reqId: String,
        name: String,
        installId: String,
        stduk: String,
        epochMillis: Long,
        params: List<Pair<String, String>>,
    ): String = buildString(1024) {
        // SM-S9280 + One UI 6.1 对应 Android 14（API 34）；高版本 Android 15/16/17 实机直接透传 SDK_INT
        // 容易与 oneUiVersion=60100 不匹配导致 ODC 拒收，统一封顶在 34。
        val sdk = (Build.VERSION.SDK_INT.takeIf { it > 0 } ?: 34).coerceAtMost(34)
        val abi64 = StoreDevice.abis.joinToString(":").ifBlank { "arm64-v8a:armeabi-v7a:armeabi" }
        val transactionId = computeTransactionId(stduk, epochMillis)
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\" ?>")
        append("<SamsungProtocol networkType=\"0\" version2=\"4.6.08.11\" lang=\"zh_CN\" ")
        append("openApiVersion=\"$sdk\" deviceModel=\"SM-S9280\" ")
        append("deviceMakerName=\"samsung\" deviceMakerType=\"0\" ")
        append("mcc=\"460\" mnc=\"00\" csc=\"CHC\" odcVersion=\"4.6.08.11\" ")
        append("storeFilter=\"\" supportFeature=\"\" version=\"7.8\" ")
        append("filter=\"1\" odcType=\"01\" storeMode=\"0\" cacheVersion=\"1\" ")
        append("systemId=\"$epochMillis\" ")
        append("sessionId=\"").append(escapeXml(installId)).append("\" ")
        append("logId=\"").append(escapeXml(stduk.take(16))).append("\" ")
        append("deviceFeature=\"locale=zh_CN||abi64=").append(escapeXml(abi64)).append("||oneUiVersion=60100\" ")
        append("userMode=\"0\">")
        append("<request name=\"").append(escapeXml(name))
        append("\" id=\"").append(escapeXml(reqId))
        append("\" numParam=\"").append(params.size)
        append("\" transactionId=\"").append(escapeXml(transactionId)).append("\">")
        for ((k, v) in params) {
            append("<param name=\"").append(escapeXml(k)).append("\">")
            append(escapeXml(v))
            append("</param>")
        }
        append("</request></SamsungProtocol>")
    }

    /** 国区腾讯联运商品及无账号原生国区兜底下载（downloadInfoForTencent / 2801） */
    fun buildTencentDownloadInfoXml(
        packageName: String,
        installId: String,
        lastInterfaceName: String = "",
        epochMillis: Long = System.currentTimeMillis(),
    ): String {
        val stduk = computeStduk(installId)
        return buildEnvelope(
            reqId = REQ_TENCENT_DOWNLOAD_INFO,
            name = "downloadInfoForTencent",
            installId = installId,
            stduk = stduk,
            epochMillis = epochMillis,
            params = listOf(
                "stduk" to stduk,
                "extuk" to installId,
                "GUID" to packageName,
                "tencentSource" to "general",
                "lastInterfaceName" to lastInterfaceName.ifBlank { "getUpdateList" },
            ),
        )
    }

    /** 国区腾讯联运商品下单登记（createOrderForTencent / 3013） */
    fun buildTencentOrderXml(
        app: LocalInstalledApp,
        productId: String,
        targetVersionCode: Long,
        installId: String,
        epochMillis: Long = System.currentTimeMillis(),
    ): String {
        val stduk = computeStduk(installId)
        return buildEnvelope(
            reqId = REQ_TENCENT_CREATE_ORDER,
            name = "createOrderForTencent",
            installId = installId,
            stduk = stduk,
            epochMillis = epochMillis,
            params = listOf(
                "productID" to productId,
                "imei" to installId,
                "stduk" to stduk,
                "extuk" to installId,
                "GUID" to app.packageName,
                "autoUpdateYN" to "N",
                "versionCode" to targetVersionCode.toString(),
                "loadType" to if (app.isSystemApp) "0" else "1",
            ),
        )
    }

    data class UpdateEntry(
        val release: StoreReleaseInfo,
        val productId: String,
        val linkProduct: Boolean = false,
        val tencentLastInterface: String = "",
    )

    fun parseUpdateResponse(
        xml: String,
        installedByPkg: Map<String, LocalInstalledApp>,
    ): Map<String, UpdateEntry> {
        val byLower = installedByPkg.entries.associate { it.key.lowercase() to it.value }
        val out = LinkedHashMap<String, UpdateEntry>()
        for (values in responseRows(xml)) {
            val rawPkg = (values["GUID"] ?: values["packageName"]).orEmpty().trim()
            val installed = installedByPkg[rawPkg] ?: byLower[rawPkg.lowercase()] ?: continue
            val versionCode = values["versionCode"]?.toLongOrNull() ?: continue
            if (versionCode <= installed.versionCode) continue
            val productId = values["productID"].orEmpty().trim()
            val versionName = values["version"].orEmpty().trim().ifBlank { versionCode.toString() }
            val exactSize = (values["realContentSize"] ?: values["realContentsSize"])?.toLongOrNull()?.takeIf { it > 0L }
            val size = exactSize ?: (values["contentSize"] ?: values["contentsSize"])?.toLongOrNull() ?: 0L
            val changelog = values["updateDescription"].orEmpty().trim()
            val linkProduct = values["linkProductYn"] == "1"
            val lastInterface = (values["usedApi"] ?: values["lastInterfaceName"]).orEmpty().trim()
            val release = StoreReleaseInfo(
                storeId = StoreCatalog.ID_SAMSUNG,
                versionCode = versionCode,
                versionName = versionName,
                sizeBytes = size,
                exactSizeBytes = exactSize,
                changelog = changelog,
                appId = productId.toLongOrNull() ?: 0L,
            )
            out[installed.packageName] = UpdateEntry(
                release = release,
                productId = productId,
                linkProduct = linkProduct,
                tencentLastInterface = lastInterface,
            )
        }
        return out
    }

    data class DownloadResult(
        val url: String,
        val sizeBytes: Long,
        val exactSizeBytes: Long?,
    )

    fun parseDownloadResponse(xml: String, expectedVersion: Long? = null): DownloadResult? {
        val values = responseRows(xml).firstOrNull() ?: return null
        val version = values["versionCode"]?.toLongOrNull()
        if (version != null && version > 0L && expectedVersion != null && version != expectedVersion) return null
        val rawUrl = values["downLoadURI"] ?: return null
        val url = StoreHttp.upgradeToHttps(rawUrl.trim())
        if (url.isBlank()) return null
        val exactSize = (values["fileSize"] ?: values["realContentSize"] ?: values["realContentsSize"])
            ?.toLongOrNull()?.takeIf { it > 0L }
        val size = exactSize ?: (values["contentsSize"] ?: values["installSize"])?.toLongOrNull() ?: 0L
        return DownloadResult(url = url, sizeBytes = size, exactSizeBytes = exactSize)
    }

    /**
     * 容错 XML 解析：
     * 三星批量接口返回的应用名/更新日志经常夹带未转义裸 `&`、控制字符或多重转义实体，
     * Android 严格 DOM 解析器（DocumentBuilderFactory）会直接抛 SAXParseException 导致整批检测失败。
     */
    private fun responseRows(xml: String): List<Map<String, String>> {
        require(!xml.contains("<!DOCTYPE", ignoreCase = true)) { "Unexpected Galaxy Store document type" }
        val root = parseTolerantXml(xml)
        val response = if (root.name.equals("response", true)) root
            else root.child("response") ?: root.descendants("response").firstOrNull()
        requireNotNull(response) { "Missing Galaxy Store response" }
        val code = requireNotNull(response.attr("returnCode").toLongOrNull()) { "Invalid Galaxy Store result code" }
        if (code != 0L) {
            val error = response.child("errorInfo")?.child("errorString")
                ?: response.descendants("errorString").firstOrNull()
            throw StoreResponseException(error?.attr("errorCode")?.toLongOrNull() ?: code)
        }
        val lists = response.children.filter { it.name.equals("list", true) }
        return if (lists.isNotEmpty()) lists.map(XmlNode::namedValues) else listOf(response.namedValues())
    }

    private data class XmlNode(
        val name: String,
        val attributes: Map<String, String>,
        val text: String,
        val children: List<XmlNode>,
    ) {
        fun child(target: String): XmlNode? = children.firstOrNull { it.name.equals(target, true) }

        fun attr(target: String): String =
            attributes[target] ?: attributes.entries.firstOrNull { it.key.equals(target, true) }?.value.orEmpty()

        fun descendants(target: String): List<XmlNode> = buildList {
            fun visit(node: XmlNode) {
                for (c in node.children) {
                    if (c.name.equals(target, true)) add(c)
                    visit(c)
                }
            }
            visit(this@XmlNode)
        }

        fun namedValues(): Map<String, String> {
            val fields = TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER)
            fun visit(node: XmlNode) {
                for (c in node.children) {
                    val key = c.attr("name")
                    if (key.isNotEmpty() && !fields.containsKey(key)) {
                        fields[key] = c.text.trim()
                    }
                    visit(c)
                }
            }
            visit(this)
            return fields
        }
    }

    private class MutableXmlNode(
        val name: String,
        val attributes: Map<String, String>,
        val text: StringBuilder = StringBuilder(),
        val children: MutableList<MutableXmlNode> = mutableListOf(),
    ) {
        fun freeze(): XmlNode = XmlNode(
            name = name,
            attributes = attributes,
            text = decodeXmlEntities(text.toString()),
            children = children.map(MutableXmlNode::freeze),
        )
    }

    private const val MAX_XML_DEPTH = 64

    private fun parseTolerantXml(raw: String): XmlNode {
        val document = MutableXmlNode("#document", emptyMap())
        val stack = mutableListOf(document)
        var index = 0
        while (index < raw.length) {
            val lt = raw.indexOf('<', index)
            if (lt < 0) {
                stack.last().text.append(raw.substring(index))
                break
            }
            if (lt > index) stack.last().text.append(raw.substring(index, lt))
            when {
                raw.startsWith("<!--", lt) -> {
                    val end = raw.indexOf("-->", lt + 4)
                    index = if (end < 0) raw.length else end + 3
                }
                raw.startsWith("<![CDATA[", lt) -> {
                    val end = raw.indexOf("]]>", lt + 9)
                    val valueEnd = if (end < 0) raw.length else end
                    stack.last().text.append(raw.substring(lt + 9, valueEnd))
                    index = if (end < 0) raw.length else end + 3
                }
                raw.startsWith("<?", lt) -> {
                    val end = raw.indexOf("?>", lt + 2)
                    index = if (end < 0) raw.length else end + 2
                }
                raw.startsWith("<!", lt) -> {
                    val end = xmlTagEnd(raw, lt + 2)
                    index = if (end < 0) raw.length else end + 1
                }
                raw.startsWith("</", lt) -> {
                    val end = raw.indexOf('>', lt + 2)
                    if (end < 0) break
                    val closeName = raw.substring(lt + 2, end).trim().substringAfter(':')
                    // 按标签名向上匹配回退，避免文本中偶发脏标签破坏外层 <list>/<response> 层级
                    val matchIdx = (stack.lastIndex downTo 1).firstOrNull { stack[it].name.equals(closeName, true) }
                    if (matchIdx != null) {
                        while (stack.size > matchIdx) stack.removeAt(stack.lastIndex)
                    }
                    index = end + 1
                }
                else -> {
                    val nextChar = raw.getOrNull(lt + 1)
                    if (nextChar == null || (!nextChar.isLetter() && nextChar != '_')) {
                        // 文本中的裸 `<`（如更新日志 "体积 < 10MB"）按普通字符处理，不开启新标签
                        stack.last().text.append('<')
                        index = lt + 1
                    } else {
                        val end = xmlTagEnd(raw, lt + 1)
                        if (end < 0) {
                            stack.last().text.append('<')
                            index = lt + 1
                            continue
                        }
                        var body = raw.substring(lt + 1, end).trim()
                        val selfClosing = body.endsWith('/')
                        if (selfClosing) body = body.dropLast(1).trimEnd()
                        val nameEnd = body.indexOfFirst(Char::isWhitespace).let { if (it < 0) body.length else it }
                        val rawName = body.substring(0, nameEnd)
                        val node = MutableXmlNode(rawName.substringAfter(':'), parseXmlAttributes(body.substring(nameEnd)))
                        stack.last().children += node
                        if (!selfClosing && stack.size < MAX_XML_DEPTH) stack += node
                        index = end + 1
                    }
                }
            }
        }
        val first = document.children.firstOrNull() ?: error("Empty Galaxy Store XML document")
        return first.freeze()
    }

    private fun xmlTagEnd(raw: String, start: Int): Int {
        var quote: Char? = null
        for (i in start until raw.length) {
            val ch = raw[i]
            if (quote == null && (ch == '"' || ch == '\'')) quote = ch
            else if (quote == ch) quote = null
            else if (quote == null && ch == '>') return i
        }
        return -1
    }

    private fun parseXmlAttributes(raw: String): Map<String, String> = buildMap {
        var index = 0
        while (index < raw.length) {
            while (index < raw.length && raw[index].isWhitespace()) index++
            val keyStart = index
            while (index < raw.length && !raw[index].isWhitespace() && raw[index] != '=') index++
            if (index == keyStart) break
            val key = raw.substring(keyStart, index).substringAfter(':')
            while (index < raw.length && raw[index].isWhitespace()) index++
            if (index >= raw.length || raw[index] != '=') continue
            index++
            while (index < raw.length && raw[index].isWhitespace()) index++
            if (index >= raw.length || (raw[index] != '"' && raw[index] != '\'')) continue
            val quote = raw[index++]
            val valueStart = index
            while (index < raw.length && raw[index] != quote) index++
            put(key, decodeXmlEntities(raw.substring(valueStart, index)))
            if (index < raw.length) index++
        }
    }

    private val NUMERIC_ENTITY_REGEX = Regex("&#(x[0-9a-fA-F]+|[0-9]+);")

    private fun decodeXmlEntities(raw: String): String {
        if ('&' !in raw) return raw
        var value = raw
        repeat(3) {
            val decoded = value
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&")
                .let { named ->
                    if ("&#" !in named) named else NUMERIC_ENTITY_REGEX.replace(named) { match ->
                        val token = match.groupValues[1]
                        val number = if (token.startsWith('x', true)) {
                            token.drop(1).toIntOrNull(16)
                        } else {
                            token.toIntOrNull()
                        }
                        number?.takeIf { codePoint -> Character.isValidCodePoint(codePoint) }
                            ?.let { codePoint -> String(Character.toChars(codePoint)) }
                            ?: match.value
                    }
                }
            if (decoded == value) return value
            value = decoded
        }
        return value
    }

    private fun escapeXml(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            append(
                when (ch) {
                    '&' -> "&amp;"
                    '<' -> "&lt;"
                    '>' -> "&gt;"
                    '"' -> "&quot;"
                    '\'' -> "&apos;"
                    else -> ch
                },
            )
        }
    }

    private fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .let(io.candy.tick.util.HexEncoding::encodeLower)
}
