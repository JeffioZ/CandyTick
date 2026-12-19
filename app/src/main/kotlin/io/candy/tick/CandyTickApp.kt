package io.candy.tick

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import io.candy.tick.di.AppContainer
import io.candy.tick.di.AppLifecycleCoordinator
import io.candy.tick.util.AppIconManager
import io.candy.tick.util.runQuietly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Application 极薄入口：零 IO 崩溃捕获 + 装配 AppContainer 与 AppLifecycleCoordinator。 */
class CandyTickApp : Application() {

    lateinit var container: AppContainer
        private set

    private var startedActivities = 0
    private val visible = MutableStateFlow(false)
    private var resumedActivities = 0
    private val resumed = MutableStateFlow(false)

    @Volatile
    private var lastNightMode = Configuration.UI_MODE_NIGHT_UNDEFINED
    private var iconSyncJob: kotlinx.coroutines.Job? = null

    override fun onCreate() {
        super.onCreate()
        lastNightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        // 全局崩溃日志：首行零 IO 注册，惰性解析外部私有目录，避免冷启动主线程触发磁盘/IPC
        val crashDirLazy = lazy(LazyThreadSafetyMode.PUBLICATION) { getExternalFilesDir(null) ?: filesDir }
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runQuietly {
                java.io.File(crashDirLazy.value, "crash.log").writeText(
                    buildString {
                        appendLine("Time: ${java.time.Instant.now()}")
                        appendLine("Thread: ${thread.name}")
                        appendLine("Exception: ${throwable.javaClass.name}")
                        appendLine("Message: ${throwable.message}")
                        appendLine("Stack:")
                        throwable.stackTrace.take(30).forEach { appendLine("  at $it") }
                        appendLine()
                        appendLine("=== Full stack ===")
                        appendLine(throwable.stackTraceToString())
                    },
                )
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }

        container = AppContainer(this, isAppVisible = { visible.value }, isAppResumed = resumed)
        AppLifecycleCoordinator(
            appContext = this,
            container = container,
            visible = visible,
        ).start(
            crashDirLazy = crashDirLazy,
            onRecordProcessExitReasons = { dir ->
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    recordProcessExitReasons(dir)
                }
            },
        )

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (++startedActivities == 1) visible.value = true
            }

            override fun onActivityStopped(activity: Activity) {
                if (--startedActivities == 0) {
                    visible.value = false
                    if (!activity.isChangingConfigurations) {
                        syncLauncherIcon()
                    }
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) {}
            override fun onActivityResumed(activity: Activity) {
                if (++resumedActivities == 1) resumed.value = true
            }

            override fun onActivityPaused(activity: Activity) {
                if (--resumedActivities == 0) resumed.value = false
            }

            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val nightMode = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (nightMode != lastNightMode) {
            lastNightMode = nightMode
        }
    }

    private fun syncLauncherIcon() {
        iconSyncJob?.cancel()
        iconSyncJob = container.appScope.launch(Dispatchers.IO) {
            runQuietly {
                val pending = AppIconManager.peekPending()
                val desired = if (pending != null) {
                    pending
                } else {
                    container.appStateStore.awaitLoaded()
                    container.appStateStore.state.value.settings.appIconMode
                }
                if (visible.value) return@launch
                if (container.hasActiveDownloads()) return@launch
                val nightMode = lastNightMode
                val systemNight = if (nightMode != Configuration.UI_MODE_NIGHT_UNDEFINED) {
                    nightMode == Configuration.UI_MODE_NIGHT_YES
                } else {
                    AppIconManager.isSystemNight(this@CandyTickApp)
                }
                AppIconManager.applyIfNeeded(this@CandyTickApp, desired, systemNight = systemNight)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        io.candy.tick.ui.common.trimAppIconCache(level)
        if (::container.isInitialized) {
            container.trimImageMemoryCache()
        }
    }

    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.R)
    private fun recordProcessExitReasons(dir: java.io.File) {
        val am = getSystemService(android.app.ActivityManager::class.java) ?: return
        val infos = am.getHistoricalProcessExitReasons(packageName, 0, 5)
        if (infos.isEmpty()) return
        val fmt = java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME
        val zone = java.time.ZoneId.systemDefault()
        val text = buildString {
            infos.forEach { info ->
                val reason = when (info.reason) {
                    android.app.ApplicationExitInfo.REASON_CRASH -> "CRASH"
                    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                    android.app.ApplicationExitInfo.REASON_ANR -> "ANR"
                    android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
                    android.app.ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                    android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
                    android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                    android.app.ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
                    android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
                    android.app.ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
                    android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
                    android.app.ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
                    else -> "OTHER(${info.reason})"
                }
                appendLine("Time: ${java.time.Instant.ofEpochMilli(info.timestamp).atZone(zone).format(fmt)}")
                appendLine("Reason: $reason  status=${info.status}  importance=${info.importance}")
                appendLine("Description: ${info.description}")
                appendLine()
            }
        }
        java.io.File(dir, "exit.log").writeText(text)
    }
}
