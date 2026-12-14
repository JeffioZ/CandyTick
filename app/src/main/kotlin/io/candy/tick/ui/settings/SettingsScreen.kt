package io.candy.tick.ui.settings

import io.candy.tick.util.runQuietly
import androidx.compose.foundation.layout.fillMaxWidth
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalCandySemanticColors

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.model.MeteredDownloadPolicy
import io.candy.tick.data.model.ThemeMode
import io.candy.tick.data.Notifications
import io.candy.tick.data.SelfUpdater
import io.candy.tick.ui.common.ScrollToTopTitle
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.TopBarActionRow
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.util.VersionCompare
import io.candy.tick.util.forAppLanguage
import io.candy.tick.util.openAppSettings
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector

private const val REPO_URL = "https://github.com/JeffioZ/CandyTick"

/** 「数据」分组在 LazyColumn 的条目序号（appearance/sources/sync/appupdate 之后的第 5 项）；增删分组时同步 */
private const val DATA_GROUP_INDEX = 5

@Composable
fun SettingsScreen(
    onBack: (() -> Unit)? = null,
    autoOpenImport: Boolean = false,
    autoOpenToken: Boolean = false,
    importTriggerNonce: Int = 0,
    tokenTriggerNonce: Int = 0,
    reselectSignal: Int = 0,
    onOpenStoreSettings: () -> Unit = {},
    onOpenLicenses: () -> Unit = {},
    extraBottomPadding: Dp = 0.dp,
) {
    val app = LocalContext.current.applicationContext as CandyTickApp
    val vm: SettingsViewModel = viewModel {
        SettingsViewModel(
            repository = app.container.repoRepository,
            githubApi = app.container.githubApi,
            selfUpdater = app.container.selfUpdater,
            cacheManager = app.container.cacheManager,
            reconcileStoreDownloads = { app.container.storeDownloadHost.reconcileFiles() },
            translationKeyStore = app.container.translationKeyStore,
            translator = app.container.translator,
            clearExtraMemoryCaches = {
                app.container.clearStoreIndexMemoryCaches()
                io.candy.tick.ui.detail.clearDetailHistoryCache()
            },
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val cacheState by vm.cacheState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // 空态「导入已有订阅」直达时首帧直接落在数据分组，省掉入场转场中途的跳滚重排
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (autoOpenImport) DATA_GROUP_INDEX else 0,
    )
    val motionEnabled = rememberMotionEnabled()
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    var showTokenDialog by rememberSaveable { mutableStateOf(false) }
    var tokenVisible by rememberSaveable { mutableStateOf(false) }
    var showCloudRulesSheet by rememberSaveable { mutableStateOf(false) }
    var showSnapshotBackupSheet by rememberSaveable { mutableStateOf(false) }
    var showReloadAppsConfirm by rememberSaveable { mutableStateOf(false) }
    val inspectPrefs by app.container.inspectPrefsStore.state.collectAsStateWithLifecycle()

    fun applyApkAnalyticsAlias(enabled: Boolean) {
        runCatching {
            val cn = android.content.ComponentName(context.packageName, "${context.packageName}.ApkAnalyticsAlias")
            val newState = if (enabled) {
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            context.packageManager.setComponentEnabledSetting(
                cn,
                newState,
                android.content.pm.PackageManager.DONT_KILL_APP,
            )
        }
    }

    val snapExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        app.container.appScope.launch {
            runCatching {
                val payload = app.container.snapshotDatabase.exportBackupJson()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open output stream")
                }
            }.onSuccess {
                Feedback.show(resources.getString(R.string.settings_snap_backup_export_ok))
            }.onFailure {
                Feedback.show(resources.getString(R.string.settings_snap_backup_export_fail), isError = true)
            }
        }
    }
    val snapImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        app.container.appScope.launch {
            val result = runCatching {
                val raw = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Cannot open input stream")
                }
                app.container.snapshotDatabase.importBackupJson(raw).getOrThrow()
            }
            result.onSuccess { count ->
                Feedback.show(resources.getString(R.string.settings_snap_backup_import_ok, count))
            }.onFailure {
                Feedback.show(resources.getString(R.string.settings_snap_backup_import_fail), isError = true)
            }
        }
    }

    // 权限状态与崩溃日志：首帧不在主线程跑同步 Binder IPC / 磁盘查询，统一放 IO 异步刷新，
    // 并在从系统设置返回（后续 ON_RESUME）时同步更新。
    var installPermGranted by remember { mutableStateOf(true) }
    var notifGranted by remember { mutableStateOf(true) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        scope.launch {
            notifGranted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                Notifications.canNotify(app)
            }
        }
    }
    var crashLogPresent by remember { mutableStateOf(false) }
    suspend fun refreshSystemStatus() {
        val (installOk, notifOk, hasCrash) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            Triple(
                app.container.installManager.canRequestInstalls(),
                Notifications.canNotify(app),
                vm.crashLogBytes() > 0L,
            )
        }
        installPermGranted = installOk
        notifGranted = notifOk
        crashLogPresent = hasCrash
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var skipInitialResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (skipInitialResume) {
                    skipInitialResume = false
                    return@LifecycleEventObserver
                }
                scope.launch { refreshSystemStatus() }
                vm.refreshCacheScan()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        refreshSystemStatus()
        vm.refreshCacheScan()
        vm.refreshRateLimit()
    }
    var lastHandledReselect by rememberSaveable { mutableIntStateOf(reselectSignal) }
    LaunchedEffect(reselectSignal) {
        if (reselectSignal > lastHandledReselect) {
            lastHandledReselect = reselectSignal
            listState.scrollToTop(motionEnabled)
        }
    }
    // rememberSaveable：空态「导入直达」拉起后旋转屏幕浮层不丢（此前 remember 旋转即关）
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var showCrashLogDialog by rememberSaveable { mutableStateOf(false) }
    var crashLogSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var showDiagnosticLogDialog by rememberSaveable { mutableStateOf(false) }
    var diagnosticLogSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var diagnosticLogEventCount by rememberSaveable { mutableIntStateOf(0) }
    var showCacheCleanup by rememberSaveable { mutableStateOf(false) }
    var showResetDefaultsSheet by rememberSaveable { mutableStateOf(false) }
    var showTranslationSheet by rememberSaveable { mutableStateOf(false) }
    var showHelpFaqSheet by rememberSaveable { mutableStateOf(false) }
    val customizedSettingsCount = remember(state.settings, inspectPrefs) {
        val inspectDiffCount = buildList {
            val def = io.candy.tick.inspect.InspectPrefs()
            if (inspectPrefs.rulesRepoKey != def.rulesRepoKey) add(1)
            if (inspectPrefs.rulesAutoUpdate != def.rulesAutoUpdate) add(1)
            if (inspectPrefs.apkAnalyticsEnabled != def.apkAnalyticsEnabled) add(1)
            if (inspectPrefs.snapshotKeepKey != def.snapshotKeepKey) add(1)
            if (inspectPrefs.snapshotAutoRemoveThreshold != def.snapshotAutoRemoveThreshold) add(1)
            if (inspectPrefs.isAppearanceCustomized) add(1)
            if (inspectPrefs.isFilterCustomized) add(1)
            if (inspectPrefs.isSortCustomized) add(1)
            if (inspectPrefs.isSnapshotOptionsCustomized) add(1)
        }.size
        state.settings.customizedPreferenceCount() + inspectDiffCount
    }
    val hasCustomizedSettings = remember(state.settings, inspectPrefs, customizedSettingsCount) {
        customizedSettingsCount > 0 ||
            state.settings != state.settings.restoredToDefaults() ||
            inspectPrefs != io.candy.tick.inspect.InspectPrefs()
    }
    val hasTranslationKey by app.container.translator.isConfigured.collectAsStateWithLifecycle()
    // 空态「导入已有订阅」直达：等页面滑入转场落稳（miuix-nav 仅在落定栈顶时进入 RESUMED）再拉起浮层
    var importAutoOpened by rememberSaveable { mutableStateOf(false) }
    if (autoOpenImport && !importAutoOpened) {
        val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
        val entrySettled = lifecycleState == Lifecycle.State.RESUMED
        LaunchedEffect(entrySettled) {
            if (!entrySettled) return@LaunchedEffect
            showImportDialog = true
            // 消费标记最后落：先置位时若此刻进程被杀/组合销毁，恢复后标记已 true 而浮层未开——直达静默失效
            importAutoOpened = true
        }
    }
    var lastHandledImportNonce by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(importTriggerNonce) {
        if (importTriggerNonce > lastHandledImportNonce) {
            listState.scrollToItem(DATA_GROUP_INDEX)
            // 等底栏 Tab 淡入转场（Motion.MICRO）落定后再弹浮层，避免切页与遮罩撞车
            if (motionEnabled) kotlinx.coroutines.delay(io.candy.tick.ui.common.Motion.MICRO.toLong())
            showImportDialog = true
            lastHandledImportNonce = importTriggerNonce
        }
    }
    var tokenAutoOpened by rememberSaveable { mutableStateOf(false) }
    if (autoOpenToken && !tokenAutoOpened) {
        val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
        val entrySettled = lifecycleState == Lifecycle.State.RESUMED
        LaunchedEffect(entrySettled) {
            if (!entrySettled) return@LaunchedEffect
            vm.resetTokenDraft()
            tokenVisible = false
            showTokenDialog = true
            tokenAutoOpened = true
        }
    }
    var lastHandledTokenNonce by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(tokenTriggerNonce) {
        if (tokenTriggerNonce > lastHandledTokenNonce) {
            if (motionEnabled) kotlinx.coroutines.delay(io.candy.tick.ui.common.Motion.MICRO.toLong())
            vm.resetTokenDraft()
            tokenVisible = false
            showTokenDialog = true
            lastHandledTokenNonce = tokenTriggerNonce
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val text = vm.exportSubscriptions()
            if (text == null) {
                Feedback.show(resources.getString(R.string.export_unavailable), isError = true, errorCode = "E-EXPORT")
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                try {
                    // 覆盖已有文件时优先用 "wt" 截断，避免旧文件尾部字节残留导致 JSON 损坏
                    val stream = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri)
                    stream?.bufferedWriter(Charsets.UTF_8)?.use { it.write(text) } != null
                } catch (_: java.io.IOException) { false }
                catch (_: SecurityException) { false }
            }
            if (saved) Feedback.show(resources.getString(R.string.export_saved))
            else Feedback.show(resources.getString(R.string.export_save_failed), isError = true, errorCode = "E-EXPORT")
        }
    }

    suspend fun buildDiagnosticReport(): String = withContext(Dispatchers.IO) {
        val appState = app.container.appStateStore.state.value
        io.candy.tick.data.DiagnosticLog.exportReport(
            appVersion = state.localVersion,
            repoCount = appState.repos.size,
            storeEnabled = appState.settings.storePrefs.enabled,
            enabledStores = appState.settings.storePrefs.enabledStores,
        )
    }

    val diagnosticLogExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val content = buildDiagnosticReport()
            val saved = withContext(Dispatchers.IO) {
                try {
                    val stream = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri)
                    stream?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) } != null
                } catch (_: java.io.IOException) { false }
                catch (_: SecurityException) { false }
            }
            if (saved) Feedback.show(resources.getString(R.string.diagnostic_log_saved))
            else Feedback.show(resources.getString(R.string.diagnostic_log_save_failed), isError = true, errorCode = "E-DIAG")
        }
    }

    val crashLogExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val content = vm.readCrashLog()
            if (content.isNullOrEmpty()) {
                crashLogPresent = false
                Feedback.show(resources.getString(R.string.crash_log_empty))
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                try {
                    val stream = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri)
                    stream?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) } != null
                } catch (_: java.io.IOException) { false }
                catch (_: SecurityException) { false }
            }
            if (saved) Feedback.show(resources.getString(R.string.crash_log_saved))
            else Feedback.show(resources.getString(R.string.crash_log_save_failed), isError = true, errorCode = "E-CRASH")
        }
    }

    suspend fun share(text: String, backup: Boolean) {
        try {
            shareSettingsText(context, text, backup)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Feedback.show(resources.getString(R.string.share_unavailable), isError = true, errorCode = "E-SHARE")
        }
    }

    var checkingCache by remember { mutableStateOf(false) }

    fun openCacheCleanupSheet() {
        if (showCacheCleanup || checkingCache || cacheState.cleaning) return
        checkingCache = true
        scope.launch {
            try {
                val scan = vm.scanCacheNow()
                if (scan.totalBytes <= 0L) {
                    Feedback.show(resources.getString(R.string.settings_cache_empty))
                } else {
                    showCacheCleanup = true
                }
            } finally {
                checkingCache = false
            }
        }
    }

    fun openCrashLogSheet() {
        scope.launch {
            val bytes = vm.crashLogBytes()
            crashLogPresent = bytes > 0L
            if (bytes <= 0L) {
                Feedback.show(resources.getString(R.string.crash_log_empty))
            } else {
                crashLogSizeBytes = bytes
                showCrashLogDialog = true
            }
        }
    }

    val links = rememberExternalUriHandler()
    val glassEnabled = LocalGlassEffectEnabled.current
    val topBackdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
    val isListScrolled by remember { androidx.compose.runtime.derivedStateOf { listState.isScrolledPastTop } }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            val scrollToTopAction: () -> Unit = { scope.launch { listState.scrollToTop(motionEnabled) } }
            if (onBack != null) {
                SecondaryScrollToTopBar(
                    title = stringResource(R.string.settings_title),
                    onBack = onBack,
                    onTitleClick = scrollToTopAction,
                    backdrop = topBackdrop,
                    isContentScrolled = isListScrolled,
                )
            } else if (glassEnabled && topBackdrop != null) {
                GlassTopAppBar(
                    title = "",
                    isContentScrolled = isListScrolled,
                    expandable = false,
                    progressiveBlur = true,
                    backdrop = topBackdrop,
                    bandBrush = GlassTopAppBarDefaults.bandBrush(MiuixTheme.colorScheme.background),
                    navigationIcon = {
                        androidx.compose.foundation.layout.Row(
                            modifier = Modifier.padding(start = 4.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            ScrollToTopTitle(
                                text = stringResource(R.string.settings_title),
                                onClick = scrollToTopAction,
                            )
                        }
                    },
                )
            } else {
                SmallTopAppBar(
                    title = "",
                    color = MiuixTheme.colorScheme.background,
                    actions = {
                        TopBarActionRow(minimum = 48.dp) {
                            ScrollToTopTitle(
                                text = stringResource(R.string.settings_title),
                                modifier = Modifier.weight(1f),
                                onClick = scrollToTopAction,
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            overscrollEffect = null,
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(topBackdrop)
                .background(MiuixTheme.colorScheme.background)
                .overScrollVertical(isEnabled = { motionEnabled })
                .scrollEndHaptic()
                .candyScrollBar(
                    state = listState,
                    trackPadding = androidx.compose.foundation.layout.PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + extraBottomPadding,
                    ),
                )
                .then(
                    if (topBackdrop == null) {
                        Modifier.topEdgeFeather(
                            progress = { topFeatherProgress(listState) },
                            topOffset = padding.calculateTopPadding(),
                        )
                    } else {
                        Modifier
                    },
                ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = CandySpacing.ScreenHorizontal,
                end = CandySpacing.ScreenHorizontal,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + extraBottomPadding,
            ),
        ) {
            // ── 外观 ──
            item(key = "appearance") {
            SettingsGroup(title = stringResource(R.string.settings_appearance), topPadding = 12.dp) {
                val langEntries = listOf("", "zh", "en")
                val langSpinnerItems = langEntries.map { lang ->
                    DropdownItem(text = languageLabel(lang))
                }
                CandyDropdownRow(
                    title = stringResource(R.string.settings_language),
                    items = langSpinnerItems,
                    selectedIndex = langEntries.indexOf(state.settings.language).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val picked = langEntries.getOrNull(idx) ?: return@CandyDropdownRow
                        if (picked != state.settings.language) vm.setLanguage(picked)
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_globe),
                )
                RowDivider()
                val themeEntries = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
                val themeSpinnerItems = themeEntries.map { mode ->
                    DropdownItem(text = themeModeLabel(mode))
                }
                CandyDropdownRow(
                    title = stringResource(R.string.settings_theme_mode),
                    items = themeSpinnerItems,
                    selectedIndex = themeEntries.indexOf(state.settings.themeMode).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val picked = themeEntries.getOrNull(idx) ?: return@CandyDropdownRow
                        if (picked != state.settings.themeMode) vm.setThemeMode(picked)
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_theme),
                )
                RowDivider()
                val iconEntries = listOf(
                    io.candy.tick.data.model.AppIconMode.LIGHT,
                    io.candy.tick.data.model.AppIconMode.DARK,
                    io.candy.tick.data.model.AppIconMode.SYSTEM,
                )
                val iconSpinnerItems = iconEntries.map { mode ->
                    DropdownItem(text = appIconModeLabel(mode))
                }
                CandyDropdownRow(
                    title = stringResource(R.string.settings_app_icon),
                    items = iconSpinnerItems,
                    selectedIndex = iconEntries.indexOf(state.settings.appIconMode).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val picked = iconEntries.getOrNull(idx) ?: return@CandyDropdownRow
                        if (picked != state.settings.appIconMode) {
                            // 仅落盘偏好并提示，实际组件切换延迟到退回后台时执行（避免前台禁用 alias 触发系统杀进程）
                            vm.setAppIconMode(picked)
                            Feedback.show(resources.getString(R.string.app_icon_switched))
                        }
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_app_icon),
                )
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    RowDivider()
                    val dynamicMotion = io.candy.tick.ui.common.rememberMotionEnabled()
                    var visualDynamic by remember { mutableStateOf(state.settings.dynamicColor) }
                    LaunchedEffect(state.settings.dynamicColor) {
                        visualDynamic = state.settings.dynamicColor
                    }
                    var dynamicJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
                    val latestDynamic by androidx.compose.runtime.rememberUpdatedState(state.settings.dynamicColor)
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        onDispose {
                            dynamicJob?.cancel()
                            if (visualDynamic != latestDynamic) vm.setDynamicColor(visualDynamic)
                        }
                    }
                    SwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        summary = stringResource(R.string.settings_dynamic_color_summary),
                        checked = visualDynamic,
                        icon = ImageVector.vectorResource(R.drawable.ic_palette),
                        onChange = { next ->
                            visualDynamic = next
                            dynamicJob?.cancel()
                            dynamicJob = scope.launch {
                                if (dynamicMotion) kotlinx.coroutines.delay(120L)
                                vm.setDynamicColor(next)
                            }
                        },
                    )
                }
                if (io.candy.tick.ui.theme.isGlassEffectSupported()) {
                    RowDivider()
                    val glassMotion = io.candy.tick.ui.common.rememberMotionEnabled()
                    var visualGlass by remember { mutableStateOf(state.settings.glassEffect) }
                    LaunchedEffect(state.settings.glassEffect) {
                        visualGlass = state.settings.glassEffect
                    }
                    var glassJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
                    val latestGlass by androidx.compose.runtime.rememberUpdatedState(state.settings.glassEffect)
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        onDispose {
                            glassJob?.cancel()
                            if (visualGlass != latestGlass) vm.setGlassEffect(visualGlass)
                        }
                    }
                    SwitchRow(
                        title = stringResource(R.string.settings_glass_effect),
                        summary = stringResource(R.string.settings_glass_effect_summary),
                        checked = visualGlass,
                        icon = ImageVector.vectorResource(R.drawable.ic_star),
                        onChange = { next ->
                            visualGlass = next
                            glassJob?.cancel()
                            glassJob = scope.launch {
                                if (glassMotion) kotlinx.coroutines.delay(120L)
                                vm.setGlassEffect(next)
                            }
                        },
                    )
                }
            }
            }

            // ── 数据源与服务（多商店、GitHub 令牌、翻译服务，与同步调度拆分保持每组 ≤4 项）──
            item(key = "sources") {
            SettingsGroup(title = stringResource(R.string.settings_sources_and_services)) {
                SettingRow(
                    title = stringResource(R.string.store_settings_title),
                    summary = stringResource(R.string.store_settings_entry_summary),
                    value = if (!state.settings.storePrefs.isActive) {
                        stringResource(R.string.store_settings_off)
                    } else {
                        stringResource(R.string.store_settings_enabled_count, state.settings.storePrefs.enabledStores.size)
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_store),
                    onClick = onOpenStoreSettings,
                )
                RowDivider()
                val rulesRevision by app.container.rulesDatabase.revision.collectAsStateWithLifecycle()
                val rulesSyncing by app.container.rulesUpdater.syncing.collectAsStateWithLifecycle()
                val rulesStatus by androidx.compose.runtime.produceState(
                    initialValue = io.candy.tick.inspect.RulesStatus(0, 0, "", false),
                    key1 = showCloudRulesSheet,
                    key2 = inspectPrefs.rulesRepoKey,
                    key3 = rulesRevision,
                ) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        app.container.rulesDatabase.status()
                    }
                }
                SettingRow(
                    title = stringResource(R.string.settings_cloud_rules_title),
                    summary = stringResource(R.string.settings_cloud_rules_entry_summary),
                    value = when {
                        rulesSyncing -> stringResource(R.string.settings_cloud_rules_syncing_short)
                        rulesStatus.hasLocalDb -> "${inspectPrefs.rulesRepo.displayName} · v${rulesStatus.dataVersion}"
                        else -> stringResource(R.string.settings_cloud_rules_not_downloaded)
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_inspect),
                    onClick = { showCloudRulesSheet = true },
                )
                RowDivider()
                val rateLimit = state.rateLimit
                val tokenSummary = when {
                    state.tokenRejected -> stringResource(R.string.token_quota_rejected_short)
                    rateLimit != null -> stringResource(
                        R.string.token_quota_summary,
                        rateLimit.used,
                        rateLimit.remaining,
                        rateLimit.limit,
                    )
                    else -> stringResource(R.string.settings_token_hint_short)
                }
                val tokenValue = when {
                    !state.settings.githubToken.isNullOrBlank() && !state.settings.githubUsername.isNullOrBlank() ->
                        "@${state.settings.githubUsername}"
                    !state.settings.githubToken.isNullOrBlank() -> stringResource(R.string.token_set)
                    else -> stringResource(R.string.token_unset)
                }
                SettingRow(
                    title = stringResource(R.string.settings_token_row),
                    summary = tokenSummary,
                    value = tokenValue,
                    icon = ImageVector.vectorResource(R.drawable.ic_lock),
                    iconTone = if (state.tokenRejected) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                    onClick = {
                        vm.resetTokenDraft()
                        tokenVisible = false
                        showTokenDialog = true
                    },
                )
                RowDivider()
                val transCfg = state.settings.translationConfig
                val transValue = if (hasTranslationKey) {
                    translationProviderLabel(transCfg.providerId)
                } else {
                    stringResource(R.string.token_unset)
                }
                val transSummary = if (hasTranslationKey && transCfg.model.isNotBlank()) {
                    transCfg.model
                } else {
                    stringResource(R.string.settings_translation_summary_unset)
                }
                SettingRow(
                    title = stringResource(R.string.settings_translation_row),
                    summary = transSummary,
                    value = transValue,
                    icon = ImageVector.vectorResource(R.drawable.ic_translate),
                    onClick = { showTranslationSheet = true },
                )
            }
            }

            // ── 应用分析与快照 ──
            item(key = "inspect") {
            SettingsGroup(title = stringResource(R.string.settings_inspect_group)) {
                SwitchRow(
                    title = stringResource(R.string.settings_apk_analytics_title),
                    summary = stringResource(R.string.settings_apk_analytics_summary),
                    checked = inspectPrefs.apkAnalyticsEnabled,
                    icon = ImageVector.vectorResource(R.drawable.ic_package),
                    onChange = { enabled ->
                        app.container.inspectPrefsStore.update { it.copy(apkAnalyticsEnabled = enabled) }
                        applyApkAnalyticsAlias(enabled)
                    },
                )
                RowDivider()
                val keepModes = listOf(
                    io.candy.tick.inspect.SnapshotKeepMode.ASK,
                    io.candy.tick.inspect.SnapshotKeepMode.KEEP,
                    io.candy.tick.inspect.SnapshotKeepMode.DISCARD,
                )
                val keepItems = listOf(
                    DropdownItem(text = stringResource(R.string.settings_snap_keep_ask)),
                    DropdownItem(text = stringResource(R.string.settings_snap_keep_keep)),
                    DropdownItem(text = stringResource(R.string.settings_snap_keep_discard)),
                )
                CandyDropdownRow(
                    title = stringResource(R.string.settings_snap_keep_title),
                    items = keepItems,
                    selectedIndex = keepModes.indexOf(inspectPrefs.snapshotKeepMode).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val picked = keepModes.getOrNull(idx) ?: return@CandyDropdownRow
                        app.container.inspectPrefsStore.update { it.copy(snapshotKeepKey = picked.key) }
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_save),
                )
                RowDivider()
                SettingRow(
                    title = stringResource(R.string.settings_snap_backup_title),
                    summary = stringResource(R.string.settings_snap_backup_summary),
                    icon = ImageVector.vectorResource(R.drawable.ic_import),
                    onClick = { showSnapshotBackupSheet = true },
                )
                RowDivider()
                SettingRow(
                    title = stringResource(R.string.settings_reload_apps_title),
                    summary = stringResource(R.string.settings_reload_apps_summary),
                    icon = ImageVector.vectorResource(R.drawable.ic_refresh),
                    onClick = { showReloadAppsConfirm = true },
                )
            }
            }

            // ── 同步与通知（通知 = 同步的结果输出）──
            item(key = "sync") {
            SettingsGroup(title = stringResource(R.string.settings_sync_and_notify)) {
                val freqEntries = io.candy.tick.data.model.SyncFrequency.entries
                val freqSpinnerItems = freqEntries.map { freq ->
                    DropdownItem(text = frequencyLabel(freq))
                }
                CandyDropdownRow(
                    title = stringResource(R.string.settings_sync_frequency),
                    items = freqSpinnerItems,
                    selectedIndex = freqEntries.indexOf(state.settings.syncFrequency).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        freqEntries.getOrNull(idx)?.let(vm::setSyncFrequency)
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_timer),
                )
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_sync_wifi_only),
                    summary = stringResource(R.string.settings_sync_wifi_only_summary),
                    checked = state.settings.wifiOnly,
                    icon = ImageVector.vectorResource(R.drawable.ic_wifi),
                    onChange = vm::setWifiOnly,
                )
                RowDivider()
                // 通知 = 同步的结果输出，并入同步组（原孤组收敛）
                SwitchRow(
                    title = stringResource(R.string.settings_notifications),
                    checked = state.settings.notificationsEnabled,
                    icon = ImageVector.vectorResource(R.drawable.ic_bell),
                    onChange = { enabled ->
                        vm.setNotifications(enabled)
                        if (enabled && !notifGranted && android.os.Build.VERSION.SDK_INT >= 33 &&
                            androidx.core.content.ContextCompat.checkSelfPermission(
                                app,
                                android.Manifest.permission.POST_NOTIFICATIONS,
                            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            scope.launch(Dispatchers.IO) { Notifications.markPermissionPrompted(app) }
                            notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
                RowDivider()
                // 通知权限 = 通知开关的先决条件：开启更新通知但缺系统权限时给语义提示，点按直达系统通知设置
                val notifPermissionMissing = state.settings.notificationsEnabled && !notifGranted
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_shield),
                    iconTone = if (notifPermissionMissing) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                    title = stringResource(R.string.settings_perm_notifications),
                    summary = if (notifPermissionMissing) {
                        stringResource(R.string.settings_perm_notifications_missing)
                    } else null,
                    value = permText(notifGranted),
                    onClick = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        if (!context.openAppSettings(intent)) {
                            Feedback.show(resources.getString(R.string.system_settings_unavailable), isError = true, errorCode = "E-SYS")
                        }
                    },
                )
            }
            }

            // ── 自动更新：纯偏好开关（检查行动已并入「关于」的版本行）──
            item(key = "appupdate") {
            SettingsGroup(title = stringResource(R.string.settings_app_updates)) {
                SwitchRow(
                    title = stringResource(R.string.settings_self_update_check),
                    checked = state.settings.selfUpdateCheck,
                    icon = ImageVector.vectorResource(R.drawable.ic_refresh),
                    onChange = vm::setSelfUpdateCheck,
                )
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_self_update_download),
                    checked = state.settings.canAutoDownloadUpdate,
                    enabled = state.settings.selfUpdateCheck,
                    summary = if (state.settings.selfUpdateCheck) null else
                        stringResource(R.string.settings_self_update_download_requires_check),
                    onChange = vm::setSelfUpdateDownload,
                    icon = ImageVector.vectorResource(R.drawable.ic_download),
                )
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_auto_install),
                    checked = state.settings.autoInstallDownload,
                    onChange = vm::setAutoInstallDownload,
                    summary = stringResource(R.string.settings_auto_install_summary),
                    icon = ImageVector.vectorResource(R.drawable.ic_package),
                )
                RowDivider()
                val meteredPolicies = listOf(
                    Triple(MeteredDownloadPolicy.ALWAYS_ALLOW, R.string.store_metered_always_allow, R.string.store_metered_always_allow_desc),
                    Triple(MeteredDownloadPolicy.OVER_50MB, R.string.store_metered_over_50, R.string.store_metered_over_50_desc),
                    Triple(MeteredDownloadPolicy.OVER_200MB, R.string.store_metered_over_200, R.string.store_metered_over_200_desc),
                    Triple(MeteredDownloadPolicy.ALWAYS_ASK, R.string.store_metered_always_ask, R.string.store_metered_always_ask_desc),
                )
                val meteredSpinnerItems = meteredPolicies.map { (_, labelRes, descRes) ->
                    DropdownItem(
                        text = stringResource(labelRes),
                        summary = stringResource(descRes),
                    )
                }
                CandyDropdownRow(
                    title = stringResource(R.string.store_metered_title),
                    items = meteredSpinnerItems,
                    selectedIndex = meteredPolicies.indexOfFirst { it.first == state.settings.storePrefs.meteredDownloadPolicy }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        meteredPolicies.getOrNull(idx)?.first?.let(vm::setMeteredDownloadPolicy)
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_wifi),
                )
                RowDivider()
                // 安装权限 = 安装功能的先决条件：与自动安装成对呈现
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_unlock),
                    title = stringResource(R.string.settings_perm_install_unknown),
                    summary = stringResource(R.string.settings_perm_install_summary),
                    value = permText(installPermGranted),
                    onClick = {
                        if (!app.container.installManager.openInstallPermissionSettings()) {
                            Feedback.show(resources.getString(R.string.system_settings_unavailable), isError = true, errorCode = "E-SYS")
                        }
                    },
                )
            }
            }

            // ── 数据 ──
            item(key = "data") {
            SettingsGroup(title = stringResource(R.string.settings_backup_group)) {
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_share),
                    title = stringResource(R.string.settings_export),
                    summary = stringResource(R.string.settings_export_summary),
                    onClick = { showExportDialog = true },
                )
                RowDivider()
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_import),
                    title = stringResource(R.string.settings_import),
                    summary = stringResource(R.string.settings_import_summary),
                    onClick = { showImportDialog = true },
                )
                RowDivider()
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_delete),
                    title = stringResource(R.string.settings_cache_cleanup),
                    summary = stringResource(R.string.settings_cache_summary),
                    value = cacheState.totalBytes.takeIf { it > 0L }?.let(io.candy.tick.util.CountFormat::formatBytes),
                    onClick = { openCacheCleanupSheet() },
                )
                RowDivider()
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_refresh),
                    title = stringResource(R.string.settings_reset_defaults),
                    summary = stringResource(R.string.settings_reset_defaults_summary),
                    onClick = {
                        if (!hasCustomizedSettings) {
                            Feedback.show(resources.getString(R.string.settings_reset_already_default))
                        } else {
                            showResetDefaultsSheet = true
                        }
                    },
                )
            }
            }

            // ── 关于：版本与更新合并为恒单行入口，当前版本号落款置页底 ──
            item(key = "about") {
            SettingsGroup(title = stringResource(R.string.settings_about_group)) {
                val update = state.selfUpdate
                val upgradeTag = when (update) {
                    is SelfUpdater.State.NewVersion -> if (update.incomparable) null else VersionCompare.displayVersion(update.tag)
                    is SelfUpdater.State.Downloaded -> VersionCompare.displayVersion(update.tag)
                    else -> null
                }
                val rowValue = when (update) {
                    SelfUpdater.State.UpToDate -> stringResource(R.string.settings_version_up_to_date)
                    is SelfUpdater.State.NewVersion -> if (update.incomparable) {
                        stringResource(R.string.settings_new_release_incomparable, VersionCompare.displayVersion(update.tag))
                    } else null
                    is SelfUpdater.State.Failed -> when (update.reason) {
                        SelfUpdater.Reason.DOWNLOAD -> stringResource(R.string.settings_download_failed)
                        SelfUpdater.Reason.INSTALL -> stringResource(R.string.settings_install_failed)
                        else -> null
                    }
                    else -> null
                }
                SettingRow(
                    title = stringResource(R.string.settings_version_and_updates),
                    value = rowValue,
                    icon = ImageVector.vectorResource(R.drawable.ic_info),
                    trailing = upgradeTag?.let { tag ->
                        { VersionUpdateDotLabel(tag = tag, isPrerelease = state.selfUpdatePrerelease) }
                    },
                    onClick = { io.candy.tick.ui.common.UpdateSheetController.openManual() },
                )
                RowDivider()
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_question),
                    title = stringResource(R.string.settings_help_faq),
                    onClick = { showHelpFaqSheet = true },
                )
                RowDivider()
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_external_link),
                    title = stringResource(R.string.settings_github_repo),
                    value = "JeffioZ/CandyTick",
                    onClick = { links.openUri(REPO_URL) },
                )
                RowDivider()
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_scale),
                    title = stringResource(R.string.settings_license),
                    onClick = onOpenLicenses,
                )
                RowDivider()
                SettingRow(
                    // Report（错误报告）：与「当前版本」的 Info 区分，崩溃日志语义更准
                    icon = ImageVector.vectorResource(R.drawable.ic_report),
                    iconTone = if (crashLogPresent) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                    title = stringResource(R.string.settings_crash_log),
                    summary = stringResource(R.string.settings_crash_log_summary),
                    // 存在性标记 Phosphor 带圈勾（与全 App 结果符单源；此前是 Unicode 文字"✓"）
                    trailing = if (crashLogPresent) {
                        {
                            top.yukonga.miuix.kmp.basic.Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primaryVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else null,
                    onClick = { openCrashLogSheet() },
                )
                RowDivider()
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_file),
                    title = stringResource(R.string.settings_diagnostic_log),
                    summary = stringResource(R.string.settings_diagnostic_log_summary),
                    onClick = {
                        scope.launch {
                            val report = buildDiagnosticReport()
                            diagnosticLogSizeBytes = report.toByteArray(Charsets.UTF_8).size.toLong()
                            diagnosticLogEventCount = io.candy.tick.data.DiagnosticLog.eventCount()
                            showDiagnosticLogDialog = true
                        }
                    },
                )
            }
            }

            item(key = "footer") {
                val buildNumber = stringResource(R.string.app_build_number).trim()
                val versionTag = state.localVersion
                    ?.substringBefore('+')
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { v ->
                        val display = "v${VersionCompare.displayVersion(v)}"
                        if (buildNumber.isNotEmpty()) "$display ($buildNumber)" else display
                    }
                val footerText = if (versionTag != null) {
                    "${stringResource(R.string.app_name)} · $versionTag"
                } else {
                    stringResource(R.string.app_name)
                }
                val footerColor = MiuixTheme.colorScheme.onSurfaceContainerVariant
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp, bottom = 24.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(
                        6.dp,
                        androidx.compose.ui.Alignment.CenterHorizontally,
                    ),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    io.candy.tick.ui.common.CandyBrandMark(
                        size = 14.dp,
                        ringColor = footerColor,
                        coreColor = footerColor,
                    )
                    top.yukonga.miuix.kmp.basic.Text(
                        text = footerText,
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = footerColor,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    // 导出去向选择浮层（本地文件 / 剪贴板 / 分享给其他应用）：与导入浮层对称
    ExportDestinationDialog(
        show = showExportDialog,
        onToFile = {
            showExportDialog = false
            scope.launch {
                if (vm.exportSubscriptions() == null) {
                    Feedback.show(resources.getString(R.string.export_unavailable), isError = true, errorCode = "E-EXPORT")
                    return@launch
                }
                val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
                runCatching {
                    exportLauncher.launch("candytick-backup-$stamp.json")
                }.onFailure {
                    Feedback.show(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
                }
            }
        },
        onToClipboard = {
            showExportDialog = false
            scope.launch {
                val text = vm.exportSubscriptions()
                if (text == null) {
                    Feedback.show(resources.getString(R.string.export_unavailable), isError = true, errorCode = "E-EXPORT")
                    return@launch
                }
                if (text.length > MAX_SHARED_TEXT_CHARS) {
                    Feedback.show(resources.getString(R.string.export_too_large_for_clipboard), isError = true, errorCode = "E-EXPORT")
                    return@launch
                }
                if (runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(null, text)) }.isSuccess) {
                    Feedback.show(resources.getString(R.string.toast_copied))
                } else {
                    Feedback.show(resources.getString(R.string.export_save_failed), isError = true, errorCode = "E-EXPORT")
                }
            }
        },
        onShare = {
            showExportDialog = false
            scope.launch {
                val text = vm.exportSubscriptions()
                if (text == null) {
                    Feedback.show(resources.getString(R.string.export_unavailable), isError = true, errorCode = "E-EXPORT")
                    return@launch
                }
                share(text, backup = true)
            }
        },
        onDismiss = { showExportDialog = false },
    )

    // 统一导入浮层（与首页空态同源：文件 / 剪贴板 / 粘贴链接，兼容 CandyTick、Obtainium 与 GitHub 链接列表）
    GlobalImportSheet(
        show = showImportDialog,
        onDismiss = { showImportDialog = false },
    )

    // Token 弹窗：关闭 = 底部「取消」+ scrim 点击 + 返回键；show 直通保退场动效
    TokenDialog(
        show = showTokenDialog,
        state = state,
        tokenVisible = tokenVisible,
        onToggleVisible = { tokenVisible = !tokenVisible },
        onTokenInput = vm::onTokenInput,
        onSaveAndTest = vm::saveAndTestToken,
        onRefreshRateLimit = { force, onFailed -> vm.refreshRateLimit(force = force, onFailed = onFailed) },
        onOpenHelp = { links.openUri("https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens") },
        onDismiss = {
            showTokenDialog = false
            vm.resetTokenDraft() // 退出=放弃未保存编辑：重置为已保存值，消灭幽灵草稿
        },
    )

    TranslationSettingsSheet(
        show = showTranslationSheet,
        config = state.settings.translationConfig,
        hasKey = hasTranslationKey,
        onReadApiKey = vm::readTranslationApiKey,
        onFetchBalance = vm::fetchTranslationBalance,
        onVerifyAndSave = vm::verifyAndSaveTranslation,
        onRemoveKey = vm::removeTranslationKey,
        onDismiss = { showTranslationSheet = false },
    )

    // 崩溃日志浮层（本地文件 / 剪贴板 / 分享 + 底部清空）
    CrashLogActionDialog(
        show = showCrashLogDialog,
        sizeBytes = crashLogSizeBytes,
        onToFile = {
            showCrashLogDialog = false
            scope.launch {
                val bytes = vm.crashLogBytes()
                if (bytes <= 0L) {
                    crashLogPresent = false
                    Feedback.show(resources.getString(R.string.crash_log_empty))
                    return@launch
                }
                val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
                runCatching {
                    crashLogExportLauncher.launch("candytick-crash-$stamp.log")
                }.onFailure {
                    Feedback.show(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
                }
            }
        },
        onToClipboard = {
            showCrashLogDialog = false
            scope.launch {
                val content = vm.readCrashLog()
                if (content.isNullOrEmpty()) {
                    crashLogPresent = false
                    Feedback.show(resources.getString(R.string.crash_log_empty))
                    return@launch
                }
                if (content.length > MAX_SHARED_TEXT_CHARS) {
                    Feedback.show(resources.getString(R.string.crash_log_too_large_for_clipboard), isError = true, errorCode = "E-CRASH")
                    return@launch
                }
                if (runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(null, content)) }.isSuccess) {
                    Feedback.show(resources.getString(R.string.toast_copied))
                } else {
                    Feedback.show(resources.getString(R.string.crash_log_save_failed), isError = true, errorCode = "E-CRASH")
                }
            }
        },
        onShare = {
            showCrashLogDialog = false
            scope.launch {
                val content = vm.readCrashLog()
                if (content.isNullOrEmpty()) {
                    crashLogPresent = false
                    Feedback.show(resources.getString(R.string.crash_log_empty))
                    return@launch
                }
                share(content, backup = false)
            }
        },
        onClear = {
            showCrashLogDialog = false
            scope.launch {
                val cleared = vm.clearCrashLog()
                crashLogPresent = vm.crashLogBytes() > 0L
                if (cleared) Feedback.show(resources.getString(R.string.crash_log_cleared))
                else Feedback.show(resources.getString(R.string.crash_log_clear_failed), isError = true, errorCode = "E-CRASH")
            }
        },
        onDismiss = { showCrashLogDialog = false },
    )

    // 诊断日志浮层：复用崩溃日志同套三列磁贴 + 底部说明与清空入口
    LogActionDialog(
        show = showDiagnosticLogDialog,
        title = stringResource(R.string.settings_diagnostic_log),
        footnote = stringResource(
            R.string.diagnostic_log_footnote,
            io.candy.tick.util.CountFormat.formatBytes(diagnosticLogSizeBytes),
        ),
        clearText = stringResource(R.string.diagnostic_log_clear),
        showClear = diagnosticLogEventCount > 0,
        onToFile = {
            showDiagnosticLogDialog = false
            val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
            runCatching {
                diagnosticLogExportLauncher.launch("candytick-diagnostic-$stamp.log")
            }.onFailure {
                Feedback.show(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
            }
        },
        onToClipboard = {
            showDiagnosticLogDialog = false
            scope.launch {
                val content = buildDiagnosticReport()
                if (content.length > MAX_SHARED_TEXT_CHARS) {
                    Feedback.show(resources.getString(R.string.diagnostic_log_too_large_for_clipboard), isError = true, errorCode = "E-DIAG")
                    return@launch
                }
                if (runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(null, content)) }.isSuccess) {
                    Feedback.show(resources.getString(R.string.toast_copied))
                } else {
                    Feedback.show(resources.getString(R.string.diagnostic_log_save_failed), isError = true, errorCode = "E-DIAG")
                }
            }
        },
        onShare = {
            showDiagnosticLogDialog = false
            scope.launch {
                share(buildDiagnosticReport(), backup = false)
            }
        },
        onClear = {
            showDiagnosticLogDialog = false
            scope.launch {
                // 不在退场动画期间改 diagnosticLogEventCount，避免底部清空按钮提前收起导致高度闪跳；下次打开浮层时会重读最新条数
                val cleared = withContext(Dispatchers.IO) { io.candy.tick.data.DiagnosticLog.clear() }
                if (cleared) Feedback.show(resources.getString(R.string.diagnostic_log_cleared))
                else Feedback.show(resources.getString(R.string.diagnostic_log_clear_failed), isError = true, errorCode = "E-DIAG")
            }
        },
        onDismiss = { showDiagnosticLogDialog = false },
    )

    // 清理缓存浮层（安装包与临时文件确认；无缓存时直接 Toast，不弹空浮层）
    CacheCleanupSheet(
        show = showCacheCleanup,
        state = cacheState,
        onClean = {
            vm.cleanCache()
        },
        onDismiss = { showCacheCleanup = false },
    )

    // 恢复默认设置确认浮层：先退场再落盘（防主题/语言突变闪烁），支持 4.5s 撤销恢复
    var pendingResetDefaults by remember { mutableStateOf(false) }
    fun commitResetDefaults() {
        app.container.appScope.launch {
            val snapshot = vm.restoreDefaultSettings() ?: return@launch
            val prevInspectPrefs = app.container.inspectPrefsStore.resetToDefaults()
            applyApkAnalyticsAlias(io.candy.tick.inspect.InspectPrefs().apkAnalyticsEnabled)
            val localized = app.forAppLanguage(snapshot.restoredSettings.language)
            Feedback.show(
                text = localized.getString(R.string.settings_reset_done),
                actionLabel = localized.getString(R.string.undo),
                onAction = {
                    app.container.appScope.launch {
                        app.container.inspectPrefsStore.restore(prevInspectPrefs)
                        applyApkAnalyticsAlias(prevInspectPrefs.apkAnalyticsEnabled)
                        io.candy.tick.util.AppIconManager.schedule(snapshot.previousSettings.appIconMode)
                        app.container.repoRepository.undoRestoreDefaultSettings(snapshot)
                    }
                },
                retainOnConfigurationChange = true,
            )
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (pendingResetDefaults) {
                pendingResetDefaults = false
                commitResetDefaults()
            }
        }
    }
    ResetDefaultsSheet(
        show = showResetDefaultsSheet,
        changedCount = customizedSettingsCount,
        onConfirm = {
            pendingResetDefaults = true
            showResetDefaultsSheet = false
        },
        onDismiss = { showResetDefaultsSheet = false },
        onDismissFinished = {
            if (pendingResetDefaults) {
                pendingResetDefaults = false
                commitResetDefaults()
            }
        },
    )
    HelpFaqSheet(
        show = showHelpFaqSheet,
        onDismiss = { showHelpFaqSheet = false },
    )
    io.candy.tick.ui.inspect.CloudRulesSheet(
        show = showCloudRulesSheet,
        rulesDatabase = app.container.rulesDatabase,
        rulesUpdater = app.container.rulesUpdater,
        currentRepo = inspectPrefs.rulesRepo,
        autoUpdate = inspectPrefs.rulesAutoUpdate,
        onAutoUpdateChange = { enabled ->
            app.container.inspectPrefsStore.update { it.copy(rulesAutoUpdate = enabled) }
        },
        onRepoSelected = { repo ->
            app.container.inspectPrefsStore.update { it.copy(rulesRepoKey = repo.key) }
        },
        onDismiss = { showCloudRulesSheet = false },
    )
    io.candy.tick.ui.common.CandyConfirmDialog(
        show = showReloadAppsConfirm,
        title = stringResource(R.string.settings_reload_apps_confirm_title),
        summary = stringResource(R.string.settings_reload_apps_confirm_summary),
        onDismissRequest = { showReloadAppsConfirm = false },
    ) {
        androidx.compose.foundation.layout.Column(
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            io.candy.tick.ui.common.PrimaryButton(
                text = stringResource(R.string.settings_reload_apps_confirm_action),
                onClick = {
                    showReloadAppsConfirm = false
                    scope.launch {
                        app.container.inspectReloadSignal.value = app.container.inspectReloadSignal.value + 1
                        app.container.installedAppCache.refresh(includeSystemApps = true)
                        Feedback.show(resources.getString(R.string.settings_reload_apps_done))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            io.candy.tick.ui.common.SecondaryButton(
                text = stringResource(R.string.action_cancel),
                onClick = { showReloadAppsConfirm = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    io.candy.tick.ui.common.CandyDialog(
        show = showSnapshotBackupSheet,
        title = stringResource(R.string.settings_snap_backup_title),
        summary = stringResource(R.string.settings_snap_backup_summary),
        onDismissRequest = { showSnapshotBackupSheet = false },
    ) {
        androidx.compose.foundation.layout.Column(
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            io.candy.tick.ui.common.PrimaryButton(
                text = stringResource(R.string.settings_snap_backup_export),
                onClick = {
                    showSnapshotBackupSheet = false
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
                    runCatching {
                        snapExportLauncher.launch("candytick-snapshots-$stamp.json")
                    }.onFailure {
                        Feedback.show(resources.getString(R.string.file_picker_unavailable), isError = true)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            io.candy.tick.ui.common.SecondaryButton(
                text = stringResource(R.string.settings_snap_backup_import),
                onClick = {
                    showSnapshotBackupSheet = false
                    runCatching {
                        snapImportLauncher.launch(arrayOf("application/json", "*/*"))
                    }.onFailure {
                        Feedback.show(resources.getString(R.string.file_picker_unavailable), isError = true)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun languageLabel(tag: String): String = when (tag) {
    "zh" -> stringResource(R.string.lang_chinese)
    "en" -> stringResource(R.string.lang_english)
    else -> stringResource(R.string.lang_system)
}

@Composable
private fun themeModeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.theme_mode_system
        ThemeMode.LIGHT -> R.string.theme_mode_light
        ThemeMode.DARK -> R.string.theme_mode_dark
    },
)

@Composable
private fun appIconModeLabel(mode: io.candy.tick.data.model.AppIconMode): String = stringResource(
    when (mode) {
        io.candy.tick.data.model.AppIconMode.SYSTEM -> R.string.app_icon_system
        io.candy.tick.data.model.AppIconMode.LIGHT -> R.string.app_icon_light
        io.candy.tick.data.model.AppIconMode.DARK -> R.string.app_icon_dark
    },
)

/** 「版本与更新」行尾无底框圆点目标版本号：正式版主色，测试版琥珀警示色 */
@Composable
private fun VersionUpdateDotLabel(
    tag: String,
    isPrerelease: Boolean,
) {
    val semantic = LocalCandySemanticColors.current
    val dotColor = if (isPrerelease) semantic.warning else MiuixTheme.colorScheme.primaryVariant
    val textColor = if (isPrerelease) semantic.warning else MiuixTheme.colorScheme.primaryVariant
    androidx.compose.foundation.layout.Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        top.yukonga.miuix.kmp.basic.Badge(containerColor = dotColor)
        top.yukonga.miuix.kmp.basic.Text(
            text = tag,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = textColor,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun permText(granted: Boolean): String =
    stringResource(if (granted) R.string.perm_granted else R.string.perm_not_granted)
