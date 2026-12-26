package io.candy.tick.data

import io.candy.tick.util.runQuietly
import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.candy.tick.MainActivity
import io.candy.tick.R
import io.candy.tick.data.model.AppState
import io.candy.tick.data.model.DownloadedApk
import io.candy.tick.data.store.InstalledAppScan
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.util.VersionCompare
import io.candy.tick.util.forAppLanguage
import io.candy.tick.util.installedVersionName
import kotlinx.coroutines.flow.StateFlow

/** 仓库更新、自更新与同步各用独立渠道；13+ 运行时权限检查（被拒 → 设置页常驻提醒，不反复弹窗） */
object Notifications {

    const val CHANNEL_NEW_RELEASE = "new_release"
    const val CHANNEL_STORE_UPDATES = "store_updates"
    private const val CHANNEL_REPO_DOWNLOAD = "repo_download"
    private const val DOWNLOAD_READY_ID = 1
    private const val EXTRA_DOWNLOAD_FILE = "download_file"
    const val CHANNEL_SELF_UPDATE = "self_update"

    private const val GROUP_REPO_UPDATES = "repo_updates" // 多仓库同轮发版折叠为一组
    private const val SUMMARY_ID = 1001 // 组摘要固定 id：每轮覆盖更新
    private const val STORE_SUMMARY_ID = 1002 // 应用商店更新汇总通知固定 id
    private const val EXTRA_STORE_VERSIONS = "store_versions"
    private const val EXTRA_REPO_TITLE = "repo_title"
    private const val EXTRA_SUMMARY_COUNT = "repo_summary_count"
    private const val EXTRA_SUMMARY_LINES = "repo_summary_lines"
    private const val SELF_UPDATE_ID = 4242 // 自更新就绪通知固定 id
    private const val NOTIFICATION_ACCENT_COLOR = 0xFF2658D6.toInt() // Mineral Cobalt 品牌主色（与 V3-B 标识同源）
    private const val MAX_INBOX_LINES = 5
    private const val PREFS_NAME = "candytick_notifications"
    private const val KEY_PERM_PROMPTED = "perm_prompted"

    /** 返回 true 表示尚未自动询问过通知权限，并同时标记为已询问（避免每次冷启动重复弹窗）。 */
    fun consumeInitialPermissionPrompt(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_PERM_PROMPTED, false)) return false
        prefs.edit().putBoolean(KEY_PERM_PROMPTED, true).apply()
        return true
    }

    fun markPermissionPrompted(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PERM_PROMPTED, true)
            .apply()
    }

    internal data class PostedRepoNotice(val repoId: Long, val repoName: String, val tag: String)

    internal sealed interface SummaryAction {
        data object Keep : SummaryAction
        data object Cancel : SummaryAction
        data class Post(val count: Int, val lines: List<String>) : SummaryAction
    }

    internal fun formatPreviewLine(title: String, version: String?): String {
        val cleanTitle = title.trim()
        val cleanVersion = version?.trim().orEmpty()
        return if (cleanVersion.isEmpty()) cleanTitle else "$cleanTitle · $cleanVersion"
    }

    internal fun planRepoSummaryAction(
        remainingCount: Int,
        previewLines: List<String>,
        existingSummaryCount: Int?,
        existingSummaryLines: List<String>?,
    ): SummaryAction {
        if (remainingCount <= 1) {
            return if (existingSummaryCount != null) SummaryAction.Cancel else SummaryAction.Keep
        }
        val cappedLines = previewLines
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .take(MAX_INBOX_LINES)
        return if (existingSummaryCount != remainingCount || existingSummaryLines != cappedLines) {
            SummaryAction.Post(remainingCount, cappedLines)
        } else {
            SummaryAction.Keep
        }
    }

    @Volatile
    private var lastChannelLocaleTag: String? = null
    @Volatile
    private var legacySyncChannelCleaned: Boolean = false

    @Synchronized
    fun ensureChannels(context: Context) {
        val localeTag = context.resources.configuration.locales.toLanguageTags()
        if (lastChannelLocaleTag == localeTag) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_REPO_DOWNLOAD,
                context.getString(R.string.notif_channel_repo_download),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notif_channel_repo_download_desc)
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_NEW_RELEASE,
                context.getString(R.string.notif_channel_release),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                // 系统设置（长按渠道）里的说明：用户管理通知前的预期管理
                description = context.getString(R.string.notif_channel_release_desc)
                setShowBadge(true)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_STORE_UPDATES,
                context.getString(R.string.notif_channel_store),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notif_channel_store_desc)
                setShowBadge(true)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SELF_UPDATE,
                context.getString(R.string.notif_channel_update),
                NotificationManager.IMPORTANCE_LOW, // 低优先级：不打扰
            ).apply {
                description = context.getString(R.string.notif_channel_update_desc)
                setShowBadge(false)
            },
        )
        if (!legacySyncChannelCleaned) {
            // 清理旧版 WorkManager 前台服务遗留的同步渠道（进程内仅需执行一次）
            manager.deleteNotificationChannel("sync")
            legacySyncChannelCleaned = true
        }
        lastChannelLocaleTag = localeTag
    }

    /** 后台大包下载保活通知（UIDT Job / dataSync FGS 共用，低优先级静默，下载结束自动移除）。 */
    fun buildDownloadKeepAliveNotification(context: Context, activeCount: Int): android.app.Notification {
        ensureChannels(context)
        val openApp = PendingIntent.getActivity(
            context,
            4243,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_REPO_DOWNLOAD)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentTitle(context.getString(R.string.notif_downloading_title))
            .setContentText(context.getString(R.string.notif_downloading_text, activeCount))
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .setContentIntent(openApp)
            .build()
    }

    /** 13+ 未授权时静默跳过（不 crash、不弹窗） */
    fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED)

    // 通知点击导航目标（MainActivity 解析后直达对应页面）
    const val EXTRA_NAV_REPO = "nav_repo_id" // 仓库新版本 → 该仓库详情页
    const val EXTRA_NAV_RELEASE_TAG = "nav_release_tag"
    const val EXTRA_NAV_SETTINGS = "nav_settings" // 自更新就绪 → 设置页
    const val EXTRA_NAV_STORE_UPDATES = "nav_store_updates" // 商店应用更新汇总 → 应用更新页
    const val ACTION_NAV_HOME = "io.candy.tick.NOTIFY_REPO_SUMMARY"
    private const val ACTION_NAV_SELF_UPDATE = "io.candy.tick.NOTIFY_SELF_UPDATE"

    private fun openRepoRelease(context: Context, repoId: Long, tag: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            // PendingIntent 的身份不含 extras。同仓不同版本各用独立 action，点击旧通知时仍指向旧版。
            .setAction("io.candy.tick.NOTIFY_REPO.$repoId.$tag")
            .putExtra(EXTRA_NAV_REPO, repoId)
            .putExtra(EXTRA_NAV_RELEASE_TAG, tag)
        return PendingIntent.getActivity(
            context,
            repoId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun notifyRepoNewVersion(context: Context, repoName: String, tag: String, repoId: Long, silent: Boolean) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_NEW_RELEASE)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentTitle(repoName)
            .setContentText(context.getString(R.string.notif_new_release, tag))
            .addExtras(
                Bundle().apply {
                    putString(EXTRA_NAV_RELEASE_TAG, tag)
                    putString(EXTRA_REPO_TITLE, repoName)
                },
            )
            .setContentIntent(openRepoRelease(context, repoId, tag))
            .setAutoCancel(true)
            .setGroup(GROUP_REPO_UPDATES) // 多仓库同轮发版折叠（≥2 条时摘要汇总）
            .setSilent(silent)
            .build()
        runQuietly {
            NotificationManagerCompat.from(context).notify(repoId.toString(), 0, notification)
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    internal fun notifyRepoDownloadReady(context: Context, state: StateFlow<AppState>, repoId: Long, record: DownloadedApk) {
        val current = state.value
        val repo = current.repos.firstOrNull { it.id == repoId && it.downloadedApk == record } ?: return
        if (!current.settings.notificationsEnabled || !canNotify(context)) return
        val localized = context.forAppLanguage(current.settings.language)
        ensureChannels(localized)
        val notice = NotificationCompat.Builder(localized, CHANNEL_REPO_DOWNLOAD)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentTitle(repo.noteName ?: "${repo.owner}/${repo.repo}")
            .setContentText(localized.getString(R.string.notif_repo_download_ready, record.version))
            .addExtras(Bundle().apply { putString(EXTRA_DOWNLOAD_FILE, record.fileName) })
            .setContentIntent(openRepoRelease(context, repoId, record.version))
            .setAutoCancel(true)
            .build()
        runQuietly { NotificationManagerCompat.from(context).notify(repoId.toString(), DOWNLOAD_READY_ID, notice) }
    }

    /** Downloads can be replaced, installed or cleared without opening their notification. */
    @Synchronized
    internal fun reconcileRepoDownloads(context: Context, state: StateFlow<AppState>) {
        val manager = NotificationManagerCompat.from(context)
        val notices = runCatching { manager.activeNotifications.filter { it.notification.channelId == CHANNEL_REPO_DOWNLOAD } }
            .getOrNull().orEmpty()
        if (notices.isEmpty()) return
        val current = state.value
        val repos = current.repos.associateBy { it.id.toString() }
        for (notice in notices) {
            val saved = repos[notice.tag]?.downloadedApk
            if (!current.settings.notificationsEnabled || saved == null ||
                saved.fileName != notice.notification.extras.getString(EXTRA_DOWNLOAD_FILE)
            ) {
                runQuietly { manager.cancel(notice.tag, notice.id) }
            }
        }
    }

    /** 展示仍有待处理通知的仓库数，点击摘要回首页。不设 setNumber 以免部分国产桌面与子通知重复累加角标。 */
    @SuppressLint("MissingPermission")
    @Synchronized
    fun notifyRepoUpdatesSummary(context: Context, count: Int, previewLines: List<String> = emptyList()) {
        if (count < 2 || !canNotify(context)) return
        ensureChannels(context)
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setAction(ACTION_NAV_HOME)
        val pending = PendingIntent.getActivity(
            context,
            SUMMARY_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val summaryText = context.resources.getQuantityString(R.plurals.notif_updates_summary, count, count)
        val cappedLines = previewLines.take(MAX_INBOX_LINES)
        val builder = NotificationCompat.Builder(context, CHANNEL_NEW_RELEASE)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(summaryText)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setGroup(GROUP_REPO_UPDATES)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .addExtras(
                Bundle().apply {
                    putInt(EXTRA_SUMMARY_COUNT, count)
                    putStringArrayList(EXTRA_SUMMARY_LINES, ArrayList(cappedLines))
                },
            )
            .setOnlyAlertOnce(true)
        if (cappedLines.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
                .setBigContentTitle(summaryText)
                .setSummaryText(summaryText)
            cappedLines.forEach { style.addLine(it) }
            builder.setStyle(style)
        }
        runQuietly {
            NotificationManagerCompat.from(context).notify(SUMMARY_ID, builder.build())
        }
    }

    /** 自身更新下载完成（点击进 App 设置页安装） */
    @SuppressLint("MissingPermission")
    @Synchronized
    fun notifySelfUpdateReady(context: Context, tag: String) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setAction(ACTION_NAV_SELF_UPDATE)
            .putExtra(EXTRA_NAV_SETTINGS, true)
        val pending = PendingIntent.getActivity(
            context,
            SELF_UPDATE_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_SELF_UPDATE)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentTitle(context.getString(R.string.notif_update_ready_title))
            .setContentText(context.getString(R.string.notif_update_ready, tag))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runQuietly {
            NotificationManagerCompat.from(context).notify(SELF_UPDATE_ID, notification)
        }
    }

    /**
     * 通知对账：已装版本 ≥ 通知的 tag → 该仓通知使命已完成，主动撤下。
     * 场景：不点通知、直接进 App 装完新版——autoCancel 只在点击时生效，这里补主动清理。
     * [newlyPosted] 兜底同轮刚 notify 但尚未进入系统 activeNotifications 队列的新通知，避免摘要漏发或计数闪烁。
     */
    @Synchronized
    internal fun reconcileRepoNotifications(
        context: Context,
        state: AppState,
        newlyPosted: List<PostedRepoNotice> = emptyList(),
    ) {
        val manager = NotificationManagerCompat.from(context)
        val active = runCatching { manager.activeNotifications.filter { it.notification.channelId == CHANNEL_NEW_RELEASE } }
            .getOrNull().orEmpty()
        if (active.isEmpty() && newlyPosted.isEmpty()) return
        if (!state.settings.notificationsEnabled) {
            for (entry in active) {
                if (entry.tag == null && entry.id == STORE_SUMMARY_ID) continue
                runQuietly { manager.cancel(entry.tag, entry.id) }
            }
            return
        }
        val byTag = state.repos.associateBy { it.id.toString() }
        val byLegacyId = state.repos.associateBy { it.id.hashCode() }
        val remainingByRepo = LinkedHashMap<Long, String>()
        var unlinkedRemaining = 0
        var summaryCount: Int? = null
        var summaryLines: List<String>? = null
        for (entry in active) {
            // 兼容升级前遗留在旧渠道的商店更新汇总通知
            if (entry.tag == null && entry.id == STORE_SUMMARY_ID) continue
            if (entry.tag == null && entry.id == SUMMARY_ID) {
                val extraCount = entry.notification.extras.getInt(EXTRA_SUMMARY_COUNT, -1)
                summaryCount = if (extraCount >= 0) extraCount else entry.notification.number
                summaryLines = entry.notification.extras.getStringArrayList(EXTRA_SUMMARY_LINES)
                continue
            }
            val repo = if (entry.tag != null) byTag[entry.tag] else byLegacyId[entry.id]
            // A legacy notification has no tag. Use the last version processed for notifications,
            // since the foreground may already have seen a newer, as-yet unannounced release.
            val tag = entry.notification.extras.getString(EXTRA_NAV_RELEASE_TAG)
                ?: repo?.let { state.snapshots[it.id]?.latestReleaseTag }
            val snapshot = repo?.let { state.snapshots[it.id] }
            val comparableVersion = if (tag != null && tag == snapshot?.currentReleaseTag) {
                snapshot.currentComparableVersion ?: tag
            } else tag
            val local = repo?.let { installedVersionName(context, it) }
            // 与 SyncJobService 推送通知同一规则（不可比视为已追平）：过期通知撤下，不再半边口径
            val installed = comparableVersion != null && (
                snapshot?.installedIsUpToDate(comparableVersion, local)
                    ?: VersionCompare.installedIsUpToDate(comparableVersion, local)
                )
            val noPublishedApk = repo?.let { state.snapshots[it.id] }?.let {
                it.releaseBaselineKnown && it.currentReleaseTag == null
            } == true
            if (repo == null || repo.linkedPackage == null || installed || noPublishedApk) {
                if (runCatching { manager.cancel(entry.tag, entry.id) }.isFailure) unlinkedRemaining++
            } else {
                val title = entry.notification.extras.getString(EXTRA_REPO_TITLE)
                    ?: repo.noteName ?: "${repo.owner}/${repo.repo}"
                remainingByRepo[repo.id] = formatPreviewLine(title, tag)
            }
        }
        for (posted in newlyPosted) {
            val repo = byTag[posted.repoId.toString()] ?: continue
            if (repo.linkedPackage == null) continue
            val local = installedVersionName(context, repo)
            val postedSnapshot = state.snapshots[repo.id]
            val postedComparable = if (posted.tag == postedSnapshot?.currentReleaseTag) {
                postedSnapshot.currentComparableVersion ?: posted.tag
            } else posted.tag
            if (postedSnapshot?.installedIsUpToDate(postedComparable, local)
                ?: VersionCompare.installedIsUpToDate(postedComparable, local)
            ) continue
            remainingByRepo[posted.repoId] = formatPreviewLine(posted.repoName, posted.tag)
        }
        val remaining = remainingByRepo.size + unlinkedRemaining
        val previewLines = remainingByRepo.values.toList()
        when (val action = planRepoSummaryAction(remaining, previewLines, summaryCount, summaryLines)) {
            SummaryAction.Keep -> Unit
            SummaryAction.Cancel -> runQuietly { manager.cancel(SUMMARY_ID) }
            is SummaryAction.Post -> notifyRepoUpdatesSummary(
                context.forAppLanguage(state.settings.language),
                action.count,
                action.lines,
            )
        }
    }

    /** 自更新装完撤「下载完成」通知（SelfUpdater 检测到本机已是新版时调用） */
    @Synchronized
    fun cancelSelfUpdateReady(context: Context) {
        runQuietly { NotificationManagerCompat.from(context).cancel(SELF_UPDATE_ID) }
    }

    /** A background discovery can add updates. Passive reconciliation only removes outdated entries. */
    @Synchronized
    fun reconcileStoreSummary(
        context: Context, state: StateFlow<AppState>, installedScan: StateFlow<InstalledAppScan?>,
        newlyDiscovered: Map<String, Long> = emptyMap(),
    ) {
        val manager = NotificationManagerCompat.from(context)
        val posted = runCatching { manager.activeNotifications.firstOrNull { it.id == STORE_SUMMARY_ID && it.tag == null } }.getOrNull()
        if (posted == null && newlyDiscovered.isEmpty()) return
        val current = state.value
        val prefs = current.settings.storePrefs
        if (!prefs.isActive || !current.settings.notificationsEnabled || current.storeState.updates.isEmpty()) {
            if (posted != null) runQuietly { manager.cancel(STORE_SUMMARY_ID) }
            return
        }
        val scan = installedScan.value ?: return
        val byPackage = scan.apps.associateBy { it.packageName }
        val actionable = mutableMapOf<String, Long>()
        val previewByPackage = mutableMapOf<String, String>()
        for (update in current.storeState.updates.values) {
            val local = byPackage[update.packageName]
            if (local == null && scan.complete) continue
            val best = StoreCatalog.confirmedCandidate(update, prefs, current.storeState, local) ?: continue
            actionable[update.packageName] = best.versionCode
            val title = local?.displayName?.takeIf { it.isNotBlank() }
                ?: update.displayName.takeIf { it.isNotBlank() }
                ?: update.packageName
            previewByPackage[update.packageName] = formatPreviewLine(title, best.versionName)
        }
        val bundle = posted?.notification?.extras?.getBundle(EXTRA_STORE_VERSIONS)
        val existing = bundle?.keySet()?.associateWith { bundle.getLong(it) }.orEmpty()
        val fresh = newlyDiscovered.filter { (pkg, version) ->
            pkg in byPackage && actionable[pkg] == version && existing[pkg] != version
        }
        fun previewLinesFor(pkgs: Set<String>): List<String> =
            pkgs.mapNotNull { previewByPackage[it] }.sortedWith(String.CASE_INSENSITIVE_ORDER)
        if (posted != null && bundle == null && fresh.isEmpty() && actionable.isNotEmpty()) {
            // Older notifications only stored a count. Leave them alone unless the count can shrink.
            if (actionable.size < posted.notification.number) {
                notifyStoreUpdatesSummary(
                    context.forAppLanguage(current.settings.language),
                    actionable,
                    previewLinesFor(actionable.keys),
                    silent = true,
                )
            }
            return
        }
        val remaining = existing.filter { (pkg, version) -> actionable[pkg] == version }
        val next = remaining + fresh
        if (next.isEmpty()) {
            if (posted != null) runQuietly { manager.cancel(STORE_SUMMARY_ID) }
        } else if (next != existing) {
            notifyStoreUpdatesSummary(
                context.forAppLanguage(current.settings.language),
                next,
                previewLinesFor(next.keys),
                silent = fresh.isEmpty(),
            )
        }
    }

    /** 应用商店更新合并通知（一条汇总，点击直达「应用更新」页） */
    @SuppressLint("MissingPermission")
    private fun notifyStoreUpdatesSummary(
        context: Context,
        versions: Map<String, Long>,
        previewLines: List<String>,
        silent: Boolean,
    ) {
        if (!canNotify(context)) return
        val count = versions.size
        val entries = Bundle().apply { versions.forEach { (pkg, version) -> putLong(pkg, version) } }
        ensureChannels(context)
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setAction("io.candy.tick.NOTIFY_STORE_UPDATES")
            .putExtra(EXTRA_NAV_STORE_UPDATES, true)
        val pending = PendingIntent.getActivity(
            context,
            STORE_SUMMARY_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = context.getString(R.string.store_notif_title)
        val body = context.resources.getQuantityString(R.plurals.store_notif_body, count, count)
        val cappedLines = previewLines.take(MAX_INBOX_LINES)
        val builder = NotificationCompat.Builder(context, CHANNEL_STORE_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setNumber(count)
            .setSilent(silent)
            .setOnlyAlertOnce(silent)
            .addExtras(Bundle().apply { putBundle(EXTRA_STORE_VERSIONS, entries) })
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pending)
            .setAutoCancel(true)
        if (cappedLines.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
                .setBigContentTitle(title)
                .setSummaryText(body)
            cappedLines.forEach { style.addLine(it) }
            builder.setStyle(style)
        }
        runQuietly {
            NotificationManagerCompat.from(context).notify(STORE_SUMMARY_ID, builder.build())
        }
    }
}
