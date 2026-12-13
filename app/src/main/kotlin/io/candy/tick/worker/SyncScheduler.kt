package io.candy.tick.worker

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import io.candy.tick.data.model.Settings
import io.candy.tick.data.model.SyncFrequency
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 同步与自更新后台调度（原生 JobScheduler，minSdk 29）：
 * 周期频率（含「每次打开应用」模式）+ 非计费网络约束（按设置）；设置变更即重排。
 */
class SyncScheduler(private val context: Context) {

    private val scheduling = Mutex()
    private val legacyCleaned = AtomicBoolean(false)
    private var lastOnOpenSync = -1L

    private fun jobScheduler(): JobScheduler =
        context.getSystemService(JobScheduler::class.java)

    private fun networkTypeFor(settings: Settings): Int =
        if (settings.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY

    suspend fun apply(settings: Settings) {
        // 设置已写入磁盘，离开设置页时也要完成相应的任务切换；固定在 IO 线程执行磁盘清理与 JobScheduler Binder IPC。
        withContext(NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
            if (legacyCleaned.compareAndSet(false, true)) {
                cleanLegacyWorkDb(context)
            }
            scheduling.withLock {
                val scheduler = jobScheduler()
                val networkType = networkTypeFor(settings)
                if (settings.syncFrequency == SyncFrequency.ON_OPEN) {
                    scheduler.cancel(JOB_ID_SYNC)
                    resetAttempts(context, JOB_ID_SYNC)
                    scheduleOnOpen(scheduler, networkType, enqueueIfMissing = false)
                } else {
                    scheduler.cancel(JOB_ID_SYNC_ON_OPEN)
                    resetAttempts(context, JOB_ID_SYNC_ON_OPEN)
                    lastOnOpenSync = -1L
                    val intervalMs = TimeUnit.HOURS.toMillis(settings.syncFrequency.hours.toLong())
                    val existing = scheduler.getPendingJob(JOB_ID_SYNC)
                    // 周期与网络约束未变时不重复 schedule，避免重置下一次触发计时
                    if (existing != null &&
                        existing.intervalMillis == intervalMs &&
                        existing.extras.getInt(EXTRA_NETWORK_TYPE, -1) == networkType
                    ) {
                        return@withLock
                    }
                    resetAttempts(context, JOB_ID_SYNC)
                    val info = JobInfo.Builder(
                        JOB_ID_SYNC,
                        ComponentName(context, SyncJobService::class.java),
                    )
                        .setRequiredNetworkType(networkType)
                        .setExtras(networkExtras(networkType))
                        .setPeriodic(intervalMs)
                        .setPersisted(true)
                        .setBackoffCriteria(BACKOFF_MS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                        .build()
                    scheduler.schedule(info)
                }
            }
        }
    }

    /**
     * 「每次打开应用」模式：前台切换（冷/热启动）触发一次同步。
     * 节流 60 秒，避免快速切换前后台反复排队。
     */
    suspend fun maybeSyncOnOpen(settings: Settings): Unit = scheduling.withLock {
        if (settings.syncFrequency != SyncFrequency.ON_OPEN) return@withLock
        val now = SystemClock.elapsedRealtime()
        if (lastOnOpenSync >= 0 && now - lastOnOpenSync < ON_OPEN_THROTTLE_MS) return@withLock
        scheduleOnOpen(jobScheduler(), networkTypeFor(settings), enqueueIfMissing = true)
        lastOnOpenSync = now
    }

    private fun scheduleOnOpen(scheduler: JobScheduler, networkType: Int, enqueueIfMissing: Boolean) {
        val existing = scheduler.getPendingJob(JOB_ID_SYNC_ON_OPEN)
        if (existing == null && !enqueueIfMissing) return
        val running = SyncJobService.isRunning(JOB_ID_SYNC_ON_OPEN)
        val sameConstraint = existing?.extras?.getInt(EXTRA_NETWORK_TYPE, -1) == networkType
        // 仅在旧任务确实正在运行、或仅调整网络约束且约束未变时跳过；
        // 若旧任务卡在等待退避重试，回到前台时直接重排立即触发
        if (sameConstraint && (!enqueueIfMissing || running)) return

        resetAttempts(context, JOB_ID_SYNC_ON_OPEN)
        val builder = JobInfo.Builder(
            JOB_ID_SYNC_ON_OPEN,
            ComponentName(context, SyncJobService::class.java),
        )
            .setRequiredNetworkType(networkType)
            .setExtras(networkExtras(networkType))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12+ 加急任务禁止同时显式 setBackoffCriteria（会抛 IllegalArgumentException），
            // 退避重试时系统自动沿用默认指数退避
            builder.setExpedited(true)
        } else {
            builder.setBackoffCriteria(BACKOFF_MS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
        }
        scheduler.schedule(builder.build())
    }

    /** 自身更新自动下载（一次性，全网络，退避重试——包仅 ~3MB，开关本身即用户同意） */
    suspend fun enqueueUpdateDownload() {
        scheduling.withLock {
            val scheduler = jobScheduler()
            val existing = scheduler.getPendingJob(JOB_ID_UPDATE_DOWNLOAD)
            if (existing != null && existing.extras.getInt(EXTRA_NETWORK_TYPE, -1) == JobInfo.NETWORK_TYPE_ANY) return@withLock
            if (UpdateDownloadJobService.isRunning()) return@withLock
            resetAttempts(context, JOB_ID_UPDATE_DOWNLOAD)
            val info = JobInfo.Builder(
                JOB_ID_UPDATE_DOWNLOAD,
                ComponentName(context, UpdateDownloadJobService::class.java),
            )
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setExtras(networkExtras(JobInfo.NETWORK_TYPE_ANY))
                .setPersisted(true)
                .setBackoffCriteria(BACKOFF_MS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .build()
            scheduler.schedule(info)
        }
    }

    private fun networkExtras(networkType: Int): PersistableBundle =
        PersistableBundle(1).apply { putInt(EXTRA_NETWORK_TYPE, networkType) }

    companion object {
        const val JOB_ID_SYNC = 1001
        const val JOB_ID_SYNC_ON_OPEN = 1002
        const val JOB_ID_UPDATE_DOWNLOAD = 1003

        private const val EXTRA_NETWORK_TYPE = "network_type"

        private const val BACKOFF_MS = 30_000L
        private const val ON_OPEN_THROTTLE_MS = 60_000L // 防快速前后台抖动；「每次打开」承诺以 1 分钟为粒度兑现
        private const val PREFS_JOB_ATTEMPTS = "candytick_job_attempts"

        internal fun currentAttempts(context: Context, jobId: Int): Int =
            context.getSharedPreferences(PREFS_JOB_ATTEMPTS, Context.MODE_PRIVATE)
                .getInt(jobId.toString(), 0)

        internal fun incrementAttempts(context: Context, jobId: Int) {
            val prefs = context.getSharedPreferences(PREFS_JOB_ATTEMPTS, Context.MODE_PRIVATE)
            prefs.edit().putInt(jobId.toString(), prefs.getInt(jobId.toString(), 0) + 1).apply()
        }

        internal fun resetAttempts(context: Context, jobId: Int) {
            context.getSharedPreferences(PREFS_JOB_ATTEMPTS, Context.MODE_PRIVATE)
                .edit().remove(jobId.toString()).apply()
        }

        /** 清理旧版 WorkManager 遗留的 SQLite 数据库文件（无则跳过，仅占磁盘无副作用） */
        private fun cleanLegacyWorkDb(context: Context) {
            try {
                val dir = context.noBackupFilesDir ?: return
                dir.listFiles()?.forEach { file ->
                    if (file.name.startsWith("androidx.work.workdb")) {
                        file.delete()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}
