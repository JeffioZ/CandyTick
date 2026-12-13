package io.candy.tick

import io.candy.tick.util.runQuietly
import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import io.candy.tick.data.Notifications
import io.candy.tick.data.RepoDownloadState
import io.candy.tick.data.SelfUpdater
import io.candy.tick.di.AppContainer
import io.candy.tick.ui.common.Feedback
import io.candy.tick.util.AppIconManager
import io.candy.tick.util.forAppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Application，只持 AppContainer */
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
        // 全局崩溃日志：惰性解析外部私有目录，避免冷启动主线程触发 getExternalFilesDir IPC/磁盘检查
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
                    }
                )
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
        container = AppContainer(this, isAppVisible = { visible.value }, isAppResumed = resumed)
        // 后台预热崩溃日志目录（含 Android 10），避免真正崩溃/OOM 时才首次触发 getExternalFilesDir IPC；
        // Android 11+ 同时把系统记录的最近进程退出原因落到 exit.log，便于无 adb 时排查「闪退但没有日志」
        container.appScope.launch(Dispatchers.IO) {
            runQuietly {
                val crashDir = crashDirLazy.value
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    recordProcessExitReasons(crashDir)
                }
            }
        }
        // 状态文件损坏重置：向用户明说，而不是表现为「订阅悄悄变空」
        container.appScope.launch {
            container.appStateStore.corruptResetNotices.collect {
                runQuietly {
                    val localized = applicationContext.forAppLanguage(
                        container.appStateStore.state.value.settings.language,
                    )
                    Feedback.show(
                        localized.getString(io.candy.tick.R.string.state_corrupt_notice),
                        isError = true,
                        durationMs = 6_000L,
                        errorCode = "E-STATE",
                    )
                }
            }
        }
        container.appScope.launch(Dispatchers.IO) {
            val store = container.appStateStore
            store.awaitLoaded()
            store.state.map { state -> if (state.settings.notificationsEnabled) state.repos else emptyList() }
                .distinctUntilChanged()
                .map { repos -> repos.mapNotNull { repo -> repo.downloadedApk?.let { repo.id to it.fileName } } }
                .distinctUntilChanged()
                .collect {
                    // app 级作用域无兜底 handler：这里抛错会杀进程，收集必须自兜
                    runCatching { Notifications.reconcileRepoDownloads(this@CandyTickApp, store.state) }
                        .onFailure { android.util.Log.w("CandyTickApp", "reconcileRepoDownloads failed", it) }
                }
        }
        // 孤儿 APK 回收与启动期延后的迁移落盘（后台线程：避免构造期主线程 fsync）
        container.appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            container.appStateStore.awaitLoaded()
            container.appStateStore.flushStartupPersist()
            val restored = container.appStateStore.state.value
            withContext(Dispatchers.IO) {
                runQuietly {
                    container.cacheManager.cleanStaleFiles(restored, container.appStateStore.corruptReset)
                    // Android restores the subscription file without the device's downloaded APKs.
                    container.repoRepository.clearMissingDownloads()
                }
            }
        }
        // Scheduling must finish even if the user immediately leaves the settings screen.
        container.appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            container.appStateStore.awaitLoaded()
            container.appStateStore.state.map { it.settings }
                .distinctUntilChanged { old, new ->
                    old.syncFrequency == new.syncFrequency && old.wifiOnly == new.wifiOnly
                }
                .collect { settings ->
                    try {
                        container.syncScheduler.apply(settings)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        android.util.Log.w("SyncScheduler", "Could not apply sync settings", e)
                    }
                }
        }
        // 预热本机已装应用快照：开启任一渠道或切换「检查系统应用」时后台扫描，进更新页首帧即就绪
        container.appScope.launch(Dispatchers.IO) {
            container.appStateStore.awaitLoaded()
            container.appStateStore.state
                .map { it.settings.storePrefs.isActive to it.settings.storePrefs.includeSystemApps }
                .distinctUntilChanged()
                .collect { (enabled, includeSystem) ->
                    if (enabled) {
                        runQuietly {
                            val scan = container.installedAppCache.refresh(includeSystem)
                            container.storeUpdateChecker.reconcileInstalledApps(scan)
                            container.existingStoreDownloads()?.reconcileFiles()
                        }
                    }
                }
        }
        container.appScope.launch(Dispatchers.IO) {
            container.appStateStore.awaitLoaded()
            container.installManager.packageInstalled.collect { pkg ->
                io.candy.tick.ui.common.invalidateAppIconCache(pkg)
                val prefs = container.appStateStore.state.value.settings.storePrefs
                if (prefs.isActive) {
                    runQuietly {
                        val scan = container.installedAppCache.refresh(prefs.includeSystemApps)
                        container.storeUpdateChecker.reconcileInstalledApps(scan)
                    }
                }
            }
        }
        container.appScope.launch(Dispatchers.IO) {
            container.appStateStore.awaitLoaded()
            container.installManager.packageRemoved.collect { pkg ->
                runQuietly {
                    io.candy.tick.ui.common.invalidateAppIconCache(pkg)
                    if (container.storeUpdateChecker.removePackage(pkg)) {
                        container.existingStoreDownloads()?.onPackageUninstalled(pkg)
                    }
                    val prefs = container.appStateStore.state.value.settings.storePrefs
                    if (prefs.isActive) container.installedAppCache.refresh(prefs.includeSystemApps)
                }
            }
        }
        container.appScope.launch(Dispatchers.IO) {
            container.appStateStore.awaitLoaded()
            combine(
                container.appStateStore.state.map { Triple(it.settings.notificationsEnabled, it.settings.storePrefs, it.storeState) }
                    .distinctUntilChanged(),
                container.installedAppCache.scan,
            ) { _, _ -> Unit }.collect {
                runQuietly {
                    Notifications.reconcileStoreSummary(this@CandyTickApp, container.appStateStore.state, container.installedAppCache.scan)
                }
            }
        }
        // 关闭「更新通知」总开关时立即撤下仓库更新与自更新残留通知（下载完成与商店汇总已由各自监听即时处理）
        container.appScope.launch(Dispatchers.IO) {
            container.appStateStore.awaitLoaded()
            container.appStateStore.state
                .map { it.settings.notificationsEnabled }
                .distinctUntilChanged()
                .filter { !it }
                .collect {
                    runQuietly {
                        Notifications.reconcileRepoNotifications(this@CandyTickApp, container.appStateStore.state.value)
                        Notifications.cancelSelfUpdateReady(this@CandyTickApp)
                    }
                }
        }
        // 「每次打开应用」同步：前后台切换计数，0→1 即回到前台（冷/热启动都覆盖）
        container.appScope.launch(Dispatchers.IO) {
            container.appStateStore.awaitLoaded()
            visible.filter { it }.collect {
                runQuietly { container.syncScheduler.maybeSyncOnOpen(container.appStateStore.state.value.settings) }
                runQuietly {
                    Notifications.reconcileRepoNotifications(this@CandyTickApp, container.appStateStore.state.value)
                }
                val prefs = container.appStateStore.state.value.settings.storePrefs
                if (prefs.isActive) {
                    runQuietly {
                        val scan = container.installedAppCache.refreshIfStale(prefs.includeSystemApps)
                        container.storeUpdateChecker.reconcileInstalledApps(scan)
                        container.existingStoreDownloads()?.reconcileFiles()
                    }
                }
            }
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (++startedActivities == 1) visible.value = true
            }

            override fun onActivityStopped(activity: Activity) {
                if (--startedActivities == 0) {
                    visible.value = false
                    // 延迟到真正退后台（非旋转/改语言/深浅模式重建）且无进行中下载时再切换桌面图标，
                    // 避免前台禁用 activity-alias 触发系统杀进程闪退，且不打断后台 APK 下载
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
            // 不在后台即时切换桌面图标别名：部分 ROM（如 OriginOS）会在桌面入口别名变化时强杀应用进程，
            // 导致后台切深浅色后回到应用变成冷启动（表现为闪退并回到首页）。
            // 「跟随系统」图标改为下次使用后退到后台时（onActivityStopped → syncLauncherIcon）再同步。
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
    }

    /** 把系统记录的最近 5 次进程退出原因写入 exit.log（每次启动覆盖，仅作排障参考） */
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
