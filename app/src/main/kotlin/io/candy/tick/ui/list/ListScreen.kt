package io.candy.tick.ui.list

import io.candy.tick.data.isInaccessible
import io.candy.tick.ui.common.FeatherBrushCache
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import androidx.compose.ui.text.style.TextOverflow
import io.candy.tick.ui.common.drawSearchHeaderVeil
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandySpacing

import android.view.ViewTreeObserver
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import io.candy.tick.data.model.SyncStatus
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.layoutBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.candy.tick.CandyTickApp
import io.candy.tick.ui.common.FocusOnOpen
import io.candy.tick.R
import io.candy.tick.ui.common.ErrorBanner
import io.candy.tick.ui.common.ScrollToTopTitle
import io.candy.tick.ui.common.TextFieldActionButton
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.clearTextFieldAction
import io.candy.tick.ui.common.scrollToTop
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.RefreshState
import top.yukonga.miuix.kmp.basic.Scaffold
import io.candy.tick.ui.common.TopBarIconButton
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import io.candy.tick.ui.common.TopBarActionRow
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled


private enum class HomeBodyState { SEARCH_EMPTY, EMPTY_REPOS, LIST }

private enum class HomeSlotAction { COLLAPSE, MARK_ALL_READ }

private const val SLOT_SWITCH_GUARD_MS = 350L

private class SortSheetSession(val initial: SortOrder) {
    var open by mutableStateOf(true)
    var selected by mutableStateOf(initial)
}

internal class CardReadViewport {
    val bounds = LayoutBoundsHolder()
    var focusInterval by mutableStateOf<Any?>(null)
        private set

    fun onWindowFocusChanged(focused: Boolean) {
        focusInterval = if (focused) focusInterval ?: Any() else null
    }
}

@Composable
fun ListScreen(
    onAdd: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenStoreUpdates: () -> Unit = {},
    onOpenStoreSettings: (() -> Unit)? = null,
    onOpenTokenSettings: () -> Unit = onOpenSettings,
    embeddedInBottomNav: Boolean = false,
    isTopRoute: Boolean = true,
    reselectSignal: Int = 0,
    extraBottomPadding: Dp = 0.dp,
) {
    val app = LocalContext.current.applicationContext as CandyTickApp
    val storeSlice by remember(app) {
        app.container.appStateStore.state
            .map { it.settings.storePrefs to it.storeState }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = remember(app) { readStoreSlice(app) },
    )
    val (storePrefs, storeState) = storeSlice
    val storeChecking = app.container.storeUpdateChecker.checking
    val checkingApps by storeChecking.collectAsStateWithLifecycle()
    var storeCardVisible by remember { mutableStateOf(false) }
    LaunchedEffect(storePrefs.isActive) {
        if (!storePrefs.isActive) storeCardVisible = false
    }
    val resources = LocalResources.current
    val vm: ListViewModel = viewModel {
        ListViewModel(app.container.repoRepository, app.container.repoDownloadHost, app, createSavedStateHandle())
    }
    fun leaveHome(navigate: () -> Unit) {
        vm.titleSync.leave(vm.syncStatus.value)
        navigate()
    }
    // 从安装器返回（ON_RESUME）：本机版本可能已变（装完新 APK），通知 VM 重算版本对比
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val view = LocalView.current
    val readViewport = remember(view) { CardReadViewport() }
    DisposableEffect(view, readViewport) {
        // A dialog or notification shade can take window focus while the Activity stays resumed.
        val listener = ViewTreeObserver.OnWindowFocusChangeListener(readViewport::onWindowFocusChanged)
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        readViewport.onWindowFocusChanged(view.hasWindowFocus())
        onDispose {
            view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
            readViewport.onWindowFocusChanged(false)
        }
    }
    var sortSheet by remember(vm) { mutableStateOf<SortSheetSession?>(null) }
    var cardActionItem by remember(vm) { mutableStateOf<ListViewModel.RepoListItem?>(null) }
    var cardActionOpen by remember(vm) { mutableStateOf(false) }
    var pendingCardAction by remember(vm) { mutableStateOf<(() -> Unit)?>(null) }
    var keepReadingOrder by remember(vm) { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, vm) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> vm.onAppResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> vm.titleSync.leave(vm.syncStatus.value)
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> keepReadingOrder = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            vm.titleSync.leave(vm.syncStatus.value)
        }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val refreshingCards by vm.manualCardRefresh.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val syncResult = rememberSyncResult(vm, lifecycleOwner.lifecycle)
    val scheme = MiuixTheme.colorScheme
    // 瞬时反馈走全局 FeedbackHost（撤销动作由胶囊承载）
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val emptyScroll = rememberScrollState()
    // 标题「已在顶部」判定：derivedStateOf 只在越过边界时重组标题（isScrolledPastTop 首帧即同步检查偏移量，避免切回已滚页时顶栏先清晰再模糊）
    val homeAtTop by remember { androidx.compose.runtime.derivedStateOf { !listState.isScrolledPastTop && !listState.isScrollInProgress } }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    // A foreground sync can start after the sheet closes. Keep the just-shown ranking
    // through that update, until the user scrolls, refreshes or leaves this visit.
    // The sort's own requestScrollToItem(0) is not a user drag.
    LaunchedEffect(listState, keepReadingOrder) {
        if (keepReadingOrder) listState.interactionSource.interactions.collect {
            if (it is DragInteraction.Stop) keepReadingOrder = false
        }
    }
    fun refresh(checkAppUpdates: Boolean = true, fromBanner: Boolean = false) {
        keepReadingOrder = false
        vm.refresh(checkAppUpdates, fromBanner = fromBanner)
    }
    // Ranking runs off the main thread. During dismissal only hand over rows for the final choice.
    val holdOrder = sortSheet?.open == true || state.sortOrder != vm.storedSortOrder
    val rows = rememberHomeRows(
        vm, state, listState, lifecycleState == Lifecycle.State.RESUMED, motionEnabled, holdOrder = holdOrder,
        keepReadingOrder = keepReadingOrder,
        headerCount = 1,
    )
    // A sort may bring distant keys into the lazy layout's tracking range. They are existing cards.
    val fadeMembership = motionEnabled && sortSheet == null && !holdOrder && !rows.revealingSort

    // 同步结果使用页面选定的语言，和设置中的语言切换即时一致。
    // 胶囊只在有信息量时出（有更新计数/有失败）；无变化不出——顶栏 ✓ 已确认成功，
    // 卡片圆点缺席已说明无更新，静默即无变化。
    // 时机：等首页把这一轮的结果落实完再报数。最典型的是「打开 App 时后台同步在跑、用户又下拉刷新」：
    // 这一轮归下拉接管，同步一结束提示就到，而下拉头还在收、名次还没切（名次在刷新期间保持旧的，
    // 刷新结束才切到最新，经后台线程回到界面要几帧）。先等下拉刷新收尾、行位移动画走完，
    // 下拉头实际回到原位后才弹。
    val pullState = rememberPullToRefreshState()
    // 仅独立模式（非底栏）下空页仍展示 HomeStoreCard 时允许下拉刷新；底栏模式下空订阅页无可刷内容
    val canPullWithoutRepos = !embeddedInBottomNav && storePrefs.isActive && state.query.isBlank()
    val currentPull by rememberUpdatedState(pullState.takeIf { state.items.isNotEmpty() || canPullWithoutRepos })
    val currentRows by rememberUpdatedState(rows)
    val currentOnOpenTokenSettings by rememberUpdatedState(onOpenTokenSettings)
    LaunchedEffect(syncResult) {
        val d = syncResult ?: return@LaunchedEffect
        if (d.changed == 0 && d.failed == 0) return@LaunchedEffect
        awaitSyncFeedback(vm) {
            val pull = currentPull
            currentRows.motion?.active != true &&
                (pull == null || (pull.refreshState == RefreshState.Idle && pull.dragOffset <= 0f))
        }
        if (lifecycleOwner.lifecycle.currentState != Lifecycle.State.RESUMED ||
            vm.titleSync.interruptedRun === d.run || vm.syncStatus.value !== d
        ) return@LaunchedEffect
        when {
            d.allFailed -> io.candy.tick.ui.common.Feedback.show(
                text = if (d.rateLimited) {
                    // 限流是唯一「可行动」的后台失败（等恢复时间/去配令牌）：报因不报数。
                    // 胶囊是瞬时的，直接给绝对时刻（relTimeUntilString 是组合函数，此处不可用）
                    d.rateLimitRetryAt?.let {
                        // 同一天只给时刻；跨午夜补日期（否则 00:32 读起来像已经过去的时间）
                        val zone = java.time.ZoneId.systemDefault()
                        val pattern = if (it.atZone(zone).toLocalDate() == java.time.LocalDate.now(zone)) "HH:mm" else "MM-dd HH:mm"
                        val clock = java.time.format.DateTimeFormatter.ofPattern(pattern).withZone(zone).format(it)
                        resources.getString(R.string.sync_rate_limited_until, clock)
                    } ?: resources.getString(R.string.sync_rate_limited_plain)
                } else {
                    resources.getQuantityString(R.plurals.sync_result_all_failed, d.failed, d.failed)
                },
                isError = true,
                actionLabel = if (d.rateLimited) resources.getString(R.string.action_configure_token) else null,
                onAction = if (d.rateLimited) { { currentOnOpenTokenSettings() } } else null,
                errorCode = if (d.rateLimited) "HTTP 403" else "E-SYNC",
            )
            d.failed > 0 && d.changed == 0 -> io.candy.tick.ui.common.Feedback.show(
                text = resources.getQuantityString(R.plurals.sync_result_partial_failed, d.failed, d.failed),
                isError = true,
                errorCode = "E-SYNC",
            )
            d.changed > 0 -> {
                val updated = resources.getQuantityString(R.plurals.sync_result_updated, d.changed, d.changed)
                val message = if (d.failed > 0) {
                    resources.getString(R.string.sync_result_with_failures, updated, d.failed)
                } else updated
                io.candy.tick.ui.common.Feedback.show(text = message)
            }
        }
    }
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    var showSearch by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var pendingSearchFocus by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val searchVisibility = remember { MutableTransitionState(showSearch) }.apply { targetState = showSearch }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val clearSearch = clearTextFieldAction(searchFocus) { vm.setQuery("") }
    fun closeSearch() {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        vm.setQuery("")
        pendingSearchFocus = false
        showSearch = false
    }
    androidx.activity.compose.BackHandler(enabled = isTopRoute && showSearch, onBack = ::closeSearch)
    val currentResources by androidx.compose.runtime.rememberUpdatedState(resources)
    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is ListViewModel.Event.Removed -> io.candy.tick.ui.common.Feedback.show(
                    // 带仓库名：连续删除时每次替换肉眼可见——通用文案在连删场景
                    // 看起来像同一条胶囊卡住没走（真机反馈）
                    // 动态读 currentResources，避免应用内热切换语言后沿用旧语言捕获值
                    text = currentResources.getString(R.string.removed_named, event.repo.noteName ?: event.repo.repo),
                    actionLabel = currentResources.getString(R.string.undo),
                    onAction = { vm.restore(event.repo, event.snapshot) },
                    retainOnConfigurationChange = true,
                    // 滑删撤销是唯一救回手段：默认 4.5s 偏短，破坏性撤销放宽到 5s
                    durationMs = 5_000,
                )
                is ListViewModel.Event.MarkedAllRead -> io.candy.tick.ui.common.Feedback.show(
                    text = currentResources.getQuantityString(R.plurals.mark_all_read_toast, event.count, event.count),
                )
            }
        }
    }

    // 通知权限上下文请求：有通知来源时才问（空态首启不过早打扰）；持久化标记保证仅自动问一次，
    // 被拒后不再于每次冷启动重复弹窗，用户可随时在设置页主动开启。
    val notifPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    val hasNotificationSources by vm.hasNotificationSources.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(hasNotificationSources) {
        if (!hasNotificationSources) return@LaunchedEffect
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            !io.candy.tick.data.Notifications.canNotify(app) &&
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                io.candy.tick.data.Notifications.consumeInitialPermissionPrompt(app)
            }
        ) {
            notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var lastHandledReselect by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableIntStateOf(reselectSignal)
    }
    LaunchedEffect(reselectSignal) {
        if (reselectSignal > lastHandledReselect) {
            lastHandledReselect = reselectSignal
            keepReadingOrder = false
            if (state.items.isEmpty()) emptyScroll.scrollToTop(motionEnabled)
            else listState.scrollToTop(motionEnabled)
        }
    }

    val glassEnabled = LocalGlassEffectEnabled.current
    val topBackdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)

    val imeInsets = WindowInsets.ime
    val effectiveImeInsets = remember(imeInsets, extraBottomPadding) {
        if (extraBottomPadding > 0.dp) imeInsets.exclude(WindowInsets(bottom = extraBottomPadding))
        else imeInsets
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            // 键盘弹出（搜索态）时整页收缩到 IME 上方，并扣除内层已预留的悬浮底栏高度，避免空态重复顶偏
            modifier = Modifier.windowInsetsPadding(effectiveImeInsets),
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
                val canCollapse = state.expanded.size >= 2 &&
                    state.items.count { it.repo.id in state.expanded } >= 2
                val visibleUnreadIds = remember(state.items) {
                    state.items.mapNotNull { item ->
                        item.repo.id.takeIf { item.snapshot?.activity?.hasUnread == true }
                    }.toSet()
                }
                val syncInProgress = syncStatus is SyncStatus.Running || state.refreshing || state.bannerRetrying
                var allowMarkAllRead by remember { mutableStateOf(visibleUnreadIds.isNotEmpty() && !syncInProgress) }
                LaunchedEffect(syncInProgress, visibleUnreadIds.isNotEmpty()) {
                    if (visibleUnreadIds.isEmpty()) {
                        allowMarkAllRead = false
                    } else if (!syncInProgress) {
                        allowMarkAllRead = true
                    }
                }
                val slotAction: HomeSlotAction? = when {
                    canCollapse -> HomeSlotAction.COLLAPSE
                    allowMarkAllRead && visibleUnreadIds.isNotEmpty() -> HomeSlotAction.MARK_ALL_READ
                    else -> null
                }
                var lastSlotAction by remember { mutableStateOf(slotAction) }
                if (slotAction != null) lastSlotAction = slotAction
                var collapseSwitchedAtMs by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
                val titleClickAction: () -> Unit = {
                    keepReadingOrder = false
                    val empty = state.items.isEmpty()
                    val atTop = if (empty) {
                        emptyScroll.value == 0 && !emptyScroll.isScrollInProgress
                    } else homeAtTop
                    val visibleExpanded = if (empty) 0 else state.items.count { it.repo.id in state.expanded }
                    when {
                        atTop && visibleExpanded > 0 -> {
                            collapseSwitchedAtMs = android.os.SystemClock.uptimeMillis()
                            vm.collapseAll()
                        }
                        empty -> scope.launch { emptyScroll.scrollToTop(motionEnabled) }
                        else -> scope.launch { listState.scrollToTop(motionEnabled) }
                    }
                }
                val actionButtons: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = slotAction != null,
                        enter = if (motionEnabled) {
                            expandHorizontally(tween(Motion.PRESS), expandFrom = Alignment.End, clip = false) +
                                fadeIn(tween(Motion.MICRO))
                        } else EnterTransition.None,
                        exit = if (motionEnabled) {
                            fadeOut(tween(Motion.PRESS)) +
                                shrinkHorizontally(tween(Motion.PRESS), shrinkTowards = Alignment.End, clip = false)
                        } else ExitTransition.None,
                    ) {
                        val displayAction = lastSlotAction ?: HomeSlotAction.COLLAPSE
                        TopBarIconButton(
                            onClick = {
                                when (slotAction) {
                                    HomeSlotAction.COLLAPSE -> {
                                        collapseSwitchedAtMs = android.os.SystemClock.uptimeMillis()
                                        vm.collapseAll()
                                    }
                                    HomeSlotAction.MARK_ALL_READ -> {
                                        if (android.os.SystemClock.uptimeMillis() - collapseSwitchedAtMs >= SLOT_SWITCH_GUARD_MS) {
                                            vm.markAllRead(visibleUnreadIds)
                                        }
                                    }
                                    null -> Unit
                                }
                            },
                            contentDescription = stringResource(
                                when (displayAction) {
                                    HomeSlotAction.COLLAPSE -> R.string.collapse_all
                                    HomeSlotAction.MARK_ALL_READ -> R.string.mark_all_read
                                },
                            ),
                            modifier = if (slotAction != null) Modifier else Modifier
                                .clearAndSetSemantics { }
                                .focusProperties { canFocus = false },
                        ) {
                            AnimatedContent(
                                targetState = displayAction,
                                transitionSpec = {
                                    if (motionEnabled) {
                                        (
                                            fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                                scaleIn(
                                                    animationSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                                                    initialScale = 0.84f,
                                                ) togetherWith
                                                fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) +
                                                androidx.compose.animation.scaleOut(
                                                    animationSpec = tween(Motion.PRESS, easing = Motion.Decelerate),
                                                    targetScale = 0.84f,
                                                )
                                            ).using(null)
                                    } else {
                                        (EnterTransition.None togetherWith ExitTransition.None).using(null)
                                    }
                                },
                                contentAlignment = Alignment.Center,
                                label = "homeTopSlotAction",
                            ) { active ->
                                Icon(
                                    imageVector = ImageVector.vectorResource(
                                        when (active) {
                                            HomeSlotAction.COLLAPSE -> R.drawable.ic_collapse_all
                                            HomeSlotAction.MARK_ALL_READ -> R.drawable.ic_done_all
                                        },
                                    ),
                                    contentDescription = null,
                                    tint = scheme.onBackground,
                                    modifier = Modifier.size(24.dp), // 顶栏动作图标统一 24dp
                                )
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.items.isNotEmpty() || showSearch,
                        enter = if (motionEnabled) {
                            androidx.compose.animation.expandHorizontally(
                                tween(Motion.PRESS), expandFrom = Alignment.Start, clip = false,
                            ) + androidx.compose.animation.fadeIn(tween(Motion.MICRO, delayMillis = Motion.PRESS))
                        } else EnterTransition.None,
                        exit = if (motionEnabled) {
                            androidx.compose.animation.fadeOut(tween(Motion.MICRO)) +
                                androidx.compose.animation.shrinkHorizontally(
                                    tween(Motion.PRESS, delayMillis = Motion.MICRO),
                                    shrinkTowards = Alignment.Start, clip = false,
                                )
                        } else ExitTransition.None,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (glassEnabled) 8.dp else 0.dp),
                        ) {
                            TopBarIconButton(
                                onClick = {
                                    if (showSearch) {
                                        closeSearch()
                                    } else {
                                        pendingSearchFocus = true
                                        showSearch = true
                                    }
                                },
                                contentDescription = stringResource(
                                    if (showSearch) R.string.close_search else R.string.action_search,
                                ),
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(
                                        if (showSearch) R.drawable.ic_back else R.drawable.ic_search,
                                    ),
                                    contentDescription = null,
                                    tint = if (showSearch) scheme.primaryVariant else scheme.onBackground,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            TopBarIconButton(
                                onClick = { sortSheet = SortSheetSession(vm.storedSortOrder) },
                                contentDescription = stringResource(R.string.sort_title),
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_sort),
                                    contentDescription = null,
                                    tint = scheme.onBackground,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .then(
                                            if (state.sortOrder.ascending) Modifier.graphicsLayer { rotationX = 180f } else Modifier,
                                        ),
                                )
                            }
                        }
                    }
                    if (!embeddedInBottomNav) {
                        TopBarIconButton(
                            onClick = { leaveHome(onOpenSettings) },
                            contentDescription = stringResource(R.string.settings_title),
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_settings),
                                contentDescription = null,
                                tint = scheme.onBackground,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    TopBarIconButton(
                        onClick = { leaveHome(onAdd) },
                        contentDescription = stringResource(R.string.add_repo),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_add),
                            contentDescription = null,
                            tint = scheme.onBackground,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                val pullOwnsStoreCheck = state.items.isEmpty() && canPullWithoutRepos
                val searchOpenForBlur = searchVisibility.currentState || searchVisibility.targetState
                if (glassEnabled && topBackdrop != null) {
                    val isListScrolled = if (state.items.isEmpty()) emptyScroll.value > 0 else !homeAtTop
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (searchOpenForBlur) {
                                    Modifier
                                        .progressiveTextureBlur(
                                            backdrop = topBackdrop,
                                            shape = RectangleShape,
                                            blurRadius = 22f,
                                            gradient = ProgressiveBlur.Top.copy(startFraction = 0.52f, endFraction = 0.94f),
                                        )
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to scheme.background.copy(alpha = 0.72f),
                                                0.48f to scheme.background.copy(alpha = 0.24f),
                                                1.0f to Color.Transparent,
                                            ),
                                        )
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        GlassTopAppBar(
                            title = "",
                            isContentScrolled = isListScrolled,
                            expandable = false,
                            progressiveBlur = !searchOpenForBlur,
                            backdrop = topBackdrop,
                            scrollBehavior = scrollBehavior,
                            bandBrush = if (searchOpenForBlur) {
                                SolidColor(Color.Transparent)
                            } else {
                                GlassTopAppBarDefaults.bandBrush(scheme.background)
                            },
                            navigationIcon = {
                                Row(
                                    modifier = Modifier.padding(start = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ScrollToTopTitle(
                                        text = stringResource(R.string.app_name),
                                        actionLabel = if (homeAtTop &&
                                            state.items.count { it.repo.id in state.expanded } > 0
                                        ) R.string.collapse_all else R.string.scroll_to_top,
                                        onClick = titleClickAction,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    androidx.compose.runtime.key(vm.titleSync.interruptedRun, vm.titleSync.pullOwnedRun, state.refreshing, state.bannerRetrying) {
                                        io.candy.tick.ui.common.SyncDots(
                                            modifier = Modifier.width(18.dp),
                                            running = (syncStatus as? SyncStatus.Running)?.takeIf {
                                                !state.refreshing && !state.bannerRetrying && vm.titleSync.shouldAnimate(it)
                                            },
                                            done = syncResult?.takeIf { !state.refreshing && !state.bannerRetrying && vm.titleSync.shouldAnimate(it.run) },
                                            extraBusy = !embeddedInBottomNav && checkingApps && !storeCardVisible && !state.refreshing && !state.bannerRetrying && !pullOwnsStoreCheck,
                                            extraBusyLabel = stringResource(R.string.store_checking_empty_title),
                                        )
                                    }
                                }
                            },
                            actions = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    actionButtons()
                                }
                            },
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            visibleState = searchVisibility,
                            enter = if (motionEnabled) androidx.compose.animation.expandVertically(
                                animationSpec = androidx.compose.animation.core.tween(Motion.PANEL, easing = Motion.Decelerate),
                                expandFrom = Alignment.Top,
                            ) + androidx.compose.animation.fadeIn(
                                animationSpec = androidx.compose.animation.core.tween(Motion.PHASE, easing = Motion.Decelerate),
                            ) else EnterTransition.None,
                            exit = if (motionEnabled) androidx.compose.animation.shrinkVertically(
                                animationSpec = androidx.compose.animation.core.tween(Motion.PHASE, easing = Motion.Decelerate),
                                shrinkTowards = Alignment.Top,
                            ) + androidx.compose.animation.fadeOut(
                                animationSpec = androidx.compose.animation.core.tween(Motion.MICRO, easing = Motion.Decelerate),
                            ) else ExitTransition.None,
                        ) {
                            io.candy.tick.ui.common.CandyTextField(
                                value = state.query,
                                onValueChange = { vm.setQuery(it) },
                                maxLength = io.candy.tick.ui.common.InputLimits.SEARCH,
                                singleLine = true,
                                label = stringResource(R.string.search_hint),
                                glassBackdrop = topBackdrop,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                                ),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                    onSearch = { keyboard?.hide() },
                                ),
                                trailingIcon = if (state.query.isNotEmpty()) {
                                    { TextFieldActionButton(onClick = clearSearch) }
                                } else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocus)
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 0.dp, bottom = 4.dp),
                            )
                            FocusOnOpen(
                                active = showSearch,
                                pendingFocus = pendingSearchFocus,
                                focusRequester = searchFocus,
                                onFocusConsumed = { pendingSearchFocus = false },
                            )
                        }
                    }
                } else {
                    SmallTopAppBar(
                        title = "",
                        color = scheme.background,
                        scrollBehavior = scrollBehavior,
                        actions = {
                            val minSlots = (if (embeddedInBottomNav) 4 else 5) + (if (slotAction != null) 1 else 0)
                            TopBarActionRow(minimum = 48.dp * minSlots) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ScrollToTopTitle(
                                        text = stringResource(R.string.app_name),
                                        modifier = Modifier.weight(1f, fill = false),
                                        actionLabel = if (homeAtTop &&
                                            state.items.count { it.repo.id in state.expanded } > 0
                                        ) R.string.collapse_all else R.string.scroll_to_top,
                                        onClick = titleClickAction,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    androidx.compose.runtime.key(vm.titleSync.interruptedRun, vm.titleSync.pullOwnedRun, state.refreshing, state.bannerRetrying) {
                                        io.candy.tick.ui.common.SyncDots(
                                            modifier = Modifier.width(18.dp),
                                            running = (syncStatus as? SyncStatus.Running)?.takeIf {
                                                !state.refreshing && !state.bannerRetrying && vm.titleSync.shouldAnimate(it)
                                            },
                                            done = syncResult?.takeIf { !state.refreshing && !state.bannerRetrying && vm.titleSync.shouldAnimate(it.run) },
                                            extraBusy = !embeddedInBottomNav && checkingApps && !storeCardVisible && !state.refreshing && !state.bannerRetrying && !pullOwnsStoreCheck,
                                            extraBusyLabel = stringResource(R.string.store_checking_empty_title),
                                        )
                                    }
                                }
                                actionButtons()
                            }
                        },
                    )
                }
            },
        ) { padding ->
            val topPad = padding.calculateTopPadding()
            val bottomPad = padding.calculateBottomPadding()
            var searchBarHeightPx by remember { mutableIntStateOf(0) }
            val searchBarHeight = with(LocalDensity.current) { searchBarHeightPx.toDp() }
            val contentTopPad = if (glassEnabled && topBackdrop != null) topPad else topPad + searchBarHeight
            val emptyEnterOffsetPx = with(LocalDensity.current) { 8.dp.roundToPx() }
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .captureGlassBackdrop(topBackdrop)
                        .background(scheme.background),
                ) {
                // 内容切换（空态 ⇄ 列表）：始终延伸至屏顶（y=0），通过 contentTopPad 平滑为搜索框让位。
                // 列表 → 空态：列表 80ms 干净退场（退场期冻结末条占位与页脚计数，防跳顶闪 0），
                // 错峰 60ms 后空态以 220ms Decelerate 微缩放柔和落位；
                // 空态 → 列表（如撤销/新增）：空态 80ms 快退，错峰 40ms 后列表纯淡入（不对整页列表做缩放）。
                // 语义修复保留：判空只看 items（此前含 !refreshing，空列表下拉刷新会闪切）
                val bodyState = when {
                    state.items.isNotEmpty() -> HomeBodyState.LIST
                    state.query.isNotBlank() -> HomeBodyState.SEARCH_EMPTY
                    else -> HomeBodyState.EMPTY_REPOS
                }
                AnimatedContent(
                    targetState = bodyState,
                    transitionSpec = {
                        if (!motionEnabled) {
                            (EnterTransition.None togetherWith ExitTransition.None).using(null)
                        } else if (targetState != HomeBodyState.LIST) {
                            val enterSpec = tween<Float>(Motion.PANEL, delayMillis = 60, easing = Motion.Decelerate)
                            val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
                                Motion.PANEL,
                                delayMillis = 60,
                                easing = Motion.Decelerate,
                            )
                            (
                                fadeIn(enterSpec) +
                                    scaleIn(enterSpec, initialScale = 0.96f) +
                                    slideInVertically(slideSpec) { emptyEnterOffsetPx } togetherWith
                                    fadeOut(tween(Motion.PRESS))
                                ).using(null)
                        } else {
                            (
                                fadeIn(tween(Motion.PHASE, delayMillis = 40, easing = Motion.Decelerate)) togetherWith
                                    fadeOut(tween(Motion.PRESS))
                                ).using(null)
                        }
                    },
                    label = "homeEmptyOrList",
                    modifier = Modifier.fillMaxSize(),
                ) { currentBody ->
                if (currentBody != HomeBodyState.LIST) {
                    val emptyHome: @Composable () -> Unit = {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val viewport = Modifier.fillMaxWidth()
                                .verticalScroll(emptyScroll)
                                .heightIn(min = maxHeight)
                            if (currentBody == HomeBodyState.SEARCH_EMPTY) {
                                io.candy.tick.ui.common.StatusPage(
                                    icon = ImageVector.vectorResource(R.drawable.ic_search),
                                    title = stringResource(R.string.search_no_results),
                                    subtitle = stringResource(R.string.search_no_results_hint),
                                    actionLabel = stringResource(R.string.search_clear),
                                    onAction = clearSearch,
                                    modifier = viewport.padding(top = contentTopPad, bottom = bottomPad + extraBottomPadding),
                                )
                            } else {
                                val viewportHeight = maxHeight
                                val topGap = contentTopPad + 8.dp
                                var cardHeightPx by remember { mutableIntStateOf(0) }
                                val cardReserve = with(LocalDensity.current) { cardHeightPx.toDp() }
                                var storeHintHeightPx by remember { mutableIntStateOf(0) }
                                val showStoreHint = embeddedInBottomNav && !storePrefs.enabled && onOpenStoreSettings != null
                                val storeHintReserve = if (showStoreHint) with(LocalDensity.current) { storeHintHeightPx.toDp() } else 0.dp
                                val emptyTopPad = if (embeddedInBottomNav) contentTopPad else 0.dp
                                val emptyBottomPad = bottomPad + extraBottomPadding
                                val emptyMinHeight = (viewportHeight - cardReserve - storeHintReserve - emptyTopPad - emptyBottomPad)
                                    .coerceAtLeast(0.dp)
                                Column(modifier = viewport) {
                                    if (!embeddedInBottomNav) {
                                        Box(Modifier.onSizeChanged { cardHeightPx = it.height }) {
                                            io.candy.tick.ui.store.HomeStoreCard(
                                                prefs = storePrefs,
                                                storeState = storeState,
                                                checking = checkingApps,
                                                onClick = { leaveHome(onOpenStoreUpdates) },
                                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = topGap),
                                                onVisibleChanged = { storeCardVisible = it },
                                            )
                                        }
                                    }
                                    EmptyState(
                                        onAdd = { leaveHome(onAdd) },
                                        onImport = { leaveHome(onOpenImport) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = emptyTopPad, bottom = if (showStoreHint) 0.dp else emptyBottomPad)
                                            .heightIn(min = emptyMinHeight),
                                    )
                                    if (showStoreHint) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .onSizeChanged { storeHintHeightPx = it.height }
                                                .padding(start = 16.dp, end = 16.dp, bottom = emptyBottomPad + 12.dp),
                                        ) {
                                            StoreDiscoveryCard(
                                                onClick = { leaveHome { onOpenStoreSettings.invoke() } },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (canPullWithoutRepos) {
                        io.candy.tick.ui.common.CandyPullToRefresh(
                            requestState = storeChecking,
                            refreshing = { it },
                            onRefresh = { refresh() },
                            pullToRefreshState = pullState,
                            topAppBarScrollBehavior = null,
                            modifier = Modifier.fillMaxSize(),
                            topOffset = contentTopPad,
                            // 仅响应用户在该页手动下拉，避免后台商店检查自动拽出刷新头
                            observeExternalRefresh = false,
                            content = emptyHome,
                        )
                    } else {
                        Box(Modifier.fillMaxSize()) { emptyHome() }
                    }
                } else {
                    // 退场期冻结最后一次非空列表快照：末条滑删已原地消散为透明占位，
                    // 冻结可避免退场 80ms 内卡片槽位骤塌、页脚跳顶并闪变「共 0 个仓库」。
                    // 若用户在 80ms 退场期内极速点「撤销」，递增 listEpoch 重置 SwipeToDelete 的 dissolve 状态。
                    var lastNonEmptyItems by remember { mutableStateOf(rows.items) }
                    var wasEmpty by remember { mutableStateOf(false) }
                    var listEpoch by remember { mutableIntStateOf(0) }
                    if (rows.items.isNotEmpty()) {
                        if (wasEmpty) listEpoch++
                        wasEmpty = false
                        lastNonEmptyItems = rows.items
                    } else {
                        wasEmpty = true
                    }
                    val displayItems = if (rows.items.isNotEmpty()) rows.items else lastNonEmptyItems
                    io.candy.tick.ui.common.CandyPullToRefresh(
                        requestState = vm.manualRefresh,
                        refreshing = { it },
                        onRefresh = { refresh() },
                        pullToRefreshState = pullState,
                        topAppBarScrollBehavior = scrollBehavior,
                        topOffset = contentTopPad,
                    ) {
                        io.candy.tick.ui.common.DismissKeyboardOnDrag(listState.interactionSource, enabled = showSearch)
                        val listTopPad = contentTopPad
                        LazyColumn(
                            state = listState,
                            overscrollEffect = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .overScrollVertical(isEnabled = { motionEnabled })
                                .scrollEndHaptic()
                                .candyScrollBar(
                                    state = listState,
                                    trackPadding = PaddingValues(top = listTopPad, bottom = 24.dp + bottomPad + extraBottomPadding),
                                )
                                .layoutBounds(readViewport.bounds),
                            contentPadding = PaddingValues(
                                start = CandySpacing.ScreenHorizontal,
                                end = CandySpacing.ScreenHorizontal,
                                // 4 + spacedBy(10) = 14：第 0 项为常驻横幅槽（隐藏时 0dp），
                                // 无横幅时与首张卡片总顶隙保持 14dp，横幅出入场零瞬跳
                                top = listTopPad,
                                bottom = 24.dp + bottomPad + extraBottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
                        ) {
                        item(key = "home_banner", contentType = "banner") {
                            var lastBanner by remember { mutableStateOf(state.banner) }
                            if (state.banner != null) lastBanner = state.banner
                            Column(modifier = Modifier.fillMaxWidth()) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = state.banner != null,
                                    enter = if (motionEnabled) {
                                        androidx.compose.animation.expandVertically(
                                            animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                                            expandFrom = Alignment.Top,
                                        ) + fadeIn(tween(Motion.PANEL))
                                    } else EnterTransition.None,
                                    exit = if (motionEnabled) {
                                        androidx.compose.animation.shrinkVertically(
                                            animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                                            shrinkTowards = Alignment.Top,
                                        ) + fadeOut(tween(Motion.MICRO))
                                    } else ExitTransition.None,
                                    label = "homeBanner",
                                ) {
                                    lastBanner?.let { error ->
                                        ErrorBanner(
                                            error = error,
                                            hasSavedDetails = state.items.any { it.error != null && it.snapshot != null },
                                            onRetry = { refresh(checkAppUpdates = false, fromBanner = true) },
                                            onDismiss = vm::clearBanner,
                                            retrying = state.bannerRetrying,
                                            onConfigureToken = { leaveHome(onOpenTokenSettings) },
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                }
                                if (!embeddedInBottomNav) {
                                    io.candy.tick.ui.store.HomeStoreCard(
                                        prefs = storePrefs,
                                        storeState = storeState,
                                        checking = checkingApps,
                                        onClick = { leaveHome(onOpenStoreUpdates) },
                                        // 单独显示时 5+3=8dp；位于错误横幅下方时 8dp，上下与卡片间距完全一致
                                        modifier = Modifier.padding(top = if (state.banner != null) 8.dp else 3.dp),
                                        onVisibleChanged = { storeCardVisible = it },
                                    )
                                }
                            }
                        }
                        items(displayItems, key = { it.repo.id }, contentType = { "repo" }) { item ->
                            key(listEpoch) {
                            SwipeToDelete(
                                onDelete = { vm.remove(item) },
                                onPin = { vm.togglePin(item) },
                                pinned = item.repo.pinnedAt != null,
                                modifier = (rows.motion?.modifier(item.repo.id) ?: Modifier).animateItem(
                                    placementSpec = null,
                                    fadeInSpec = if (fadeMembership) tween(Motion.MICRO) else null,
                                    fadeOutSpec = if (fadeMembership) tween(Motion.MICRO) else null,
                                ),
                            ) { swipeActions ->
                                val extras = state.cards[item.repo.id]?.takeIf {
                                    it.addedAt == item.repo.addedAt && it.commitBranch == (item.repo.branch ?: item.snapshot?.defaultBranch)
                                }
                                RepoCard(
                                    interactionModifier = swipeActions,
                                    item = item,
                                    extras = extras,
                                    expanded = item.repo.id in state.expanded,
                                    manualRefreshing = !state.refreshing && !state.bannerRetrying && item.repo.id in refreshingCards,
                                    listRefreshing = state.refreshing || state.bannerRetrying,
                                    isChanged = item.snapshot?.activity?.hasUnread == true,
                                    updatable = item.repo.id in state.updatableIds,
                                    onToggle = { vm.toggleExpand(item.repo.id) },
                                    onClick = { leaveHome { onOpenDetail(item.repo.id) } },
                                    onLongClick = {
                                        pendingCardAction = null
                                        cardActionItem = item
                                        cardActionOpen = true
                                    },
                                    readViewport = readViewport.takeIf { sortSheet == null && !cardActionOpen && !holdOrder },
                                    onReleaseSeen = { tag, unread -> vm.markReleaseSeen(item.repo, tag, unread) },
                                    onCommitSeen = { sha, unread -> vm.markCommitSeen(item, sha, unread) },
                                    onRetryExtras = { vm.retryCard(item.repo.id) },
                                )
                            }
                            }
                        }
                        // 列表末尾标记：始终渲染、紧跟最后一张卡（颜色在 FooterText 内整体弱化以降噪）。
                        // CardGap(10) + FooterText.top(14) = 24，与底部 contentPadding(24) 上下严格对称
                        item(key = HOME_LIST_FOOTER_KEY, contentType = "footer") {
                            io.candy.tick.ui.common.FooterText(
                                countLabel = R.plurals.footer_repositories,
                                count = displayItems.size,
                                modifier = rows.motion?.modifier(HOME_LIST_FOOTER_KEY) ?: Modifier,
                            )
                        }
                        }
                    }
                }
                }
                }
                // 非玻璃模式下保留原顶栏/搜索框实底遮罩与羽化；玻璃模式下搜索框已并入 Scaffold.topBar 统一渐进模糊
                if (!glassEnabled || topBackdrop == null) {
                val headerFeatherCache = remember { FeatherBrushCache() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val scrollProgress = if (pullState.refreshState != RefreshState.Idle) {
                                0f
                            } else if (state.items.isEmpty()) {
                                topFeatherProgress(emptyScroll)
                            } else if (!listState.canScrollBackward) {
                                0f
                            } else {
                                val rangePx = 28.dp.toPx()
                                val scrolledPx = when {
                                    listState.firstVisibleItemIndex == 0 ->
                                        listState.firstVisibleItemScrollOffset.toFloat()
                                    state.banner == null && !storeCardVisible && listState.firstVisibleItemIndex == 1 ->
                                        8.dp.toPx() + listState.firstVisibleItemScrollOffset
                                    else -> rangePx
                                }
                                (scrolledPx / rangePx).coerceIn(0f, 1f)
                            }
                            drawSearchHeaderVeil(
                                bg = scheme.background,
                                veilAlpha = 1f,
                                solidHeightPx = size.height,
                                scrollProgress = scrollProgress,
                                brushCache = headerFeatherCache,
                            )
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = topPad)
                            .onSizeChanged { searchBarHeightPx = it.height },
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visibleState = searchVisibility,
                            enter = if (motionEnabled) androidx.compose.animation.expandVertically(
                                animationSpec = androidx.compose.animation.core.tween(Motion.PANEL, easing = Motion.Decelerate),
                                expandFrom = Alignment.Top,
                            ) + androidx.compose.animation.fadeIn(
                                animationSpec = androidx.compose.animation.core.tween(Motion.PHASE, easing = Motion.Decelerate),
                            ) else EnterTransition.None,
                            exit = if (motionEnabled) androidx.compose.animation.shrinkVertically(
                                animationSpec = androidx.compose.animation.core.tween(Motion.PHASE, easing = Motion.Decelerate),
                                shrinkTowards = Alignment.Top,
                            ) + androidx.compose.animation.fadeOut(
                                animationSpec = androidx.compose.animation.core.tween(Motion.MICRO, easing = Motion.Decelerate),
                            ) else ExitTransition.None,
                        ) {
                            io.candy.tick.ui.common.CandyTextField(
                                value = state.query,
                                onValueChange = { vm.setQuery(it) },
                                maxLength = io.candy.tick.ui.common.InputLimits.SEARCH,
                                // singleLine 与全 App 输入框统一（此前列表过滤框会折行）
                                singleLine = true,
                                label = stringResource(R.string.search_hint),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                                ),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                    // 实时过滤已出结果：回车只收键盘
                                    onSearch = { keyboard?.hide() },
                                ),
                                // 非空清空钮（与添加页/分支/应用选择器同款：同组件同待遇）
                                trailingIcon = if (state.query.isNotEmpty()) {
                                    { TextFieldActionButton(onClick = clearSearch) }
                                } else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocus)
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 6.dp, bottom = 4.dp),
                            )
                            FocusOnOpen(
                                active = showSearch,
                                pendingFocus = pendingSearchFocus,
                                focusRequester = searchFocus,
                                onFocusConsumed = { pendingSearchFocus = false },
                            )
                        }
                    }
                }
                }
            }
        }

    }

    sortSheet?.let { sheet ->
        key(sheet) {
            SortSheet(
                show = sheet.open,
                current = sheet.selected,
                updatableCount = state.updatableIds.size,
                onSelect = { mode ->
                    if (sheet.open) {
                        sheet.selected = sheet.selected.select(mode)
                        vm.setSortOrder(sheet.selected)
                    }
                },
                onDismiss = {
                    if (sheet.open && sheet.selected != sheet.initial) {
                        keepReadingOrder = sheet.selected.mode.usesSyncData
                    }
                    sheet.open = false
                },
                onDismissFinished = { if (!sheet.open && sortSheet === sheet) sortSheet = null },
            )
        }
    }

    cardActionItem?.let { target ->
        val pinned = target.repo.pinnedAt != null
        val scheme = MiuixTheme.colorScheme
        io.candy.tick.ui.common.CandyDialog(
            show = cardActionOpen,
            onDismissRequest = { cardActionOpen = false },
            onDismissFinished = {
                if (!cardActionOpen) {
                    val action = pendingCardAction
                    pendingCardAction = null
                    cardActionItem = null
                    action?.invoke()
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // 紧凑仓库身份头（与首页卡片同源 48dp 图标 + 名称 + owner/repo + 状态徽章）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    io.candy.tick.ui.common.RepoIconBlock(
                        repo = target.repo,
                        installedVersion = target.installedVersion,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = target.repo.noteName ?: target.repo.repo,
                            style = MiuixTheme.textStyles.title4,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${target.repo.owner}/${target.repo.repo}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (target.error?.isInaccessible == true) {
                        io.candy.tick.ui.common.InaccessibleBadge()
                    } else {
                        io.candy.tick.ui.common.StatusBadge(target.status)
                    }
                }

                // 等宽双操作按钮组（符合 DESIGN.md §1.2.4 / §6.4：10dp 按钮间距、48dp 热区、统一 0.5dp 细边）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val pinBg = if (pinned) {
                        if (io.candy.tick.ui.common.isGlassSheetSurface()) {
                            scheme.primary.copy(alpha = 0.16f)
                        } else {
                            io.candy.tick.ui.common.sheetSelectedRowColor()
                        }
                    } else {
                        io.candy.tick.ui.common.sheetCardColor()
                    }
                    val pinContent = if (pinned) io.candy.tick.ui.common.sheetSelectedAccentColor() else scheme.onSurface
                    val pinBorder = if (pinned) scheme.primary.copy(alpha = 0.24f) else io.candy.tick.ui.common.sheetCardBorderColor()
                    val pinPressSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val pinMotion = io.candy.tick.ui.common.rememberMotionEnabled()
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .then(if (pinMotion) Modifier.pressable(pinPressSrc, SinkFeedback()) else Modifier)
                            .squircleSurface(color = pinBg, cornerRadius = io.candy.tick.ui.theme.CandyRadius.Control)
                            .squircleBorder(
                                width = io.candy.tick.ui.theme.CandyStroke.Hairline,
                                color = pinBorder,
                                cornerRadius = io.candy.tick.ui.theme.CandyRadius.Control,
                            )
                            .clickable(
                                interactionSource = pinPressSrc,
                                indication = androidx.compose.foundation.LocalIndication.current,
                                role = androidx.compose.ui.semantics.Role.Button,
                            ) {
                                if (cardActionOpen) {
                                    pendingCardAction = { vm.togglePin(target) }
                                    cardActionOpen = false
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        top.yukonga.miuix.kmp.basic.Icon(
                            imageVector = ImageVector.vectorResource(if (pinned) R.drawable.ic_pin_slash else R.drawable.ic_pin),
                            contentDescription = null,
                            tint = pinContent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(if (pinned) R.string.action_unpin else R.string.action_pin),
                            style = MiuixTheme.textStyles.body2.copy(
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            ),
                            color = pinContent,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    io.candy.tick.ui.common.SheetDestructiveAction(
                        text = stringResource(R.string.swipe_delete),
                        iconRes = R.drawable.ic_delete,
                        maxLines = 2,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (cardActionOpen) {
                                pendingCardAction = { vm.remove(target) }
                                cardActionOpen = false
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * 同步结果胶囊在首页落实完之后还要等的一拍：名次切回最新界面只要几帧，再让人先看到列表落位
 */
private const val SYNC_RESULT_SETTLE_MS = 300L

/** 下拉和行位移都结束后才开始计时；等待期间再次拉动或重排会重新计时。 */
@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun awaitSyncFeedback(vm: ListViewModel, layoutSettled: () -> Boolean) {
    val settled = combine(vm.manualRefresh, snapshotFlow(layoutSettled)) { refreshing, idle -> !refreshing && idle }
    do {
        settled.distinctUntilChanged().transformLatest { idle ->
            if (idle) {
                delay(SYNC_RESULT_SETTLE_MS)
                emit(Unit)
            }
        }.first()
    } while (vm.manualRefresh.value || !layoutSettled())
}

/** 完成反馈属于用户在首页目睹的这一轮同步。每次回到首页都从空状态开始。 */
@Composable
private fun rememberSyncResult(vm: ListViewModel, lifecycle: Lifecycle): SyncStatus.Done? {
    val result by produceState<SyncStatus.Done?>(null, vm, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var observed: SyncStatus.Running? = null
            try {
                vm.syncStatus.collect { status ->
                    val completed = (status as? SyncStatus.Done)?.takeIf { it.run === observed }
                    observed = status as? SyncStatus.Running
                    value = completed
                }
            } finally {
                value = null
            }
        }
    }
    // A pull can own the visual result while update counts and errors still reach the user.
    return result?.takeUnless { it.run === vm.titleSync.interruptedRun }
}

private fun readStoreSlice(app: CandyTickApp) =
    app.container.appStateStore.state.value.let { it.settings.storePrefs to it.storeState }


