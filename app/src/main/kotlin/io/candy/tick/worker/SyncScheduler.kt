package io.candy.tick.worker

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import android.os.SystemClock
import io.candy.tick.core.network.NetworkMonitor
import io.candy.tick.data.model.Settings
import io.candy.tick.data.model.SyncFrequency
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 同步与自更新后台调度（原生 JobScheduler，minSdk 29）：
 * 周期频率走系统 JobScheduler；「每次打开应用」模式在进程内直接启动同步，避免 Android 12+ 加急 Job 配额或 ROM 管控静默丢弃。
 */
class SyncScheduler(
    private val context: Context,
    private val appScope: CoroutineScope,
    private val networkMonitor: NetworkMonitor,
    private val isSyncBusy: () -> Boolean,
    private val runOnOpenSync: suspend () -> Unit,
) {

    private val scheduling = Mutex()
    private val legacyCleaned = AtomicBoolean(false)
    private var lastOnOpenSync = -1L
    private var onOpenSyncJob: Job? = null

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
                    // 清理旧版可能遗留的 on-open Job，前台同步统一由进程内协程接管
                    scheduler.cancel(JOB_ID_SYNC_ON_OPEN)
                    resetAttempts(context, JOB_ID_SYNC_ON_OPEN)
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
                    val res = scheduler.schedule(info)
                    if (res != JobScheduler.RESULT_SUCCESS) {
                        android.util.Log.w("SyncScheduler", "Failed to schedule periodic sync job (result=$res)")
                    }
                }
            }
        }
    }

    /**
     * 「每次打开应用」模式：前台切换（冷/热启动）直接在进程内触发同步。
     * 节流 60 秒；网络不满足或已有同步运行中时直接跳过，不消耗冷却时间。
     */
    suspend fun maybeSyncOnOpen(settings: Settings): Unit = scheduling.withLock {
        if (settings.syncFrequency != SyncFrequency.ON_OPEN) return@withLock
        if (!networkMonitor.isConnected()) return@withLock
        if (settings.wifiOnly && !networkMonitor.isUnmetered()) return@withLock
        if (onOpenSyncJob?.isActive == true || isSyncBusy()) return@withLock
        val now = SystemClock.elapsedRealtime()
        if (lastOnOpenSync >= 0 && now - lastOnOpenSync < ON_OPEN_THROTTLE_MS) return@withLock
        lastOnOpenSync = now
        onOpenSyncJob = appScope.launch {
            try {
                runOnOpenSync()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.w("SyncScheduler", "Foreground on-open sync failed", e)
            }
        }
    }

    /** 自身更新自动下载（一次性，全网络，退避重试——包仅 ~3MB，开关本身即用户同意） */
    suspend fun enqueueUpdateDownload() {
        withContext(NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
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
                val res = scheduler.schedule(info)
                if (res != JobScheduler.RESULT_SUCCESS) {
                    android.util.Log.w("SyncScheduler", "Failed to schedule update download job (result=$res)")
                }
            }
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
        private val attemptsLock = Any()

        internal fun currentAttempts(context: Context, jobId: Int): Int = synchronized(attemptsLock) {
            context.getSharedPreferences(PREFS_JOB_ATTEMPTS, Context.MODE_PRIVATE)
                .getInt(jobId.toString(), 0)
        }

        internal fun incrementAttempts(context: Context, jobId: Int) = synchronized(attemptsLock) {
            val prefs = context.getSharedPreferences(PREFS_JOB_ATTEMPTS, Context.MODE_PRIVATE)
            prefs.edit().putInt(jobId.toString(), prefs.getInt(jobId.toString(), 0) + 1).apply()
        }

        internal fun resetAttempts(context: Context, jobId: Int) = synchronized(attemptsLock) {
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
