package io.candy.tick.ui.store

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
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
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.refreshRotation
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.rememberRowPressTint
import io.candy.tick.ui.common.sheetCardBorderColor
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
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
    val groupBg = sheetCardColor()

    // 退场动画期间保留最后一次展开时的快照，防止点击批量操作后列表瞬间清空导致浮层高度塌缩
    val liveSnapshot = StoreMoreSnapshot(
        activeTab = activeTab,
        hasEnabledStores = hasEnabledStores,
        ignorableCount = ignorableCount,
    )
    var cachedSnapshot by remember { mutableStateOf(liveSnapshot) }
    androidx.compose.runtime.SideEffect { if (show) cachedSnapshot = liveSnapshot }
    val snap = if (show) liveSnapshot else cachedSnapshot

    val showSkipAll = snap.hasEnabledStores && snap.activeTab == StoreFilterTab.UPDATABLE && snap.ignorableCount > 0

    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = stringResource(R.string.store_more_actions),
        onDismissRequest = onDismiss,
    ) {
        if (showSkipAll) {
            top.yukonga.miuix.kmp.basic.Card(
                modifier = Modifier.fillMaxWidth(),
                colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = groupBg),
            ) {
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
    trailingActionKey: Any = "info",
    trailingAction: (@Composable (enabled: Boolean) -> Unit)? = null,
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
    val titleMode = if (available > 0) "available" else staticTitle.orEmpty()
    var lastAvailable by remember { mutableIntStateOf(available.coerceAtLeast(1)) }
    androidx.compose.runtime.SideEffect { if (available > 0) lastAvailable = available }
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
                    AnimatedContent(
                        targetState = titleMode,
                        modifier = Modifier.fillMaxWidth(),
                        transitionSpec = { statusTextTransition(motion) },
                        label = "storeSummaryTitle",
                    ) { shownMode ->
                        if (shownMode == "available") {
                            val sentinel = 987654321
                            val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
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
                                                (fadeIn(tween(Motion.MICRO)) + slideInVertically(tween(Motion.MICRO, easing = Motion.Decelerate)) { dir * it / 4 }) togetherWith
                                                    (fadeOut(tween(Motion.PRESS)) + slideOutVertically(tween(Motion.PRESS)) { -dir * it / 4 })
                                            } else {
                                                EnterTransition.None togetherWith ExitTransition.None
                                            }.using(
                                                SizeTransform(clip = false) { _, _ ->
                                                    if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap()
                                                },
                                            )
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
                        targetState = checking to subtitle,
                        contentKey = { (isChecking, text) -> if (isChecking) "checking" else text },
                        modifier = Modifier.fillMaxWidth(),
                        transitionSpec = { statusTextTransition(motion) },
                        label = "storeSummarySubtitle",
                    ) { (_, shownSubtitle) ->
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
                AnimatedContent(
                    targetState = trailingActionKey to trailingAction,
                    contentKey = { it.first },
                    contentAlignment = Alignment.CenterEnd,
                    transitionSpec = {
                        if (motion) {
                            (fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith fadeOut(tween(Motion.PRESS)))
                                .using(SizeTransform(clip = false) { _, _ -> tween(Motion.PHASE, easing = Motion.Decelerate) })
                        } else {
                            (EnterTransition.None togetherWith ExitTransition.None).using(null)
                        }
                    },
                    label = "storeSummaryTrailing",
                ) { (shownKey, action) ->
                    val isCurrent = shownKey == trailingActionKey
                    if (action != null) {
                        action(isCurrent)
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
            val activeProgress = displayedProgress?.takeIf { checking && it.total > 0 }
            val currentProgressRatio = activeProgress?.let { (it.completed.toFloat() / it.total).coerceIn(0f, 1f) }
            var lastProgressRatio by remember { mutableFloatStateOf(0f) }
            var hadDeterminateInRun by remember { mutableStateOf(false) }
            androidx.compose.runtime.SideEffect {
                if (currentProgressRatio != null) {
                    lastProgressRatio = currentProgressRatio
                    hadDeterminateInRun = true
                } else if (checking && displayedProgress == null) {
                    hadDeterminateInRun = false
                }
            }
            val displayProgressRatio = currentProgressRatio ?: lastProgressRatio
            androidx.compose.animation.AnimatedVisibility(
                visible = checking,
                enter = if (motion) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else EnterTransition.None,
                exit = if (motion) fadeOut(tween(Motion.MICRO)) else ExitTransition.None,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 3.dp),
                label = "storeCheckBarVisibility",
            ) {
                // 松手后至首家商店上报进度前的本机扫描期先走不定流动条；退场淡出期保持确定进度条不回闪
                if (activeProgress != null || hadDeterminateInRun) {
                    val ratio = animateFloatAsState(
                        targetValue = displayProgressRatio,
                        animationSpec = if (motion) tween(Motion.PROGRESS, easing = LinearEasing) else snap(),
                        label = "storeCheckBar",
                    )
                    LinearProgressIndicator(
                        progress = { ratio.value },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = null,
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                    )
                }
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
    val cardShape = RoundedCornerShape(CandyRadius.Control)
    val cardBg = sheetCardColor()
    val cardBorderColor = sheetCardBorderColor()
    val dividerColor = sheetDividerColor()
    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val maxScrollHeight = (screenHeightDp.dp * 0.54f).coerceIn(160.dp, 460.dp)

    val liveProgress by progressFlow.collectAsStateWithLifecycle()
    val activeProgress = liveProgress?.takeIf { checking && it.total > 0 }
    val currentDetailProgressRatio = activeProgress?.let { (it.completed.toFloat() / it.total).coerceIn(0f, 1f) }
    var lastProgressRatio by remember { mutableFloatStateOf(0f) }
    var hadDetailDeterminateInRun by remember { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect {
        if (currentDetailProgressRatio != null) {
            lastProgressRatio = currentDetailProgressRatio
            hadDetailDeterminateInRun = true
        } else if (checking && liveProgress == null) {
            hadDetailDeterminateInRun = false
        }
    }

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
        state.lastCheckedAt != null && state.allInstalled.isNotEmpty() -> pluralStringResource(
            R.plurals.store_last_full_check_scanned,
            state.allInstalled.size,
            relTimeString(state.lastCheckedAt),
            state.allInstalled.size,
        )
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

    CandySheet(show = show, title = stringResource(R.string.store_check_details), onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxScrollHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. 检查状态概览卡（与主卡共享动效语言与实时进度条）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(cardBg, cardShape)
                        .border(CandyStroke.Hairline, cardBorderColor, cardShape),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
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
                                    .clip(RoundedCornerShape(CandyRadius.Inner))
                                    .background(statusBadgeBg),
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
                                    transitionSpec = { statusTextTransition(motion) },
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
                        AnimatedVisibility(
                            visible = isIncomplete && state.failedStores.isEmpty(),
                            enter = if (motion) {
                                expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
                            } else EnterTransition.None,
                            exit = if (motion) {
                                shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
                            } else ExitTransition.None,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .height(CandyStroke.Hairline)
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
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = checking,
                        enter = if (motion) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else EnterTransition.None,
                        exit = if (motion) fadeOut(tween(Motion.PRESS)) else ExitTransition.None,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 3.dp),
                        label = "storeCheckSheetBarVisibility",
                    ) {
                        if (activeProgress != null || hadDetailDeterminateInRun) {
                            val displayProgressRatio = currentDetailProgressRatio ?: lastProgressRatio
                            val ratio = animateFloatAsState(
                                targetValue = displayProgressRatio,
                                animationSpec = if (motion) tween(Motion.PROGRESS, easing = LinearEasing) else snap(),
                                label = "storeCheckSheetBar",
                            )
                            LinearProgressIndicator(
                                progress = { ratio.value },
                                modifier = Modifier.fillMaxWidth().height(2.dp),
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = null,
                                modifier = Modifier.fillMaxWidth().height(2.dp),
                            )
                        }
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
                            .background(cardBg, cardShape)
                            .border(CandyStroke.Hairline, cardBorderColor, cardShape),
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
                        AnimatedVisibility(
                            visible = isIncomplete && state.failedStores.isNotEmpty(),
                            enter = if (motion) {
                                expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
                            } else EnterTransition.None,
                            exit = if (motion) {
                                shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
                            } else ExitTransition.None,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .height(CandyStroke.Hairline)
                                        .background(dividerColor),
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

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .height(CandyStroke.Hairline)
                                .background(dividerColor),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(
                                    interactionSource = null,
                                    indication = androidx.compose.foundation.LocalIndication.current,
                                    role = Role.Button,
                                    onClick = onManageSources,
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_sliders_horizontal),
                                    contentDescription = null,
                                    tint = scheme.primaryVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.store_check_manage_sources),
                                    style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                                    color = scheme.primaryVariant,
                                )
                            }
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = scheme.onSurfaceContainerVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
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

            AnimatedVisibility(
                visible = state.downloadedCount > 0,
                enter = if (motion) {
                    expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
                } else EnterTransition.None,
                exit = if (motion) {
                    shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
                } else ExitTransition.None,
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
    val motionEnabled = rememberMotionEnabled()
    val scroll = rememberScrollState()
    LaunchedEffect(show) {
        if (show) scroll.scrollTo(0)
    }
    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = stringResource(R.string.sort_title),
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        val selectedFill = io.candy.tick.ui.common.sheetSelectedRowColor()
        val selectedAccent = io.candy.tick.ui.common.sheetSelectedAccentColor()
        val cardBg = io.candy.tick.ui.common.sheetCardColor()
        val dividerColor = io.candy.tick.ui.common.sheetDividerColor()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.65f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            top.yukonga.miuix.kmp.basic.Card(
                modifier = Modifier.fillMaxWidth(),
                colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = cardBg),
            ) {
                installedSortOptions.forEachIndexed { index, (optionMode, titleRes) ->
                    val isCurrent = mode == optionMode
                    val effectiveAscending = if (isCurrent) ascending else optionMode.defaultAscending
                    val direction = stringResource(if (effectiveAscending) R.string.sort_ascending else R.string.sort_descending)
                    val reverseAction = stringResource(if (effectiveAscending) R.string.sort_use_descending else R.string.sort_use_ascending)
                    val rowBg by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isCurrent) selectedFill else selectedFill.copy(alpha = 0f),
                        animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                        label = "storeSortRowBg",
                    )
                    val titleColor by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurface,
                        animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                        label = "storeSortTitleColor",
                    )
                    top.yukonga.miuix.kmp.basic.BasicComponent(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .background(rowBg)
                            .semantics(mergeDescendants = true) {
                                selected = isCurrent
                                if (isCurrent) {
                                    stateDescription = direction
                                    onClick(label = reverseAction, action = null)
                                }
                            },
                        title = stringResource(titleRes),
                        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = titleColor),
                        summary = installedSortSummary(optionMode, effectiveAscending),
                        endActions = {
                            var lastAscending by remember { mutableStateOf(effectiveAscending) }
                            androidx.compose.runtime.SideEffect { if (isCurrent) lastAscending = effectiveAscending }
                            AnimatedVisibility(
                                visible = isCurrent,
                                enter = if (motionEnabled) {
                                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                        scaleIn(tween(Motion.MICRO, easing = Motion.Decelerate), initialScale = 0.85f)
                                } else EnterTransition.None,
                                exit = if (motionEnabled) {
                                    fadeOut(tween(Motion.PRESS)) +
                                        androidx.compose.animation.scaleOut(tween(Motion.PRESS), targetScale = 0.85f)
                                } else ExitTransition.None,
                            ) {
                                val arrowRotation = androidx.compose.animation.core.animateFloatAsState(
                                    targetValue = if (lastAscending) 90f else -90f,
                                    animationSpec = if (motionEnabled) {
                                        tween(durationMillis = Motion.PANEL, easing = Motion.Decelerate)
                                    } else snap(),
                                    label = "storeSortArrowRotation",
                                )
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                                    contentDescription = null,
                                    tint = selectedAccent,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer { rotationZ = arrowRotation.value },
                                )
                            }
                        },
                        onClick = { onSelect(optionMode) },
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    )
                    if (index < installedSortOptions.lastIndex) {
                        top.yukonga.miuix.kmp.basic.HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = CandyStroke.Hairline,
                            color = dividerColor,
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.sort_direction_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** 商店「已安装」筛选弹层：与排序弹层同构（全量竖排 + 副标题说明 + 右侧精确数量 + 零横滑裁切）。 */
@Composable
internal fun StoreInstalledFilterSheet(
    show: Boolean,
    selected: AllInstalledFilter,
    allCount: Int,
    userCount: Int,
    systemCount: Int,
    headlessCount: Int,
    showHeadless: Boolean,
    onSelect: (AllInstalledFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val motionEnabled = rememberMotionEnabled()
    val scroll = rememberScrollState()
    LaunchedEffect(show) {
        if (show) scroll.scrollTo(0)
    }
    val entries = buildList {
        add(Triple(AllInstalledFilter.ALL, R.string.store_filter_all to R.string.store_filter_all_desc, allCount))
        add(Triple(AllInstalledFilter.USER, R.string.store_filter_user to R.string.store_filter_user_desc, userCount))
        add(Triple(AllInstalledFilter.SYSTEM, R.string.store_filter_system to R.string.store_filter_system_desc, systemCount))
        if (showHeadless) {
            add(Triple(AllInstalledFilter.HEADLESS, R.string.store_filter_headless to R.string.store_filter_headless_desc, headlessCount))
        }
    }
    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = stringResource(R.string.store_filter_title),
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        val selectedFill = io.candy.tick.ui.common.sheetSelectedRowColor()
        val selectedAccent = io.candy.tick.ui.common.sheetSelectedAccentColor()
        val cardBg = io.candy.tick.ui.common.sheetCardColor()
        val dividerColor = io.candy.tick.ui.common.sheetDividerColor()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.65f)
                .verticalScroll(scroll),
        ) {
            top.yukonga.miuix.kmp.basic.Card(
                modifier = Modifier.fillMaxWidth(),
                colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = cardBg),
            ) {
                entries.forEachIndexed { index, (filter, resPair, count) ->
                    val isCurrent = filter == selected
                    val rowBg by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isCurrent) selectedFill else selectedFill.copy(alpha = 0f),
                        animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                        label = "storeFilterRowBg",
                    )
                    val titleColor by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurface,
                        animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                        label = "storeFilterTitleColor",
                    )
                    top.yukonga.miuix.kmp.basic.BasicComponent(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .background(rowBg)
                            .semantics(mergeDescendants = true) {
                                this.selected = isCurrent
                            },
                        title = stringResource(resPair.first),
                        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = titleColor),
                        summary = stringResource(resPair.second),
                        endActions = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (count > 0) {
                                    Text(
                                        text = count.toString(),
                                        style = MiuixTheme.textStyles.footnote1.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurfaceContainerVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                Box(
                                    modifier = Modifier.size(20.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = isCurrent,
                                        enter = if (motionEnabled) {
                                            fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                                scaleIn(tween(Motion.MICRO, easing = Motion.Decelerate), initialScale = 0.85f)
                                        } else EnterTransition.None,
                                        exit = if (motionEnabled) {
                                            fadeOut(tween(Motion.PRESS)) +
                                                androidx.compose.animation.scaleOut(tween(Motion.PRESS), targetScale = 0.85f)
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
    }
}
