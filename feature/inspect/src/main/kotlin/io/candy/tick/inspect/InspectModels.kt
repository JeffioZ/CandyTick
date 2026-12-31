package io.candy.tick.inspect

import kotlinx.serialization.Serializable

/**
 * LibChecker-aligned ABI constants & metadata.
 * Matches upstream `com.absinthe.libchecker.constant.Constants`.
 */
object AbiCode {
    const val ERROR = -1
    const val ARMV8 = 0
    const val ARMV7 = 1
    const val ARMV5 = 2
    const val NO_LIBS = 3
    const val X86_64 = 4
    const val X86 = 5
    const val MIPS64 = 6
    const val MIPS = 7
    const val RISCV64 = 8
    const val RISCV32 = 9
    const val OVERLAY = 10
    const val MULTI_ARCH = 100

    fun baseAbi(abi: Int): Int = if (abi >= MULTI_ARCH) abi % MULTI_ARCH else abi

    fun isMultiArch(abi: Int): Boolean = abi >= MULTI_ARCH

    fun is64Bit(abi: Int): Boolean = when (baseAbi(abi)) {
        ARMV8, X86_64, MIPS64, RISCV64 -> true
        else -> false
    }

    fun is32Bit(abi: Int): Boolean = when (baseAbi(abi)) {
        ARMV7, ARMV5, X86, MIPS, RISCV32 -> true
        else -> false
    }

    fun label(abi: Int): String = when (baseAbi(abi)) {
        ARMV8 -> "arm64-v8a"
        ARMV7 -> "armeabi-v7a"
        ARMV5 -> "armeabi"
        X86_64 -> "x86_64"
        X86 -> "x86"
        MIPS64 -> "mips64"
        MIPS -> "mips"
        RISCV64 -> "riscv64"
        RISCV32 -> "riscv32"
        NO_LIBS -> "No Libs"
        OVERLAY -> "Overlay"
        else -> "Unknown"
    }

    fun bitBadge(abi: Int): String? = when {
        baseAbi(abi) == NO_LIBS -> "NO LIBS"
        baseAbi(abi) == OVERLAY -> "OVERLAY"
        is64Bit(abi) -> "64 BIT"
        is32Bit(abi) -> "32 BIT"
        else -> null
    }

    fun fromDirName(dirName: String): Int? = when (dirName) {
        "arm64-v8a" -> ARMV8
        "armeabi-v7a" -> ARMV7
        "armeabi" -> ARMV5
        "x86_64" -> X86_64
        "x86" -> X86
        "mips64" -> MIPS64
        "mips" -> MIPS
        "riscv64" -> RISCV64
        "riscv32" -> RISCV32
        else -> null
    }
}

/**
 * LibChecker-Rules v5 `rules_table.type` integers.
 */
object RuleType {
    const val NATIVE = 0
    const val SERVICE = 1
    const val ACTIVITY = 2
    const val RECEIVER = 3
    const val PROVIDER = 4
    const val DEX = 5
    const val STATIC = 6
    const val METADATA = 7
    const val PERMISSION = 8

    fun categoryDir(type: Int): String = when (type) {
        NATIVE -> "native-libs"
        SERVICE -> "services-libs"
        ACTIVITY -> "activities-libs"
        RECEIVER -> "receivers-libs"
        PROVIDER -> "providers-libs"
        DEX -> "dex-libs"
        STATIC -> "static-libs"
        METADATA -> "metadata-libs"
        PERMISSION -> "permissions-libs"
        else -> "native-libs"
    }
}

enum class RulesRepo(val key: String, val displayName: String) {
    GITLAB("gitlab", "GitLab"),
    GITHUB("github", "GitHub");

    companion object {
        fun fromKey(key: String?): RulesRepo =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: GITLAB
    }
}

enum class SnapshotKeepMode(val key: String) {
    ASK("notify"),
    KEEP("keep"),
    DISCARD("discard");

    companion object {
        fun fromKey(key: String?): SnapshotKeepMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: ASK
    }
}

enum class AppSortMode(val key: String, val defaultAscending: Boolean = false) {
    NAME("name", true),
    UPDATE_TIME("update_time"),
    INSTALL_TIME("install_time"),
    SIZE("size"),
    TARGET_API("target_api");

    companion object {
        fun fromKey(key: String?): AppSortMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NAME
    }
}

enum class LibSortMode(val key: String, val defaultAscending: Boolean = false) {
    SIZE("size"),
    NAME("name", true);

    companion object {
        fun fromKey(key: String?): LibSortMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SIZE
    }
}

/**
 * All preferences default 100% to LibChecker upstream defaults:
 * - AdvancedOptions.DEFAULT_OPTIONS
 * - AdvancedOptions.ITEM_DEFAULT_OPTIONS
 * - SnapshotOptions.DEFAULT_OPTIONS (all false)
 * - GlobalValues (repo = GitLab, snapshotKeep = notify/ask, libSortMode = SIZE, apkAnalytics = true)
 */
@Serializable
data class InspectPrefs(
    // App list appearance (AdvancedOptions)
    val showTargetApi: Boolean = true,
    val showAndroidVersion: Boolean = false,
    val showMinApi: Boolean = false,
    val showCompileApi: Boolean = false,
    val tintAbiLabel: Boolean = false,

    // App list filters (AdvancedOptions.DEFAULT_OPTIONS: all 5 true)
    val showSystemApps: Boolean = true,
    val showSystemFrameworkApps: Boolean = true,
    val showOverlays: Boolean = true,
    val show64BitApps: Boolean = true,
    val show32BitApps: Boolean = true,

    // App list sort
    val sortModeKey: String = AppSortMode.NAME.key,
    val sortAscending: Boolean = true,

    // Detail sort & rule language
    val libSortModeKey: String = LibSortMode.SIZE.key,
    val libSortAscending: Boolean? = null,
    val ruleLanguage: String = "zh",

    // Snapshot display options (SnapshotOptions.DEFAULT_OPTIONS = 0)
    val snapshotShowUpdateTime: Boolean = false,
    val snapshotHideNoCompChange: Boolean = false,
    val snapshotDiffHighlight: Boolean = false,
    val snapshotDiffEmphasis: Boolean = false,
    val snapshotUseIecUnit: Boolean = false,

    // Settings
    val rulesRepoKey: String = RulesRepo.GITLAB.key,
    val rulesAutoUpdate: Boolean = true,
    val snapshotKeepKey: String = SnapshotKeepMode.ASK.key,
    val snapshotAutoRemoveThreshold: Int = -1,
    val apkAnalyticsEnabled: Boolean = true,
) {
    val sortMode: AppSortMode get() = AppSortMode.fromKey(sortModeKey)
    val libSortMode: LibSortMode get() = LibSortMode.fromKey(libSortModeKey)
    val effectiveLibSortAscending: Boolean get() = libSortAscending ?: libSortMode.defaultAscending
    val rulesRepo: RulesRepo get() = RulesRepo.fromKey(rulesRepoKey)
    val snapshotKeepMode: SnapshotKeepMode get() = SnapshotKeepMode.fromKey(snapshotKeepKey)

    val isAppearanceCustomized: Boolean
        get() = !showTargetApi || showAndroidVersion || showMinApi || showCompileApi || tintAbiLabel

    val isFilterCustomized: Boolean
        get() = !showSystemApps || !showSystemFrameworkApps || !showOverlays || !show64BitApps || !show32BitApps

    val isSortCustomized: Boolean
        get() = sortMode != AppSortMode.NAME || !sortAscending

    val isSnapshotOptionsCustomized: Boolean
        get() = snapshotShowUpdateTime || snapshotHideNoCompChange || snapshotDiffHighlight || snapshotDiffEmphasis || snapshotUseIecUnit
}

@Serializable
data class InspectAppItem(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val abi: Int,
    val targetSdk: Int,
    val minSdk: Int,
    val compileSdk: Int,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val packageSizeBytes: Long,
    val isSystem: Boolean,
    val isSystemFramework: Boolean,
    val isOverlay: Boolean,
    val isSplitApk: Boolean,
    val isEnabled: Boolean,
    val sourceDir: String?,
)

data class RuleEntity(
    val id: Int,
    val name: String,
    val label: String,
    val labelEn: String?,
    val type: Int,
    val iconIndex: Int,
    val isRegexRule: Boolean,
    val regexName: String?,
    val priority: Int,
) {
    fun displayLabel(language: String): String =
        if (language.startsWith("zh", ignoreCase = true)) {
            label.ifBlank { labelEn.orEmpty() }
        } else {
            labelEn?.takeIf { it.isNotBlank() } ?: label
        }
}

data class RulesStatus(
    val dataVersion: Int,
    val ruleCount: Int,
    val sourceRevision: String,
    val hasLocalDb: Boolean,
    val latestRemoteVersion: Int? = null,
    val hasUpdate: Boolean = false,
)

@Serializable
data class CloudLibDetailEntry(
    val locale: String,
    val label: String,
    val devTeam: String,
    val ruleContributors: List<String>,
    val description: String,
    val relativeUrl: String,
)

data class CloudLibDetail(
    val uuid: String,
    val entries: List<CloudLibDetailEntry>,
)

data class ElfInfo(
    val isElf: Boolean = false,
    val is64Bit: Boolean = false,
    val elfType: Int = -1,
    val machine: Int = -1,
    val minPageSize: Long = -1L,
    val zipAlignment: Long = -1L,
    val isStripped: Boolean? = null,
    val neededLibs: List<String> = emptyList(),
    val hasJniOnLoad: Boolean = false,
) {
    val isElf16KbAligned: Boolean
        get() = isElf && minPageSize >= 16_384L

    val isZip16KbAligned: Boolean
        get() = zipAlignment < 0L || zipAlignment >= 16_384L

    val is16KbAligned: Boolean
        get() = isElf16KbAligned && isZip16KbAligned

    val elfClassLabel: String
        get() = when {
            !isElf -> "Not ELF"
            is64Bit -> "ELF64"
            else -> "ELF32"
        }

    val pageSizeLabel: String
        get() = formatAlignment(minPageSize)

    val zipAlignmentLabel: String
        get() = formatAlignment(zipAlignment)

    private fun formatAlignment(bytes: Long): String = when {
        bytes <= 0L -> "—"
        bytes >= 1_024L && bytes % 1_024L == 0L -> "${bytes / 1_024L} KB"
        bytes >= 16_384L -> "16 KB"
        bytes >= 4_096L -> "4 KB"
        else -> "$bytes B"
    }
}

data class NativeLibItem(
    val name: String,
    val abiDir: String,
    val sizeBytes: Long,
    val sourcePath: String,
    val apkFileName: String,
    val elfInfo: ElfInfo,
    val rule: RuleEntity? = null,
)

data class ComponentItem(
    val name: String,
    val processName: String,
    val enabled: Boolean,
    val exported: Boolean,
    val rule: RuleEntity? = null,
)

data class PermissionItem(
    val name: String,
    val granted: Boolean,
    val protectionLevel: String,
    val rule: RuleEntity? = null,
)

data class MetadataItem(
    val name: String,
    val value: String,
    val rule: RuleEntity? = null,
)

data class StaticLibItem(
    val name: String,
    val version: Long,
    val path: String,
    val rule: RuleEntity? = null,
)

data class DexLibItem(
    val name: String,
    val rule: RuleEntity? = null,
)

data class SignatureInfo(
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validUntil: String,
    val md5: String,
    val sha1: String,
    val sha256: String,
    val algorithm: String,
)

enum class FeatureKind {
    APP_INFO,
    INSTALL_SOURCE,
    PAGE_SIZE_16KB,
    KOTLIN,
    COMPOSE,
    AGP,
    SPLIT_APKS,
    XPOSED,
    PLAY_SIGNING,
    PWA,
    CLOUD_RULE,
}

data class FeatureBadge(
    val kind: FeatureKind,
    val title: String,
    val summary: String,
    val detailLines: List<Pair<String, String>> = emptyList(),
    val sourceUrl: String? = null,
    val packageNameRef: String? = null,
    val isPositive: Boolean? = null,
    val chipLabel: String? = null,
    val cloudRuleId: String? = null,
)

data class LaunchActivityItem(
    val label: String,
    val className: String,
    val packageName: String,
)

data class AppDetailData(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val abi: Int,
    val targetSdk: Int,
    val minSdk: Int,
    val compileSdk: Int,
    val packageSizeBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val isExternalApk: Boolean,
    val sourceDir: String?,
    val splitSourceDirs: List<String>,
    val installSource: String?,
    val features: List<FeatureBadge>,
    val appProperties: List<Pair<String, String>>,
    val localeResources: List<String>,
    val nativeLibsByDir: Map<String, List<NativeLibItem>>,
    val services: List<ComponentItem>,
    val activities: List<ComponentItem>,
    val receivers: List<ComponentItem>,
    val providers: List<ComponentItem>,
    val permissions: List<PermissionItem>,
    val metadata: List<MetadataItem>,
    val staticLibs: List<StaticLibItem>,
    val signatures: List<SignatureInfo>,
    val launchActivities: List<LaunchActivityItem>,
    val preloadedDexLibs: List<DexLibItem>? = null,
    val chartSignals: io.candy.tick.inspect.engine.ChartEvalSignals? = null,
)

// ── Snapshot Models ──

@Serializable
data class SnapshotAppRecord(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val abi: Int,
    val targetSdk: Int,
    val minSdk: Int,
    val compileSdk: Int,
    val packageSizeBytes: Long,
    val isSystem: Boolean,
    val nativeLibs: List<SnapshotNativeEntry> = emptyList(),
    val packageEntries: List<SnapshotPackageEntry> = emptyList(),
    val services: List<String> = emptyList(),
    val activities: List<String> = emptyList(),
    val receivers: List<String> = emptyList(),
    val providers: List<String> = emptyList(),
    val permissions: List<String> = emptyList(),
    val metadata: Map<String, String> = emptyMap(),
)

@Serializable
data class SnapshotNativeEntry(
    val name: String,
    val sizeBytes: Long,
)

@Serializable
data class SnapshotPackageEntry(
    val name: String,
    val sizeBytes: Long,
    val crc32: Long,
    val classCount: Int = -1,
)

data class SnapshotMeta(
    val timestamp: Long,
    val appCount: Int,
    val recentPackages: List<String> = emptyList(),
)

enum class DiffKind {
    ADDED,
    REMOVED,
    CHANGED,
    MOVED,
}

data class DiffItemRow(
    val name: String,
    val kind: DiffKind,
    val oldDetail: String? = null,
    val newDetail: String? = null,
    val ruleType: Int? = null,
    val rule: RuleEntity? = null,
)

data class SnapshotDiffItem(
    val packageName: String,
    val oldLabel: String?,
    val newLabel: String?,
    val oldVersionName: String?,
    val newVersionName: String?,
    val oldVersionCode: Long?,
    val newVersionCode: Long?,
    val oldAbi: Int?,
    val newAbi: Int?,
    val oldTargetSdk: Int?,
    val newTargetSdk: Int?,
    val oldMinSdk: Int?,
    val newMinSdk: Int?,
    val oldCompileSdk: Int?,
    val newCompileSdk: Int?,
    val oldPackageSize: Long?,
    val newPackageSize: Long?,
    val oldUpdateTime: Long? = null,
    val updateTime: Long,
    val isNewInstalled: Boolean,
    val isDeleted: Boolean,
    val packageDiffs: List<DiffItemRow> = emptyList(),
    val nativeDiffs: List<DiffItemRow>,
    val serviceDiffs: List<DiffItemRow>,
    val activityDiffs: List<DiffItemRow>,
    val receiverDiffs: List<DiffItemRow>,
    val providerDiffs: List<DiffItemRow>,
    val permissionDiffs: List<DiffItemRow>,
    val metadataDiffs: List<DiffItemRow>,
) {
    val displayLabel: String get() = newLabel ?: oldLabel ?: packageName

    val hasMetaChanged: Boolean
        get() = !isNewInstalled && !isDeleted && (
            oldVersionCode != newVersionCode ||
                oldVersionName != newVersionName ||
                oldAbi != newAbi ||
                oldTargetSdk != newTargetSdk ||
                oldMinSdk != newMinSdk ||
                oldCompileSdk != newCompileSdk ||
                oldLabel != newLabel ||
                oldPackageSize != newPackageSize ||
                (oldUpdateTime != null && oldUpdateTime != updateTime)
            )

    private val rowKindMask: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var mask = 0
        for (row in allRows()) {
            mask = mask or when (row.kind) {
                DiffKind.ADDED -> 1
                DiffKind.REMOVED -> 2
                DiffKind.CHANGED -> 4
                DiffKind.MOVED -> 8
            }
            if (mask == 15) break
        }
        mask
    }

    val hasRowAdded: Boolean
        get() = (rowKindMask and 1) != 0

    val hasRowRemoved: Boolean
        get() = (rowKindMask and 2) != 0

    val hasRowChanged: Boolean
        get() = (rowKindMask and 4) != 0

    val hasRowMoved: Boolean
        get() = (rowKindMask and 8) != 0

    val hasAdded: Boolean
        get() = isNewInstalled || hasRowAdded

    val hasRemoved: Boolean
        get() = isDeleted || hasRowRemoved

    val hasChanged: Boolean
        get() = hasMetaChanged || hasRowChanged

    val hasMoved: Boolean
        get() = hasRowMoved

    val hasComponentChanges: Boolean
        get() = packageDiffs.isNotEmpty() ||
            nativeDiffs.isNotEmpty() ||
            serviceDiffs.isNotEmpty() ||
            activityDiffs.isNotEmpty() ||
            receiverDiffs.isNotEmpty() ||
            providerDiffs.isNotEmpty() ||
            permissionDiffs.isNotEmpty() ||
            metadataDiffs.isNotEmpty()

    val hasAnyDiff: Boolean
        get() = isNewInstalled || isDeleted || hasChanged || hasComponentChanges

    fun allRows(): Sequence<DiffItemRow> =
        packageDiffs.asSequence() +
            nativeDiffs.asSequence() +
            serviceDiffs.asSequence() +
            activityDiffs.asSequence() +
            receiverDiffs.asSequence() +
            providerDiffs.asSequence() +
            permissionDiffs.asSequence() +
            metadataDiffs.asSequence()
}
