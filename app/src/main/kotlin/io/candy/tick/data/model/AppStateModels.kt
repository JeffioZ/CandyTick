@file:UseSerializers(InstantSerializer::class)

package io.candy.tick.data.model

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

@Serializable
data class Settings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val glassEffect: Boolean = true,
    val appIconMode: AppIconMode = AppIconMode.SYSTEM,
    val syncFrequency: SyncFrequency = SyncFrequency.EVERY_12_HOURS,
    val wifiOnly: Boolean = false,
    val githubToken: String? = null,
    val githubUsername: String? = null,
    val notificationsEnabled: Boolean = true,
    val selfUpdateCheck: Boolean = true, // 自身更新：自动检查（默认开）
    val selfUpdateAutoDownload: Boolean = false, // 自身更新：自动下载（默认关，全网络——包仅 ~4MB）
    val autoInstallDownload: Boolean = true, // 下载后自动安装：仓库应用 + 自身更新共用（默认开，见设置页说明文案）
    val language: String = "", // 应用内语言（空 = 跟随系统；"zh" / "en"）
    val sortMode: String = "LAST_PUSH", // 首页排序（持久化，重启保留）
    val storePrefs: StorePreferences = StorePreferences(),
    val translationConfig: TranslationConfig = TranslationConfig(),
    val tabOrder: TabOrderPreferences = TabOrderPreferences(),
    val githubAccel: GitHubAccelerationPreferences = GitHubAccelerationPreferences(),
) {
    val canAutoDownloadUpdate: Boolean get() = selfUpdateCheck && selfUpdateAutoDownload

    /**
     * 恢复全局偏好默认值：保留订阅凭据、AI 翻译配置以及商店单应用精细规则（排除/跳过/固定来源）。
     */
    fun restoredToDefaults(
        deviceOemStoreId: String? = io.candy.tick.data.store.StoreSystemAppPolicy.deviceOemStoreId(),
    ): Settings {
        val base = defaultSettings(deviceOemStoreId)
        return base.copy(
            githubToken = githubToken,
            githubUsername = githubUsername,
            translationConfig = translationConfig,
            storePrefs = base.storePrefs.copy(
                excludedPackages = storePrefs.excludedPackages,
                skippedVersions = storePrefs.skippedVersions,
                pinnedSources = storePrefs.pinnedSources,
            ),
        )
    }

    /**
     * 统计当前与默认偏好不同的项数（按用户可感知的逻辑设置项计数）。
     */
    fun customizedPreferenceCount(
        deviceOemStoreId: String? = io.candy.tick.data.store.StoreSystemAppPolicy.deviceOemStoreId(),
        includeDynamicColor: Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S,
        includeGlassEffect: Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU,
    ): Int {
        val defaults = restoredToDefaults(deviceOemStoreId)
        var count = 0
        if (language != defaults.language) count++
        if (themeMode != defaults.themeMode) count++
        if (appIconMode != defaults.appIconMode) count++
        if (includeDynamicColor && dynamicColor != defaults.dynamicColor) count++
        if (includeGlassEffect && glassEffect != defaults.glassEffect) count++
        if (syncFrequency != defaults.syncFrequency) count++
        if (wifiOnly != defaults.wifiOnly) count++
        if (notificationsEnabled != defaults.notificationsEnabled) count++
        if (selfUpdateCheck != defaults.selfUpdateCheck) count++
        if (selfUpdateAutoDownload != defaults.selfUpdateAutoDownload) count++
        if (autoInstallDownload != defaults.autoInstallDownload) count++
        if (sortMode != defaults.sortMode) count++
        if (tabOrder.customizedGroupCount > 0) count++
        if (githubAccel.copy(builtInRevision = 0) != defaults.githubAccel.copy(builtInRevision = 0)) count++
        val sp = storePrefs
        val dsp = defaults.storePrefs
        if (sp.meteredDownloadPolicy != dsp.meteredDownloadPolicy) count++
        if (sp.enabled != dsp.enabled || sp.enabledStores != dsp.enabledStores) count++
        if (sp.priorityCustomized != dsp.priorityCustomized) count++
        if (sp.includeSystemApps != dsp.includeSystemApps) count++
        if (sp.xiaomiGrayProbe != dsp.xiaomiGrayProbe) count++
        if (sp.fdroidMirror != dsp.fdroidMirror) count++
        if (sp.installedSortMode != dsp.installedSortMode || sp.installedSortAscending != dsp.installedSortAscending) count++
        return count
    }
}

/** 按当前设备品牌生成出厂默认设置（唯一真源，供首装、损坏重建与恢复默认共用）。 */
fun defaultSettings(
    deviceOemStoreId: String? = io.candy.tick.data.store.StoreSystemAppPolicy.deviceOemStoreId(),
): Settings = Settings(
    storePrefs = defaultStorePreferences(deviceOemStoreId),
)

/** 持久化根：订阅 + 快照 + 设置，单 JSON 文件 */
@Serializable
data class AppState(
    val repos: List<TrackedRepo> = emptyList(),
    val snapshots: Map<Long, RepoSnapshot> = emptyMap(),
    val settings: Settings = Settings(),
    val lastImportAt: Instant? = null, // 旧文件兼容：读取时转为各快照的独立基线。
    val downloadedSelfUpdate: DownloadedApk? = null,
    val storeState: StoreState = StoreState(),
    val appliedRestoreId: String? = null,
    // Written only in the device file to recognize its published Android backup copy.
    val backupFileStamp: String? = null,
)
