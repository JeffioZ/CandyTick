package io.candy.tick.ui.store

import kotlinx.coroutines.launch

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.candy.tick.R
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.SecondaryButton
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import io.candy.tick.ui.common.sheetCardBorderColor
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PriorityRowHeight = 52.dp

/**
 * 轻量「渠道优先级」拖动排序浮层：
 * - 仅展示当前已开启渠道，不破坏设置主列表的固定顺序；
 * - 按住右侧把手直接上下拖动实时换位，松手回写 [StorePreferences.enabledStores]。
 */
@Composable
internal fun StorePrioritySheet(
    show: Boolean,
    enabledStores: List<String>,
    isCustomized: Boolean,
    onDismiss: () -> Unit,
    onCommitOrder: (List<String>) -> Unit,
    onResetDefault: (List<String>) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scaledRowHeight = PriorityRowHeight * density.fontScale.coerceIn(1f, 1.5f)
    val rowHeightPx = with(density) { scaledRowHeight.toPx() }
    val edgeSlackPx = with(density) { 6.dp.toPx() }
    val motion = io.candy.tick.ui.common.rememberMotionEnabled()
    val moveUpLabel = stringResource(R.string.store_priority_move_up)
    val moveDownLabel = stringResource(R.string.store_priority_move_down)
    val resetToast = stringResource(R.string.store_priority_reset_toast)

    val items = remember { mutableStateListOf<String>().apply { addAll(enabledStores) } }
    val defaultOrder = remember(enabledStores) { StoreCatalog.sortByDefaultPriority(enabledStores) }
    val canReset = isCustomized || (items.isNotEmpty() && items.toList() != defaultOrder)
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val latestCommitOrder by rememberUpdatedState(onCommitOrder)
    val latestEnabledStores by rememberUpdatedState(enabledStores)
    val latestMotion by rememberUpdatedState(motion)

    LaunchedEffect(show, enabledStores) {
        if (show && draggingId == null) {
            items.clear()
            items.addAll(enabledStores)
        }
    }

    CandySheet(
        show = show,
        title = stringResource(R.string.store_priority_title),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.store_priority_desc),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            val listShape = RoundedCornerShape(CandyRadius.Control)
            val dragRowShape = RoundedCornerShape(CandyRadius.Compact)
            val scrollState = rememberScrollState()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var viewportHeightPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
            val autoScrollZonePx = with(density) { 48.dp.toPx() }
            val autoScrollSpeedPxPerSec = with(density) { 480.dp.toPx() }
            var settlingId by remember { mutableStateOf<String?>(null) }
            val settleOffset = remember { androidx.compose.animation.core.Animatable(0f) }
            var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

            LaunchedEffect(draggingId) {
                val activeId = draggingId ?: return@LaunchedEffect
                var lastNanos = 0L
                while (draggingId == activeId) {
                    val frameNanos = androidx.compose.runtime.withFrameNanos { it }
                    if (lastNanos == 0L) {
                        lastNanos = frameNanos
                        continue
                    }
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    lastNanos = frameNanos
                    if (viewportHeightPx <= 0 || scrollState.maxValue <= 0) continue
                    val curIdx = items.indexOf(activeId)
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
                            while (dragOffsetY > rowHeightPx * 0.55f && idxNow < items.lastIndex) {
                                items.add(idxNow + 1, items.removeAt(idxNow))
                                idxNow++
                                dragOffsetY -= rowHeightPx
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            }
                            while (dragOffsetY < -rowHeightPx * 0.55f && idxNow > 0) {
                                items.add(idxNow - 1, items.removeAt(idxNow))
                                idxNow--
                                dragOffsetY += rowHeightPx
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .onSizeChanged { viewportHeightPx = it.height }
                    .clip(listShape)
                    .background(sheetCardColor(), listShape)
                    .border(CandyStroke.Hairline, sheetCardBorderColor(), listShape)
                    .verticalScroll(scrollState, enabled = draggingId == null),
            ) {
                items.forEachIndexed { idx, storeId ->
                    // 必须以 storeId 为 key：换位时保留同一 pointerInput 实例，防止拖动手势中途被取消卡住
                    key(storeId) {
                        val isDragging = draggingId == storeId
                        val isSettling = settlingId == storeId
                        val prevIsDragging = idx > 0 && items.getOrNull(idx - 1) == draggingId
                        val desc = StoreCatalog.descriptorOf(storeId)
                        val label = desc?.let { stringResource(it.nameRes) } ?: storeId
                        val colorSpec = if (motion) tween<androidx.compose.ui.graphics.Color>(io.candy.tick.ui.common.Motion.MICRO) else androidx.compose.animation.core.snap()
                        val rowBg by animateColorAsState(
                            targetValue = if (isDragging) scheme.primaryContainer else scheme.primaryContainer.copy(alpha = 0f),
                            animationSpec = colorSpec,
                            label = "priorityRowBg",
                        )
                        val rowBorder by animateColorAsState(
                            targetValue = if (isDragging) scheme.primary.copy(alpha = 0.30f) else scheme.primary.copy(alpha = 0f),
                            animationSpec = colorSpec,
                            label = "priorityRowBorder",
                        )
                        val dark = LocalDarkTheme.current
                        val dragShadowAlpha by androidx.compose.animation.core.animateFloatAsState(
                            targetValue = if (isDragging) (if (dark) 0.32f else 0.10f) else 0f,
                            animationSpec = if (motion) tween(io.candy.tick.ui.common.Motion.MICRO) else androidx.compose.animation.core.snap(),
                            label = "priorityDragShadow",
                        )
                        val badgeBg by animateColorAsState(
                            targetValue = if (isDragging) scheme.primary else scheme.primaryContainer,
                            animationSpec = colorSpec,
                            label = "priorityBadgeBg",
                        )
                        val badgeFg by animateColorAsState(
                            targetValue = if (isDragging) scheme.onPrimary else scheme.onPrimaryContainer,
                            animationSpec = colorSpec,
                            label = "priorityBadgeFg",
                        )
                        val handleTint by animateColorAsState(
                            targetValue = if (isDragging) scheme.primaryVariant else scheme.onSurfaceContainerVariant,
                            animationSpec = colorSpec,
                            label = "priorityHandleTint",
                        )
                        if (idx > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(CandyStroke.Hairline)
                                    .graphicsLayer { alpha = if (isDragging || prevIsDragging) 0f else 1f }
                                    .background(sheetDividerColor()),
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
                                                    val cur = items.indexOf(storeId)
                                                    if (cur > 0) {
                                                        items.add(cur - 1, items.removeAt(cur))
                                                        latestCommitOrder(items.toList())
                                                        true
                                                    } else false
                                                },
                                            )
                                        }
                                        if (idx < items.lastIndex) {
                                            add(
                                                CustomAccessibilityAction(moveDownLabel) {
                                                    val cur = items.indexOf(storeId)
                                                    if (cur in 0 until items.lastIndex) {
                                                        items.add(cur + 1, items.removeAt(cur))
                                                        latestCommitOrder(items.toList())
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
                                // 高亮块向内微缩 4dp×3dp，与 12dp 外框走 12-4=8dp 同心圆角并避让外层 0.5dp 描边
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
                                    .clip(RoundedCornerShape(CandyRadius.Badge))
                                    .background(badgeBg)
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
                            Text(
                                text = label,
                                style = MiuixTheme.textStyles.body1.copy(
                                    fontWeight = if (isDragging) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = scheme.onSurfaceContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .pointerInput(Unit) {
                                        fun finishDrag() {
                                            val releaseOffset = dragOffsetY
                                            val nextOrder = items.toList()
                                            if (latestMotion && kotlin.math.abs(releaseOffset) > 0.5f) {
                                                settleJob?.cancel()
                                                settlingId = storeId
                                                settleJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                                    try {
                                                        settleOffset.snapTo(releaseOffset)
                                                        draggingId = null
                                                        dragOffsetY = 0f
                                                        if (nextOrder != latestEnabledStores) {
                                                            latestCommitOrder(nextOrder)
                                                        }
                                                        settleOffset.animateTo(
                                                            targetValue = 0f,
                                                            animationSpec = androidx.compose.animation.core.spring(
                                                                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                                                                stiffness = io.candy.tick.ui.common.Motion.REORDER_STIFFNESS,
                                                                visibilityThreshold = 0.5f,
                                                            ),
                                                        )
                                                    } finally {
                                                        if (settlingId == storeId) settlingId = null
                                                    }
                                                }
                                            } else {
                                                draggingId = null
                                                dragOffsetY = 0f
                                                if (nextOrder != latestEnabledStores) {
                                                    latestCommitOrder(nextOrder)
                                                }
                                            }
                                        }
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                settleJob?.cancel()
                                                settleJob = null
                                                settlingId = null
                                                draggingId = storeId
                                                dragOffsetY = 0f
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                if (draggingId != storeId) return@detectVerticalDragGestures
                                                var curIdx = items.indexOf(storeId)
                                                if (curIdx < 0) return@detectVerticalDragGestures
                                                dragOffsetY += dragAmount
                                                while (dragOffsetY > rowHeightPx * 0.55f && curIdx < items.lastIndex) {
                                                    items.add(curIdx + 1, items.removeAt(curIdx))
                                                    curIdx++
                                                    dragOffsetY -= rowHeightPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                                }
                                                while (dragOffsetY < -rowHeightPx * 0.55f && curIdx > 0) {
                                                    items.add(curIdx - 1, items.removeAt(curIdx))
                                                    curIdx--
                                                    dragOffsetY += rowHeightPx
                                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                                }
                                                val minY = -curIdx * rowHeightPx - edgeSlackPx
                                                val maxY = (items.lastIndex - curIdx) * rowHeightPx + edgeSlackPx
                                                dragOffsetY = dragOffsetY.coerceIn(minY, maxY)
                                            },
                                            onDragEnd = ::finishDrag,
                                            onDragCancel = ::finishDrag,
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                DragHandleGlyph(
                                    color = handleTint,
                                )
                            }
                        }
                    }
                }
            }
            SecondaryButton(
                text = stringResource(R.string.store_priority_reset_default),
                enabled = canReset && draggingId == null,
                onClick = {
                    items.clear()
                    items.addAll(defaultOrder)
                    onResetDefault(defaultOrder)
                    Feedback.show(resetToast)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DragHandleGlyph(color: androidx.compose.ui.graphics.Color) {
    Canvas(modifier = Modifier.size(width = 18.dp, height = 14.dp)) {
        val stroke = 1.8.dp.toPx()
        val ys = listOf(stroke / 2f, size.height / 2f, size.height - stroke / 2f)
        for (y in ys) {
            drawLine(
                color = color,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}
