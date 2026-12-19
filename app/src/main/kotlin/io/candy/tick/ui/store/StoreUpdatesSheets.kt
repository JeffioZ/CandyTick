package io.candy.tick.ui.store

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.R
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreCheckProgress
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.refreshRotation
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.common.sheetSelectedAccentColor
import io.candy.tick.ui.common.sheetSelectedRowColor
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.BadgeNumericStyle
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class StoreMoreSnapshot(
    val activeTab: StoreFilterTab,
    val hasEnabledStores: Boolean,
    val ignorableCount: Int,
)

@Composable
internal fun StoreMoreSheet(
    show: Boolean,
    activeTab: StoreFilterTab,
    hasEnabledStores: Boolean,
    ignorableCount: Int,
    onSkipAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme

    // 退场动画期间保留最后一次展开时的快照，防止点击批量操作后列表瞬间清空导致浮层高度塌缩
    val liveSnapshot = StoreMoreSnapshot(
        activeTab = activeTab,
        hasEnabledStores = hasEnabledStores,
        ignorableCount = ignorableCount,
    )
    var cachedSnapshot by remember { mutableStateOf(liveSnapshot) }
    androidx.compose.runtime.SideEffect { if (show) cachedSnapshot = liveSnapshot }
    val snap = if (show) liveSnapshot else cachedSnapshot

    val showSkipAll = snap.hasEnabledStores && snap.activeTab == StoreFilterTab.UPDATABLE && snap.ignorableCount >= 2

    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = stringResource(R.string.store_more_actions),
        onDismissRequest = onDismiss,
    ) {
        if (showSkipAll) {
            io.candy.tick.ui.common.SheetCard {
                StoreSheetActionRow(
                    icon = R.drawable.ic_hide,
                    title = stringResource(R.string.store_skip_all),
                    summary = pluralStringResource(R.plurals.store_batch_count, snap.ignorableCount, snap.ignorableCount),
                    titleColor = scheme.onSurface,
                    iconTint = scheme.primaryVariant,
                    onClick = onSkipAll,
                )
            }
        }
    }
}

@Composable
private fun StoreSheetActionRow(
    icon: Int,
    title: String,
    summary: String?,
    titleColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
) {
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        title = title,
        summary = summary,
        titleColor = BasicComponentDefaults.titleColor(color = titleColor),
        startAction = {
            Icon(
                imageVector = ImageVector.vectorResource(icon),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.padding(end = 4.dp).size(20.dp),
            )
        },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onClick,
    )
}

@Composable
internal fun StoreCheckSummaryCard(
    state: StoreUpdatesUiState,
    checking: Boolean,
    progressFlow: kotlinx.coroutines.flow.StateFlow<StoreCheckProgress?>,
    onDetails: () -> Unit,
    initialScanning: Boolean = false,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val scheme = MiuixTheme.colorScheme
    val available = if (initialScanning) 0 else state.availableCount
    val pending = if (initialScanning) 0 else state.pendingCandidateCount
    var lastProgress by remember { mutableStateOf<StoreCheckProgress?>(null) }
    SideEffect {
        if (!checking) lastProgress = null
        else if (progress != null) lastProgress = progress
    }
    val displayedProgress = progress ?: lastProgress
    val staticTitle = when {
        initialScanning -> stringResource(R.string.store_checking_empty_title)
        available > 0 -> null
        pending > 0 -> pluralStringResource(R.plurals.store_pending_candidate_count, pending, pending)
        state.lastCheckComplete == false -> stringResource(R.string.store_check_incomplete)
        state.lastCheckComplete == null -> stringResource(
            if (checking) R.string.store_checking_empty_title else R.string.store_not_checked_yet,
        )
        else -> stringResource(R.string.store_check_complete)
    }
    val titleText = if (available > 0) {
        stringResource(R.string.store_available_count, available)
    } else {
        staticTitle.orEmpty()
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
    PressableCard(
        onClick = onDetails,
        onClickLabel = stringResource(R.string.store_check_details),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.fillMaxWidth()) {
            val motion = rememberMotionEnabled()
            val titleStyle = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = titleText,
                        modifier = Modifier.fillMaxWidth(),
                        style = titleStyle,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        modifier = Modifier.fillMaxWidth(),
                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                var lastTrailingAction by remember { mutableStateOf(trailingAction) }
                SideEffect {
                    if (trailingAction != null) lastTrailingAction = trailingAction
                }
                androidx.compose.animation.AnimatedContent(
                    targetState = trailingAction != null,
                    contentAlignment = Alignment.CenterEnd,
                    transitionSpec = {
                        if (motion) {
                            (
                                androidx.compose.animation.fadeIn(
                                    androidx.compose.animation.core.tween(
                                        io.candy.tick.ui.common.Motion.MICRO,
                                        easing = io.candy.tick.ui.common.Motion.Decelerate,
                                    ),
                                ) togetherWith androidx.compose.animation.fadeOut(
                                    androidx.compose.animation.core.tween(io.candy.tick.ui.common.Motion.PRESS),
                                )
                            ).using(
                                androidx.compose.animation.SizeTransform(clip = false) { _, _ ->
                                    androidx.compose.animation.core.tween(
                                        io.candy.tick.ui.common.Motion.PHASE,
                                        easing = io.candy.tick.ui.common.Motion.Decelerate,
                                    )
                                },
                            )
                        } else {
                            (
                                androidx.compose.animation.EnterTransition.None togetherWith
                                    androidx.compose.animation.ExitTransition.None
                            ).using(null)
                        }
                    },
                    label = "storeSummaryTrailing",
                ) { hasAction ->
                    if (hasAction) {
                        (trailingAction ?: lastTrailingAction)?.invoke()
                    } else {
                        Box(
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_info),
                                contentDescription = null,
                                tint = scheme.onSurfaceContainerVariant,
                            )
                        }
                    }
                }
            }
            StoreScanProgressBar(
                checking = checking,
                progress = displayedProgress,
                motion = motion,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 3.dp),
                label = "storeCheckBar",
            )
        }
    }
}

@Composable
private fun StoreScanProgressBar(
    checking: Boolean,
    progress: StoreCheckProgress?,
    motion: Boolean,
    modifier: Modifier = Modifier,
    animateHeight: Boolean = false,
    label: String = "storeScanProgress",
) {
    val activeProgress = progress?.takeIf { checking && it.total > 0 }
    val currentProgressRatio = activeProgress?.let { (it.completed.toFloat() / it.total).coerceIn(0f, 1f) }
    var lastProgressRatio by remember { mutableFloatStateOf(0f) }
    var hadDeterminateInRun by remember { mutableStateOf(false) }
    LaunchedEffect(checking) {
        if (checking && activeProgress == null) {
            hadDeterminateInRun = false
            lastProgressRatio = 0f
        }
    }
    androidx.compose.runtime.SideEffect {
        if (currentProgressRatio != null) {
            lastProgressRatio = currentProgressRatio
            hadDeterminateInRun = true
        }
    }
    val showDeterminate = activeProgress != null || hadDeterminateInRun
    val displayProgressRatio = if (showDeterminate) (currentProgressRatio ?: lastProgressRatio) else 0f
    val ratio by animateFloatAsState(
        targetValue = displayProgressRatio,
        animationSpec = if (motion) tween(Motion.PROGRESS, easing = LinearEasing) else snap(),
        label = label,
    )
    val showIndeterminate = !showDeterminate && motion
    val indeterminateAlpha by animateFloatAsState(
        targetValue = if (showIndeterminate) 1f else 0f,
        animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
        label = "${label}IndeterminateAlpha",
    )
    val determinateAlpha by animateFloatAsState(
        targetValue = if (showDeterminate || !motion) 1f else 0f,
        animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
        label = "${label}DeterminateAlpha",
    )
    val trackOnlyBarColors = top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults.progressIndicatorColors(
        foregroundColor = Color.Transparent,
    )
    val transparentTrackBarColors = top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults.progressIndicatorColors(
        backgroundColor = Color.Transparent,
    )
    androidx.compose.animation.AnimatedVisibility(
        visible = checking,
        enter = if (motion) {
            val fade = fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
            if (animateHeight) androidx.compose.animation.expandVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fade else fade
        } else EnterTransition.None,
        exit = if (motion) {
            val fade = fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
            if (animateHeight) androidx.compose.animation.shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fade else fade
        } else ExitTransition.None,
        modifier = modifier,
        label = "${label}Visibility",
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { 0f },
                colors = trackOnlyBarColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .clearAndSetSemantics {},
            )
            if (determinateAlpha > 0.001f) {
                LinearProgressIndicator(
                    progress = { ratio },
                    colors = transparentTrackBarColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .then(if (!showDeterminate && motion) Modifier.clearAndSetSemantics {} else Modifier)
                        .graphicsLayer {
                            val capVisibility = (ratio / 0.005f).coerceIn(0f, 1f)
                            alpha = determinateAlpha * capVisibility
                        },
                )
            }
            if (indeterminateAlpha > 0.001f) {
                LinearProgressIndicator(
                    progress = null,
                    colors = transparentTrackBarColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .then(if (!showIndeterminate) Modifier.clearAndSetSemantics {} else Modifier)
                        .graphicsLayer { alpha = indeterminateAlpha },
                )
            }
        }
    }
}

@Composable
internal fun storeCheckProgressLabel(progress: StoreCheckProgress?): String {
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
internal fun StoreCheckDetailsSheet(
    show: Boolean,
    state: StoreUpdatesUiState,
    checking: Boolean,
    progressFlow: StateFlow<StoreCheckProgress?>,
    onRetryCheck: () -> Unit,
    onManageSources: () -> Unit,
    onClearDownloaded: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val cardBg = sheetCardColor()
    val dividerColor = sheetDividerColor()
    val containerHeight = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height
    val maxScrollHeight = (containerHeight * 0.54f).coerceIn(160.dp, 460.dp)

    val liveProgress by progressFlow.collectAsStateWithLifecycle()

    val isIncomplete = !checking && state.lastCheckComplete == false
    val isComplete = !checking && state.lastCheckComplete == true
    val statusPhase = when {
        checking -> 0
        isIncomplete -> 1
        isComplete -> 2
        else -> 3
    }
    val statusIcon = when (statusPhase) {
        0 -> R.drawable.ic_refresh
        2 -> R.drawable.ic_check_circle
        else -> R.drawable.ic_info
    }
    val targetBadgeBg = when (statusPhase) {
        0 -> scheme.primaryContainer
        1 -> semantic.errorContainer
        2 -> semantic.successContainer
        else -> scheme.surfaceContainerHigh
    }
    val targetIconTint = when (statusPhase) {
        0 -> scheme.onPrimaryContainer
        1 -> semantic.error
        2 -> semantic.success
        else -> scheme.onSurfaceContainerVariant
    }
    val statusBadgeBg by androidx.compose.animation.animateColorAsState(
        targetValue = targetBadgeBg,
        animationSpec = if (motion) tween(Motion.PHASE) else snap(),
        label = "storeCheckBadgeBg",
    )
    val statusIconTint by androidx.compose.animation.animateColorAsState(
        targetValue = targetIconTint,
        animationSpec = if (motion) tween(Motion.PHASE) else snap(),
        label = "storeCheckIconTint",
    )
    val statusTitle = when (statusPhase) {
        0 -> stringResource(R.string.store_checking_empty_title)
        1 -> stringResource(R.string.store_check_incomplete)
        2 -> stringResource(R.string.store_check_complete)
        else -> stringResource(R.string.store_not_checked_yet)
    }
    val statusSubtitle = when {
        checking -> storeCheckProgressLabel(liveProgress)
        state.lastCheckedAt != null && state.scannedAppCount > 0 -> {
            val base = pluralStringResource(
                R.plurals.store_last_full_check_scanned,
                state.scannedAppCount,
                relTimeString(state.lastCheckedAt),
                state.scannedAppCount,
            )
            if (state.excludedCount > 0) {
                base + stringResource(R.string.store_last_full_check_excluded_suffix, state.excludedCount)
            } else base
        }
        state.lastCheckedAt != null -> stringResource(R.string.store_last_full_check, relTimeString(state.lastCheckedAt))
        else -> stringResource(R.string.store_check_start_hint)
    }

    // 曾完成过检查（无论成功或部分失败）均显示「重新检查」，从未检查时显示「开始检查」；
    // 浮层常驻此按钮以保障去顶栏刷新钮后 TalkBack/键盘用户的可达性
    var hasCheckedBefore by remember(show) { mutableStateOf(state.lastCheckComplete != null) }
    androidx.compose.runtime.SideEffect {
        if (!checking) hasCheckedBefore = state.lastCheckComplete != null
    }

    var cachedBytes by remember { mutableLongStateOf(state.downloadedCacheBytes) }
    androidx.compose.runtime.SideEffect {
        if (state.downloadedCount > 0 && state.downloadedCacheBytes > 0L) {
            cachedBytes = state.downloadedCacheBytes
        }
    }
    val displayBytes = if (state.downloadedCount > 0) state.downloadedCacheBytes else cachedBytes

    CandyDialog(show = show, title = stringResource(R.string.store_check_details), onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxScrollHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. 检查状态概览卡（与主卡共享动效语言与实时进度条）
                io.candy.tick.ui.common.SheetCard(backgroundColor = cardBg) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val isGlassSheet = io.candy.tick.ui.common.isGlassSheetSurface()
                            val glassBorderColor = io.candy.tick.ui.common.sheetCardBorderColor()
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .squircleBackground(color = statusBadgeBg, cornerRadius = CandyRadius.Inner)
                                    .then(
                                        if (statusPhase == 3 && isGlassSheet) {
                                            Modifier.squircleBorder(
                                                width = CandyStroke.Hairline,
                                                color = glassBorderColor,
                                                cornerRadius = CandyRadius.Inner,
                                            )
                                        } else Modifier,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                AnimatedContent(
                                    targetState = statusPhase to statusIcon,
                                    contentKey = { it.first },
                                    transitionSpec = { statusTextTransition(motion) },
                                    label = "storeCheckStatusIcon",
                                ) { (phase, iconRes) ->
                                    Icon(
                                        imageVector = ImageVector.vectorResource(iconRes),
                                        contentDescription = null,
                                        tint = statusIconTint,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .then(if (phase == 0) Modifier.refreshRotation(true) else Modifier),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                AnimatedContent(
                                    targetState = statusPhase to statusTitle,
                                    contentKey = { it.first },
                                    transitionSpec = { statusTextTransition(motion) },
                                    label = "storeCheckStatusTitle",
                                ) { (_, shownTitle) ->
                                    Text(
                                        text = shownTitle,
                                        style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurfaceContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                AnimatedContent(
                                    targetState = statusPhase to statusSubtitle,
                                    contentKey = { it.first },
                                    contentAlignment = Alignment.CenterStart,
                                    transitionSpec = {
                                        statusTextTransition(
                                            motion = motion,
                                            sizeTransform = androidx.compose.animation.SizeTransform(clip = false) { _, _ ->
                                                if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                                            },
                                        )
                                    },
                                    label = "storeCheckStatusSubtitle",
                                ) { (_, shownSubtitle) ->
                                    Text(
                                        text = shownSubtitle,
                                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                        color = scheme.onSurfaceContainerVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        io.candy.tick.ui.common.CandyExpandableVisibility(
                            visible = isIncomplete && state.failedStores.isEmpty(),
                            motionEnabled = motion,
                            label = "storeCheckRetryHint",
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                top.yukonga.miuix.kmp.basic.HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    thickness = CandyStroke.Hairline,
                                    color = dividerColor,
                                )
                                Text(
                                    text = stringResource(R.string.store_check_retry_hint),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = scheme.onSurfaceContainerVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                    StoreScanProgressBar(
                        checking = checking,
                        progress = liveProgress,
                        motion = motion,
                        animateHeight = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 3.dp),
                        label = "storeCheckSheetBar",
                    )
                }

                // 2. 已启用来源与异常明细卡
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${stringResource(R.string.store_check_enabled_sources_title)} · ${state.enabledStores.size}",
                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceContainerVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    io.candy.tick.ui.common.SheetCard(
                        backgroundColor = cardBg,
                    ) {
                        val stateOkLabel = stringResource(R.string.store_source_state_ok)
                        val stateFailedLabel = stringResource(R.string.store_source_state_failed)
                        val stateIdleLabel = stringResource(R.string.store_source_state_idle)
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                            val columns = when {
                                maxWidth >= 480.dp && fontScale < 1.25f -> 3
                                fontScale >= 1.25f || maxWidth < 280.dp || state.enabledStores.size <= 1 -> 1
                                else -> 2
                            }
                            val rows = state.enabledStores.chunked(columns)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rows.forEach { rowIds ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        rowIds.forEach { id ->
                                            val name = StoreCatalog.descriptorOf(id)?.let { stringResource(it.nameRes) } ?: id
                                            val failed = isIncomplete && id in state.failedStores
                                            val dotColor = when {
                                                failed -> semantic.error
                                                isComplete || (isIncomplete && !failed) -> semantic.success
                                                else -> scheme.onSurfaceContainerVariant
                                            }
                                            val textColor = if (failed) semantic.error else scheme.onSurfaceContainer
                                            val stateLabel = when {
                                                failed -> stateFailedLabel
                                                isComplete || (isIncomplete && !failed) -> stateOkLabel
                                                else -> stateIdleLabel
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(vertical = 2.dp)
                                                    .semantics(mergeDescendants = true) {
                                                        stateDescription = stateLabel
                                                    },
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(dotColor),
                                                )
                                                Text(
                                                    text = name,
                                                    style = io.candy.tick.ui.theme.LabelStrongStyle,
                                                    color = textColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        repeat(columns - rowIds.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        var cachedFailedStores by remember { mutableStateOf(state.failedStores) }
                        androidx.compose.runtime.SideEffect {
                            if (state.failedStores.isNotEmpty()) cachedFailedStores = state.failedStores
                        }
                        io.candy.tick.ui.common.CandyExpandableVisibility(
                            visible = isIncomplete && state.failedStores.isNotEmpty(),
                            motionEnabled = motion,
                            label = "storeCheckFailedStores",
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                top.yukonga.miuix.kmp.basic.HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    thickness = CandyStroke.Hairline,
                                    color = dividerColor,
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    cachedFailedStores.forEach { (id, reason) ->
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
                                                    .background(semantic.error),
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

                        top.yukonga.miuix.kmp.basic.HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = CandyStroke.Hairline,
                            color = dividerColor,
                        )
                        top.yukonga.miuix.kmp.preference.ArrowPreference(
                            modifier = Modifier.fillMaxWidth(),
                            title = stringResource(R.string.store_check_manage_sources),
                            titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = scheme.primaryVariant),
                            startAction = {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_sliders_horizontal),
                                    contentDescription = null,
                                    tint = scheme.primaryVariant,
                                    modifier = Modifier.padding(end = 4.dp).size(18.dp),
                                )
                            },
                            onClick = onManageSources,
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            // 3. 吸底行动区：常驻「重新检查 / 开始检查」（保障无障碍与非下拉重查入口），有缓存安装包时附带清理
            Box(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                // 顶部进度卡已完整承载检查进度与旋转指示，底部按钮在检查期间仅保持静态禁用，避免同浮层双转圈
                io.candy.tick.ui.common.PrimaryButton(
                    text = stringResource(
                        if (hasCheckedBefore) R.string.store_check_action_recheck else R.string.store_check_action_start,
                    ),
                    enabled = !checking,
                    leadingIcon = R.drawable.ic_refresh,
                    onClick = onRetryCheck,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            io.candy.tick.ui.common.CandyExpandableVisibility(
                visible = state.downloadedCount > 0,
                motionEnabled = motion,
                label = "storeCheckClearApks",
            ) {
                val clearLabel = if (displayBytes > 0L) {
                    stringResource(
                        R.string.store_clear_cached_apks_size,
                        io.candy.tick.util.CountFormat.formatBytes(displayBytes),
                    )
                } else {
                    stringResource(R.string.store_clear_cached_apks)
                }
                Box(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    DeleteDownloadedApkButton(
                        bytes = displayBytes,
                        label = clearLabel,
                        onClick = onClearDownloaded,
                    )
                }
            }
        }
    }
}

private val installedSortOptions = listOf(
    io.candy.tick.data.model.InstalledAppSortMode.NAME to R.string.store_sort_name,
    io.candy.tick.data.model.InstalledAppSortMode.UPDATED_AT to R.string.store_sort_updated,
    io.candy.tick.data.model.InstalledAppSortMode.INSTALLED_AT to R.string.store_sort_installed,
    io.candy.tick.data.model.InstalledAppSortMode.APK_SIZE to R.string.store_sort_size,
)

@Composable
private fun installedSortSummary(
    mode: io.candy.tick.data.model.InstalledAppSortMode,
    ascending: Boolean,
): String = stringResource(
    when (mode) {
        io.candy.tick.data.model.InstalledAppSortMode.NAME ->
            if (ascending) R.string.store_sort_name_az else R.string.store_sort_name_za
        io.candy.tick.data.model.InstalledAppSortMode.UPDATED_AT ->
            if (ascending) R.string.store_sort_updated_oldest else R.string.store_sort_updated_newest
        io.candy.tick.data.model.InstalledAppSortMode.INSTALLED_AT ->
            if (ascending) R.string.store_sort_installed_oldest else R.string.store_sort_installed_newest
        io.candy.tick.data.model.InstalledAppSortMode.APK_SIZE ->
            if (ascending) R.string.store_sort_size_smallest else R.string.store_sort_size_largest
    },
)

/** 商店「已安装」排序弹层：与首页 ListSortSheet 同构（4 档零权限排序 + 再次点击翻转升/降序）。 */
@Composable
internal fun StoreInstalledSortSheet(
    show: Boolean,
    mode: io.candy.tick.data.model.InstalledAppSortMode,
    ascending: Boolean,
    onSelect: (io.candy.tick.data.model.InstalledAppSortMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = installedSortOptions.map { (optionMode, titleRes) ->
        val effectiveAscending = if (mode == optionMode) ascending else optionMode.defaultAscending
        io.candy.tick.ui.common.SortSheetOption(
            value = optionMode,
            title = stringResource(titleRes),
            summary = installedSortSummary(optionMode, effectiveAscending),
            ascending = effectiveAscending,
        )
    }
    io.candy.tick.ui.common.CandySortSheet(
        show = show,
        title = stringResource(R.string.sort_title),
        options = options,
        selectedValue = mode,
        directionHint = stringResource(R.string.sort_direction_hint),
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

/** 商店「已安装」筛选弹层：按「应用类型」与「更新状态」分组呈现，与 CandySortSheet 同构，点击不自动关闭。 */
@Composable
internal fun StoreInstalledFilterSheet(
    show: Boolean,
    selected: AllInstalledFilter,
    allCount: Int,
    userCount: Int,
    systemCount: Int,
    headlessCount: Int,
    excludedCount: Int,
    showHeadless: Boolean,
    onSelect: (AllInstalledFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    val motionEnabled = rememberMotionEnabled()
    LaunchedEffect(show) {
        if (show) scroll.scrollTo(0)
    }
    val typeEntries = buildList {
        add(Triple(AllInstalledFilter.ALL, R.string.store_filter_all to R.string.store_filter_all_desc, allCount))
        add(Triple(AllInstalledFilter.USER, R.string.store_filter_user to R.string.store_filter_user_desc, userCount))
        add(Triple(AllInstalledFilter.SYSTEM, R.string.store_filter_system to R.string.store_filter_system_desc, systemCount))
        if (showHeadless) {
            add(Triple(AllInstalledFilter.HEADLESS, R.string.store_filter_headless to R.string.store_filter_headless_desc, headlessCount))
        }
    }
    val statusEntries = listOf(
        Triple(AllInstalledFilter.EXCLUDED, R.string.store_filter_excluded to R.string.store_filter_excluded_desc, excludedCount),
    )
    CandyDialog(
        show = show,
        title = stringResource(R.string.store_filter_title),
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.65f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.store_filter_group_type),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onSurfaceContainerVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
                StoreFilterOptionGroup(
                    entries = typeEntries,
                    selected = selected,
                    motionEnabled = motionEnabled,
                    onSelect = onSelect,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.store_filter_group_status),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onSurfaceContainerVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
                StoreFilterOptionGroup(
                    entries = statusEntries,
                    selected = selected,
                    motionEnabled = motionEnabled,
                    onSelect = onSelect,
                )
            }
        }
    }
}

@Composable
private fun StoreFilterOptionGroup(
    entries: List<Triple<AllInstalledFilter, Pair<Int, Int>, Int>>,
    selected: AllInstalledFilter,
    motionEnabled: Boolean,
    onSelect: (AllInstalledFilter) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val cardBg = sheetCardColor()
    val selectedFill = sheetSelectedRowColor()
    val selectedAccent = sheetSelectedAccentColor()
    val dividerColor = sheetDividerColor()
    // 选中态胶囊底色与按压态退场方向保持单调一致（浅色抬亮至纯白 surface、深色沉降至 cardBg），
    // 避免与 MiuixIndication 松手淡出叠加产生「先亮再暗」的二次明度回弹闪烁
    val selectedRowOpaque = selectedFill.compositeOver(cardBg)
    val selectedBadgeFill = if (dark) cardBg else scheme.surface
    val selectedSummaryColor = selectedAccent.copy(alpha = 0.80f).compositeOver(selectedRowOpaque)
    io.candy.tick.ui.common.SheetCard {
        entries.forEachIndexed { index, (filter, resPair, count) ->
            val isCurrent = filter == selected
            val rowBg by animateColorAsState(
                targetValue = if (isCurrent) selectedFill else selectedFill.copy(alpha = 0f),
                animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                label = "storeFilterRowBg",
            )
            val titleColor by animateColorAsState(
                targetValue = if (isCurrent) selectedAccent else scheme.onSurface,
                animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                label = "storeFilterTitleColor",
            )
            val summaryColor by animateColorAsState(
                targetValue = if (isCurrent) selectedSummaryColor else scheme.onSurfaceVariantSummary,
                animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                label = "storeFilterSummaryColor",
            )
            val badgeBg by animateColorAsState(
                targetValue = if (isCurrent) selectedBadgeFill else scheme.surfaceContainerHigh,
                animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                label = "storeFilterBadgeBg",
            )
            val badgeFg by animateColorAsState(
                targetValue = when {
                    isCurrent -> selectedAccent
                    count == 0 -> scheme.onSurfaceContainerVariant.copy(alpha = 0.58f)
                    else -> scheme.onSurfaceContainerVariant
                },
                animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                label = "storeFilterBadgeFg",
            )
            BasicComponent(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(rowBg)
                    .semantics(mergeDescendants = true) {
                        this.selected = isCurrent
                    },
                title = stringResource(resPair.first),
                titleColor = BasicComponentDefaults.titleColor(color = titleColor),
                summary = stringResource(resPair.second),
                summaryColor = BasicComponentDefaults.summaryColor(color = summaryColor),
                endActions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        run {
                            val isGlassSheet = io.candy.tick.ui.common.isGlassSheetSurface()
                            val glassBorderColor = io.candy.tick.ui.common.sheetCardBorderColor()
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(badgeBg)
                                    .then(
                                        if (!isCurrent && isGlassSheet) {
                                            Modifier.border(CandyStroke.Hairline, glassBorderColor, CircleShape)
                                        } else Modifier,
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = count.toString(),
                                    style = BadgeNumericStyle,
                                    color = badgeFg,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier.size(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isCurrent,
                                enter = if (motionEnabled) {
                                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                        scaleIn(
                                            tween(Motion.MICRO, easing = Motion.Decelerate),
                                            initialScale = 0.85f,
                                        )
                                } else EnterTransition.None,
                                exit = if (motionEnabled) {
                                    fadeOut(tween(Motion.PRESS)) +
                                        scaleOut(tween(Motion.PRESS), targetScale = 0.85f)
                                } else ExitTransition.None,
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                    contentDescription = null,
                                    tint = selectedAccent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                },
                onClick = { onSelect(filter) },
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            )
            if (index < entries.lastIndex) {
                top.yukonga.miuix.kmp.basic.HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = CandyStroke.Hairline,
                    color = dividerColor,
                )
            }
        }
    }
}
