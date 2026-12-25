package io.candy.tick.ui.store

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.R
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.InstalledAppCache
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.ManualBatchState
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadHost
import io.candy.tick.data.store.StoreSystemAppPolicy
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.CandyExpandableVisibility
import io.candy.tick.ui.common.CompactTextAction
import io.candy.tick.ui.common.TextActionInset
import io.candy.tick.ui.common.compactTouchHeight
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SheetCard
import io.candy.tick.ui.common.rememberAppIcon
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.isGlassSheetSurface
import io.candy.tick.ui.common.sheetCardBorderColor
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.settings.CandyDropdownRow
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.util.CountFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class CoverageFilter { ALL, NEWER, SAME, OLDER, NOT_FOUND, FAILED }

@androidx.compose.runtime.Immutable
private data class CoverageRow(
    val app: LocalInstalledApp,
    val release: StoreReleaseInfo?,
    val category: CoverageFilter,
) {
    val selectable: Boolean get() = release != null && (category == CoverageFilter.NEWER || category == CoverageFilter.SAME)
}

@androidx.compose.runtime.Immutable
private data class CoverageSessionState(
    val storeId: String,
    val running: Boolean = false,
    val rows: List<CoverageRow> = emptyList(),
    val nextPackage: String? = null,
    val confirmedVersions: Map<String, Long> = emptyMap(),
)

private val EMPTY_BATCH_FLOW: StateFlow<ManualBatchState> = MutableStateFlow(ManualBatchState())

@Composable
internal fun StoreCoverageSheet(
    show: Boolean,
    enabledStores: List<String>,
    includeSystemApps: Boolean,
    excludedPackages: Set<String>,
    installedCache: InstalledAppCache,
    downloadHostProvider: () -> StoreDownloadHost,
    shouldPromptMetered: (Long?) -> Boolean = { false },
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val scope = rememberCoroutineScope()
    var hostRef by remember { mutableStateOf<StoreDownloadHost?>(null) }
    if (show && hostRef == null) {
        hostRef = downloadHostProvider()
    }
    val downloadHost = hostRef
    val oemStoreId = remember { StoreSystemAppPolicy.deviceOemStoreId() }
    val defaultStoreId = remember(enabledStores, oemStoreId) {
        oemStoreId?.takeIf { it in enabledStores } ?: enabledStores.firstOrNull().orEmpty()
    }
    var selectedStoreId by remember(enabledStores) { mutableStateOf(defaultStoreId) }
    var filter by remember(selectedStoreId) { mutableStateOf(CoverageFilter.ALL) }
    var session by remember(selectedStoreId) { mutableStateOf(CoverageSessionState(selectedStoreId)) }
    var selectedPackages by remember(selectedStoreId) { mutableStateOf<Set<String>>(emptySet()) }
    var askMeteredConfirm by remember(selectedStoreId) { mutableStateOf(false) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var scanGen by remember { mutableStateOf(0L) }
    val batchStateFlow = downloadHost?.manualBatchState ?: EMPTY_BATCH_FLOW
    val batchSummaryFlow = remember(batchStateFlow) {
        batchStateFlow.map { Triple(it.running, it.results, it.total) }.distinctUntilChanged()
    }
    val batchSummary by batchSummaryFlow.collectAsStateWithLifecycle(initialValue = Triple(false, emptyMap(), 0))
    val batchRunning = batchSummary.first
    val batchResults = batchSummary.second
    val batchTotal = batchSummary.third

    androidx.compose.runtime.LaunchedEffect(batchRunning, batchResults) {
        if (!batchRunning && batchResults.isNotEmpty()) {
            val resolved = batchResults.filterValues { it == "done" || it == "skipped_same" }.keys
            if (resolved.isNotEmpty()) {
                selectedPackages = selectedPackages - resolved
            }
        }
    }

    fun cancelScan() {
        scanGen++
        scanJob?.cancel()
        scanJob = null
        if (session.running) session = session.copy(running = false)
    }

    fun startScan(resume: Boolean) {
        val host = downloadHost ?: return
        if (selectedStoreId.isBlank() || session.running || batchRunning) return
        val targetStore = selectedStoreId
        val startPkg = if (resume) session.nextPackage else null
        val prevConfirmed = if (resume) session.confirmedVersions else emptyMap()
        val prevUpdates = if (resume) {
            session.rows.mapNotNull { r -> r.release?.let { r.app.packageName to it } }.toMap()
        } else emptyMap()
        if (!resume) {
            selectedPackages = emptySet()
            askMeteredConfirm = false
            host.clearManualBatchResults()
        }
        val myGen = ++scanGen
        session = session.copy(
            storeId = targetStore,
            running = true,
            rows = if (resume) session.rows else emptyList(),
        )
        scanJob = scope.launch {
            try {
                val scan = installedCache.refresh(includeSystemApps)
                val eligible = scan.apps.filter {
                    it.packageName !in excludedPackages &&
                        (includeSystemApps || !it.isSystemApp) &&
                        StoreSystemAppPolicy.isStoreEligibleForApp(it, targetStore, oemStoreId)
                }
                val result = host.scanStoreCoverage(
                    storeId = targetStore,
                    apps = eligible,
                    startPackage = startPkg,
                    confirmedVersions = prevConfirmed,
                )
                if (scanGen != myGen) return@launch
                val mergedUpdates = prevUpdates + result.updates
                val rows = eligible.map { local ->
                    val rel = mergedUpdates[local.packageName]
                    val cat = when {
                        rel != null && rel.versionCode > local.versionCode -> CoverageFilter.NEWER
                        rel != null && rel.versionCode == local.versionCode -> CoverageFilter.SAME
                        rel != null -> CoverageFilter.OLDER
                        local.packageName in result.unconfirmed -> CoverageFilter.FAILED
                        else -> CoverageFilter.NOT_FOUND
                    }
                    CoverageRow(local, rel, cat)
                }.sortedWith(
                    compareBy<CoverageRow> {
                        when (it.category) {
                            CoverageFilter.NEWER -> 0
                            CoverageFilter.SAME -> 1
                            CoverageFilter.OLDER -> 2
                            CoverageFilter.FAILED -> 3
                            CoverageFilter.NOT_FOUND -> 4
                            CoverageFilter.ALL -> 5
                        }
                    }.thenBy { it.app.displayName.lowercase() },
                )
                val mergedConfirmed = prevConfirmed + eligible
                    .filterNot { it.packageName in result.unconfirmed }
                    .associate { it.packageName to it.versionCode }
                session = CoverageSessionState(
                    storeId = targetStore,
                    running = false,
                    rows = rows,
                    nextPackage = result.nextPackage,
                    confirmedVersions = mergedConfirmed,
                )
            } catch (_: CancellationException) {
                if (scanGen == myGen) session = session.copy(running = false)
            } catch (_: Exception) {
                if (scanGen == myGen) session = session.copy(running = false)
            } finally {
                if (scanGen == myGen) scanJob = null
            }
        }
    }

    val storeName = StoreCatalog.descriptorOf(selectedStoreId)?.let { stringResource(it.nameRes) } ?: selectedStoreId

    CandyDialog(
        show = show && enabledStores.isNotEmpty(),
        title = stringResource(R.string.store_coverage_title),
        summary = stringResource(R.string.store_coverage_hint),
        onDismissRequest = {
            cancelScan()
            if (batchRunning) downloadHost?.cancelManualBatch()
            downloadHost?.clearManualBatchResults()
            askMeteredConfirm = false
            onDismiss()
        },
    ) {
        val windowHeight = LocalWindowInfo.current.containerDpSize.height
        val newerCount = remember(session.rows) { session.rows.count { it.category == CoverageFilter.NEWER } }
        val sameCount = remember(session.rows) { session.rows.count { it.category == CoverageFilter.SAME } }
        val olderCount = remember(session.rows) { session.rows.count { it.category == CoverageFilter.OLDER } }
        val notFoundCount = remember(session.rows) { session.rows.count { it.category == CoverageFilter.NOT_FOUND } }
        val failedCount = remember(session.rows) { session.rows.count { it.category == CoverageFilter.FAILED } }
        val filteredRows = remember(session.rows, filter) {
            if (filter == CoverageFilter.ALL) session.rows else session.rows.filter { it.category == filter }
        }
        val selectableInFilter = remember(filteredRows) { filteredRows.filter { it.selectable } }
        val allInFilterSelected = selectableInFilter.isNotEmpty() && selectableInFilter.all { it.app.packageName in selectedPackages }
        val selectedTargets = remember(session.rows, selectedPackages) {
            session.rows.mapNotNull { r ->
                if (r.selectable && r.app.packageName in selectedPackages && r.release != null) {
                    r.app to r.release
                } else null
            }
        }
        val selectedBytes: Long? = remember(selectedTargets) {
            if (selectedTargets.isEmpty()) 0L
            else if (selectedTargets.any { (_, rel) -> rel.sizeBytes <= 0L }) null
            else selectedTargets.sumOf { (_, rel) -> rel.sizeBytes }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = windowHeight * 0.76f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 商店选择独立收进 SheetCard + CandyDropdownRow
            SheetCard {
                if (enabledStores.size > 1) {
                    val storeLabels = enabledStores.map { sid ->
                        DropdownItem(text = StoreCatalog.descriptorOf(sid)?.let { stringResource(it.nameRes) } ?: sid)
                    }
                    CandyDropdownRow(
                        title = stringResource(R.string.store_coverage_store_label),
                        items = storeLabels,
                        selectedIndex = enabledStores.indexOf(selectedStoreId).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            val picked = enabledStores.getOrNull(idx) ?: return@CandyDropdownRow
                            if (picked != selectedStoreId && !batchRunning) {
                                cancelScan()
                                downloadHost?.clearManualBatchResults()
                                selectedPackages = emptySet()
                                askMeteredConfirm = false
                                selectedStoreId = picked
                            }
                        },
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.store_coverage_store_label),
                            style = MiuixTheme.textStyles.body2,
                            color = scheme.onSurfaceContainerVariant,
                        )
                        Text(
                            text = storeName,
                            style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                            color = scheme.onSurfaceContainer,
                        )
                    }
                }
            }

            // 结果状态筛选胶囊条（48dp 热区 + 溢出双侧羽化）
            if (session.rows.isNotEmpty()) {
                val filterScroll = rememberScrollState()
                val showFadeLeft by remember {
                    androidx.compose.runtime.derivedStateOf {
                        filterScroll.canScrollBackward && filterScroll.maxValue != Int.MAX_VALUE
                    }
                }
                val showFadeRight by remember {
                    androidx.compose.runtime.derivedStateOf {
                        filterScroll.canScrollForward && filterScroll.maxValue != Int.MAX_VALUE
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val fadePx = 20.dp.toPx()
                            if (showFadeLeft) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0f to Color.Transparent,
                                        1f to Color.Black,
                                        startX = 0f,
                                        endX = fadePx,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            if (showFadeRight) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0f to Color.Black,
                                        1f to Color.Transparent,
                                        startX = size.width - fadePx,
                                        endX = size.width,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        .horizontalScroll(filterScroll),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CoverageFilterChip(
                        text = stringResource(R.string.store_coverage_filter_all, session.rows.size),
                        selected = filter == CoverageFilter.ALL,
                        onClick = { filter = CoverageFilter.ALL },
                    )
                    CoverageFilterChip(
                        text = stringResource(R.string.store_coverage_filter_newer, newerCount),
                        selected = filter == CoverageFilter.NEWER,
                        onClick = { filter = CoverageFilter.NEWER },
                    )
                    CoverageFilterChip(
                        text = stringResource(R.string.store_coverage_filter_same, sameCount),
                        selected = filter == CoverageFilter.SAME,
                        onClick = { filter = CoverageFilter.SAME },
                    )
                    CoverageFilterChip(
                        text = stringResource(R.string.store_coverage_filter_older, olderCount),
                        selected = filter == CoverageFilter.OLDER,
                        onClick = { filter = CoverageFilter.OLDER },
                    )
                    CoverageFilterChip(
                        text = stringResource(R.string.store_coverage_filter_not_found, notFoundCount),
                        selected = filter == CoverageFilter.NOT_FOUND,
                        onClick = { filter = CoverageFilter.NOT_FOUND },
                    )
                    if (failedCount > 0) {
                        CoverageFilterChip(
                            text = stringResource(R.string.store_coverage_filter_failed, failedCount),
                            selected = filter == CoverageFilter.FAILED,
                            onClick = { filter = CoverageFilter.FAILED },
                        )
                    }
                }
            }

            // 轻量勾选工具行：锁定行高，切到无可选筛选时右侧动作平滑淡出而非整行硬消失顶跳下方卡片
            if (session.rows.isNotEmpty() && !batchRunning && !session.running) {
                val showSelectAll = selectableInFilter.isNotEmpty()
                val actionAlpha by animateFloatAsState(
                    targetValue = if (showSelectAll) 1f else 0f,
                    animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
                    label = "coverageSelectAllAlpha",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 26.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.store_coverage_selected_count, selectedTargets.size),
                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceContainerVariant,
                    )
                    CompactTextAction(
                        onClick = {
                            val keys = selectableInFilter.map { it.app.packageName }.toSet()
                            selectedPackages = if (allInFilterSelected) selectedPackages - keys else selectedPackages + keys
                            askMeteredConfirm = false
                        },
                        enabled = showSelectAll,
                        alignment = Alignment.CenterEnd,
                        modifier = Modifier
                            .compactTouchHeight(26.dp)
                            .offset(x = TextActionInset)
                            .graphicsLayer { alpha = actionAlpha },
                    ) {
                        Text(
                            text = stringResource(
                                if (allInFilterSelected) R.string.store_coverage_deselect_all else R.string.store_coverage_select_all,
                            ),
                            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                            color = scheme.primaryVariant,
                        )
                    }
                }
            }

            // 批量下载安装进度条（局部订阅高频进度，隔离外层与列表重组）
            CandyExpandableVisibility(
                visible = batchRunning || (batchTotal > 0 && batchResults.isNotEmpty()),
                motionEnabled = motion,
                label = "coverageBatchStatus",
            ) {
                CoverageBatchProgressBar(batchStateFlow = batchStateFlow)
            }

            // 外层 SheetCard 底板静止且锁定视口高度，切筛选标签零高度跳动、零整卡闪烁
            val viewportHeight = (windowHeight * 0.40f).coerceAtLeast(180.dp)
            val contentPhase = when {
                session.running && session.rows.isEmpty() -> "loading"
                session.rows.isNotEmpty() -> "results"
                else -> "idle"
            }
            if (contentPhase != "idle") {
                SheetCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(viewportHeight),
                ) {
                    AnimatedContent(
                        targetState = contentPhase,
                        transitionSpec = {
                            if (!motion) EnterTransition.None togetherWith ExitTransition.None
                            else fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                                fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                        },
                        label = "coverageCardPhase",
                    ) { phase ->
                        when (phase) {
                            "loading" -> Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(viewportHeight)
                                    .padding(horizontal = 16.dp, vertical = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    InfiniteProgressIndicator(
                                        color = scheme.primaryVariant,
                                        size = 24.dp,
                                    )
                                    Text(
                                        text = stringResource(R.string.store_manual_querying, storeName),
                                        style = MiuixTheme.textStyles.body2,
                                        color = scheme.onSurfaceContainerVariant,
                                    )
                                }
                            }
                            else -> AnimatedContent(
                                targetState = filter,
                                transitionSpec = {
                                    if (!motion) EnterTransition.None togetherWith ExitTransition.None
                                    else fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                                        fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                                },
                                label = "coverageFilterList",
                            ) { targetFilter ->
                                val targetRows = remember(session.rows, targetFilter) {
                                    if (targetFilter == CoverageFilter.ALL) session.rows else session.rows.filter { it.category == targetFilter }
                                }
                                if (targetRows.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(viewportHeight)
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.store_coverage_empty_filter),
                                            style = MiuixTheme.textStyles.body2,
                                            color = scheme.onSurfaceContainerVariant,
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(viewportHeight),
                                    ) {
                                        itemsIndexed(
                                            targetRows,
                                            key = { _, r -> r.app.packageName },
                                            contentType = { _, _ -> "coverage_row" },
                                        ) { idx, row ->
                                            if (idx > 0) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(horizontal = 16.dp),
                                                    thickness = CandyStroke.Hairline,
                                                    color = sheetDividerColor(),
                                                )
                                            }
                                            val isChecked = row.app.packageName in selectedPackages
                                            val itemOutcome = batchResults[row.app.packageName]
                                            CoverageRowItem(
                                                row = row,
                                                semantic = semantic,
                                                checked = isChecked,
                                                batchOutcome = itemOutcome,
                                                enabled = row.selectable && !batchRunning && !session.running,
                                                onToggle = {
                                                    val pkg = row.app.packageName
                                                    selectedPackages = if (pkg in selectedPackages) selectedPackages - pkg else selectedPackages + pkg
                                                    askMeteredConfirm = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!session.running && !batchRunning && session.nextPackage != null) {
                Text(
                    text = stringResource(R.string.store_coverage_partial_hint),
                    style = MiuixTheme.textStyles.footnote1,
                    color = semantic.warning,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            CandyExpandableVisibility(
                visible = askMeteredConfirm && selectedTargets.isNotEmpty() && !batchRunning,
                motionEnabled = motion,
                label = "coverageMeteredConfirm",
            ) {
                Text(
                    text = if (selectedBytes != null && selectedBytes > 0L) {
                        stringResource(R.string.store_metered_confirm_all, CountFormat.formatBytes(selectedBytes))
                    } else {
                        stringResource(R.string.store_metered_confirm_unknown)
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = semantic.warning,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            when {
                batchRunning -> SecondaryButton(
                    text = stringResource(R.string.cancel),
                    onClick = { downloadHost?.cancelManualBatch() },
                    modifier = Modifier.fillMaxWidth(),
                )
                session.running -> SecondaryButton(
                    text = stringResource(R.string.cancel),
                    onClick = ::cancelScan,
                    modifier = Modifier.fillMaxWidth(),
                )
                selectedTargets.isNotEmpty() -> PrimaryButton(
                    text = if (askMeteredConfirm) {
                        stringResource(R.string.store_metered_continue)
                    } else {
                        stringResource(R.string.store_coverage_batch_install, selectedTargets.size)
                    },
                    leadingIcon = R.drawable.ic_download,
                    onClick = {
                        if (!askMeteredConfirm && shouldPromptMetered(selectedBytes)) {
                            askMeteredConfirm = true
                        } else {
                            val confirmed = askMeteredConfirm
                            askMeteredConfirm = false
                            downloadHost?.startManualBatch(selectedTargets, meteredConfirmed = confirmed)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                else -> {
                    val canResume = session.nextPackage != null
                    PrimaryButton(
                        text = stringResource(
                            if (canResume) R.string.store_coverage_resume else R.string.store_coverage_start,
                        ),
                        leadingIcon = R.drawable.ic_refresh,
                        onClick = { startScan(resume = canResume) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverageBatchProgressBar(
    batchStateFlow: StateFlow<ManualBatchState>,
) {
    val scheme = MiuixTheme.colorScheme
    val batchState by batchStateFlow.collectAsStateWithLifecycle()
    val doneCount = batchState.completed + batchState.skipped
    val itemFrac = when (batchState.currentPhase) {
        "downloading" -> (batchState.currentFraction ?: 0f).coerceIn(0f, 1f) * 0.85f
        "verifying" -> 0.90f
        "installing" -> 0.95f
        else -> 0f
    }
    val progressFrac = if (batchState.total > 0) {
        ((doneCount + itemFrac) / batchState.total).coerceIn(0f, 1f)
    } else 0f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (batchState.running) {
                    stringResource(
                        R.string.store_coverage_batch_running,
                        (doneCount + 1).coerceAtMost(batchState.total),
                        batchState.total,
                        batchState.currentAppName,
                    )
                } else {
                    stringResource(R.string.store_coverage_batch_done, batchState.completed, batchState.skipped)
                },
                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                color = if (batchState.running) scheme.onSurfaceContainer else scheme.onSurfaceContainerVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (batchState.running) {
                val pctText = when (batchState.currentPhase) {
                    "downloading" -> batchState.currentFraction?.let { "${(it * 100f).toInt().coerceIn(0, 100)}%" }
                    else -> null
                }
                if (pctText != null) {
                    Text(
                        text = pctText,
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onBackgroundVariant,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
        if (batchState.running) {
            LinearProgressIndicator(
                progress = progressFrac,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CoverageRowItem(
    row: CoverageRow,
    semantic: io.candy.tick.ui.theme.CandySemanticColors,
    checked: Boolean,
    batchOutcome: String?,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val icon = rememberAppIcon(row.app.packageName)
    val (tagText, tagColor) = when (batchOutcome) {
        "done" -> stringResource(R.string.store_coverage_tag_done) to semantic.success
        "skipped_same" -> stringResource(R.string.store_coverage_tag_same) to scheme.onSurfaceContainerVariant
        "skipped_cancel" -> stringResource(R.string.store_coverage_tag_cancelled) to semantic.warning
        "skipped_sig" -> stringResource(R.string.store_manual_tag_sig_mismatch) to semantic.error
        "skipped_err" -> stringResource(R.string.store_coverage_tag_skipped) to semantic.warning
        else -> when (row.category) {
            CoverageFilter.NEWER -> stringResource(R.string.store_manual_tag_newer) to semantic.info
            CoverageFilter.SAME -> stringResource(R.string.store_current_version_label) to scheme.onSurfaceContainerVariant
            CoverageFilter.OLDER -> stringResource(R.string.store_manual_tag_older) to semantic.warning
            CoverageFilter.FAILED -> stringResource(R.string.store_coverage_tag_failed) to semantic.error
            CoverageFilter.NOT_FOUND -> stringResource(R.string.store_coverage_tag_not_found) to scheme.onBackgroundVariant
            CoverageFilter.ALL -> "" to scheme.onSurfaceContainerVariant
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (row.selectable) Modifier.clickable(enabled = enabled, role = Role.Checkbox, onClick = onToggle) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StoreAppIconSlot(
            icon = icon,
            size = 36.dp,
            corner = CandyRadius.Inner,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = row.app.displayName,
                    style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = tagText,
                    style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                    color = tagColor,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                text = row.app.packageName,
                style = MonoTokenStyle,
                color = scheme.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val rel = row.release
            if (rel != null) {
                val sizeSuffix = if (rel.sizeBytes > 0L) {
                    " · ${CountFormat.formatBytes(rel.sizeBytes).replace(' ', '\u00A0')}"
                } else ""
                Text(
                    text = "${row.app.versionName} (${row.app.versionCode}) → ${rel.versionName} (${rel.versionCode})$sizeSuffix",
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (row.selectable) {
            Box(
                modifier = Modifier.size(22.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                        contentDescription = null,
                        tint = scheme.primaryVariant,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .border(1.5.dp, scheme.outline, CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverageFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val dur = if (motion) Motion.MICRO else 0
    val isGlassSheet = isGlassSheetSurface()
    val isDark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val unselectedBg = when {
        isGlassSheet -> sheetCardColor()
        isDark -> scheme.onSurface.copy(alpha = 0.08f).compositeOver(scheme.surfaceContainerHighest)
        else -> scheme.secondary
    }
    val unselectedBorder = when {
        isGlassSheet -> sheetCardBorderColor()
        isDark -> scheme.onSurface.copy(alpha = 0.14f)
        else -> scheme.outline
    }
    val bg by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else unselectedBg,
        animationSpec = if (motion) tween(dur) else snap(),
        label = "covFilterChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceContainer,
        animationSpec = if (motion) tween(dur) else snap(),
        label = "covFilterChipFg",
    )
    val borderColor: Color = if (selected) scheme.primaryVariant.copy(alpha = 0.30f) else unselectedBorder
    val pressSrc = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .compactTouchHeight(32.dp)
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = pressSrc,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(bg, CircleShape)
                .border(CandyStroke.Hairline, borderColor, CircleShape)
                .indication(pressSrc, LocalIndication.current)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = fg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
