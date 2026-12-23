package io.candy.tick.worker

import android.app.job.JobParameters
import android.app.job.JobService
import io.candy.tick.CandyTickApp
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

/**
 * 周期同步后台 JobService：经 [SyncRunner] 刷新全部快照、检测新版本并检查自更新。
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
        return SyncRunner.run(
            appContext = applicationContext,
            container = container,
            attemptCount = SyncScheduler.currentAttempts(applicationContext, jobId),
        )
    }

    companion object {
        private val runningJobs = ConcurrentHashMap<Int, RunningEntry>()
    }
}
