package io.candy.tick.ui.store

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import io.candy.tick.ui.common.rememberAppIcon
import io.candy.tick.ui.common.PickerSearchField
import io.candy.tick.data.store.StoreCheckSummary
import io.candy.tick.data.store.SingleStoreCheckResult
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreCheckProgress
import io.candy.tick.data.store.StoreDownloadFailure
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.ui.common.CandyPullToRefresh
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.CenteredScrollToTopBar
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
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

    val scheme = MiuixTheme.colorScheme
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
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
        containerColor = Color.Transparent,
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .topBarProgressiveBlur(pageBackdrop, active = scrolled),
            ) {
                CenteredScrollToTopBar(
                    title = stringResource(R.string.store_updates_title),
                    onBack = onBack,
                    onTitleClick = { scope.launch { listState.scrollToTop(motionEnabled) } },
                    endActionWidth = if (state.enabledStores.isEmpty()) 48.dp else 96.dp,
                    endAction = {
                        Row {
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
            CandyPullToRefresh(
                requestState = vm.pullRefreshing,
                refreshing = { it },
                onRefresh = { if (!checking) vm.onPullRefresh(showCheckDone) },
                pullToRefreshState = pullState,
                topAppBarScrollBehavior = null,
                topOffset = topPad,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = padding.calculateBottomPadding())
                    .then(if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier),
            ) {
                val listTopPad = topPad + 4.dp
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
                            labels = listOf(
                                chipLabel(R.string.store_tab_updatable_name, state.availableCount),
                                chipLabel(R.string.store_tab_all_name, state.allInstalled.size),
                                chipLabel(R.string.store_tab_skipped_name, state.skipped.size),
                            ),
                            onSelect = { activeTab = it },
                        )
                    }

                    item(key = "check_summary") {
                        val progress by vm.checkProgress.collectAsStateWithLifecycle()
                        StoreCheckSummaryCard(state, checking, progress, onDetails = { showCheckDetails = true })
                    }

                    if (activeTab == StoreFilterTab.ALL_INSTALLED && (state.allInstalled.isNotEmpty() || query.isNotEmpty())) {
                        item(key = "installed_search") {
                            PickerSearchField(
                                query = query,
                                label = stringResource(R.string.picker_search_app),
                                modifier = Modifier.heightIn(min = 48.dp),
                                compact = true,
                            ) { query = it }
                        }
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
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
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
                                onInstallReady = { expected -> vm.installReady(row.local.packageName, expected) },
                                onCancel = { vm.cancelDownload(row.local.packageName) },
                                onDismissError = { vm.clearFailure(row.local.packageName) },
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
    val title = when {
        available > 0 -> stringResource(R.string.store_available_count, available)
        pending > 0 -> pluralStringResource(R.plurals.store_pending_candidate_count, pending, pending)
        state.lastCheckComplete == false -> stringResource(R.string.store_check_incomplete)
        state.lastCheckComplete == null -> stringResource(R.string.store_not_checked_yet)
        else -> stringResource(R.string.store_check_complete)
    }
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
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        title,
                        style = MiuixTheme.textStyles.body2,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_info),
                    contentDescription = stringResource(R.string.store_check_details),
                    tint = scheme.onSurfaceContainerVariant,
                )
            }
            if (checking && displayedProgress != null && displayedProgress.total > 0) {
                val motion = rememberMotionEnabled()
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
    onDismiss: () -> Unit,
) {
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
        }
    }
}

@Composable
private fun chipLabel(nameRes: Int, count: Int): String {
    val name = stringResource(nameRes)
    return if (count > 0) "$name $count" else name
}

@Composable
private fun StoreAppCard(
    row: StoreUpdateRowItem,
    onCardClick: () -> Unit,
    onInstallReady: (StoreTaskState.ReadyToInstall) -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit,
    onUnskip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scheme = MiuixTheme.colorScheme
    val pkg = row.local.packageName
    val icon = rememberAppIcon(pkg)
    PressableCard(
        onClick = onCardClick,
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
                                canSwitchSource -> stringResource(R.string.store_switch_source)
                                task.reason == StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_dismiss_error)
                                else -> stringResource(R.string.retry)
                            },
                            onClick = if (task.reason == StoreDownloadFailure.SIGNATURE_MISMATCH && !canSwitchSource) {
                                onDismissError
                            } else {
                                onCardClick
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
                is StoreTaskState.Downloading -> {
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
                    val msg = when (task.reason) {
                        StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_err_signature_mismatch, storeName)
                        StoreDownloadFailure.VERIFY_HASH -> stringResource(R.string.store_err_verify_hash)
                        StoreDownloadFailure.VERIFY_ARCHIVE -> stringResource(R.string.store_err_verify_archive)
                        StoreDownloadFailure.INSTALL_FAILED -> stringResource(R.string.store_err_install_failed)
                        StoreDownloadFailure.METERED_CONFIRMATION -> stringResource(R.string.store_confirm_final_size)
                        StoreDownloadFailure.NETWORK -> stringResource(if (task.error == io.candy.tick.data.SourceError.StorageFull) R.string.err_storage_full else R.string.store_err_download_failed)
                    }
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
