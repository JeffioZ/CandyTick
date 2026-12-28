package io.candy.tick.data.store.nubia

import io.candy.tick.data.download.ExpectedHash
import io.candy.tick.data.download.HashAlgorithm
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreResponseException
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody

/**
 * 努比亚应用中心（与中兴/红魔共用）查询协议：表单 MD5 签名，按包名获取版本号、更新日志、直链与 MD5。
 */
object NubiaProtocol {
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    const val PACKAGE_INFO_URL = "https://appstore.nubia.com/api/Soft/GetSoftByPackageName"
    private const val SIGN_SALT = "GjWj8pc4bYq19NDkQ86fd6MtlW650Tki"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val md5Pattern = Regex("^[0-9a-fA-F]{32}$")

    fun signParams(params: Map<String, String>, epochSeconds: Long = System.currentTimeMillis() / 1000L): Map<String, String> {
        val signed = params + ("Time" to epochSeconds.toString())
        val payload = signed.entries.sortedBy { it.key }.joinToString("") { "${it.key}=${it.value}" } + SIGN_SALT
        return signed + ("Sign" to md5Hex(payload))
    }

    fun buildPackageForm(packageName: String, epochSeconds: Long = System.currentTimeMillis() / 1000L): FormBody {
        val builder = FormBody.Builder(Charsets.UTF_8)
        for ((k, v) in signParams(mapOf("PackageName" to packageName.trim()), epochSeconds)) {
            builder.add(k, v)
        }
        return builder.build()
    }

    fun parsePackageResponse(rawJson: String, packageName: String): StoreReleaseInfo? {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonObject ?: return null
        val stateCode = root.number("StateCode")
        if (stateCode != null && stateCode != 1L) {
            throw StoreResponseException(stateCode)
        }
        val data = root["Data"] as? JsonObject ?: return null
        if (data.flag("AdSoft")) return null
        val softItem = data["SoftItem"] as? JsonObject ?: return null
        if (softItem.flag("IsAd")) return null

        val matchedPkg = data.text("PackageName") ?: return null
        if (!matchedPkg.equals(packageName, ignoreCase = true)) return null

        val versionCode = softItem.number("VersionCode") ?: return null
        if (versionCode <= 0L) return null
        val versionName = softItem.text("VersionName").orEmpty().ifBlank { versionCode.toString() }

        val download = softItem["DownloadUrl"] as? JsonObject
        val rawUrl = download?.text("FullFileUrl")
            ?: download?.text("FileUrl")
            ?: softItem.text("FileUrl")
            ?: return null
        val downloadUrl = StoreHttp.upgradeToHttps(rawUrl)
        if (downloadUrl.isBlank()) return null

        val sizeBytes = download?.number("FileSize") ?: softItem.number("FileSize") ?: 0L
        if (sizeBytes <= 0L) return null

        val checksum = (download?.text("FileMd5") ?: softItem.text("FileMd5"))
            ?.trim()
            ?.takeIf { md5Pattern.matches(it) }
            ?.lowercase()
            .orEmpty()
        val changelog = softItem.text("UpdateDescription") ?: data.text("OneWord").orEmpty()
        val appId = data.number("SoftId") ?: data.number("Id") ?: softItem.number("SoftId") ?: 0L

        return StoreReleaseInfo(
            storeId = StoreCatalog.ID_NUBIA,
            versionCode = versionCode,
            versionName = versionName,
            sizeBytes = sizeBytes,
            changelog = changelog,
            appId = appId,
            downloadUrl = downloadUrl,
            checksum = checksum,
            exactSizeBytes = sizeBytes,
        )
    }

    fun expectedMd5(checksum: String): ExpectedHash? =
        checksum.trim().takeIf { md5Pattern.matches(it) }?.let { ExpectedHash(HashAlgorithm.MD5, it.lowercase()) }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { b -> "%02x".format(java.util.Locale.US, b.toInt() and 0xff) }
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

    private fun JsonObject.number(key: String): Long? {
        val p = this[key] as? JsonPrimitive ?: return null
        return p.longOrNull ?: p.contentOrNull?.trim()?.toLongOrNull()
    }

    private fun JsonObject.flag(key: String): Boolean {
        val p = this[key] as? JsonPrimitive ?: return false
        return p.booleanOrNull == true || (p.longOrNull ?: 0L) != 0L
    }
}
