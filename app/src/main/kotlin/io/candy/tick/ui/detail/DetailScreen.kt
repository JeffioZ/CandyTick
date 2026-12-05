package io.candy.tick.ui.detail

import io.candy.tick.ui.common.topBarProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.ui.common.AppPickerSheet
import io.candy.tick.ui.common.ErrorBanner
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.MeteredDownloadConfirmSheet
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.shouldPromptMeteredDownload
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.ScrollToTopTitle
import io.candy.tick.ui.common.TopBarActionRow
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.data.InstallManager
import io.candy.tick.data.SourceError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.RefreshState
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled
import kotlin.math.roundToInt

@Composable
fun DetailScreen(
    target: DetailTarget,
    releaseRequestId: String? = null,
    releaseTag: String? = null,
    onBack: () -> Unit,
    onRemoved: () -> Unit,
) {
    val stateKey = target.routeKey
    val app = LocalContext.current.applicationContext as CandyTickApp
    var interacted by rememberSaveable(stateKey) { mutableStateOf(false) }
    var browsing by rememberSaveable(stateKey, releaseRequestId) { mutableStateOf(releaseRequestId == null) }
    var positioned by rememberSaveable(stateKey, releaseRequestId) { mutableStateOf(false) }
    // 版本更新日志与提交正文的展开集合（页面级持有：滚出屏/跨页签保持，标题「已在顶部再点一下」可全收起）
    var expandedNotes by rememberSaveable(stateKey) { mutableStateOf(setOf<String>()) }
    var expandedCommits by rememberSaveable(stateKey) { mutableStateOf(setOf<String>()) }
    var savedTab by rememberSaveable(stateKey, releaseRequestId) {
        mutableStateOf(if (releaseRequestId == null) DetailViewModel.DetailTab.README else DetailViewModel.DetailTab.RELEASES)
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
    val entryTransition = LocalNavAnimatedContentScope.current.transition
    // History travels with the page. Only acknowledgement, auto-scroll and refresh animations wait for entry.
    val entrySettled = entryTransition.currentState == EnterExitState.Visible &&
        entryTransition.targetState == EnterExitState.Visible
    val isExiting = entryTransition.targetState == EnterExitState.PostExit
    // WebView 延迟到进场转场完全落定后再挂载，并在页面生命周期内跨 Tab 复用（切回 README 0ms 无闪烁）
    var webViewAllowed by remember(stateKey) { mutableStateOf(false) }
    val readmeWebViewHolder = remember(stateKey) { ReadmeWebViewHolder() }
    androidx.compose.runtime.DisposableEffect(stateKey) {
        onDispose { readmeWebViewHolder.dispose() }
    }
    LaunchedEffect(entrySettled) {
        if (entrySettled) webViewAllowed = true
    }
    val scheme = MiuixTheme.colorScheme
    val pullSettled by remember(pullState) {
        derivedStateOf { pullState.refreshState == RefreshState.Idle && pullState.dragOffset <= 0f }
    }
    val pullIdle = !state.refreshing && pullSettled
    val readmeTab = tab == DetailViewModel.DetailTab.README
    val commitsTab = tab == DetailViewModel.DetailTab.COMMITS
    val releasesTab = tab == DetailViewModel.DetailTab.RELEASES
    val motion = rememberMotionEnabled()
    val targetPosition = when (tab) {
        DetailViewModel.DetailTab.README -> 0f
        DetailViewModel.DetailTab.RELEASES -> 1f
        DetailViewModel.DetailTab.COMMITS -> 2f
    }
    val tabPosition = animateFloatAsState(
        targetPosition, tween(if (motion) Motion.PHASE else 0, easing = Motion.Decelerate), label = "detailTab",
    )
    var lastTargetPosition by remember { mutableStateOf(targetPosition) }
    var tabJumpSpan by remember { mutableStateOf(1f) }
    if (targetPosition != lastTargetPosition) {
        tabJumpSpan = kotlin.math.abs(targetPosition - tabPosition.value).coerceAtLeast(1f)
        lastTargetPosition = targetPosition
    }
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
    // The selected plate and all incoming rows follow one clock. A fetch, scroll or page entry
    // doesn't trigger it, idle rows need no offset layer, and centered empty/error states stay still.
    val tabContentModifier = if (motion && tabMoving && !tabEmpty) {
        Modifier.offset {
            val shiftFraction = ((targetPosition - tabPosition.value) / tabJumpSpan).coerceIn(-1f, 1f)
            IntOffset((12.dp.toPx() * shiftFraction).roundToInt(), 0)
        }
    } else Modifier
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
    var pendingMeteredDownload by remember(stateKey) { mutableStateOf<Pair<Long?, () -> Unit>?>(null) }
    var pendingReadmeDownload by remember(stateKey) { mutableStateOf<io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload?>(null) }
    LaunchedEffect(showBranchSheet) { if (showBranchSheet) vm.loadBranches() }
    val context = LocalContext.current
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
    val detailAtTop by remember { derivedStateOf { !detailListState.canScrollBackward && !detailListState.isScrollInProgress } }
    val lookupTag = tag?.takeIf { awaitingTag && pageAvailable && localTarget == null }
    val obscured = showAppPicker || showBranchSheet || showRemoveDialog || showMoreSheet ||
        pendingMeteredDownload != null || pendingReadmeDownload != null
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
    val readmePlaceholderReady = key(stateKey, state.displayExplicitBranch, state.readmeTargetPath) { firstPagePlaceholderReady(readmePending) }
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
    val historyOpacity = key(stateKey, tab) {
        rememberHistoryContentOpacity(detailListState, tab, showPlaceholders, motion)
    }
    val historyFading by remember(historyOpacity) { derivedStateOf { historyOpacity.value < 1f } }
    val historyRowModifier = if (motion && !firstPagePending && historyFading) {
        tabContentModifier.graphicsLayer { alpha = historyOpacity.value }
    } else tabContentModifier
    val titleHeight = with(LocalDensity.current) { 32.dp.roundToPx() }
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
    LaunchedEffect(releaseRequestId, tag, browsing, positioned, releaseIndex, localTarget, entrySettled, lifecycleOwner) {
        if (browsing || positioned || !entrySettled) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (releaseIndex < 0) {
                // An older notification without a tag can open the tab, but identifies no release to acknowledge.
                detailListState.scrollToItem(if (localTarget == null) HISTORY_TABS_INDEX else HISTORY_TABS_INDEX + 1)
                if (tag == null) positioned = true
            } else {
                val key = "releases:$tag"
                val targetIndex = HISTORY_TABS_INDEX + 1 + releaseIndex
                snapshotFlow { detailListState.layoutInfo.totalItemsCount }.first { it > targetIndex }
                if (!detailListState.layoutInfo.isReleaseInFocus(key)) {
                    detailListState.scrollToItem(targetIndex)
                }
                snapshotFlow { key in detailListState.layoutInfo.visibleHistoryKeys(titleHeight) }.first { it }
                positioned = true
                if (packageTag == tag && releases[releaseIndex].apkAssets.isNotEmpty()) {
                    io.candy.tick.ui.common.Feedback.show(selectPackageMsg)
                }
            }
        }
    }
    val activity = state.snapshot?.activity
    LaunchedEffect(lifecycleOwner, releaseRequestId, tag, browsing, tab, entrySettled, obscured, tabMoving,
        activity?.unreadReleaseTags, activity?.unreadCommitShas) {
        if (!entrySettled || obscured || tabMoving) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow {
                if (historyFading || detailListState.isScrollInProgress) emptySet()
                else detailListState.layoutInfo.visibleHistoryKeys(titleHeight)
            }.collect { keys ->
                if (!browsing) {
                    if (tag != null && "releases:$tag" in keys) vm.markVisibleActivity(releaseTags = setOf(tag))
                } else when (tab) {
                    DetailViewModel.DetailTab.COMMITS -> vm.markVisibleActivity(commitShas = keys.historyIds("commits:"))
                    DetailViewModel.DetailTab.RELEASES -> vm.markVisibleActivity(releaseTags = keys.historyIds("releases:"))
                    DetailViewModel.DetailTab.README -> Unit
                }
            }
        }
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // 瞬时反馈走全局 FeedbackHost
    val doneMsg = stringResource(R.string.install_done)
    val failedMsg = stringResource(R.string.settings_install_failed)
    val failedWithReason = stringResource(R.string.install_failed_format)
    val mismatchMsg = stringResource(R.string.install_signature_mismatch)
    val autoLinkedFmt = stringResource(R.string.detail_auto_linked)
    val needPermMsg = stringResource(R.string.detail_need_install_permission)
    val missingDownloadMsg = stringResource(R.string.download_missing)
    val addedToast = stringResource(R.string.toast_subscription_added)
    val removedFmt = stringResource(R.string.removed_named)
    val localVersion = remember(context, state.repo, state.installEpoch) {
        state.repo?.let { io.candy.tick.util.installedVersionName(context, it) }
    }

    LaunchedEffect(vm, releaseRequestId, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.events.collect { event ->
                when (event) {
                    is DetailViewModel.Event.InstallResultEvent -> when (val r = event.result) {
                        is InstallManager.InstallResult.Success -> io.candy.tick.ui.common.Feedback.show(doneMsg)
                        is InstallManager.InstallResult.Failed -> io.candy.tick.ui.common.Feedback.show(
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
                            io.candy.tick.ui.common.Feedback.show(text = needPermMsg, isError = true, errorCode = "E-PERM")
                    }
                    is DetailViewModel.Event.AutoLinked -> io.candy.tick.ui.common.Feedback.show(autoLinkedFmt.format(event.displayName))
                    DetailViewModel.Event.DownloadMissing ->
                        io.candy.tick.ui.common.Feedback.show(missingDownloadMsg, isError = true, errorCode = "E-FILE")
                    is DetailViewModel.Event.ChoosePackage -> {
                        browsing = false
                        positioned = false
                        savedTab = DetailViewModel.DetailTab.RELEASES
                        packageTag = event.tag
                        attempt++
                    }
                    DetailViewModel.Event.SubscriptionAdded ->
                        io.candy.tick.ui.common.Feedback.show(addedToast)
                    is DetailViewModel.Event.SubscriptionRemoved ->
                        io.candy.tick.ui.common.Feedback.show(removedFmt.format(event.displayName))
                }
            }
        }
    }

    val repo = state.repo
    val displayOwner = state.displayOwner
    val displayRepo = state.displayRepo
    val hasRepoIdentity = displayOwner != null && displayRepo != null
    val webUrl = remember(displayOwner, displayRepo) {
        if (displayOwner != null && displayRepo != null) {
            "https://github.com/${Uri.encode(displayOwner)}/${Uri.encode(displayRepo)}"
        } else null
    }
    // ── 一键翻译（BYOK：未配置 API 密钥时隐藏按钮，配置后按需翻译可见内容与 README）──
    val appState by app.container.appStateStore.state.collectAsStateWithLifecycle()
    val hasTranslationKey by app.container.translator.isConfigured.collectAsStateWithLifecycle()
    val targetLang = remember(appState.settings.language) {
        app.container.translator.resolveTargetLanguage(appState.settings.language)
    }
    val translationModel = appState.settings.translationConfig.model.trim()
    var translateEnabled by rememberSaveable(stateKey) { mutableStateOf(false) }
    LaunchedEffect(hasTranslationKey) {
        if (!hasTranslationKey) translateEnabled = false
    }
    LaunchedEffect(translationModel) {
        readmeWebViewHolder.appliedLang = null
    }
    var translating by remember { mutableStateOf(false) }
    var readmeTranslating by remember { mutableStateOf(false) }
    val anyTranslating = translating || readmeTranslating
    var failedBodies by remember(stateKey, targetLang, translationModel) { mutableStateOf<Set<String>>(emptySet()) }
    var failedShortTexts by remember(stateKey, targetLang, translationModel) { mutableStateOf<Set<String>>(emptySet()) }
    var translations by remember(stateKey, targetLang, translationModel) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val translateFailedMsg = stringResource(R.string.detail_translate_failed)
    val visibleItemKeys by remember(detailListState) {
        derivedStateOf { detailListState.layoutInfo.visibleItemsInfo.map { it.key }.toSet() }
    }
    val currentTab by androidx.compose.runtime.rememberUpdatedState(tab)
    val currentDescription by androidx.compose.runtime.rememberUpdatedState(state.snapshot?.description)
    val currentCommits by androidx.compose.runtime.rememberUpdatedState(state.commits)
    val currentReleases by androidx.compose.runtime.rememberUpdatedState(releases)
    val currentExpandedNotes by androidx.compose.runtime.rememberUpdatedState(expandedNotes)
    val currentExpandedCommits by androidx.compose.runtime.rememberUpdatedState(expandedCommits)
    LaunchedEffect(
        translateEnabled,
        hasTranslationKey,
        targetLang,
        translationModel,
        tab,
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
        // 停稳后再对当前真正在屏的条目发起翻译，不取消在途 LLM 请求也不浪费配额。
        snapshotFlow {
            if (detailListState.isScrollInProgress) null
            else Triple(
                visibleItemKeys,
                currentExpandedNotes to currentExpandedCommits,
                Triple(currentDescription, currentCommits, currentReleases),
            )
        }.collect { snapshot ->
            val (keys, expandedPair, data) = snapshot ?: return@collect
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

            // 2) 当前页签可见内容（不展示的不翻；README 正文由 WebView DOM 桥独立批量翻译）
            when (tab) {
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
                var lastErrCode: String? = null
                // 已展开的更新日志优先翻译：用户点开卡片正盯着正文等，先响应视线焦点
                for (body in markdownMissing) {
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
                if (shortMissing.isNotEmpty()) {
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
                if (!anySucceeded && cachedHits.isEmpty()) {
                    io.candy.tick.ui.common.Feedback.show(
                        translateFailedMsg,
                        isError = true,
                        errorCode = lastErrCode ?: "E-TR",
                    )
                    if (translations.isEmpty() && !readmeWebViewHolder.hasAppliedDomTranslations) {
                        translateEnabled = false
                    }
                }
            } finally {
                translating = false
            }
        }
    }
    val pageBackdrop = if (top.yukonga.miuix.kmp.material.isRuntimeShaderSupported()) {
        top.yukonga.miuix.kmp.blur.rememberLayerBackdrop(backgroundColor = scheme.background)
    } else null
    // Chromium WebView 硬件绘制层与 Compose 离屏 GraphicsLayer（layerBackdrop 模糊采样）冲突，
    // 滚动、转场或弹出液态玻璃浮层时会导致图块闪烁与掉帧；README Tab 下同时停用页内与根级模糊层
    val activeBackdrop = pageBackdrop?.takeIf { !readmeTab }
    val appBackdropController = io.candy.tick.ui.common.LocalAppBackdropController.current
    androidx.compose.runtime.DisposableEffect(appBackdropController, readmeTab) {
        val release = if (readmeTab) appBackdropController?.suppress() else null
        onDispose { release?.invoke() }
    }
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
            val detailScrolled by remember { derivedStateOf { detailListState.canScrollBackward } }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .topBarProgressiveBlur(activeBackdrop, active = detailScrolled),
            ) {
                SmallTopAppBar(
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    title = "",
                    actions = {
                        TopBarActionRow(minimum = 48.dp * 4 + 12.dp) {
                            PressIconButton(
                                onClick = { if (showAppPicker) showAppPicker = false else onBack() },
                                contentDescription = stringResource(R.string.back),
                                containerColor = androidx.compose.ui.graphics.Color.Unspecified,
                                glass = true,
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                                    contentDescription = null,
                                    tint = scheme.onBackground,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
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
                                animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
                                label = "detailTopTitle",
                            )
                            Box(
                                Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp)
                                    .then(if (!showTopTitle) Modifier.clearAndSetSemantics { } else Modifier),
                            ) {
                                ScrollToTopTitle(
                                    text = state.displayTitle ?: stringResource(R.string.detail_title),
                                    actionLabel = if (detailAtTop && (
                                            (releasesTab && expandedNotes.count { it in releaseTagNames } > 0) ||
                                                (commitsTab && expandedCommits.count { it in commitShas } > 0)
                                            )
                                    ) R.string.collapse_all else R.string.scroll_to_top,
                                    animateText = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = topTitleProgress
                                            translationY = (1f - topTitleProgress) * 6.dp.toPx()
                                        },
                                    onClick = if (showTopTitle) {
                                        {
                                            browsing = true
                                            // 已在顶部再点一下：收起当前页签全部已展开的更新日志 / 提交详情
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
                                    } else null,
                                )
                            }
                            // 预览态且头卡已滚出视口时，在顶栏浮现快捷「添加订阅」按钮，无需滚回顶部
                            if (state.isPreview && hasRepoIdentity && showTopTitle) {
                                PressIconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        vm.addToSubscriptions()
                                    },
                                    enabled = !state.addingSubscription,
                                    contentDescription = stringResource(R.string.add_confirm),
                                    containerColor = scheme.primaryVariant.copy(alpha = 0.14f),
                                    glass = true,
                                ) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_add),
                                        contentDescription = null,
                                        tint = scheme.primaryVariant,
                                    )
                                }
                            }
                            // 一键翻译总开关：仅在用户配置了 BYOK API 密钥后展示，翻译中在绘制层柔和呼吸避免顶栏全量重组
                            if (hasTranslationKey && hasRepoIdentity) {
                                TranslateTopBarButton(
                                    translateEnabled = translateEnabled,
                                    anyTranslating = anyTranslating,
                                    motion = motion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        failedBodies = emptySet()
                                        failedShortTexts = emptySet()
                                        translateEnabled = !translateEnabled
                                    },
                                )
                            }
                            // 低频仓库级动作（打开网页 / 复制链接 / 移除订阅）统一收进「更多」，释放顶栏标题空间
                            if (hasRepoIdentity) {
                                PressIconButton(
                                    onClick = { showMoreSheet = true },
                                    contentDescription = stringResource(R.string.detail_more_actions),
                                    containerColor = androidx.compose.ui.graphics.Color.Unspecified,
                                    glass = true,
                                ) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_more),
                                        contentDescription = null,
                                        tint = scheme.onBackground,
                                    )
                                }
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { padding ->
        val topPad = padding.calculateTopPadding()
        if (!hasRepoIdentity) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPad, bottom = padding.calculateBottomPadding(), start = 16.dp, end = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (state.previewFailed != null) {
                    io.candy.tick.ui.common.StatusPage(
                        isError = true,
                        title = stringResource(R.string.add_preview_failed),
                        subtitle = io.candy.tick.ui.common.sourceErrorText(state.previewFailed),
                        actionLabel = stringResource(R.string.retry),
                        onAction = vm::retryInitialPreview,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    io.candy.tick.ui.common.LoadingDots(dotSize = 5.dp)
                }
            }
            return@Scaffold
        }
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
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .then(if (activeBackdrop != null) Modifier.layerBackdrop(activeBackdrop) else Modifier),
        ) {
            LazyColumn(
                state = detailListState,
                modifier = Modifier
                    .fillMaxSize()
                    .candyScrollBar(
                        state = detailListState,
                        trackPadding = PaddingValues(top = topPad, bottom = 32.dp),
                    ),
                // 底部 32：全 App 滚动终止留白统一档；提交页签由组头与分段卡自管间距以实现同日无隙拼接
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(if (commitsTab) 0.dp else HistoryItemSpacing),
            ) {
                item {
                    // 头卡组（头卡 + 错误横幅）：banner 隐藏时 0 高度收在组内
                    androidx.compose.foundation.layout.Column(
                        // 顶栏自带视觉底隙：6dp 与下方 HistoryItemSpacing(10dp) 视觉对称
                        modifier = Modifier.padding(
                            top = 6.dp,
                            bottom = if (commitsTab) HistoryItemSpacing else 0.dp,
                        ),
                    ) {
                        HeaderCard(
                            state = state,
                            localVersion = localVersion,
                            onSelectBranch = { showBranchSheet = true },
                            onChangeLinked = { showAppPicker = true },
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
                                        ?: io.candy.tick.util.ApkPicker.pick(rel.apkAssets, android.os.Build.SUPPORTED_ABIS.toList()).first
                                    picked?.size
                                }?.takeIf { it > 0L }
                                guardMeteredDownload(targetSize) { vm.downloadUpdate() }
                            },
                            onInstallUpdate = { repo?.downloadedApk?.let { vm.installDownloaded(it, fromHeader = true) } },
                            onCancelDownload = vm::cancelDownload,
                            onAddSubscription = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.addToSubscriptions()
                            },
                            translatedDescription = if (translateEnabled) {
                                state.snapshot?.description?.trim()?.let { translations[it] }
                            } else null,
                        )
                        // 错误横幅出现/消失过渡：垂直展开/收起 + 淡入淡出，lastBanner 留帧避免退场硬跳
                        var lastBanner by remember { mutableStateOf(state.banner) }
                        if (state.banner != null) lastBanner = state.banner
                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.banner != null,
                            enter = if (motion) {
                                androidx.compose.animation.expandVertically(
                                    animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                                    expandFrom = Alignment.Top,
                                ) + fadeIn(tween(Motion.PANEL))
                            } else androidx.compose.animation.EnterTransition.None,
                            exit = if (motion) {
                                androidx.compose.animation.shrinkVertically(
                                    animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                                    shrinkTowards = Alignment.Top,
                                ) + fadeOut(tween(Motion.MICRO))
                            } else androidx.compose.animation.ExitTransition.None,
                            label = "detailRefreshError",
                        ) {
                            lastBanner?.let { error ->
                                // 共用失败横幅（errorContainer 底 + 重试钮，与首页同构）；
                                // 用户可不刷新只关提示（dismissBanner 由此接线）
                                if (error == SourceError.BranchUnavailable) {
                                    io.candy.tick.ui.common.InlineErrorRow(
                                        message = stringResource(R.string.branch_unavailable),
                                        onRetry = { vm.setBranch(null) },
                                        actionLabel = stringResource(R.string.branch_use_default),
                                    )
                                } else ErrorBanner(
                                    error = error,
                                    modifier = Modifier.padding(top = 10.dp),
                                    hasSavedDetails = state.snapshot != null,
                                    onRetry = vm::refresh,
                                    onDismiss = vm::dismissBanner,
                                )
                            }
                        }
                    }
                }
                item(key = HISTORY_TABS_KEY) {
                    val tabsTopPadding by animateDpAsState(
                        targetValue = if (state.banner != null) 0.dp else 8.dp,
                        animationSpec = if (motion) tween(Motion.PANEL) else snap(),
                        label = "tabsTop",
                    )
                    DetailTabs(
                        selected = tab,
                        position = tabPosition,
                        onSelect = { selected ->
                            interacted = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            savedTab = selected
                            vm.setTab(selected)
                            browsing = true
                            packageTag = null
                        },
                        // 错误横幅在场时页签顶部留白归零：横幅内衬 6 + item 间距 10 = 16dp，
                        // 与横幅上方 10+6=16 对齐；随横幅 220ms 尺寸过渡同拍动画（与首页列表顶隙
                        // 同规则），避免两段跳动
                        modifier = Modifier.padding(
                            top = tabsTopPadding,
                            bottom = if (commitsTab) 8.dp + HistoryItemSpacing else 8.dp,
                        ),
                    )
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
                            githubApi = app.container.githubApi,
                            webViewHolder = readmeWebViewHolder,
                            // 避免对硬件加速 WebView 叠加 Compose 离屏 graphicsLayer（仅保留布局位移）
                            contentModifier = tabContentModifier,
                            allowWebView = webViewAllowed,
                            isExiting = isExiting,
                            showLoadingPlaceholder = readmePlaceholderReady,
                            translateEnabled = translateEnabled && hasTranslationKey,
                            targetLang = targetLang,
                            onRequestTranslateBlocks = { blocks, onChunk ->
                                val res = app.container.translator.translateHtmlBlocks(blocks, targetLang, onChunk)
                                if (!res.succeeded && blocks.isNotEmpty()) {
                                    io.candy.tick.ui.common.Feedback.show(
                                        text = translateFailedMsg,
                                        isError = true,
                                        errorCode = res.errorCode ?: "E-TR",
                                    )
                                    if (translations.isEmpty() && !readmeWebViewHolder.hasAppliedDomTranslations) {
                                        translateEnabled = false
                                    }
                                }
                                res.succeeded
                            },
                            onStopTranslate = { translateEnabled = false },
                            onTranslatingChange = { readmeTranslating = it },
                            onLinkClick = { action ->
                                when (action) {
                                    is io.candy.tick.util.ReadmeLinkAction.Anchor -> {
                                        vm.triggerReadmeAnchor(action.slug)
                                    }
                                    is io.candy.tick.util.ReadmeLinkAction.InRepoMarkdown -> {
                                        vm.openReadmeFile(action.path, action.ref, action.anchor)
                                        if (action.anchor == null) {
                                            scope.launch { detailListState.animateScrollToItem(HISTORY_TABS_INDEX) }
                                        }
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
                                                        detailListState.animateScrollToItem(targetIndex)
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
                                            scope.launch { detailListState.animateScrollToItem(HISTORY_TABS_INDEX) }
                                        }
                                    }
                                    io.candy.tick.util.ReadmeLinkAction.InRepoCommits -> {
                                        interacted = true
                                        savedTab = DetailViewModel.DetailTab.COMMITS
                                        vm.setTab(DetailViewModel.DetailTab.COMMITS)
                                        scope.launch { detailListState.animateScrollToItem(HISTORY_TABS_INDEX) }
                                    }
                                    is io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload -> {
                                        pendingReadmeDownload = action
                                    }
                                    is io.candy.tick.util.ReadmeLinkAction.ExternalUrl -> {
                                        externalUriHandler.openUri(action.url)
                                    }
                                }
                            },
                            onScrollToWebOffsetPx = { webOffsetPx ->
                                scope.launch {
                                    detailListState.animateScrollToItem(HISTORY_TABS_INDEX + 1, scrollOffset = webOffsetPx)
                                }
                            },
                            onAnchorConsumed = vm::consumePendingReadmeAnchor,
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
                            onInstallDownloaded = { vm.installDownloaded(it) },
                            onDeleteDownloaded = vm::deleteDownloaded,
                            onCancelDownload = vm::cancelDownload,
                            allowDownload = state.isTracked,
                            translatedTexts = activeTranslations,
                            translateEnabled = translateEnabled,
                            failedBodies = failedBodies,
                        )
                    }
                }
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
        onRemove = {
            showMoreSheet = false
            showRemoveDialog = true
        },
        onDismiss = { showMoreSheet = false },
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
            // 破坏性确认时刻：轻触感（视觉红按钮之外的物理确认）
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            showRemoveDialog = false
            vm.removeRepo(onRemoved)
        },
        onDismiss = { showRemoveDialog = false },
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
                io.candy.tick.ui.common.Feedback.show(readmeResolvingMsg)
                val resolved = vm.resolveReleaseAssetForDownload(dl.tag, dl.fileName)
                if (resolved != null) {
                    val (rel, asset) = resolved
                    guardMeteredDownload(asset.size.takeIf { it > 0L }) {
                        vm.downloadAsset(rel, asset)
                    }
                } else {
                    io.candy.tick.ui.common.Feedback.show(readmeNotFoundMsg)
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

@Composable
private fun ReadmeDownloadSheet(
    download: io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload?,
    allowInAppDownload: Boolean,
    onDownloadInApp: (io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload) -> Unit,
    onOpenInBrowser: (io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    var lastDownload by remember { mutableStateOf(download) }
    if (download != null) lastDownload = download
    val active = lastDownload
    io.candy.tick.ui.common.CandySheet(
        show = download != null,
        title = stringResource(R.string.readme_download_sheet_title),
        onDismissRequest = onDismiss,
    ) {
        if (active != null) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = active.fileName,
                    style = io.candy.tick.ui.theme.MonoTokenStyle,
                    color = scheme.onBackgroundVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                val actionsEnabled = download != null
                if (allowInAppDownload) {
                    top.yukonga.miuix.kmp.basic.TextButton(
                        text = stringResource(R.string.readme_download_via_app),
                        onClick = { onDownloadInApp(active) },
                        enabled = actionsEnabled,
                        colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                top.yukonga.miuix.kmp.basic.TextButton(
                    text = stringResource(R.string.readme_download_via_browser),
                    onClick = { onOpenInBrowser(active) },
                    enabled = actionsEnabled,
                    colors = if (allowInAppDownload) {
                        top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColors()
                    } else {
                        top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColorsPrimary()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TranslateTopBarButton(
    translateEnabled: Boolean,
    anyTranslating: Boolean,
    motion: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val glassEnabled = top.yukonga.miuix.kmp.material.isRuntimeShaderSupported()
    val translateTint by androidx.compose.animation.animateColorAsState(
        targetValue = if (translateEnabled) scheme.primaryVariant else scheme.onBackground,
        animationSpec = if (motion) tween(Motion.PHASE) else snap(),
        label = "translateTint",
    )
    val inactiveBg = if (glassEnabled) androidx.compose.ui.graphics.Color.Transparent else scheme.surfaceContainer
    val activeBg = if (glassEnabled) {
        scheme.primaryVariant.copy(alpha = 0.14f)
    } else {
        scheme.primaryVariant.copy(alpha = 0.14f).compositeOver(scheme.surfaceContainer)
    }
    val translateBg by androidx.compose.animation.animateColorAsState(
        targetValue = if (translateEnabled) activeBg else inactiveBg,
        animationSpec = if (motion) tween(Motion.PHASE) else snap(),
        label = "translateBg",
    )
    val pulseState: androidx.compose.runtime.State<Float>? = if (anyTranslating && motion) {
        val infinite = androidx.compose.animation.core.rememberInfiniteTransition(label = "translatePulse")
        infinite.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = tween(
                    durationMillis = 1000,
                    easing = androidx.compose.animation.core.EaseInOutSine,
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "translatePulseAlpha",
        )
    } else null
    PressIconButton(
        onClick = onClick,
        contentDescription = stringResource(
            if (translateEnabled) R.string.detail_show_original else R.string.detail_translate,
        ),
        containerColor = translateBg,
        glass = true,
        modifier = if (anyTranslating) {
            Modifier.graphicsLayer { alpha = pulseState?.value ?: 0.55f }
        } else Modifier,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_translate),
            contentDescription = null,
            tint = translateTint,
        )
    }
}

private const val HISTORY_TABS_INDEX = 1
private const val HISTORY_TABS_KEY = "history-tabs"
private const val RELEASE_LOOKUP_KEY = "notification-release-lookup"

@Composable
private fun DetailMoreActionsSheet(
    show: Boolean,
    repoPath: String?,
    webUrl: String?,
    showRemove: Boolean,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scheme = MiuixTheme.colorScheme
    val links = rememberExternalUriHandler()
    val copyLabel = stringResource(R.string.copy_repo_link)

    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.detail_more_actions),
        onDismissRequest = onDismiss,
    ) {
        val dark = LocalDarkTheme.current
        val cardShape = RoundedCornerShape(16.dp)
        // 统一浮层软底分组卡（玻璃态微半透 / 低版本柔和实色）+ 薄荷淡底徽章；危险项沿用同款中性卡 + 淡红徽章 + 红字
        val groupBg = io.candy.tick.ui.common.sheetCardColor()
        val actionBadgeBg = scheme.primaryVariant.copy(alpha = 0.12f)
        val dangerBadgeBg = scheme.error.copy(alpha = if (dark) 0.14f else 0.11f)
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = if (repoPath != null) 0.dp else 8.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (repoPath != null) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = repoPath,
                    style = io.candy.tick.ui.theme.MonoTokenStyle,
                    color = scheme.onBackgroundVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
                )
            }
            if (webUrl != null) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(groupBg),
                ) {
                    DetailSheetActionRow(
                        icon = R.drawable.ic_external_link,
                        title = stringResource(R.string.open_in_browser),
                        titleColor = scheme.onSurface,
                        iconTint = scheme.primaryVariant,
                        badgeBg = actionBadgeBg,
                        onClick = {
                            onDismiss()
                            links.openUri(webUrl)
                        },
                    )
                    DetailSheetDivider(io.candy.tick.ui.common.sheetDividerColor())
                    DetailSheetActionRow(
                        icon = R.drawable.ic_link,
                        title = copyLabel,
                        titleColor = scheme.onSurface,
                        iconTint = scheme.primaryVariant,
                        badgeBg = actionBadgeBg,
                        onClick = {
                            onDismiss()
                            runCatching {
                                val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                                clipboard.setPrimaryClip(ClipData.newPlainText(copyLabel, webUrl))
                            }.onSuccess {
                                Feedback.show(resources.getString(R.string.toast_copied))
                            }.onFailure {
                                Feedback.show(resources.getString(R.string.copy_repo_link_failed), isError = true, errorCode = "E-CLIP")
                            }
                        },
                    )
                }
            }
            if (showRemove) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(groupBg),
                ) {
                    DetailSheetActionRow(
                        icon = R.drawable.ic_delete,
                        title = stringResource(R.string.detail_remove_repo),
                        titleColor = scheme.onErrorContainer,
                        iconTint = scheme.onErrorContainer,
                        badgeBg = dangerBadgeBg,
                        onClick = onRemove,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailSheetDivider(color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 60.dp, end = 16.dp)
            .height(0.5.dp)
            .background(color),
    )
}

@Composable
private fun DetailSheetActionRow(
    icon: Int,
    title: String,
    titleColor: androidx.compose.ui.graphics.Color,
    iconTint: androidx.compose.ui.graphics.Color,
    badgeBg: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val badgeShape = RoundedCornerShape(10.dp)
    top.yukonga.miuix.kmp.basic.BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        title = title,
        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = titleColor),
        startAction = {
            Box(
                modifier = Modifier
                    // end=4dp 配合 BasicComponent 默认 8dp 凑齐 12dp 图文间距，与 DetailSheetDivider(start=60dp) 对齐
                    .padding(end = 4.dp)
                    .size(34.dp)
                    .clip(badgeShape)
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
        onClick = onClick,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    )
}

private fun LazyListLayoutInfo.isReleaseInFocus(key: String): Boolean {
    val item = visibleItemsInfo.firstOrNull { it.key == key } ?: return false
    val viewportHeight = viewportEndOffset - viewportStartOffset
    val needed = minOf(item.size, viewportHeight * 2 / 3)
    return item.offset >= viewportStartOffset && item.offset + needed <= viewportEndOffset
}

private fun LazyListLayoutInfo.visibleHistoryKeys(titleHeight: Int): Set<String> =
    // asReversed：从旧到新收集——已读记忆容量从旧端淘汰，可见集合的最新行必须排在最后
    visibleItemsInfo.asReversed().mapNotNullTo(mutableSetOf()) { item ->
        val key = item.key as? String ?: return@mapNotNullTo null
        val titleEnd = item.offset + minOf(titleHeight, item.size)
        key.takeIf {
            (item.contentType == "release" || item.contentType == "commit") &&
                item.offset >= viewportStartOffset && titleEnd <= viewportEndOffset
        }
    }

private fun Set<String>.historyIds(prefix: String): Set<String> =
    mapNotNullTo(mutableSetOf()) { if (it.startsWith(prefix)) it.removePrefix(prefix) else null }
