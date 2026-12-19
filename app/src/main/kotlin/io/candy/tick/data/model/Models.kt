@file:UseSerializers(InstantSerializer::class)

package io.candy.tick.data.model

import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** 主题三档（design.md 深浅模式：默认跟随系统，随设置持久化） */
@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** 桌面图标颜色三档（跟随系统 / 固定浅色 / 固定深色） */
@Serializable
enum class AppIconMode { SYSTEM, LIGHT, DARK }

/** 同步频率（默认「每 12 小时」；hours 仅用于周期模式排程） */
@Serializable
enum class SyncFrequency(val hours: Int) {
    ON_OPEN(0),
    EVERY_6_HOURS(6),
    EVERY_12_HOURS(12),
    DAILY(24),
}

/** 订阅条目（GitHub 数字 id 做主键，改名跟随后 id 不变） */
@Serializable
data class TrackedRepo(
    val id: Long,
    val owner: String,
    val repo: String,
    val provider: String = "github",
    val addedAt: Instant,
    val noteName: String? = null, // 备注名（可空；autoNote=true 时为关联应用名，随改名刷新）
    val autoNote: Boolean = false, // noteName 是否自动来自关联应用（自定义备注永不覆盖）
    val linkedPackage: String? = null, // 关联本机应用包名（可空）
    // 用户解除过自动关联（冷启动不再重绑）：解除 = 明确「不要绑」，必须持久记忆——
    // 否则杀进程后 VM 重建、autoLinkTried 归零，高置信规则重新命中又绑回（miuix demo 实测）。
    // 手动关联/切换关联 = 重新表态，自动清除本标记
    val autoLinkDismissed: Boolean = false,
    val branch: String? = null, // 浏览分支（可空 = 仓库默认分支；仅影响提交视图）
    val pinnedAt: Instant? = null, // 置顶时间（可空 = 未置顶；置顶组永远排最前）
    val downloadedApk: DownloadedApk? = null, // 「下载保留」重装复用
    val includePrerelease: Boolean = true, // 是否包含预发布版（关闭后同步与更新提醒仅追踪正式版）
    val preferredAssetPattern: String? = null, // 上次手选/下载的安装包变体特征（同 ABI 多变体自动预选）
)

@Serializable
data class DownloadedApk(
    val fileName: String,
    val version: String,
    val packageName: String? = null, // APK 包名（装后广播按此精确匹配清理；旧记录 null 兼容）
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

/** 本机发现的活动按发布标签 / 提交 SHA 独立确认。浏览较早的版本不会清除随后到达的更新。 */
@Serializable
data class RepoActivity(
    val unreadReleaseTags: Set<String> = emptySet(),
    val unreadCommitShas: Set<String> = emptySet(),
    val recentlyViewedReleases: List<String> = emptyList(),
    val recentlyViewedCommits: List<String> = emptyList(),
) {
    val hasUnread: Boolean get() = unreadReleaseTags.isNotEmpty() || unreadCommitShas.isNotEmpty()

    fun discoverReleases(tags: List<String>): RepoActivity {
        val newTags = tags.filter { it !in unreadReleaseTags && it !in recentlyViewedReleases }
        return if (newTags.isEmpty()) this else copy(unreadReleaseTags = unreadReleaseTags + newTags)
    }

    fun discoverCommits(shas: List<String>): RepoActivity {
        val newShas = shas.filter { it !in unreadCommitShas && it !in recentlyViewedCommits }
        return if (newShas.isEmpty()) this else copy(unreadCommitShas = unreadCommitShas + newShas)
    }

    fun markRead(
        releaseTags: Set<String>,
        commitShas: Set<String>,
        visibleReleaseHead: String?,
        visibleCommitHead: String?,
    ): RepoActivity {
        val ackTags = if (visibleReleaseHead == null) releaseTags else releaseTags + visibleReleaseHead
        val ackShas = if (visibleCommitHead == null) commitShas else commitShas + visibleCommitHead
        val readTags = ackTags.intersect(unreadReleaseTags)
        val readShas = ackShas.intersect(unreadCommitShas)
        // 记忆记录「看过的全部」而非「已读的」：页面可能先于同步显示新内容（限额窗口内
        // 刷新失败时尤其如此），此刻行还不在 unread 里、与 unread 的交集为空——若只记交集，
        // 非 head 的行会被漏记，恢复后的同步 discover 把它重新点亮（真机两例：限额恢复首刷）。
        // unread 清除仍按交集。排序契约：详情路径已保证从旧到新；首页单行/整批路径顺序
        // 不保证（128 容量下 >128 未读积压才可能误淘汰，边缘场景）
        val recentTags = rememberViewed(recentlyViewedReleases, ackTags)
        val recentShas = rememberViewed(recentlyViewedCommits, ackShas)
        if (readTags.isEmpty() && readShas.isEmpty() &&
            recentTags === recentlyViewedReleases && recentShas === recentlyViewedCommits
        ) return this
        return copy(
            unreadReleaseTags = unreadReleaseTags - readTags,
            unreadCommitShas = unreadCommitShas - readShas,
            recentlyViewedReleases = recentTags,
            recentlyViewedCommits = recentShas,
        )
    }

    private fun rememberViewed(previous: List<String>, acknowledged: Set<String>): List<String> {
        if (acknowledged.isEmpty()) return previous
        // 幂等：本次确认的条目已全在记忆中 → 不产生新 List（否则每次滚动停稳都落一次盘）
        if (previous.containsAll(acknowledged)) return previous
        // 容量 128（≈4 页）：跨批次浏览的追加顺序与内容新旧无关（下滚批次更旧、上滚更新），
        // 小容量会把最新行先淘汰——真机复现过「已读变未读」。128 覆盖两次同步之间的
        // 全部浏览量，淘汰只发生在跨会话累积（新会话的行追加在尾端、必留存）
        return (previous.filterNot { it in acknowledged } + acknowledged).takeLast(128)
    }
}

@Serializable
data class ApkPublication(
    val tag: String,
    val publishedAt: Instant?,
    val resolvedVersion: String? = null,
) {
    /** 版本比较与展示优先使用从滚动 tag 标题/文件名提取出的真实版本号；原始 tag 仍作唯一身份与外链锚点。 */
    val comparableVersion: String get() = resolvedVersion ?: tag
}

/**
 * 同基线不同 Git 哈希（如 `26.12.4c51e23` vs `26.12.7e5b766`）经上游 Compare API 裁决后的缓存结果。
 * order: 1 = remote 更新；-1 = local 更新；0 = 相同；null = 已确认不可比（404 / diverged，避免重复请求）。
 */
@Serializable
data class CommitVersionOrder(
    val remote: String,
    val local: String,
    val order: Int? = null,
)

/** 仓库快照。发布时间来自 GitHub，不随查看、刷新或确认通知而改变。 */
@Serializable
data class RepoSnapshot(
    val stars: Int,
    val pushedAt: Instant?,
    val archived: Boolean,
    val description: String?,
    val lastSyncAt: Instant,
    val etag: String?,
    val latestReleaseTag: String? = null, // 后台已处理通知的发布游标，兼容旧快照。
    // 旧 ETag 无法区分首页 APK 与深页 APK；升级后重读一次首页以确定是否需要复查历史版本。
    @SerialName("apkHistoryPageEtag")
    val releasePageEtag: String? = null,
    // After an APK-free first page, remember the next search page or the page containing the known APK.
    val apkSearchNextPage: Int? = null,
    // 浏览分支的 tip 指纹（「有新提交」的精确信号源）：GitHub pushed_at 统计任意分支
    // 的推送——dev 推进会让它前进而浏览分支毫无动静（InstallerX-Revived 实例），
    // 直接用它判定会误亮且详情页无从查证。null = 基线缺失（首次/切分支/导入），只记录不亮灯
    val lastCommitSha: String? = null,
    val commitsEtag: String? = null, // tip 条件请求（per_page=1；304 无需响应正文）
    // 浏览分支 tip 提交时间（committer date）：首页卡片时间与详情提交首行同源——
    // pushed_at 统计任意分支推送（dev 推进也前进），曾是「首页 x 分钟前 / 详情 2 小时前」
    // 各说各话的根因（miuix/ShizukuX 实测）。null = 基线缺失/无能力源，首页回退 pushedAt
    val lastCommitDate: Instant? = null,
    val defaultBranch: String? = null, // 上游当前默认分支名（跟随语义的显示锚点）
    val pendingTipSync: Boolean = false,
    val importedCommitBaseline: Boolean = false,
    val importedReleaseBaseline: Boolean = false,
    val releaseBaselineKnown: Boolean = false, // 成功查过空列表后，首次发布也算新版本。
    val anyReleaseBaselineKnown: Boolean = false, // 成功查过第 1 页任意 Release 后立基线（未关联应用仓库用）。
    val activity: RepoActivity = RepoActivity(),
    val latestApk: ApkPublication? = null,
    val latestRelease: ApkPublication? = null, // 最新任意 Release（不限 APK 资产）
    // v0.5.1 requires all five keys when reopening the persisted subscription state.
    val forks: Int = 0,
    val openIssues: Int = 0,
    val license: String? = null,
    val ownerAvatar: String? = null,
    val htmlUrl: String = "",
    val commitVersionOrder: CommitVersionOrder? = null,
) {
    /** 最新含 APK 的可安装发布标签，仅用于更新比较、下载与系统通知。 */
    val currentReleaseTag: String? get() = latestApk?.tag ?: latestReleaseTag

    /** 最新含 APK 发布的可比较版本号（滚动 tag 如 beta 优先使用提取出的真实版本号）。 */
    val currentComparableVersion: String? get() = latestApk?.comparableVersion ?: latestReleaseTag

    /** 比较远端版本与本机已装版本：优先纯本地规则，命中同基线不同 commit hash 时回退已缓存的 Compare 裁决。 */
    fun compareWithInstalled(remote: String, local: String?): Int? {
        if (local == null) return null
        io.candy.tick.util.VersionCompare.compareInstalled(remote, local)?.let { return it }
        val cached = commitVersionOrder
        if (cached != null && cached.remote == remote && cached.local == local) return cached.order
        return null
    }

    /** 与 [compareWithInstalled] 同口径的追平判定（不可比仍视为已追平，不误报更新）。 */
    fun installedIsUpToDate(remote: String, local: String?): Boolean {
        if (local == null) return false
        return compareWithInstalled(remote, local)?.let { it <= 0 } ?: true
    }

    /** 首页活动时间与展开卡使用的最新发布：已关联本机应用只看 APK，未关联看任意 Release。 */
    fun trackedRelease(linked: Boolean): ApkPublication? = when {
        linked -> latestApk
        anyReleaseBaselineKnown -> latestRelease
        else -> latestRelease ?: latestApk
    }

    fun trackedReleaseTag(linked: Boolean): String? = when {
        linked -> currentReleaseTag
        anyReleaseBaselineKnown -> latestRelease?.tag
        else -> latestRelease?.tag ?: currentReleaseTag
    }

    fun trackedComparableVersion(linked: Boolean): String? = when {
        linked -> currentComparableVersion
        anyReleaseBaselineKnown -> latestRelease?.comparableVersion
        else -> latestRelease?.comparableVersion ?: currentComparableVersion
    }

    fun trackedReleaseBaselineKnown(linked: Boolean): Boolean =
        if (linked) releaseBaselineKnown else anyReleaseBaselineKnown
}

/** 分支选择器条目：name + 分支 tip 提交时间（纯 per-branch 拉取，上限 ~20） */
data class BranchInfo(
    val name: String,
    val tipDate: Instant?, // 分支最后提交时间（committer date）；null = 查不到（冷分支/失败）
)

@Serializable
data class CommitRecord(
    val sha: String,
    val message: String,
    val author: String?,
    val date: Instant?,
)

@Serializable
data class ReleaseRecord(
    val tagName: String,
    val name: String?,
    val publishedAt: Instant?,
    val apkAssets: List<ApkAsset> = emptyList(),
    val body: String = "", // 更新说明正文（Markdown 原文，展示层做轻量清理）
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    // 非 Android 安装包资产（仅用于卡片内次级折叠展示与外链打开，不参与更新判定或自动下载）
    val otherAssets: List<ApkAsset> = emptyList(),
) {
    /** 安装包（或次级资产）最近一次上传/覆盖时间。 */
    val assetsUpdatedAt: Instant?
        get() = apkAssets.mapNotNull { it.updatedAt }.maxOrNull()
            ?: otherAssets.mapNotNull { it.updatedAt }.maxOrNull()

    /** 是否属于非数字滚动 tag（如 beta / nightly / canary / latest）。 */
    val isRollingTag: Boolean
        get() = io.candy.tick.util.VersionCompare.isRollingTag(tagName, prerelease)

    /** 资产更新时间显著晚于首次发布时间（超过 6 小时，排除正常发版 CI 几分钟的上传延迟）。 */
    val hasUpdatedAssets: Boolean
        get() {
            val updated = assetsUpdatedAt ?: return false
            return publishedAt == null || updated > publishedAt.plusSeconds(6L * 3600L)
        }

    /** 用于滚动发布展示与排序的有效时间：仅滚动 tag 且资产显著更新时采用资产更新时间。 */
    val effectiveTime: Instant?
        get() = if (isRollingTag && hasUpdatedAssets) assetsUpdatedAt else publishedAt

    /** 滚动 tag 时从标题/APK 文件名保守提取出的可比较版本号；常规数字 tag 为 null。 */
    val resolvedVersion: String?
        get() = io.candy.tick.util.VersionCompare.resolveComparableVersion(tagName, name, apkAssets.map { it.name })

    val comparableVersion: String
        get() = resolvedVersion ?: tagName

    fun toPublication(fallbackPublishedAt: Instant? = null): ApkPublication = ApkPublication(
        tag = tagName,
        publishedAt = effectiveTime ?: fallbackPublishedAt,
        resolvedVersion = resolvedVersion,
    )
}

@Serializable
data class ApkAsset(
    val name: String,
    val url: String,
    val size: Long = 0,
    val updatedAt: Instant? = null,
    val browserUrl: String? = null,
)

@Serializable
data class TranslationConfig(
    val providerId: String = "deepseek",
    val baseUrl: String = "https://api.deepseek.com/v1",
    val model: String = "deepseek-chat",
    val totalTokens: Long = 0L,
)

/**
 * 页面与页签顺序偏好（空列表 = 默认顺序；每组第一项即进入该页面时的默认落点）。
 */
@Serializable
data class TabOrderPreferences(
    val bottomNav: List<String> = emptyList(),
    val detail: List<String> = emptyList(),
    val store: List<String> = emptyList(),
    val inspect: List<String> = emptyList(),
) {
    fun normalizedBottomNav(): List<String> = normalize(bottomNav, DEFAULT_BOTTOM_NAV)
    fun normalizedDetail(): List<String> = normalize(detail, DEFAULT_DETAIL)
    fun normalizedStore(): List<String> = normalize(store, DEFAULT_STORE)
    fun normalizedInspect(): List<String> = normalize(inspect, DEFAULT_INSPECT)

    val isBottomNavCustomized: Boolean get() = normalizedBottomNav() != DEFAULT_BOTTOM_NAV
    val isDetailCustomized: Boolean get() = normalizedDetail() != DEFAULT_DETAIL
    val isStoreCustomized: Boolean get() = normalizedStore() != DEFAULT_STORE
    val isInspectCustomized: Boolean get() = normalizedInspect() != DEFAULT_INSPECT

    val customizedGroupCount: Int
        get() = (if (isBottomNavCustomized) 1 else 0) +
            (if (isDetailCustomized) 1 else 0) +
            (if (isStoreCustomized) 1 else 0) +
            (if (isInspectCustomized) 1 else 0)

    companion object {
        val DEFAULT_BOTTOM_NAV = listOf("REPOS", "STORE", "INSPECT", "SETTINGS")
        val DEFAULT_DETAIL = listOf("README", "RELEASES", "COMMITS")
        val DEFAULT_STORE = listOf("UPDATABLE", "ALL_INSTALLED", "SKIPPED")
        val DEFAULT_INSPECT = listOf("APPS", "SNAPSHOT")

        fun normalize(saved: List<String>, defaults: List<String>): List<String> {
            if (saved.isEmpty()) return defaults
            val allowed = defaults.toSet()
            val seen = HashSet<String>(defaults.size)
            val result = ArrayList<String>(defaults.size)
            for (id in saved) {
                if (id in allowed && seen.add(id)) result.add(id)
            }
            for (id in defaults) {
                if (seen.add(id)) result.add(id)
            }
            return result
        }

        fun <T : Enum<T>> resolveOrder(saved: List<String>, entries: List<T>): List<T> {
            val byName = entries.associateBy { it.name }
            val names = normalize(saved, entries.map { it.name })
            return names.mapNotNull { byName[it] }
        }

        fun compact(order: List<String>, defaults: List<String>): List<String> {
            val normalized = normalize(order, defaults)
            return if (normalized == defaults) emptyList() else normalized
        }
    }
}

@Serializable
data class Settings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val glassEffect: Boolean = true,
    val appIconMode: AppIconMode = AppIconMode.LIGHT,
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

/** 维护状态按仓库最近一次推送距今天数及归档状态判定。 */
enum class RepoStatus { ACTIVE, MODERATE, LOW, ABANDONED, ARCHIVED, UNKNOWN }

fun RepoSnapshot.statusAt(now: Instant = Instant.now()): RepoStatus = when {
    archived -> RepoStatus.ARCHIVED
    pushedAt == null -> RepoStatus.UNKNOWN
    else -> java.time.Duration.between(pushedAt, now).toDays().let { days ->
        when {
            days <= 30 -> RepoStatus.ACTIVE
            days <= 180 -> RepoStatus.MODERATE
            days <= 365 -> RepoStatus.LOW
            else -> RepoStatus.ABANDONED
        }
    }
}

/** ISO-8601 文本 ↔ Instant（原生 java.time，不引库） */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant =
        parseInstant(decoder.decodeString()) ?: Instant.EPOCH

    override fun serialize(encoder: Encoder, value: Instant) =
        encoder.encodeString(value.toString())
}

/** 宽松解析：优先 Instant（Z 结尾），兜底带偏移的 OffsetDateTime */
fun parseInstant(source: String?): Instant? = source?.let {
    runCatching { Instant.parse(it) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull()
}
