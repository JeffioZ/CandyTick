package io.candy.tick.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.Notifications
import io.candy.tick.data.SelfUpdater
import io.candy.tick.data.model.AppIconMode
import io.candy.tick.data.model.SyncFrequency
import io.candy.tick.data.model.ThemeMode
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.RulesStatus
import io.candy.tick.ui.common.CandyBrandMark
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.ScrollToTopTitle
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.TopBarActionRow
import io.candy.tick.ui.common.UpdateSheetController
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import io.candy.tick.util.AppIconManager
import io.candy.tick.util.CountFormat
import io.candy.tick.util.VersionCompare
import io.candy.tick.util.forAppLanguage
import io.candy.tick.util.openAppSettings
import io.candy.tick.util.runQuietly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 无提醒条时「数据管理」分组在 LazyColumn 中的条目序号（appearance/sources/sync 之后的第 4 项）。 */
private const val DATA_GROUP_BASE_INDEX = 3

private data class AttentionItem(
    val dotColor: Color,
    val title: String,
    val actionText: String,
    val actionAsPill: Boolean,
    val actionColor: Color,
    val actionContainerColor: Color = Color.Transparent,
    val onClick: () -> Unit,
)

@Composable
fun SettingsScreen(
    onBack: (() -> Unit)? = null,
    autoOpenImport: Boolean = false,
    autoOpenToken: Boolean = false,
    importTriggerNonce: Int = 0,
    tokenTriggerNonce: Int = 0,
    reselectSignal: Int = 0,
    onOpenStoreSettings: () -> Unit = {},
    onOpenInspectSettings: () -> Unit = {},
    onOpenGitHubAccelSettings: () -> Unit = {},
    onOpenDownloadSettings: () -> Unit = {},
    onOpenDiagnosticsSettings: () -> Unit = {},
    onOpenTabOrderSettings: () -> Unit = {},
    onOpenLicenses: () -> Unit = {},
    isTopRoute: Boolean = true,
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
                app.container.reconcilePreviewDownloadsIfInitialized()
                io.candy.tick.ui.detail.clearDetailHistoryCache()
            },
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val cacheState by vm.cacheState.collectAsStateWithLifecycle()
    val inspectPrefs by app.container.inspectPrefsStore.state.collectAsStateWithLifecycle()
    val hasTranslationKey by app.container.translator.isConfigured.collectAsStateWithLifecycle()
    val accelRuntime by app.container.githubAccelEngine.runtime.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }

    var showTokenDialog by rememberSaveable { mutableStateOf(false) }
    var tokenVisible by rememberSaveable { mutableStateOf(false) }
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var showCacheCleanup by rememberSaveable { mutableStateOf(false) }
    var showResetDefaultsSheet by rememberSaveable { mutableStateOf(false) }
    var showTranslationSheet by rememberSaveable { mutableStateOf(false) }
    var showHelpFaqSheet by rememberSaveable { mutableStateOf(false) }

    // 权限状态与崩溃日志存在性：首帧放 IO 异步查询，从系统设置返回时同步更新
    var installPermGranted by remember { mutableStateOf(true) }
    var notifGranted by remember { mutableStateOf(true) }
    var crashLogPresent by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        scope.launch {
            notifGranted = withContext(Dispatchers.IO) { Notifications.canNotify(app) }
        }
    }

    suspend fun refreshSystemStatus() {
        val (installOk, notifOk, hasCrash) = withContext(Dispatchers.IO) {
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
        vm.refreshRateLimit()
    }
    LaunchedEffect(isTopRoute) {
        if (isTopRoute) {
            refreshSystemStatus()
            vm.refreshCacheScan()
        }
    }

    fun applyApkAnalyticsAlias(enabled: Boolean) {
        runQuietly {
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

    val customizedSettingsCount = remember(state.settings, inspectPrefs) {
        val inspectDiffCount = buildList {
            val def = InspectPrefs()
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
            inspectPrefs != InspectPrefs()
    }

    // 顶部条件提醒条条目（最多 2 条；无异常时完全不占空间）
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val update = state.selfUpdate
    val upgradeTag = when (update) {
        is SelfUpdater.State.NewVersion -> if (update.incomparable) null else VersionCompare.displayVersion(update.tag)
        is SelfUpdater.State.Downloaded -> VersionCompare.displayVersion(update.tag)
        else -> null
    }
    val notifPermissionMissing = state.settings.notificationsEnabled && !notifGranted
    val installPermissionMissing = !installPermGranted

    val attentionItems = buildList {
        if (upgradeTag != null) {
            val dot = if (state.selfUpdatePrerelease) semantic.warning else scheme.primary
            val container = if (state.selfUpdatePrerelease) semantic.warningContainer else scheme.primaryContainer
            val onContainer = if (state.selfUpdatePrerelease) semantic.warning else scheme.onPrimaryContainer
            add(
                AttentionItem(
                    dotColor = dot,
                    title = stringResource(R.string.settings_attention_update, upgradeTag),
                    actionText = stringResource(R.string.settings_attention_view),
                    actionAsPill = true,
                    actionColor = onContainer,
                    actionContainerColor = container,
                    onClick = { UpdateSheetController.openManual() },
                ),
            )
        }
        if (state.tokenRejected && size < 2) {
            add(
                AttentionItem(
                    dotColor = semantic.warning,
                    title = stringResource(R.string.settings_attention_token_rejected),
                    actionText = stringResource(R.string.settings_attention_reconfigure),
                    actionAsPill = false,
                    actionColor = semantic.warning,
                    onClick = {
                        vm.resetTokenDraft()
                        tokenVisible = false
                        showTokenDialog = true
                    },
                ),
            )
        }
        if ((notifPermissionMissing || installPermissionMissing) && size < 2) {
            val (permTitle, permAction) = when {
                notifPermissionMissing && installPermissionMissing -> {
                    stringResource(R.string.settings_attention_perm_both) to onOpenDownloadSettings
                }
                notifPermissionMissing -> {
                    stringResource(R.string.settings_attention_perm_notif) to {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        if (!context.openAppSettings(intent)) {
                            feedback.showMessage(resources.getString(R.string.system_settings_unavailable), isError = true, errorCode = "E-SYS")
                        }
                    }
                }
                else -> {
                    stringResource(R.string.settings_attention_perm_install) to {
                        if (!app.container.installManager.openInstallPermissionSettings()) {
                            feedback.showMessage(resources.getString(R.string.system_settings_unavailable), isError = true, errorCode = "E-SYS")
                        }
                    }
                }
            }
            add(
                AttentionItem(
                    dotColor = semantic.warning,
                    title = permTitle,
                    actionText = stringResource(R.string.settings_attention_grant),
                    actionAsPill = false,
                    actionColor = semantic.warning,
                    onClick = permAction,
                ),
            )
        }
    }

    val dataGroupIndex = DATA_GROUP_BASE_INDEX + 1
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (autoOpenImport) dataGroupIndex else 0,
    )

    var lastHandledReselect by rememberSaveable { mutableIntStateOf(reselectSignal) }
    LaunchedEffect(reselectSignal) {
        if (reselectSignal > lastHandledReselect) {
            lastHandledReselect = reselectSignal
            listState.scrollToTop(motionEnabled)
        }
    }

    var importAutoOpened by rememberSaveable { mutableStateOf(false) }
    if (autoOpenImport && !importAutoOpened) {
        val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
        val entrySettled = lifecycleState == Lifecycle.State.RESUMED
        LaunchedEffect(entrySettled) {
            if (!entrySettled) return@LaunchedEffect
            showImportDialog = true
            importAutoOpened = true
        }
    }
    var lastHandledImportNonce by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(importTriggerNonce) {
        if (importTriggerNonce > lastHandledImportNonce) {
            listState.scrollToItem(dataGroupIndex)
            if (motionEnabled) delay(Motion.MICRO.toLong())
            showImportDialog = true
            lastHandledImportNonce = importTriggerNonce
        }
    }

    var tokenAutoOpened by rememberSaveable { mutableStateOf(false) }
    if (autoOpenToken && !tokenAutoOpened) {
        val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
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
            if (motionEnabled) delay(Motion.MICRO.toLong())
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
                feedback.showMessage(resources.getString(R.string.export_unavailable), isError = true, errorCode = "E-EXPORT")
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                try {
                    val stream = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri)
                    stream?.bufferedWriter(Charsets.UTF_8)?.use { it.write(text) } != null
                } catch (_: java.io.IOException) { false }
                catch (_: SecurityException) { false }
            }
            if (saved) feedback.showMessage(resources.getString(R.string.export_saved))
            else feedback.showMessage(resources.getString(R.string.export_save_failed), isError = true, errorCode = "E-EXPORT")
        }
    }

    suspend fun share(text: String, backup: Boolean) {
        try {
            shareSettingsText(context, text, backup)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            feedback.showMessage(resources.getString(R.string.share_unavailable), isError = true, errorCode = "E-SHARE")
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
                    feedback.showMessage(resources.getString(R.string.settings_cache_empty))
                } else {
                    showCacheCleanup = true
                }
            } finally {
                checkingCache = false
            }
        }
    }

    val links = rememberExternalUriHandler()
    val glassEnabled = LocalGlassEffectEnabled.current
    val topBackdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
    val isListScrolled by remember { derivedStateOf { listState.isScrolledPastTop } }

    Scaffold(
        containerColor = Color.Transparent,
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
                        Row(
                            modifier = Modifier.padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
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
                    trackPadding = PaddingValues(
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
            contentPadding = PaddingValues(
                start = CandySpacing.ScreenHorizontal,
                end = CandySpacing.ScreenHorizontal,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + extraBottomPadding,
            ),
        ) {
            // ── 顶部条件提醒条（常驻槽位 + 平滑收展，仅新版 / 令牌失效 / 缺权限时按需显示）──
            item(key = "attention") {
                var lastAttention by remember { mutableStateOf(attentionItems) }
                if (attentionItems.isNotEmpty()) lastAttention = attentionItems
                AnimatedVisibility(
                    visible = attentionItems.isNotEmpty(),
                    enter = if (motionEnabled) {
                        expandVertically(
                            animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                            expandFrom = Alignment.Top,
                        ) + fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate))
                    } else EnterTransition.None,
                    exit = if (motionEnabled) {
                        shrinkVertically(
                            animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                            shrinkTowards = Alignment.Top,
                        ) + fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate))
                    } else ExitTransition.None,
                    label = "settingsAttentionStrip",
                ) {
                    if (lastAttention.isNotEmpty()) {
                        AttentionStripCard(
                            items = lastAttention,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            // ── 1. 外观（5 项全单行）──
            item(key = "appearance") {
                val appearanceTopPad by animateDpAsState(
                    targetValue = if (attentionItems.isNotEmpty()) 14.dp else 4.dp,
                    animationSpec = if (motionEnabled) tween(Motion.PANEL, easing = Motion.Decelerate) else snap(),
                    label = "settingsAppearanceTopPad",
                )
                SettingsGroup(
                    title = stringResource(R.string.settings_appearance),
                    topPadding = appearanceTopPad,
                ) {
                    val themeEntries = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
                    val themeItems = themeEntries.map { DropdownItem(text = themeModeLabel(it)) }
                    CandyDropdownRow(
                        title = stringResource(R.string.settings_theme_mode),
                        items = themeItems,
                        selectedIndex = themeEntries.indexOf(state.settings.themeMode).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            val picked = themeEntries.getOrNull(idx) ?: return@CandyDropdownRow
                            if (picked != state.settings.themeMode) vm.setThemeMode(picked)
                        },
                        icon = ImageVector.vectorResource(R.drawable.ic_theme),
                    )
                    RowDivider()
                    val langEntries = listOf("", "zh", "zh-Hant", "ja", "ko", "en")
                    val langItems = langEntries.map { DropdownItem(text = languageLabel(it)) }
                    CandyDropdownRow(
                        title = stringResource(R.string.settings_language),
                        items = langItems,
                        selectedIndex = langEntries.indexOf(state.settings.language).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            val picked = langEntries.getOrNull(idx) ?: return@CandyDropdownRow
                            if (picked != state.settings.language) vm.setLanguage(picked)
                        },
                        icon = ImageVector.vectorResource(R.drawable.ic_globe),
                    )
                    RowDivider()
                    val iconEntries = listOf(AppIconMode.SYSTEM, AppIconMode.LIGHT, AppIconMode.DARK)
                    val iconItems = iconEntries.map { DropdownItem(text = appIconModeLabel(it)) }
                    CandyDropdownRow(
                        title = stringResource(R.string.settings_app_icon),
                        items = iconItems,
                        selectedIndex = iconEntries.indexOf(state.settings.appIconMode).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            val picked = iconEntries.getOrNull(idx) ?: return@CandyDropdownRow
                            if (picked != state.settings.appIconMode) {
                                vm.setAppIconMode(picked)
                                feedback.showMessage(resources.getString(R.string.app_icon_switched))
                            }
                        },
                        icon = ImageVector.vectorResource(R.drawable.ic_app_icon),
                    )
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        RowDivider()
                        val dynamicMotion = rememberMotionEnabled()
                        var visualDynamic by remember { mutableStateOf(state.settings.dynamicColor) }
                        LaunchedEffect(state.settings.dynamicColor) {
                            visualDynamic = state.settings.dynamicColor
                        }
                        var dynamicJob by remember { mutableStateOf<Job?>(null) }
                        val latestDynamic by rememberUpdatedState(state.settings.dynamicColor)
                        DisposableEffect(Unit) {
                            onDispose {
                                dynamicJob?.cancel()
                                if (visualDynamic != latestDynamic) vm.setDynamicColor(visualDynamic)
                            }
                        }
                        SwitchRow(
                            title = stringResource(R.string.settings_dynamic_color),
                            checked = visualDynamic,
                            icon = ImageVector.vectorResource(R.drawable.ic_palette),
                            onChange = { next ->
                                visualDynamic = next
                                dynamicJob?.cancel()
                                dynamicJob = scope.launch {
                                    if (dynamicMotion) delay(120L)
                                    vm.setDynamicColor(next)
                                }
                            },
                        )
                    }
                    if (io.candy.tick.ui.theme.isGlassEffectSupported()) {
                        RowDivider()
                        val glassMotion = rememberMotionEnabled()
                        var visualGlass by remember { mutableStateOf(state.settings.glassEffect) }
                        LaunchedEffect(state.settings.glassEffect) {
                            visualGlass = state.settings.glassEffect
                        }
                        var glassJob by remember { mutableStateOf<Job?>(null) }
                        val latestGlass by rememberUpdatedState(state.settings.glassEffect)
                        DisposableEffect(Unit) {
                            onDispose {
                                glassJob?.cancel()
                                if (visualGlass != latestGlass) vm.setGlassEffect(visualGlass)
                            }
                        }
                        SwitchRow(
                            title = stringResource(R.string.settings_glass_effect),
                            checked = visualGlass,
                            icon = ImageVector.vectorResource(R.drawable.ic_star),
                            onChange = { next ->
                                visualGlass = next
                                glassJob?.cancel()
                                glassJob = scope.launch {
                                    if (glassMotion) delay(120L)
                                    vm.setGlassEffect(next)
                                }
                            },
                        )
                    }
                    RowDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_tab_order),
                        icon = ImageVector.vectorResource(R.drawable.ic_list_numbers),
                        onClick = onOpenTabOrderSettings,
                    )
                }
            }

            // ── 2. 核心服务（4 项全单行）──
            item(key = "sources") {
                SettingsGroup(title = stringResource(R.string.settings_sources_and_services)) {
                    SettingRow(
                        title = stringResource(R.string.store_settings_title),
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
                    val rulesStatus by produceState(
                        initialValue = RulesStatus(0, 0, "", false),
                        key1 = inspectPrefs.rulesRepoKey,
                        key2 = rulesRevision,
                    ) {
                        value = withContext(Dispatchers.IO) { app.container.rulesDatabase.status() }
                    }
                    SettingRow(
                        title = stringResource(R.string.settings_inspect_group),
                        value = when {
                            rulesSyncing -> stringResource(R.string.settings_cloud_rules_syncing_short)
                            rulesStatus.hasLocalDb -> stringResource(R.string.settings_inspect_rules_ver, rulesStatus.dataVersion)
                            else -> stringResource(R.string.settings_cloud_rules_not_downloaded)
                        },
                        icon = ImageVector.vectorResource(R.drawable.ic_inspect),
                        onClick = onOpenInspectSettings,
                    )
                    RowDivider()
                    val accelPrefs = state.settings.githubAccel
                    val accelFastestMs = remember(accelPrefs, accelRuntime) {
                        app.container.githubAccelEngine.fastestAvailableNode(accelPrefs, accelRuntime)?.second
                    }
                    SettingRow(
                        title = stringResource(R.string.settings_github_accel),
                        value = githubAccelEntrySummary(accelPrefs, accelFastestMs),
                        icon = ImageVector.vectorResource(R.drawable.ic_rocket),
                        onClick = onOpenGitHubAccelSettings,
                    )
                    RowDivider()
                    val hasToken = !state.settings.githubToken.isNullOrBlank()
                    val tokenLabel = when {
                        hasToken && !state.settings.githubUsername.isNullOrBlank() -> "@${state.settings.githubUsername}"
                        hasToken -> stringResource(R.string.token_set)
                        else -> stringResource(R.string.token_unset)
                    }
                    SettingRow(
                        title = stringResource(R.string.settings_token_row),
                        icon = ImageVector.vectorResource(R.drawable.ic_lock),
                        iconTone = if (state.tokenRejected) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                        value = if (!state.tokenRejected && !hasToken) tokenLabel else null,
                        showArrow = true,
                        trailing = when {
                            state.tokenRejected -> {
                                { RowTrailingWarningPill(text = stringResource(R.string.settings_token_invalid_badge)) }
                            }
                            hasToken -> {
                                {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(semantic.success),
                                        )
                                        Text(
                                            text = tokenLabel,
                                            style = MiuixTheme.textStyles.body2,
                                            color = scheme.onSurfaceVariantActions,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            else -> null
                        },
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
                    SettingRow(
                        title = stringResource(R.string.settings_translation_row),
                        value = transValue,
                        icon = ImageVector.vectorResource(R.drawable.ic_translate),
                        onClick = { showTranslationSheet = true },
                    )
                }
            }

            // ── 3. 同步更新（4 项全单行）──
            item(key = "sync") {
                SettingsGroup(title = stringResource(R.string.settings_sync_and_notify)) {
                    val freqEntries = SyncFrequency.entries
                    val freqItems = freqEntries.map { DropdownItem(text = frequencyLabel(it)) }
                    CandyDropdownRow(
                        title = stringResource(R.string.settings_sync_frequency),
                        items = freqItems,
                        selectedIndex = freqEntries.indexOf(state.settings.syncFrequency).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            freqEntries.getOrNull(idx)?.let(vm::setSyncFrequency)
                        },
                        icon = ImageVector.vectorResource(R.drawable.ic_timer),
                    )
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.settings_sync_wifi_only),
                        checked = state.settings.wifiOnly,
                        icon = ImageVector.vectorResource(R.drawable.ic_wifi),
                        onChange = vm::setWifiOnly,
                    )
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.settings_notifications),
                        checked = state.settings.notificationsEnabled,
                        icon = ImageVector.vectorResource(R.drawable.ic_bell),
                        iconTone = if (notifPermissionMissing) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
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
                    SettingRow(
                        title = stringResource(R.string.settings_download_install_title),
                        icon = ImageVector.vectorResource(R.drawable.ic_download),
                        iconTone = if (installPermissionMissing) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                        showArrow = true,
                        trailing = if (installPermissionMissing) {
                            { RowTrailingWarningPill(text = stringResource(R.string.perm_not_granted)) }
                        } else null,
                        onClick = onOpenDownloadSettings,
                    )
                }
            }

            // ── 4. 数据管理（4 项全单行）──
            item(key = "data") {
                SettingsGroup(title = stringResource(R.string.settings_backup_group)) {
                    SettingRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_import),
                        title = stringResource(R.string.settings_import),
                        onClick = { showImportDialog = true },
                    )
                    RowDivider()
                    SettingRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_share),
                        title = stringResource(R.string.settings_export),
                        onClick = { showExportDialog = true },
                    )
                    RowDivider()
                    SettingRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_delete),
                        title = stringResource(R.string.settings_cache_cleanup),
                        value = cacheState.totalBytes.takeIf { it > 0L }?.let(CountFormat::formatBytes),
                        onClick = { openCacheCleanupSheet() },
                    )
                    RowDivider()
                    SettingRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_refresh),
                        title = stringResource(R.string.settings_reset_defaults),
                        onClick = {
                            if (!hasCustomizedSettings) {
                                feedback.showMessage(resources.getString(R.string.settings_reset_already_default))
                            } else {
                                showResetDefaultsSheet = true
                            }
                        },
                    )
                }
            }

            // ── 5. 关于（4 项全单行）──
            item(key = "about") {
                SettingsGroup(title = stringResource(R.string.settings_about_group)) {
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
                        showArrow = true,
                        trailing = upgradeTag?.let { tag ->
                            { VersionUpdateDotLabel(tag = tag, isPrerelease = state.selfUpdatePrerelease) }
                        },
                        onClick = { UpdateSheetController.openManual() },
                    )
                    RowDivider()
                    SettingRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_question),
                        title = stringResource(R.string.settings_help_faq),
                        onClick = { showHelpFaqSheet = true },
                    )
                    RowDivider()
                    SettingRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_report),
                        iconTone = if (crashLogPresent) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                        title = stringResource(R.string.settings_diag_title),
                        showArrow = true,
                        trailing = if (crashLogPresent) {
                            {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(semantic.warning),
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_diag_has_crash),
                                        style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                                        color = semantic.warning,
                                        maxLines = 1,
                                    )
                                }
                            }
                        } else null,
                        onClick = onOpenDiagnosticsSettings,
                    )
                    RowDivider()
                    SettingRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_app_icon),
                        title = stringResource(R.string.settings_about_candytick),
                        onClick = onOpenLicenses,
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CandyBrandMark(
                        size = 14.dp,
                        ringColor = footerColor,
                        coreColor = footerColor,
                    )
                    Text(
                        text = footerText,
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = footerColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    ExportDestinationDialog(
        show = showExportDialog,
        onToFile = {
            showExportDialog = false
            scope.launch {
                if (vm.exportSubscriptions() == null) {
                    feedback.showMessage(resources.getString(R.string.export_unavailable), isError = true, errorCode = "E-EXPORT")
                    return@launch
                }
                val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
                runCatching {
                    exportLauncher.launch("candytick-backup-$stamp.json")
                }.onFailure {
                    feedback.showMessage(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
                }
            }
        },
        onToClipboard = {
            showExportDialog = false
            scope.launch {
                val text = vm.exportSubscriptions()
                if (text == null) {
                    feedback.showMessage(resources.getString(R.string.export_unavailable), isError = true, errorCode = "E-EXPORT")
                    return@launch
                }
                if (text.length > MAX_SHARED_TEXT_CHARS) {
                    feedback.showMessage(resources.getString(R.string.export_too_large_for_clipboard), isError = true, errorCode = "E-EXPORT")
                    return@launch
                }
                if (runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(null, text)) }.isSuccess) {
                    feedback.showMessage(resources.getString(R.string.toast_copied))
                } else {
                    feedback.showMessage(resources.getString(R.string.export_save_failed), isError = true, errorCode = "E-EXPORT")
                }
            }
        },
        onShare = {
            showExportDialog = false
            scope.launch {
                val text = vm.exportSubscriptions()
                if (text == null) {
                    feedback.showMessage(resources.getString(R.string.export_unavailable), isError = true, errorCode = "E-EXPORT")
                    return@launch
                }
                share(text, backup = true)
            }
        },
        onDismiss = { showExportDialog = false },
    )

    GlobalImportSheet(
        show = showImportDialog,
        onDismiss = { showImportDialog = false },
    )

    TokenDialog(
        show = showTokenDialog,
        state = state,
        tokenVisible = tokenVisible,
        onToggleVisible = { tokenVisible = !tokenVisible },
        onTokenInput = vm::onTokenInput,
        onSaveAndTest = vm::saveAndTestToken,
        onRemoveToken = vm::removeToken,
        onRefreshRateLimit = { force, onFailed -> vm.refreshRateLimit(force = force, onFailed = onFailed) },
        onOpenHelp = { links.openUri("https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens") },
        onDismiss = {
            showTokenDialog = false
            vm.resetTokenDraft()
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

    CacheCleanupSheet(
        show = showCacheCleanup,
        state = cacheState,
        onClean = { vm.cleanCache() },
        onDismiss = { showCacheCleanup = false },
    )

    var pendingResetDefaults by remember { mutableStateOf(false) }
    fun commitResetDefaults() {
        app.container.appScope.launch {
            app.container.githubAccelEngine.stopSpeedTest()
            val snapshot = vm.restoreDefaultSettings() ?: return@launch
            val prevInspectPrefs = app.container.inspectPrefsStore.resetToDefaults()
            applyApkAnalyticsAlias(InspectPrefs().apkAnalyticsEnabled)
            val localized = app.forAppLanguage(snapshot.restoredSettings.language)
            feedback.showMessage(
                text = localized.getString(R.string.settings_reset_done),
                actionLabel = localized.getString(R.string.undo),
                onAction = {
                    app.container.appScope.launch {
                        app.container.inspectPrefsStore.restore(prevInspectPrefs)
                        applyApkAnalyticsAlias(prevInspectPrefs.apkAnalyticsEnabled)
                        AppIconManager.schedule(snapshot.previousSettings.appIconMode)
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
}

/** 顶部条件提醒卡片（最多 2 条；单行精简、点击直达处理）。 */
@Composable
private fun AttentionStripCard(
    items: List<AttentionItem>,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    CandyCard(modifier = modifier.fillMaxWidth()) {
        items.forEachIndexed { index, item ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 34.dp, end = 16.dp),
                    thickness = CandyStroke.Hairline,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clickable(
                        interactionSource = null,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClick = item.onClick,
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(item.dotColor),
                )
                Text(
                    text = item.title,
                    style = MiuixTheme.textStyles.headline2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (item.actionAsPill) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(CandyRadius.Pill))
                            .background(item.actionContainerColor)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = item.actionText,
                            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.SemiBold),
                            color = item.actionColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.actionText,
                            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                            color = item.actionColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = item.actionColor,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 行尾琥珀色警示胶囊（由原生 ArrowPreference 负责右侧箭头对齐）。 */
@Composable
private fun RowTrailingWarningPill(text: String) {
    val semantic = LocalCandySemanticColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(CandyRadius.Pill))
            .background(semantic.warningContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
            color = semantic.warning,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun languageLabel(tag: String): String = when (tag) {
    "zh" -> stringResource(R.string.lang_chinese)
    "zh-Hant" -> stringResource(R.string.lang_traditional_chinese)
    "ja" -> stringResource(R.string.lang_japanese)
    "ko" -> stringResource(R.string.lang_korean)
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
private fun appIconModeLabel(mode: AppIconMode): String = stringResource(
    when (mode) {
        AppIconMode.SYSTEM -> R.string.app_icon_system
        AppIconMode.LIGHT -> R.string.app_icon_light
        AppIconMode.DARK -> R.string.app_icon_dark
    },
)

/** 「检查更新」行尾无底框圆点目标版本号：正式版主色，测试版琥珀警示色 */
@Composable
private fun VersionUpdateDotLabel(
    tag: String,
    isPrerelease: Boolean,
) {
    val semantic = LocalCandySemanticColors.current
    val dotColor = if (isPrerelease) semantic.warning else MiuixTheme.colorScheme.primaryVariant
    val textColor = if (isPrerelease) semantic.warning else MiuixTheme.colorScheme.primaryVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Badge(containerColor = dotColor)
        Text(
            text = tag,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
