@file:UseSerializers(InstantSerializer::class)

package io.candy.tick.data.model

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

@Serializable
data class ApkAsset(
    val name: String,
    val url: String,
    val size: Long = 0,
    val updatedAt: Instant? = null,
    val browserUrl: String? = null,
    val sha256: String? = null,
)

@Serializable
data class DownloadedApk(
    val fileName: String,
    val version: String,
    val packageName: String? = null,
    val assetName: String? = null,
    val store: StoreApkDetails? = null,
    val assetUpdatedAt: Instant? = null,
    val assetSize: Long? = null,
) {
    val displayAssetName: String get() = assetName ?: fileName

    /** 校验本地已下载包是否仍对应远端当前资产（防滚动 tag 覆盖后误装旧包）。 */
    fun matchesAsset(asset: ApkAsset): Boolean {
        if (displayAssetName != asset.name) return false
        if (assetUpdatedAt != null && asset.updatedAt != null && asset.updatedAt > assetUpdatedAt) return false
        if (assetSize != null && asset.size > 0L && assetSize != asset.size) return false
        return true
    }
}

/** Only created after the base APK and every expected split have passed verification. */
@Serializable
data class StoreApkDetails(
    val sourceId: String,
    val versionCode: Long,
    val splits: List<String> = emptyList(),
    val localCertificate: String = "",
    val warn32Bit: Boolean = false,
    val sessionId: Int? = null,
    val verifiedLengths: List<Long> = emptyList(),
    val signatureVerified: Boolean = false,
    val checksum: String = "",
)
