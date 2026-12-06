package io.candy.tick.ui.store

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.vectorResource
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
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class StoreMoreSnapshot(
    val activeTab: StoreFilterTab,
    val hasEnabledStores: Boolean,
    val updateAllCount: Int,
    val downloadingCount: Int,
    val ignorableCount: Int,
    val skippedCount: Int,
)

@Composable
internal fun StoreMoreSheet(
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
internal fun StoreCheckSummaryCard(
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
internal fun StoreCheckDetailsSheet(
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

    var cachedBytes by remember { mutableLongStateOf(state.downloadedCacheBytes) }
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
