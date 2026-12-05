package io.candy.tick.ui.store

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.InputLimits
import io.candy.tick.ui.common.TextFieldActionButton
import io.candy.tick.ui.common.clearTextFieldAction
import io.candy.tick.ui.common.rememberAppIcon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.errorCode
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreCheckProgress
import io.candy.tick.data.store.StoreDownloadFailure
import io.candy.tick.data.store.StoreSystemAppPolicy
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.ui.common.CandyPullToRefresh
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.MeteredDownloadConfirmSheet
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.collectPressTint
import io.candy.tick.ui.common.copyTextWithFeedback
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.refreshRotation
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.MonoTokenStyle
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun StoreUpdatesScreen(
    onBack: () -> Unit,
    onOpenStoreSettings: () -> Unit,
) {
    val context = LocalContext.current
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
    androidx.compose.runtime.LaunchedEffect(state.enabledStores, state.lastCheckComplete) {
        if (state.enabledStores.isNotEmpty() && state.lastCheckComplete == null) vm.refresh()
    }
    var activeTab by rememberSaveable { mutableStateOf(StoreFilterTab.UPDATABLE) }
    var installedFilter by rememberSaveable { mutableStateOf(AllInstalledFilter.ALL) }
    var sheetPackage by remember { mutableStateOf<String?>(null) }
    var pendingBatch by remember { mutableStateOf<StoreBatchPlan?>(null) }
    var showCheckDetails by rememberSaveable { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val installer = app.container.installManager
    var canInstall by remember(installer) { mutableStateOf(installer.canRequestInstalls()) }
    androidx.lifecycle.compose.LifecycleResumeEffect(installer) {
        canInstall = installer.canRequestInstalls()
        onPauseOrDispose { }
    }
    val batch = remember(state.updatable, state.autoInstall, canInstall) { state.batchPlan(canInstall) }
    fun startBatch(plan: StoreBatchPlan, meteredConfirmed: Boolean) {
        val started = vm.updateAll(plan, meteredConfirmed, installer.canRequestInstalls())
        if (started > 0) Feedback.show(resources.getString(R.string.store_batch_started))
    }
    val showCheckDone: (StoreCheckSummary) -> Unit = { result ->
        if (!result.complete) {
            Feedback.show(resources.getString(R.string.store_check_incomplete), isError = true)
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
            Feedback.show(resources.getString(R.string.store_open_market_unavailable), isError = true)
        }
    }

    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val copyPkgLabel = stringResource(R.string.copy_label_package_name)
    val pagerState = rememberPagerState(
        initialPage = StoreFilterTab.entries.indexOf(activeTab).coerceAtLeast(0),
        pageCount = { StoreFilterTab.entries.size },
    )
    LaunchedEffect(pagerState.settledPage) {
        activeTab = StoreFilterTab.entries[pagerState.settledPage]
    }
    val listStates = listOf(
        rememberLazyListState(),
        rememberLazyListState(),
        rememberLazyListState(),
    )
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    val lifecycleOwner = LocalLifecycleOwner.current
    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val currentTab = StoreFilterTab.entries[pagerState.currentPage]
    val searchAllowed = currentTab == StoreFilterTab.ALL_INSTALLED &&
        (state.allInstalled.isNotEmpty() || showSearch)
    val searchActive = showSearch && currentTab == StoreFilterTab.ALL_INSTALLED
    val searchVisibility = remember { MutableTransitionState(searchActive) }.apply { targetState = searchActive }
    val clearSearch = clearTextFieldAction(searchFocus) { query = "" }
    fun closeSearch() {
        keyboard?.hide()
        query = ""
        showSearch = false
    }
    LaunchedEffect(currentTab) {
        if (currentTab != StoreFilterTab.ALL_INSTALLED && (showSearch || query.isNotEmpty())) {
            closeSearch()
        }
    }
    BackHandler(enabled = searchActive, onBack = ::closeSearch)
    val pullState = rememberPullToRefreshState()

    val userAppCount = remember(state.allInstalled) { state.allInstalled.count { !it.local.isSystemApp } }
    val systemAppCount = remember(state.allInstalled) { state.allInstalled.count { it.local.isSystemApp } }
    val headlessAppCount = remember(state.allInstalled) { state.allInstalled.count { !it.local.hasLauncher } }
    LaunchedEffect(headlessAppCount) {
        if (installedFilter == AllInstalledFilter.HEADLESS && headlessAppCount == 0) {
            installedFilter = AllInstalledFilter.ALL
        }
    }
    val filteredAllInstalled = remember(state.allInstalled, installedFilter, query) {
        val scoped = when (installedFilter) {
            AllInstalledFilter.ALL -> state.allInstalled
            AllInstalledFilter.USER -> state.allInstalled.filter { !it.local.isSystemApp }
            AllInstalledFilter.SYSTEM -> state.allInstalled.filter { it.local.isSystemApp }
            AllInstalledFilter.HEADLESS -> state.allInstalled.filter { !it.local.hasLauncher }
        }
        val term = query.trim()
        if (term.isEmpty()) scoped
        else scoped.filter { it.local.displayName.contains(term, true) || it.local.packageName.contains(term, true) }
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
    var crossTabJumping by remember { mutableStateOf(false) }
    val jumpPosition = remember { Animatable(pagerState.currentPage.toFloat()) }
    var jumpJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val crossTabAlpha = remember { Animatable(1f) }
    val crossTabShift = remember { Animatable(0f) }
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start && crossTabJumping) {
                jumpJob?.cancel()
                crossTabJumping = false
                crossTabAlpha.snapTo(1f)
                crossTabShift.snapTo(0f)
            }
        }
    }
    val tabPosition = remember(pagerState) {
        derivedStateOf {
            if (crossTabJumping) {
                jumpPosition.value.coerceIn(0f, (StoreFilterTab.entries.size - 1).toFloat())
            } else {
                (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    .coerceIn(0f, (StoreFilterTab.entries.size - 1).toFloat())
            }
        }
    }

    val sheetItem = sheetPackage?.let { pkg -> state.allInstalled.firstOrNull { it.local.packageName == pkg } }
    val singleCheckPackage by vm.singleCheckPackage.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = Color.Transparent,
        topBar = {
            SecondaryScrollToTopBar(
                title = stringResource(R.string.store_updates_title),
                onBack = onBack,
                onTitleClick = { scope.launch { listStates[pagerState.currentPage].scrollToTop(motionEnabled) } },
                endActions = {
                        AnimatedVisibility(
                            visible = searchAllowed,
                            enter = if (motionEnabled) {
                                expandHorizontally(tween(Motion.PRESS), expandFrom = Alignment.Start, clip = false) +
                                    fadeIn(tween(Motion.MICRO, delayMillis = Motion.PRESS))
                            } else EnterTransition.None,
                            exit = if (motionEnabled) {
                                fadeOut(tween(Motion.MICRO)) +
                                    shrinkHorizontally(tween(Motion.PRESS, delayMillis = Motion.MICRO), shrinkTowards = Alignment.Start, clip = false)
                            } else ExitTransition.None,
                        ) {
                            PressIconButton(
                                onClick = { if (showSearch) closeSearch() else showSearch = true },
                                contentDescription = stringResource(if (showSearch) R.string.close_search else R.string.action_search),
                                containerColor = Color.Unspecified,
                                glass = true,
                            ) {
                                AnimatedContent(
                                    targetState = showSearch,
                                    transitionSpec = {
                                        if (motionEnabled) {
                                            (
                                                fadeIn(tween(Motion.MICRO, delayMillis = 40)) +
                                                    scaleIn(tween(Motion.PHASE, easing = Motion.Decelerate), initialScale = 0.78f) togetherWith
                                                    fadeOut(tween(90)) +
                                                    scaleOut(tween(110), targetScale = 0.78f)
                                                ).using(SizeTransform(clip = false))
                                        } else {
                                            fadeIn(snap()) togetherWith fadeOut(snap())
                                        }
                                    },
                                    label = "storeSearchToggle",
                                ) { active ->
                                    Icon(
                                        imageVector = ImageVector.vectorResource(if (active) R.drawable.ic_back else R.drawable.ic_search),
                                        contentDescription = null,
                                        tint = if (active) scheme.primaryVariant else scheme.onBackground,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                        if (state.enabledStores.isNotEmpty()) {
                            PressIconButton(
                                onClick = { vm.refresh(showCheckDone) },
                                contentDescription = stringResource(if (checking) R.string.store_checking_empty_title else R.string.store_recheck_now),
                                busy = checking,
                                containerColor = Color.Unspecified,
                                glass = true,
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
                                    contentDescription = null,
                                    tint = if (checking) scheme.primaryVariant else scheme.onBackground,
                                    modifier = Modifier.refreshRotation(checking),
                                )
                            }
                        }
                        PressIconButton(
                            onClick = { showMoreSheet = true },
                            contentDescription = stringResource(R.string.store_more_actions),
                            containerColor = Color.Unspecified,
                            glass = true,
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_more),
                                contentDescription = null,
                                tint = scheme.onBackground,
                            )
                        }
                    },
            )
        },
    ) { padding ->
        if (state.enabledStores.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                StatusPage(
                    icon = ImageVector.vectorResource(R.drawable.ic_package),
                    title = stringResource(R.string.store_empty_no_source_title),
                    subtitle = stringResource(R.string.store_empty_no_source_desc),
                    actionLabel = stringResource(R.string.store_choose_stores),
                    onAction = onOpenStoreSettings,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            val topPad = padding.calculateTopPadding()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPad, bottom = padding.calculateBottomPadding()),
            ) {
                    StoreTabs(
                        selected = currentTab,
                        position = tabPosition,
                        items = listOf(
                            StoreTabItem(stringResource(R.string.store_tab_updatable_name), state.availableCount, R.drawable.ic_download),
                            StoreTabItem(stringResource(R.string.store_tab_all_name), state.allInstalled.size, R.drawable.ic_package),
                            StoreTabItem(stringResource(R.string.store_tab_skipped_name), state.skipped.size, R.drawable.ic_hide),
                        ),
                        onSelect = { tab ->
                            val idx = StoreFilterTab.entries.indexOf(tab)
                            if (idx >= 0) {
                                val startPos = tabPosition.value
                                val distance = kotlin.math.abs(idx - pagerState.currentPage)
                                jumpJob?.cancel()
                                if (!motionEnabled) {
                                    crossTabJumping = false
                                    scope.launch { pagerState.scrollToPage(idx) }
                                } else if (distance > 1) {
                                    // 跨页切换（如 可更新 ↔ 已忽略）：直接落位目标页，避免中间「已安装」页与搜索按钮一闪而过；
                                    // 滑块保持平滑过渡，目标页轻淡入并同向微移 12dp。
                                    val dir = if (idx > pagerState.currentPage) 1f else -1f
                                    jumpJob = scope.launch {
                                        crossTabJumping = true
                                        try {
                                            jumpPosition.snapTo(startPos)
                                            crossTabAlpha.snapTo(0.25f)
                                            crossTabShift.snapTo(dir)
                                            pagerState.scrollToPage(idx)
                                            val spec = tween<Float>(Motion.PHASE, easing = Motion.Decelerate)
                                            val slideThumb = launch { jumpPosition.animateTo(idx.toFloat(), spec) }
                                            val fadePage = launch { crossTabAlpha.animateTo(1f, tween(Motion.MICRO, easing = Motion.Decelerate)) }
                                            val shiftPage = launch { crossTabShift.animateTo(0f, spec) }
                                            slideThumb.join()
                                            fadePage.join()
                                            shiftPage.join()
                                        } finally {
                                            if (jumpJob == coroutineContext[kotlinx.coroutines.Job]) {
                                                crossTabJumping = false
                                                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                                                    crossTabAlpha.snapTo(1f)
                                                    crossTabShift.snapTo(0f)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    crossTabJumping = false
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                            }
                        },
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(top = 4.dp, bottom = 6.dp),
                    )
                    AnimatedVisibility(
                        visibleState = searchVisibility,
                        enter = if (motionEnabled) {
                            expandVertically(tween(Motion.PANEL)) + fadeIn(tween(Motion.PANEL))
                        } else EnterTransition.None,
                        exit = if (motionEnabled) {
                            shrinkVertically(tween(Motion.PANEL)) + fadeOut(tween(Motion.PANEL))
                        } else ExitTransition.None,
                    ) {
                        CandyTextField(
                            value = query,
                            onValueChange = { query = it },
                            maxLength = InputLimits.SEARCH,
                            singleLine = true,
                            label = stringResource(R.string.picker_search_app),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                            trailingIcon = if (query.isNotEmpty()) {
                                { TextFieldActionButton(onClick = clearSearch) }
                            } else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocus)
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        LaunchedEffect(searchActive) {
                            if (searchActive) {
                                snapshotFlow { searchVisibility.isIdle }.first { it }
                                if (lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED) {
                                    searchFocus.requestFocus()
                                }
                            }
                        }
                    }
                    CandyPullToRefresh(
                        requestState = vm.pullRefreshing,
                        refreshing = { it },
                        onRefresh = { if (!checking) vm.onPullRefresh(showCheckDone) },
                        pullToRefreshState = pullState,
                        topAppBarScrollBehavior = null,
                        topOffset = 0.dp,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val pageTab = StoreFilterTab.entries[page]
                            val pageListState = listStates[page]
                            val pageItems = when (pageTab) {
                                StoreFilterTab.UPDATABLE -> state.updatable
                                StoreFilterTab.ALL_INSTALLED -> filteredAllInstalled
                                StoreFilterTab.SKIPPED -> state.skipped
                            }
                            LazyColumn(
                                state = pageListState,
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 4.dp,
                                    bottom = 32.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (crossTabJumping && page == pagerState.currentPage) {
                                            alpha = crossTabAlpha.value
                                            translationX = 12.dp.toPx() * crossTabShift.value
                                        }
                                    }
                                    .candyScrollBar(
                                        state = pageListState,
                                        trackPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
                                    )
                                    .topEdgeFeather(progress = { topFeatherProgress(pageListState) }),
                            ) {
                                item(key = "check_summary") {
                                    StoreCheckSummaryCard(state, checking, vm.checkProgress, onDetails = { showCheckDetails = true })
                                }

                                if (pageTab == StoreFilterTab.ALL_INSTALLED) {
                                    item(key = "installed_filter") {
                                        InstalledFilterBar(
                                            selected = installedFilter,
                                            allCount = state.allInstalled.size,
                                            userCount = userAppCount,
                                            systemCount = systemAppCount,
                                            headlessCount = headlessAppCount,
                                            showHeadless = state.includeSystemApps && headlessAppCount > 0,
                                            onSelect = { installedFilter = it },
                                        )
                                    }
                                }

                                if (pageItems.isEmpty() && (pageTab != StoreFilterTab.UPDATABLE || state.lastCheckComplete == true)) {
                                    item(key = "empty_tab") {
                                        val emptyMod = if (motionEnabled && pageTab == StoreFilterTab.ALL_INSTALLED) {
                                            Modifier.animateItem(
                                                fadeInSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                                fadeOutSpec = null,
                                                placementSpec = null,
                                            )
                                        } else Modifier
                                        when (pageTab) {
                                            StoreFilterTab.UPDATABLE -> StatusPage(
                                                icon = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                                title = stringResource(R.string.store_empty_updatable_title),
                                                subtitle = stringResource(R.string.store_empty_updatable_desc),
                                                modifier = Modifier.fillParentMaxHeight(0.60f).fillMaxWidth(),
                                            )
                                            StoreFilterTab.ALL_INSTALLED -> if (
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
                                                    modifier = emptyMod.fillParentMaxHeight(0.55f).fillMaxWidth(),
                                                )
                                            } else {
                                                StatusPage(
                                                    icon = ImageVector.vectorResource(R.drawable.ic_package),
                                                    title = stringResource(when {
                                                        query.isNotBlank() -> R.string.picker_no_match
                                                        checking && state.lastCheckComplete == null -> R.string.store_reading_apps
                                                        else -> R.string.store_empty_all
                                                    }),
                                                    modifier = emptyMod.fillParentMaxHeight(0.55f).fillMaxWidth(),
                                                )
                                            }
                                            StoreFilterTab.SKIPPED -> StatusPage(
                                                icon = ImageVector.vectorResource(R.drawable.ic_hide),
                                                title = stringResource(R.string.store_empty_skipped),
                                                subtitle = stringResource(R.string.store_empty_skipped_desc),
                                                modifier = Modifier.fillParentMaxHeight(0.60f).fillMaxWidth(),
                                            )
                                        }
                                    }
                                } else {
                                    items(
                                        pageItems,
                                        key = { it.local.packageName },
                                    ) { row ->
                                        val task = if (row.task is StoreTaskState.Downloading) {
                                            val taskFlow = remember(row.local.packageName, vm) {
                                                vm.tasks.map { it[row.local.packageName] }.distinctUntilChanged()
                                            }
                                            taskFlow.collectAsStateWithLifecycle(initialValue = row.task).value
                                        } else row.task
                                        val itemAnimMod = if (!motionEnabled) {
                                            Modifier
                                        } else if (pageTab == StoreFilterTab.ALL_INSTALLED) {
                                            // 「已安装」支持筛选切换与搜索过滤：批量替换时禁用 fadeOut/placement，
                                            // 避免旧卡片残影叠在新卡片上或大量项跨行乱飞，仅新入场项轻淡入。
                                            Modifier.animateItem(
                                                fadeInSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                                fadeOutSpec = null,
                                                placementSpec = null,
                                            )
                                        } else {
                                            Modifier.animateItem(
                                                fadeInSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                                                fadeOutSpec = tween(Motion.MICRO),
                                                placementSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                                            )
                                        }
                                        StoreAppCard(
                                            row = if (task == row.task) row else row.copy(task = task),
                                            onCardClick = { sheetPackage = row.local.packageName },
                                            onCardLongClick = {
                                                copyTextWithFeedback(context, haptic, copyPkgLabel, row.local.packageName)
                                            },
                                            onRetry = {
                                                val release = row.displayedRelease
                                                if (release != null && row.isConfirmed(release) && !vm.shouldPromptMetered(release.exactSizeBytes ?: 0L)) {
                                                    vm.startUpdate(row.local, release, meteredConfirmed = false)
                                                } else {
                                                    sheetPackage = row.local.packageName
                                                }
                                            },
                                            onInstallReady = { expected -> vm.installReady(row.local.packageName, expected) },
                                            onCancel = { vm.cancelDownload(row.local.packageName) },
                                            onDismissError = { vm.clearFailure(row.local.packageName) },
                                            onOpenInMarket = { storeId -> openInMarket(storeId, row.local.packageName) },
                                            onUnskip = { vm.setSkippedVersion(row.local.packageName, null) },
                                            modifier = itemAnimMod,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

    // 弹层始终保持在组合树中（show 直通 CandySheet），确保关闭时播放完整液态玻璃退场动画
    StoreUpdateSheet(
        show = sheetItem != null,
        item = sheetItem,
        autoInstall = state.autoInstall,
        pinnedStoreId = state.pinnedSources[sheetPackage],
        signatures = state.signatures,
        shouldPromptMetered = vm::shouldPromptMetered,
        onDismiss = { sheetPackage = null },
        onDownload = vm::startUpdate,
        onInstallReady = vm::installReady,
        singleChecking = singleCheckPackage != null || checking,
        checkingThisApp = singleCheckPackage != null && singleCheckPackage == sheetPackage,
        onCheckSingle = {
            val local = sheetItem?.local ?: return@StoreUpdateSheet
            vm.checkSingleApp(local) { result ->
                val (message, error) = when (result) {
                    SingleStoreCheckResult.FOUND -> resources.getString(R.string.store_single_found, local.displayName) to false
                    SingleStoreCheckResult.UP_TO_DATE -> resources.getString(R.string.store_single_up_to_date, local.displayName) to false
                    SingleStoreCheckResult.INCOMPLETE -> resources.getString(R.string.store_check_incomplete) to true
                    SingleStoreCheckResult.NO_ELIGIBLE_STORE -> resources.getString(R.string.store_no_eligible_source) to false
                }
                Feedback.show(message, isError = error)
            }
        },
        onOpenSystemInfo = {
            val pkg = sheetItem?.local?.packageName ?: return@StoreUpdateSheet
            sheetPackage = null
            runCatching {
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
            Feedback.show(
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
                    Feedback.show(
                        resources.getString(R.string.store_apk_deleted, Formatter.formatShortFileSize(context, freed)),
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
            sheetPackage = null
            vm.excludePackage(pkg)
            Feedback.show(
                text = resources.getString(R.string.store_excluded_toast),
                actionLabel = resources.getString(R.string.undo),
                onAction = { vm.unexcludePackage(pkg) },
            )
        },
    )

    StoreCheckDetailsSheet(
        show = showCheckDetails && state.enabledStores.isNotEmpty(),
        state = state,
        checking = checking,
        onClearDownloaded = {
            vm.clearAllDownloaded { freed ->
                if (freed > 0L) {
                    Feedback.show(
                        resources.getString(R.string.store_apk_deleted, Formatter.formatShortFileSize(context, freed)),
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
        updateAllCount = batch.count,
        downloadingCount = downloadingPackages.size,
        ignorableCount = ignorableTargets.size,
        skippedCount = state.skipped.size,
        onUpdateAll = {
            showMoreSheet = false
            if (batch.downloads.isNotEmpty() && vm.shouldPromptMetered(batch.estimatedBytes ?: 0L)) {
                pendingBatch = batch
            } else {
                startBatch(batch, meteredConfirmed = false)
            }
        },
        onCancelAllDownloads = {
            showMoreSheet = false
            val canceled = vm.cancelAllDownloads(downloadingPackages)
            if (canceled > 0) {
                Feedback.show(resources.getQuantityString(R.plurals.store_cancel_all_downloads_toast, canceled, canceled))
            }
        },
        onSkipAll = {
            showMoreSheet = false
            val prev = vm.skipAllUpdatable(ignorableTargets)
            if (prev.isNotEmpty()) {
                Feedback.show(
                    text = resources.getQuantityString(R.plurals.store_skip_all_toast, prev.size, prev.size),
                    actionLabel = resources.getString(R.string.undo),
                    onAction = { vm.restoreSkippedVersions(prev) },
                )
            }
        },
        onUnskipAll = {
            showMoreSheet = false
            val pkgs = state.skipped.map { it.local.packageName }
            val prev = vm.unskipAll(pkgs)
            if (prev.isNotEmpty()) {
                Feedback.show(
                    text = resources.getQuantityString(R.plurals.store_unskip_all_toast, prev.size, prev.size),
                    actionLabel = resources.getString(R.string.undo),
                    onAction = { vm.restoreSkippedVersions(prev) },
                )
            }
        },
        onOpenSettings = {
            showMoreSheet = false
            onOpenStoreSettings()
        },
        onDismiss = { showMoreSheet = false },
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
}

private enum class AllInstalledFilter { ALL, USER, SYSTEM, HEADLESS }

@Composable
private fun InstalledFilterBar(
    selected: AllInstalledFilter,
    allCount: Int,
    userCount: Int,
    systemCount: Int,
    headlessCount: Int,
    showHeadless: Boolean,
    onSelect: (AllInstalledFilter) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val haptic = LocalHapticFeedback.current
    val entries = buildList {
        add(Triple(AllInstalledFilter.ALL, stringResource(R.string.store_filter_all), allCount))
        add(Triple(AllInstalledFilter.USER, stringResource(R.string.store_filter_user), userCount))
        add(Triple(AllInstalledFilter.SYSTEM, stringResource(R.string.store_filter_system), systemCount))
        if (showHeadless) {
            add(Triple(AllInstalledFilter.HEADLESS, stringResource(R.string.store_filter_headless), headlessCount))
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        entries.forEach { (filter, label, count) ->
            val isSelected = filter == selected
            val source = remember(filter) { MutableInteractionSource() }
            val press = remember(filter) { Animatable(0f) }
            LaunchedEffect(source) { collectPressTint(source, press) {} }
            val bg by animateColorAsState(
                targetValue = if (isSelected) scheme.primary.copy(alpha = 0.14f) else scheme.secondaryVariant,
                animationSpec = if (motion) tween(Motion.MICRO) else snap(),
                label = "filterChipBg",
            )
            val fg by animateColorAsState(
                targetValue = if (isSelected) scheme.primaryVariant else scheme.onBackgroundVariant,
                animationSpec = if (motion) tween(Motion.MICRO) else snap(),
                label = "filterChipFg",
            )
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        val s = if (motion) 1f - 0.035f * press.value else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(shape)
                    .background(bg)
                    .selectable(
                        selected = isSelected,
                        interactionSource = source,
                        indication = null,
                        role = androidx.compose.ui.semantics.Role.Tab,
                        onClick = {
                            if (!isSelected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(filter)
                            }
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                    color = fg,
                    maxLines = 1,
                    softWrap = false,
                )
                if (count > 0) {
                    Text(
                        text = count.toString(),
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = fg.copy(alpha = if (isSelected) 0.90f else 0.72f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

private data class StoreMoreSnapshot(
    val activeTab: StoreFilterTab,
    val hasEnabledStores: Boolean,
    val updateAllCount: Int,
    val downloadingCount: Int,
    val ignorableCount: Int,
    val skippedCount: Int,
)

@Composable
private fun StoreMoreSheet(
    show: Boolean,
    activeTab: StoreFilterTab,
    hasEnabledStores: Boolean,
    updateAllCount: Int,
    downloadingCount: Int,
    ignorableCount: Int,
    skippedCount: Int,
    onUpdateAll: () -> Unit,
    onCancelAllDownloads: () -> Unit,
    onSkipAll: () -> Unit,
    onUnskipAll: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val cardShape = RoundedCornerShape(14.dp)
    val groupBg = sheetCardColor()
    val actionBadgeBg = scheme.primary.copy(alpha = 0.14f)
    val dangerBadgeBg = scheme.errorContainer.copy(alpha = 0.55f)

    // 退场动画期间保留最后一次展开时的快照，防止点击批量操作后列表瞬间清空导致浮层高度塌缩
    val liveSnapshot = StoreMoreSnapshot(
        activeTab = activeTab,
        hasEnabledStores = hasEnabledStores,
        updateAllCount = updateAllCount,
        downloadingCount = downloadingCount,
        ignorableCount = ignorableCount,
        skippedCount = skippedCount,
    )
    var cachedSnapshot by remember { mutableStateOf(liveSnapshot) }
    if (show) cachedSnapshot = liveSnapshot
    val snap = if (show) liveSnapshot else cachedSnapshot

    val showUpdateAll = snap.hasEnabledStores && snap.activeTab == StoreFilterTab.UPDATABLE && snap.updateAllCount > 0
    val showCancelDownloads = snap.hasEnabledStores &&
        (snap.activeTab == StoreFilterTab.UPDATABLE || snap.activeTab == StoreFilterTab.ALL_INSTALLED) &&
        snap.downloadingCount > 0
    val showSkipAll = snap.hasEnabledStores && snap.activeTab == StoreFilterTab.UPDATABLE && snap.ignorableCount > 0
    val showUnskipAll = snap.hasEnabledStores && snap.activeTab == StoreFilterTab.SKIPPED && snap.skippedCount > 0
    val hasBatchGroup = showUpdateAll || showCancelDownloads || showSkipAll || showUnskipAll

    CandySheet(
        show = show,
        title = stringResource(R.string.store_more_actions),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (hasBatchGroup) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(groupBg),
                ) {
                    var rendered = 0
                    if (showUpdateAll) {
                        StoreSheetActionRow(
                            icon = R.drawable.ic_download,
                            title = stringResource(R.string.store_update_all),
                            summary = pluralStringResource(R.plurals.store_batch_count, snap.updateAllCount, snap.updateAllCount),
                            titleColor = scheme.onSurface,
                            iconTint = scheme.primaryVariant,
                            badgeBg = actionBadgeBg,
                            onClick = onUpdateAll,
                        )
                        rendered++
                    }
                    if (showCancelDownloads) {
                        if (rendered > 0) StoreMoreDivider()
                        StoreSheetActionRow(
                            icon = R.drawable.ic_close_circle,
                            title = stringResource(R.string.store_cancel_all_downloads),
                            summary = pluralStringResource(R.plurals.store_batch_count, snap.downloadingCount, snap.downloadingCount),
                            titleColor = scheme.onErrorContainer,
                            iconTint = scheme.onErrorContainer,
                            badgeBg = dangerBadgeBg,
                            onClick = onCancelAllDownloads,
                        )
                        rendered++
                    }
                    if (showSkipAll) {
                        if (rendered > 0) StoreMoreDivider()
                        StoreSheetActionRow(
                            icon = R.drawable.ic_hide,
                            title = stringResource(R.string.store_skip_all),
                            summary = pluralStringResource(R.plurals.store_batch_count, snap.ignorableCount, snap.ignorableCount),
                            titleColor = scheme.onSurface,
                            iconTint = scheme.primaryVariant,
                            badgeBg = actionBadgeBg,
                            onClick = onSkipAll,
                        )
                        rendered++
                    }
                    if (showUnskipAll) {
                        if (rendered > 0) StoreMoreDivider()
                        StoreSheetActionRow(
                            icon = R.drawable.ic_show,
                            title = stringResource(R.string.store_unskip_all),
                            summary = pluralStringResource(R.plurals.store_batch_count, snap.skippedCount, snap.skippedCount),
                            titleColor = scheme.onSurface,
                            iconTint = scheme.primaryVariant,
                            badgeBg = actionBadgeBg,
                            onClick = onUnskipAll,
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(groupBg),
            ) {
                StoreSheetActionRow(
                    icon = R.drawable.ic_settings,
                    title = stringResource(R.string.store_more_settings),
                    summary = null,
                    titleColor = scheme.onSurface,
                    iconTint = scheme.primaryVariant,
                    badgeBg = actionBadgeBg,
                    onClick = onOpenSettings,
                )
            }
        }
    }
}

@Composable
private fun StoreMoreDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 60.dp, end = 16.dp)
            .height(0.5.dp)
            .background(sheetDividerColor()),
    )
}

@Composable
private fun StoreSheetActionRow(
    icon: Int,
    title: String,
    summary: String?,
    titleColor: Color,
    iconTint: Color,
    badgeBg: Color,
    onClick: () -> Unit,
) {
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        title = title,
        summary = summary,
        titleColor = BasicComponentDefaults.titleColor(color = titleColor),
        startAction = {
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(icon),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        onClick = onClick,
    )
}

@Composable
private fun StoreCheckSummaryCard(
    state: StoreUpdatesUiState,
    checking: Boolean,
    progressFlow: kotlinx.coroutines.flow.StateFlow<StoreCheckProgress?>,
    onDetails: () -> Unit,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val scheme = MiuixTheme.colorScheme
    val available = state.availableCount
    val pending = state.pendingCandidateCount
    var lastProgress by remember { mutableStateOf<StoreCheckProgress?>(null) }
    SideEffect {
        if (!checking) lastProgress = null
        else if (progress != null) lastProgress = progress
    }
    val displayedProgress = progress ?: lastProgress
    val staticTitle = when {
        available > 0 -> null
        pending > 0 -> pluralStringResource(R.plurals.store_pending_candidate_count, pending, pending)
        state.lastCheckComplete == false -> stringResource(R.string.store_check_incomplete)
        state.lastCheckComplete == null -> stringResource(R.string.store_not_checked_yet)
        else -> stringResource(R.string.store_check_complete)
    }
    val titleMode = if (available > 0) "available" else staticTitle.orEmpty()
    var lastAvailable by remember { mutableIntStateOf(available.coerceAtLeast(1)) }
    if (available > 0) lastAvailable = available
    val subtitle = when {
        checking -> storeCheckProgressLabel(displayedProgress)
        available > 0 && pending > 0 -> pluralStringResource(R.plurals.store_pending_candidate_count, pending, pending)
        state.lastCheckComplete == false && state.failedStores.isNotEmpty() ->
            stringResource(R.string.store_incomplete_source_count, state.failedStores.size)
        state.lastCheckComplete == false -> stringResource(R.string.store_check_retry_hint)
        state.lastCheckedAt != null -> stringResource(R.string.store_last_checked, relTimeString(state.lastCheckedAt))
        else -> stringResource(R.string.store_check_start_hint)
    }
    PressableCard(onClick = onDetails, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            val motion = rememberMotionEnabled()
            val titleStyle = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum")
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AnimatedContent(
                        targetState = titleMode,
                        modifier = Modifier.fillMaxWidth(),
                        transitionSpec = {
                            if (motion) {
                                (fadeIn(tween(Motion.MICRO)) togetherWith fadeOut(tween(90))).using(null)
                            } else {
                                (EnterTransition.None togetherWith ExitTransition.None).using(null)
                            }
                        },
                        label = "storeSummaryTitle",
                    ) { shownMode ->
                        if (shownMode == "available") {
                            val sentinel = 987654321
                            val locale = java.util.Locale.getDefault()
                            val template = stringResource(R.string.store_available_count, sentinel)
                            val marker = String.format(locale, "%d", sentinel)
                            val markerIdx = template.indexOf(marker)
                            if (markerIdx >= 0) {
                                val prefix = template.substring(0, markerIdx)
                                val suffix = template.substring(markerIdx + marker.length)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (prefix.isNotEmpty()) {
                                        Text(
                                            text = prefix,
                                            style = titleStyle,
                                            color = scheme.onSurfaceContainer,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                    AnimatedContent(
                                        targetState = lastAvailable,
                                        transitionSpec = {
                                            if (motion) {
                                                val dir = if (targetState >= initialState) 1 else -1
                                                (fadeIn(tween(Motion.MICRO)) + slideInVertically(tween(Motion.MICRO)) { dir * it / 4 }) togetherWith
                                                    (fadeOut(tween(90)) + slideOutVertically(tween(90)) { -dir * it / 4 })
                                            } else {
                                                EnterTransition.None togetherWith ExitTransition.None
                                            }.using(SizeTransform(clip = false))
                                        },
                                        label = "storeSummaryCount",
                                    ) { shownCount ->
                                        Text(
                                            text = String.format(locale, "%d", shownCount),
                                            style = titleStyle,
                                            color = scheme.onSurfaceContainer,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                    if (suffix.isNotEmpty()) {
                                        Text(
                                            text = suffix,
                                            style = titleStyle,
                                            color = scheme.onSurfaceContainer,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.store_available_count, lastAvailable),
                                    modifier = Modifier.fillMaxWidth(),
                                    style = titleStyle,
                                    color = scheme.onSurfaceContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Text(
                                shownMode,
                                modifier = Modifier.fillMaxWidth(),
                                style = titleStyle,
                                color = scheme.onSurfaceContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    AnimatedContent(
                        targetState = subtitle,
                        modifier = Modifier.fillMaxWidth(),
                        transitionSpec = {
                            if (motion) {
                                (fadeIn(tween(Motion.MICRO)) togetherWith fadeOut(tween(90))).using(null)
                            } else {
                                (EnterTransition.None togetherWith ExitTransition.None).using(null)
                            }
                        },
                        label = "storeSummarySubtitle",
                    ) { shownSubtitle ->
                        Text(
                            shownSubtitle,
                            modifier = Modifier.fillMaxWidth(),
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_info),
                    contentDescription = stringResource(R.string.store_check_details),
                    tint = scheme.onSurfaceContainerVariant,
                )
            }
            if (checking && displayedProgress != null && displayedProgress.total > 0) {
                val ratio by animateFloatAsState(
                    targetValue = (displayedProgress.completed.toFloat() / displayedProgress.total).coerceIn(0f, 1f),
                    animationSpec = if (motion) tween(Motion.PROGRESS, easing = Motion.Decelerate) else snap(),
                    label = "storeCheckBar",
                )
                Box(Modifier.matchParentSize().padding(horizontal = 14.dp, vertical = 5.dp)) {
                    LinearProgressIndicator(
                        progress = ratio,
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun storeCheckProgressLabel(progress: StoreCheckProgress?): String {
    if (progress == null) return stringResource(R.string.store_checking_empty_title)
    val runningNames = progress.runningStoreIds
        .take(2)
        .mapNotNull { id -> StoreCatalog.descriptorOf(id)?.let { stringResource(it.nameRes) } }
        .joinToString(stringResource(R.string.list_separator))
    return if (runningNames.isNotBlank()) {
        stringResource(R.string.store_checking_progress_names, progress.completed, progress.total, runningNames)
    } else {
        stringResource(R.string.store_checking_progress, progress.completed, progress.total)
    }
}

@Composable
private fun StoreCheckDetailsSheet(
    show: Boolean,
    state: StoreUpdatesUiState,
    checking: Boolean,
    onClearDownloaded: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val haptic = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(14.dp)
    val cardBg = sheetCardColor()
    val dividerColor = sheetDividerColor()

    val isIncomplete = !checking && state.lastCheckComplete == false
    val isComplete = !checking && state.lastCheckComplete == true
    val statusIcon = when {
        checking -> R.drawable.ic_refresh
        isComplete -> R.drawable.ic_check_circle
        else -> R.drawable.ic_info
    }
    val statusBadgeBg = when {
        isIncomplete -> scheme.errorContainer.copy(alpha = 0.55f)
        checking || isComplete -> scheme.primary.copy(alpha = 0.14f)
        else -> scheme.secondaryVariant
    }
    val statusIconTint = when {
        isIncomplete -> scheme.onErrorContainer
        checking || isComplete -> scheme.primaryVariant
        else -> scheme.onSurfaceContainerVariant
    }
    val statusTitle = when {
        checking -> stringResource(R.string.store_checking_empty_title)
        isIncomplete -> stringResource(R.string.store_check_incomplete)
        isComplete -> stringResource(R.string.store_check_complete)
        else -> stringResource(R.string.store_not_checked_yet)
    }
    val statusSubtitle = when {
        checking -> stringResource(R.string.store_checking_empty_desc)
        state.lastCheckedAt != null -> stringResource(R.string.store_last_full_check, relTimeString(state.lastCheckedAt))
        else -> stringResource(R.string.store_check_start_hint)
    }

    var cachedBytes by remember { mutableStateOf(state.downloadedCacheBytes) }
    if (state.downloadedCount > 0 && state.downloadedCacheBytes > 0L) {
        cachedBytes = state.downloadedCacheBytes
    }
    val displayBytes = if (state.downloadedCount > 0) state.downloadedCacheBytes else cachedBytes

    CandySheet(show = show, title = stringResource(R.string.store_check_details), onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. 检查状态概览卡
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(cardBg),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(statusBadgeBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(statusIcon),
                            contentDescription = null,
                            tint = statusIconTint,
                            modifier = Modifier
                                .size(20.dp)
                                .then(if (checking) Modifier.refreshRotation(true) else Modifier),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = statusTitle,
                            style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = statusSubtitle,
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (isIncomplete && state.failedStores.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .height(1.dp)
                            .background(dividerColor),
                    )
                    Text(
                        text = stringResource(R.string.store_check_retry_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            // 2. 已启用来源与异常明细卡
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${stringResource(R.string.store_check_enabled_sources_title)} · ${state.enabledStores.size}",
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(cardBg),
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.enabledStores.forEach { id ->
                            val name = StoreCatalog.descriptorOf(id)?.let { stringResource(it.nameRes) } ?: id
                            val failed = isIncomplete && id in state.failedStores
                            val chipBg = if (failed) {
                                scheme.errorContainer.copy(alpha = 0.55f)
                            } else {
                                scheme.surface.copy(alpha = 0.72f)
                            }
                            val dotColor = when {
                                failed -> scheme.error
                                isComplete || (isIncomplete && !failed) -> scheme.primaryVariant
                                else -> scheme.onSurfaceContainerVariant.copy(alpha = 0.45f)
                            }
                            val textColor = if (failed) scheme.onErrorContainer else scheme.onSurfaceContainer
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(chipBg)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                Text(
                                    text = name,
                                    style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                                    color = textColor,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    if (isIncomplete && state.failedStores.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .height(1.dp)
                                .background(dividerColor),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.failedStores.forEach { (id, reason) ->
                                val name = StoreCatalog.descriptorOf(id)?.let { stringResource(it.nameRes) } ?: id
                                val message = when (reason) {
                                    "E-TIME" -> stringResource(R.string.store_sources_timed_out, name)
                                    "E-NET" -> stringResource(R.string.store_sources_unreachable, name)
                                    "E-DATA" -> stringResource(R.string.store_sources_unreadable, name)
                                    else -> {
                                        val base = stringResource(R.string.store_failed_sources, name)
                                        if (reason?.startsWith("HTTP ") == true || reason?.startsWith("API ") == true) {
                                            Feedback.withErrorCode(base, reason)
                                        } else base
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(scheme.error),
                                    )
                                    Text(
                                        text = message,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = scheme.onSurfaceContainerVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. 已下载安装包清理卡（按需展开/平滑收起）
            AnimatedVisibility(
                visible = state.downloadedCount > 0,
                enter = if (motion) {
                    expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
                } else EnterTransition.None,
                exit = if (motion) {
                    shrinkVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeOut(tween(Motion.MICRO))
                } else ExitTransition.None,
                label = "storeCheckClearApks",
            ) {
                val clearLabel = if (displayBytes > 0L) {
                    stringResource(
                        R.string.store_clear_cached_apks_size,
                        Formatter.formatShortFileSize(context, displayBytes),
                    )
                } else {
                    stringResource(R.string.store_clear_cached_apks)
                }
                DeleteDownloadedApkButton(
                    bytes = displayBytes,
                    label = clearLabel,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClearDownloaded()
                    },
                )
            }
        }
    }
}

private sealed interface StoreCardRightAction {
    data object Downloading : StoreCardRightAction
    data object Verifying : StoreCardRightAction
    data object Installing : StoreCardRightAction
    data class Ready(val ready: StoreTaskState.ReadyToInstall) : StoreCardRightAction
    data class Failed(
        val reason: StoreDownloadFailure,
        val storeId: String,
        val canSwitchSource: Boolean,
    ) : StoreCardRightAction
    data object Skipped : StoreCardRightAction
    data class Update(val pendingRecheck: Boolean) : StoreCardRightAction
    data object None : StoreCardRightAction

    val phaseKey: Any
        get() = when (this) {
            is Ready -> "ready"
            is Failed -> "failed:${reason.name}:$canSwitchSource"
            is Update -> "update:$pendingRecheck"
            else -> this
        }
}

private enum class StoreCardFooterPhase {
    RESOLVING, PROGRESS, WARNING_32BIT, FAILED, NONE,
}

@Composable
private fun StoreCardStatusPill(
    text: String,
    accent: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (accent) scheme.primary.copy(alpha = 0.12f) else scheme.secondaryVariant)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
            color = if (accent) scheme.primaryVariant else scheme.onSurfaceContainerVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun StoreAppCard(
    row: StoreUpdateRowItem,
    onCardClick: () -> Unit,
    onCardLongClick: () -> Unit,
    onRetry: () -> Unit,
    onInstallReady: (StoreTaskState.ReadyToInstall) -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    onOpenInMarket: (String) -> Unit,
    onUnskip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val pkg = row.local.packageName
    val icon = rememberAppIcon(pkg)
    val task = row.recommendedTask
    val rightAction = when (task) {
        is StoreTaskState.Downloading -> StoreCardRightAction.Downloading
        is StoreTaskState.Verifying -> StoreCardRightAction.Verifying
        is StoreTaskState.Installing -> StoreCardRightAction.Installing
        is StoreTaskState.ReadyToInstall -> StoreCardRightAction.Ready(task)
        is StoreTaskState.Failed -> StoreCardRightAction.Failed(
            reason = task.reason,
            storeId = task.storeId,
            canSwitchSource = task.reason == StoreDownloadFailure.SIGNATURE_MISMATCH && row.best != null,
        )
        null -> when {
            row.isSkipped -> StoreCardRightAction.Skipped
            row.best != null -> StoreCardRightAction.Update(pendingRecheck = row.hasPendingCandidate)
            else -> StoreCardRightAction.None
        }
    }
    val footerPhase = when (task) {
        is StoreTaskState.Downloading -> if (task.resolving) StoreCardFooterPhase.RESOLVING else StoreCardFooterPhase.PROGRESS
        is StoreTaskState.ReadyToInstall -> if (task.is32BitWarning) StoreCardFooterPhase.WARNING_32BIT else StoreCardFooterPhase.NONE
        is StoreTaskState.Failed -> StoreCardFooterPhase.FAILED
        else -> StoreCardFooterPhase.NONE
    }
    val phaseDuration = if (motion) Motion.PHASE else 0
    PressableCard(
        onClick = onCardClick,
        onLongClick = onCardLongClick,
        onLongClickLabel = stringResource(R.string.action_copy_item, stringResource(R.string.copy_label_package_name)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                StoreAppIconSlot(icon = icon, size = 44.dp, corner = 12.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.local.displayName,
                        style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val release = row.displayedRelease
                    val needsReview = task == null && release?.let { !row.isConfirmed(it) } == true
                    val sourceId = task?.storeId ?: release?.storeId
                    val version = task?.versionName ?: release?.versionName
                    if (sourceId != null && version != null) {
                        val storeName = StoreCatalog.descriptorOf(sourceId)?.let { stringResource(it.nameRes) } ?: sourceId
                        val sourceCount = row.update?.candidates?.size ?: 1
                        val sourceLabel = if (task == null && sourceCount > 1) {
                            stringResource(R.string.store_sources_multi, storeName, sourceCount)
                        } else storeName
                        Text(
                            text = "${row.local.versionName} → $version",
                            style = MonoTokenStyle,
                            color = if (needsReview) scheme.onSurfaceContainerVariant else scheme.primaryVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val bytes = (task as? StoreTaskState.Downloading)?.totalBytes?.takeIf { it > 0 } ?: release?.sizeBytes ?: 0L
                        val sizePart = if (bytes > 0L) " · ${Formatter.formatShortFileSize(context, bytes)}" else ""
                        Text(
                            text = sourceLabel + if (needsReview) " · " + stringResource(R.string.store_pending_review) else sizePart,
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                        )
                    } else {
                        val status = when {
                            row.isSkipped && row.skippedThrough != null ->
                                stringResource(R.string.store_skipped_status)
                            row.update?.candidates?.isNotEmpty() == true && row.best == null ->
                                stringResource(R.string.store_signature_incompatible_status)
                            row.sourceChecks.values.any { it?.pending == true } ->
                                stringResource(R.string.store_pending_review)
                            else -> null
                        }
                        Text(
                            text = if (status == null) row.local.versionName else "${row.local.versionName} · $status",
                            style = MonoTokenStyle,
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                        )
                    }
                }
                AnimatedContent(
                    targetState = rightAction,
                    contentKey = { it.phaseKey },
                    contentAlignment = Alignment.CenterEnd,
                    transitionSpec = {
                        if (motion) {
                            (fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                scaleIn(tween(Motion.MICRO, easing = Motion.Decelerate), initialScale = 0.94f))
                                .togetherWith(fadeOut(tween(90)))
                                .using(SizeTransform(clip = false) { _, _ -> tween(Motion.MICRO, easing = Motion.Decelerate) })
                        } else {
                            (EnterTransition.None togetherWith ExitTransition.None).using(null)
                        }
                    },
                    label = "storeCardAction",
                ) { shown ->
                    val isCurrent = shown.phaseKey == rightAction.phaseKey
                    when (shown) {
                        StoreCardRightAction.Downloading -> SecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = { if (isCurrent) onCancel() },
                        )
                        StoreCardRightAction.Verifying -> StoreCardStatusPill(
                            text = stringResource(R.string.store_verifying),
                            accent = false,
                        )
                        StoreCardRightAction.Installing -> StoreCardStatusPill(
                            text = stringResource(R.string.store_installing),
                            accent = true,
                        )
                        is StoreCardRightAction.Ready -> PrimaryButton(
                            text = stringResource(R.string.store_install_now),
                            onClick = { if (isCurrent) onInstallReady(shown.ready) },
                        )
                        is StoreCardRightAction.Failed -> SecondaryButton(
                            text = when {
                                shown.reason == StoreDownloadFailure.STORE_RESTRICTED -> stringResource(R.string.store_open_in_store)
                                shown.canSwitchSource -> stringResource(R.string.store_switch_source)
                                shown.reason == StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_dismiss_error)
                                else -> stringResource(R.string.retry)
                            },
                            onClick = {
                                if (!isCurrent) return@SecondaryButton
                                when {
                                    shown.reason == StoreDownloadFailure.STORE_RESTRICTED -> onOpenInMarket(shown.storeId)
                                    shown.reason == StoreDownloadFailure.SIGNATURE_MISMATCH && !shown.canSwitchSource -> onDismissError()
                                    shown.canSwitchSource || shown.reason == StoreDownloadFailure.METERED_CONFIRMATION -> onCardClick()
                                    else -> onRetry()
                                }
                            },
                        )
                        StoreCardRightAction.Skipped -> SecondaryButton(
                            text = stringResource(R.string.store_unskip),
                            onClick = { if (isCurrent) onUnskip() },
                        )
                        is StoreCardRightAction.Update -> SecondaryButton(
                            text = stringResource(if (shown.pendingRecheck) R.string.store_action_recheck_single else R.string.store_action_update),
                            onClick = { if (isCurrent) onCardClick() },
                        )
                        StoreCardRightAction.None -> Unit
                    }
                }
            }

            AnimatedContent(
                targetState = footerPhase to task,
                contentKey = { (phase, currentTask) ->
                    if (phase == StoreCardFooterPhase.FAILED) phase to (currentTask as? StoreTaskState.Failed)?.reason
                    else phase
                },
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = { downloadActionTransition(duration = phaseDuration, clip = true) },
                label = "storeCardFooter",
            ) { (phase, footerTask) ->
                when (phase) {
                    StoreCardFooterPhase.RESOLVING -> Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.store_resolving_download),
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    StoreCardFooterPhase.PROGRESS -> {
                        val dl = footerTask as? StoreTaskState.Downloading ?: return@AnimatedContent
                        Column(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(10.dp))
                            val fraction = dl.fraction
                            if (fraction != null) {
                                val smoothProgress by animateFloatAsState(
                                    targetValue = fraction.coerceIn(0f, 1f),
                                    animationSpec = tween(if (motion) Motion.PROGRESS else 0, easing = LinearEasing),
                                    label = "storeCardProgress",
                                )
                                LinearProgressIndicator(progress = smoothProgress, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(progress = null, modifier = Modifier.fillMaxWidth())
                            }
                            if (dl.totalBytes > 0L) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${Formatter.formatShortFileSize(context, dl.bytesRead)} / ${Formatter.formatShortFileSize(context, dl.totalBytes)}",
                                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.onSurfaceContainerVariant,
                                )
                            }
                        }
                    }
                    StoreCardFooterPhase.WARNING_32BIT -> Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.store_32bit_warning),
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.error,
                        )
                    }
                    StoreCardFooterPhase.FAILED -> {
                        val failed = footerTask as? StoreTaskState.Failed ?: return@AnimatedContent
                        Column(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(8.dp))
                            val storeName = StoreCatalog.descriptorOf(failed.storeId)?.let { stringResource(it.nameRes) } ?: failed.storeId
                            val baseMsg = when (failed.reason) {
                                StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_err_signature_mismatch, storeName)
                                StoreDownloadFailure.STORE_RESTRICTED -> stringResource(R.string.store_err_download_restricted, storeName)
                                StoreDownloadFailure.VERIFY_HASH -> stringResource(R.string.store_err_verify_hash)
                                StoreDownloadFailure.VERIFY_ARCHIVE -> stringResource(R.string.store_err_verify_archive)
                                StoreDownloadFailure.INSTALL_FAILED -> stringResource(R.string.store_err_install_failed)
                                StoreDownloadFailure.BUNDLE_INSTALLER_REQUIRED -> stringResource(R.string.bundle_installer_required)
                                StoreDownloadFailure.METERED_CONFIRMATION -> stringResource(R.string.store_confirm_final_size)
                                StoreDownloadFailure.NETWORK -> stringResource(if (failed.error == io.candy.tick.data.SourceError.StorageFull) R.string.err_storage_full else R.string.store_err_download_failed)
                            }
                            val msg = Feedback.withErrorCode(baseMsg, failed.errorCode ?: failed.error?.errorCode)
                            Text(
                                text = msg,
                                style = MiuixTheme.textStyles.footnote1,
                                color = scheme.error,
                            )
                        }
                    }
                    // 零高满宽占位：收起时仅纵向收缩高度，避免宽度同步缩零导致进度条被横向裁切
                    StoreCardFooterPhase.NONE -> Spacer(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
