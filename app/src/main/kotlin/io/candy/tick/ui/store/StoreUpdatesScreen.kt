package io.candy.tick.ui.store

import io.candy.tick.util.openAppSettings
import io.candy.tick.util.runQuietly
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import io.candy.tick.ui.common.ScrollToTopTitle
import io.candy.tick.ui.common.TopBarActionRow
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.common.TopBarIconButton
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import androidx.compose.ui.graphics.RectangleShape
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.InputLimits
import io.candy.tick.ui.common.TextFieldActionButton
import io.candy.tick.ui.common.clearTextFieldAction
import io.candy.tick.ui.common.rememberPagerTabJumpController
import io.candy.tick.data.store.StoreCheckSummary
import io.candy.tick.data.store.SingleStoreCheckResult
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import io.candy.tick.ui.common.rememberSkeletonPulseState
import io.candy.tick.ui.common.skeletonBaseColor
import io.candy.tick.ui.common.skeletonStaticAlpha
import io.candy.tick.ui.detail.firstPagePlaceholderReady
import io.candy.tick.ui.theme.CandyCard
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.candy.tick.CandyTickApp
import io.candy.tick.ui.common.FocusOnOpen
import io.candy.tick.R
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreSystemAppPolicy
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.ui.common.CandyPullToRefresh
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.MeteredDownloadConfirmSheet
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.topFeatherProgress
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun StoreUpdatesScreen(
    onBack: (() -> Unit)? = null,
    onOpenStoreSettings: () -> Unit,
    onOpenAppDetail: ((String) -> Unit)? = null,
    isTopRoute: Boolean = true,
    reselectSignal: Int = 0,
    jumpToUpdatableSignal: Int = 0,
    pendingOpenPackage: Pair<Int, String>? = null,
    onPendingOpenPackageHandled: () -> Unit = {},
    extraBottomPadding: Dp = 0.dp,
) {
    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val resources = LocalResources.current
    val app = context.applicationContext as CandyTickApp
    val vm: StoreUpdatesViewModel = viewModel {
        StoreUpdatesViewModel(
            app = app,
            stateStore = app.container.appStateStore,
            installedCache = app.container.installedAppCache,
            checker = app.container.storeUpdateChecker,
            downloadHost = app.container.storeDownloadHost,
        )
    }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val checkRunning by vm.checking.collectAsStateWithLifecycle()
    val checking = state.refreshing || checkRunning
    val initialStoreTabs = remember(app) {
        io.candy.tick.data.model.TabOrderPreferences.resolveOrder(
            app.container.appStateStore.state.value.settings.tabOrder.store,
            StoreFilterTab.entries,
        )
    }
    val initialStoreTabOrderNames = remember(app) {
        app.container.appStateStore.state.value.settings.tabOrder.store
    }
    val storeTabOrderNames by remember(app) {
        app.container.appStateStore.state
            .map { it.settings.tabOrder.store }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialStoreTabOrderNames)
    val orderedTabs = remember(storeTabOrderNames) {
        io.candy.tick.data.model.TabOrderPreferences.resolveOrder(storeTabOrderNames, StoreFilterTab.entries)
    }
    var activeTab by rememberSaveable { mutableStateOf(initialStoreTabs.first()) }
    var installedFilter by rememberSaveable { mutableStateOf(AllInstalledFilter.ALL) }
    var suppressInstalledBatchAnim by remember { mutableStateOf(false) }
    LaunchedEffect(installedFilter) {
        if (suppressInstalledBatchAnim) {
            kotlinx.coroutines.delay(Motion.MICRO.toLong())
            suppressInstalledBatchAnim = false
        }
    }
    var sheetPackage by remember { mutableStateOf<String?>(null) }
    var pendingBatch by remember { mutableStateOf<StoreBatchPlan?>(null) }
    var showCheckDetails by rememberSaveable { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    var showSortSheet by rememberSaveable { mutableStateOf(false) }
    var showInstallPermDialog by remember { mutableStateOf(false) }
    var requestedAppListPermOnce by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val installer = app.container.installManager
    var canInstall by remember(installer) { mutableStateOf(installer.canRequestInstalls()) }
    var appListPermissionDenied by remember(context) {
        mutableStateOf(io.candy.tick.data.store.needsInstalledAppsPermission(context))
    }
    val appListPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        appListPermissionDenied = !granted && io.candy.tick.data.store.needsInstalledAppsPermission(context)
        if (!appListPermissionDenied && vm.uiState.value.enabledStores.isNotEmpty() && !vm.checking.value && !vm.refreshing.value) {
            vm.refresh()
        }
    }
    fun requestAppListAccess() {
        if (!requestedAppListPermOnce && io.candy.tick.data.store.needsInstalledAppsPermission(context)) {
            requestedAppListPermOnce = true
            appListPermLauncher.launch(io.candy.tick.data.store.PERM_GET_INSTALLED_APPS)
        } else {
            context.openAppSettings(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                ),
            )
        }
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(installer, context) {
        canInstall = installer.canRequestInstalls()
        val prevDenied = appListPermissionDenied
        val nowDenied = io.candy.tick.data.store.needsInstalledAppsPermission(context)
        appListPermissionDenied = nowDenied
        if (prevDenied && !nowDenied &&
            vm.uiState.value.enabledStores.isNotEmpty() &&
            !vm.checking.value &&
            !vm.refreshing.value
        ) {
            vm.refresh()
        }
        onPauseOrDispose { }
    }
    val batch = remember(state.updatable, state.autoInstall, canInstall) { state.batchPlan(canInstall) }
    fun startBatch(plan: StoreBatchPlan, meteredConfirmed: Boolean) {
        val started = vm.updateAll(plan, meteredConfirmed, installer.canRequestInstalls())
        if (started > 0) feedback.showMessage(resources.getString(R.string.store_batch_started))
    }
    val showCheckDone: (StoreCheckSummary) -> Unit = { result ->
        if (!result.complete) {
            feedback.showMessage(resources.getString(R.string.store_check_incomplete), isError = true)
        }
    }
    val systemStoreId = remember { StoreSystemAppPolicy.deviceOemStoreId() }
    fun openInMarket(storeId: String?, packageName: String) {
        val uri = Uri.parse("market://details?id=${Uri.encode(packageName)}")
        fun tryLaunch(intent: Intent): Boolean = runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess

        val primaryPkg = storeId?.let { StoreCatalog.descriptorOf(it)?.marketPackage }
        var opened = primaryPkg != null && tryLaunch(Intent(Intent.ACTION_VIEW, uri).setPackage(primaryPkg))
        if (!opened && storeId == StoreCatalog.ID_OPPO) {
            opened = tryLaunch(Intent(Intent.ACTION_VIEW, uri).setPackage("com.oppo.market"))
        }
        if (!opened && storeId == StoreCatalog.ID_SAMSUNG) {
            val samsungUri = Uri.parse("samsungapps://ProductDetail/${Uri.encode(packageName)}")
            opened = tryLaunch(Intent(Intent.ACTION_VIEW, samsungUri).setPackage("com.sec.android.app.samsungapps"))
        }
        if (!opened) {
            opened = tryLaunch(Intent(Intent.ACTION_VIEW, uri))
        }
        if (!opened) {
            feedback.showMessage(resources.getString(R.string.store_open_market_unavailable), isError = true)
        }
    }

    val scheme = MiuixTheme.colorScheme
    val pagerState = rememberPagerState(
        initialPage = orderedTabs.indexOf(activeTab).coerceAtLeast(0),
        pageCount = { orderedTabs.size },
    )
    LaunchedEffect(orderedTabs) {
        val targetIdx = orderedTabs.indexOf(activeTab).coerceAtLeast(0)
        if (pagerState.currentPage != targetIdx) {
            pagerState.scrollToPage(targetIdx)
        }
    }
    LaunchedEffect(pagerState.settledPage, orderedTabs) {
        orderedTabs.getOrNull(pagerState.settledPage)?.let { activeTab = it }
    }
    var lastHandledJumpUpdatable by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(jumpToUpdatableSignal, orderedTabs) {
        if (jumpToUpdatableSignal > lastHandledJumpUpdatable) {
            lastHandledJumpUpdatable = jumpToUpdatableSignal
            activeTab = StoreFilterTab.UPDATABLE
            val idx = orderedTabs.indexOf(StoreFilterTab.UPDATABLE).coerceAtLeast(0)
            if (pagerState.currentPage != idx) {
                pagerState.scrollToPage(idx)
            }
        }
    }
    var lastHandledOpenPkgToken by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(pendingOpenPackage, state.installedLoaded, state.allInstalled, orderedTabs) {
        val (token, pkg) = pendingOpenPackage ?: return@LaunchedEffect
        if (token <= lastHandledOpenPkgToken) {
            onPendingOpenPackageHandled()
            return@LaunchedEffect
        }
        val matched = state.allInstalled.firstOrNull { it.local.packageName == pkg }
        if (matched != null) {
            lastHandledOpenPkgToken = token
            val targetTab = when {
                state.updatable.any { it.local.packageName == pkg } -> StoreFilterTab.UPDATABLE
                state.skipped.any { it.local.packageName == pkg } -> StoreFilterTab.SKIPPED
                else -> StoreFilterTab.ALL_INSTALLED
            }
            activeTab = targetTab
            val idx = orderedTabs.indexOf(targetTab).coerceAtLeast(0)
            if (pagerState.currentPage != idx) {
                pagerState.scrollToPage(idx)
            }
            sheetPackage = pkg
            onPendingOpenPackageHandled()
        } else if (state.installedLoaded) {
            lastHandledOpenPkgToken = token
            onPendingOpenPackageHandled()
            feedback.showMessage(resources.getString(R.string.store_inspect_pkg_unavailable))
        }
    }
    val updatableListState = rememberLazyListState()
    val installedListState = rememberLazyListState()
    val skippedListState = rememberLazyListState()
    val listStatesByTab = remember(updatableListState, installedListState, skippedListState) {
        mapOf(
            StoreFilterTab.UPDATABLE to updatableListState,
            StoreFilterTab.ALL_INSTALLED to installedListState,
            StoreFilterTab.SKIPPED to skippedListState,
        )
    }
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    var returningToForeground by remember { mutableStateOf(false) }
    LaunchedEffect(isTopRoute, state.needsScopeCheck, state.enabledStores, appListPermissionDenied) {
        if (!isTopRoute) {
            returningToForeground = true
            return@LaunchedEffect
        }
        val waitForTransition = returningToForeground && motionEnabled
        returningToForeground = false
        if (!state.needsScopeCheck || state.enabledStores.isEmpty() || appListPermissionDenied) {
            return@LaunchedEffect
        }
        if (waitForTransition) {
            kotlinx.coroutines.delay(280L)
        }
        if (!vm.checking.value && !vm.refreshing.value) {
            vm.refresh()
        }
    }
    var lastHandledReselect by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(reselectSignal) }
    LaunchedEffect(reselectSignal) {
        if (reselectSignal > lastHandledReselect) {
            lastHandledReselect = reselectSignal
            val tab = orderedTabs.getOrElse(pagerState.currentPage) { StoreFilterTab.UPDATABLE }
            listStatesByTab[tab]?.scrollToTop(motionEnabled)
        }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val searchFocus = remember { FocusRequester() }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var pendingSearchFocus by rememberSaveable { mutableStateOf(false) }
    val currentTab = orderedTabs.getOrElse(pagerState.currentPage) { StoreFilterTab.UPDATABLE }
    val searchAllowed = currentTab == StoreFilterTab.ALL_INSTALLED &&
        (state.allInstalled.isNotEmpty() || showSearch)
    val searchActive = showSearch && currentTab == StoreFilterTab.ALL_INSTALLED
    val searchVisibility = remember { MutableTransitionState(searchActive) }.apply { targetState = searchActive }
    val clearSearch = clearTextFieldAction(searchFocus) { query = "" }
    fun closeSearch() {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        query = ""
        pendingSearchFocus = false
        showSearch = false
    }
    LaunchedEffect(currentTab) {
        if (currentTab != StoreFilterTab.ALL_INSTALLED && (showSearch || query.isNotEmpty())) {
            closeSearch()
        }
    }
    BackHandler(enabled = isTopRoute && searchActive, onBack = ::closeSearch)

    val userAppCount = remember(state.allInstalled) { state.allInstalled.count { !it.local.isSystemApp } }
    val systemAppCount = remember(state.allInstalled) { state.allInstalled.count { it.local.isSystemApp } }
    val headlessAppCount = remember(state.allInstalled) { state.allInstalled.count { !it.local.hasLauncher } }
    val excludedAppCount = state.excludedCount
    LaunchedEffect(headlessAppCount) {
        if (installedFilter == AllInstalledFilter.HEADLESS && headlessAppCount == 0) {
            installedFilter = AllInstalledFilter.ALL
        }
    }
    val activeLocale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val nameCollator = remember(activeLocale) {
        val isSimplifiedZh = activeLocale.language == "zh" &&
            !activeLocale.script.equals("Hant", ignoreCase = true) &&
            activeLocale.country.uppercase(java.util.Locale.ROOT) !in setOf("TW", "HK", "MO")
        java.text.Collator.getInstance(
            if (isSimplifiedZh) java.util.Locale.CHINA else activeLocale,
        ).apply { strength = java.text.Collator.PRIMARY }
    }
    // 按 displayName 增量缓存 CollationKey：单应用下载/跳过/检查导致 allInstalled 列表引用变更时，
    // 已缓存的应用名直接 O(1) 复用，不再在主线程全量重算 200+ 应用的 ICU 拼音键。
    val nameCollationCache = remember(nameCollator) { HashMap<String, java.text.CollationKey>() }
    val filteredAllInstalled = remember(
        state.allInstalled,
        installedFilter,
        query,
        state.installedSortMode,
        state.installedSortAscending,
        nameCollationCache,
    ) {
        val scoped = when (installedFilter) {
            AllInstalledFilter.ALL -> state.allInstalled
            AllInstalledFilter.USER -> state.allInstalled.filter { !it.local.isSystemApp }
            AllInstalledFilter.SYSTEM -> state.allInstalled.filter { it.local.isSystemApp }
            AllInstalledFilter.HEADLESS -> state.allInstalled.filter { !it.local.hasLauncher }
            AllInstalledFilter.EXCLUDED -> state.allInstalled.filter { it.isExcluded }
        }
        val term = query.trim()
        val matched = if (term.isEmpty()) scoped
        else scoped.filter { it.local.displayName.contains(term, true) || it.local.packageName.contains(term, true) }
        val asc = state.installedSortAscending
        fun collationKeyFor(name: String): java.text.CollationKey =
            nameCollationCache.getOrPut(name) { nameCollator.getCollationKey(name) }
        fun compareNames(a: StoreUpdateRowItem, b: StoreUpdateRowItem): Int {
            val c = collationKeyFor(a.local.displayName).compareTo(collationKeyFor(b.local.displayName))
            return if (c != 0) c else a.local.packageName.compareTo(b.local.packageName)
        }
        fun comparePositiveMetric(aVal: Long, bVal: Long, a: StoreUpdateRowItem, b: StoreUpdateRowItem): Int {
            val aKnown = aVal > 0L
            val bKnown = bVal > 0L
            if (aKnown != bKnown) return if (aKnown) -1 else 1 // 缺失时间/体积的占位包始终沉底
            val cmp = aVal.compareTo(bVal)
            if (cmp != 0) return if (asc) cmp else -cmp
            return compareNames(a, b)
        }
        when (state.installedSortMode) {
            io.candy.tick.data.model.InstalledAppSortMode.NAME -> matched.sortedWith { a, b ->
                // 「全部」视图下保持桌面应用优先于无界面后台组件，避免系统组件混插进普通应用前列
                if (installedFilter == AllInstalledFilter.ALL && a.local.hasLauncher != b.local.hasLauncher) {
                    if (a.local.hasLauncher) -1 else 1
                } else {
                    val cmp = compareNames(a, b)
                    if (asc) cmp else -cmp
                }
            }
            io.candy.tick.data.model.InstalledAppSortMode.UPDATED_AT -> matched.sortedWith { a, b ->
                comparePositiveMetric(a.local.lastUpdateTimeMs, b.local.lastUpdateTimeMs, a, b)
            }
            io.candy.tick.data.model.InstalledAppSortMode.INSTALLED_AT -> matched.sortedWith { a, b ->
                comparePositiveMetric(a.local.firstInstallTimeMs, b.local.firstInstallTimeMs, a, b)
            }
            io.candy.tick.data.model.InstalledAppSortMode.APK_SIZE -> matched.sortedWith { a, b ->
                comparePositiveMetric(a.local.apkSizeBytes, b.local.apkSizeBytes, a, b)
            }
        }
    }
    val downloadingPackages = remember(state.allInstalled) {
        state.allInstalled.filter { it.task is StoreTaskState.Downloading }.map { it.local.packageName }
    }
    val ignorableTargets = remember(state.updatable) {
        state.updatable.mapNotNull { row ->
            val release = row.best
            val active = row.recommendedTask
            if (
                release != null &&
                !row.isSkipped &&
                active !is StoreTaskState.Downloading &&
                active !is StoreTaskState.Verifying &&
                active !is StoreTaskState.Installing
            ) {
                row.local.packageName to release.versionCode
            } else null
        }
    }
    val tabJump = rememberPagerTabJumpController(pagerState, StoreFilterTab.entries.size)

    val baseSheetItem = sheetPackage?.let { pkg -> state.allInstalled.firstOrNull { it.local.packageName == pkg } }
    val liveSheetTask by remember(vm, sheetPackage) {
        if (sheetPackage == null) kotlinx.coroutines.flow.flowOf(null)
        else vm.tasks.map { it[sheetPackage] }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = baseSheetItem?.task)
    val sheetItem = baseSheetItem?.let { item ->
        if (liveSheetTask == item.task) item else item.copy(task = liveSheetTask)
    }
    val singleCheckPackage by vm.singleCheckPackage.collectAsStateWithLifecycle()

    val hasSecondaryMoreActions = state.enabledStores.isNotEmpty() &&
        currentTab == StoreFilterTab.UPDATABLE &&
        ignorableTargets.size >= 2
    LaunchedEffect(hasSecondaryMoreActions) {
        if (!hasSecondaryMoreActions) showMoreSheet = false
    }
    // 记录本次「可更新」检查是否由手动下拉手势触发：供空错态按触发源收敛单一状态焦点
    var pullTriggeredCheck by remember { mutableStateOf(false) }

    val glassEnabled = LocalGlassEffectEnabled.current
    val topBackdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
    val currentListScrolled by remember(orderedTabs) {
        androidx.compose.runtime.derivedStateOf {
            val tab = orderedTabs.getOrElse(pagerState.currentPage) { StoreFilterTab.UPDATABLE }
            listStatesByTab[tab]?.isScrolledPastTop == true
        }
    }

    // 悬浮底栏与键盘在屏幕底部重叠：扣除内层已预留的 extraBottomPadding，
    // 使总底部避让恒等于 max(navBar + extraBottomPadding, ime)，避免键盘弹起后空态被重复顶偏。
    val imeInsets = WindowInsets.ime
    val effectiveImeInsets = remember(imeInsets, extraBottomPadding) {
        if (extraBottomPadding > 0.dp) imeInsets.exclude(WindowInsets(bottom = extraBottomPadding))
        else imeInsets
    }

    Scaffold(
        modifier = Modifier.windowInsetsPadding(effectiveImeInsets),
        containerColor = Color.Transparent,
        topBar = {
            val scrollToTopAction: () -> Unit = {
                scope.launch {
                    val tab = orderedTabs.getOrElse(pagerState.currentPage) { StoreFilterTab.UPDATABLE }
                    listStatesByTab[tab]?.scrollToTop(motionEnabled)
                }
            }
            val endActionsContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                // 「更多（仅可更新有可忽略项）」与「搜索（仅已安装）」互斥，共享同一 48dp 顶栏槽位；
                // 刷新统一由下拉手势与检查详情浮层承接（与订阅/详情页一致），避免与进度卡叠加多重转圈
                val primaryTopAction = when {
                    searchAllowed -> "search"
                    hasSecondaryMoreActions -> "more"
                    else -> null
                }
                AnimatedContent(
                    targetState = primaryTopAction,
                    transitionSpec = {
                        if (motionEnabled) {
                            (
                                fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                    androidx.compose.animation.scaleIn(
                                        animationSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                        initialScale = 0.88f,
                                    ) togetherWith
                                    fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) +
                                    androidx.compose.animation.scaleOut(
                                        animationSpec = tween(Motion.PRESS, easing = Motion.Decelerate),
                                        targetScale = 0.88f,
                                    )
                            ).using(null)
                        } else {
                            (EnterTransition.None togetherWith ExitTransition.None).using(null)
                        }
                    },
                    contentAlignment = Alignment.Center,
                    label = "storeTopAction",
                    modifier = Modifier.size(if (glassEnabled) GlassTopAppBarDefaults.ButtonSize else 48.dp),
                ) { action ->
                    when (action) {
                        "search" -> TopBarIconButton(
                            onClick = {
                                if (showSearch) {
                                    closeSearch()
                                } else {
                                    pendingSearchFocus = true
                                    showSearch = true
                                }
                            },
                            contentDescription = stringResource(if (showSearch) R.string.close_search else R.string.action_search),
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(if (showSearch) R.drawable.ic_back else R.drawable.ic_search),
                                contentDescription = null,
                                tint = if (showSearch) scheme.primaryVariant else scheme.onBackground,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        "more" -> TopBarIconButton(
                            onClick = { showMoreSheet = true },
                            contentDescription = stringResource(R.string.store_more_actions),
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_more),
                                contentDescription = null,
                                tint = scheme.onBackground,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        else -> Unit
                    }
                }
            }
            val storeBarOverlay: (@Composable () -> Unit)? = if (state.enabledStores.isNotEmpty()) {
                {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (topBackdrop == null) Modifier.background(scheme.background) else Modifier),
                    ) {
                        StoreTabs(
                            selected = orderedTabs.getOrElse(tabJump.selectedPage) { StoreFilterTab.UPDATABLE },
                            orderedTabs = orderedTabs,
                            items = mapOf(
                                StoreFilterTab.UPDATABLE to StoreTabItem(stringResource(R.string.store_tab_updatable_name), state.availableCount),
                                StoreFilterTab.ALL_INSTALLED to StoreTabItem(stringResource(R.string.store_tab_all_name), state.allInstalled.size),
                                StoreFilterTab.SKIPPED to StoreTabItem(stringResource(R.string.store_tab_skipped_name), state.skipped.size),
                            ),
                            onSelect = { tab ->
                                val idx = orderedTabs.indexOf(tab)
                                if (idx >= 0) tabJump.selectPage(idx, motionEnabled)
                            },
                            backdrop = topBackdrop,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .padding(
                                    top = 0.dp,
                                    bottom = if (topBackdrop != null) 10.dp else 6.dp,
                                ),
                        )
                        AnimatedVisibility(
                            visibleState = searchVisibility,
                            enter = if (motionEnabled) {
                                expandVertically(
                                    tween(Motion.PANEL, easing = Motion.Decelerate),
                                    expandFrom = Alignment.Top,
                                ) + fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate))
                            } else EnterTransition.None,
                            exit = if (motionEnabled) {
                                shrinkVertically(
                                    tween(Motion.PHASE, easing = Motion.Decelerate),
                                    shrinkTowards = Alignment.Top,
                                ) + fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate))
                            } else ExitTransition.None,
                        ) {
                            CandyTextField(
                                value = query,
                                onValueChange = { query = it },
                                maxLength = InputLimits.SEARCH,
                                singleLine = true,
                                label = stringResource(R.string.picker_search_app),
                                glassBackdrop = topBackdrop,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                                trailingIcon = if (query.isNotEmpty()) {
                                    { TextFieldActionButton(onClick = clearSearch) }
                                } else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocus)
                                    .padding(horizontal = 16.dp)
                                    .padding(top = if (topBackdrop != null) 0.dp else 2.dp, bottom = 6.dp),
                            )
                            FocusOnOpen(
                                active = searchActive,
                                pendingFocus = pendingSearchFocus,
                                focusRequester = searchFocus,
                                onFocusConsumed = { pendingSearchFocus = false },
                            )
                        }
                    }
                }
            } else {
                null
            }
            // 顶栏 + 页签/搜索框作为单一整体施加连续 progressiveTextureBlur（关闭 GlassTopAppBar 内部重复模糊），
            // 从状态栏到页签下沿一气呵成、彻底消除「上面减弱、页签处重新开始」的断层
            val useUnifiedHeaderBlur = glassEnabled && topBackdrop != null && storeBarOverlay != null
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (useUnifiedHeaderBlur) {
                            Modifier
                                .progressiveTextureBlur(
                                    backdrop = topBackdrop,
                                    shape = RectangleShape,
                                    blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
                                    gradient = ProgressiveBlur.Top.copy(startFraction = 0.45f, endFraction = 0.92f),
                                )
                                .background(
                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                        0.0f to scheme.background.copy(alpha = 0.72f),
                                        0.45f to scheme.background.copy(alpha = 0.22f),
                                        0.92f to Color.Transparent,
                                    ),
                                )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (onBack != null) {
                    SecondaryScrollToTopBar(
                        title = stringResource(R.string.store_updates_title),
                        onBack = onBack,
                        onTitleClick = scrollToTopAction,
                        backdrop = topBackdrop,
                        isContentScrolled = currentListScrolled,
                        endActions = endActionsContent,
                        enableBarProgressiveBlur = !useUnifiedHeaderBlur,
                    )
                } else if (glassEnabled && topBackdrop != null) {
                    GlassTopAppBar(
                        title = "",
                        isContentScrolled = currentListScrolled,
                        expandable = false,
                        progressiveBlur = !useUnifiedHeaderBlur,
                        backdrop = topBackdrop,
                        bandBrush = if (useUnifiedHeaderBlur) {
                            androidx.compose.ui.graphics.SolidColor(Color.Transparent)
                        } else {
                            GlassTopAppBarDefaults.bandBrush(scheme.background)
                        },
                        navigationIcon = {
                            Row(
                                modifier = Modifier.padding(start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ScrollToTopTitle(
                                    text = stringResource(R.string.store_updates_title),
                                    onClick = scrollToTopAction,
                                )
                            }
                        },
                        actions = endActionsContent,
                    )
                } else {
                    SmallTopAppBar(
                        title = "",
                        color = scheme.background,
                        actions = {
                            TopBarActionRow(minimum = 48.dp * 2) {
                                ScrollToTopTitle(
                                    text = stringResource(R.string.store_updates_title),
                                    modifier = Modifier.weight(1f),
                                    onClick = scrollToTopAction,
                                )
                                endActionsContent()
                            }
                        },
                    )
                }
                storeBarOverlay?.invoke()
            }
        },
    ) { padding ->
        if (state.enabledStores.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .captureGlassBackdrop(topBackdrop)
                    .background(scheme.background)
                    .padding(padding)
                    .padding(bottom = extraBottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                StatusPage(
                    icon = ImageVector.vectorResource(R.drawable.ic_store),
                    title = stringResource(R.string.store_empty_no_source_title),
                    subtitle = stringResource(R.string.store_empty_no_source_desc),
                    actionLabel = stringResource(R.string.store_choose_stores),
                    onAction = onOpenStoreSettings,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            val contentTopPad = padding.calculateTopPadding()
            val bottomPad = padding.calculateBottomPadding()
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .captureGlassBackdrop(topBackdrop)
                    .background(scheme.background),
            ) {
                // 在 CandyPullToRefresh 外层锁定稳定视口高度：下拉时上方状态卡与下方居中空态 1:1 刚体同步位移，
                // 消除 fillParentMaxHeight 随下拉动态缩水导致的“上快下慢”拉扯感
                val pagerViewportHeight = (maxHeight - contentTopPad).coerceAtLeast(0.dp)
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                        val pageTab = orderedTabs[page]
                        val pageListState = listStatesByTab.getValue(pageTab)
                        val pageItems = when (pageTab) {
                            StoreFilterTab.UPDATABLE -> state.updatable
                            StoreFilterTab.ALL_INSTALLED -> filteredAllInstalled
                            StoreFilterTab.SKIPPED -> state.skipped
                        }
                        val pagePullState = rememberPullToRefreshState()
                        val backgroundChecking = checking && !showCheckDetails
                        // 可更新页处于「无更新 + 缺权限/检查未完成」空失败态时，隐藏顶部重复汇总卡并走整页状态切换；
                        // 检查进行中锁定当前页态，避免接口早于最短刷新停留时间返回时卡片提前抢跑闪烁「正在检查」
                        val rawEmptyErrorKind: String? = if (pageTab == StoreFilterTab.UPDATABLE && pageItems.isEmpty()) {
                            when {
                                appListPermissionDenied -> "permission"
                                state.lastCheckComplete == false -> "incomplete"
                                else -> null
                            }
                        } else null
                        var settledEmptyErrorKind by remember { mutableStateOf(rawEmptyErrorKind) }
                        val activeEmptyErrorKind = if (checking) settledEmptyErrorKind else rawEmptyErrorKind
                        var lastEmptyErrorKind by remember { mutableStateOf(activeEmptyErrorKind ?: "incomplete") }
                        androidx.compose.runtime.SideEffect {
                            if (!checking) settledEmptyErrorKind = rawEmptyErrorKind
                            if (activeEmptyErrorKind != null) lastEmptyErrorKind = activeEmptyErrorKind
                        }
                        val listTopPad = when (pageTab) {
                            StoreFilterTab.UPDATABLE -> 4.dp
                            StoreFilterTab.ALL_INSTALLED -> 2.dp
                            StoreFilterTab.SKIPPED -> 0.dp
                        }
                        val pageListContent: @Composable () -> Unit = {
                            val awaitingLocalScan = !state.installedLoaded && state.lastCheckComplete != null
                            // 从「尚未检查 + 空列表」（如设置里开关商店返回）发起检查时，将骨架与顶部汇总卡锁定到整轮 checking 结束，
                            // 避免结果先写入 stateStore 导致骨架提前撤掉、下方先硬切出内容/空态而上方卡片还在转圈的二段跳变。
                            var checkingFromEmptyUnchecked by remember { mutableStateOf(false) }
                            val isEmptyUncheckedScan = pageTab == StoreFilterTab.UPDATABLE && checking && (
                                (state.lastCheckComplete == null && pageItems.isEmpty()) || checkingFromEmptyUnchecked
                            )
                            androidx.compose.runtime.SideEffect {
                                checkingFromEmptyUnchecked = isEmptyUncheckedScan
                            }
                            // 上次 0 更新时（!hasCachedUpdates）冷启动首帧直出最终态，零空白零闪变；
                            // 仅在首次扫描、上次有缓存更新待核对或已安装列表尚未读完时走 100ms 宽限期
                            val initialScanPending = when (pageTab) {
                                StoreFilterTab.UPDATABLE ->
                                    isEmptyUncheckedScan || (pageItems.isEmpty() && awaitingLocalScan && state.hasCachedUpdates)
                                StoreFilterTab.ALL_INSTALLED ->
                                    !appListPermissionDenied && pageItems.isEmpty() && query.isBlank() &&
                                        ((checking && state.lastCheckComplete == null) || !state.installedLoaded)
                                StoreFilterTab.SKIPPED -> pageItems.isEmpty() && !state.installedLoaded
                            }
                            val showInitialSkeleton = firstPagePlaceholderReady(initialScanPending)
                            val skeletonPulse = if (initialScanPending && showInitialSkeleton) {
                                rememberSkeletonPulseState(motionEnabled)
                            } else null
                            // 仅在列表成员增删或顺序重排时启用 placementSpec 弹簧补位；
                            // 成员与顺序未变（如单卡/全部更新、全部取消导致卡片内部高度展收）时关闭 placementSpec，
                            // 让下方卡片紧贴上方卡片的 220ms/180ms 动画，消除 400ms 二次滞后导致的快慢不一
                            val pageItemKeys = remember(pageItems) { pageItems.map { it.local.packageName } }
                            var prevPageItemKeys by remember(pageTab) { mutableStateOf(pageItemKeys) }
                            var allowPlacementAnim by remember(pageTab) { mutableStateOf(false) }
                            if (pageItemKeys != prevPageItemKeys) {
                                prevPageItemKeys = pageItemKeys
                                allowPlacementAnim = true
                            }
                            LaunchedEffect(pageTab, pageItemKeys) {
                                if (allowPlacementAnim) {
                                    kotlinx.coroutines.delay(480L)
                                    allowPlacementAnim = false
                                }
                            }
                            io.candy.tick.ui.common.DismissKeyboardOnDrag(
                                interactionSource = pageListState.interactionSource,
                                enabled = showSearch,
                            )
                            LazyColumn(
                                state = pageListState,
                                overscrollEffect = null,
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = contentTopPad + listTopPad,
                                    bottom = 32.dp + bottomPad + extraBottomPadding,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .overScrollVertical(isEnabled = { motionEnabled })
                                    .scrollEndHaptic()
                                    .candyScrollBar(
                                        state = pageListState,
                                        trackPadding = PaddingValues(top = contentTopPad + listTopPad, bottom = 32.dp + bottomPad + extraBottomPadding),
                                    )
                                    .topEdgeFeather(
                                        progress = { topFeatherProgress(pageListState) },
                                        enabled = pagePullState.refreshState == top.yukonga.miuix.kmp.basic.RefreshState.Idle,
                                        topOffset = contentTopPad,
                                    ),
                            ) {
                                if (pageTab == StoreFilterTab.UPDATABLE) {
                                    item(key = "check_summary", contentType = "summary") {
                                        val semantic = LocalCandySemanticColors.current
                                        val summaryActionEntry: Pair<String, (@Composable (Boolean) -> Unit)?> = when {
                                            downloadingPackages.size >= 2 -> {
                                                "pill" to { isCurrent ->
                                                    StoreSummaryActionPill(
                                                        text = stringResource(R.string.store_cancel_all_short),
                                                        tone = io.candy.tick.ui.common.CompactActionTone.DESTRUCTIVE,
                                                        leadingIcon = R.drawable.ic_close,
                                                        onClick = {
                                                            if (!isCurrent) return@StoreSummaryActionPill
                                                            val canceled = vm.cancelAllDownloads(downloadingPackages)
                                                            if (canceled > 0) {
                                                                feedback.showMessage(
                                                                    resources.getQuantityString(
                                                                        R.plurals.store_cancel_all_downloads_toast,
                                                                        canceled,
                                                                        canceled,
                                                                    ),
                                                                )
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                            !isEmptyUncheckedScan && batch.count >= 2 -> {
                                                "pill" to { isCurrent ->
                                                    StoreSummaryActionPill(
                                                        text = stringResource(R.string.store_update_all_short),
                                                        tone = io.candy.tick.ui.common.CompactActionTone.PRIMARY,
                                                        leadingIcon = R.drawable.ic_download,
                                                        onClick = {
                                                            if (!isCurrent) return@StoreSummaryActionPill
                                                            if (batch.downloads.isNotEmpty() && vm.shouldPromptMetered(batch.estimatedBytes ?: 0L)) {
                                                                pendingBatch = batch
                                                            } else {
                                                                startBatch(batch, meteredConfirmed = false)
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                            else -> "info" to null
                                        }
                                        Box(modifier = tabJump.pageModifier(page)) {
                                            StoreCheckSummaryCard(
                                                state = state,
                                                checking = checking,
                                                progressFlow = vm.checkProgress,
                                                onDetails = { showCheckDetails = true },
                                                initialScanning = isEmptyUncheckedScan,
                                                trailingAction = summaryActionEntry.second?.let { act -> { act(true) } },
                                            )
                                        }
                                    }
                                }

                                if (pageTab == StoreFilterTab.SKIPPED && state.skipped.isNotEmpty()) {
                                    item(key = "skipped_actions", contentType = "skipped_actions") {
                                        val headerAnimMod = if (!motionEnabled) {
                                            Modifier
                                        } else {
                                            Modifier.animateItem(
                                                fadeInSpec = tween(Motion.PHASE, delayMillis = Motion.MICRO, easing = Motion.Decelerate),
                                                fadeOutSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                                placementSpec = null,
                                            )
                                        }
                                        Row(
                                            modifier = tabJump.pageModifier(page)
                                                .then(headerAnimMod)
                                                .fillMaxWidth()
                                                .then(io.candy.tick.ui.common.compactTouchHeightModifier(26.dp))
                                                .padding(start = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Icon(
                                                    imageVector = ImageVector.vectorResource(R.drawable.ic_info),
                                                    contentDescription = null,
                                                    tint = scheme.onSurfaceContainerVariant,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Text(
                                                    text = stringResource(R.string.store_skipped_header_hint),
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = scheme.onSurfaceContainerVariant,
                                                    maxLines = 2,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                )
                                            }
                                            AnimatedVisibility(
                                                visible = state.skipped.size >= 2,
                                                enter = if (motionEnabled) {
                                                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
                                                } else EnterTransition.None,
                                                exit = if (motionEnabled) {
                                                    fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                                                } else ExitTransition.None,
                                                label = "unskipAllAction",
                                            ) {
                                                io.candy.tick.ui.common.CompactTextAction(
                                                    onClick = {
                                                        val pkgs = state.skipped.map { it.local.packageName }
                                                        val prev = vm.unskipAll(pkgs)
                                                        if (prev.isNotEmpty()) {
                                                            feedback.showMessage(
                                                                text = resources.getQuantityString(R.plurals.store_unskip_all_toast, prev.size, prev.size),
                                                                actionLabel = resources.getString(R.string.undo),
                                                                onAction = { vm.restoreSkippedVersions(prev) },
                                                            )
                                                        }
                                                    },
                                                    modifier = Modifier.offset(x = io.candy.tick.ui.common.TextActionInset),
                                                    alignment = Alignment.CenterEnd,
                                                    spacing = 4.dp,
                                                ) {
                                                    Icon(
                                                        imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
                                                        contentDescription = null,
                                                        tint = scheme.primaryVariant,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                    Text(
                                                        text = stringResource(R.string.store_unskip_all_short),
                                                        style = io.candy.tick.ui.theme.SectionLabelStyle,
                                                        color = scheme.primaryVariant,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (pageTab == StoreFilterTab.ALL_INSTALLED) {
                                    item(key = "installed_filter", contentType = "installed_filter") {
                                        Box(modifier = tabJump.pageModifier(page)) {
                                            val selectedFilterCount = when (installedFilter) {
                                                AllInstalledFilter.ALL -> state.allInstalled.size
                                                AllInstalledFilter.USER -> userAppCount
                                                AllInstalledFilter.SYSTEM -> systemAppCount
                                                AllInstalledFilter.HEADLESS -> headlessAppCount
                                                AllInstalledFilter.EXCLUDED -> excludedAppCount
                                            }
                                            InstalledFilterBar(
                                                selected = installedFilter,
                                                selectedCount = selectedFilterCount,
                                                sortMode = state.installedSortMode,
                                                sortAscending = state.installedSortAscending,
                                                onOpenFilter = { showFilterSheet = true },
                                                onOpenSort = { showSortSheet = true },
                                                showRestoreAll = installedFilter == AllInstalledFilter.EXCLUDED && query.isBlank() && excludedAppCount >= 2,
                                                onRestoreAll = {
                                                    val pkgs = state.allInstalled.filter { it.isExcluded }.map { it.local.packageName }
                                                    val restored = vm.unexcludeAll(pkgs)
                                                    if (restored.isNotEmpty()) {
                                                        feedback.showMessage(
                                                            text = resources.getQuantityString(
                                                                R.plurals.store_settings_restored_all_toast,
                                                                restored.size,
                                                                restored.size,
                                                            ),
                                                            actionLabel = resources.getString(R.string.undo),
                                                            onAction = { vm.restoreExcludedPackages(restored) },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }

                                if (initialScanPending) {
                                    if (showInitialSkeleton) {
                                        items(4, key = { "store_skeleton_${pageTab.name}_$it" }, contentType = { "store_skeleton" }) { index ->
                                            val skeletonMod = tabJump.pageModifier(page).then(
                                                if (!motionEnabled) Modifier
                                                else Modifier.animateItem(
                                                    fadeInSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                                    fadeOutSpec = tween(Motion.PRESS),
                                                    placementSpec = null,
                                                ),
                                            )
                                            StoreAppSkeletonCard(
                                                index = index,
                                                pulseState = skeletonPulse,
                                                announceLoading = index == 0,
                                                showThirdLine = pageTab == StoreFilterTab.UPDATABLE,
                                                showTrailingAction = pageTab != StoreFilterTab.ALL_INSTALLED,
                                                modifier = skeletonMod,
                                            )
                                        }
                                    }
                                } else if (pageItems.isEmpty() && (pageTab != StoreFilterTab.UPDATABLE || (state.lastCheckComplete == true && !appListPermissionDenied))) {
                                    item(key = "empty_tab", contentType = "empty") {
                                        val jumpMod = tabJump.pageModifier(page)
                                        val emptyMod = if (!motionEnabled) {
                                            jumpMod
                                        } else if (pageTab == StoreFilterTab.ALL_INSTALLED) {
                                            val waitForRestoreExit = installedFilter == AllInstalledFilter.EXCLUDED &&
                                                !suppressInstalledBatchAnim &&
                                                query.isBlank()
                                            jumpMod.animateItem(
                                                fadeInSpec = tween(
                                                    durationMillis = Motion.MICRO,
                                                    delayMillis = if (waitForRestoreExit) Motion.PRESS else 0,
                                                    easing = Motion.Decelerate,
                                                ),
                                                fadeOutSpec = null,
                                                placementSpec = null,
                                            )
                                        } else {
                                            // 等待退场卡片与操作条在 Motion.MICRO (150ms) 内完整淡出后再接力淡入，零叠影且退场柔和
                                            jumpMod.animateItem(
                                                fadeInSpec = tween(Motion.PHASE, delayMillis = Motion.MICRO, easing = Motion.Decelerate),
                                                fadeOutSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                                placementSpec = null,
                                            )
                                        }
                                        when (pageTab) {
                                            StoreFilterTab.UPDATABLE -> {
                                                val updatableEmptyMinHeight = (pagerViewportHeight - bottomPad - extraBottomPadding)
                                                    .coerceAtLeast(0.dp) * 0.68f
                                                StatusPage(
                                                    icon = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                                    title = stringResource(R.string.store_empty_updatable_title),
                                                    subtitle = stringResource(R.string.store_empty_updatable_desc),
                                                    secondaryActionLabel = stringResource(R.string.store_check_manage_sources),
                                                    secondaryActionIcon = R.drawable.ic_sliders_horizontal,
                                                    onSecondaryAction = onOpenStoreSettings,
                                                    modifier = emptyMod.fillMaxWidth().heightIn(min = updatableEmptyMinHeight),
                                                )
                                            }
                                            StoreFilterTab.ALL_INSTALLED -> {
                                                // 视觉居中：InstalledFilterBar 胶囊在 48dp 热区内居中，视觉底边约 40.5dp、
                                                // 下方留白 7.5 + spacedBy(10) = 17.5dp，扣除 40.5 + 17.5 + 17.5 ≈ 76dp 使空态严格等距居中。
                                                val installedEmptyMinHeight = (pagerViewportHeight - bottomPad - extraBottomPadding - 76.dp)
                                                    .coerceAtLeast(0.dp)
                                                if (appListPermissionDenied && query.isBlank()) {
                                                    StatusPage(
                                                        icon = ImageVector.vectorResource(R.drawable.ic_shield),
                                                        title = stringResource(R.string.store_permission_needed),
                                                        subtitle = stringResource(R.string.store_permission_settings),
                                                        actionLabel = stringResource(
                                                            if (requestedAppListPermOnce) R.string.store_permission_open_settings
                                                            else R.string.store_permission_grant,
                                                        ),
                                                        onAction = ::requestAppListAccess,
                                                        modifier = emptyMod.fillMaxWidth().heightIn(min = installedEmptyMinHeight),
                                                    )
                                                } else if (
                                                    installedFilter == AllInstalledFilter.SYSTEM &&
                                                    !state.includeSystemApps &&
                                                    query.isBlank()
                                                ) {
                                                    StatusPage(
                                                        icon = ImageVector.vectorResource(R.drawable.ic_package),
                                                        title = stringResource(R.string.store_system_apps_off_title),
                                                        subtitle = stringResource(R.string.store_system_apps_off_desc),
                                                        actionLabel = stringResource(R.string.store_open_settings),
                                                        onAction = onOpenStoreSettings,
                                                        modifier = emptyMod.fillMaxWidth().heightIn(min = installedEmptyMinHeight),
                                                    )
                                                } else if (
                                                    installedFilter == AllInstalledFilter.EXCLUDED &&
                                                    query.isBlank()
                                                ) {
                                                    StatusPage(
                                                        icon = ImageVector.vectorResource(R.drawable.ic_hide),
                                                        title = stringResource(R.string.store_settings_excluded_empty),
                                                        subtitle = stringResource(R.string.store_excluded_empty_desc),
                                                        secondaryActionLabel = stringResource(R.string.store_filter_view_all),
                                                        onSecondaryAction = {
                                                            suppressInstalledBatchAnim = true
                                                            installedFilter = AllInstalledFilter.ALL
                                                        },
                                                        modifier = emptyMod.fillMaxWidth().heightIn(min = installedEmptyMinHeight),
                                                    )
                                                } else if (query.isNotBlank()) {
                                                    StatusPage(
                                                        icon = ImageVector.vectorResource(R.drawable.ic_search),
                                                        title = stringResource(R.string.picker_no_match),
                                                        subtitle = stringResource(R.string.store_search_empty_hint),
                                                        actionLabel = stringResource(R.string.search_clear),
                                                        onAction = clearSearch,
                                                        modifier = emptyMod.fillMaxWidth().heightIn(min = installedEmptyMinHeight),
                                                    )
                                                } else {
                                                    StatusPage(
                                                        icon = ImageVector.vectorResource(R.drawable.ic_package),
                                                        title = stringResource(R.string.store_empty_all),
                                                        modifier = emptyMod.fillMaxWidth().heightIn(min = installedEmptyMinHeight),
                                                    )
                                                }
                                            }
                                            StoreFilterTab.SKIPPED -> {
                                                val skippedEmptyMinHeight = (pagerViewportHeight - bottomPad - extraBottomPadding)
                                                    .coerceAtLeast(0.dp) * 0.75f
                                                StatusPage(
                                                    icon = ImageVector.vectorResource(R.drawable.ic_hide),
                                                    title = stringResource(R.string.store_empty_skipped),
                                                    subtitle = stringResource(R.string.store_empty_skipped_desc),
                                                    modifier = emptyMod.fillMaxWidth().heightIn(min = skippedEmptyMinHeight),
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    items(
                                        pageItems,
                                        key = { it.local.packageName },
                                        contentType = { "store_app" },
                                    ) { row ->
                                        val task = if (row.task is StoreTaskState.Downloading) {
                                            val taskFlow = remember(row.local.packageName, vm) {
                                                vm.tasks.map { it[row.local.packageName] }.distinctUntilChanged()
                                            }
                                            taskFlow.collectAsStateWithLifecycle(initialValue = row.task).value
                                        } else row.task
                                        val itemAnimMod = tabJump.pageModifier(page).then(
                                            if (!motionEnabled) {
                                                Modifier
                                            } else if (pageTab == StoreFilterTab.ALL_INSTALLED) {
                                                // 「已安装」搜索过滤或刚切换筛选分类（批量替换）时禁用跨行 placement/fadeOut，
                                                // 避免旧卡片残影叠在新卡片上或大量项乱飞；常规排序与单项排除/卸载启用全站统一弹簧补位。
                                                val isBatchReplace = query.isNotBlank() || suppressInstalledBatchAnim
                                                Modifier.animateItem(
                                                    fadeInSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                                    fadeOutSpec = if (isBatchReplace) null else tween(Motion.PRESS),
                                                    placementSpec = if (isBatchReplace || !allowPlacementAnim) null else Motion.reorderSpringSpec(),
                                                )
                                            } else {
                                                // 列表项增删遵循 DESIGN.md §5.2/§5.3.4：150ms 柔和退场 + 全站统一无回弹临界阻尼弹簧补位；
                                                // 入场延后 150ms 与空态/顶部操作条退场接力，撤销/恢复 0→N 时零叠影
                                                Modifier.animateItem(
                                                    fadeInSpec = tween(Motion.PHASE, delayMillis = Motion.MICRO, easing = Motion.Decelerate),
                                                    fadeOutSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                                    placementSpec = if (allowPlacementAnim) Motion.reorderSpringSpec() else null,
                                                )
                                            },
                                        )
                                        val cardSortMeta = if (pageTab == StoreFilterTab.ALL_INSTALLED) {
                                            when (state.installedSortMode) {
                                                io.candy.tick.data.model.InstalledAppSortMode.NAME -> null
                                                io.candy.tick.data.model.InstalledAppSortMode.UPDATED_AT ->
                                                    row.local.lastUpdateTimeMs.takeIf { it > 0L }?.let { ms ->
                                                        stringResource(
                                                            R.string.store_sort_meta_updated,
                                                            io.candy.tick.ui.common.relTimeString(java.time.Instant.ofEpochMilli(ms)),
                                                        )
                                                    }
                                                io.candy.tick.data.model.InstalledAppSortMode.INSTALLED_AT ->
                                                    row.local.firstInstallTimeMs.takeIf { it > 0L }?.let { ms ->
                                                        stringResource(
                                                            R.string.store_sort_meta_installed,
                                                            io.candy.tick.ui.common.relTimeString(java.time.Instant.ofEpochMilli(ms)),
                                                        )
                                                    }
                                                io.candy.tick.data.model.InstalledAppSortMode.APK_SIZE ->
                                                    row.local.apkSizeBytes.takeIf { it > 0L }?.let(io.candy.tick.util.CountFormat::formatBytes)
                                            }
                                        } else null
                                        StoreAppCard(
                                            row = if (task == row.task) row else row.copy(task = task),
                                            onCardClick = { sheetPackage = row.local.packageName },
                                            onQuickUpdate = {
                                                val release = row.best
                                                if (release != null && row.isConfirmed(release) && !vm.shouldPromptMetered(release.exactSizeBytes ?: 0L)) {
                                                    vm.startUpdate(row.local, release, meteredConfirmed = false)
                                                } else {
                                                    sheetPackage = row.local.packageName
                                                }
                                            },
                                            onRetry = {
                                                val release = row.displayedRelease
                                                if (release != null && row.isConfirmed(release) && !vm.shouldPromptMetered(release.exactSizeBytes ?: 0L)) {
                                                    vm.startUpdate(row.local, release, meteredConfirmed = false)
                                                } else {
                                                    sheetPackage = row.local.packageName
                                                }
                                            },
                                            onInstallReady = { expected ->
                                                if (installer.canRequestInstalls()) {
                                                    vm.installReady(row.local.packageName, expected)
                                                } else {
                                                    showInstallPermDialog = true
                                                }
                                            },
                                            onCancel = { vm.cancelDownload(row.local.packageName) },
                                            onDismissError = { vm.clearFailure(row.local.packageName) },
                                            onOpenInMarket = { storeId -> openInMarket(storeId, row.local.packageName) },
                                            onUnskip = { vm.setSkippedVersion(row.local.packageName, null) },
                                            modifier = itemAnimMod,
                                            sortMeta = cardSortMeta,
                                            showRestoreExcludedAction = pageTab == StoreFilterTab.ALL_INSTALLED &&
                                                installedFilter == AllInstalledFilter.EXCLUDED,
                                            onUnexclude = {
                                                val pkg = row.local.packageName
                                                vm.unexcludePackage(pkg)
                                                feedback.showMessage(
                                                    text = resources.getString(R.string.store_unexcluded_toast),
                                                    actionLabel = resources.getString(R.string.undo),
                                                    onAction = { vm.excludePackage(pkg) },
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        val (pullRequestState, onPullRefresh) = when (pageTab) {
                            StoreFilterTab.UPDATABLE -> vm.refreshing to {
                                if (!checking) {
                                    pullTriggeredCheck = true
                                    vm.refresh(showCheckDone)
                                }
                            }
                            StoreFilterTab.ALL_INSTALLED -> vm.installedRefreshing to { vm.refreshInstalledApps() }
                            StoreFilterTab.SKIPPED -> vm.skippedRefreshing to { vm.refreshSkippedApps() }
                        }
                        if (pageTab == StoreFilterTab.UPDATABLE) {
                            LaunchedEffect(checking, activeEmptyErrorKind) {
                                if (!checking && activeEmptyErrorKind != null) pullTriggeredCheck = false
                            }
                        }
                        // 「可更新」正常态有确定性汇总进度卡，下拉释放后立即收起交棒给进度卡；
                        // 空错态无汇总卡，保留下拉头作为手动下拉时的唯一转圈焦点。
                        val holdPullHeader = !(pageTab == StoreFilterTab.UPDATABLE && activeEmptyErrorKind == null)
                        // 仅对存在真实刷新对象的状态开放下拉：无应用列表权限态（无权扫描，返回设置自动复查）、
                        // 已忽略空态（0 项可查）与系统应用未开启态（结果恒为 0）禁下拉；
                        // 已安装搜索无结果仍保留下拉，方便刚从外部装完应用后顺手重扫本机列表。
                        val rawPullEnabled = when (pageTab) {
                            StoreFilterTab.UPDATABLE -> activeEmptyErrorKind != "permission"
                            StoreFilterTab.ALL_INSTALLED ->
                                !(appListPermissionDenied && pageItems.isEmpty()) &&
                                    !(installedFilter == AllInstalledFilter.SYSTEM && !state.includeSystemApps && query.isBlank()) &&
                                    !(installedFilter == AllInstalledFilter.EXCLUDED && pageItems.isEmpty() && query.isBlank())
                            StoreFilterTab.SKIPPED -> state.skipped.isNotEmpty()
                        }
                        // 延后切换外层下拉容器：避免 1→0 / 0→N 当帧立刻把 LazyColumn 从 CandyPullToRefresh
                        // 迁移到 Box（movableContentOf 重挂载会瞬间中止全部 animateItem 退场/入场动画导致硬切）
                        var pullEnabled by remember { mutableStateOf(rawPullEnabled) }
                        LaunchedEffect(rawPullEnabled, motionEnabled) {
                            if (pullEnabled == rawPullEnabled) return@LaunchedEffect
                            if (motionEnabled) {
                                kotlinx.coroutines.delay((Motion.MICRO + Motion.PHASE + 60).toLong())
                            }
                            pullEnabled = rawPullEnabled
                        }
                        val movablePageBody = remember {
                            androidx.compose.runtime.movableContentOf<@Composable () -> Unit> { content ->
                                content()
                            }
                        }
                        val pageBody: @Composable () -> Unit = {
                            if (pageTab == StoreFilterTab.UPDATABLE) {
                                val enterSlidePx = with(LocalDensity.current) { 10.dp.roundToPx() }
                                AnimatedContent(
                                    targetState = activeEmptyErrorKind != null,
                                    transitionSpec = {
                                        if (motionEnabled) {
                                            (
                                                fadeIn(tween(Motion.PHASE, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate)) +
                                                    slideInVertically(tween(Motion.PHASE, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate)) { enterSlidePx } togetherWith
                                                    fadeOut(tween(Motion.PRESS))
                                                ).using(null)
                                        } else {
                                            (EnterTransition.None togetherWith ExitTransition.None).using(null)
                                        }
                                    },
                                    label = "updatableEmptyErrorPage",
                                    modifier = Modifier.fillMaxSize(),
                                ) { showEmptyError ->
                                    if (showEmptyError) {
                                        val emptyErrorMinHeight = (pagerViewportHeight - bottomPad - extraBottomPadding)
                                            .coerceAtLeast(0.dp) * 0.68f
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(
                                                    start = 16.dp,
                                                    end = 16.dp,
                                                    top = contentTopPad + listTopPad,
                                                    bottom = 32.dp + bottomPad + extraBottomPadding,
                                                ),
                                        ) {
                                            AnimatedContent(
                                                targetState = lastEmptyErrorKind,
                                                transitionSpec = {
                                                    if (motionEnabled) {
                                                        (fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                                                            fadeOut(tween(Motion.PRESS))).using(null)
                                                    } else {
                                                        (EnterTransition.None togetherWith ExitTransition.None).using(null)
                                                    }
                                                },
                                                label = "updatableEmptyErrorKind",
                                                modifier = tabJump.pageModifier(page).fillMaxWidth().heightIn(min = emptyErrorMinHeight),
                                            ) { mode ->
                                                val checkProgress by vm.checkProgress.collectAsStateWithLifecycle()
                                                val rawProgressLabel = storeCheckProgressLabel(checkProgress)
                                                var lastProgressLabel by remember { mutableStateOf(rawProgressLabel) }
                                                androidx.compose.runtime.SideEffect {
                                                    if (checkProgress != null || backgroundChecking) {
                                                        lastProgressLabel = rawProgressLabel
                                                    }
                                                }
                                                // 重试成功切离失败页的 80ms 淡出期间保持「正在检查…」态，避免按钮瞬间闪回「重试」；
                                                // 若本次由下拉手势触发，下拉头已承接旋转反馈，按钮仅静态禁用避免双转圈
                                                val keepErrorBusy = backgroundChecking || activeEmptyErrorKind == null
                                                val buttonOwnsBusy = keepErrorBusy && !pullTriggeredCheck
                                                when (mode) {
                                                    "permission" -> {
                                                        StatusPage(
                                                            icon = ImageVector.vectorResource(R.drawable.ic_shield),
                                                            title = stringResource(R.string.store_permission_needed),
                                                            subtitle = if (keepErrorBusy) {
                                                                lastProgressLabel
                                                            } else {
                                                                stringResource(R.string.store_permission_settings)
                                                            },
                                                            actionLabel = stringResource(
                                                                if (requestedAppListPermOnce) R.string.store_permission_open_settings
                                                                else R.string.store_permission_grant,
                                                            ),
                                                            onAction = ::requestAppListAccess,
                                                            actionEnabled = !keepErrorBusy,
                                                            actionBusyText = if (buttonOwnsBusy) stringResource(R.string.store_checking_empty_title) else null,
                                                            modifier = Modifier.fillMaxWidth().heightIn(min = emptyErrorMinHeight),
                                                        )
                                                    }
                                                    else -> {
                                                        val failedCount = state.failedStores.size
                                                        val singleFailedName = if (failedCount == 1) {
                                                            state.failedStores.keys.firstOrNull()
                                                                ?.let { StoreCatalog.descriptorOf(it) }
                                                                ?.let { stringResource(it.nameRes) }
                                                        } else null
                                                        val incompleteSubtitle = when {
                                                            keepErrorBusy -> lastProgressLabel
                                                            singleFailedName != null -> stringResource(
                                                                R.string.store_check_incomplete_single_source,
                                                                singleFailedName,
                                                            )
                                                            failedCount >= 2 -> stringResource(
                                                                R.string.store_check_incomplete_multi_sources,
                                                                failedCount,
                                                            )
                                                            else -> stringResource(R.string.store_check_incomplete_generic)
                                                        }
                                                        StatusPage(
                                                            isError = true,
                                                            title = stringResource(R.string.store_check_incomplete),
                                                            subtitle = incompleteSubtitle,
                                                            subtitleMinLines = 2,
                                                            actionLabel = stringResource(R.string.retry),
                                                            onAction = {
                                                                pullTriggeredCheck = false
                                                                vm.refresh(showCheckDone)
                                                            },
                                                            actionEnabled = !keepErrorBusy,
                                                            actionBusyText = if (buttonOwnsBusy) stringResource(R.string.store_checking_empty_title) else null,
                                                            secondaryActionLabel = stringResource(R.string.store_check_view_details),
                                                            onSecondaryAction = { showCheckDetails = true },
                                                            secondaryActionEnabled = !checking && activeEmptyErrorKind != null,
                                                            modifier = Modifier.fillMaxWidth().heightIn(min = emptyErrorMinHeight),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        pageListContent()
                                    }
                                }
                            } else {
                                pageListContent()
                            }
                        }
                        if (pullEnabled) {
                            CandyPullToRefresh(
                                requestState = pullRequestState,
                                refreshing = { it },
                                onRefresh = onPullRefresh,
                                pullToRefreshState = pagePullState,
                                topAppBarScrollBehavior = null,
                                topOffset = contentTopPad,
                                // 仅允许用户手指手动下拉拉出「正在刷新」圆圈，点按钮/重试/浮层重查不重复拽出下拉头
                                observeExternalRefresh = false,
                                holdRefreshingHeader = holdPullHeader,
                                active = pagerState.settledPage == page,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                movablePageBody(pageBody)
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxSize()) {
                                movablePageBody(pageBody)
                            }
                        }
                    }
                    }
        }
    }

    var pendingExcludePkg by remember { mutableStateOf<String?>(null) }
    var pendingInstallPermDialog by remember { mutableStateOf(false) }
    LaunchedEffect(sheetPackage) {
        if (sheetPackage != null) {
            pendingExcludePkg = null
            pendingInstallPermDialog = false
        }
    }
    // 弹层始终保持在组合树中（show 直通 CandySheet），确保关闭时播放完整退场动画
    val sysSettingsUnavailableMsg = stringResource(R.string.system_settings_unavailable)
    StoreUpdateSheet(
        show = sheetItem != null,
        item = sheetItem,
        autoInstall = state.autoInstall,
        pinnedStoreId = state.pinnedSources[sheetPackage],
        signatures = state.signatures,
        shouldPromptMetered = vm::shouldPromptMetered,
        onDismiss = { sheetPackage = null },
        onDismissFinished = {
            val pkg = pendingExcludePkg
            if (sheetPackage == null && pkg != null) {
                pendingExcludePkg = null
                vm.excludePackage(pkg)
                feedback.showMessage(
                    text = resources.getString(R.string.store_excluded_toast),
                    actionLabel = resources.getString(R.string.undo),
                    onAction = { vm.unexcludePackage(pkg) },
                )
            } else if (sheetPackage == null && pendingInstallPermDialog) {
                pendingInstallPermDialog = false
                showInstallPermDialog = true
            }
        },
        onDownload = vm::startUpdate,
        onCancelDownload = { sheetItem?.let { vm.cancelDownload(it.local.packageName) } },
        onInstallReady = { pkg, expected ->
            if (installer.canRequestInstalls()) {
                vm.installReady(pkg, expected)
            } else {
                pendingInstallPermDialog = true
                sheetPackage = null
            }
        },
        singleChecking = singleCheckPackage != null || checking,
        checkingThisApp = singleCheckPackage != null && singleCheckPackage == sheetPackage,
        onCheckSingle = {
            val local = sheetItem?.local ?: return@StoreUpdateSheet
            vm.checkSingleApp(local) { result ->
                val (message, error) = when (result) {
                    SingleStoreCheckResult.FOUND -> resources.getString(R.string.store_single_found) to false
                    SingleStoreCheckResult.UP_TO_DATE -> resources.getString(R.string.store_single_up_to_date) to false
                    SingleStoreCheckResult.INCOMPLETE -> resources.getString(R.string.store_check_incomplete) to true
                    SingleStoreCheckResult.NO_ELIGIBLE_STORE -> resources.getString(R.string.store_no_eligible_source) to false
                }
                feedback.showMessage(message, isError = error)
            }
        },
        onOpenSystemInfo = {
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            sheetPackage = null
            runQuietly {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
        onPinSource = { sid -> sheetItem?.let { vm.pinSource(it.local.packageName, sid) } },
        onSkipVersion = { code ->
            val item = sheetItem ?: return@StoreUpdateSheet
            val pkg = item.local.packageName
            vm.setSkippedVersion(pkg, code)
            feedback.showMessage(
                text = resources.getString(R.string.store_skipped_toast),
                actionLabel = resources.getString(R.string.undo),
                onAction = { vm.setSkippedVersion(pkg, item.skippedThrough, expected = code) },
            )
        },
        onUnskipVersion = {
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            vm.setSkippedVersion(pkg, null)
        },
        onDeleteDownloaded = {
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            vm.deleteDownloaded(pkg) { freed ->
                if (freed > 0L) {
                    feedback.showMessage(
                        resources.getString(R.string.store_apk_deleted, io.candy.tick.util.CountFormat.formatBytes(freed)),
                    )
                }
            }
        },
        onOpenInMarket = { storeId ->
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            openInMarket(storeId, pkg)
        },
        onOpenInSystemMarket = {
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            openInMarket(systemStoreId, pkg)
        },
        onExcludeApp = {
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            pendingExcludePkg = pkg
            sheetPackage = null
        },
        onUnexcludeApp = {
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            vm.unexcludePackage(pkg)
            feedback.showMessage(
                text = resources.getString(R.string.store_unexcluded_toast),
                actionLabel = resources.getString(R.string.undo),
                onAction = { vm.excludePackage(pkg) },
            )
        },
        onClearSignature = { storeId ->
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            vm.clearSignatureVerdict(pkg, storeId)
            feedback.showMessage(resources.getString(R.string.store_reverify_signature_toast))
        },
        onInspectApp = onOpenAppDetail?.let { open ->
            {
                val pkg = sheetItem?.local?.packageName ?: return@let
                sheetPackage = null
                open(pkg)
            }
        },
        manualDownloadStateFlow = vm.manualDownloadState,
        preserveManualDownload = pendingInstallPermDialog,
        onLookupManualLatest = vm::lookupManualLatest,
        onStartManualDownload = vm::startManualDownload,
        onInstallManualReady = { pkg ->
            if (installer.canRequestInstalls()) {
                vm.installManualReady(pkg)
            } else {
                pendingInstallPermDialog = true
                sheetPackage = null
            }
        },
        onCancelManualDownload = vm::cancelManualDownload,
        onClearManualFailure = vm::clearManualFailure,
    )

    StoreCheckDetailsSheet(
        show = showCheckDetails && state.enabledStores.isNotEmpty(),
        state = state,
        checking = checking,
        progressFlow = vm.checkProgress,
        onRetryCheck = {
            pullTriggeredCheck = false
            vm.refresh(showCheckDone)
        },
        onManageSources = {
            showCheckDetails = false
            onOpenStoreSettings()
        },
        onClearDownloaded = {
            vm.clearAllDownloaded { freed ->
                if (freed > 0L) {
                    feedback.showMessage(
                        resources.getString(R.string.store_apks_cleared, io.candy.tick.util.CountFormat.formatBytes(freed)),
                    )
                }
            }
        },
        onDismiss = { showCheckDetails = false },
    )

    StoreMoreSheet(
        show = showMoreSheet,
        activeTab = currentTab,
        hasEnabledStores = state.enabledStores.isNotEmpty(),
        ignorableCount = ignorableTargets.size,
        onSkipAll = {
            showMoreSheet = false
            val prev = vm.skipAllUpdatable(ignorableTargets)
            if (prev.isNotEmpty()) {
                feedback.showMessage(
                    text = resources.getQuantityString(R.plurals.store_skip_all_toast, prev.size, prev.size),
                    actionLabel = resources.getString(R.string.undo),
                    onAction = { vm.restoreSkippedVersions(prev) },
                )
            }
        },
        onDismiss = { showMoreSheet = false },
    )

    StoreInstalledFilterSheet(
        show = showFilterSheet,
        selected = installedFilter,
        allCount = state.allInstalled.size,
        userCount = userAppCount,
        systemCount = systemAppCount,
        headlessCount = headlessAppCount,
        excludedCount = excludedAppCount,
        showHeadless = state.includeSystemApps && headlessAppCount > 0,
        onSelect = { filter ->
            if (installedFilter != filter) {
                suppressInstalledBatchAnim = true
                installedFilter = filter
                scope.launch {
                    installedListState.scrollToItem(0)
                }
            }
        },
        onDismiss = { showFilterSheet = false },
    )

    StoreInstalledSortSheet(
        show = showSortSheet,
        mode = state.installedSortMode,
        ascending = state.installedSortAscending,
        onSelect = { mode ->
            vm.selectInstalledSort(mode)
            val st = installedListState
            if (st.firstVisibleItemIndex > 0 || st.firstVisibleItemScrollOffset > 0) {
                scope.launch {
                    if (motionEnabled) st.animateScrollToItem(0) else st.scrollToItem(0)
                }
            }
        },
        onDismiss = { showSortSheet = false },
    )

    MeteredDownloadConfirmSheet(
        show = pendingBatch != null,
        sizeBytes = pendingBatch?.estimatedBytes,
        isBatch = true,
        onConfirm = {
            pendingBatch?.let { startBatch(it, meteredConfirmed = true) }
            pendingBatch = null
        },
        onDismiss = { pendingBatch = null },
    )
    io.candy.tick.ui.detail.DetailConfirmationSheet(
        show = showInstallPermDialog,
        title = stringResource(R.string.install_perm_dialog_title),
        message = stringResource(R.string.install_perm_dialog_body),
        confirmText = stringResource(R.string.install_perm_dialog_action),
        onConfirm = {
            showInstallPermDialog = false
            if (!installer.openInstallPermissionSettings()) {
                feedback.showMessage(sysSettingsUnavailableMsg, isError = true, errorCode = "E-SYS")
            }
        },
        onDismiss = { showInstallPermDialog = false },
    )
}

/** 商店列表顶部汇总行动按钮：统一委托 [io.candy.tick.ui.common.CompactActionButton]，与卡片右侧按钮共享 12dp Squircle 风格。 */
@Composable
private fun StoreSummaryActionPill(
    text: String,
    tone: io.candy.tick.ui.common.CompactActionTone,
    tabularDigits: Boolean = false,
    enabled: Boolean = true,
    @androidx.annotation.DrawableRes leadingIcon: Int? = null,
    onClick: () -> Unit,
) {
    io.candy.tick.ui.common.CompactActionButton(
        text = text,
        tone = tone,
        onClick = onClick,
        enabled = enabled,
        tabularDigits = tabularDigits,
        leadingIcon = leadingIcon,
    )
}

/** 商店更新首次无缓存扫描骨架卡（与各页签 StoreAppCard 同尺寸结构，共享呼吸时钟遵循 DESIGN.md §4.2） */
@Composable
private fun StoreAppSkeletonCard(
    index: Int,
    pulseState: androidx.compose.runtime.State<Float>?,
    announceLoading: Boolean,
    showThirdLine: Boolean,
    showTrailingAction: Boolean,
    modifier: Modifier = Modifier,
) {
    val baseColor = skeletonBaseColor()
    val staticAlpha = skeletonStaticAlpha()
    val loadingDesc = stringResource(R.string.store_checking_empty_title)
    val titleWidth = when (index % 4) {
        0 -> 0.50f
        1 -> 0.62f
        2 -> 0.44f
        else -> 0.56f
    }
    val subWidth = when (index % 4) {
        0 -> 0.74f
        1 -> 0.64f
        2 -> 0.78f
        else -> 0.68f
    }
    val metaWidth = when (index % 4) {
        0 -> 0.56f
        1 -> 0.66f
        2 -> 0.48f
        else -> 0.60f
    }
    CandyCard(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                if (announceLoading) {
                    contentDescription = loadingDesc
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(io.candy.tick.ui.common.AppIconSpec.CardSize)
                    .drawBehind {
                        drawRoundRect(
                            color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha),
                            cornerRadius = CornerRadius(io.candy.tick.ui.theme.CandyRadius.Control.toPx()),
                        )
                    },
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (showThirdLine) 7.dp else 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(titleWidth)
                        .heightIn(min = 14.dp)
                        .drawBehind {
                            drawRoundRect(
                                color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha),
                                cornerRadius = CornerRadius(io.candy.tick.ui.theme.CandyRadius.Compact.toPx()),
                            )
                        },
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(subWidth)
                        .heightIn(min = 11.dp)
                        .drawBehind {
                            drawRoundRect(
                                color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha),
                                cornerRadius = CornerRadius(io.candy.tick.ui.theme.CandyRadius.Compact.toPx()),
                            )
                        },
                )
                if (showThirdLine) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(metaWidth)
                            .heightIn(min = 10.dp)
                            .drawBehind {
                                drawRoundRect(
                                    color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha),
                                    cornerRadius = CornerRadius(io.candy.tick.ui.theme.CandyRadius.Compact.toPx()),
                                )
                            },
                    )
                }
            }
            if (showTrailingAction) {
                Box(
                    modifier = Modifier
                        .size(width = 64.dp, height = 34.dp)
                        .drawBehind {
                            drawRoundRect(
                                color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha),
                                cornerRadius = CornerRadius(io.candy.tick.ui.theme.CandyRadius.Control.toPx()),
                            )
                        },
                )
            }
        }
    }
}
