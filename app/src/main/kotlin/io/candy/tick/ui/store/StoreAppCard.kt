package io.candy.tick.ui.store

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.errorCode
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadFailure
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.ui.common.CandyIndication
import io.candy.tick.ui.common.DownloadProgress
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.collectPressTint
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.revealActionTransition
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LabelStrongStyle
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.util.CountFormat
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class AllInstalledFilter { ALL, USER, SYSTEM, HEADLESS }

@Composable
internal fun InstalledFilterBar(
    selected: AllInstalledFilter,
    selectedCount: Int,
    sortMode: io.candy.tick.data.model.InstalledAppSortMode,
    sortAscending: Boolean,
    onOpenFilter: () -> Unit,
    onOpenSort: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val pillShape = RoundedCornerShape(CandyRadius.Control)

    val isCustomFilter = selected != AllInstalledFilter.ALL
    val filterLabel = stringResource(
        when (selected) {
            AllInstalledFilter.ALL -> R.string.store_filter_all
            AllInstalledFilter.USER -> R.string.store_filter_user
            AllInstalledFilter.SYSTEM -> R.string.store_filter_system
            AllInstalledFilter.HEADLESS -> R.string.store_filter_headless
        },
    )
    val filterA11y = buildString {
        append(stringResource(R.string.store_filter_title))
        append(": ")
        append(filterLabel)
        if (selectedCount > 0) {
            append(", ")
            append(selectedCount)
        }
    }
    val filterPress = remember { MutableInteractionSource() }
    val filterPressAnim = remember { Animatable(0f) }
    LaunchedEffect(filterPress, motion) { collectPressTint(filterPress, filterPressAnim, animated = motion) {} }
    val filterBg by animateColorAsState(
        targetValue = if (isCustomFilter) scheme.primaryContainer else scheme.surfaceContainerHigh,
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "installedFilterBg",
    )
    val filterFg by animateColorAsState(
        targetValue = if (isCustomFilter) scheme.onPrimaryContainer else scheme.onBackgroundVariant,
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "installedFilterFg",
    )

    val isCustomSort = !(sortMode == io.candy.tick.data.model.InstalledAppSortMode.NAME && sortAscending)
    val sortShortLabel = stringResource(
        when (sortMode) {
            io.candy.tick.data.model.InstalledAppSortMode.NAME -> R.string.store_sort_name_short
            io.candy.tick.data.model.InstalledAppSortMode.UPDATED_AT -> R.string.store_sort_updated_short
            io.candy.tick.data.model.InstalledAppSortMode.INSTALLED_AT -> R.string.store_sort_installed_short
            io.candy.tick.data.model.InstalledAppSortMode.APK_SIZE -> R.string.store_sort_size_short
        },
    )
    val sortFullLabel = stringResource(
        when (sortMode) {
            io.candy.tick.data.model.InstalledAppSortMode.NAME -> R.string.store_sort_name
            io.candy.tick.data.model.InstalledAppSortMode.UPDATED_AT -> R.string.store_sort_updated
            io.candy.tick.data.model.InstalledAppSortMode.INSTALLED_AT -> R.string.store_sort_installed
            io.candy.tick.data.model.InstalledAppSortMode.APK_SIZE -> R.string.store_sort_size
        },
    )
    val sortDirLabel = stringResource(if (sortAscending) R.string.sort_ascending else R.string.sort_descending)
    val sortA11y = "${stringResource(R.string.sort_title)}: $sortFullLabel, $sortDirLabel"
    val sortPress = remember { MutableInteractionSource() }
    val sortPressAnim = remember { Animatable(0f) }
    LaunchedEffect(sortPress, motion) { collectPressTint(sortPress, sortPressAnim, animated = motion) {} }
    val sortBg by animateColorAsState(
        targetValue = if (isCustomSort) scheme.primaryContainer else scheme.surfaceContainerHigh,
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "installedSortBg",
    )
    val sortFg by animateColorAsState(
        targetValue = if (isCustomSort) scheme.onPrimaryContainer else scheme.onBackgroundVariant,
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "installedSortFg",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) { contentDescription = filterA11y }
                .clickable(
                    interactionSource = filterPress,
                    indication = null,
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClick = onOpenFilter,
                )
                // 在 48dp 热区内让胶囊略偏下（下 5dp + CardGap 10dp = 15dp，上 11dp + Tab 6dp = 17dp），消除上紧下松
                .padding(bottom = 5.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        val amount = filterPressAnim.value
                        val s = if (motion) 1f - 0.035f * amount else 1f
                        scaleX = s
                        scaleY = s
                        alpha = if (motion) 1f else 1f - 0.12f * amount
                    }
                    .clip(pillShape)
                    .background(filterBg)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = filterLabel,
                    style = LabelStrongStyle,
                    color = filterFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (selectedCount > 0) {
                    Text(
                        text = selectedCount.toString(),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = if (isCustomFilter) filterFg else scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Icon(
                    imageVector = androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = filterFg,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) { contentDescription = sortA11y }
                .clickable(
                    interactionSource = sortPress,
                    indication = null,
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClick = onOpenSort,
                )
                .padding(bottom = 5.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        val amount = sortPressAnim.value
                        val s = if (motion) 1f - 0.035f * amount else 1f
                        scaleX = s
                        scaleY = s
                        alpha = if (motion) 1f else 1f - 0.12f * amount
                    }
                    .clip(pillShape)
                    .background(sortBg)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val sortFlip by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (sortAscending) 180f else 0f,
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = if (motion) io.candy.tick.ui.common.Motion.PANEL else 0,
                        easing = io.candy.tick.ui.common.Motion.Decelerate,
                    ),
                    label = "storeSortIconFlip",
                )
                Icon(
                    imageVector = androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.ic_sort),
                    contentDescription = null,
                    tint = sortFg,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationX = sortFlip },
                )
                Text(
                    text = sortShortLabel,
                    style = LabelStrongStyle,
                    color = sortFg,
                    maxLines = 1,
                    softWrap = false,
                )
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

private enum class StoreCardActionTone { PRIMARY, TONAL, SECONDARY, STATUS_MUTED, STATUS_ACCENT }

/**
 * 卡片右侧统一变形胶囊（可点行动按钮 + 不可点状态胶囊共用同一物理外壳）：
 * - 状态切换时外壳常驻不销毁，底色/字色/描边实底平滑渐变、宽度平滑伸缩，仅内部文字轻淡切换；
 * - SECONDARY 态统一配 0.5dp outline 细边，与 TONAL 轻蓝边无缝衔接，并与无边的状态标签自然区分；
 * - 不可点状态（核对中 / 安装中）不挂 clickable，避免无障碍误报为按钮。
 */
@Composable
private fun StoreCardRightPill(
    text: String,
    tone: StoreCardActionTone,
    onClick: (() -> Unit)?,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val motion = rememberMotionEnabled()
    val shape = RoundedCornerShape(CandyRadius.Control)
    val colorSpec = if (motion) tween<Color>(Motion.PHASE, easing = Motion.Decelerate) else snap()
    val targetBg = when (tone) {
        StoreCardActionTone.PRIMARY -> scheme.primary
        StoreCardActionTone.TONAL, StoreCardActionTone.STATUS_ACCENT -> scheme.primaryContainer
        StoreCardActionTone.SECONDARY -> scheme.secondary
        StoreCardActionTone.STATUS_MUTED -> scheme.surfaceContainerHigh
    }
    val targetFg = when (tone) {
        StoreCardActionTone.PRIMARY -> scheme.onPrimary
        StoreCardActionTone.TONAL, StoreCardActionTone.STATUS_ACCENT -> scheme.onPrimaryContainer
        StoreCardActionTone.SECONDARY -> scheme.onSecondary
        StoreCardActionTone.STATUS_MUTED -> scheme.onSurfaceContainerVariant
    }
    val targetBorder = when (tone) {
        StoreCardActionTone.TONAL -> scheme.primary.copy(alpha = 0.28f)
        StoreCardActionTone.SECONDARY -> scheme.outline
        StoreCardActionTone.PRIMARY,
        StoreCardActionTone.STATUS_MUTED,
        StoreCardActionTone.STATUS_ACCENT,
        -> Color.Transparent
    }
    val bg by animateColorAsState(targetValue = targetBg, animationSpec = colorSpec, label = "storeCardPillBg")
    val fg by animateColorAsState(targetValue = targetFg, animationSpec = colorSpec, label = "storeCardPillFg")
    val border by animateColorAsState(targetValue = targetBorder, animationSpec = colorSpec, label = "storeCardPillBorder")
    val pressSrc = remember { MutableInteractionSource() }
    val indication = if (onClick != null && tone == StoreCardActionTone.PRIMARY && dark) {
        remember(motion) { CandyIndication(color = Color.Black, maxAlpha = 0.14f, animated = motion) }
    } else {
        LocalIndication.current
    }
    val isInteractive = onClick != null
    val horizontalPad = if (isInteractive) 14.dp else 12.dp
    val verticalPad = if (isInteractive) 7.dp else 6.dp
    Box(
        modifier = Modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = pressSrc,
                        indication = null,
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClick = onClick,
                    )
                } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(shape)
                .background(bg, shape)
                .border(CandyStroke.Hairline, border, shape)
                .then(if (onClick != null) Modifier.indication(pressSrc, indication) else Modifier)
                .animateContentSize(
                    animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
                )
                .padding(horizontal = horizontalPad, vertical = verticalPad),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = text to isInteractive,
                contentKey = { it.first },
                transitionSpec = { statusTextTransition(motion) },
                contentAlignment = Alignment.Center,
                label = "storeCardPillText",
            ) { (shownText, interactive) ->
                Text(
                    text = shownText,
                    style = if (interactive) {
                        MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold)
                    } else {
                        LabelStrongStyle
                    },
                    color = fg,
                    maxLines = 1,
                    softWrap = false,
                )
            }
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
    sortMeta: String? = null,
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
                        style = MiuixTheme.textStyles.title4,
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
                            style = LabelStrongStyle.copy(fontFeatureSettings = "tnum"),
                            color = if (needsReview) scheme.onSurfaceContainerVariant else scheme.primaryVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val bytes = (task as? StoreTaskState.Downloading)?.totalBytes?.takeIf { it > 0L } ?: release?.sizeBytes ?: 0L
                        val shownSizePart = if (!needsReview && bytes > 0L) " · ${CountFormat.formatBytes(bytes)}" else ""
                        val metaPart = if (!sortMeta.isNullOrBlank() && (shownSizePart.isEmpty() || !sortMeta.first().isDigit())) {
                            " · $sortMeta"
                        } else ""
                        Text(
                            text = sourceLabel + (if (needsReview) " · " + stringResource(R.string.store_pending_review) else shownSizePart) + metaPart,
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
                        val subParts = buildList {
                            add(row.local.versionName)
                            if (status != null) add(status)
                            if (!sortMeta.isNullOrBlank()) add(sortMeta)
                        }
                        Text(
                            text = subParts.joinToString(" · "),
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                var lastRightAction by remember { mutableStateOf(rightAction) }
                androidx.compose.runtime.SideEffect {
                    if (rightAction != StoreCardRightAction.None) lastRightAction = rightAction
                }
                AnimatedContent(
                    targetState = rightAction != StoreCardRightAction.None,
                    contentAlignment = Alignment.CenterEnd,
                    transitionSpec = {
                        if (motion) {
                            (fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith fadeOut(tween(Motion.PRESS)))
                                .using(SizeTransform(clip = false) { _, _ -> tween(Motion.PHASE, easing = Motion.Decelerate) })
                        } else {
                            (EnterTransition.None togetherWith ExitTransition.None).using(null)
                        }
                    },
                    label = "storeCardAction",
                ) { visible ->
                    if (!visible) return@AnimatedContent
                    val activeAction = if (rightAction != StoreCardRightAction.None) rightAction else lastRightAction
                    val isInteractiveCurrent = rightAction != StoreCardRightAction.None
                    when (activeAction) {
                        StoreCardRightAction.Downloading -> StoreCardRightPill(
                            text = stringResource(R.string.cancel),
                            tone = StoreCardActionTone.SECONDARY,
                            onClick = { if (isInteractiveCurrent) onCancel() },
                        )
                        StoreCardRightAction.Verifying -> StoreCardRightPill(
                            text = stringResource(R.string.store_verifying),
                            tone = StoreCardActionTone.STATUS_MUTED,
                            onClick = null,
                        )
                        StoreCardRightAction.Installing -> StoreCardRightPill(
                            text = stringResource(R.string.store_installing),
                            tone = StoreCardActionTone.STATUS_ACCENT,
                            onClick = null,
                        )
                        is StoreCardRightAction.Ready -> StoreCardRightPill(
                            text = stringResource(R.string.store_install_now),
                            tone = StoreCardActionTone.PRIMARY,
                            onClick = { if (isInteractiveCurrent) onInstallReady(activeAction.ready) },
                        )
                        is StoreCardRightAction.Failed -> StoreCardRightPill(
                            text = when {
                                activeAction.reason == StoreDownloadFailure.STORE_RESTRICTED -> stringResource(R.string.store_open_in_store)
                                activeAction.canSwitchSource -> stringResource(R.string.store_switch_source)
                                activeAction.reason == StoreDownloadFailure.SIGNATURE_MISMATCH -> stringResource(R.string.store_dismiss_error)
                                else -> stringResource(R.string.retry)
                            },
                            tone = StoreCardActionTone.SECONDARY,
                            onClick = {
                                if (!isInteractiveCurrent) return@StoreCardRightPill
                                when {
                                    activeAction.reason == StoreDownloadFailure.STORE_RESTRICTED -> onOpenInMarket(activeAction.storeId)
                                    activeAction.reason == StoreDownloadFailure.SIGNATURE_MISMATCH && !activeAction.canSwitchSource -> onDismissError()
                                    activeAction.canSwitchSource || activeAction.reason == StoreDownloadFailure.METERED_CONFIRMATION -> onCardClick()
                                    else -> onRetry()
                                }
                            },
                        )
                        StoreCardRightAction.Skipped -> StoreCardRightPill(
                            text = stringResource(R.string.store_unskip),
                            tone = StoreCardActionTone.SECONDARY,
                            onClick = { if (isInteractiveCurrent) onUnskip() },
                        )
                        is StoreCardRightAction.Update -> StoreCardRightPill(
                            text = stringResource(
                                if (activeAction.pendingRecheck) R.string.store_action_recheck_single else R.string.store_action_update,
                            ),
                            tone = if (activeAction.pendingRecheck) StoreCardActionTone.SECONDARY else StoreCardActionTone.TONAL,
                            onClick = {
                                if (!isInteractiveCurrent) return@StoreCardRightPill
                                if (activeAction.pendingRecheck) onCardClick() else onQuickUpdate()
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
                transitionSpec = {
                    if (initialState.first == StoreCardFooterPhase.NONE || targetState.first == StoreCardFooterPhase.NONE) {
                        revealActionTransition(
                            motion = motion,
                            entering = targetState.first != StoreCardFooterPhase.NONE,
                            clip = true,
                        )
                    } else {
                        downloadActionTransition(duration = phaseDuration, clip = true)
                    }
                },
                label = "storeCardFooter",
            ) { (phase, footerTask) ->
                when (phase) {
                    StoreCardFooterPhase.PROGRESS -> {
                        val dl = footerTask as? StoreTaskState.Downloading ?: return@AnimatedContent
                        Column(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(10.dp))
                            DownloadProgress(
                                progress = if (dl.resolving) null else dl.fraction,
                                bytesRead = dl.bytesRead,
                                totalBytes = dl.totalBytes,
                                resolving = dl.resolving,
                            )
                        }
                    }
                    StoreCardFooterPhase.WARNING_32BIT -> Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.store_32bit_warning),
                            style = MiuixTheme.textStyles.footnote1,
                            color = semantic.warning,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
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
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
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
