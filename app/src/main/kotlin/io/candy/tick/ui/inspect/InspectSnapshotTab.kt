package io.candy.tick.ui.inspect

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.animation.togetherWith
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.SnapshotDiffItem
import io.candy.tick.inspect.engine.formatBytes
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.pressable
import top.yukonga.miuix.kmp.utils.scrollEndHaptic


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SnapshotTabContent(
    state: SnapshotUiState,
    captureProgressFlow: kotlinx.coroutines.flow.StateFlow<Pair<Int, Int>?>,
    visibleDiffs: List<SnapshotDiffItem>,
    diffs: List<SnapshotDiffItem>,
    searchQuery: String,
    searchOpen: Boolean,
    prefs: InspectPrefs,
    listState: LazyListState,
    motionEnabled: Boolean,
    topPadding: Dp,
    bottomPadding: Dp,
    onClearSearch: () -> Unit,
    onTakeInitialSnapshot: () -> Unit,
    onOpenHistory: () -> Unit,
    onDiffClick: (SnapshotDiffItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val palette = rememberInspectDiffPalette()
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val isSearching = searchQuery.isNotBlank()
    val initialLoadPhase = io.candy.tick.ui.common.rememberPassiveLoadingPhase(
        loading = !state.hasLoadedOnce && state.snapshots.isEmpty() && !state.capturing,
    )
    val surfacePhase = when {
        state.snapshots.isEmpty() && state.capturing -> 0
        initialLoadPhase == io.candy.tick.ui.common.PassiveLoadPhase.GRACE -> 1
        initialLoadPhase == io.candy.tick.ui.common.PassiveLoadPhase.LOADING -> 2
        state.snapshots.isEmpty() -> 3
        else -> 4
    }
    androidx.compose.animation.AnimatedContent(
        targetState = surfacePhase,
        transitionSpec = {
            if (motionEnabled) {
                fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                    fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
            } else {
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "snapshotSurfacePhase",
    ) { phase ->
        when (phase) {
            0 -> {
                val progress by captureProgressFlow.collectAsStateWithLifecycle()
                SnapshotCapturingView(
                    progress = progress,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topPadding, bottom = bottomPadding),
                )
            }
            1 -> Box(Modifier.fillMaxSize())
            2 -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding, bottom = bottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                LoadingDots(size = 18.dp)
            }
            3 -> StatusPage(
                icon = ImageVector.vectorResource(R.drawable.ic_save),
                title = stringResource(R.string.inspect_snap_empty_title),
                subtitle = stringResource(R.string.inspect_snap_empty_summary),
                actionLabel = stringResource(R.string.inspect_snap_take_initial),
                actionIcon = R.drawable.ic_save,
                onAction = onTakeInitialSnapshot,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding, bottom = bottomPadding),
            )
            else -> {
                val activeMeta = state.snapshots.firstOrNull { it.timestamp == state.activeTimestamp }
                    ?: state.snapshots.firstOrNull()
                    ?: return@AnimatedContent
            LazyColumn(
                state = listState,
                overscrollEffect = null,
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical(isEnabled = { motionEnabled })
                    .scrollEndHaptic()
                    .candyScrollBar(
                        state = listState,
                        trackPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
                    )
                    .topEdgeFeather(
                        progress = { topFeatherProgress(listState) },
                        topOffset = topPadding,
                    ),
                contentPadding = PaddingValues(
                    start = CandySpacing.ScreenHorizontal,
                    end = CandySpacing.ScreenHorizontal,
                    top = topPadding + if (searchOpen) 8.dp else 0.dp,
                    bottom = bottomPadding + 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
            ) {
                    // 2A: Stacked Snapshot Dashboard Card (baseline timestamp + baseline/current count on top, dual-coded 4-state legend below)
                    item(key = "snapshot_dashboard", contentType = "snapshot_dashboard") {
                        CandyCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val tsInteraction = remember { MutableInteractionSource() }
                                    // 外层 Box(weight(1f)) 仅约束最大宽度，内层可点 Column 按内容自适应宽度：
                                    // 确保按压反馈紧贴「基准快照 / 时间戳 + ⌄」四周 8dp 完全对称，绝不向右侧空白拖尾
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .offset(x = (-8).dp)
                                                .heightIn(min = 48.dp)
                                                .then(if (motionEnabled) Modifier.pressable(tsInteraction, SinkFeedback()) else Modifier)
                                                .squircleClip(CandyRadius.Compact)
                                                .clickable(
                                                    interactionSource = tsInteraction,
                                                    indication = LocalIndication.current,
                                                    role = Role.Button,
                                                    onClick = onOpenHistory,
                                                )
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.inspect_snap_baseline_label),
                                                style = MiuixTheme.textStyles.footnote2,
                                                color = scheme.onSurfaceContainerVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text(
                                                    text = fmt.format(Date(activeMeta.timestamp)),
                                                    style = MiuixTheme.textStyles.body2.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = scheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                Icon(
                                                    imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                                                    contentDescription = null,
                                                    tint = scheme.onSurfaceContainerVariant,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                    }
                                    val visibleCount = visibleDiffs.size
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.inspect_snap_changes_label),
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = scheme.onSurfaceContainerVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Text(
                                            text = pluralStringResource(
                                                R.plurals.inspect_snap_change_count,
                                                visibleCount,
                                                visibleCount,
                                            ),
                                            style = MiuixTheme.textStyles.body2.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = if (visibleCount > 0) scheme.primaryVariant else scheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }

                                val hiddenCount = (state.diffs.size - visibleDiffs.size).coerceAtLeast(0)
                                val newCount = remember(visibleDiffs) { visibleDiffs.count { it.isNewInstalled } }
                                val removedCount = remember(visibleDiffs) { visibleDiffs.count { it.isDeleted } }
                                val updatedCount = (visibleDiffs.size - newCount - removedCount).coerceAtLeast(0)
                                val breakdownParts = buildList {
                                    if (newCount > 0) add(stringResource(R.string.inspect_snap_breakdown_new, newCount))
                                    if (updatedCount > 0) add(stringResource(R.string.inspect_snap_breakdown_updated, updatedCount))
                                    if (removedCount > 0) add(stringResource(R.string.inspect_snap_breakdown_removed, removedCount))
                                    if (hiddenCount > 0) add(stringResource(R.string.inspect_snap_breakdown_hidden, hiddenCount))
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (breakdownParts.isNotEmpty()) {
                                        Arrangement.SpaceBetween
                                    } else {
                                        Arrangement.Start
                                    },
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (breakdownParts.isNotEmpty()) {
                                        Text(
                                            text = breakdownParts.joinToString(" · "),
                                            style = MiuixTheme.textStyles.footnote2.copy(
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = scheme.onSurfaceContainerVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(end = 10.dp),
                                        )
                                    }
                                    Text(
                                        text = stringResource(
                                            R.string.inspect_snap_pool_summary,
                                            activeMeta.appCount,
                                            state.currentAppCount,
                                        ),
                                        style = MiuixTheme.textStyles.footnote2.copy(
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = scheme.onBackgroundVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }

                                SectionDivider()

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LegendRow(stringResource(R.string.inspect_diff_add), "+", palette.add, palette.onBadge)
                                    LegendRow(stringResource(R.string.inspect_diff_remove), "−", palette.remove, palette.onBadge)
                                    LegendRow(stringResource(R.string.inspect_diff_change), "~", palette.change, palette.onBadge)
                                    LegendRow(stringResource(R.string.inspect_diff_move), "⇄", palette.move, palette.onBadge)
                                }
                            }
                        }
                    }

                    val listStatusSlot = when {
                        state.capturing -> 0
                        initialLoadPhase == io.candy.tick.ui.common.PassiveLoadPhase.LOADING -> 1
                        diffs.isEmpty() && isSearching -> 2
                        diffs.isEmpty() -> 3
                        else -> -1
                    }
                    if (listStatusSlot >= 0) {
                        item(key = "snap_status_slot", contentType = "snap_status_slot") {
                            androidx.compose.animation.AnimatedContent(
                                targetState = listStatusSlot,
                                transitionSpec = {
                                    if (motionEnabled) {
                                        fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                                            fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                                    } else {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillParentMaxHeight(0.58f),
                                label = "snapshotListStatusSlot",
                            ) { slot ->
                                when (slot) {
                                    0 -> {
                                        val progress by captureProgressFlow.collectAsStateWithLifecycle()
                                        SnapshotCapturingView(
                                            progress = progress,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    1 -> Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LoadingDots()
                                    }
                                    2 -> StatusPage(
                                        icon = ImageVector.vectorResource(R.drawable.ic_search),
                                        title = stringResource(R.string.inspect_search_empty_title),
                                        subtitle = stringResource(R.string.inspect_search_empty_summary),
                                        actionLabel = stringResource(R.string.inspect_search_clear_action),
                                        onAction = onClearSearch,
                                        compact = true,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    else -> StatusPage(
                                        icon = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                        title = stringResource(R.string.inspect_snap_no_changes),
                                        compact = true,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    } else {
                        items(diffs, key = { it.packageName }, contentType = { "snapshot_diff_row" }) { diff ->
                            SnapshotDiffRowCard(
                                diff = diff,
                                prefs = prefs,
                                onClick = { onDiffClick(diff) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                                    placementSpec = if (motionEnabled && !isSearching) Motion.reorderSpringSpec() else null,
                                    fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                                ),
                            )
                        }
                    }
            }
        }
        }
    }
}

@Composable
internal fun LegendRow(label: String, symbol: String, color: Color, onBadge: Color) {
    val scheme = MiuixTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DiffSymbolBadge(
            symbol = symbol,
            color = color,
            onBadge = onBadge,
            size = 18.dp,
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = scheme.onSurfaceContainerVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun SnapshotDiffRowCard(
    diff: SnapshotDiffItem,
    prefs: InspectPrefs,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PressableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        SnapshotDiffCardBody(
            diff = diff,
            prefs = prefs,
            iconContent = {
                PackageIconView(
                    packageName = diff.packageName,
                    size = 48.dp,
                    corner = 12.dp,
                )
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SnapshotDiffCardBody(
    diff: SnapshotDiffItem,
    prefs: InspectPrefs,
    iconContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val palette = rememberInspectDiffPalette()
    val isNewOrDeleted = diff.isNewInstalled || diff.isDeleted
    val isLabelChanged = !isNewOrDeleted &&
        diff.oldLabel != null && diff.newLabel != null && diff.oldLabel != diff.newLabel
    val isVersionChanged = !isNewOrDeleted &&
        (diff.oldVersionCode != diff.newVersionCode || diff.oldVersionName != diff.newVersionName)
    val isSizeChanged = !isNewOrDeleted &&
        diff.oldPackageSize != null && diff.newPackageSize != null &&
        diff.oldPackageSize != diff.newPackageSize
    val isAbiChanged = !isNewOrDeleted &&
        diff.oldAbi != null && diff.newAbi != null && diff.oldAbi != diff.newAbi

    val diffHighlightColor = palette.change
    val diffEmphasisWeight = if (prefs.snapshotDiffEmphasis) FontWeight.SemiBold else FontWeight.Normal
    val mutedTextColor = scheme.onSurfaceContainerVariant

    // Right 4-color indicator bar: shown only for updated apps with actual component/package diff rows
    val activeColors = remember(diff, palette, isNewOrDeleted) {
        if (isNewOrDeleted) {
            emptyList()
        } else {
            var hasAdd = false
            var hasRem = false
            var hasChg = false
            var hasMov = false
            for (row in diff.allRows()) {
                when (row.kind) {
                    io.candy.tick.inspect.DiffKind.ADDED -> hasAdd = true
                    io.candy.tick.inspect.DiffKind.REMOVED -> hasRem = true
                    io.candy.tick.inspect.DiffKind.CHANGED -> hasChg = true
                    io.candy.tick.inspect.DiffKind.MOVED -> hasMov = true
                }
                if (hasAdd && hasRem && hasChg && hasMov) break
            }
            buildList(4) {
                if (hasAdd) add(palette.add)
                if (hasRem) add(palette.remove)
                if (hasChg) add(palette.change)
                if (hasMov) add(palette.move)
            }
        }
    }

    // 用外层 Box + matchParentSize 替代 Row.height(IntrinsicSize.Min)：
    // 避免 Row 固有高度按未扣减图标/色条宽度的错误宽度估算 FlowRow 行数，导致多行版本号时底部 ABI 行被裁掉。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = if (activeColors.isNotEmpty()) 16.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            iconContent()

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
            val titleText = if (isLabelChanged) {
                "${diff.oldLabel} → ${diff.newLabel}"
            } else {
                diff.displayLabel
            }
            val titleColor = when {
                !prefs.snapshotDiffHighlight -> scheme.onSurface
                diff.isNewInstalled -> palette.add
                diff.isDeleted -> palette.remove
                isLabelChanged -> diffHighlightColor
                else -> scheme.onSurface
            }

            // 1. App name + optional NEW / DELETED badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = titleText,
                    style = MiuixTheme.textStyles.title4.copy(
                        fontWeight = if (prefs.snapshotDiffEmphasis && (isLabelChanged || isNewOrDeleted)) {
                            FontWeight.Bold
                        } else {
                            FontWeight.SemiBold
                        },
                    ),
                    color = titleColor,
                    maxLines = if (isLabelChanged) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when {
                    diff.isNewInstalled -> SemanticPillBadge(
                        text = stringResource(R.string.inspect_snap_badge_new),
                        containerColor = palette.addContainer,
                        contentColor = palette.add,
                    )
                    diff.isDeleted -> SemanticPillBadge(
                        text = stringResource(R.string.inspect_snap_badge_deleted),
                        containerColor = palette.removeContainer,
                        contentColor = palette.remove,
                    )
                }
            }

            // 2. Package name (single line ellipsis, monospace)
            Text(
                text = diff.packageName,
                style = io.candy.tick.ui.theme.MonoTokenStyle,
                color = scheme.onSurfaceContainerVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // 3. Version (never truncated; smart wrap before "→" when long)
            val verColor = if (prefs.snapshotDiffHighlight && isVersionChanged) {
                diffHighlightColor
            } else {
                scheme.onSurfaceContainerVariant
            }
            val verWeight = if (isVersionChanged) diffEmphasisWeight else FontWeight.Normal
            if (isVersionChanged) {
                val oldVer = "${diff.oldVersionName?.takeIf { it.isNotBlank() } ?: "—"} (${diff.oldVersionCode ?: 0})"
                val newVer = "${diff.newVersionName?.takeIf { it.isNotBlank() } ?: "—"} (${diff.newVersionCode ?: 0})"
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = oldVer,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = verWeight,
                            fontFeatureSettings = "tnum",
                        ),
                        color = verColor,
                    )
                    Text(
                        text = "→ $newVer",
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = verWeight,
                            fontFeatureSettings = "tnum",
                        ),
                        color = verColor,
                    )
                }
            } else {
                val verText = if (diff.isDeleted) {
                    "${diff.oldVersionName?.takeIf { it.isNotBlank() } ?: "—"} (${diff.oldVersionCode ?: 0})"
                } else {
                    val vName = (diff.newVersionName ?: diff.oldVersionName)?.takeIf { it.isNotBlank() } ?: "—"
                    "$vName (${diff.newVersionCode ?: diff.oldVersionCode ?: 0})"
                }
                Text(
                    text = verText,
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                )
            }

            // 4. Package size + percentage delta (smart wrap before delta block)
            val sizeColor = if (prefs.snapshotDiffHighlight && isSizeChanged) diffHighlightColor else mutedTextColor
            val sizeWeight = if (isSizeChanged) diffEmphasisWeight else FontWeight.Normal
            val oldSz = diff.oldPackageSize
            val newSz = diff.newPackageSize
            if (isSizeChanged && oldSz != null && newSz != null) {
                val delta = newSz - oldSz
                val sign = if (delta >= 0) "+" else "-"
                val pctStr = io.candy.tick.inspect.engine.formatSignedDeltaPercent(delta, oldSz)
                val mainPart = "${formatBytes(oldSz, prefs.snapshotUseIecUnit)} → ${formatBytes(newSz, prefs.snapshotUseIecUnit)}"
                val deltaPart = "$sign${formatBytes(kotlin.math.abs(delta), prefs.snapshotUseIecUnit)}$pctStr"
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = mainPart,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = sizeWeight,
                            fontFeatureSettings = "tnum",
                        ),
                        color = sizeColor,
                    )
                    Text(
                        text = deltaPart,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = sizeWeight,
                            fontFeatureSettings = "tnum",
                        ),
                        color = sizeColor,
                    )
                }
            } else {
                val singleSize = if (diff.isDeleted) diff.oldPackageSize else (diff.newPackageSize ?: diff.oldPackageSize)
                if (singleSize != null && singleSize > 0L) {
                    Text(
                        text = formatBytes(singleSize, prefs.snapshotUseIecUnit),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = mutedTextColor,
                    )
                }
            }

            // 5. SDK / API row (default visible, per-item diff highlight, aligned with LibChecker)
            val sdkEntries = listOf(
                Triple("Target", diff.oldTargetSdk, diff.newTargetSdk),
                Triple("Min", diff.oldMinSdk, diff.newMinSdk),
                Triple("Compile", diff.oldCompileSdk, diff.newCompileSdk),
            ).filter { (_, oldV, newV) ->
                val shown = if (diff.isDeleted) oldV else (newV ?: oldV)
                (shown ?: 0) > 0
            }
            if (sdkEntries.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    sdkEntries.forEach { (label, oldSdk, newSdk) ->
                        val changed = !isNewOrDeleted &&
                            oldSdk != null && newSdk != null &&
                            oldSdk > 0 && newSdk > 0 && oldSdk != newSdk
                        val text = if (changed) {
                            "$label $oldSdk → $newSdk"
                        } else {
                            val v = if (diff.isDeleted) oldSdk else (newSdk ?: oldSdk)
                            "$label $v"
                        }
                        Text(
                            text = text,
                            style = MiuixTheme.textStyles.footnote2.copy(
                                fontWeight = if (changed) diffEmphasisWeight else FontWeight.Normal,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (prefs.snapshotDiffHighlight && changed) diffHighlightColor else mutedTextColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            // 6. ABI row (default visible, reuses AbiBadgeChip + arch label, shows old → new on change)
            val displayAbi = if (diff.isDeleted) diff.oldAbi else (diff.newAbi ?: diff.oldAbi)
            val oldAbi = diff.oldAbi
            val newAbi = diff.newAbi
            if (isAbiChanged && oldAbi != null && newAbi != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AbiBadgeChip(abi = oldAbi, tinted = prefs.tintAbiLabel)
                        Text(
                            text = AbiCode.label(oldAbi),
                            style = MiuixTheme.textStyles.footnote2,
                            color = mutedTextColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "→",
                            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = diffEmphasisWeight),
                            color = if (prefs.snapshotDiffHighlight) diffHighlightColor else mutedTextColor,
                        )
                        AbiBadgeChip(abi = newAbi, tinted = prefs.tintAbiLabel)
                        Text(
                            text = AbiCode.label(newAbi),
                            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = diffEmphasisWeight),
                            color = if (prefs.snapshotDiffHighlight) diffHighlightColor else mutedTextColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            } else if (displayAbi != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(top = 1.dp),
                ) {
                    AbiBadgeChip(abi = displayAbi, tinted = prefs.tintAbiLabel)
                    Text(
                        text = AbiCode.label(displayAbi),
                        style = MiuixTheme.textStyles.footnote2,
                        color = mutedTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 7. Update time (optional, today shows HH:mm:ss else yyyy-MM-dd HH:mm:ss)
            if (prefs.snapshotShowUpdateTime && diff.updateTime > 0L) {
                val formattedTime = remember(diff.updateTime) {
                    val calNow = java.util.Calendar.getInstance()
                    val calTarget = java.util.Calendar.getInstance().apply { timeInMillis = diff.updateTime }
                    val isToday = calNow.get(java.util.Calendar.YEAR) == calTarget.get(java.util.Calendar.YEAR) &&
                        calNow.get(java.util.Calendar.DAY_OF_YEAR) == calTarget.get(java.util.Calendar.DAY_OF_YEAR)
                    val pattern = if (isToday) "HH:mm:ss" else "yyyy-MM-dd HH:mm:ss"
                    SimpleDateFormat(pattern, Locale.getDefault()).format(Date(diff.updateTime))
                }
                Text(
                    text = formattedTime,
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                )
            }
        }
        }

        if (activeColors.isNotEmpty()) {
            Box(modifier = Modifier.matchParentSize()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(5.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    activeColors.forEach { c ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(2.5.dp))
                                .background(c),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SnapshotCapturingView(
    progress: Pair<Int, Int>?,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    // 快返增量保存（<300ms）全程只稳稳展示主文案，绝不跳字；慢扫（>300ms）下方柔和淡入等宽计数并单向演进至满值
    var allowProgressCount by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(300L)
        allowProgressCount = true
    }
    val hasShownCountRef = remember { BooleanArray(1) }
    val lastValidProgressRef = remember { arrayOfNulls<Pair<Int, Int>>(1) }
    val validCount = progress != null && progress.second > 0 && progress.first > 0
    if (validCount) lastValidProgressRef[0] = progress
    val displayProgress = if (validCount) progress else lastValidProgressRef[0]
    val showCount = (validCount && (hasShownCountRef[0] || (allowProgressCount && progress.first < progress.second))) ||
        (hasShownCountRef[0] && displayProgress != null)
    if (showCount) hasShownCountRef[0] = true

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LoadingDots()
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.inspect_snap_capturing),
            style = MiuixTheme.textStyles.body2,
            color = scheme.onSurfaceContainerVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        androidx.compose.animation.AnimatedVisibility(
            visible = showCount,
            enter = if (motion) {
                expandVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) +
                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
            } else EnterTransition.None,
            exit = ExitTransition.None,
        ) {
            val done = displayProgress?.first ?: 0
            val total = displayProgress?.second ?: 0
            Text(
                text = "$done / $total",
                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                color = scheme.onBackgroundVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
