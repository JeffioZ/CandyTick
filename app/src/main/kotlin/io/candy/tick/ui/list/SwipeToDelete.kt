package io.candy.tick.ui.list

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalCandySemanticColors
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val PIN_THRESHOLD_FRACTION = 0.28f
private const val PIN_MAX_FRACTION = 0.44f
private const val DELETE_THRESHOLD_FRACTION = 0.36f
private const val DELETE_RESIST_START = 0.50f
private const val DELETE_MAX_FRACTION = 0.78f
private const val HORIZONTAL_ANGLE_RATIO = 1.25f

/**
 * 向末端滑动删除（36% 阈值或明确快甩，配 7s 撤销胶囊），向起始侧滑动置顶/取消置顶（28% 阈值 + 阻尼限幅）。
 * 方向锁在消费指针前完成：斜向纵滑直接放行给 LazyColumn 与下拉刷新，不吞手势；支持反悔急拉取消。
 */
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

    // 手势挂在固定的槽位，只有前景卡片移动。拖动直接写位移，松手后才交给回位/消散动画。
    val swipe = Modifier.pointerInput(direction) {
        val toLogical = if (direction == LayoutDirection.Ltr) 1f else -1f
        val touchSlop = viewConfiguration.touchSlop
        val deleteFlingVelocityPx = 750.dp.toPx()
        val deleteFlingMinDistancePx = 56.dp.toPx()
        val pinFlingVelocityPx = 650.dp.toPx()
        val pinFlingMinDistancePx = 44.dp.toPx()
        val cancelFlickVelocityPx = 150.dp.toPx()

        try {
            coroutineScope {
                var returnJob: Job? = null

                fun settle(deleting: Boolean = false, commit: (() -> Unit)? = null) {
                    if (committing || offsetX == 0f) return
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
                            if (!deleting) {
                                offsetX = 0f
                            }
                        } finally {
                            // 即使回位中条目离屏，已松手确认的动作也只提交一次。
                            if (commit != null) {
                                if (!deleting) offsetX = 0f
                                commit()
                                committing = deleting
                            }
                        }
                    }
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (committing) return@awaitEachGesture

                    val pointerId = down.id
                    val velocityTracker = VelocityTracker().apply {
                        addPointerInputChange(down)
                    }
                    var totalDx = 0f
                    var totalDy = 0f
                    var claimed = false
                    var hapticFired = false
                    var rawLogical = offsetX
                    var cancelled = false
                    var lastChange: PointerInputChange? = null

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        lastChange = change
                        if (!change.pressed) {
                            if (claimed) {
                                velocityTracker.addPointerInputChange(change)
                            }
                            break
                        }
                        if (change.isConsumed) {
                            cancelled = true
                            break
                        }

                        val delta = change.positionChange()
                        if (!claimed) {
                            totalDx += delta.x
                            totalDy += delta.y
                            val absX = abs(totalDx)
                            val absY = abs(totalDy)
                            if (absX < touchSlop && absY < touchSlop) {
                                velocityTracker.addPointerInputChange(change)
                                continue
                            }
                            if (absX > absY * HORIZONTAL_ANGLE_RATIO) {
                                claimed = true
                                returnJob?.cancel()
                                overThreshold = false
                                rawLogical = offsetX
                            } else {
                                // 纵向主导：不消费任何事件，直接交回 LazyColumn / PullToRefresh
                                return@awaitEachGesture
                            }
                        }

                        change.consume()
                        velocityTracker.addPointerInputChange(change)

                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val pinThreshold = w * PIN_THRESHOLD_FRACTION
                        val deleteThreshold = w * DELETE_THRESHOLD_FRACTION
                        val resistStart = w * DELETE_RESIST_START
                        val rawPinCap = pinThreshold + (w * PIN_MAX_FRACTION - pinThreshold) / 0.28f
                        val rawDeleteCap = resistStart + (w * DELETE_MAX_FRACTION - resistStart) / 0.35f
                        rawLogical = (rawLogical + delta.x * toLogical).coerceIn(-rawPinCap, rawDeleteCap)

                        offsetX = if (rawLogical < 0f) {
                            val absRaw = abs(rawLogical)
                            val eased = if (absRaw <= pinThreshold) {
                                absRaw
                            } else {
                                pinThreshold + (absRaw - pinThreshold) * 0.28f
                            }
                            -min(eased, w * PIN_MAX_FRACTION)
                        } else {
                            val eased = if (rawLogical <= resistStart) {
                                rawLogical
                            } else {
                                resistStart + (rawLogical - resistStart) * 0.35f
                            }
                            min(eased, w * DELETE_MAX_FRACTION)
                        }

                        val crossed = if (offsetX > 0f) {
                            offsetX > deleteThreshold
                        } else {
                            offsetX < -pinThreshold
                        }
                        if (crossed && !overThreshold) {
                            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            hapticFired = true
                        }
                        overThreshold = crossed
                    }

                    if (!claimed) return@awaitEachGesture
                    overThreshold = false

                    if (cancelled || lastChange == null) {
                        settle()
                        return@awaitEachGesture
                    }

                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val pinThreshold = w * PIN_THRESHOLD_FRACTION
                    val deleteThreshold = w * DELETE_THRESHOLD_FRACTION
                    val logicalVelocity = velocityTracker.calculateVelocity().x * toLogical

                    val shouldDelete =
                        (offsetX > deleteThreshold && logicalVelocity >= -cancelFlickVelocityPx) ||
                            (logicalVelocity > deleteFlingVelocityPx && offsetX > deleteFlingMinDistancePx)
                    val shouldPin =
                        (offsetX < -pinThreshold && logicalVelocity <= cancelFlickVelocityPx) ||
                            (logicalVelocity < -pinFlingVelocityPx && offsetX < -pinFlingMinDistancePx)

                    when {
                        shouldDelete -> {
                            if (!hapticFired) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            settle(deleting = true, commit = currentOnDelete)
                        }
                        shouldPin -> {
                            if (!hapticFired) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            settle(commit = currentOnPin)
                        }
                        else -> settle()
                    }
                }
            }
        } finally {
            overThreshold = false
            offsetX = 0f
        }
    }
    // 快速撤销兜底：若条目在 fadeOut 期间被撤销恢复而复用同一组合节点，超时后自动复原可见与可滑状态
    androidx.compose.runtime.LaunchedEffect(committing) {
        if (!committing) return@LaunchedEffect
        kotlinx.coroutines.delay(Motion.PHASE.toLong() + 120L)
        if (committing && dissolve.value < 0.99f) {
            offsetX = 0f
            dissolve.snapTo(1f)
            committing = false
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
                val labelStartPx = with(LocalDensity.current) { 52.dp.toPx() }
                val labelFullPx = with(LocalDensity.current) { 88.dp.toPx() }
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
                            style = io.candy.tick.ui.theme.SectionLabelStyle,
                            color = fgTint,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.graphicsLayer { alpha = labelAlpha },
                        )
                    }
                    Icon(
                        imageVector = ImageVector.vectorResource(
                            when {
                                movingRight -> R.drawable.ic_delete
                                pinned -> R.drawable.ic_pin_slash
                                else -> R.drawable.ic_pin
                            },
                        ),
                        contentDescription = null,
                        tint = fgTint,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                    if (movingRight && labelAlpha > 0.01f) {
                        Text(
                            text = actionText,
                            style = io.candy.tick.ui.theme.SectionLabelStyle,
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
