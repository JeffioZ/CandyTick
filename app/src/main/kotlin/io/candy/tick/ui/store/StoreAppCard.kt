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
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.collectPressTint
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LabelStrongStyle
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
    val motion = rememberMotionEnabled()
    val indication = if (enabled && tone == StoreCardActionTone.PRIMARY && dark) {
        remember(motion) { CandyIndication(color = Color.Black, maxAlpha = 0.14f, animated = motion) }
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
                style = LabelStrongStyle,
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
                        val bytes = (task as? StoreTaskState.Downloading)?.totalBytes?.takeIf { it > 0 } ?: release?.sizeBytes ?: 0L
                        val shownSizePart = if (!needsReview && bytes > 0L) " · ${Formatter.formatShortFileSize(context, bytes)}" else ""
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
                AnimatedContent(
                    targetState = rightAction,
                    contentKey = { it.phaseKey },
                    contentAlignment = Alignment.CenterEnd,
                    transitionSpec = {
                        if (motion) {
                            (fadeIn(tween(Motion.MICRO, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate)) +
                                scaleIn(tween(Motion.PHASE, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate), initialScale = 0.94f))
                                .togetherWith(fadeOut(tween(Motion.PRESS)))
                                .using(SizeTransform(clip = false) { _, _ -> tween(Motion.PHASE, easing = Motion.Decelerate) })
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
