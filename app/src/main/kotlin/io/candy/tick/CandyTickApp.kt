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
        // 全局崩溃日志：首行零 IO 注册，惰性解析内部不备份目录并严格脱敏，避免冷启动主线程触发磁盘/IPC 或外泄凭据
        val crashDirLazy = lazy(LazyThreadSafetyMode.PUBLICATION) { noBackupFilesDir ?: filesDir }
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runQuietly {
                val raw = buildString {
                    appendLine("Time: ${java.time.Instant.now()}")
                    appendLine("Thread: ${thread.name}")
                    appendLine("Exception: ${throwable.javaClass.name}")
                    appendLine("Message: ${throwable.message}")
                    appendLine("Stack:")
                    throwable.stackTrace.take(30).forEach { appendLine("  at $it") }
                    appendLine()
                    appendLine("=== Full stack ===")
                    appendLine(throwable.stackTraceToString())
                }
                java.io.File(crashDirLazy.value, "crash.log").writeText(
                    io.candy.tick.data.DiagnosticLog.redact(raw),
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
            onRecordProcessExitReasons = { _ -> },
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
            if (!visible.value && ::container.isInitialized) {
                syncLauncherIcon()
            }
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
            container.trimMemoryCaches(level)
        }
    }
}
