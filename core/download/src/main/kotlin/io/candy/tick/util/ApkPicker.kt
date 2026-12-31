package io.candy.tick.util

import io.candy.tick.data.model.ApkAsset

/**
 * 多 APK 自动选择（Obtainium 哲学：唯一候选直接选；多候选按文件名 ABI 标记匹配
 * SUPPORTED_ABIS（优先设备 ABI，再找 universal）；无标记无法区分则手选。
 * 自动选择仅为默认选中，完整资产列表始终可见可改选。
 */
object ApkPicker {

    /** ABI 别名表（覆盖变体，取自 Obtainium #2416 实战教训） */
    private val abiPatterns = mapOf(
        "arm64-v8a" to listOf("arm64-v8a", "arm64_v8a", "arm64", "aarch64"),
        "armeabi-v7a" to listOf("armeabi-v7a", "armeabi_v7a", "armv7a", "armv7", "arm", "armhf"),
        "x86_64" to listOf("x86_64", "x86-64", "x64", "amd64"),
        "x86" to listOf("x86(?![-_]64)", "i[3-6]86"),
        "universal" to listOf("universal", "all", "multi"),
    ).mapValues { (_, aliases) ->
        Regex("(?<![a-z0-9])(?:${aliases.joinToString("|")})(?![a-z0-9])", RegexOption.IGNORE_CASE)
    }

    /** 精确分包 ABI 模式（供 PackageBundleExtractor 共用，不含过于宽泛的裸 arm 词） */
    private val splitAbiPatterns: Map<String, Regex> = mapOf(
        "arm64-v8a" to Regex("(?<![a-z0-9])(?:arm64_v8a|arm64-v8a|arm64|aarch64)(?![a-z0-9])", RegexOption.IGNORE_CASE),
        "armeabi-v7a" to Regex("(?<![a-z0-9])(?:armeabi_v7a|armeabi-v7a|armv7a|armv7)(?![a-z0-9])", RegexOption.IGNORE_CASE),
        "x86_64" to Regex("(?<![a-z0-9])(?:x86_64|x86-64|x64|amd64)(?![a-z0-9])", RegexOption.IGNORE_CASE),
        "x86" to Regex("(?<![a-z0-9])x86(?![-_]64|[a-z0-9])", RegexOption.IGNORE_CASE),
    )

    internal fun matchedSplitAbis(name: String): Set<String> =
        splitAbiPatterns.filterValues { it.containsMatchIn(name) }.keys

    /** release 资产中的 Android 安装包候选（.apk/.apks/.xapk/.apkm，与 GitHubApi 过滤口径一致） */
    fun apkCandidates(assets: List<ApkAsset>): List<ApkAsset> =
        assets.filter { isPackageAsset(it.name) }

    fun isPackageAsset(name: String): Boolean = packageExtension(name) != null

    fun packageExtension(name: String): String? =
        name.substringAfterLast('.', "").lowercase().takeIf { it in packageExtensions }

    private val packageExtensions = setOf("apk", "apks", "xapk", "apkm")

    private val versionTokenRegex = Regex(
        """(?<![a-z0-9])v?\d+(?:\.\d+)+(?:[-._]?(?:alpha|beta|rc|pre|preview|dev|nightly|snapshot)\d*)?(?![a-z0-9])""",
        RegexOption.IGNORE_CASE,
    )
    private val commitHashRegex = Regex("""(?<![a-z0-9])[0-9a-f]{7,40}(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val multiSepRegex = Regex("""[-._\s]+""")

    data class PickResult(
        val asset: ApkAsset?,
        val isAuto: Boolean,
        val fromMemory: Boolean = false,
    )

    /**
     * 提取安装包的「去版本变体特征」：去掉版本号与 commit 哈希，保留应用名、渠道/变体词（如 foss/gms/play）和 ABI。
     * 例：`app-v1.2.3-arm64-foss.apk` 与 `app-v1.3.0-arm64-foss.apk` 归一化为同一特征。
     */
    fun variantSignature(assetName: String): String {
        val ext = packageExtension(assetName)
        val stem = if (ext != null) assetName.dropLast(ext.length + 1) else assetName
        val normalized = stem.lowercase()
            .replace(versionTokenRegex, "-")
            .replace(commitHashRegex) { m -> if (m.value.any { it in 'a'..'f' }) "-" else m.value }
            .replace(multiSepRegex, "-")
            .trim('-')
        return if (ext != null) "$normalized.$ext" else normalized
    }

    /**
     * @return selected = 推荐项（null = 无法自动区分）；auto = 是否自动选中
     */
    fun pick(assets: List<ApkAsset>, supportedAbis: List<String>): Pair<ApkAsset?, Boolean> {
        val res = pickWithPreference(assets, supportedAbis, preferredPattern = null)
        return res.asset to res.isAuto
    }

    fun pickWithPreference(
        assets: List<ApkAsset>,
        supportedAbis: List<String>,
        preferredPattern: String? = null,
    ): PickResult {
        val candidates = apkCandidates(assets)
        if (candidates.isEmpty()) return PickResult(null, isAuto = false)
        if (candidates.size == 1) return PickResult(candidates.first(), isAuto = true)

        // 0) 优先按上次下载的变体特征精确匹配（解决同 ABI 多渠道变体反复手选问题）
        val pattern = preferredPattern?.takeIf { it.isNotBlank() }
        if (pattern != null) {
            val remembered = candidates.singleOrNull { variantSignature(it.name) == pattern }
            if (remembered != null) {
                return PickResult(remembered, isAuto = true, fromMemory = true)
            }
        }

        // 1) 精确匹配设备 ABI（顺序即优先级）
        for (abi in supportedAbis) {
            val abiRegex = abiPatterns[abi] ?: continue
            val matches = candidates.filter { abiRegex.containsMatchIn(it.name) }
            if (matches.isNotEmpty()) {
                val selected = matches.singleOrNull()
                return PickResult(selected, isAuto = selected != null)
            }
        }
        // 2) universal 兜底
        val universal = candidates.singleOrNull { abiPatterns.getValue("universal").containsMatchIn(it.name) }
        return PickResult(universal, isAuto = universal != null)
    }
}
