package io.candy.tick.inspect.engine

import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.AppDetailData
import io.candy.tick.inspect.PermissionItem
import io.candy.tick.inspect.RuleEntity
import io.candy.tick.inspect.RuleType

enum class PreInstallRisk {
    CLEAN,
    NOTICE,
    CAUTION,
}

enum class AlignmentDelta {
    NO_NATIVE,
    ALIGNED,
    UNALIGNED,
    ADDED,
    LOST,
}

data class PreInstallSdkEntry(
    val ruleId: Int,
    val label: String,
    val labelEn: String,
    val sampleName: String,
    val sourceType: Int,
)

data class PreInstallDiffReport(
    val isFirstInstall: Boolean = false,
    val installedVersionName: String,
    val candidateVersionName: String,
    val installedSizeBytes: Long,
    val candidateSizeBytes: Long,
    val sizeDeltaBytes: Long,
    val installedAbi: Int,
    val candidateAbi: Int,
    val abiDowngradedTo32Bit: Boolean,
    val alignmentDelta: AlignmentDelta,
    val installedTargetSdk: Int,
    val candidateTargetSdk: Int,
    val addedSensitivePermissions: List<PermissionItem>,
    val removedSensitivePermissions: List<PermissionItem>,
    val addedSdks: List<PreInstallSdkEntry>,
    val removedSdks: List<PreInstallSdkEntry>,
    val addedNativeLibCount: Int,
    val removedNativeLibCount: Int,
    val risk: PreInstallRisk,
) {
    val hasNotableChanges: Boolean
        get() = addedSensitivePermissions.isNotEmpty() ||
            addedSdks.isNotEmpty() ||
            abiDowngradedTo32Bit ||
            alignmentDelta == AlignmentDelta.LOST ||
            alignmentDelta == AlignmentDelta.ADDED ||
            sizeDeltaBytes >= LARGE_SIZE_INCREASE_BYTES ||
            (installedTargetSdk > 0 && candidateTargetSdk > 0 && candidateTargetSdk != installedTargetSdk)

    companion object {
        const val LARGE_SIZE_INCREASE_BYTES = 10L * 1024L * 1024L
    }
}

/**
 * 纯本地静态「安装前体检」比对引擎：
 * 对比当前已安装版本与待安装 APK 的敏感权限、已知第三方 SDK、体积、ABI 架构、16KB 页对齐与 TargetSDK 变化。
 */
object PreInstallDiffEngine {

    private val HIGH_IMPACT_PERMISSIONS = setOf(
        "android.permission.QUERY_ALL_PACKAGES",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.MANAGE_EXTERNAL_STORAGE",
        "android.permission.WRITE_SETTINGS",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
    )

    fun compare(installed: AppDetailData, candidate: AppDetailData): PreInstallDiffReport {
        val oldSensitive = installed.permissions
            .filter(::isSensitivePermission)
            .associateBy { it.name }
        val newSensitive = candidate.permissions
            .filter(::isSensitivePermission)
            .associateBy { it.name }

        val addedSensitive = newSensitive.values
            .filter { it.name !in oldSensitive }
            .sortedBy { it.name }
        val removedSensitive = oldSensitive.values
            .filter { it.name !in newSensitive }
            .sortedBy { it.name }

        val oldSdks = extractKnownSdks(installed)
        val newSdks = extractKnownSdks(candidate)
        val addedSdks = newSdks.values
            .filter { it.ruleId !in oldSdks }
            .sortedBy { it.label.lowercase() }
        val removedSdks = oldSdks.values
            .filter { it.ruleId !in newSdks }
            .sortedBy { it.label.lowercase() }

        val oldNativeNames = installed.nativeLibsByDir.values.asSequence().flatten().map { it.name }.toSet()
        val newNativeNames = candidate.nativeLibsByDir.values.asSequence().flatten().map { it.name }.toSet()
        val addedNativeCount = (newNativeNames - oldNativeNames).size
        val removedNativeCount = (oldNativeNames - newNativeNames).size

        val oldHas64 = AbiCode.is64Bit(installed.abi)
        val newIs32Only = AbiCode.is32Bit(candidate.abi)
        val abiDowngradedTo32Bit = oldHas64 && newIs32Only

        val old16Kb = check16KbStatus(installed)
        val new16Kb = check16KbStatus(candidate)
        val alignmentDelta = when {
            old16Kb == null && new16Kb == null -> AlignmentDelta.NO_NATIVE
            old16Kb == true && new16Kb == false -> AlignmentDelta.LOST
            (old16Kb == false || old16Kb == null) && new16Kb == true -> AlignmentDelta.ADDED
            new16Kb == true -> AlignmentDelta.ALIGNED
            new16Kb == false -> AlignmentDelta.UNALIGNED
            else -> AlignmentDelta.NO_NATIVE
        }

        val sizeDelta = if (installed.packageSizeBytes > 0L && candidate.packageSizeBytes > 0L) {
            candidate.packageSizeBytes - installed.packageSizeBytes
        } else {
            0L
        }

        val targetDowngraded = installed.targetSdk > 0 && candidate.targetSdk > 0 &&
            candidate.targetSdk < installed.targetSdk

        val risk = when {
            addedSensitive.isNotEmpty() ||
                addedSdks.isNotEmpty() ||
                abiDowngradedTo32Bit ||
                alignmentDelta == AlignmentDelta.LOST -> PreInstallRisk.CAUTION
            sizeDelta >= PreInstallDiffReport.LARGE_SIZE_INCREASE_BYTES ||
                targetDowngraded -> PreInstallRisk.NOTICE
            else -> PreInstallRisk.CLEAN
        }

        return PreInstallDiffReport(
            isFirstInstall = false,
            installedVersionName = installed.versionName,
            candidateVersionName = candidate.versionName,
            installedSizeBytes = installed.packageSizeBytes,
            candidateSizeBytes = candidate.packageSizeBytes,
            sizeDeltaBytes = sizeDelta,
            installedAbi = installed.abi,
            candidateAbi = candidate.abi,
            abiDowngradedTo32Bit = abiDowngradedTo32Bit,
            alignmentDelta = alignmentDelta,
            installedTargetSdk = installed.targetSdk,
            candidateTargetSdk = candidate.targetSdk,
            addedSensitivePermissions = addedSensitive,
            removedSensitivePermissions = removedSensitive,
            addedSdks = addedSdks,
            removedSdks = removedSdks,
            addedNativeLibCount = addedNativeCount,
            removedNativeLibCount = removedNativeCount,
            risk = risk,
        )
    }

    /** 本机尚未安装该应用时的「首装速览」：直接提取待装包的敏感权限、已知 SDK、体积、架构与 16KB 对齐状态。 */
    fun inspectFirstInstall(candidate: AppDetailData): PreInstallDiffReport {
        val sensitive = candidate.permissions
            .filter(::isSensitivePermission)
            .distinctBy { it.name }
            .sortedBy { it.name }
        val sdks = extractKnownSdks(candidate).values
            .sortedBy { it.label.lowercase() }
        val nativeCount = candidate.nativeLibsByDir.values
            .asSequence()
            .flatten()
            .map { it.name }
            .distinct()
            .count()

        val alignment = when (check16KbStatus(candidate)) {
            true -> AlignmentDelta.ALIGNED
            false -> AlignmentDelta.UNALIGNED
            null -> AlignmentDelta.NO_NATIVE
        }
        val hasHighImpactPerm = sensitive.any { it.name in HIGH_IMPACT_PERMISSIONS }
        val is32Only = AbiCode.is32Bit(candidate.abi)
        val risk = when {
            hasHighImpactPerm -> PreInstallRisk.CAUTION
            sensitive.isNotEmpty() || sdks.isNotEmpty() || is32Only || alignment == AlignmentDelta.UNALIGNED ->
                PreInstallRisk.NOTICE
            else -> PreInstallRisk.CLEAN
        }

        return PreInstallDiffReport(
            isFirstInstall = true,
            installedVersionName = "",
            candidateVersionName = candidate.versionName,
            installedSizeBytes = 0L,
            candidateSizeBytes = candidate.packageSizeBytes,
            sizeDeltaBytes = candidate.packageSizeBytes,
            installedAbi = 0,
            candidateAbi = candidate.abi,
            abiDowngradedTo32Bit = false,
            alignmentDelta = alignment,
            installedTargetSdk = 0,
            candidateTargetSdk = candidate.targetSdk,
            addedSensitivePermissions = sensitive,
            removedSensitivePermissions = emptyList(),
            addedSdks = sdks,
            removedSdks = emptyList(),
            addedNativeLibCount = nativeCount,
            removedNativeLibCount = 0,
            risk = risk,
        )
    }

    private fun isSensitivePermission(item: PermissionItem): Boolean =
        item.protectionLevel == "dangerous" || item.name in HIGH_IMPACT_PERMISSIONS

    private fun extractKnownSdks(data: AppDetailData): Map<Int, PreInstallSdkEntry> {
        val out = LinkedHashMap<Int, PreInstallSdkEntry>()
        fun record(rule: RuleEntity?, rawName: String, type: Int) {
            if (rule == null) return
            if (rule.id !in out) {
                val en = rule.labelEn?.takeIf { it.isNotBlank() }
                val primary = rule.label.ifBlank { en ?: rawName }
                out[rule.id] = PreInstallSdkEntry(
                    ruleId = rule.id,
                    label = primary,
                    labelEn = en ?: primary,
                    sampleName = rawName,
                    sourceType = type,
                )
            }
        }
        data.nativeLibsByDir.values.forEach { libs ->
            libs.forEach { record(it.rule, it.name, RuleType.NATIVE) }
        }
        data.services.forEach { record(it.rule, it.name, RuleType.SERVICE) }
        data.receivers.forEach { record(it.rule, it.name, RuleType.RECEIVER) }
        data.providers.forEach { record(it.rule, it.name, RuleType.PROVIDER) }
        data.activities.forEach { record(it.rule, it.name, RuleType.ACTIVITY) }
        return out
    }

    /** Returns null when the app has no 64-bit ELF native libraries; true if all 64-bit ELFs are 16KB-aligned. */
    private fun check16KbStatus(data: AppDetailData): Boolean? {
        val elf64 = data.nativeLibsByDir.values
            .asSequence()
            .flatten()
            .filter { it.elfInfo.isElf && it.elfInfo.is64Bit }
            .toList()
        if (elf64.isEmpty()) return null
        return elf64.all { it.elfInfo.is16KbAligned }
    }
}
