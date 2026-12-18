package io.candy.tick.worker

import android.app.job.JobParameters
import android.app.job.JobService
import io.candy.tick.CandyTickApp
import io.candy.tick.data.Notifications
import io.candy.tick.data.model.RepoReleaseCheck
import io.candy.tick.data.RepoRepository
import io.candy.tick.data.SelfUpdater
import io.candy.tick.data.model.SnapshotDiff
import io.candy.tick.data.SourceError
import io.candy.tick.data.model.SyncStatus
import io.candy.tick.data.forEachSyncRepo
import io.candy.tick.util.forAppLanguage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * 周期同步与「打开即同步」JobService：刷新全部快照（ETag 条件请求）→ 记录 / 通知新版本 → 自身更新检查。
 * 一切失败静默退避（JobScheduler 指数退避，最多重试 2 次），不打扰。
 * 进度与结果经 container.syncStatus 供首页展示（细线 + 胶囊）。
 */
class SyncJobService : JobService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private class RunningEntry(
        val job: Job,
        val stoppedBySystem: AtomicBoolean = AtomicBoolean(false),
        val completed: AtomicBoolean = AtomicBoolean(false),
    )

    override fun onStartJob(params: JobParameters): Boolean {
        val jobId = params.jobId
        lateinit var entry: RunningEntry
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            var shouldRetry = false
            try {
                shouldRetry = runSync(jobId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("SyncJobService", "sync job $jobId failed", e)
            } finally {
                val claimFinish = entry.completed.compareAndSet(false, true)
                runningJobs.remove(jobId, entry)
                // 仅当系统经 onStopJob/onDestroy 主动停止时才跳过 jobFinished；内部取消也必须释放 WakeLock
                if (claimFinish && !entry.stoppedBySystem.get()) {
                    if (shouldRetry) {
                        SyncScheduler.incrementAttempts(applicationContext, jobId)
                    } else {
                        SyncScheduler.resetAttempts(applicationContext, jobId)
                    }
                    jobFinished(params, shouldRetry)
                }
            }
        }
        entry = RunningEntry(job)
        runningJobs[jobId] = entry
        job.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val entry = runningJobs.remove(params.jobId) ?: return false
        entry.stoppedBySystem.set(true)
        entry.job.cancel()
        if (entry.completed.get()) return false
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val reason = params.stopReason
            if (reason == JobParameters.STOP_REASON_USER || reason == JobParameters.STOP_REASON_CANCELLED_BY_APP) {
                return false
            }
        }
        return true
    }

    override fun onDestroy() {
        runningJobs.values.forEach { it.stoppedBySystem.set(true) }
        runningJobs.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun runSync(jobId: Int): Boolean {
        val container = (applicationContext as CandyTickApp).container
        return container.fullSyncMutex.withLock {
            try {
                sync(container, SyncScheduler.currentAttempts(applicationContext, jobId))
            } finally {
                val current = container.syncStatus.value
                if (current is SyncStatus.Running) container.syncStatus.compareAndSet(current, SyncStatus.Idle)
            }
        }
    }

    private suspend fun sync(container: io.candy.tick.di.AppContainer, attemptCount: Int): Boolean {
        // 读盘持续失败：封顶后按成功收尾，读盘问题留给下一个调度周期再试
        if (!container.appStateStore.ensureLoaded()) {
            return attemptCount < MAX_RETRIES
        }
        val state = container.appStateStore.state.value
        val total = state.repos.size

        // 只在真正处理仓库时通知首页。排队、等待网络和空订阅都保持安静。
        val syncStatus = container.syncStatus
        val run = SyncStatus.Running()
        if (total > 0) syncStatus.value = run
        val before = state.snapshots
        val errors = ConcurrentHashMap<Long, SourceError>()
        state.repos.forEachSyncRepo { tracked ->
            // 逐仓兜底：forEachSyncRepo 的 coroutineScope 会让单仓意外异常取消整批兄弟任务
            val error = try {
                container.repoRepository.refreshRepo(tracked.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.w("SyncJobService", "refresh failed for repo ${tracked.id}", e)
                SourceError.NetworkUnreachable
            }
            if (error != null) errors[tracked.id] = error
        }

        // 1.5) 关联应用已卸载的仓库自动解除关联：卸载可能发生在本 App 未运行时（广播已
        // 错过），关联 = 对已装应用的事实链接，失效即解除；autoClear 保留 dismissed 记忆，
        // 用户重装应用后 auto-match 自动重绑
        state.repos.filter { it.linkedPackage != null }.forEach { tracked ->
            val pkg = tracked.linkedPackage ?: return@forEach
            try {
                applicationContext.packageManager.getPackageInfo(pkg, 0)
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                container.repoRepository.setLinkedPackage(tracked.id, null, autoClear = true, expectedPackage = pkg)
            } catch (_: SecurityException) {
                // 可见性受限不等于已卸载（与详情页同一规则），保留关联。不接的话异常会穿出 sync()，
                // 整轮同步在新版本检测之前中止
            }
        }

        // 2) 新版本检测：ETag 条件请求（304 无需响应正文）；拉取失败保旧 tag——此前瞬时失败
        // 写 null 会漏报一条通知 + 清掉「可更新」标识；方向判定：本机已装 ≥ tag 不算新版
        val newReleaseRepos = ConcurrentHashMap.newKeySet<Long>()
        val notifiedReleaseRepos = ConcurrentHashMap<Long, Notifications.PostedRepoNotice>()
        val refreshedReleases = ConcurrentHashMap<Long, RepoReleaseCheck>()
        state.repos.forEachSyncRepo { tracked ->
            val releaseCheck = container.repoRepository.beginReleaseCheck(tracked.addedAt)
            val outcome = try {
                container.repoRepository.syncLatestReleaseTag(tracked.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.w("SyncJobService", "tag sync failed for repo ${tracked.id}", e)
                RepoRepository.SyncTagOutcome.Failed(SourceError.NetworkUnreachable)
            }
            when (outcome) {
                is RepoRepository.SyncTagOutcome.Tag -> {
                    refreshedReleases[tracked.id] = releaseCheck
                    val latestTag = outcome.tag
                    val current = container.appStateStore.state.value
                    val subscribed = current.repos.firstOrNull { it.id == tracked.id && it.addedAt == tracked.addedAt }
                    if (latestTag != null && outcome.changed && subscribed != null &&
                        current.snapshots[tracked.id]?.activity?.unreadReleaseTags?.contains(latestTag) == true &&
                        !alreadyUpToDate(container, subscribed, latestTag)
                    ) {
                        newReleaseRepos.add(tracked.id)
                        // 未关联本地 App 的仓库仅保留应用内红点，不推送系统更新通知
                        if (subscribed.linkedPackage != null && current.settings.notificationsEnabled) {
                            val repoName = subscribed.noteName ?: "${subscribed.owner}/${subscribed.repo}"
                            notifiedReleaseRepos[tracked.id] = Notifications.PostedRepoNotice(tracked.id, repoName, latestTag)
                            Notifications.notifyRepoNewVersion(
                                context = applicationContext.forAppLanguage(current.settings.language),
                                repoName = repoName,
                                tag = latestTag,
                                repoId = tracked.id,
                                silent = container.isAppVisible(),
                            )
                        }
                    }
                }
                RepoRepository.SyncTagOutcome.Unchanged -> refreshedReleases[tracked.id] = releaseCheck
                is RepoRepository.SyncTagOutcome.Failed -> {
                    // 错误分级覆盖：不可访问(404/无权) > 限流 > 瞬时网络。putIfAbsent 会让
                    // 快照阶段的网络错误掩盖 tag 阶段新拿到的限流/404——后者更有诊断价值
                    val existing = errors[tracked.id]
                    if (existing == null || errorSeverity(outcome.error) > errorSeverity(existing)) {
                        errors[tracked.id] = outcome.error
                    }
                }
                else -> Unit
            }
        }
        // 通知对账 + 组摘要：统一由 reconcileRepoNotifications 计算真实活跃数（合并本轮刚发与跨轮残留），
        // 避免先按本轮数量发一次再被覆盖的闪烁，同时撤下已装新版的过期通知
        try {
            Notifications.reconcileRepoNotifications(
                applicationContext,
                container.appStateStore.state.value,
                newlyPosted = notifiedReleaseRepos.values.toList(),
            )
        } catch (_: Exception) {
        }

        // 3) 结果：有更新数与首页圆点同口径（SnapshotDiff 共享判定）
        val afterState = container.appStateStore.state.value
        val after = afterState.snapshots
        val afterRepos = afterState.repos.associateBy { it.id }
        val changedCount = state.repos.count { tracked ->
            val linked = (afterRepos[tracked.id] ?: tracked).linkedPackage != null
            tracked.id in newReleaseRepos || before[tracked.id]?.let { b ->
                after[tracked.id]?.let { SnapshotDiff.hasNewActivity(b, it, linked = linked) } == true
            } == true
        }
        // 空仓库（无订阅）不进入信号链：保持 Idle，不弹「已是最新」。
        // 整轮全挂且全为限流时携带恢复时间：首页胶囊据此报「已达上限」而非笼统「同步失败」
        val rateLimitErrors = errors.values.filterIsInstance<SourceError.RateLimited>()
        val allRateLimited = total > 0 && errors.size >= total && rateLimitErrors.size == errors.size
        if (total > 0) syncStatus.value = SyncStatus.Done(
            run,
            changed = changedCount,
            failed = errors.size,
            total = total,
            rateLimited = allRateLimited,
            rateLimitRetryAt = rateLimitErrors.mapNotNull { it.retryAt }.maxOrNull(),
            refreshedReleases = refreshedReleases.toMap(),
        )

        // 3.5) 应用商店更新检查（30 分钟节流，异常完全隔离，不影响仓库同步结果）
        runCatching {
            val prefs = container.appStateStore.state.value.settings.storePrefs
            if (!prefs.enabled) return@runCatching
            if (prefs.trackedPackages.isNotEmpty()) container.storeUpdateChecker.reconcileTrackedPackages()
            if (!prefs.isActive) return@runCatching
            val storeSummary = container.storeUpdateChecker.checkAll()
            if (storeSummary.newlyDiscovered.isNotEmpty() && !container.isAppVisible()) {
                Notifications.reconcileStoreSummary(
                    applicationContext, container.appStateStore.state, container.installedAppCache.scan,
                    newlyDiscovered = storeSummary.newlyDiscovered,
                )
            }
        }.onFailure { if (it is CancellationException) throw it }

        // 4) 自身更新（检查默认开；自动下载按设置入队）
        val updateSettings = container.appStateStore.state.value.settings
        if (updateSettings.selfUpdateCheck) {
            val hasNew = container.selfUpdater.check { it.selfUpdateCheck }
            // 已留存的安装包仅在符合自动安装条件时才需要再唤起下载任务。
            val downloaded = container.selfUpdater.state.value as? SelfUpdater.State.Downloaded
            val pendingInstall = downloaded != null && container.selfUpdater.canAutoInstall(downloaded)
            if ((hasNew || pendingInstall) && updateSettings.canAutoDownloadUpdate) {
                container.syncScheduler.enqueueUpdateDownload()
            }
        }

        // 网络类失败整轮退避重试；限流不重试（等下轮周期，避免 403 循环）、混合失败不重试
        val allNetworkFailed = total > 0 && errors.size == total &&
            errors.values.all { it is SourceError.NetworkUnreachable || it is SourceError.Timeout }
        return allNetworkFailed && attemptCount < MAX_RETRIES
    }

    /** 本机已装版本已追平该 tag：不推送可能误报的「发现新版」通知。规则见 [io.candy.tick.util.VersionCompare.installedIsUpToDate]。 */
    private suspend fun alreadyUpToDate(
        container: io.candy.tick.di.AppContainer,
        tracked: io.candy.tick.data.model.TrackedRepo,
        tag: String,
    ): Boolean {
        val local = io.candy.tick.util.installedVersionName(applicationContext, tracked) ?: return false
        val currentSnap = container.appStateStore.state.value.snapshots[tracked.id]
        val comparable = if (tag == currentSnap?.currentReleaseTag) {
            currentSnap.currentComparableVersion ?: tag
        } else tag
        if (io.candy.tick.util.VersionCompare.comparableCommitHashes(comparable, local) != null) {
            container.repoRepository.resolveCommitVersionOrder(tracked.id, comparable, local)
        }
        val resolvedSnap = container.appStateStore.state.value.snapshots[tracked.id]
        return resolvedSnap?.installedIsUpToDate(comparable, local)
            ?: io.candy.tick.util.VersionCompare.installedIsUpToDate(comparable, local)
    }

    private fun errorSeverity(error: SourceError): Int = when (error) {
        is SourceError.NotFound, is SourceError.TokenRejected -> 2
        is SourceError.RateLimited -> 1
        else -> 0
    }

    companion object {
        private const val MAX_RETRIES = 2

        private val runningJobs = ConcurrentHashMap<Int, RunningEntry>()

        internal fun isRunning(jobId: Int): Boolean = runningJobs[jobId]?.job?.isActive == true
    }
}
