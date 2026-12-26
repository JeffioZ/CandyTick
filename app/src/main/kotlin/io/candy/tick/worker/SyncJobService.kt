package io.candy.tick.worker

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Build
import io.candy.tick.CandyTickApp
import io.candy.tick.util.runQuietly
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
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

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.w("SyncJobService", "Uncaught coroutine failure", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private val runningJobs = ConcurrentHashMap<Int, RunningEntry>()

    private class RunningEntry(
        val job: Job,
        val state: AtomicInteger = AtomicInteger(STATE_RUNNING),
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
                runningJobs.remove(jobId, entry)
                // 仅当由本协程首次从 RUNNING 转入 FINISHING 时才调用 jobFinished，杜绝与 onStopJob/onDestroy 竞态
                if (entry.state.compareAndSet(STATE_RUNNING, STATE_FINISHING)) {
                    if (shouldRetry) {
                        SyncScheduler.incrementAttempts(applicationContext, jobId)
                    } else {
                        SyncScheduler.resetAttempts(applicationContext, jobId)
                    }
                    runQuietly { jobFinished(params, shouldRetry) }
                }
            }
        }
        entry = RunningEntry(job)
        runningJobs.put(jobId, entry)?.let { previous ->
            previous.state.set(STATE_STOPPED)
            previous.job.cancel()
        }
        job.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val entry = runningJobs.remove(params.jobId) ?: return false
        val stoppedBeforeFinish = entry.state.compareAndSet(STATE_RUNNING, STATE_STOPPED)
        entry.job.cancel()
        if (!stoppedBeforeFinish) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val reason = params.stopReason
            if (reason == JobParameters.STOP_REASON_USER ||
                reason == JobParameters.STOP_REASON_CANCELLED_BY_APP ||
                reason == JobParameters.STOP_REASON_TIMEOUT ||
                reason == JobParameters.STOP_REASON_QUOTA
            ) {
                return false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
                reason == JobParameters.STOP_REASON_TIMEOUT_ABANDONED
            ) {
                return false
            }
        }
        return true
    }

    override fun onDestroy() {
        runningJobs.values.forEach {
            it.state.set(STATE_STOPPED)
            it.job.cancel()
        }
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
        private const val STATE_RUNNING = 0
        private const val STATE_FINISHING = 1
        private const val STATE_STOPPED = 2
    }
}
