@file:UseSerializers(InstantSerializer::class)

package io.candy.tick.data.model

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

@Serializable
enum class FdroidMirror { OFFICIAL, TUNA }

@Serializable
enum class MeteredDownloadPolicy(val thresholdBytes: Long) {
    ALWAYS_ALLOW(Long.MAX_VALUE),
    OVER_50MB(50L * 1024 * 1024),
    OVER_200MB(200L * 1024 * 1024),
    ALWAYS_ASK(0L);

    fun requiresConfirmation(bytes: Long?): Boolean = when (this) {
        ALWAYS_ALLOW -> false
        ALWAYS_ASK -> true
        OVER_50MB, OVER_200MB -> bytes == null || bytes <= 0L || bytes > thresholdBytes
    }
}

/** 单个商店返回的候选更新版本。 */
@Serializable
data class StoreReleaseInfo(
    val storeId: String,
    val versionCode: Long,
    val versionName: String,
    val sizeBytes: Long = 0L,
    val changelog: String = "",
    val appId: Long = 0L,
    val downloadUrl: String = "",
    val checksum: String = "",
    val signerSha256s: List<String> = emptyList(),
    val exactSizeBytes: Long? = null,
)

/** 单个本机应用的聚合更新记录（只持久化「确实有更新」的应用，避免 JSON 膨胀）。 */
@Serializable
data class StoreAppUpdate(
    val packageName: String,
    val displayName: String,
    val installedVersionCode: Long,
    val installedVersionName: String,
    val candidates: List<StoreReleaseInfo> = emptyList(),
    val checkedAt: Instant = Instant.EPOCH,
    val unread: Boolean = false,
    val isSystemApp: Boolean? = null,
    val installedCertSha256: String = "",
)

/** 按 packageName|storeId 记录签名核对结论；若本机应用重装导致证书变化，自动失效。 */
@Serializable
data class StoreSignatureRecord(
    val verdict: String, // "MATCH" / "DIFFERENT"
    val localCertSha256: String = "",
    val versionCode: Long? = null,
    val checksum: String = "",
)

/** 商店检查状态；旧版本自动停用的记录继续保留，超时后下次从未覆盖的包接着查。 */
@Serializable
data class StoreHealth(
    val consecutiveFailures: Int = 0,
    val autoDisabled: Boolean = false,
    val lastError: String? = null,
    val nextPackage: String? = null,
    val confirmedVersions: Map<String, Long> = emptyMap(),
)

/** Latest outcome for an eligible application/source pair. A retry keeps the last confirmed result. */
@Serializable
data class StoreSourceCheck(
    val confirmedAt: Instant? = null,
    val versionCode: Long? = null,
    val pending: Boolean = false,
) {
    fun confirms(release: StoreReleaseInfo): Boolean =
        !pending && confirmedAt != null && versionCode == release.versionCode
}

@Serializable
data class StoreAppChecks(
    val installedVersionCode: Long,
    val installedCertSha256: String,
    val sources: Map<String, StoreSourceCheck>,
)

/** 本机已安装应用排序方式（默认按名称升序；支持持久化与二次点击翻转升降序）。 */
@Serializable
enum class InstalledAppSortMode(val defaultAscending: Boolean) {
    NAME(true),
    UPDATED_AT(false),
    INSTALLED_AT(false),
    APK_SIZE(false),
}

/** 应用商店监控设置（精简开关 + 单应用跳过/固定来源）。 */
@Serializable
data class StorePreferences(
    val enabled: Boolean = true,
    val enabledStores: List<String> = emptyList(),
    val priorityCustomized: Boolean = false,
    val includeSystemApps: Boolean = false,
    val xiaomiGrayProbe: Boolean = false,
    val meteredDownloadPolicy: MeteredDownloadPolicy = MeteredDownloadPolicy.OVER_200MB,
    val fdroidMirror: FdroidMirror = defaultFdroidMirror(),
    val excludedPackages: Set<String> = emptySet(),
    val skippedVersions: Map<String, Long> = emptyMap(),
    val pinnedSources: Map<String, String> = emptyMap(),
    val installedSortMode: InstalledAppSortMode = InstalledAppSortMode.NAME,
    val installedSortAscending: Boolean = true,
) {
    /** 总开关开启且至少启用了一个商店源时，才执行本机应用更新扫描、检查与通知。 */
    val isActive: Boolean get() = enabled && enabledStores.isNotEmpty()
    val trackedPackages: Set<String> get() = excludedPackages + skippedVersions.keys + pinnedSources.keys
}

/**
 * 按系统语言选择默认 F-Droid 镜像（中文环境默认清华镜像，非中文默认官方源）。
 * 优先读取系统级 Configuration 语系，避免应用内手动切语言后「恢复默认设置」误按临时应用语系落盘。
 */
fun defaultFdroidMirror(locale: java.util.Locale = systemDefaultLocale()): FdroidMirror =
    if (locale.language.equals("zh", ignoreCase = true)) FdroidMirror.TUNA else FdroidMirror.OFFICIAL

private fun systemDefaultLocale(): java.util.Locale =
    runCatching { android.content.res.Resources.getSystem().configuration.locales.get(0) }
        .getOrNull()
        ?: java.util.Locale.getDefault()

/** 按当前设备品牌与系统语言生成默认的商店监控偏好（六大 OEM 启本机商店，其他品牌默认关闭）。 */
fun defaultStorePreferences(
    deviceOemStoreId: String? = io.candy.tick.data.store.StoreSystemAppPolicy.deviceOemStoreId(),
    locale: java.util.Locale = systemDefaultLocale(),
): StorePreferences = StorePreferences(
    enabled = deviceOemStoreId != null,
    enabledStores = listOfNotNull(deviceOemStoreId),
    fdroidMirror = defaultFdroidMirror(locale),
)

internal fun AppState.withStorePreferenceFor(
    packageName: String,
    observed: Boolean = false,
    transform: (StorePreferences) -> StorePreferences,
): AppState {
    val prefs = transform(settings.storePrefs)
    val previous = storeState.observedPreferencePackages
    val seen = when {
        packageName !in prefs.trackedPackages -> previous - packageName
        observed -> previous + packageName
        else -> previous
    }
    val previouslySeen = storeState.seenUpdateVersions[packageName] ?: 0L
    val skippedThrough = maxOf(settings.storePrefs.skippedVersions[packageName] ?: 0L, prefs.skippedVersions[packageName] ?: 0L)
    val seenVersions = if (skippedThrough > previouslySeen) {
        storeState.seenUpdateVersions + (packageName to skippedThrough)
    } else storeState.seenUpdateVersions
    if (prefs == settings.storePrefs && seen == previous && seenVersions == storeState.seenUpdateVersions) return this
    return copy(
        settings = settings.copy(storePrefs = prefs),
        storeState = storeState.copy(
            observedPreferencePackages = seen,
            seenUpdateVersions = seenVersions,
            sourceChecks = if (packageName in prefs.excludedPackages) storeState.sourceChecks - packageName else storeState.sourceChecks,
        ),
    )
}

/** 应用商店监控持久状态（合并进单 JSON AppState）。 */
@Serializable
data class StoreState(
    val updates: Map<String, StoreAppUpdate> = emptyMap(),
    val signatures: Map<String, StoreSignatureRecord> = emptyMap(),
    val downloaded: Map<String, DownloadedApk> = emptyMap(),
    val health: Map<String, StoreHealth> = emptyMap(),
    val lastCheckedAt: Instant? = null,
    val lastAttemptAt: Instant? = null,
    val lastCheckComplete: Boolean? = null,
    val lastFailedStoreIds: List<String> = emptyList(),
    val observedPreferencePackages: Set<String> = emptySet(),
    // Retained across preference changes and uninstall, so rediscovery does not alert again.
    val seenUpdateVersions: Map<String, Long> = emptyMap(),
    val sourceChecks: Map<String, StoreAppChecks> = emptyMap(),
    val seenUpdateVersionsMigrated: Boolean = false,
    val checkedStores: Set<String>? = null,
    val checkedIncludeSystemApps: Boolean? = null,
    val checkedFdroidMirror: FdroidMirror? = null,
    val checkedXiaomiGrayProbe: Boolean? = null,
) {
    fun signatureKey(packageName: String, storeId: String): String = "$packageName|$storeId"

    /**
     * 当前启用范围是否超出上次检查覆盖范围（新增源 / 扩大到系统应用 / 切换 F-Droid 镜像）。
     * 旧版持久数据（checkedStores == null 且 lastCheckComplete != null）默认视为已覆盖，避免升级后误刷新。
     */
    fun needsScopeCheck(prefs: StorePreferences): Boolean {
        if (!prefs.isActive) return false
        if (lastCheckComplete == null) return true
        val covered = checkedStores ?: return false
        if (prefs.enabledStores.any { it !in covered }) return true
        if (prefs.includeSystemApps && checkedIncludeSystemApps == false) return true
        if (io.candy.tick.data.store.StoreCatalog.ID_FDROID in prefs.enabledStores &&
            checkedFdroidMirror != null &&
            checkedFdroidMirror != prefs.fdroidMirror
        ) return true
        if (io.candy.tick.data.store.StoreCatalog.ID_XIAOMI in prefs.enabledStores &&
            prefs.xiaomiGrayProbe &&
            checkedXiaomiGrayProbe != true
        ) return true
        return false
    }

    /**
     * 结合当前启用源计算有效检查完成态：
     * 若上次检查未完成仅源于部分失败源，且这些失败源现已全部关闭（本机扫描完整），则剩余范围视为已完成。
     */
    fun effectiveLastCheckComplete(
        prefs: StorePreferences,
        scanComplete: Boolean? = null,
    ): Boolean? {
        if (lastCheckComplete == null) return null
        if (scanComplete == false) return false
        if (lastCheckComplete == true) return true
        val stillFailed = lastFailedStoreIds.any { it in prefs.enabledStores }
        if (lastFailedStoreIds.isNotEmpty() && !stillFailed) {
            return !needsScopeCheck(prefs)
        }
        return false
    }

    /**
     * 兼容旧版持久数据：在用户首次修改商店范围前，用变更前的配置补齐基线，
     * 保证后续能准确识别新增源或净变化，同时保留原有检查缓存。
     */
    internal fun withSeededCheckedScope(previousPrefs: StorePreferences): StoreState {
        if (lastCheckComplete == null || checkedStores != null) return this
        return copy(
            checkedStores = previousPrefs.enabledStores.toSet(),
            checkedIncludeSystemApps = previousPrefs.includeSystemApps,
            checkedFdroidMirror = if (io.candy.tick.data.store.StoreCatalog.ID_FDROID in previousPrefs.enabledStores) {
                previousPrefs.fdroidMirror
            } else null,
            checkedXiaomiGrayProbe = if (io.candy.tick.data.store.StoreCatalog.ID_XIAOMI in previousPrefs.enabledStores) {
                previousPrefs.xiaomiGrayProbe
            } else null,
        )
    }

    internal fun migrateSeenUpdateVersions(): StoreState {
        if (seenUpdateVersionsMigrated) return this
        val seen = seenUpdateVersions.toMutableMap()
        for ((pkg, update) in updates) {
            if (pkg in sourceChecks || pkg in seen) continue
            update.candidates.maxOfOrNull { it.versionCode }?.let { seen[pkg] = it }
        }
        return copy(seenUpdateVersions = seen, seenUpdateVersionsMigrated = true)
    }
}
