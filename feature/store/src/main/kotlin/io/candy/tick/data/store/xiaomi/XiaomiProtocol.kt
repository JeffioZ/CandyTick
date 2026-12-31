package io.candy.tick.data.store.xiaomi

import android.os.Build
import io.candy.tick.data.download.ExpectedHash
import io.candy.tick.data.download.HashAlgorithm
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadPart
import io.candy.tick.data.store.StoreDownloadSpec
import io.candy.tick.data.store.StoreHttp
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * 小米应用商店批量更新协议：签名计算、请求构造与响应解析。
 */
object XiaomiProtocol {
    const val MARKET_BASE = "https://app.market.xiaomi.com/apm"
    const val UPDATE_URL = "https://updateinfo.market.xiaomi.com/apm/updateinfo/v2?lo=CN"
    const val DEFAULT_DOWNLOAD_HOST = "https://fgb0.market.xiaomi.com/download/"
    const val MIUI_ANCHOR_PKG = "com.miui.core"

    private const val SALT = "good luck!"
    private const val B64_TABLE = "leDTKhmg4MafVFp73x6djvLiHn2G9XPruARBwS0q1OzNJt8WobZsQcYyEICk5U-_"
    private const val DEFAULT_USE_EXP_ID =
        "2023001,2311551,2398789,2398846,2346056,2075312,2362289,2378691,2403435,2263575,2404589,2333160,2286434,1411227,1978999,2368587,2362073,2059056"
    private val signedKeys = setOf(
        "activedTimeInterval", "ad", "adExchangeFlag", "adFlag", "apkChannel", "appId",
        "bottomTab", "carrier", "clientId", "co", "count", "cpuArchitecture", "device",
        "deviceType", "digestParams", "downloadingAppInfo", "excludedAppIds", "ext_apkChannel",
        "ext_marketType", "flag", "folderName", "get", "gpId", "h5", "id", "imei",
        "installDay", "installError", "instance_id", "international", "keyword", "la",
        "launchDay", "lo", "marketVersion", "miuiBigVersionCode", "miuiBigVersionName",
        "model", "_n", "needLruCache", "network", "newUser", "oldApkHash", "oldVersionCode",
        "os", "packageName", "packageNameList", "page", "pageConfigVersion", "pageRef",
        "pageSize", "pageTag", "params", "pos", "posChain", "previousAppIds",
        "proxyTimeout", "query", "reason", "recentInstallCompleteAppInfo", "ref",
        "refPosition", "refresh", "refs", "resolution", "ro", "sco", "sdk", "searchScope",
        "shouldNativeInterceptRequest", "sid", "sla", "sourcePackage", "stamp",
        "targetVersionCode", "type", "update", "versionCode", "webResVersion", "zoneSuffix",
        "aiQuery",
    )

    private data class XiaomiOsFingerprint(
        val os: String,
        val osV2: String,
        val osBigVersionCode: String,
        val osBigVersionName: String,
        val miuiBigVersionCode: String,
        val miuiBigVersionName: String,
        val region: String,
    )

    private val osFingerprint: XiaomiOsFingerprint by lazy {
        val incremental = Build.VERSION.INCREMENTAL.orEmpty().trim()
        val miOsIncremental = readSystemProp("ro.mi.os.version.incremental")
        val release = Build.VERSION.RELEASE.orEmpty().ifBlank { "15" }
        XiaomiOsFingerprint(
            os = incremental.ifBlank { miOsIncremental }.ifBlank { release },
            osV2 = miOsIncremental.ifBlank { incremental }.ifBlank { release },
            osBigVersionCode = readSystemProp("ro.mi.os.version.code").ifBlank { "3" },
            osBigVersionName = readSystemProp("ro.mi.os.version.name").ifBlank { "OS3.0" },
            miuiBigVersionCode = readSystemProp("ro.miui.ui.version.code").ifBlank { "816" },
            miuiBigVersionName = readSystemProp("ro.miui.ui.version.name").ifBlank { "V816" },
            region = readSystemProp("ro.miui.region").ifBlank { "CN" },
        )
    }

    private fun readSystemProp(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val method = cls.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String)?.trim().orEmpty()
    }.getOrDefault("")

    fun userAgent(): String {
        val androidVersion = Build.VERSION.RELEASE.orEmpty().ifBlank { "15" }
        val model = Build.MODEL.orEmpty().ifBlank { "24129PN74C" }
        val buildId = Build.ID.orEmpty().ifBlank { "AQ3A.240812.002" }
        return "Dalvik/2.1.0 (Linux; U; Android $androidVersion; $model Build/$buildId)"
    }

    fun commonParams(instanceId: String, dctx: String = ""): MutableMap<String, String> {
        val fp = osFingerprint
        val abis = runCatching { Build.SUPPORTED_ABIS?.joinToString(",") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "arm64-v8a"
        return linkedMapOf(
            "activedTimeInterval" to "1",
            "co" to (Locale.getDefault().country.ifBlank { "CN" }),
            "la" to (Locale.getDefault().language.ifBlank { "zh" }),
            "lo" to fp.region,
            "sdk" to Build.VERSION.SDK_INT.toString(),
            "androidVersion" to Build.VERSION.RELEASE.orEmpty().ifBlank { "15" },
            "os" to fp.os,
            "osV2" to fp.osV2,
            "osBigVersionCode" to fp.osBigVersionCode,
            "osBigVersionName" to fp.osBigVersionName,
            "miuiBigVersionCode" to fp.miuiBigVersionCode,
            "miuiBigVersionName" to fp.miuiBigVersionName,
            "model" to Build.MODEL.orEmpty().ifBlank { "24129PN74C" },
            "device" to Build.DEVICE.orEmpty().ifBlank { "dada" },
            "deviceType" to "0",
            "cpuArchitecture" to abis,
            "resolution" to "1080*2400",
            "marketVersion" to "40007460",
            "clientConfigVersion" to "447",
            "installDay" to "1",
            "launchDay" to "1",
            // 不传固定 oaId：小米 updateinfo/v2 会按 oaId 做系统组件灰度分桶，写死常量会把所有设备锁进固定旧桶
            "network" to "unknown",
            "ro" to "unknown",
            "newUser" to "false",
            "childMode" to "0",
            "minorsMode" to "false",
            "debugMode" to "false",
            "clientFlag" to "2",
            "downloadRestriction" to "1",
            "downloadRestrictionMode" to "0",
            "privacyCompliance" to "true",
            "rankTypeV2" to "true",
            "isMiuiLite" to "false",
            "supportBundle" to "1",
            "supportDownloaderUpdate" to "1",
            "supportSmallApk" to "true",
            "supportPatchVer" to "0,1,2,3",
            "useExpId" to DEFAULT_USE_EXP_ID,
            "instance_id" to instanceId,
            "clientId" to instanceId,
        ).apply {
            if (dctx.isNotBlank()) put("dctx", dctx)
        }
    }

    fun buildUpdateFields(
        apps: List<LocalInstalledApp>,
        instanceId: String,
        dctx: String = "",
        nowMillis: Long = System.currentTimeMillis(),
        installedAnchor: LocalInstalledApp? = null,
    ): MutableMap<String, String> {
        // 小米 updateinfo/v2 需要列表包含 com.miui.core 锚点才会完整返回 miuiApp 系统组件更新
        val withAnchor = if (apps.any { it.packageName == MIUI_ANCHOR_PKG }) {
            apps
        } else {
            apps + (installedAnchor ?: LocalInstalledApp(MIUI_ANCHOR_PKG, MIUI_ANCHOR_PKG, 0L, "0", isSystemApp = true))
        }
        val sorted = withAnchor.sortedBy { it.packageName }
        return commonParams(instanceId, dctx).apply {
            put("apkSource", sorted.joinToString(",") { "0" })
            put("autoUpdateEnabled", "false")
            put("background", "false")
            put("downloadRestriction", "1")
            put("downloadRestrictionMode", "0")
            put("invalidSystemPackageHash", "null")
            put("privacyCompliance", "true")
            put("rankTypeV2", "true")
            put("session_id", instanceId + nowMillis)
            put("showUnfitnessApp", "true")
            put("splits", sorted.joinToString(",") { it.splits.ifBlank { "0" } })
            put("packageName", sorted.joinToString(",") { it.packageName })
            put("versionCode", sorted.joinToString(",") { it.versionCode.toString() })
            put("oldApkHash", sorted.joinToString(",") { "0" })
            put("installedByMarket", sorted.joinToString(",") { if (it.installedByXiaomiMarket) "1" else "0" })
            put("ref", "update")
        }
    }

    fun buildDownloadMetaUrl(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
        instanceId: String,
        nowMillis: Long = System.currentTimeMillis(),
        dctx: String = "",
    ): String {
        val params = commonParams(instanceId, dctx).apply {
            put("ad", "0")
            put("appId", release.appId.toString())
            put("autoUpdateEnabled", "false")
            put("bundleType", "main")
            put("downloadGrantType", "0")
            put("kcgsdk", "false")
            put("lastUseTime", "0")
            put("oldApkHash", "0")
            put("pName", app.packageName)
            put("pageRef", "com.miui.home")
            put("ref", "upgrade")
            put("refPosition", "0")
            put("sourcePackage", "com.miui.home")
            put("supportCloudProfile", "true")
            put("supportCloudVerify", "true")
            put("supportCompressType", "1")
            put("supportModifyUrl", "true")
            put("supportSdm", "true")
            put("supportSpeedInstall", "true")
            put("taskStartTime", nowMillis.toString())
            put("useCache", "false")
            put("versionCode", app.versionCode.toString())
            put("versionName", app.versionName)
            put("targetVersionCode", release.versionCode.toString())
            put("card_position", "0")
            put("item_position", "0")
            put("pre_rerank_card_position", "0")
            put("pre_rerank_item_position", "0")
            put("session_id", instanceId + nowMillis)
        }
        val raw = "$MARKET_BASE/download/${release.appId}?${encodeForm(params)}"
        return signUrl(raw, nowMillis)
    }

    fun buildDetailDownloadMetaUrl(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
        instanceId: String,
        nowMillis: Long = System.currentTimeMillis(),
        dctx: String = "",
    ): String {
        val params = commonParams(instanceId, dctx).apply {
            put("ad", "0")
            put("appId", release.appId.toString())
            put("bundleType", "main")
            put("callerPackage", "com.xiaomi.market")
            put("callerSignature", "88daa889de21a80bca64464243c9ede6")
            put("downloadGrantType", "0")
            put("downloadImmediately", "false")
            put("launchWhenInstalled", "false")
            put("entrance", "detail")
            put("pageTag", "detail")
            put("keyword", app.displayName)
            put("pName", app.packageName)
            put("packageName", app.packageName)
            put("pageRef", "com.miui.home")
            put("originalPageRef", "com.miui.home")
            put("pos", "detailInstallBtn")
            put("ref", "detail")
            put("refPosition", "0")
            put("refs", "input-searchResult-detail/${release.appId}")
            put("releaseType", "0")
            put("sid", "${instanceId}default")
            put("senderPackageName", "com.xiaomi.market")
            put("sourcePackage", "com.xiaomi.market")
            put("supportCompressType", "1")
            put("supportModifyUrl", "true")
            put("supportSdm", "true")
            put("supportSpeedInstall", "true")
            put("supportCloudProfile", "true")
            put("supportCloudVerify", "true")
            put("isLightToFull", "false")
            put("useCache", "false")
            put("previousFromRef", "detailInstallBtn")
            put("targetVersionCode", release.versionCode.toString())
            put("versionCode", (app.versionCode - 1L).coerceAtLeast(1L).toString())
        }
        val raw = "$MARKET_BASE/download/${release.appId}?${encodeForm(params)}"
        return signUrl(raw, nowMillis)
    }

    fun signFormForUrl(url: String, fields: MutableMap<String, String>, nowMillis: Long = System.currentTimeMillis()) {
        val nonce = "${nowMillis}_${Random.nextInt(1000)}"
        val sep = if ('?' in url) "&" else "?"
        val sigUrl = if (fields.isEmpty()) url else "$url$sep${encodeForm(fields)}"
        fields["_n"] = nonce
        fields["_s"] = computeSignature(sigUrl, nonce)
        fields["_v"] = "1"
    }

    fun signUrl(baseUrl: String, nowMillis: Long = System.currentTimeMillis()): String {
        val nonce = "${nowMillis}_${Random.nextInt(1000)}"
        val sig = computeSignature(baseUrl, nonce)
        val sep = if ('?' in baseUrl) "&" else "?"
        return "$baseUrl${sep}_n=${urlEnc(nonce)}&_s=${urlEnc(sig)}&_v=1"
    }

    fun encodeForm(fields: Map<String, String>): String =
        fields.entries.joinToString("&") { (k, v) -> "${urlEnc(k)}=${urlEnc(v)}" }

    data class UpdateResult(
        val updates: Map<String, StoreReleaseInfo>,
        val recognizedPackages: Set<String>,
    )

    fun parseUpdateResult(rawJson: String, installed: Map<String, LocalInstalledApp>): UpdateResult {
        val root = Json.parseToJsonElement(rawJson) as? JsonObject
            ?: throw SerializationException("Expected a Xiaomi update response object")
        val listKeys = listOf("listApp", "miuiApp")
        if (listKeys.any { it in root && root[it] !is JsonArray } ||
            (listKeys.none { it in root } && root["support64Pkgs"] !is JsonArray)
        ) throw SerializationException("Missing or invalid Xiaomi update lists")
        val out = mutableMapOf<String, StoreReleaseInfo>()
        val recognized = mutableSetOf<String>()
        (root["support64Pkgs"] as? JsonArray)?.forEach {
            (it as? JsonPrimitive)?.contentOrNull?.takeIf(installed::containsKey)?.let(recognized::add)
        }
        for (arrayKey in listKeys) {
            val arr = root[arrayKey] as? JsonArray ?: continue
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val pkg = obj.str("packageName")
                val local = installed[pkg] ?: continue
                recognized += pkg
                if (obj.downloadBlocked()) continue
                val variants = (obj["fitnessApks"] as? JsonObject)?.get("apks") as? JsonArray
                val downloadableVariants = variants?.filterIsInstance<JsonObject>()
                    ?.filter { !it.downloadBlocked() && it.num("versionCode") > 0L }
                val variant = downloadableVariants?.filter {
                    val max = it.num("maxAppVersion")
                    local.versionCode >= it.num("minAppVersion") && (max <= 0L || local.versionCode <= max)
                }?.maxByOrNull { it.num("versionCode") }
                    ?: downloadableVariants?.filter {
                        val min = it.num("minAppVersion")
                        val max = it.num("maxAppVersion")
                        min <= 0L && (max <= 0L || max >= Int.MAX_VALUE.toLong())
                    }?.maxByOrNull { it.num("versionCode") }
                if (!variants.isNullOrEmpty() && variant == null) continue
                val code = variant?.num("versionCode") ?: obj.num("versionCode")
                val appId = obj.num("appId").takeIf { it > 0L } ?: obj.num("id")
                if (pkg.isBlank() || code <= local.versionCode || appId <= 0L) continue
                val existing = out[pkg]
                if (existing != null && existing.versionCode >= code) continue
                out[pkg] = StoreReleaseInfo(
                    storeId = StoreCatalog.ID_XIAOMI,
                    versionCode = code,
                    versionName = variant?.str("versionName").orEmpty().ifBlank { obj.str("versionName") }.ifBlank { code.toString() },
                    sizeBytes = variant?.num("apkSize")?.takeIf { it > 0L }
                        ?: obj.num("apkSizeV2").takeIf { it > 0L } ?: obj.num("apkSize"),
                    changelog = obj.str("changeLog").trim(),
                    appId = appId,
                )
            }
        }
        return UpdateResult(out, recognized)
    }

    sealed interface DownloadSpecResult {
        data class Ok(val spec: StoreDownloadSpec) : DownloadSpecResult
        data class Failed(val reason: String) : DownloadSpecResult
    }

    /** 解析小米单包或 Split APK 多分包下载描述（自动保证 base 在主位置、其余 split 进 extraParts）。 */
    fun parseDownloadSpec(rawJson: String, headers: Map<String, String> = emptyMap(), expectedVersion: Long? = null): StoreDownloadSpec? =
        (parseDownloadSpecResult(rawJson, headers, expectedVersion) as? DownloadSpecResult.Ok)?.spec

    /** 解析小米下载描述并返回明确成功或失败原因，便于针对单包/空列表/版本不符诊断。 */
    fun parseDownloadSpecResult(
        rawJson: String,
        headers: Map<String, String> = emptyMap(),
        expectedVersion: Long? = null,
    ): DownloadSpecResult {
        val root = runCatching { Json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
            ?: return DownloadSpecResult.Failed("BAD_JSON")
        val version = root.num("versionCode")
        if (expectedVersion != null && version > 0L && version != expectedVersion) {
            return DownloadSpecResult.Failed("VER($version!=$expectedVersion)")
        }
        val host = ((root["hosts"] as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: root.str("host").ifBlank { DEFAULT_DOWNLOAD_HOST }

        fun resolveUrl(apkPath: String): String {
            val isAbsolute = apkPath.startsWith("http://", ignoreCase = true) ||
                apkPath.startsWith("https://", ignoreCase = true) ||
                apkPath.startsWith("//")
            val full = if (isAbsolute) apkPath else host.trimEnd('/') + "/" + apkPath.trimStart('/')
            return StoreHttp.upgradeToHttps(full)
        }

        fun parseHash(hash: String): ExpectedHash? {
            val trimmed = hash.trim()
            val algorithm = when {
                trimmed.length == 32 && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } -> HashAlgorithm.MD5
                trimmed.length == 64 && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } -> HashAlgorithm.SHA256
                else -> null
            }
            return algorithm?.let { ExpectedHash(it, trimmed.lowercase()) }
        }

        fun isAuxArtifact(type: String, apkPath: String): Boolean {
            if (type.lowercase() in setOf("patch", "diff", "dm", "sdm")) return true
            val lower = apkPath.substringBefore('?').lowercase()
            return lower.endsWith(".dm") || lower.endsWith(".sdm") || lower.endsWith(".patch")
        }

        data class RawPart(val type: String, val name: String, val url: String, val size: Long, val hash: ExpectedHash?)
        val apks = root["apks"] as? JsonArray
        val parts = if (!apks.isNullOrEmpty()) {
            apks.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val type = obj.str("type")
                val apkPath = obj.str("url").ifBlank { obj.str("apk") }
                if (apkPath.isBlank() || isAuxArtifact(type, apkPath)) return@mapNotNull null
                val url = resolveUrl(apkPath)
                if (url.isBlank()) return@mapNotNull null
                val name = obj.str("name").ifBlank { apkPath.substringAfterLast('/') }
                val size = obj.num("size")
                val hash = obj.str("hash").ifBlank { obj.str("apkHash") }.ifBlank { obj.str("md5") }
                RawPart(type, name, url, size, parseHash(hash))
            }
        } else {
            emptyList()
        }

        if (parts.isNotEmpty()) {
            val typedBase = parts.filter {
                it.type.equals("base", ignoreCase = true) ||
                    it.type.equals("main", ignoreCase = true) ||
                    it.type == "0"
            }
            fun RawPart.hasBaseName() = name.equals("base", ignoreCase = true) || name.equals("base.apk", ignoreCase = true)
            val base = typedBase.firstOrNull { it.hasBaseName() }
                ?: parts.firstOrNull { it.type.isBlank() && it.hasBaseName() }
                ?: typedBase.singleOrNull()
                ?: parts.filter { it.type.isBlank() }.singleOrNull()
                ?: typedBase.firstOrNull()
                ?: parts.firstOrNull { !it.type.equals("split", ignoreCase = true) }
                ?: parts.first()
            val splits = parts.filter { it !== base }.mapIndexed { idx, p ->
                StoreDownloadPart(
                    name = p.name.ifBlank { "split_${idx + 1}.apk" },
                    url = p.url,
                    sizeBytes = p.size,
                    expectedHash = p.hash,
                )
            }
            val baseSize = base.size.takeIf { it > 0L } ?: if (splits.isEmpty()) root.num("apkSize") else 0L
            return DownloadSpecResult.Ok(
                StoreDownloadSpec(
                    url = base.url,
                    sizeBytes = baseSize,
                    expectedHash = base.hash,
                    headers = headers,
                    extraParts = splits,
                ),
            )
        }

        // 部分普通应用直接把单包路径放在根节点 apk / url 字段，不包在 apks[] 中
        val rootApk = root.str("apk").ifBlank { root.str("url") }
        if (rootApk.isNotBlank() && !isAuxArtifact("", rootApk)) {
            val url = resolveUrl(rootApk)
            if (url.isNotBlank()) {
                val size = root.num("apkSize").takeIf { it > 0L } ?: root.num("size")
                val hash = root.str("apkHash").ifBlank { root.str("hash") }.ifBlank { root.str("md5") }
                return DownloadSpecResult.Ok(
                    StoreDownloadSpec(
                        url = url,
                        sizeBytes = size,
                        expectedHash = parseHash(hash),
                        headers = headers,
                    ),
                )
            }
        }

        val ctl = root.num("downloadCtl")
        if (ctl != 0L) return DownloadSpecResult.Failed("CTL($ctl)")
        return DownloadSpecResult.Failed(if (apks != null) "EMPTY_APKS" else "NO_APK")
    }

    internal fun computeSignature(url: String, nonce: String): String {
        val ts = nonce.substringBefore('_').toLong()
        val decoded = runCatching { URLDecoder.decode(url, "UTF-8") }.getOrDefault(url)
        val arranged = arrangeForSign(decoded, nonce)
        val algo = when ((ts % 4).toInt()) {
            0 -> "HmacMD5"
            1 -> "HmacSHA256"
            2 -> "HmacSHA1"
            else -> "HmacSHA384"
        }
        val mac = Mac.getInstance(algo).apply {
            init(SecretKeySpec((SALT + nonce).toByteArray(), algo))
        }
        return customBase64(mac.doFinal(arranged.toByteArray()))
    }

    private fun arrangeForSign(decodedUrl: String, nonce: String): String {
        val qIdx = decodedUrl.indexOf('?')
        val pathPart = if (qIdx >= 0) decodedUrl.substring(0, qIdx) else decodedUrl
        val query = if (qIdx >= 0 && qIdx + 1 < decodedUrl.length) decodedUrl.substring(qIdx + 1) else ""
        val sb = StringBuilder(decodedUrl.length + 64)
        var slashes = 0
        var splitIdx = -1
        for (i in pathPart.indices) {
            if (pathPart[i] == '/') {
                slashes++
                if (slashes == 3) {
                    splitIdx = i
                    break
                }
            }
        }
        if (splitIdx >= 0) {
            for (i in splitIdx - 1 downTo 0) sb.append(pathPart[i])
            sb.append('\n').append(pathPart, splitIdx, pathPart.length)
        } else {
            for (i in pathPart.lastIndex downTo 0) sb.append(pathPart[i])
        }
        sb.append('\n')
        val params = query.split('&')
            .filter { it.isNotEmpty() && !it.startsWith("_n=") && !it.startsWith("_s=") && !it.startsWith("_v=") }
            .toMutableList()
        params.add("_n=$nonce")
        val plist = buildString {
            params.forEachIndexed { idx, p ->
                val k = p.substringBefore('=')
                if (k in signedKeys) {
                    append(k)
                    if (idx != params.lastIndex) append(';')
                }
            }
        }
        params.add("_p=$plist")
        params.sortWith { a, b -> a.compareTo(b, ignoreCase = true) }
        for ((idx, param) in params.withIndex()) {
            val k = param.substringBefore('=')
            val keep = if ('=' in param) k in signedKeys else true
            if (!keep) {
                if (idx == params.lastIndex && sb.endsWith("=")) sb.deleteCharAt(sb.lastIndex)
                continue
            }
            val segs = param.split('=')
            sb.append(segs.first())
            for (i in 1 until segs.size) {
                sb.append('&').append(reverseChars(segs[i]))
            }
            if (idx != params.lastIndex) sb.append('=')
        }
        val lf = sb.indexOf('\n')
        return if (lf >= 0) sb.substring(lf + 1) else sb.toString()
    }

    private fun reverseChars(s: String): String {
        val out = CharArray(s.length)
        for (i in s.indices) out[s.length - 1 - i] = s[i]
        return out.concatToString()
    }

    private fun customBase64(bytes: ByteArray): String = buildString {
        var i = 0
        while (i + 2 < bytes.size) {
            val b1 = bytes[i].toInt() and 0xff
            val b2 = bytes[i + 1].toInt() and 0xff
            val b3 = bytes[i + 2].toInt() and 0xff
            append(B64_TABLE[(b1 shr 2) and 0x3f])
            append(B64_TABLE[((b1 shl 4) or (b2 shr 4)) and 0x3f])
            append(B64_TABLE[((b2 shl 2) or (b3 shr 6)) and 0x3f])
            append(B64_TABLE[b3 and 0x3f])
            i += 3
        }
        val rem = bytes.size - i
        if (rem == 1) {
            val b1 = bytes[i].toInt() and 0xff
            append(B64_TABLE[(b1 shr 2) and 0x3f])
            append(B64_TABLE[(b1 shl 4) and 0x3f])
        } else if (rem == 2) {
            val b1 = bytes[i].toInt() and 0xff
            val b2 = bytes[i + 1].toInt() and 0xff
            append(B64_TABLE[(b1 shr 2) and 0x3f])
            append(B64_TABLE[((b1 shl 4) or (b2 shr 4)) and 0x3f])
            append(B64_TABLE[(b2 shl 2) and 0x3f])
        }
    }

    private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.num(key: String): Long = (this[key] as? JsonPrimitive)?.longOrNull ?: 0L

    private fun JsonObject.downloadBlocked(): Boolean =
        num("fitness") != 0L || num("unfitnessType") > 0L || str("downloadDisable").equals("true", ignoreCase = true)
}
