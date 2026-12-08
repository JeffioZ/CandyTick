package io.candy.tick.ui.list

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import io.candy.tick.R
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalCandySemanticColors

/** 向末端滑动删除，向起始侧滑动置顶或取消置顶；松手时以卡片宽度的 42% 为阈值。 */
@Composable
fun SwipeToDelete(
    onDelete: () -> Unit,
    onPin: () -> Unit,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    content: @Composable (Modifier) -> Unit,
) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var overThreshold by remember { mutableStateOf(false) }
    // 删除消散进度：1=常态；删除时轻缩淡出到 0（克制工具风，无粒子特效）
    val dissolve = remember { Animatable(1f) }
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val direction = LocalLayoutDirection.current
    // 减弱动态（系统动画=0）：删除消散瞬时完成（reduced-motion 尊重）
    val motionEnabled by rememberUpdatedState(io.candy.tick.ui.common.rememberMotionEnabled())
    // 手势块持有创建时的闭包（key 不变不重启）：不桥接最新值的话，
    // togglePin 会拿到置顶前的旧条目快照，导致「无法取消置顶」
    val currentOnDelete by rememberUpdatedState(onDelete)
    val currentOnPin by rememberUpdatedState(onPin)
    var committing by remember { mutableStateOf(false) }
    // 读屏动作标签（pinned 变化触发重组，标签随状态切换）
    val pinActionLabel = stringResource(if (pinned) R.string.action_unpin else R.string.action_pin)
    val removeActionLabel = stringResource(R.string.action_remove)

    // 手势挂在固定的槽位，只有前景卡片移动。拖动直接写位移，松手后才交给回位动画。
    val swipe = Modifier.pointerInput(direction) {
        val claimPx = 16.dp.toPx()
        val toLogical = if (direction == LayoutDirection.Ltr) 1f else -1f
        try {
            coroutineScope {
                var returnJob: Job? = null
                var ignoreGesture = false
                var dragClaimed = false
                var dragTotal = 0f

                fun settle(deleting: Boolean = false, commit: (() -> Unit)? = null) {
                    if (ignoreGesture || committing || offsetX == 0f) return
                    committing = commit != null
                    returnJob = launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            if (motionEnabled) {
                                if (deleting) {
                                    // 删除：卡停在松手位置原地轻缩淡出——不回位，与手势方向一致且利落收尾
                                    dissolve.animateTo(0f, tween(Motion.PHASE, easing = Motion.Decelerate))
                                } else {
                                    animate(
                                        initialValue = offsetX,
                                        targetValue = 0f,
                                        animationSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                                    ) { value, _ -> offsetX = value }
                                }
                            } else if (deleting) {
                                dissolve.snapTo(0f)
                            }
                            offsetX = 0f
                        } finally {
                            // 即使回位中条目离屏，已松手确认的动作也只提交一次。
                            if (commit != null) {
                                offsetX = 0f
                                commit()
                                committing = deleting
                            }
                        }
                    }
                }

                detectHorizontalDragGestures(
                    onDragStart = {
                        ignoreGesture = committing
                        if (!ignoreGesture) returnJob?.cancel()
                        dragClaimed = false
                        dragTotal = 0f
                        overThreshold = false
                    },
                    onHorizontalDrag = { change, physicalDelta ->
                        if (ignoreGesture) return@detectHorizontalDragGestures
                        val delta = physicalDelta * toLogical
                        if (!dragClaimed) {
                            dragTotal += delta
                            if (abs(dragTotal) < claimPx) return@detectHorizontalDragGestures
                            dragClaimed = true
                        }
                        change.consume()
                        val limit = size.width * 1.2f
                        offsetX = (offsetX + delta).coerceIn(-limit, limit)
                        val crossed = abs(offsetX) > size.width * 0.42f
                        if (crossed && !overThreshold) {
                            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        }
                        overThreshold = crossed
                    },
                    onDragEnd = {
                        overThreshold = false
                        val threshold = size.width * 0.42f
                        when {
                            dragClaimed && offsetX > threshold -> settle(deleting = true, commit = currentOnDelete)
                            dragClaimed && offsetX < -threshold -> settle(commit = currentOnPin)
                            else -> settle()
                        }
                    },
                    onDragCancel = {
                        overThreshold = false
                        settle()
                    },
                )
            }
        } finally {
            overThreshold = false
            offsetX = 0f
        }
    }
    Box(modifier = modifier.then(swipe)) {
        // 单层方向驱动背景：右滑露出删除（图标在左侧露出区），左滑露出置顶（右侧）
        val revealedSide by remember { derivedStateOf { offsetX.roundToInt().compareTo(0) } }
        if (revealedSide != 0) {
            val movingRight = revealedSide > 0
            val iconScale by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (overThreshold) 1.18f else 1f,
                animationSpec = tween(if (motionEnabled) Motion.MICRO else 0, easing = Motion.Decelerate),
                label = "swipeIconScale",
            )
            val semantic = LocalCandySemanticColors.current
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = dissolve.value }
                    .squircleSurface(
                        color = when {
                            movingRight -> semantic.errorContainer
                            pinned -> scheme.surfaceContainerHigh
                            else -> scheme.primaryContainer
                        },
                        cornerRadius = CandyRadius.Card,
                    ),
                contentAlignment = if (movingRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                val fgTint = when {
                    movingRight -> semantic.error
                    pinned -> scheme.onBackgroundVariant
                    else -> scheme.onPrimaryContainer
                }
                val actionText = stringResource(
                    when {
                        movingRight -> R.string.swipe_delete
                        pinned -> R.string.swipe_unpin
                        else -> R.string.swipe_pin
                    },
                )
                val labelStartPx = with(LocalDensity.current) { 76.dp.toPx() }
                val labelFullPx = with(LocalDensity.current) { 120.dp.toPx() }
                val labelAlpha = ((abs(offsetX) - labelStartPx) / (labelFullPx - labelStartPx)).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.padding(
                        start = if (movingRight) 22.dp else 0.dp,
                        end = if (movingRight) 0.dp else 22.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!movingRight && labelAlpha > 0.01f) {
                        Text(
                            text = actionText,
                            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold),
                            color = fgTint,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.graphicsLayer { alpha = labelAlpha },
                        )
                    }
                    Icon(
                        imageVector = ImageVector.vectorResource(if (movingRight) R.drawable.ic_delete else R.drawable.ic_pin),
                        contentDescription = null,
                        tint = fgTint,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                            .rotate(if (!movingRight && pinned) 45f else 0f),
                    )
                    if (movingRight && labelAlpha > 0.01f) {
                        Text(
                            text = actionText,
                            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold),
                            color = fgTint,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.graphicsLayer { alpha = labelAlpha },
                        )
                    }
                }
            }
        }
        // 上层：内容随手势横移（负向 = 置顶方向）；删除时克制轻缩淡出
        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .graphicsLayer {
                    val d = dissolve.value
                    alpha = d
                    scaleX = 0.92f + 0.08f * d
                    scaleY = 0.92f + 0.08f * d
                },
        ) {
            content(Modifier.semantics {
                customActions = buildList {
                    add(CustomAccessibilityAction(pinActionLabel) {
                        if (committing) false else { currentOnPin(); true }
                    })
                    add(CustomAccessibilityAction(removeActionLabel) {
                        if (committing) false else { currentOnDelete(); true }
                    })
                }
            })
        }
    }
}
