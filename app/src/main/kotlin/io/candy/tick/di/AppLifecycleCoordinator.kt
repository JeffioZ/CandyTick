package io.candy.tick.di

import android.content.Context
import android.util.Log
import io.candy.tick.R
import io.candy.tick.core.data.ColdStartAppearance
import io.candy.tick.data.DiagnosticLog
import io.candy.tick.data.Notifications
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.invalidateAppIconCache
import io.candy.tick.util.forAppLanguage
import io.candy.tick.util.runQuietly
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 应用级生命周期与后台状态协调器（从 CandyTickApp.onCreate 抽离）：
 * 统一编排冷启动预热、L1 首帧外观双写、损坏重置提示、通知对账、同步排程与商店本机应用扫描。
 */
class AppLifecycleCoordinator(
    private val appContext: Context,
    private val container: AppContainer,
    private val visible: StateFlow<Boolean>,
) {
    fun start(
        crashDirLazy: Lazy<File>,
        onRecordProcessExitReasons: (File) -> Unit,
    ) {
        val scope = container.appScope
        val ioDispatcher = container.dispatcherProvider.io

        // 1. 后台初始化诊断日志与进程退出原因记录
        scope.launch(ioDispatcher) {
            runQuietly {
                DiagnosticLog.init(appContext.cacheDir)
                onRecordProcessExitReasons(crashDirLazy.value)
            }
        }

        // 2. 状态损坏重置提示
        scope.launch {
            container.appStateStore.corruptResetNotices.collect {
                runQuietly {
                    val localized = appContext.forAppLanguage(
                        container.appStateStore.state.value.settings.language,
                    )
                    Feedback.show(
                        localized.getString(R.string.state_corrupt_notice),
                        isError = true,
                        durationMs = 6_000L,
                        errorCode = "E-STATE",
                    )
                }
            }
        }

        // 3. 同步 L1 首帧极速外观配置（确保下次冷启动主线程 < 1ms 零重 IO）
        scope.launch(ioDispatcher) {
            container.appStateStore.awaitLoaded()
            container.appStateStore.state
                .map { st ->
                    ColdStartAppearance(
                        themeModeName = st.settings.themeMode.name,
                        dynamicColor = st.settings.dynamicColor,
                        glassEffect = st.settings.glassEffect,
                        language = st.settings.language,
                    )
                }
                .distinctUntilChanged()
                .collect { appearance ->
                    runQuietly { container.coldStartAppearanceStore.write(appearance) }
                }
        }

        // 4. 仓库下载通知对账
        scope.launch(ioDispatcher) {
            val store = container.appStateStore
            store.awaitLoaded()
            store.state.map { state -> if (state.settings.notificationsEnabled) state.repos else emptyList() }
                .distinctUntilChanged()
                .map { repos -> repos.mapNotNull { repo -> repo.downloadedApk?.let { repo.id to it.fileName } } }
                .distinctUntilChanged()
                .collect {
                    runCatching { Notifications.reconcileRepoDownloads(appContext, store.state) }
                        .onFailure { Log.w(TAG, "reconcileRepoDownloads failed", it) }
                }
        }

        // 5. 孤儿 APK 回收与启动期延后迁移落盘
        scope.launch(ioDispatcher) {
            container.appStateStore.awaitLoaded()
            container.appStateStore.flushStartupPersist()
            val restored = container.appStateStore.state.value
            runQuietly {
                container.cacheManager.cleanStaleFiles(restored, container.appStateStore.corruptReset)
                container.repoRepository.clearMissingDownloads()
            }
        }

        // 6. 定时后台同步排程
        scope.launch(ioDispatcher) {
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
                        Log.w("SyncScheduler", "Could not apply sync settings", e)
                    }
                }
        }

        // 7. 预热本机已装应用快照
        scope.launch(ioDispatcher) {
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

        // 8. 监听本机应用安装与卸载事件
        scope.launch(ioDispatcher) {
            container.appStateStore.awaitLoaded()
            container.installManager.packageInstalled.collect { pkg ->
                invalidateAppIconCache(pkg)
                val prefs = container.appStateStore.state.value.settings.storePrefs
                if (prefs.isActive) {
                    runQuietly {
                        val scan = container.installedAppCache.refresh(prefs.includeSystemApps)
                        container.storeUpdateChecker.reconcileInstalledApps(scan)
                    }
                }
            }
        }
        scope.launch(ioDispatcher) {
            container.appStateStore.awaitLoaded()
            container.installManager.packageRemoved.collect { pkg ->
                runQuietly {
                    invalidateAppIconCache(pkg)
                    if (container.storeUpdateChecker.removePackage(pkg)) {
                        container.existingStoreDownloads()?.onPackageUninstalled(pkg)
                    }
                    val prefs = container.appStateStore.state.value.settings.storePrefs
                    if (prefs.isActive) container.installedAppCache.refresh(prefs.includeSystemApps)
                }
            }
        }

        // 9. 商店更新汇总通知 & 通知总开关关闭撤回
        scope.launch(ioDispatcher) {
            container.appStateStore.awaitLoaded()
            combine(
                container.appStateStore.state.map { Triple(it.settings.notificationsEnabled, it.settings.storePrefs, it.storeState) }
                    .distinctUntilChanged(),
                container.installedAppCache.scan,
            ) { _, _ -> Unit }.collect {
                runQuietly {
                    Notifications.reconcileStoreSummary(appContext, container.appStateStore.state, container.installedAppCache.scan)
                }
            }
        }
        scope.launch(ioDispatcher) {
            container.appStateStore.awaitLoaded()
            container.appStateStore.state
                .map { it.settings.notificationsEnabled }
                .distinctUntilChanged()
                .filter { !it }
                .collect {
                    runQuietly {
                        Notifications.reconcileRepoNotifications(appContext, container.appStateStore.state.value)
                        Notifications.cancelSelfUpdateReady(appContext)
                    }
                }
        }

        // 10. 回到前台同步与对账
        scope.launch(ioDispatcher) {
            container.appStateStore.awaitLoaded()
            visible.filter { it }.collect {
                runQuietly { container.syncScheduler.maybeSyncOnOpen(container.appStateStore.state.value.settings) }
                runQuietly { Notifications.reconcileRepoNotifications(appContext, container.appStateStore.state.value) }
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
    }

    private companion object {
        const val TAG = "AppLifecycleCoordinator"
    }
}
