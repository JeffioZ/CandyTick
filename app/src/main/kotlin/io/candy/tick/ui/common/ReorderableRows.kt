package io.candy.tick.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.candy.tick.R
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalDarkTheme
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val ReorderRowBaseHeight = 52.dp

internal data class ReorderableRowItem(
    val id: String,
    val label: String,
    val muted: Boolean = false,
)

/**
 * 共享拖拽排序行列表：供「渠道优先级」浮层与「页签顺序」二级页共用。
 * - 按住右侧 48dp 六点把手直接上下拖动实时换位，松手弹簧落位并回写新顺序；
 * - 无障碍自动挂载「上移 / 下移」自定义动作；
 * - 可选绑定外层 [scrollState] + [viewportHeightPx] 在拖近边缘时自动滚动，
 *   并通过 [onDraggingChange] 通知外层列表锁滚动避免手势冲突。
 */
@Composable
internal fun ReorderableRowList(
    items: List<ReorderableRowItem>,
    onCommitOrder: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    rowHeight: Dp = ReorderRowBaseHeight,
    neutralRestingBadge: Boolean = true,
    useSheetDivider: Boolean = false,
    scrollState: ScrollState? = null,
    viewportHeightPx: Int = 0,
    onDraggingChange: (Boolean) -> Unit = {},
    rowTrailingTags: @Composable (item: ReorderableRowItem, index: Int) -> Unit = { _, _ -> },
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val motion = rememberMotionEnabled()

    val scaledRowHeight = rowHeight * density.fontScale.coerceIn(1f, 1.5f)
    val rowHeightPx = with(density) { scaledRowHeight.toPx() }
    val autoScrollZonePx = with(density) { 48.dp.toPx() }
    val autoScrollSpeedPxPerSec = with(density) { 480.dp.toPx() }

    val moveUpLabel = stringResource(R.string.store_priority_move_up)
    val moveDownLabel = stringResource(R.string.store_priority_move_down)

    val workingIds = remember { mutableStateListOf<String>().apply { addAll(items.map { it.id }) } }
    val itemMap = remember(items) { items.associateBy { it.id } }

    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var settlingId by remember { mutableStateOf<String?>(null) }
    val settleOffset = remember { Animatable(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    val latestCommitOrder by rememberUpdatedState(onCommitOrder)
    val latestCommittedIds by rememberUpdatedState(items.map { it.id })
    val latestMotion by rememberUpdatedState(motion)
    val latestOnDraggingChange by rememberUpdatedState(onDraggingChange)

    LaunchedEffect(items) {
        if (draggingId == null) {
            val next = items.map { it.id }
            if (workingIds.toList() != next) {
                workingIds.clear()
                workingIds.addAll(next)
            }
        }
    }

    LaunchedEffect(draggingId != null) {
        latestOnDraggingChange(draggingId != null)
    }

    DisposableEffect(Unit) {
        onDispose {
            latestOnDraggingChange(false)
        }
    }

    if (scrollState != null) {
        LaunchedEffect(draggingId, viewportHeightPx) {
            val activeId = draggingId ?: return@LaunchedEffect
            var lastNanos = 0L
            while (draggingId == activeId) {
                val frameNanos = withFrameNanos { it }
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    continue
                }
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos
                if (viewportHeightPx <= 0 || scrollState.maxValue <= 0) continue
                val curIdx = workingIds.indexOf(activeId)
                if (curIdx < 0) continue
                val centerInViewport = curIdx * rowHeightPx + rowHeightPx / 2f + dragOffsetY - scrollState.value
                val step = autoScrollSpeedPxPerSec * dt
                val delta = when {
                    centerInViewport < autoScrollZonePx && scrollState.value > 0 -> -step
                    centerInViewport > viewportHeightPx - autoScrollZonePx && scrollState.value < scrollState.maxValue -> step
                    else -> 0f
                }
                if (delta != 0f) {
                    val before = scrollState.value
                    val target = (before + delta.toInt()).coerceIn(0, scrollState.maxValue)
                    scrollState.scrollTo(target)
                    val scrolled = (scrollState.value - before).toFloat()
                    if (scrolled != 0f) {
                        dragOffsetY += scrolled
                        var idxNow = curIdx
                        while (dragOffsetY > rowHeightPx * 0.55f && idxNow < workingIds.lastIndex) {
                            workingIds.add(idxNow + 1, workingIds.removeAt(idxNow))
                            idxNow++
                            dragOffsetY -= rowHeightPx
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        }
                        while (dragOffsetY < -rowHeightPx * 0.55f && idxNow > 0) {
                            workingIds.add(idxNow - 1, workingIds.removeAt(idxNow))
                            idxNow--
                            dragOffsetY += rowHeightPx
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        }
                    }
                }
            }
        }
    }

    val dragRowShape = RoundedCornerShape(CandyRadius.Compact)
    val dividerColor = if (useSheetDivider) sheetDividerColor() else scheme.dividerLine

    Column(modifier = modifier.fillMaxWidth()) {
        workingIds.forEachIndexed { idx, id ->
            val item = itemMap[id] ?: return@forEachIndexed
            // 以 id 为 key：换位时保留同一 pointerInput 实例，防止拖动手势中途被取消
            key(id) {
                val isDragging = draggingId == id
                val isSettling = settlingId == id
                val prevIsDragging = idx > 0 && workingIds.getOrNull(idx - 1) == draggingId
                val colorSpec = if (motion) {
                    tween<Color>(if (isDragging) Motion.PRESS else Motion.MICRO, easing = Motion.Decelerate)
                } else snap()
                val floatSpec = if (motion) {
                    tween<Float>(if (isDragging) Motion.PRESS else Motion.MICRO, easing = Motion.Decelerate)
                } else snap()

                val rowBg by animateColorAsState(
                    targetValue = if (isDragging) scheme.primaryContainer else scheme.primaryContainer.copy(alpha = 0f),
                    animationSpec = colorSpec,
                    label = "reorderRowBg",
                )
                val rowBorder by animateColorAsState(
                    targetValue = if (isDragging) scheme.primary.copy(alpha = 0.30f) else scheme.primary.copy(alpha = 0f),
                    animationSpec = colorSpec,
                    label = "reorderRowBorder",
                )
                val dragShadowAlpha by animateFloatAsState(
                    targetValue = if (isDragging) (if (dark) 0.32f else 0.10f) else 0f,
                    animationSpec = floatSpec,
                    label = "reorderDragShadow",
                )
                val restingBadgeBg = if (neutralRestingBadge) scheme.surfaceContainerHigh else scheme.primaryContainer
                val restingBadgeFg = when {
                    neutralRestingBadge && item.muted -> scheme.disabledOnSecondaryVariant
                    neutralRestingBadge -> scheme.onSurfaceContainerVariant
                    else -> scheme.onPrimaryContainer
                }
                val badgeBg by animateColorAsState(
                    targetValue = if (isDragging) scheme.primary else restingBadgeBg,
                    animationSpec = colorSpec,
                    label = "reorderBadgeBg",
                )
                val badgeFg by animateColorAsState(
                    targetValue = if (isDragging) scheme.onPrimary else restingBadgeFg,
                    animationSpec = colorSpec,
                    label = "reorderBadgeFg",
                )
                val handleTint by animateColorAsState(
                    targetValue = if (isDragging) scheme.primaryVariant else scheme.onSurfaceContainerVariant,
                    animationSpec = colorSpec,
                    label = "reorderHandleTint",
                )

                if (idx > 0) {
                    HorizontalDivider(
                        modifier = Modifier
                            .padding(horizontal = 14.dp)
                            .graphicsLayer { alpha = if (isDragging || prevIsDragging) 0f else 1f },
                        thickness = CandyStroke.Hairline,
                        color = dividerColor,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(scaledRowHeight)
                        .semantics(mergeDescendants = true) {
                            val actions = buildList {
                                if (idx > 0) {
                                    add(
                                        CustomAccessibilityAction(moveUpLabel) {
                                            val cur = workingIds.indexOf(id)
                                            if (cur > 0) {
                                                workingIds.add(cur - 1, workingIds.removeAt(cur))
                                                latestCommitOrder(workingIds.toList())
                                                true
                                            } else false
                                        },
                                    )
                                }
                                if (idx < workingIds.lastIndex) {
                                    add(
                                        CustomAccessibilityAction(moveDownLabel) {
                                            val cur = workingIds.indexOf(id)
                                            if (cur in 0 until workingIds.lastIndex) {
                                                workingIds.add(cur + 1, workingIds.removeAt(cur))
                                                latestCommitOrder(workingIds.toList())
                                                true
                                            } else false
                                        },
                                    )
                                }
                            }
                            if (actions.isNotEmpty()) {
                                customActions = actions
                            }
                        }
                        .zIndex(if (isDragging || isSettling) 1f else 0f)
                        .graphicsLayer {
                            translationY = when {
                                isDragging -> dragOffsetY
                                isSettling -> settleOffset.value
                                else -> 0f
                            }
                        }
                        // 高亮块向内微缩 4dp×3dp，与外框保持同心圆角并避让 0.5dp 描边
                        .padding(horizontal = 4.dp, vertical = 3.dp)
                        .then(
                            if (dragShadowAlpha > 0.001f) {
                                Modifier.dropShadow(
                                    shape = dragRowShape,
                                    shadow = Shadow(
                                        radius = 6.dp,
                                        spread = 0.dp,
                                        color = Color.Black.copy(alpha = dragShadowAlpha),
                                        offset = DpOffset(0.dp, 2.dp),
                                    ),
                                )
                            } else Modifier,
                        )
                        .clip(dragRowShape)
                        .background(rowBg, dragRowShape)
                        .then(
                            if (rowBorder.alpha > 0.001f) {
                                Modifier.border(CandyStroke.Hairline, rowBorder, dragRowShape)
                            } else Modifier,
                        )
                        .padding(start = 10.dp, end = 0.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 24.dp, minHeight = 24.dp)
                            .squircleBackground(color = badgeBg, cornerRadius = CandyRadius.Badge)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = (idx + 1).toString(),
                            style = MiuixTheme.textStyles.footnote1.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = badgeFg,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = item.label,
                            style = MiuixTheme.textStyles.body1.copy(
                                fontWeight = if (isDragging) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (item.muted) scheme.onSurfaceContainerVariant else scheme.onSurfaceContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        rowTrailingTags(item, idx)
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .pointerInput(rowHeightPx) {
                                fun finishDrag() {
                                    val releaseOffset = dragOffsetY
                                    val nextOrder = workingIds.toList()
                                    if (latestMotion && kotlin.math.abs(releaseOffset) > 0.5f) {
                                        settleJob?.cancel()
                                        settlingId = id
                                        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            try {
                                                settleOffset.snapTo(releaseOffset)
                                                draggingId = null
                                                dragOffsetY = 0f
                                                if (nextOrder != latestCommittedIds) {
                                                    latestCommitOrder(nextOrder)
                                                }
                                                settleOffset.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(
                                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                                        stiffness = Motion.REORDER_STIFFNESS,
                                                        visibilityThreshold = 0.5f,
                                                    ),
                                                )
                                            } finally {
                                                if (settlingId == id) settlingId = null
                                            }
                                        }
                                    } else {
                                        draggingId = null
                                        dragOffsetY = 0f
                                        if (nextOrder != latestCommittedIds) {
                                            latestCommitOrder(nextOrder)
                                        }
                                    }
                                }
                                // 仅作用于右侧 48dp 专属把手：手指落下的第 0ms 立即浮起并给轻触觉反馈，
                                // 消除 detectVerticalDragGestures 等待 touchSlop (~8dp) 才响应的“摸不到”延迟。
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    settleJob?.cancel()
                                    settleJob = null
                                    settlingId = null
                                    draggingId = id
                                    dragOffsetY = 0f
                                    haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    try {
                                        verticalDrag(down.id) { change ->
                                            val dragAmount = change.positionChange().y
                                            if (dragAmount != 0f) {
                                                change.consume()
                                                if (draggingId != id) return@verticalDrag
                                                var curIdx = workingIds.indexOf(id)
                                                if (curIdx < 0) return@verticalDrag
                                                dragOffsetY += dragAmount
                                                while (dragOffsetY > rowHeightPx * 0.55f && curIdx < workingIds.lastIndex) {
                                                    workingIds.add(curIdx + 1, workingIds.removeAt(curIdx))
                                                    curIdx++
                                                    dragOffsetY -= rowHeightPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                                }
                                                while (dragOffsetY < -rowHeightPx * 0.55f && curIdx > 0) {
                                                    workingIds.add(curIdx - 1, workingIds.removeAt(curIdx))
                                                    curIdx--
                                                    dragOffsetY += rowHeightPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                                }
                                                // 严格限制在卡片首末行范围内（内侧已留 3dp 边距），避免浮起行越过卡片圆角边界被硬切
                                                val minY = -curIdx * rowHeightPx
                                                val maxY = (workingIds.lastIndex - curIdx) * rowHeightPx
                                                dragOffsetY = dragOffsetY.coerceIn(minY, maxY)
                                            }
                                        }
                                    } finally {
                                        finishDrag()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_drag_handle),
                            contentDescription = null,
                            tint = handleTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
