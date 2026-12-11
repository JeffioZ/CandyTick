package io.candy.tick.ui.list

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val sortOptions = listOf(
    SortMode.LAST_PUSH to R.string.sort_last_push,
    SortMode.UPDATABLE to R.string.sort_updatable,
    SortMode.ADDED to R.string.sort_added,
    SortMode.STATUS to R.string.sort_status,
    SortMode.NAME to R.string.sort_name,
)

@Composable
internal fun SortSheet(
    show: Boolean,
    current: SortOrder,
    updatableCount: Int,
    onSelect: (SortMode) -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val scroll = rememberScrollState()
    val motionEnabled = rememberMotionEnabled()
    CandyDialog(
        show = show,
        title = stringResource(R.string.sort_title),
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        val scheme = MiuixTheme.colorScheme
        val selectedFill = io.candy.tick.ui.common.sheetSelectedRowColor()
        val selectedAccent = io.candy.tick.ui.common.sheetSelectedAccentColor()
        val cardBg = io.candy.tick.ui.common.sheetCardColor()
        val dividerColor = io.candy.tick.ui.common.sheetDividerColor()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.65f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = cardBg),
            ) {
                sortOptions.forEachIndexed { index, (mode, title) ->
                    val isCurrent = current.mode == mode
                    val ascending = if (isCurrent) current.ascending else mode.defaultAscending
                    val direction = stringResource(if (ascending) R.string.sort_ascending else R.string.sort_descending)
                    val reverseAction = stringResource(if (ascending) R.string.sort_use_descending else R.string.sort_use_ascending)
                    val rowBg by animateColorAsState(
                        targetValue = if (isCurrent) selectedFill else selectedFill.copy(alpha = 0f),
                        animationSpec = if (motionEnabled) tween(Motion.MICRO) else androidx.compose.animation.core.snap(),
                        label = "sortRowBg",
                    )
                    val titleColor by animateColorAsState(
                        targetValue = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurface,
                        animationSpec = if (motionEnabled) tween(Motion.MICRO) else androidx.compose.animation.core.snap(),
                        label = "sortTitleColor",
                    )
                    BasicComponent(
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
                        title = stringResource(title),
                        titleColor = BasicComponentDefaults.titleColor(color = titleColor),
                        summary = sortSummary(mode, ascending, updatableCount),
                        endActions = {
                            var lastAscending by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(ascending) }
                            androidx.compose.runtime.SideEffect { if (isCurrent) lastAscending = ascending }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isCurrent,
                                enter = if (motionEnabled) {
                                    androidx.compose.animation.fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                        androidx.compose.animation.scaleIn(
                                            tween(Motion.MICRO, easing = Motion.Decelerate),
                                            initialScale = 0.85f,
                                        )
                                } else androidx.compose.animation.EnterTransition.None,
                                exit = if (motionEnabled) {
                                    androidx.compose.animation.fadeOut(tween(Motion.PRESS)) +
                                        androidx.compose.animation.scaleOut(tween(Motion.PRESS), targetScale = 0.85f)
                                } else androidx.compose.animation.ExitTransition.None,
                            ) {
                                val arrowRotation = animateFloatAsState(
                                    targetValue = if (lastAscending) 90f else -90f,
                                    animationSpec = if (motionEnabled) {
                                        tween(durationMillis = Motion.PANEL, easing = Motion.Decelerate)
                                    } else androidx.compose.animation.core.snap(),
                                    label = "sortArrowRotation",
                                )
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                                    contentDescription = null,
                                    tint = selectedAccent,
                                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = arrowRotation.value },
                                )
                            }
                        },
                        onClick = { onSelect(mode) },
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    )
                    if (index < sortOptions.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = io.candy.tick.ui.theme.CandyStroke.Hairline,
                            color = dividerColor,
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.sort_direction_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun sortSummary(mode: SortMode, ascending: Boolean, updatableCount: Int): String = when (mode) {
    SortMode.LAST_PUSH -> stringResource(if (ascending) R.string.sort_activity_oldest else R.string.sort_activity_newest)
    SortMode.ADDED -> stringResource(if (ascending) R.string.sort_added_oldest else R.string.sort_added_newest)
    SortMode.STATUS -> stringResource(if (ascending) R.string.sort_status_inactive else R.string.sort_status_active)
    SortMode.NAME -> stringResource(if (ascending) R.string.sort_name_az else R.string.sort_name_za)
    SortMode.UPDATABLE -> if (updatableCount == 0) {
        stringResource(R.string.sort_no_updates)
    } else {
        pluralStringResource(
            if (ascending) R.plurals.sort_updates_last else R.plurals.sort_updates_first,
            updatableCount, updatableCount,
        )
    }
}
