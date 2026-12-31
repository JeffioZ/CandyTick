package io.candy.tick.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.anim.DecelerateEasing
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import top.yukonga.miuix.kmp.utils.pressable
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Immutable
data class CandyFilterChipItem<T>(
    val key: T,
    val label: String,
    val count: Int? = null,
)

/**
 * 保留 48dp 最小触控热区，但对外仅上报紧贴视觉边的布局高度，
 * 避免透明热区叠加列表间距导致筛选栏上下视觉间距不对称。
 */
private fun Modifier.compactChipTouchHeight(visualMinHeight: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val minTouchPx = 48.dp.roundToPx()
    val desiredPx = if (placeable.height <= minTouchPx) visualMinHeight.roundToPx() else placeable.height
    val layoutHeight = desiredPx.coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(placeable.width, layoutHeight) {
        placeable.placeRelative(0, (layoutHeight - placeable.height) / 2)
    }
}

/**
 * 动态收敛筛选胶囊栏：
 * - 当可选项不超过 1 项（如「可更新」与「未读」皆为 0）时自动平滑收起，退场期间冻结最后可见项避免闪烁；
 * - 外层保留完整 48dp 触控热区、内层按视觉边折算 32dp 净高，确保上下视觉间距严格对称；
 * - 未选中胶囊采用 L1 表面色 + 0.5dp 轮廓描边，深浅色对比度清晰不融底；
 * - 按压采用 Miuix 原生 SinkFeedback 下沉 + CircleShape 裁切波纹，数字变化采用 tnum 交叉淡化。
 */
@Composable
fun <T> CandyFilterChipBar(
    items: List<CandyFilterChipItem<T>>,
    selectedKey: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    motionEnabled: Boolean = true,
) {
    val visible = items.size > 1
    var lastVisibleItems by remember { mutableStateOf(items) }
    if (visible) {
        lastVisibleItems = items
    }
    val renderItems = if (visible) items else lastVisibleItems

    val decelerate = remember { DecelerateEasing() }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (motionEnabled) {
            expandVertically(
                animationSpec = tween(220, easing = decelerate),
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(180, easing = decelerate))
        } else {
            EnterTransition.None
        },
        exit = if (motionEnabled) {
            shrinkVertically(
                animationSpec = tween(220, easing = decelerate),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(tween(180, easing = decelerate))
        } else {
            ExitTransition.None
        },
        label = "candyFilterChipBar",
    ) {
        val scrollState = rememberScrollState()
        val scheme = MiuixTheme.colorScheme
        val canScrollLeft by remember { androidx.compose.runtime.derivedStateOf { scrollState.value > 0 } }
        val canScrollRight by remember {
            androidx.compose.runtime.derivedStateOf {
                val max = scrollState.maxValue
                max in 1 until Int.MAX_VALUE && scrollState.value < max
            }
        }
        val hasOverflow by remember {
            androidx.compose.runtime.derivedStateOf {
                scrollState.maxValue in 1 until Int.MAX_VALUE
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (hasOverflow) {
                        Modifier
                            .graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                val featherPx = 20.dp.toPx().coerceAtMost(size.width * 0.25f)
                                if (canScrollLeft && featherPx > 0f) {
                                    drawRect(
                                        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, Color.Black),
                                            startX = 0f,
                                            endX = featherPx,
                                        ),
                                        topLeft = androidx.compose.ui.geometry.Offset.Zero,
                                        size = androidx.compose.ui.geometry.Size(featherPx, size.height),
                                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                                    )
                                }
                                if (canScrollRight && featherPx > 0f) {
                                    val startX = (size.width - featherPx).coerceAtLeast(0f)
                                    drawRect(
                                        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                            colors = listOf(Color.Black, Color.Transparent),
                                            startX = startX,
                                            endX = size.width,
                                        ),
                                        topLeft = androidx.compose.ui.geometry.Offset(startX, 0f),
                                        size = androidx.compose.ui.geometry.Size(featherPx, size.height),
                                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                                    )
                                }
                            }
                    } else {
                        Modifier
                    },
                )
                .overScrollHorizontal(isEnabled = { motionEnabled })
                .scrollEndHaptic()
                .horizontalScroll(scrollState, overscrollEffect = null)
                .padding(contentPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (item in renderItems) {
                androidx.compose.runtime.key(item.key) {
                    val isSelected = item.key == selectedKey
                    val bg by animateColorAsState(
                        targetValue = if (isSelected) scheme.primary else scheme.surfaceContainer,
                        animationSpec = tween(if (motionEnabled) 150 else 0),
                        label = "filterChipBg",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) scheme.onPrimary else scheme.onSurfaceContainer,
                        animationSpec = tween(if (motionEnabled) 150 else 0),
                        label = "filterChipFg",
                    )
                    val borderColor by animateColorAsState(
                        targetValue = if (isSelected) Color.Transparent else scheme.outline,
                        animationSpec = tween(if (motionEnabled) 150 else 0),
                        label = "filterChipBorder",
                    )
                    val pressSrc = remember(item.key) { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .compactChipTouchHeight(32.dp)
                            .heightIn(min = 48.dp)
                            .semantics { selected = isSelected }
                            .clickable(
                                interactionSource = pressSrc,
                                indication = null,
                                role = Role.Tab,
                            ) { onSelect(item.key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .then(if (motionEnabled) Modifier.pressable(pressSrc, SinkFeedback()) else Modifier)
                                .clip(CircleShape)
                                .background(bg)
                                .border(BorderStroke(0.5.dp, borderColor), CircleShape)
                                .indication(pressSrc, LocalIndication.current)
                                .animateContentSize(animationSpec = tween(if (motionEnabled) 150 else 0))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.label,
                                    color = fg,
                                    style = MiuixTheme.textStyles.footnote1.copy(
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                                val count = item.count
                                if (count != null) {
                                    AnimatedContent(
                                        targetState = count,
                                        transitionSpec = {
                                            if (motionEnabled) {
                                                fadeIn(tween(120)) togetherWith fadeOut(tween(100))
                                            } else {
                                                EnterTransition.None togetherWith ExitTransition.None
                                            }
                                        },
                                        label = "filterChipCount",
                                    ) { shownCount ->
                                        Text(
                                            text = shownCount.toString(),
                                            color = fg.copy(alpha = if (isSelected) 0.9f else 0.72f),
                                            style = MiuixTheme.textStyles.footnote1.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
