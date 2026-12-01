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
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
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
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.ui.common.CandyPullToRefresh
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.refreshRotation
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.topBarProgressiveBlur
import io.candy.tick.ui.theme.MonoTokenStyle
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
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
    var sheetPackage by remember { mutableStateOf<String?>(null) }
    var pendingBatch by remember { mutableStateOf<StoreBatchPlan?>(null) }
    var showCheckDetails by rememberSaveable { mutableStateOf(false) }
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
    fun openInMarket(storeId: String, packageName: String) {
        val marketPkg = StoreCatalog.descriptorOf(storeId)?.marketPackage
        val uri = Uri.parse("market://details?id=${Uri.encode(packageName)}")
        val targeted = marketPkg?.let { pkgName ->
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, uri).setPackage(pkgName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
        } ?: false
        if (!targeted) {
            val generic = runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (!generic) {
                Feedback.show(resources.getString(R.string.store_open_market_unavailable), isError = true)
            }
        }
    }

    val scheme = MiuixTheme.colorScheme
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    val lifecycleOwner = LocalLifecycleOwner.current
    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val searchAllowed = activeTab == StoreFilterTab.ALL_INSTALLED &&
        (state.allInstalled.isNotEmpty() || showSearch)
    val searchActive = showSearch && activeTab == StoreFilterTab.ALL_INSTALLED
    val searchVisibility = remember { MutableTransitionState(searchActive) }.apply { targetState = searchActive }
    val clearSearch = clearTextFieldAction(searchFocus) { query = "" }
    fun closeSearch() {
        keyboard?.hide()
        query = ""
        showSearch = false
    }
    LaunchedEffect(activeTab) {
        if (activeTab != StoreFilterTab.ALL_INSTALLED && (showSearch || query.isNotEmpty())) {
            closeSearch()
        }
    }
    BackHandler(enabled = searchActive, onBack = ::closeSearch)
    val pageBackdrop = if (isRuntimeShaderSupported()) rememberLayerBackdrop(backgroundColor = scheme.background) else null
    val scrolled by remember(listState) {
        derivedStateOf { listState.canScrollBackward }
    }
    val pullState = rememberPullToRefreshState()

    val shownItems = when (activeTab) {
        StoreFilterTab.UPDATABLE -> state.updatable
        StoreFilterTab.ALL_INSTALLED -> remember(state.allInstalled, query) {
            val term = query.trim()
            state.allInstalled.filter { it.local.displayName.contains(term, true) || it.local.packageName.contains(term, true) }
        }
        StoreFilterTab.SKIPPED -> state.skipped
    }
    // 与 DetailScreen 同款共享时钟：页签滑块与下方列表行同拍横向落位
    val targetTabPosition = StoreFilterTab.entries.indexOf(activeTab).coerceAtLeast(0).toFloat()
    val tabPosition = animateFloatAsState(
        targetValue = targetTabPosition,
        animationSpec = tween(if (motionEnabled) Motion.PHASE else 0, easing = Motion.Decelerate),
        label = "storeTab",
    )
    val tabMoving by remember(tabPosition, targetTabPosition) {
        derivedStateOf { tabPosition.value != targetTabPosition }
    }
    val tabContentModifier = if (motionEnabled && tabMoving && shownItems.isNotEmpty()) {
        Modifier.offset {
            IntOffset((12.dp.toPx() * (targetTabPosition - tabPosition.value)).roundToInt(), 0)
        }
    } else Modifier

    val sheetItem = sheetPackage?.let { pkg -> state.allInstalled.firstOrNull { it.local.packageName == pkg } }
    val singleCheckPackage by vm.singleCheckPackage.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = Color.Transparent,
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .topBarProgressiveBlur(pageBackdrop, active = scrolled),
            ) {
                SecondaryScrollToTopBar(
                    title = stringResource(R.string.store_updates_title),
                    onBack = onBack,
                    onTitleClick = { scope.launch { listState.scrollToTop(motionEnabled) } },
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
                            onClick = onOpenStoreSettings,
                            contentDescription = stringResource(R.string.store_settings_title),
                            containerColor = Color.Unspecified,
                            glass = true,
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_settings),
                                contentDescription = null,
                                tint = scheme.onBackground,
                            )
                        }
                    },
                )
            }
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
            val hasTopInsetBlock = searchVisibility.currentState || searchVisibility.targetState
            val listTopPad = (if (hasTopInsetBlock) 0.dp else topPad) + 4.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = padding.calculateBottomPadding())
                    .then(if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = if (hasTopInsetBlock) topPad else 0.dp),
                ) {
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
                        topOffset = if (hasTopInsetBlock) 0.dp else topPad,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                // 顶栏自身底部自带约 6dp 视觉留白：+4dp 与下方 spacedBy(10dp) 严格对称
                                top = listTopPad,
                                bottom = 32.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .candyScrollBar(
                                    state = listState,
                                    trackPadding = PaddingValues(top = listTopPad, bottom = 32.dp),
                                ),
                        ) {
                            item(key = "filter_tabs") {
                                StoreTabs(
                                    selected = activeTab,
                                    position = tabPosition,
                                    items = listOf(
                                        StoreTabItem(stringResource(R.string.store_tab_updatable_name), state.availableCount),
                                        StoreTabItem(stringResource(R.string.store_tab_all_name), state.allInstalled.size),
                                        StoreTabItem(stringResource(R.string.store_tab_skipped_name), state.skipped.size),
                                    ),
                                    onSelect = { activeTab = it },
                                )
                            }

                            item(key = "check_summary") {
                                val progress by vm.checkProgress.collectAsStateWithLifecycle()
                                StoreCheckSummaryCard(state, checking, progress, onDetails = { showCheckDetails = true })
                            }

                            if (activeTab == StoreFilterTab.UPDATABLE && batch.count >= 2) {
                                item(key = "batch_action") {
                                    SecondaryButton(
                                        text = stringResource(R.string.store_update_all),
                                        onClick = {
                                            if (batch.downloads.isNotEmpty() && vm.shouldPromptMetered(batch.estimatedBytes ?: 0L)) {
                                                pendingBatch = batch
                                            } else {
                                                startBatch(batch, meteredConfirmed = false)
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .animateItem(
                                                fadeInSpec = if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else null,
                                                fadeOutSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                                                placementSpec = if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else null,
                                            ),
                                    )
                                }
                            }

                    if (shownItems.isEmpty() && (activeTab != StoreFilterTab.UPDATABLE || state.lastCheckComplete == true)) {
                        item(key = "empty_tab") {
                            AnimatedContent(
                                targetState = activeTab,
                                transitionSpec = {
                                    val spec = if (motionEnabled) tween<Float>(Motion.MICRO) else snap()
                                    fadeIn(spec) togetherWith fadeOut(spec)
                                },
                                label = "storeEmptyTab",
                                modifier = Modifier.animateItem(
                                    fadeInSpec = if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else null,
                                    fadeOutSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                                    placementSpec = if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else null,
                                ),
                            ) { tab ->
                                when {
                                    tab == StoreFilterTab.UPDATABLE -> StatusPage(
                                        icon = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                        title = stringResource(R.string.store_empty_updatable_title),
                                        subtitle = stringResource(R.string.store_empty_updatable_desc),
                                        modifier = Modifier.fillParentMaxHeight(0.60f).fillMaxWidth(),
                                    )
                                    tab == StoreFilterTab.ALL_INSTALLED -> StatusPage(
                                        icon = ImageVector.vectorResource(R.drawable.ic_package),
                                        title = stringResource(when {
                                            query.isNotBlank() -> R.string.picker_no_match
                                            checking && state.lastCheckComplete == null -> R.string.store_reading_apps
                                            else -> R.string.store_empty_all
                                        }),
                                        modifier = Modifier.fillParentMaxHeight(0.60f).fillMaxWidth(),
                                    )
                                    else -> StatusPage(
                                        icon = ImageVector.vectorResource(R.drawable.ic_hide),
                                        title = stringResource(R.string.store_empty_skipped),
                                        subtitle = stringResource(R.string.store_empty_skipped_desc),
                                        modifier = Modifier.fillParentMaxHeight(0.60f).fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    } else {
                        items(shownItems, key = { "${activeTab.name}:${it.local.packageName}" }) { row ->
                            val task = if (row.task is StoreTaskState.Downloading) {
                                val progress = remember(row.local.packageName, vm) {
                                    vm.tasks.map { it[row.local.packageName] }.distinctUntilChanged()
                                }
                                progress.collectAsStateWithLifecycle(initialValue = row.task).value
                            } else row.task
                            StoreAppCard(
                                row = if (task == row.task) row else row.copy(task = task),
                                onCardClick = { sheetPackage = row.local.packageName },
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
                                modifier = tabContentModifier.animateItem(
                                    fadeInSpec = if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else null,
                                    fadeOutSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                                    placementSpec = if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else null,
                                ),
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

    CandySheet(
        show = pendingBatch != null,
        title = stringResource(R.string.store_metered_title),
        onDismissRequest = { pendingBatch = null },
    ) {
        if (pendingBatch == null) return@CandySheet
        val bytes = pendingBatch?.estimatedBytes ?: 0L
        val msg = if (bytes > 0L) {
            stringResource(R.string.store_metered_confirm_all, Formatter.formatShortFileSize(context, bytes))
        } else {
            stringResource(R.string.store_metered_confirm_unknown)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = msg,
                style = MiuixTheme.textStyles.body2,
                color = scheme.onSurfaceContainerVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            PrimaryButton(
                text = stringResource(R.string.store_metered_continue),
                onClick = {
                    pendingBatch?.let { startBatch(it, meteredConfirmed = true) }
                    pendingBatch = null
                },
                modifier = Modifier.fillMaxWidth(),
            )
            SecondaryButton(
                text = stringResource(R.string.cancel),
                onClick = { pendingBatch = null },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun StoreCheckSummaryCard(
    state: StoreUpdatesUiState,
    checking: Boolean,
    progress: StoreCheckProgress?,
    onDetails: () -> Unit,
) {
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
    CandySheet(show = show, title = stringResource(R.string.store_check_details), onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.lastCheckedAt?.let {
                Text(
                    stringResource(R.string.store_last_full_check, relTimeString(it)),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onSurfaceContainerVariant,
                )
            }
            val separator = stringResource(R.string.list_separator)
            val sources = state.enabledStores.map { id ->
                StoreCatalog.descriptorOf(id)?.let { stringResource(it.nameRes) } ?: id
            }
            Text(
                stringResource(R.string.store_check_enabled_sources, sources.joinToString(separator)),
                style = MiuixTheme.textStyles.body2,
                color = scheme.onSurfaceContainer,
            )
            if (checking) {
                Text(stringResource(R.string.store_checking_empty_desc), style = MiuixTheme.textStyles.body2)
            } else if (state.lastCheckComplete == false) {
                if (state.failedStores.isEmpty()) {
                    Text(stringResource(R.string.store_check_retry_hint), style = MiuixTheme.textStyles.body2)
                }
                state.failedStores.forEach { (id, reason) ->
                    val name = StoreCatalog.descriptorOf(id)?.let { stringResource(it.nameRes) } ?: id
                    val message = when (reason) {
                        "E-TIME" -> stringResource(R.string.store_sources_timed_out, name)
                        "E-NET" -> stringResource(R.string.store_sources_unreachable, name)
                        "E-DATA" -> stringResource(R.string.store_sources_unreadable, name)
                        else -> {
                            val message = stringResource(R.string.store_failed_sources, name)
                            if (reason?.startsWith("HTTP ") == true || reason?.startsWith("API ") == true) {
                                Feedback.withErrorCode(message, reason)
                            } else message
                        }
                    }
                    Text(message, style = MiuixTheme.textStyles.body2, color = scheme.onSurfaceContainerVariant)
                }
            }
            if (state.downloadedCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(io.candy.tick.ui.common.sheetDividerColor()),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.downloadedCacheBytes > 0L) {
                        Text(
                            text = stringResource(
                                R.string.store_cached_apks_summary,
                                Formatter.formatShortFileSize(context, state.downloadedCacheBytes),
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurfaceContainerVariant,
                        )
                    }
                    DeleteDownloadedApkButton(
                        bytes = state.downloadedCacheBytes,
                        label = stringResource(R.string.store_clear_cached_apks),
                        onClick = onClearDownloaded,
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreAppCard(
    row: StoreUpdateRowItem,
    onCardClick: () -> Unit,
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
    PressableCard(
        onClick = onCardClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .then(if (motion) Modifier.animateContentSize(tween(Motion.PHASE, easing = Motion.Decelerate)) else Modifier)
                .padding(14.dp),
        ) {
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
                    val task = row.recommendedTask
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
                                stringResource(R.string.store_skipped_through_code, row.skippedThrough)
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
                when (val task = row.recommendedTask) {
                    is StoreTaskState.Downloading -> SecondaryButton(
                        text = stringResource(R.string.cancel),
                        onClick = onCancel,
                    )
                    is StoreTaskState.Verifying -> Text(
                        text = stringResource(R.string.store_verifying),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                    )
                    is StoreTaskState.Installing -> Text(
                        text = stringResource(R.string.store_installing),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.primaryVariant,
                    )
                    is StoreTaskState.ReadyToInstall -> PrimaryButton(
                        text = stringResource(R.string.store_install_now),
                        onClick = { onInstallReady(task) },
                    )
                    is StoreTaskState.Failed -> {
                        val canSwitchSource = task.reason == StoreDownloadFailure.SIGNATURE_MISMATCH && row.best != null
                        SecondaryButton(
                            text = when {
                                task.reason == StoreDownloadFailure.STORE_RESTRICTED -> stringResource(R.string.store_open_in_store)
                                canSwitchSource -> stringResource(R.string.store_switch_source)
                                task.reason == StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_dismiss_error)
                                else -> stringResource(R.string.retry)
                            },
                            onClick = when {
                                task.reason == StoreDownloadFailure.STORE_RESTRICTED -> ({ onOpenInMarket(task.storeId) })
                                task.reason == StoreDownloadFailure.SIGNATURE_MISMATCH && !canSwitchSource -> onDismissError
                                canSwitchSource || task.reason == StoreDownloadFailure.METERED_CONFIRMATION -> onCardClick
                                else -> onRetry
                            },
                        )
                    }
                    null -> when {
                        row.isSkipped -> SecondaryButton(
                            text = stringResource(R.string.store_unskip),
                            onClick = onUnskip,
                        )
                        row.best != null -> SecondaryButton(
                            text = stringResource(if (row.hasPendingCandidate) R.string.store_action_recheck_single else R.string.store_action_update),
                            onClick = onCardClick,
                        )
                        else -> Unit
                    }
                }
            }

            when (val task = row.recommendedTask) {
                is StoreTaskState.Downloading -> if (task.resolving) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.store_resolving_download),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(progress = task.fraction, modifier = Modifier.fillMaxWidth())
                    if (task.totalBytes > 0L) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${Formatter.formatShortFileSize(context, task.bytesRead)} / ${Formatter.formatShortFileSize(context, task.totalBytes)}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurfaceContainerVariant,
                        )
                    }
                }
                is StoreTaskState.ReadyToInstall -> if (task.is32BitWarning) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.store_32bit_warning),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.error,
                    )
                }
                is StoreTaskState.Failed -> {
                    Spacer(Modifier.height(8.dp))
                    val storeName = StoreCatalog.descriptorOf(task.storeId)?.let { stringResource(it.nameRes) } ?: task.storeId
                    val baseMsg = when (task.reason) {
                        StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_err_signature_mismatch, storeName)
                        StoreDownloadFailure.STORE_RESTRICTED -> stringResource(R.string.store_err_download_restricted, storeName)
                        StoreDownloadFailure.VERIFY_HASH -> stringResource(R.string.store_err_verify_hash)
                        StoreDownloadFailure.VERIFY_ARCHIVE -> stringResource(R.string.store_err_verify_archive)
                        StoreDownloadFailure.INSTALL_FAILED -> stringResource(R.string.store_err_install_failed)
                        StoreDownloadFailure.BUNDLE_INSTALLER_REQUIRED -> stringResource(R.string.bundle_installer_required)
                        StoreDownloadFailure.METERED_CONFIRMATION -> stringResource(R.string.store_confirm_final_size)
                        StoreDownloadFailure.NETWORK -> stringResource(if (task.error == io.candy.tick.data.SourceError.StorageFull) R.string.err_storage_full else R.string.store_err_download_failed)
                    }
                    val msg = Feedback.withErrorCode(baseMsg, task.errorCode ?: task.error?.errorCode)
                    Text(
                        text = msg,
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.error,
                    )
                }
                else -> Unit
            }
        }
    }
}
