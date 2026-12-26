package io.candy.tick.worker

import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.candy.tick.CandyTickApp
import io.candy.tick.data.Notifications
import io.candy.tick.util.forAppLanguage
import io.candy.tick.util.runQuietly
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/**
 * 后台大包下载保活协调器：
 * - Android 14+ (API 34+)：调度 User-Initiated Data Transfer Job（`setUserInitiated(true)` + `setNotification`），
 *   遵守 Android 14–16 后台网络限制且零新增运行时权限弹窗；
 * - Android 10–13 (API 29–33)：回退至 `FOREGROUND_SERVICE_DATA_SYNC` 前台服务。
 * 所有活跃下载（仓库 / 商店 / 自更新）全部结束后立即退出并移除通知。
 */
internal object DownloadKeepAlive {

    const val JOB_ID_DOWNLOAD_KEEP_ALIVE = 1004
    const val NOTIFICATION_ID = 4243

    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    @Volatile
    private var lastLanguage: String = ""

    private var keepAliveRequested: Boolean = false

    fun currentLanguage(): String = lastLanguage

    @Synchronized
    fun onKeepAliveStopped() {
        keepAliveRequested = false
    }

    @Synchronized
    fun update(context: Context, activeDownloads: Int, language: String, isAppVisible: Boolean) {
        val count = activeDownloads.coerceAtLeast(0)
        lastLanguage = language
        _activeCount.value = count
        val appCtx = context.applicationContext
        if (count > 0) {
            if (isAppVisible && !keepAliveRequested) {
                keepAliveRequested = startKeepAlive(appCtx)
            }
        } else if (keepAliveRequested) {
            keepAliveRequested = false
            stopKeepAlive(appCtx)
        }
    }

    private fun startKeepAlive(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var started = false
            runQuietly {
                val scheduler = context.getSystemService(JobScheduler::class.java) ?: return@runQuietly
                if (scheduler.getPendingJob(JOB_ID_DOWNLOAD_KEEP_ALIVE) != null) {
                    started = true
                    return@runQuietly
                }
                val info = JobInfo.Builder(
                    JOB_ID_DOWNLOAD_KEEP_ALIVE,
                    ComponentName(context, DownloadKeepAliveJobService::class.java),
                )
                    .setUserInitiated(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setEstimatedNetworkBytes(50L * 1024L * 1024L, 0L)
                    .build()
                val result = scheduler.schedule(info)
                if (result == JobScheduler.RESULT_SUCCESS) {
                    started = true
                } else {
                    android.util.Log.w("DownloadKeepAlive", "Failed to schedule UIDT keep-alive job")
                }
            }
            return started
        } else {
            var started = false
            runQuietly {
                val intent = Intent(context, DownloadKeepAliveService::class.java)
                ContextCompat.startForegroundService(context, intent)
                started = true
            }
            return started
        }
    }

    private fun stopKeepAlive(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runQuietly {
                context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID_DOWNLOAD_KEEP_ALIVE)
            }
        } else {
            runQuietly {
                context.stopService(Intent(context, DownloadKeepAliveService::class.java))
            }
        }
    }
}

/**
 * Android 14+ (API 34+) User-Initiated Data Transfer JobService：
 * 在下载进行期间持有系统授予的后台网络与进程豁免，动态刷新通知计数，下载归零即调用 [jobFinished] 并自动撤除通知。
 */
class DownloadKeepAliveJobService : JobService() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.w("DownloadKeepAliveJob", "Uncaught coroutine failure", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private val activeEntry = AtomicReference<RunningEntry?>(null)

    private class RunningEntry(
        val job: Job,
        val state: AtomicInteger = AtomicInteger(STATE_RUNNING),
    )

    private fun resolveLanguage(): String = DownloadKeepAlive.currentLanguage().ifBlank {
        runCatching { (applicationContext as CandyTickApp).container.appStateStore.state.value.settings.language }
            .getOrDefault("")
    }

    private fun postNotification(params: JobParameters, count: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val localized = applicationContext.forAppLanguage(resolveLanguage())
        val notification = Notifications.buildDownloadKeepAliveNotification(localized, count.coerceAtLeast(1))
        runQuietly {
            setNotification(
                params,
                DownloadKeepAlive.NOTIFICATION_ID,
                notification,
                JobService.JOB_END_NOTIFICATION_POLICY_REMOVE,
            )
        }
    }

    override fun onStartJob(params: JobParameters): Boolean {
        val initialCount = DownloadKeepAlive.activeCount.value
        postNotification(params, initialCount.coerceAtLeast(1))
        if (initialCount <= 0) {
            DownloadKeepAlive.onKeepAliveStopped()
            return false
        }
        lateinit var entry: RunningEntry
        var lastShown = initialCount
        val job = serviceScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            DownloadKeepAlive.activeCount
                .takeWhile { it > 0 }
                .collect { count ->
                    if (count != lastShown) {
                        lastShown = count
                        postNotification(params, count)
                    }
                }
            activeEntry.compareAndSet(entry, null)
            DownloadKeepAlive.onKeepAliveStopped()
            if (entry.state.compareAndSet(STATE_RUNNING, STATE_FINISHING)) {
                runQuietly { jobFinished(params, false) }
            }
        }
        entry = RunningEntry(job)
        activeEntry.getAndSet(entry)?.let { prev ->
            prev.state.set(STATE_STOPPED)
            prev.job.cancel()
        }
        job.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        activeEntry.getAndSet(null)?.let { entry ->
            entry.state.set(STATE_STOPPED)
            entry.job.cancel()
        }
        DownloadKeepAlive.onKeepAliveStopped()
        return false
    }

    override fun onDestroy() {
        activeEntry.getAndSet(null)?.let { entry ->
            entry.state.set(STATE_STOPPED)
            entry.job.cancel()
        }
        DownloadKeepAlive.onKeepAliveStopped()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val STATE_RUNNING = 0
        private const val STATE_FINISHING = 1
        private const val STATE_STOPPED = 2
    }
}

/**
 * Android 10–13 (API 29–33) 后台大包下载保活前台服务（`foregroundServiceType="dataSync"`）。
 */
class DownloadKeepAliveService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.w("DownloadKeepAliveSvc", "Uncaught coroutine failure", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private val activeWatch = AtomicReference<Job?>(null)

    override fun onBind(intent: Intent?): IBinder? = null

    private fun resolveLanguage(): String = DownloadKeepAlive.currentLanguage().ifBlank {
        runCatching { (applicationContext as CandyTickApp).container.appStateStore.state.value.settings.language }
            .getOrDefault("")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initialCount = DownloadKeepAlive.activeCount.value
        val localized = applicationContext.forAppLanguage(resolveLanguage())
        val notification = Notifications.buildDownloadKeepAliveNotification(localized, initialCount.coerceAtLeast(1))
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runQuietly {
            ServiceCompat.startForeground(this, DownloadKeepAlive.NOTIFICATION_ID, notification, fgType)
        }
        if (initialCount <= 0) {
            activeWatch.getAndSet(null)?.cancel()
            DownloadKeepAlive.onKeepAliveStopped()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        var lastShown = initialCount
        lateinit var job: Job
        job = serviceScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            DownloadKeepAlive.activeCount
                .takeWhile { it > 0 }
                .collect { count ->
                    if (count != lastShown) {
                        lastShown = count
                        val updated = Notifications.buildDownloadKeepAliveNotification(
                            applicationContext.forAppLanguage(resolveLanguage()),
                            count,
                        )
                        try {
                            NotificationManagerCompat.from(this@DownloadKeepAliveService)
                                .notify(DownloadKeepAlive.NOTIFICATION_ID, updated)
                        } catch (_: SecurityException) {
                        } catch (_: Throwable) {
                        }
                    }
                }
            if (activeWatch.compareAndSet(job, null)) {
                DownloadKeepAlive.onKeepAliveStopped()
                stopSelf(startId)
            }
        }
        activeWatch.getAndSet(job)?.cancel()
        job.start()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        activeWatch.getAndSet(null)?.cancel()
        DownloadKeepAlive.onKeepAliveStopped()
        serviceScope.cancel()
        super.onDestroy()
    }
}
