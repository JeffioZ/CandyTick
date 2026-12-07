package io.candy.tick.ui.store

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import io.candy.tick.ui.common.rememberAppIcon
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.errorCode
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadFailure
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.ui.common.CandyIndication
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.collectPressTint
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class AllInstalledFilter { ALL, USER, SYSTEM, HEADLESS }

@Composable
internal fun InstalledFilterBar(
    selected: AllInstalledFilter,
    allCount: Int,
    userCount: Int,
    systemCount: Int,
    headlessCount: Int,
    showHeadless: Boolean,
    onSelect: (AllInstalledFilter) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val haptic = LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val entries = buildList {
        add(Triple(AllInstalledFilter.ALL, stringResource(R.string.store_filter_all), allCount))
        add(Triple(AllInstalledFilter.USER, stringResource(R.string.store_filter_user), userCount))
        add(Triple(AllInstalledFilter.SYSTEM, stringResource(R.string.store_filter_system), systemCount))
        if (showHeadless) {
            add(Triple(AllInstalledFilter.HEADLESS, stringResource(R.string.store_filter_headless), headlessCount))
        }
    }
    // 筛选条横滑到边界后吃掉剩余水平位移与惯性，绝不冒泡给外层 HorizontalPager 导致误切页签（保留纵向给 LazyColumn）
    val blockPagerSwipe = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPostScroll(
                consumed: androidx.compose.ui.geometry.Offset,
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset = androidx.compose.ui.geometry.Offset(available.x, 0f)

            override suspend fun onPostFling(
                consumed: androidx.compose.ui.unit.Velocity,
                available: androidx.compose.ui.unit.Velocity,
            ): androidx.compose.ui.unit.Velocity = androidx.compose.ui.unit.Velocity(available.x, 0f)
        }
    }
    val edgeBg = scheme.background
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .nestedScroll(blockPagerSwipe)
            .drawWithContent {
                drawContent()
                val fadePx = 20.dp.toPx().coerceAtMost(size.width / 3f)
                if (fadePx > 0f) {
                    if (listState.canScrollBackward) {
                        drawRect(
                            brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                colors = listOf(edgeBg, edgeBg.copy(alpha = 0f)),
                                startX = 0f,
                                endX = fadePx,
                            ),
                            topLeft = androidx.compose.ui.geometry.Offset.Zero,
                            size = androidx.compose.ui.geometry.Size(fadePx, size.height),
                        )
                    }
                    if (listState.canScrollForward) {
                        drawRect(
                            brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                colors = listOf(edgeBg.copy(alpha = 0f), edgeBg),
                                startX = size.width - fadePx,
                                endX = size.width,
                            ),
                            topLeft = androidx.compose.ui.geometry.Offset(size.width - fadePx, 0f),
                            size = androidx.compose.ui.geometry.Size(fadePx, size.height),
                        )
                    }
                }
            },
    ) {
        androidx.compose.foundation.lazy.LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(entries.size, key = { entries[it].first.name }) { idx ->
                val (filter, label, count) = entries[idx]
                val isSelected = filter == selected
                val source = remember(filter) { MutableInteractionSource() }
                val press = remember(filter) { Animatable(0f) }
                LaunchedEffect(source) { collectPressTint(source, press) {} }
                val bg by animateColorAsState(
                    targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                    animationSpec = if (motion) tween(Motion.MICRO) else snap(),
                    label = "filterChipBg",
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onBackgroundVariant,
                    animationSpec = if (motion) tween(Motion.MICRO) else snap(),
                    label = "filterChipFg",
                )
                val shape = RoundedCornerShape(CandyRadius.Control)
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = isSelected,
                            interactionSource = source,
                            indication = null,
                            role = androidx.compose.ui.semantics.Role.Tab,
                            onClick = {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onSelect(filter)
                                    val info = listState.layoutInfo
                                    val item = info.visibleItemsInfo.firstOrNull { it.index == idx }
                                    val safeEdgePx = with(density) { 20.dp.roundToPx() }
                                    val delta = when {
                                        item == null -> null
                                        item.offset < info.viewportStartOffset + safeEdgePx ->
                                            (item.offset - (info.viewportStartOffset + safeEdgePx)).toFloat()
                                        item.offset + item.size > info.viewportEndOffset - safeEdgePx ->
                                            (item.offset + item.size - (info.viewportEndOffset - safeEdgePx)).toFloat()
                                        else -> 0f
                                    }
                                    scope.launch {
                                        if (delta == null) {
                                            if (motion) listState.animateScrollToItem(idx) else listState.scrollToItem(idx)
                                        } else if (delta != 0f) {
                                            if (motion) listState.animateScrollBy(delta) else listState.scrollBy(delta)
                                        }
                                    }
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .graphicsLayer {
                                val amount = press.value
                                val s = if (motion) 1f - 0.035f * amount else 1f
                                scaleX = s
                                scaleY = s
                                alpha = if (motion) 1f else 1f - 0.12f * amount
                            }
                            .clip(shape)
                            .background(bg)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = label,
                            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                            color = fg,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (count > 0) {
                            Text(
                                text = count.toString(),
                                style = MiuixTheme.textStyles.footnote2.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (isSelected) fg else scheme.onSurfaceContainerVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface StoreCardRightAction {
    data object Downloading : StoreCardRightAction
    data object Verifying : StoreCardRightAction
    data object Installing : StoreCardRightAction
    data class Ready(val ready: StoreTaskState.ReadyToInstall) : StoreCardRightAction
    data class Failed(
        val reason: StoreDownloadFailure,
        val storeId: String,
        val canSwitchSource: Boolean,
    ) : StoreCardRightAction
    data object Skipped : StoreCardRightAction
    data class Update(val pendingRecheck: Boolean) : StoreCardRightAction
    data object None : StoreCardRightAction

    val phaseKey: Any
        get() = when (this) {
            is Ready -> "ready"
            is Failed -> "failed:${reason.name}:$canSwitchSource"
            is Update -> "update:$pendingRecheck"
            else -> this
        }
}

private enum class StoreCardFooterPhase {
    PROGRESS, WARNING_32BIT, FAILED, NONE,
}

private enum class StoreCardActionTone { PRIMARY, TONAL, SECONDARY }

/** 卡片内紧凑行动按钮：外层补足 48×48dp 触控热区，内层统一 36dp 视觉高与 12dp 圆角。 */
@Composable
private fun StoreCardActionButton(
    text: String,
    tone: StoreCardActionTone,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val shape = RoundedCornerShape(CandyRadius.Control)
    val pressSrc = remember { MutableInteractionSource() }
    val bg = when {
        !enabled && tone == StoreCardActionTone.PRIMARY -> scheme.disabledPrimaryButton
        !enabled -> scheme.disabledSecondary
        tone == StoreCardActionTone.PRIMARY -> scheme.primary
        tone == StoreCardActionTone.TONAL -> scheme.primaryContainer
        else -> scheme.secondary
    }
    val fg = when {
        !enabled && tone == StoreCardActionTone.PRIMARY -> scheme.disabledOnPrimaryButton
        !enabled -> scheme.disabledOnSecondary
        tone == StoreCardActionTone.PRIMARY -> scheme.onPrimary
        tone == StoreCardActionTone.TONAL -> scheme.onPrimaryContainer
        else -> scheme.onSecondary
    }
    val borderColor = if (enabled && tone == StoreCardActionTone.TONAL) scheme.primary.copy(alpha = 0.28f) else null
    val indication = if (enabled && tone == StoreCardActionTone.PRIMARY && dark) {
        remember { CandyIndication(color = Color.Black, maxAlpha = 0.14f) }
    } else {
        LocalIndication.current
    }
    Box(
        modifier = Modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clickable(
                enabled = enabled,
                interactionSource = pressSrc,
                indication = null,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(shape)
                .background(bg, shape)
                .then(if (borderColor != null) Modifier.border(CandyStroke.Hairline, borderColor, shape) else Modifier)
                .indication(pressSrc, indication)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun StoreCardStatusPill(
    text: String,
    accent: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier.heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(CandyRadius.Control))
                .background(if (accent) scheme.primaryContainer else scheme.surfaceContainerHigh)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                color = if (accent) scheme.onPrimaryContainer else scheme.onSurfaceContainerVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun StoreAppCard(
    row: StoreUpdateRowItem,
    onCardClick: () -> Unit,
    onCardLongClick: () -> Unit,
    onQuickUpdate: () -> Unit,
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
    val semantic = LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val pkg = row.local.packageName
    val icon = rememberAppIcon(pkg)
    val task = row.recommendedTask
    val rightAction = when (task) {
        is StoreTaskState.Downloading -> StoreCardRightAction.Downloading
        is StoreTaskState.Verifying -> StoreCardRightAction.Verifying
        is StoreTaskState.Installing -> StoreCardRightAction.Installing
        is StoreTaskState.ReadyToInstall -> StoreCardRightAction.Ready(task)
        is StoreTaskState.Failed -> StoreCardRightAction.Failed(
            reason = task.reason,
            storeId = task.storeId,
            canSwitchSource = task.reason == StoreDownloadFailure.SIGNATURE_MISMATCH && row.best != null,
        )
        null -> when {
            row.isSkipped -> StoreCardRightAction.Skipped
            row.best != null -> StoreCardRightAction.Update(pendingRecheck = row.hasPendingCandidate)
            else -> StoreCardRightAction.None
        }
    }
    val footerPhase = when (task) {
        is StoreTaskState.Downloading -> StoreCardFooterPhase.PROGRESS
        is StoreTaskState.ReadyToInstall -> if (task.is32BitWarning) StoreCardFooterPhase.WARNING_32BIT else StoreCardFooterPhase.NONE
        is StoreTaskState.Failed -> StoreCardFooterPhase.FAILED
        else -> StoreCardFooterPhase.NONE
    }
    val phaseDuration = if (motion) Motion.PHASE else 0
    PressableCard(
        onClick = onCardClick,
        onLongClick = onCardLongClick,
        onLongClickLabel = stringResource(R.string.action_copy_item, stringResource(R.string.copy_label_package_name)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                StoreAppIconSlot(icon = icon, size = 44.dp, corner = 12.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = row.local.displayName,
                        style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                            style = MiuixTheme.textStyles.footnote1.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (needsReview) scheme.onSurfaceContainerVariant else scheme.primaryVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val bytes = (task as? StoreTaskState.Downloading)?.totalBytes?.takeIf { it > 0 } ?: release?.sizeBytes ?: 0L
                        val sizePart = if (bytes > 0L) " · ${Formatter.formatShortFileSize(context, bytes)}" else ""
                        Text(
                            text = sourceLabel + if (needsReview) " · " + stringResource(R.string.store_pending_review) else sizePart,
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        val status = when {
                            row.isSkipped && row.skippedThrough != null ->
                                stringResource(R.string.store_skipped_status)
                            row.update?.candidates?.isNotEmpty() == true && row.best == null ->
                                stringResource(R.string.store_signature_incompatible_status)
                            row.sourceChecks.values.any { it?.pending == true } ->
                                stringResource(R.string.store_pending_review)
                            else -> null
                        }
                        Text(
                            text = if (status == null) row.local.versionName else "${row.local.versionName} · $status",
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                AnimatedContent(
                    targetState = rightAction,
                    contentKey = { it.phaseKey },
                    contentAlignment = Alignment.CenterEnd,
                    transitionSpec = {
                        if (motion) {
                            (fadeIn(tween(Motion.PANEL, delayMillis = 100, easing = Motion.Decelerate)) +
                                scaleIn(tween(Motion.PANEL, delayMillis = 100, easing = Motion.Decelerate), initialScale = 0.95f))
                                .togetherWith(fadeOut(tween(110)))
                                .using(SizeTransform(clip = false) { _, _ -> tween(240, easing = Motion.Decelerate) })
                        } else {
                            (EnterTransition.None togetherWith ExitTransition.None).using(null)
                        }
                    },
                    label = "storeCardAction",
                ) { shown ->
                    val isCurrent = shown.phaseKey == rightAction.phaseKey
                    when (shown) {
                        StoreCardRightAction.Downloading -> StoreCardActionButton(
                            text = stringResource(R.string.cancel),
                            tone = StoreCardActionTone.SECONDARY,
                            enabled = isCurrent,
                            onClick = { if (isCurrent) onCancel() },
                        )
                        StoreCardRightAction.Verifying -> StoreCardStatusPill(
                            text = stringResource(R.string.store_verifying),
                            accent = false,
                        )
                        StoreCardRightAction.Installing -> StoreCardStatusPill(
                            text = stringResource(R.string.store_installing),
                            accent = true,
                        )
                        is StoreCardRightAction.Ready -> StoreCardActionButton(
                            text = stringResource(R.string.store_install_now),
                            tone = StoreCardActionTone.PRIMARY,
                            enabled = isCurrent,
                            onClick = { if (isCurrent) onInstallReady(shown.ready) },
                        )
                        is StoreCardRightAction.Failed -> StoreCardActionButton(
                            text = when {
                                shown.reason == StoreDownloadFailure.STORE_RESTRICTED -> stringResource(R.string.store_open_in_store)
                                shown.canSwitchSource -> stringResource(R.string.store_switch_source)
                                shown.reason == StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_dismiss_error)
                                else -> stringResource(R.string.retry)
                            },
                            tone = StoreCardActionTone.SECONDARY,
                            enabled = isCurrent,
                            onClick = {
                                if (!isCurrent) return@StoreCardActionButton
                                when {
                                    shown.reason == StoreDownloadFailure.STORE_RESTRICTED -> onOpenInMarket(shown.storeId)
                                    shown.reason == StoreDownloadFailure.SIGNATURE_MISMATCH && !shown.canSwitchSource -> onDismissError()
                                    shown.canSwitchSource || shown.reason == StoreDownloadFailure.METERED_CONFIRMATION -> onCardClick()
                                    else -> onRetry()
                                }
                            },
                        )
                        StoreCardRightAction.Skipped -> StoreCardActionButton(
                            text = stringResource(R.string.store_unskip),
                            tone = StoreCardActionTone.SECONDARY,
                            enabled = isCurrent,
                            onClick = { if (isCurrent) onUnskip() },
                        )
                        is StoreCardRightAction.Update -> StoreCardActionButton(
                            text = stringResource(
                                if (shown.pendingRecheck) R.string.store_action_recheck_single else R.string.store_action_update,
                            ),
                            tone = if (shown.pendingRecheck) StoreCardActionTone.SECONDARY else StoreCardActionTone.TONAL,
                            enabled = isCurrent,
                            onClick = {
                                if (!isCurrent) return@StoreCardActionButton
                                if (shown.pendingRecheck) onCardClick() else onQuickUpdate()
                            },
                        )
                        StoreCardRightAction.None -> Unit
                    }
                }
            }

            AnimatedContent(
                targetState = footerPhase to task,
                contentKey = { (phase, currentTask) ->
                    if (phase == StoreCardFooterPhase.FAILED) phase to (currentTask as? StoreTaskState.Failed)?.reason
                    else phase
                },
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = { downloadActionTransition(duration = phaseDuration, clip = true) },
                label = "storeCardFooter",
            ) { (phase, footerTask) ->
                when (phase) {
                    StoreCardFooterPhase.PROGRESS -> {
                        val dl = footerTask as? StoreTaskState.Downloading ?: return@AnimatedContent
                        Column(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(10.dp))
                            val fraction = if (dl.resolving) null else dl.fraction
                            if (fraction != null) {
                                val smoothProgress by animateFloatAsState(
                                    targetValue = fraction.coerceIn(0f, 1f),
                                    animationSpec = tween(if (motion) Motion.PROGRESS else 0, easing = LinearEasing),
                                    label = "storeCardProgress",
                                )
                                LinearProgressIndicator(progress = smoothProgress, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(progress = null, modifier = Modifier.fillMaxWidth())
                            }
                            Spacer(Modifier.height(4.dp))
                            val resolving = dl.resolving
                            var showResolvingHint by remember { mutableStateOf(false) }
                            LaunchedEffect(resolving) {
                                if (resolving) {
                                    kotlinx.coroutines.delay(350L)
                                    showResolvingHint = true
                                } else {
                                    showResolvingHint = false
                                }
                            }
                            val progressMode = when {
                                resolving && showResolvingHint -> "resolving"
                                !resolving && dl.totalBytes > 0L -> "bytes"
                                else -> "starting"
                            }
                            val progressLabel = when (progressMode) {
                                "resolving" -> stringResource(R.string.store_resolving_download)
                                "bytes" -> "${Formatter.formatShortFileSize(context, dl.bytesRead)} / ${Formatter.formatShortFileSize(context, dl.totalBytes)}"
                                else -> stringResource(R.string.download_in_progress)
                            }
                            AnimatedContent(
                                targetState = progressMode to progressLabel,
                                contentKey = { (mode, _) -> mode },
                                transitionSpec = { statusTextTransition(motion) },
                                modifier = Modifier.fillMaxWidth(),
                                label = "storeCardProgressLabel",
                            ) { (_, label) ->
                                Text(
                                    text = label,
                                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.onSurfaceContainerVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    StoreCardFooterPhase.WARNING_32BIT -> Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.store_32bit_warning),
                            style = MiuixTheme.textStyles.footnote1,
                            color = semantic.warning,
                        )
                    }
                    StoreCardFooterPhase.FAILED -> {
                        val failed = footerTask as? StoreTaskState.Failed ?: return@AnimatedContent
                        Column(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(8.dp))
                            val storeName = StoreCatalog.descriptorOf(failed.storeId)?.let { stringResource(it.nameRes) } ?: failed.storeId
                            val baseMsg = when (failed.reason) {
                                StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_err_signature_mismatch, storeName)
                                StoreDownloadFailure.STORE_RESTRICTED -> stringResource(R.string.store_err_download_restricted, storeName)
                                StoreDownloadFailure.VERIFY_HASH -> stringResource(R.string.store_err_verify_hash)
                                StoreDownloadFailure.VERIFY_ARCHIVE -> stringResource(R.string.store_err_verify_archive)
                                StoreDownloadFailure.INSTALL_FAILED -> stringResource(R.string.store_err_install_failed)
                                StoreDownloadFailure.BUNDLE_INSTALLER_REQUIRED -> stringResource(R.string.bundle_installer_required)
                                StoreDownloadFailure.METERED_CONFIRMATION -> stringResource(R.string.store_confirm_final_size)
                                StoreDownloadFailure.NETWORK -> stringResource(if (failed.error == io.candy.tick.data.SourceError.StorageFull) R.string.err_storage_full else R.string.store_err_download_failed)
                            }
                            val msg = Feedback.withErrorCode(baseMsg, failed.errorCode ?: failed.error?.errorCode)
                            Text(
                                text = msg,
                                style = MiuixTheme.textStyles.footnote1,
                                color = semantic.error,
                            )
                        }
                    }
                    // 零高满宽占位：收起时仅纵向收缩高度，避免宽度同步缩零导致进度条被横向裁切
                    StoreCardFooterPhase.NONE -> Spacer(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
