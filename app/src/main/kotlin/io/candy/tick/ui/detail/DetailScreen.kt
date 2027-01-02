package io.candy.tick.ui.detail

import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.topFeatherProgress

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.ui.common.ErrorBanner
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.MeteredDownloadConfirmSheet
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.shouldPromptMeteredDownload
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.ScrollToTopTitle
import io.candy.tick.ui.common.TopBarActionRow
import io.candy.tick.ui.common.TopBarIconButton
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.data.InstallManager
import io.candy.tick.data.SourceError
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.RefreshState
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(
    target: DetailTarget,
    releaseRequestId: String? = null,
    releaseTag: String? = null,
    onBack: () -> Unit,
    onRemoved: () -> Unit,
    onOpenTokenSettings: (() -> Unit)? = null,
    onOpenTranslationSettings: (() -> Unit)? = null,
    onOpenAppDetail: ((String) -> Unit)? = null,
) {
    val stateKey = target.routeKey
    val app = LocalContext.current.applicationContext as CandyTickApp
    var interacted by rememberSaveable(stateKey) { mutableStateOf(false) }
    var browsing by rememberSaveable(stateKey, releaseRequestId) { mutableStateOf(releaseRequestId == null) }
    var positioned by rememberSaveable(stateKey, releaseRequestId) { mutableStateOf(false) }
    // 版本更新日志与提交正文的展开集合（页面级持有：滚出屏/跨页签保持，标题「已在顶部再点一下」可全收起）
    var expandedNotes by rememberSaveable(stateKey) { mutableStateOf(setOf<String>()) }
    var expandedCommits by rememberSaveable(stateKey) { mutableStateOf(setOf<String>()) }
    val initialDetailTabs = remember(app) {
        io.candy.tick.data.model.TabOrderPreferences.resolveOrder(
            app.container.appStateStore.state.value.settings.tabOrder.detail,
            DetailViewModel.DetailTab.entries,
        )
    }
    val initialDetailTabOrderNames = remember(app) {
        app.container.appStateStore.state.value.settings.tabOrder.detail
    }
    val detailTabOrderNames by remember(app) {
        app.container.appStateStore.state
            .map { it.settings.tabOrder.detail }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialDetailTabOrderNames)
    val orderedDetailTabs = remember(detailTabOrderNames) {
        io.candy.tick.data.model.TabOrderPreferences.resolveOrder(detailTabOrderNames, DetailViewModel.DetailTab.entries)
    }
    var savedTab by rememberSaveable(stateKey, releaseRequestId) {
        mutableStateOf(if (releaseRequestId == null) initialDetailTabs.first() else DetailViewModel.DetailTab.RELEASES)
    }
    val vm: DetailViewModel = viewModel(key = stateKey) {
        DetailViewModel(
            target = target,
            repository = app.container.repoRepository,
            installManager = app.container.installManager,
            downloadHost = app.container.repoDownloadHost,
            context = app,
            initialTab = savedTab,
        )
    }
    // 从安装器返回（ON_RESUME）：本机版本可能已变（装完新 APK），通知 VM 重算版本对比
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        var paused = false
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> paused = true
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> if (paused) {
                    paused = false
                    vm.onAppResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val latest by vm.state.collectAsStateWithLifecycle()
    val pullState = rememberPullToRefreshState()
    var pullFrame by remember(vm) { mutableStateOf<DetailViewModel.UiState?>(null) }
    val headerRefreshing = pullState.refreshState == RefreshState.Refreshing
    // Both the header text and the content switch on Miuix's actual completion transition.
    // Network results can arrive one composition before the header observes the finished batch.
    val state = pullFrame?.takeIf { headerRefreshing && !latest.refreshing } ?: latest
    androidx.compose.runtime.SideEffect {
        if (pullFrame != null) {
            when {
                latest.refreshing -> pullFrame = latest
                !headerRefreshing -> pullFrame = null
            }
        }
    }
    val tab = if (browsing) state.tab else DetailViewModel.DetailTab.RELEASES
    LaunchedEffect(releaseRequestId) {
        if (!browsing) vm.setTab(DetailViewModel.DetailTab.RELEASES)
    }
    var packageTag by rememberSaveable(stateKey, releaseRequestId) { mutableStateOf<String?>(null) }
    val tag = packageTag ?: releaseTag?.takeIf { releaseRequestId != null }
    val extraRelease = state.requestedRelease?.takeIf { it.tagName == tag }
    val releaseTagNames = remember(state.releases, extraRelease) {
        (state.releases + listOfNotNull(extraRelease)).mapTo(HashSet()) { it.tagName }
    }
    val latestStableTag = remember(state.releases) { latestStableReleaseTag(state.releases) }
    val commitEntries = remember(state.commits) { buildGroupedCommitEntries(state.commits) }
    val commitShas = remember(state.commits) { state.commits.mapTo(HashSet()) { it.sha } }
    val releases = remember(state.releases, extraRelease) {
        if (extraRelease == null) state.releases else {
            val fromPage = state.releases.firstOrNull { it.tagName == extraRelease.tagName }
            listOf(fromPage ?: extraRelease) + state.releases.filterNot { it.tagName == extraRelease.tagName }
        }
    }
    val releaseIndex = remember(releases, tag) { releases.indexOfFirst { it.tagName == tag } }
    val awaitingTag = !browsing && tag != null && releaseIndex < 0
    val pageAvailable = !state.releasesReloading &&
        (state.releases.isNotEmpty() || state.releasesEnd || state.releasesFailed)
    var lookupError by remember(stateKey, releaseRequestId, tag) { mutableStateOf<SourceError?>(null) }
    var attempt by remember(stateKey, releaseRequestId) { mutableIntStateOf(0) }
    LaunchedEffect(releaseRequestId, tag, awaitingTag, pageAvailable, attempt) {
        if (awaitingTag && pageAvailable) {
            lookupError = null
            lookupError = vm.findRelease(tag)
        }
    }
    val motion = rememberMotionEnabled()
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    // miuix-nav 中 RESUMED = 落定栈顶；离开/退栈中的页面降至 CREATED（不随手势抖动反复翻转）
    val entrySettled = lifecycleState == Lifecycle.State.RESUMED
    // README 挂载让出完整进场滑入动画（~280ms），同时后台线程已提前并行完成归一化与 AST 预解析
    var readmeRenderAllowed by remember(stateKey) { mutableStateOf(false) }
    LaunchedEffect(entrySettled, motion) {
        if (entrySettled && !readmeRenderAllowed) {
            androidx.compose.runtime.withFrameNanos { }
            if (motion) kotlinx.coroutines.delay(280L)
            readmeRenderAllowed = true
        }
    }
    val scheme = MiuixTheme.colorScheme
    val pullSettled by remember(pullState) {
        derivedStateOf { pullState.refreshState == RefreshState.Idle && pullState.dragOffset <= 0f }
    }
    val pullIdle = !state.refreshing && pullSettled
    val readmeTab = tab == DetailViewModel.DetailTab.README
    val commitsTab = tab == DetailViewModel.DetailTab.COMMITS
    val releasesTab = tab == DetailViewModel.DetailTab.RELEASES
    val targetPosition = orderedDetailTabs.indexOf(tab).coerceAtLeast(0).toFloat()
    val tabPosition = animateFloatAsState(
        targetPosition, tween(if (motion) Motion.PANEL else 0, easing = Motion.Decelerate), label = "detailTab",
    )
    val tabMoving by remember(tabPosition, targetPosition) {
        derivedStateOf { tabPosition.value != targetPosition }
    }
    val tabReloading = when (tab) {
        DetailViewModel.DetailTab.README -> state.readmeReloading
        DetailViewModel.DetailTab.RELEASES -> state.releasesReloading
        DetailViewModel.DetailTab.COMMITS -> state.commitsReloading
    }
    val tabEmpty = when (tab) {
        DetailViewModel.DetailTab.README -> state.readme == null
        DetailViewModel.DetailTab.RELEASES -> releases.isEmpty()
        DetailViewModel.DetailTab.COMMITS -> state.commits.isEmpty()
    }
    // The download notification can outlive the in-memory release page or the remote release itself.
    val localTarget = state.repo?.downloadedApk?.takeIf { packageTag == null && releasesTab && it.version == tag && releaseIndex < 0 }
    val readmePending = state.readmeLoading && state.readme == null && !state.readmeNotFound && state.readmeError == null
    val commitsPending = state.commitsLoading && state.commits.isEmpty() && !state.commitsEnd && !state.commitsFailed
    val releasesPending = state.releasesLoading && releases.isEmpty() && localTarget == null && !state.releasesEnd && !state.releasesFailed
    val firstPagePending = when (tab) {
        DetailViewModel.DetailTab.README -> readmePending
        DetailViewModel.DetailTab.RELEASES -> releasesPending
        DetailViewModel.DetailTab.COMMITS -> commitsPending
    }
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    var showAppPicker by rememberSaveable(stateKey) { mutableStateOf(false) }
    var showBranchSheet by rememberSaveable(stateKey) { mutableStateOf(false) }
    var showRemoveDialog by remember(stateKey) { mutableStateOf(false) }
    var showMoreSheet by remember(stateKey) { mutableStateOf(false) }
    var pendingRemoveConfirm by remember(stateKey) { mutableStateOf(false) }
    var pendingTranslationConfig by remember(stateKey) { mutableStateOf(false) }
    var showInstallPermDialog by remember(stateKey) { mutableStateOf(false) }
    var pendingMeteredDownload by remember(stateKey) { mutableStateOf<Pair<Long?, () -> Unit>?>(null) }
    var pendingReadmeDownload by remember(stateKey) { mutableStateOf<io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload?>(null) }
    LaunchedEffect(showBranchSheet) { if (showBranchSheet) vm.loadBranches() }
    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val externalUriHandler = rememberExternalUriHandler()
    val readmeResolvingMsg = stringResource(R.string.readme_download_resolving)
    val readmeNotFoundMsg = stringResource(R.string.readme_download_not_found)
    androidx.activity.compose.BackHandler(
        enabled = readmeTab && (state.readmeStack.isNotEmpty() || state.readmeTargetPath != null),
    ) {
        vm.navigateReadmeBack()
    }
    fun guardMeteredDownload(sizeBytes: Long?, action: () -> Unit) {
        val policy = app.container.appStateStore.state.value.settings.storePrefs.meteredDownloadPolicy
        if (shouldPromptMeteredDownload(context, policy, sizeBytes)) {
            pendingMeteredDownload = sizeBytes to action
        } else {
            action()
        }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // 列表状态提升：点标题回顶部需要驱动滚动动画（真实滚动让折叠顶栏自动展开）
    val detailListState = androidx.compose.foundation.lazy.rememberLazyListState()
    // 标题「已在顶部」判定：derivedStateOf 只在越过边界时重组标题
    val detailAtTop by remember { derivedStateOf { !detailListState.isScrolledPastTop && !detailListState.isScrollInProgress } }
    val isDetailScrolled by remember { derivedStateOf { detailListState.isScrolledPastTop } }
    val lookupTag = tag?.takeIf { awaitingTag && pageAvailable && localTarget == null }
    val obscured = showAppPicker || showBranchSheet || showRemoveDialog || showMoreSheet ||
        pendingRemoveConfirm || pendingTranslationConfig || showInstallPermDialog || pendingMeteredDownload != null || pendingReadmeDownload != null
    val accessibility = remember(context) { context.getSystemService(android.view.accessibility.AccessibilityManager::class.java) }
    val touchExploration by produceState(accessibility?.isTouchExplorationEnabled == true, accessibility) {
        if (accessibility == null) return@produceState
        val listener = android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener { value = it }
        accessibility.addTouchExplorationStateChangeListener(listener)
        value = accessibility.isTouchExplorationEnabled
        awaitDispose { accessibility.removeTouchExplorationStateChangeListener(listener) }
    }
    // Keep the item transition enabled through the frame that publishes new first-page rows.
    var animateRefreshChanges by remember(stateKey, tab) { mutableStateOf(false) }
    LaunchedEffect(tabReloading, tabEmpty, tabMoving, motion) {
        if (motion && !tabEmpty && !tabMoving && tabReloading) {
            animateRefreshChanges = true
        } else if (animateRefreshChanges) {
            if (motion && !tabMoving) kotlinx.coroutines.delay(Motion.PANEL.toLong())
            animateRefreshChanges = false
        }
    }
    // Requests start on entry/tab selection, so switching tabs should not restart each grace period.
    val readmePlaceholderReady = key(stateKey, state.displayExplicitBranch, state.readmeTargetPath) {
        rememberReadmePlaceholderVisible(readmePending, motionEnabled = motion)
    }
    val commitsPlaceholderReady = key(stateKey, state.displayExplicitBranch) { firstPagePlaceholderReady(commitsPending) }
    val releasesPlaceholderReady = key(stateKey) { firstPagePlaceholderReady(releasesPending) }
    val showPlaceholders = when (tab) {
        DetailViewModel.DetailTab.README -> readmePlaceholderReady
        DetailViewModel.DetailTab.RELEASES -> releasesPlaceholderReady
        DetailViewModel.DetailTab.COMMITS -> commitsPlaceholderReady
    }
    val placeholderCount = if (showPlaceholders) {
        historyPlaceholderCount(detailListState, tab, if (lookupTag != null) RELEASE_LOOKUP_KEY else HISTORY_TABS_KEY)
    } else 0
    var hasSwitchedTab by remember(stateKey) { mutableStateOf(false) }
    val historyOpacity = key(stateKey, tab) {
        rememberHistoryContentOpacity(detailListState, tab, showPlaceholders, motion)
    }
    val tabSwitchAlpha = key(stateKey, tab) {
        val anim = remember {
            androidx.compose.animation.core.Animatable(if (hasSwitchedTab && motion) 0.15f else 1f)
        }
        LaunchedEffect(anim) {
            if (anim.value < 1f) {
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                )
            }
        }
        anim
    }
    val historyFading by remember(historyOpacity, tabSwitchAlpha) {
        derivedStateOf { historyOpacity.value < 1f || tabSwitchAlpha.value < 1f }
    }
    val historyRowModifier = if (motion && !firstPagePending && historyFading) {
        Modifier.graphicsLayer { alpha = minOf(historyOpacity.value, tabSwitchAlpha.value) }
    } else Modifier
    val titleHeight = with(LocalDensity.current) { 32.dp.roundToPx() }
    var stickyTabsHeightPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(detailListState) {
        snapshotFlow { detailListState.canScrollBackward }.first { it }
        interacted = true
    }
    LaunchedEffect(detailListState, releaseRequestId, browsing) {
        if (!browsing) detailListState.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) browsing = true
        }
    }
    val protectBrowsing = browsing && (interacted || touchExploration)
    LaunchedEffect(vm, tab, tabReloading, state.manualRefresh, protectBrowsing, browsing, positioned, tag) {
        if (readmeTab || !tabReloading || state.manualRefresh) return@LaunchedEffect
        val notificationTarget = tag?.takeIf { !browsing && positioned }
        if (!protectBrowsing && notificationTarget == null) return@LaunchedEffect
        val prefix = if (commitsTab) "commits:" else "releases:"
        try {
            snapshotFlow {
                val atPageTop = !detailListState.canScrollBackward
                if (notificationTarget == null && atPageTop) {
                    return@snapshotFlow emptySet<String>() to false
                }
                val visible = detailListState.layoutInfo.visibleItemsInfo
                val ids = visible.mapNotNullTo(mutableSetOf()) { item ->
                    val key = item.key as? String ?: return@mapNotNullTo null
                    if (!key.startsWith(prefix)) return@mapNotNullTo null
                    key.removePrefix(prefix).takeIf { notificationTarget == null || it == notificationTarget }
                }
                val anchor = visible.firstOrNull { it.index == detailListState.firstVisibleItemIndex }?.key as? String
                ids to (anchor?.startsWith(prefix) != true)
            }.collect { (ids, headerInView) -> vm.protectReadingRows(tab, ids, headerInView) }
        } finally {
            vm.protectReadingRows(tab, emptySet())
        }
    }
    val selectPackageMsg = stringResource(R.string.detail_select_asset_hint)
    val localVersion = remember(context, state.repo, state.installEpoch) {
        state.repo?.let { io.candy.tick.util.installedVersionName(context, it) }
    }
    val hasSummaryCard = remember(state.displayOwner, state.displayRepo, releases, localVersion) {
        state.displayOwner != null && state.displayRepo != null &&
            io.candy.tick.data.translation.ReleaseSummaryEngine.selectSpan(releases, localVersion) != null
    }
    LaunchedEffect(releaseRequestId, tag, browsing, positioned, releaseIndex, localTarget, hasSummaryCard, entrySettled, lifecycleOwner) {
        if (browsing || positioned || !entrySettled) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val releaseHeaderOffset = (if (hasSummaryCard) 1 else 0) + (if (localTarget != null) 1 else 0)
            if (releaseIndex < 0) {
                // An older notification without a tag can open the tab, but identifies no release to acknowledge.
                detailListState.scrollToItem(
                    if (localTarget == null) HISTORY_TABS_INDEX else HISTORY_TABS_INDEX + 1 + if (hasSummaryCard) 1 else 0,
                )
                if (tag == null) positioned = true
            } else {
                val key = "releases:$tag"
                val targetIndex = HISTORY_TABS_INDEX + 1 + releaseHeaderOffset + releaseIndex
                snapshotFlow { detailListState.layoutInfo.totalItemsCount }.first { it > targetIndex }
                if (!detailListState.layoutInfo.isReleaseInFocus(key, stickyTabsHeightPx)) {
                    detailListState.scrollToItem(targetIndex, scrollOffset = -stickyTabsHeightPx)
                }
                snapshotFlow { key in detailListState.layoutInfo.visibleHistoryKeys(titleHeight, stickyTabsHeightPx) }.first { it }
                positioned = true
                if (packageTag == tag && releases[releaseIndex].apkAssets.isNotEmpty()) {
                    feedback.showMessage(selectPackageMsg)
                }
            }
        }
    }
    val activity = state.snapshot?.activity
    val unreadRelease = !activity?.unreadReleaseTags.isNullOrEmpty()
    val unreadCommit = !activity?.unreadCommitShas.isNullOrEmpty()
    val unreadReleaseProgress = rememberUnreadIndicatorProgress(unreadRelease, motion)
    val unreadCommitProgress = rememberUnreadIndicatorProgress(unreadCommit, motion)
    LaunchedEffect(lifecycleOwner, releaseRequestId, tag, browsing, tab, entrySettled, obscured, tabMoving,
        activity?.unreadReleaseTags, activity?.unreadCommitShas) {
        if (!entrySettled || obscured || tabMoving) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow {
                if (historyFading || detailListState.isScrollInProgress) emptySet()
                else detailListState.layoutInfo.visibleHistoryKeys(titleHeight, stickyTabsHeightPx)
            }.collect { keys ->
                if (!browsing) {
                    if (tag != null && "releases:$tag" in keys) vm.markVisibleActivity(releaseTags = setOf(tag))
                } else when (tab) {
                    DetailViewModel.DetailTab.COMMITS -> vm.markVisibleActivity(
                        commitShas = keys.historyIds("commits:"),
                        clearOlderOnHead = true,
                    )
                    DetailViewModel.DetailTab.RELEASES -> vm.markVisibleActivity(
                        releaseTags = keys.historyIds("releases:"),
                        clearOlderOnHead = true,
                    )
                    DetailViewModel.DetailTab.README -> Unit
                }
            }
        }
    }
    // 瞬时反馈走全局 FeedbackHost
    val doneMsg = stringResource(R.string.install_done)
    val failedMsg = stringResource(R.string.settings_install_failed)
    val failedWithReason = stringResource(R.string.install_failed_format)
    val mismatchMsg = stringResource(R.string.install_signature_mismatch)
    val autoLinkedFmt = stringResource(R.string.detail_auto_linked)
    val missingDownloadMsg = stringResource(R.string.download_missing)
    val sysSettingsUnavailableMsg = stringResource(R.string.system_settings_unavailable)
    val addedToast = stringResource(R.string.toast_subscription_added)
    val removedFmt = stringResource(R.string.removed_named)

    LaunchedEffect(vm, releaseRequestId, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.events.collect { event ->
                when (event) {
                    is DetailViewModel.Event.InstallResultEvent -> when (val r = event.result) {
                        is InstallManager.InstallResult.Success -> feedback.showMessage(doneMsg)
                        is InstallManager.InstallResult.Failed -> feedback.showMessage(
                            text = when {
                                r.signatureMismatch -> mismatchMsg
                                r.message.isNullOrBlank() -> failedMsg
                                else -> failedWithReason.format(r.message)
                            },
                            isError = true,
                            errorCode = when {
                                r.signatureMismatch -> "E-APK-SIG"
                                r.statusCode != null -> "E-APK-${r.statusCode}"
                                else -> "E-APK"
                            },
                        )
                        InstallManager.InstallResult.PendingUserAction -> Unit // 系统确认界面已接管
                        InstallManager.InstallResult.Cancelled -> Unit // 用户取消≠失败（design.md:180）
                        InstallManager.InstallResult.NeedsInstallPermission ->
                            if (!app.container.installManager.canRequestInstalls()) {
                                showInstallPermDialog = true
                            }
                    }
                    is DetailViewModel.Event.AutoLinked -> feedback.showMessage(autoLinkedFmt.format(event.displayName))
                    DetailViewModel.Event.DownloadMissing ->
                        feedback.showMessage(missingDownloadMsg, isError = true, errorCode = "E-FILE")
                    is DetailViewModel.Event.ChoosePackage -> {
                        browsing = false
                        positioned = false
                        savedTab = DetailViewModel.DetailTab.RELEASES
                        packageTag = event.tag
                        attempt++
                    }
                    DetailViewModel.Event.SubscriptionAdded ->
                        feedback.showMessage(addedToast)
                    is DetailViewModel.Event.SubscriptionRemoved ->
                        feedback.showMessage(removedFmt.format(event.displayName))
                }
            }
        }
    }

    val repo = state.repo
    val displayOwner = state.displayOwner
    val displayRepo = state.displayRepo
    val displayProvider = state.displayProvider
    val hasRepoIdentity = displayOwner != null && displayRepo != null
    val webUrl = remember(displayProvider, displayOwner, displayRepo, state.previewInfo?.htmlUrl) {
        val explicit = state.previewInfo?.htmlUrl?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        if (explicit != null) {
            explicit.trimEnd('/')
        } else if (displayOwner != null && displayRepo != null) {
            val host = when (displayProvider.lowercase()) {
                "gitlab" -> "https://gitlab.com"
                "codeberg" -> "https://codeberg.org"
                else -> "https://github.com"
            }
            "$host/${Uri.encode(displayOwner)}/${Uri.encode(displayRepo)}"
        } else null
    }
    // ── 一键翻译（BYOK：未配置 API 密钥时隐藏按钮，配置后按需翻译可见内容与 README）──
    val translationSettingsFlow = remember(app) {
        app.container.appStateStore.state
            .map { st ->
                val cfg = st.settings.translationConfig
                st.settings.language to "${cfg.providerId}|${cfg.baseUrl.trim()}|${cfg.model.trim()}"
            }
            .distinctUntilChanged()
    }
    val initialTranslationSettings = remember(app) {
        app.container.appStateStore.state.value.settings.let { st ->
            val cfg = st.translationConfig
            st.language to "${cfg.providerId}|${cfg.baseUrl.trim()}|${cfg.model.trim()}"
        }
    }
    val translationSettings by translationSettingsFlow.collectAsStateWithLifecycle(
        initialValue = initialTranslationSettings,
    )
    val (appLanguage, translationConfigKey) = translationSettings
    val hasTranslationKey by app.container.translator.isConfigured.collectAsStateWithLifecycle()
    val targetLang = remember(appLanguage) {
        app.container.translator.resolveTargetLanguage(appLanguage)
    }
    var translateEnabled by rememberSaveable(stateKey) { mutableStateOf(false) }
    LaunchedEffect(hasTranslationKey) {
        if (!hasTranslationKey) translateEnabled = false
    }
    var translating by remember { mutableStateOf(false) }
    var readmeTranslating by remember { mutableStateOf(false) }
    var readmeHasTranslation by remember(stateKey, targetLang, translationConfigKey) { mutableStateOf(false) }
    val anyTranslating = translating || readmeTranslating
    var failedBodies by remember(stateKey, targetLang, translationConfigKey) { mutableStateOf<Set<String>>(emptySet()) }
    var failedShortTexts by remember(stateKey, targetLang, translationConfigKey) { mutableStateOf<Set<String>>(emptySet()) }
    var translations by remember(stateKey, targetLang, translationConfigKey) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val translateFailedMsg = stringResource(R.string.detail_translate_failed)
    val checkSettingsAction = stringResource(R.string.action_check_settings)
    val visibleItemKeys by remember(detailListState) {
        derivedStateOf { detailListState.layoutInfo.visibleItemsInfo.map { it.key }.toSet() }
    }
    val currentTab by androidx.compose.runtime.rememberUpdatedState(tab)
    val currentDescription by androidx.compose.runtime.rememberUpdatedState(state.snapshot?.description)
    val currentCommits by androidx.compose.runtime.rememberUpdatedState(state.commits)
    val currentReleases by androidx.compose.runtime.rememberUpdatedState(releases)
    val currentExpandedNotes by androidx.compose.runtime.rememberUpdatedState(expandedNotes)
    val currentExpandedCommits by androidx.compose.runtime.rememberUpdatedState(expandedCommits)
    val currentOnOpenTranslationSettings by androidx.compose.runtime.rememberUpdatedState(onOpenTranslationSettings)
    LaunchedEffect(
        translateEnabled,
        hasTranslationKey,
        targetLang,
        translationConfigKey,
        state.displayRepoId ?: stateKey,
    ) {
        if (!translateEnabled || !hasTranslationKey) {
            translating = false
            failedBodies = emptySet()
            failedShortTexts = emptySet()
            return@LaunchedEffect
        }
        val translator = app.container.translator
        // 使用 collect（而非 collectLatest）观察可见区与列表更新：滚动期间跳过采集，
        // 停稳后再对当前真正在屏的条目发起翻译，切页也不取消在途 LLM 请求、不浪费配额。
        snapshotFlow {
            if (detailListState.isScrollInProgress) null
            else Triple(
                currentTab to visibleItemKeys,
                currentExpandedNotes to currentExpandedCommits,
                Triple(currentDescription, currentCommits, currentReleases),
            )
        }.collect { snapshot ->
            val (tabAndKeys, expandedPair, data) = snapshot ?: return@collect
            val (activeTab, keys) = tabAndKeys
            val (expandedSet, expandedCommitSet) = expandedPair
            val (description, commitList, releaseList) = data
            val shortMissing = LinkedHashSet<String>()
            val markdownMissing = LinkedHashSet<String>()
            val cachedHits = LinkedHashMap<String, String>()

            fun collectShort(text: String?) {
                val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return
                if (trimmed in translations || trimmed in failedShortTexts) return
                val cached = translator.getCached(trimmed, targetLang)
                if (cached != null) cachedHits[trimmed] = cached else shortMissing.add(trimmed)
            }

            // 1) 仓库简介
            collectShort(description)

            // 2) 当前页签可见内容（不展示的不翻；README 正文由 ReadmeSection 独立按块流式翻译）
            when (activeTab) {
                DetailViewModel.DetailTab.COMMITS -> {
                    val visibleIndices = commitList.indices.filter { "commits:${commitList[it].sha}" in keys }
                    val start = ((visibleIndices.minOrNull() ?: 0) - 2).coerceAtLeast(0)
                    val end = ((visibleIndices.maxOrNull() ?: (commitList.size.coerceAtMost(12) - 1)) + 3)
                        .coerceAtMost(commitList.lastIndex)
                    if (start <= end) {
                        for (i in start..end) {
                            val commit = commitList[i]
                            collectShort(commitTitlePreview(commit.message))
                            if (commit.sha in expandedCommitSet) {
                                collectShort(commitBodyPreview(commit.message))
                            }
                        }
                    }
                }
                DetailViewModel.DetailTab.RELEASES -> {
                    val visibleIndices = releaseList.indices.filter { "releases:${releaseList[it].tagName}" in keys }
                    val start = ((visibleIndices.minOrNull() ?: 0) - 1).coerceAtLeast(0)
                    val end = ((visibleIndices.maxOrNull() ?: (releaseList.size.coerceAtMost(8) - 1)) + 2)
                        .coerceAtMost(releaseList.lastIndex)
                    if (start <= end) {
                        for (i in start..end) {
                            val rel = releaseList[i]
                            val customName = rel.name?.trim()?.takeIf {
                                it.isNotEmpty() && !io.candy.tick.util.VersionCompare.displayVersion(it)
                                    .equals(io.candy.tick.util.VersionCompare.displayVersion(rel.tagName), ignoreCase = true)
                            }
                            collectShort(customName)
                        }
                    }
                    for (rel in releaseList) {
                        if (rel.tagName in expandedSet &&
                            rel.body.isNotBlank() &&
                            rel.body !in translations &&
                            rel.body !in failedBodies
                        ) {
                            val cached = translator.getCached(rel.body, targetLang)
                            if (cached != null) cachedHits[rel.body] = cached else markdownMissing.add(rel.body)
                        }
                    }
                }
                DetailViewModel.DetailTab.README -> Unit
            }

            if (cachedHits.isNotEmpty()) {
                translations = translations + cachedHits
            }
            if (shortMissing.isEmpty() && markdownMissing.isEmpty()) {
                translating = false
                return@collect
            }

            translating = true
            try {
                var anySucceeded = false
                var switchedTab = false
                var lastErrCode: String? = null
                // 已展开的更新日志优先翻译：用户点开卡片正盯着正文等，先响应视线焦点
                for (body in markdownMissing) {
                    if (currentTab != activeTab) {
                        switchedTab = true
                        break
                    }
                    val res = translator.translateMarkdown(body, targetLang)
                    if (res.text != null) {
                        anySucceeded = true
                        failedBodies = failedBodies - body
                        translations = translations + (body to res.text)
                    } else {
                        lastErrCode = res.errorCode ?: lastErrCode
                        failedBodies = failedBodies + body
                    }
                }
                if (currentTab != activeTab) {
                    switchedTab = true
                }
                if (!switchedTab && shortMissing.isNotEmpty()) {
                    val batchRes = translator.translateBatch(shortMissing.toList(), targetLang)
                    if (batchRes.translations.isNotEmpty()) {
                        anySucceeded = true
                        translations = translations + batchRes.translations
                    }
                    if (batchRes.errorCode != null) {
                        lastErrCode = batchRes.errorCode
                    }
                    val missedShorts = shortMissing - batchRes.translations.keys
                    if (missedShorts.isNotEmpty()) {
                        failedShortTexts = failedShortTexts + missedShorts
                    }
                }
                if (!switchedTab && !anySucceeded && cachedHits.isEmpty()) {
                    val openTrans = currentOnOpenTranslationSettings
                    feedback.showMessage(
                        text = translateFailedMsg,
                        isError = true,
                        actionLabel = if (openTrans != null) checkSettingsAction else null,
                        onAction = openTrans,
                        errorCode = lastErrCode ?: "E-TR",
                    )
                    if (translations.isEmpty() && !readmeHasTranslation && !readmeTranslating) {
                        translateEnabled = false
                    }
                }
            } finally {
                translating = false
            }
        }
    }
    val readmeRenderState = rememberReadmeRenderState(
        document = state.readme,
        owner = displayOwner.orEmpty(),
        repo = displayRepo.orEmpty(),
        activeTabIsReadme = readmeTab,
        allowRender = readmeRenderAllowed && (state.readme != null || !tabMoving),
        translateEnabled = translateEnabled && hasTranslationKey,
        targetLang = targetLang,
        translationConfigKey = translationConfigKey,
        onRequestTranslateMarkdown = { md, onProgress ->
            val res = app.container.translator.translateMarkdown(md, targetLang, onProgress)
            val ok = res.text != null
            if (!ok && md.isNotBlank()) {
                val openTrans = currentOnOpenTranslationSettings
                feedback.showMessage(
                    text = translateFailedMsg,
                    isError = true,
                    actionLabel = if (openTrans != null) checkSettingsAction else null,
                    onAction = openTrans,
                    errorCode = res.errorCode ?: "E-TR",
                )
                if (translations.isEmpty() && !readmeHasTranslation && !translating) {
                    translateEnabled = false
                }
            }
            ok
        },
        onTranslatingChange = { readmeTranslating = it },
        onHasTranslationChange = { readmeHasTranslation = it },
    )
    val glassEnabled = LocalGlassEffectEnabled.current
    val topBackdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
    val density = LocalDensity.current
    var measuredTopPad by remember { mutableStateOf(0.dp) }
    val tabsStuck by remember {
        derivedStateOf {
            val idx = detailListState.firstVisibleItemIndex
            idx > HISTORY_TABS_INDEX || (idx == HISTORY_TABS_INDEX &&
                (detailListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == HISTORY_TABS_INDEX }?.offset ?: 0) <= 0)
        }
    }
    val onSelectTab: (DetailViewModel.DetailTab) -> Unit = { selected ->
        hasSwitchedTab = true
        interacted = true
        savedTab = selected
        vm.setTab(selected)
        browsing = true
        packageTag = null
        // 若页签已吸顶，切页时同帧同步复位到吸顶栏起始位置，避免晚 1 帧撞上新页 item 数减少导致越界跳顶
        if (detailListState.firstVisibleItemIndex > HISTORY_TABS_INDEX ||
            (detailListState.firstVisibleItemIndex == HISTORY_TABS_INDEX &&
                detailListState.firstVisibleItemScrollOffset > 0)
        ) {
            detailListState.requestScrollToItem(HISTORY_TABS_INDEX)
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier
            .onPreviewKeyEvent {
                interacted = true
                false
            }
            .pointerInput(stateKey) {
                awaitPointerEventScope {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.type != PointerEventType.Press && event.type != PointerEventType.Scroll)
                }
                interacted = true
            },
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            val titleRevealPx = with(LocalDensity.current) { 56.dp.roundToPx() }
            val showTopTitle by remember(hasRepoIdentity, titleRevealPx) {
                derivedStateOf {
                    !hasRepoIdentity ||
                        detailListState.firstVisibleItemIndex > 0 ||
                        detailListState.firstVisibleItemScrollOffset > titleRevealPx
                }
            }
            val topTitleProgress by animateFloatAsState(
                targetValue = if (showTopTitle) 1f else 0f,
                animationSpec = if (motion) {
                    tween(if (showTopTitle) Motion.PHASE else Motion.MICRO, easing = Motion.Decelerate)
                } else snap(),
                label = "detailTopTitle",
            )
            val titleText = state.displayTitle ?: stringResource(R.string.detail_title)
            val titleActionLabelRes = if (detailAtTop && (
                    (releasesTab && expandedNotes.count { it in releaseTagNames } > 0) ||
                        (commitsTab && expandedCommits.count { it in commitShas } > 0)
                    )
            ) R.string.collapse_all else R.string.scroll_to_top
            val titleClickAction: () -> Unit = {
                browsing = true
                val visibleNotesExpanded = expandedNotes.count { it in releaseTagNames }
                val visibleCommitsExpanded = expandedCommits.count { it in commitShas }
                when {
                    detailAtTop && releasesTab && visibleNotesExpanded > 0 -> {
                        expandedNotes = emptySet()
                    }
                    detailAtTop && commitsTab && visibleCommitsExpanded > 0 -> {
                        expandedCommits = emptySet()
                    }
                    else -> scope.launch { detailListState.scrollToTop(motion) }
                }
            }
            val showPreviewAdd = state.isPreview && hasRepoIdentity && showTopTitle
            val endActionsContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                androidx.compose.animation.AnimatedVisibility(
                    visible = showPreviewAdd,
                    enter = if (motion) {
                        androidx.compose.animation.expandHorizontally(
                            tween(Motion.PRESS, easing = Motion.Decelerate), expandFrom = Alignment.Start, clip = false,
                        ) + fadeIn(tween(Motion.MICRO, delayMillis = Motion.PRESS))
                    } else androidx.compose.animation.EnterTransition.None,
                    exit = if (motion) {
                        fadeOut(tween(Motion.PRESS)) +
                            androidx.compose.animation.shrinkHorizontally(
                                tween(Motion.PRESS, delayMillis = Motion.PRESS, easing = Motion.Decelerate),
                                shrinkTowards = Alignment.Start, clip = false,
                            )
                    } else androidx.compose.animation.ExitTransition.None,
                ) {
                    TopBarIconButton(
                        onClick = {
                            if (!showPreviewAdd) return@TopBarIconButton
                            vm.addToSubscriptions()
                        },
                        busy = state.addingSubscription,
                        contentDescription = stringResource(R.string.add_confirm),
                        containerColor = scheme.primaryContainer,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_add),
                            contentDescription = null,
                            tint = scheme.primaryVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                if (hasTranslationKey && hasRepoIdentity) {
                    TranslateTopBarButton(
                        translateEnabled = translateEnabled,
                        anyTranslating = anyTranslating,
                        motion = motion,
                        onClick = {
                            val nextEnabled = !translateEnabled
                            failedBodies = emptySet()
                            failedShortTexts = emptySet()
                            translateEnabled = nextEnabled
                        },
                    )
                }
                if (hasRepoIdentity) {
                    TopBarIconButton(
                        onClick = { showMoreSheet = true },
                        contentDescription = stringResource(R.string.detail_more_actions),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_more),
                            contentDescription = null,
                            tint = scheme.onBackground,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
            if (glassEnabled && topBackdrop != null) {
                val unifiedStickyBlur = hasRepoIdentity && tabsStuck
                GlassTopAppBar(
                    title = "",
                    isContentScrolled = isDetailScrolled,
                    expandable = false,
                    progressiveBlur = !unifiedStickyBlur,
                    backdrop = topBackdrop,
                    scrollBehavior = scrollBehavior,
                    bandBrush = if (unifiedStickyBlur) {
                        androidx.compose.ui.graphics.SolidColor(Color.Transparent)
                    } else {
                        GlassTopAppBarDefaults.bandBrush(scheme.background)
                    },
                    navigationIcon = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = GlassTopAppBarDefaults.HorizontalPadding),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TopBarIconButton(
                                onClick = { if (showAppPicker) showAppPicker = false else onBack() },
                                contentDescription = stringResource(R.string.back),
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                                    contentDescription = null,
                                    tint = scheme.onBackground,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            ScrollToTopTitle(
                                text = titleText,
                                actionLabel = titleActionLabelRes,
                                alignment = Alignment.CenterStart,
                                onClick = { if (showTopTitle) titleClickAction() },
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                                    .graphicsLayer { alpha = topTitleProgress }
                                    .then(if (!showTopTitle) Modifier.clearAndSetSemantics { } else Modifier),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                endActionsContent()
                            }
                        }
                    },
                )
            } else {
                SmallTopAppBar(
                    color = scheme.background,
                    title = "",
                    actions = {
                        TopBarActionRow(minimum = 48.dp * 4 + 12.dp) {
                            PressIconButton(
                                onClick = { if (showAppPicker) showAppPicker = false else onBack() },
                                contentDescription = stringResource(R.string.back),
                                containerColor = androidx.compose.ui.graphics.Color.Unspecified,
                                outlined = true,
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                                    contentDescription = null,
                                    tint = scheme.onBackground,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp)
                                    .then(if (!showTopTitle) Modifier.clearAndSetSemantics { } else Modifier),
                            ) {
                                ScrollToTopTitle(
                                    text = titleText,
                                    actionLabel = titleActionLabelRes,
                                    animateText = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = topTitleProgress
                                            translationY = (1f - topTitleProgress) * 6.dp.toPx()
                                        },
                                    onClick = if (showTopTitle) titleClickAction else null,
                                )
                            }
                            endActionsContent()
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { padding ->
        val topPad = padding.calculateTopPadding()
        androidx.compose.runtime.SideEffect {
            if (measuredTopPad != topPad) measuredTopPad = topPad
        }
        if (!hasRepoIdentity) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .captureGlassBackdrop(topBackdrop)
                    .background(scheme.background)
                    .padding(top = topPad, bottom = padding.calculateBottomPadding(), start = 16.dp, end = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                val previewLoadingDwell = io.candy.tick.ui.common.rememberMinDwellBusy(state.previewFailed == null)
                val failedErr = state.previewFailed
                if (failedErr != null && !previewLoadingDwell) {
                    io.candy.tick.ui.common.StatusPage(
                        isError = true,
                        title = stringResource(R.string.add_preview_failed),
                        subtitle = io.candy.tick.ui.common.sourceErrorText(failedErr),
                        actionLabel = stringResource(R.string.retry),
                        onAction = vm::retryInitialPreview,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    androidx.compose.foundation.layout.Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        io.candy.tick.ui.common.LoadingDots(size = 18.dp, contentDescription = null)
                        top.yukonga.miuix.kmp.basic.Text(
                            text = stringResource(R.string.loading),
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onBackgroundVariant,
                        )
                    }
                }
            }
            return@Scaffold
        }
        val bottomPad = padding.calculateBottomPadding()
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
        ) {
            // 在 CandyPullToRefresh 外层锁定稳定视口高度，下拉时头卡/Tab 与下方空态 1:1 刚体同步位移
            val detailEmptyMinHeight = (maxHeight - topPad - bottomPad).coerceAtLeast(0.dp) * 0.45f
            val tabsTopPadding by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (state.banner != null) 12.dp else 16.dp,
                animationSpec = if (motion) {
                    androidx.compose.animation.core.tween(Motion.PHASE, easing = Motion.Decelerate)
                } else {
                    androidx.compose.animation.core.snap()
                },
                label = "detailTabsTopPadding",
            )
            val stickyFeatherOffset = if (tabsStuck) with(density) { stickyTabsHeightPx.toDp() } else 0.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .captureGlassBackdrop(topBackdrop)
                    .background(scheme.background),
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalDetailEmptyMinHeight provides detailEmptyMinHeight,
                ) {
                    io.candy.tick.ui.common.CandyPullToRefresh(
                        requestState = vm.state,
                        refreshing = { it.refreshing },
                        onRefresh = {
                            pullFrame = vm.state.value
                            vm.refresh()
                        },
                        pullToRefreshState = pullState,
                        topAppBarScrollBehavior = scrollBehavior,
                        topOffset = topPad,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val overscrollMotion = rememberMotionEnabled()
                        LazyColumn(
                            state = detailListState,
                            overscrollEffect = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .overScrollVertical(isEnabled = { overscrollMotion && state.tab != DetailViewModel.DetailTab.README })
                                .scrollEndHaptic()
                                .candyScrollBar(
                                    state = detailListState,
                                    trackPadding = PaddingValues(top = topPad + stickyFeatherOffset, bottom = 24.dp + bottomPad),
                                )
                                .topEdgeFeather(
                                    progress = { topFeatherProgress(detailListState) },
                                    enabled = pullState.refreshState == RefreshState.Idle,
                                    topOffset = topPad + stickyFeatherOffset,
                                ),
                            // 列表延伸至屏顶（y=0），通过 topPad 让位给 GlassTopAppBar，滚动时头卡与内容自然穿过顶栏渐进模糊带
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad, bottom = 24.dp + bottomPad),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                item {
                    // 头卡组（头卡 + 错误横幅）：banner 隐藏时 0 高度收在组内
                    androidx.compose.foundation.layout.Column(
                        // 顶栏自带视觉底隙：6dp 与下方 HistoryItemSpacing(10dp) 视觉对称；
                        // 将页签上方间距（tabsTopPadding）吸收在头卡底部，使吸顶页签紧贴顶栏下沿零缝隙
                        modifier = Modifier.padding(
                            top = 6.dp,
                            bottom = tabsTopPadding,
                        ),
                    ) {
                        HeaderCard(
                            state = state,
                            localVersion = localVersion,
                            onSelectBranch = { showBranchSheet = true },
                            onChangeLinked = { showAppPicker = true },
                            onInspectLinked = onOpenAppDetail,
                            onUnlink = {
                                // 不出胶囊：头卡关联行当场消失，视觉已确认
                                vm.setLinkedApp(null)
                            },
                            onLinkSuggestion = {
                                state.linkSuggestion?.let { (pkg, label) -> vm.setLinkedApp(pkg, newLabel = label) }
                            },
                            onDownloadUpdate = {
                                val targetTag = state.snapshot?.currentReleaseTag
                                val targetRelease = state.releases.firstOrNull { it.tagName == targetTag }
                                val targetSize = targetRelease?.let { rel ->
                                    val picked = state.selectedAssets[rel.tagName]
                                        ?: io.candy.tick.util.ApkPicker.pickWithPreference(
                                            rel.apkAssets,
                                            android.os.Build.SUPPORTED_ABIS.toList(),
                                            preferredPattern = repo?.preferredAssetPattern,
                                        ).asset
                                    picked?.size
                                }?.takeIf { it > 0L }
                                guardMeteredDownload(targetSize) { vm.downloadUpdate() }
                            },
                            onInstallUpdate = {
                                repo?.downloadedApk?.let { apk ->
                                    if (app.container.installManager.canRequestInstalls()) {
                                        vm.installDownloaded(apk, fromHeader = true)
                                    } else {
                                        showInstallPermDialog = true
                                    }
                                }
                            },
                            onCancelDownload = vm::cancelDownload,
                            onAddSubscription = {
                                vm.addToSubscriptions()
                            },
                            translatedDescription = if (translateEnabled) {
                                state.snapshot?.description?.trim()?.let { translations[it] }
                            } else null,
                        )
                        // 错误横幅出现/消失过渡：垂直展开/收起 + 淡入淡出，lastBanner 留帧避免退场硬跳
                        var lastBanner by remember { mutableStateOf(state.banner) }
                        if (state.banner != null) lastBanner = state.banner
                        io.candy.tick.ui.common.CandyExpandableVisibility(
                            visible = state.banner != null,
                            motionEnabled = motion,
                            expandFrom = Alignment.Top,
                            shrinkTowards = Alignment.Top,
                            label = "detailRefreshError",
                        ) {
                            lastBanner?.let { error ->
                                // 共用失败横幅（errorContainer 底 + 重试钮，与首页同构）；
                                // 用户可不刷新只关提示（dismissBanner 由此接线）
                                if (error == SourceError.BranchUnavailable) {
                                    Box(Modifier.padding(top = 10.dp)) {
                                        io.candy.tick.ui.common.InlineErrorRow(
                                            message = stringResource(R.string.branch_unavailable),
                                            onRetry = { vm.setBranch(null) },
                                            actionLabel = stringResource(R.string.branch_use_default),
                                        )
                                    }
                                } else ErrorBanner(
                                    error = error,
                                    modifier = Modifier.padding(top = 10.dp),
                                    hasSavedDetails = state.snapshot != null,
                                    onRetry = { vm.refresh(fromBanner = true) },
                                    onDismiss = vm::dismissBanner,
                                    retrying = state.bannerBusy,
                                    onConfigureToken = onOpenTokenSettings,
                                )
                            }
                        }
                    }
                }
                item(key = HISTORY_TABS_KEY) {
                    if (tabsStuck) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (stickyTabsHeightPx > 0) with(density) { stickyTabsHeightPx.toDp() } else 60.dp),
                        )
                    } else {
                        androidx.compose.foundation.layout.Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(scheme.background)
                                .onSizeChanged { stickyTabsHeightPx = it.height },
                        ) {
                            DetailTabs(
                                selected = tab,
                                orderedTabs = orderedDetailTabs,
                                unreadRelease = unreadRelease,
                                unreadCommit = unreadCommit,
                                unreadReleaseProgress = unreadReleaseProgress,
                                unreadCommitProgress = unreadCommitProgress,
                                onSelect = onSelectTab,
                                modifier = Modifier.padding(
                                    top = 0.dp,
                                    bottom = if (topBackdrop != null) 10.dp else 8.dp,
                                ),
                            )
                        }
                    }
                }
                if (lookupTag != null) {
                    item(key = RELEASE_LOOKUP_KEY) {
                        val message = when (lookupError) {
                            null -> R.string.detail_finding_release
                            SourceError.NotFound -> R.string.detail_notified_release_missing
                            else -> R.string.detail_notified_release_failed
                        }
                        io.candy.tick.ui.common.StatusPage(
                            compact = true,
                            isError = lookupError != null,
                            title = stringResource(message, lookupTag),
                            subtitle = lookupError?.let { io.candy.tick.ui.common.sourceErrorText(it) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            actionLabel = if (lookupError != null) stringResource(R.string.retry) else null,
                            onAction = { attempt++ },
                        )
                    }
                }
                if (firstPagePending && !readmeTab) {
                    historyPlaceholders(tab, placeholderCount, motion)
                    return@LazyColumn
                }
                // 提交跳转基址 + 本机已装版本（Screen 层算一次：列表卡不重复查 pm）
                val htmlBase = webUrl ?: return@LazyColumn
                val animateChanges = entrySettled && animateRefreshChanges && !tabMoving && !historyFading &&
                    !detailListState.isScrollInProgress && releaseRequestId == null
                val activeTranslations = if (translateEnabled) translations else emptyMap()
                when (tab) {
                    DetailViewModel.DetailTab.README -> {
                        readmeSection(
                            state = state,
                            owner = displayOwner,
                            repo = displayRepo,
                            renderState = readmeRenderState,
                            contentModifier = historyRowModifier,
                            showLoadingPlaceholder = readmePlaceholderReady,
                            preserveStickyViewport = tabsStuck,
                            onStopTranslate = { translateEnabled = false },
                            onLinkClick = { action ->
                                fun scrollToList(index: Int, scrollOffset: Int = 0) {
                                    scope.launch {
                                        if (motion) {
                                            detailListState.animateScrollToItem(index, scrollOffset)
                                        } else {
                                            detailListState.scrollToItem(index, scrollOffset)
                                        }
                                    }
                                }
                                when (action) {
                                    is io.candy.tick.util.ReadmeLinkAction.Anchor -> Unit
                                    is io.candy.tick.util.ReadmeLinkAction.InRepoMarkdown -> {
                                        vm.openReadmeFile(action.path, action.ref)
                                        scrollToList(HISTORY_TABS_INDEX)
                                    }
                                    is io.candy.tick.util.ReadmeLinkAction.InRepoReleases -> {
                                        interacted = true
                                        savedTab = DetailViewModel.DetailTab.RELEASES
                                        vm.setTab(DetailViewModel.DetailTab.RELEASES)
                                        val targetTag = action.tag
                                        if (targetTag != null) {
                                            expandedNotes = expandedNotes + targetTag
                                            scope.launch {
                                                suspend fun scrollReleaseWhenReady(targetIndex: Int) {
                                                    val ready = kotlinx.coroutines.withTimeoutOrNull(1_500L) {
                                                        snapshotFlow { currentTab to detailListState.layoutInfo.totalItemsCount }
                                                            .first { (activeTab, count) ->
                                                                activeTab != DetailViewModel.DetailTab.RELEASES || count > targetIndex
                                                            }
                                                    }
                                                    if (ready?.first == DetailViewModel.DetailTab.RELEASES && ready.second > targetIndex) {
                                                        if (motion) {
                                                            detailListState.animateScrollToItem(targetIndex)
                                                        } else {
                                                            detailListState.scrollToItem(targetIndex)
                                                        }
                                                    }
                                                }
                                                val idx = releases.indexOfFirst { it.tagName == targetTag }
                                                if (idx >= 0) {
                                                    scrollReleaseWhenReady(HISTORY_TABS_INDEX + 1 + idx)
                                                } else {
                                                    packageTag = targetTag
                                                    if (vm.findRelease(targetTag) == null) {
                                                        scrollReleaseWhenReady(HISTORY_TABS_INDEX + 1)
                                                    }
                                                }
                                            }
                                        } else {
                                            scrollToList(HISTORY_TABS_INDEX)
                                        }
                                    }
                                    io.candy.tick.util.ReadmeLinkAction.InRepoCommits -> {
                                        interacted = true
                                        savedTab = DetailViewModel.DetailTab.COMMITS
                                        vm.setTab(DetailViewModel.DetailTab.COMMITS)
                                        scrollToList(HISTORY_TABS_INDEX)
                                    }
                                    is io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload -> {
                                        pendingReadmeDownload = action
                                    }
                                    is io.candy.tick.util.ReadmeLinkAction.ExternalUrl -> {
                                        externalUriHandler.openUri(action.url)
                                    }
                                }
                            },
                            onNavigateBack = vm::navigateReadmeBack,
                            onResetToMain = vm::resetToDefaultReadme,
                            onRetry = vm::retryReadme,
                            onOpenOnGitHub = { url -> externalUriHandler.openUri(url) },
                        )
                    }
                    DetailViewModel.DetailTab.COMMITS -> {
                        commitList(
                            state = state,
                            entries = commitEntries,
                            contentModifier = historyRowModifier,
                            htmlBase = htmlBase,
                            expandedCommits = expandedCommits,
                            onToggleCommitBody = { sha ->
                                expandedCommits = if (sha in expandedCommits) expandedCommits - sha else expandedCommits + sha
                            },
                            showPagingIndicator = pullIdle,
                            animateRefreshChanges = animateChanges,
                            onLoadMore = vm::loadCommits,
                            translatedTexts = activeTranslations,
                        )
                    }
                    DetailViewModel.DetailTab.RELEASES -> {
                        releaseList(
                            state = state,
                            releases = releases,
                            latestStableTag = latestStableTag,
                            localTarget = localTarget,
                            notificationTag = if (packageTag == null && (!browsing || extraRelease != null)) tag else null,
                            contentModifier = historyRowModifier,
                            localVersion = localVersion,
                            htmlBase = htmlBase,
                            expandedNotes = expandedNotes,
                            onToggleNotes = { tag ->
                                expandedNotes = if (tag in expandedNotes) expandedNotes - tag else expandedNotes + tag
                            },
                            showPagingIndicator = pullIdle,
                            animateRefreshChanges = animateChanges,
                            onLoadMore = vm::loadReleases,
                            onSelectAsset = vm::selectAsset,
                            onRead = {
                                interacted = true
                                positioned = true
                                vm.markVisibleActivity(releaseTags = setOf(it))
                            },
                            onDownload = { release, asset ->
                                positioned = true
                                guardMeteredDownload(asset.size.takeIf { it > 0L }) {
                                    vm.downloadAsset(release, asset)
                                }
                            },
                            onRetry = { release, asset ->
                                positioned = true
                                guardMeteredDownload(asset.size.takeIf { it > 0L }) {
                                    vm.retryDownload(release, asset)
                                }
                            },
                            onInstallDownloaded = { apk ->
                                if (app.container.installManager.canRequestInstalls()) {
                                    vm.installDownloaded(apk)
                                } else {
                                    showInstallPermDialog = true
                                }
                            },
                            onDeleteDownloaded = vm::deleteDownloaded,
                            onCancelDownload = vm::cancelDownload,
                            allowDownload = state.isTracked || state.previewInfo != null,
                            onAddSubscription = if (!state.isTracked) ({ vm.addToSubscriptions() }) else null,
                            translatedTexts = activeTranslations,
                            translateEnabled = translateEnabled,
                            failedBodies = failedBodies,
                            hasTranslationKey = hasTranslationKey,
                            targetLang = targetLang,
                            onOpenTranslationSettings = {
                                if (onOpenTranslationSettings != null) {
                                    onOpenTranslationSettings()
                                } else {
                                    pendingTranslationConfig = true
                                }
                            },
                        )
                    }
                }
                }
                }
                }
            }
            // 吸顶时用覆盖 y=0..topPad+stickyTabsHeight 的单一连续 progressiveTextureBlur 托底：
            // 位于 captureGlassBackdrop 外部（合法采样）且位于 Scaffold.topBar 之下（绝不压暗顶栏标题与按钮）
            if (topBackdrop != null) {
                val stickyHeightDp = if (stickyTabsHeightPx > 0) with(density) { stickyTabsHeightPx.toDp() } else 52.dp
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(topPad + stickyHeightDp)
                        .graphicsLayer { alpha = if (tabsStuck) 1f else 0f }
                        .progressiveTextureBlur(
                            backdrop = topBackdrop,
                            shape = RectangleShape,
                            blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
                            gradient = ProgressiveBlur.Top.copy(startFraction = 0.45f, endFraction = 0.92f),
                            enabled = tabsStuck,
                        )
                        .background(
                            Brush.verticalGradient(
                                0.0f to scheme.background.copy(alpha = 0.72f),
                                0.45f to scheme.background.copy(alpha = 0.22f),
                                0.92f to Color.Transparent,
                            ),
                        ),
                )
            }
        }
    }
    // 吸顶页签位于 Scaffold 之后（z-order 高于 GlassTopAppBar），避免顶栏遮挡上半截；常驻组合树消除首次吸顶掉帧
    if (hasRepoIdentity) {
        val stickyVisibleAlpha = if (tabsStuck) 1f else 0f
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = measuredTopPad)
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = stickyVisibleAlpha
                    translationY = if (tabsStuck) 0f else -10000f
                }
                .then(if (!tabsStuck) Modifier.clearAndSetSemantics { } else Modifier)
                .then(
                    if (topBackdrop == null) {
                        Modifier.background(scheme.background)
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (tabsStuck) {
                        Modifier.pointerInput(Unit) {
                            detectTapGestures { }
                        }
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 16.dp)
                .onSizeChanged { stickyTabsHeightPx = it.height },
        ) {
            DetailTabs(
                selected = tab,
                orderedTabs = orderedDetailTabs,
                backdrop = topBackdrop,
                isContentScrolled = tabsStuck,
                unreadRelease = unreadRelease,
                unreadCommit = unreadCommit,
                unreadReleaseProgress = unreadReleaseProgress,
                unreadCommitProgress = unreadCommitProgress,
                onSelect = onSelectTab,
                modifier = Modifier.padding(
                    top = 0.dp,
                    bottom = if (topBackdrop != null) 10.dp else 8.dp,
                ),
            )
        }
    }
    }

    AppPickerSheet(
        show = showAppPicker,
        onPick = { pkg, label ->
            vm.setLinkedApp(pkg, newLabel = label)
            showAppPicker = false
        },
        onDismiss = { showAppPicker = false },
    )

    // 分支选择弹层（头卡胶囊呼出）：show 直通，退场有动效
    BranchPickerSheet(
        show = showBranchSheet,
        state = state,
        onSelect = { selected ->
            val effectiveCurrent = state.displayExplicitBranch ?: state.snapshot?.defaultBranch
            val effectiveSelected = selected ?: state.snapshot?.defaultBranch
            val changed = effectiveSelected != effectiveCurrent
            vm.setBranch(selected)
            showBranchSheet = false
            if (changed) {
                interacted = true
                browsing = true
                packageTag = null
                // 发布列表不随分支变化：在发布 Tab 切分支时自动切至提交；在 README / 提交 Tab 则留在当前页签并重载新分支内容
                if (releasesTab) {
                    savedTab = DetailViewModel.DetailTab.COMMITS
                    vm.setTab(DetailViewModel.DetailTab.COMMITS)
                }
            }
        },
        onDismiss = { showBranchSheet = false },
        onLoadBranches = vm::loadNextBranchPage,
        onVisibleBranches = vm::loadVisibleBranchDates,
    )

    // 更多操作浮层（收拢低频仓库级操作：完整路径展示 / 打开网页 / 复制链接 / 移除仓库）
    DetailMoreActionsSheet(
        show = showMoreSheet,
        repoPath = if (displayOwner != null && displayRepo != null) "$displayOwner/$displayRepo" else null,
        webUrl = webUrl,
        showRemove = state.isTracked,
        includePrerelease = repo?.includePrerelease ?: true,
        onToggleIncludePrerelease = vm::setIncludePrerelease,
        onRemove = {
            pendingRemoveConfirm = true
            showMoreSheet = false
        },
        onDismiss = {
            if (showMoreSheet) {
                pendingRemoveConfirm = false
                pendingTranslationConfig = false
                showMoreSheet = false
            }
        },
        onDismissFinished = {
            when {
                pendingRemoveConfirm -> {
                    pendingRemoveConfirm = false
                    showRemoveDialog = true
                }
                pendingTranslationConfig -> {
                    pendingTranslationConfig = false
                    onOpenTranslationSettings?.invoke()
                }
            }
        },
        onConfigureTranslation = if (!hasTranslationKey && onOpenTranslationSettings != null) {
            {
                pendingTranslationConfig = true
                showMoreSheet = false
            }
        } else null,
    )

    // 移除确认（破坏性操作）：show 直通，退场有动效；按关联应用与已下载包状态给出精准说明
    val removeMessageRes = when {
        repo?.linkedPackage != null && repo.downloadedApk != null -> R.string.remove_confirm_body_linked_with_apk
        repo?.linkedPackage != null -> R.string.remove_confirm_body_linked
        repo?.downloadedApk != null -> R.string.remove_confirm_body_with_apk
        else -> R.string.remove_confirm_body
    }
    DetailConfirmationSheet(
        show = showRemoveDialog && repo != null,
        title = stringResource(R.string.remove_confirm_title),
        message = stringResource(removeMessageRes, repo?.let { it.noteName ?: "${it.owner}/${it.repo}" }.orEmpty()),
        confirmText = stringResource(R.string.action_remove),
        destructive = true,
        onConfirm = {
            if (!showRemoveDialog) return@DetailConfirmationSheet
            showRemoveDialog = false
            vm.removeRepo(onRemoved)
        },
        onDismiss = { showRemoveDialog = false },
    )
    DetailConfirmationSheet(
        show = showInstallPermDialog,
        title = stringResource(R.string.install_perm_dialog_title),
        message = stringResource(R.string.install_perm_dialog_body),
        confirmText = stringResource(R.string.install_perm_dialog_action),
        onConfirm = {
            showInstallPermDialog = false
            if (!app.container.installManager.openInstallPermissionSettings()) {
                feedback.showMessage(sysSettingsUnavailableMsg, isError = true, errorCode = "E-SYS")
            }
        },
        onDismiss = { showInstallPermDialog = false },
    )
    MeteredDownloadConfirmSheet(
        show = pendingMeteredDownload != null,
        sizeBytes = pendingMeteredDownload?.first,
        isBatch = false,
        onConfirm = {
            val action = pendingMeteredDownload?.second
            pendingMeteredDownload = null
            action?.invoke()
        },
        onDismiss = { pendingMeteredDownload = null },
    )
    ReadmeDownloadSheet(
        download = pendingReadmeDownload,
        allowInAppDownload = state.isTracked,
        onDownloadInApp = { dl ->
            if (pendingReadmeDownload == null) return@ReadmeDownloadSheet
            pendingReadmeDownload = null
            scope.launch {
                feedback.showMessage(readmeResolvingMsg)
                val resolved = vm.resolveReleaseAssetForDownload(dl.tag, dl.fileName)
                if (resolved != null) {
                    val (rel, asset) = resolved
                    guardMeteredDownload(asset.size.takeIf { it > 0L }) {
                        vm.downloadAsset(rel, asset)
                    }
                } else {
                    feedback.showMessage(readmeNotFoundMsg)
                    externalUriHandler.openUri(dl.url)
                }
            }
        },
        onOpenInBrowser = { dl ->
            if (pendingReadmeDownload == null) return@ReadmeDownloadSheet
            pendingReadmeDownload = null
            externalUriHandler.openUri(dl.url)
        },
        onDismiss = { pendingReadmeDownload = null },
    )
}

private const val HISTORY_TABS_INDEX = 1
private const val HISTORY_TABS_KEY = "history-tabs"
private const val RELEASE_LOOKUP_KEY = "notification-release-lookup"

private fun LazyListLayoutInfo.isReleaseInFocus(key: String, topInset: Int = 0): Boolean {
    val item = visibleItemsInfo.firstOrNull { it.key == key } ?: return false
    val effectiveStart = viewportStartOffset + topInset
    val viewportHeight = (viewportEndOffset - effectiveStart).coerceAtLeast(1)
    val needed = minOf(item.size, viewportHeight * 2 / 3)
    return item.offset >= effectiveStart && item.offset + needed <= viewportEndOffset
}

private fun LazyListLayoutInfo.visibleHistoryKeys(titleHeight: Int, topInset: Int = 0): Set<String> {
    val effectiveStart = viewportStartOffset + topInset
    // asReversed：从旧到新收集——已读记忆容量从旧端淘汰，可见集合的最新行必须排在最后
    return visibleItemsInfo.asReversed().mapNotNullTo(mutableSetOf()) { item ->
        val key = item.key as? String ?: return@mapNotNullTo null
        val titleEnd = item.offset + minOf(titleHeight, item.size)
        key.takeIf {
            (item.contentType == "release" || item.contentType == "commit") &&
                item.offset >= effectiveStart && titleEnd <= viewportEndOffset
        }
    }
}

private fun Set<String>.historyIds(prefix: String): Set<String> =
    mapNotNullTo(mutableSetOf()) { if (it.startsWith(prefix)) it.removePrefix(prefix) else null }
