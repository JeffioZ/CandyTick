package io.candy.tick.worker

import android.app.job.JobParameters
import android.app.job.JobService
import io.candy.tick.CandyTickApp
import io.candy.tick.data.Notifications
import io.candy.tick.data.SelfUpdater
import io.candy.tick.util.forAppLanguage
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 自身更新自动下载（一次性，全网络——包仅 ~3MB，开关本身即用户同意）：
 * 下载（只留最近一份）→ 12+ 且自身安装来源为本 app 时静默安装，
 * 否则通知栏「新版本已下载 · 点击安装」走系统确认。失败静默退避（最多重试 2 次）。
 */
class UpdateDownloadJobService : JobService() {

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
                shouldRetry = runDownload(SyncScheduler.currentAttempts(applicationContext, jobId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("UpdateDownloadJob", "update download job failed", e)
            } finally {
                val claimFinish = entry.completed.compareAndSet(false, true)
                activeJob.compareAndSet(entry, null)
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
        activeJob.set(entry)
        job.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val entry = activeJob.getAndSet(null) ?: return false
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
        activeJob.getAndSet(null)?.stoppedBySystem?.set(true)
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun runDownload(attemptCount: Int): Boolean {
        val container = (applicationContext as CandyTickApp).container
        // 读盘持续失败：封顶后按成功收尾（一次性任务，下一轮自更新检查会重新入队）
        if (!container.appStateStore.ensureLoaded()) {
            return attemptCount < MAX_RETRIES
        }
        val settings = container.appStateStore.state.value.settings
        if (!settings.canAutoDownloadUpdate) return false
        val updater = container.selfUpdater
        var newState = (updater.state.value as? SelfUpdater.State.NewVersion)?.takeUnless { it.isPrerelease }
        if (newState == null) {
            if (!updater.check { it.canAutoDownloadUpdate }) {
                if (!container.appStateStore.state.value.settings.canAutoDownloadUpdate) return false
                // 补装：最新 tag 已下载但安装从未落地（进程被杀 / 上次会话中断）。
                // 每轮自更新检查重入一次；本进程内安装失败过的 tag 不再补装（防通知轰炸，用户可经弹窗手动重试）
                val downloaded = updater.state.value as? SelfUpdater.State.Downloaded
                if (downloaded != null) {
                    updater.installAutomatically(downloaded)
                    return false
                }
                val failed = updater.state.value as? SelfUpdater.State.Failed
                val retryable = failed?.reason == SelfUpdater.Reason.NETWORK || failed?.reason == SelfUpdater.Reason.RATE_LIMITED
                return retryable && attemptCount < MAX_RETRIES
            }
            newState = updater.state.value as? SelfUpdater.State.NewVersion ?: return false
        }
        if (newState.asset == null || newState.incomparable || newState.isPrerelease) return false

        val downloaded = updater.downloadAutomatically(newState) ?: return when {
            !container.appStateStore.state.value.settings.canAutoDownloadUpdate -> false
            updater.state.value is SelfUpdater.State.Downloaded -> false
            attemptCount < MAX_RETRIES -> true
            else -> false
        }
        if (!updater.installAutomatically(downloaded)) {
            val current = container.appStateStore.state.value.settings
            if (current.notificationsEnabled && !container.isAppVisible() && updater.state.value == downloaded) {
                Notifications.notifySelfUpdateReady(applicationContext.forAppLanguage(current.language), downloaded.tag)
            }
        }
        return false
    }

    companion object {
        private const val MAX_RETRIES = 2
        private val activeJob = AtomicReference<RunningEntry?>(null)

        internal fun isRunning(): Boolean = activeJob.get()?.job?.isActive == true
    }
}
