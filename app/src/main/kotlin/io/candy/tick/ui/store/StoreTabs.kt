package io.candy.tick.ui.store

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.collectPressTint
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TabInset = 3.dp
private val TabTrackRadius = CandyRadius.Control
private val TabTrackShape = RoundedCornerShape(TabTrackRadius)
private val TabThumbRadius = TabTrackRadius - TabInset
private val TabThumbShape = RoundedCornerShape(TabThumbRadius)

internal data class StoreTabItem(
    val label: String,
    val count: Int,
    val icon: Int? = null,
)

/**
 * 与详情页 [io.candy.tick.ui.detail.DetailTabs] 统一风格的 3 槽滑动页签：
 * 接收外部共享时钟 [position]，让滑块与下方列表行同拍横向落位；计数变化带等宽微滚动效。
 */
@Composable
internal fun StoreTabs(
    selected: StoreFilterTab,
    position: State<Float>,
    items: List<StoreTabItem>,
    onSelect: (StoreFilterTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val trackColor = if (dark) scheme.surfaceContainer else scheme.surfaceContainerHigh
    val thumbColor = if (dark) scheme.surfaceContainerHighest else scheme.surface
    val borderColor = scheme.outline
    val motion = rememberMotionEnabled()
    val tabs = StoreFilterTab.entries

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(trackColor, TabTrackShape)
            .border(CandyStroke.Hairline, borderColor, TabTrackShape)
            .padding(horizontal = TabInset),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val count = tabs.size
                    if (count <= 0) return@drawBehind
                    val tabWidth = size.width / count
                    val start = tabWidth * position.value
                    val left = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start - tabWidth
                    val inset = TabInset.toPx()
                    val thumbTopLeft = Offset(left, inset)
                    val thumbSize = Size(tabWidth, size.height - 2 * inset)
                    val corner = CornerRadius(TabThumbRadius.toPx())
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = thumbTopLeft,
                        size = thumbSize,
                        cornerRadius = corner,
                    )
                    val strokePx = CandyStroke.Hairline.toPx()
                    val halfStroke = strokePx / 2f
                    val strokeCorner = CornerRadius((corner.x - halfStroke).coerceAtLeast(0f))
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(thumbTopLeft.x + halfStroke, thumbTopLeft.y + halfStroke),
                        size = Size((thumbSize.width - strokePx).coerceAtLeast(0f), (thumbSize.height - strokePx).coerceAtLeast(0f)),
                        cornerRadius = strokeCorner,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
                    )
                }
                .selectableGroup(),
        ) {
            tabs.forEachIndexed { idx, tab ->
                val isSelected = tab == selected
                val source = remember { MutableInteractionSource() }
                val press = remember { Animatable(0f) }
                var focused by remember { mutableStateOf(false) }
                LaunchedEffect(source, motion) { collectPressTint(source, press, animated = motion) { focused = it } }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = isSelected,
                            interactionSource = source,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            if (!isSelected) {
                                onSelect(tab)
                            }
                        }
                        .padding(vertical = TabInset)
                        .then(
                            if (focused && androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Keyboard) {
                                Modifier.border(CandyStroke.Focus, scheme.primaryVariant, TabThumbShape)
                            } else Modifier,
                        )
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val item = items.getOrNull(idx)
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) scheme.onSurface else scheme.onBackgroundVariant,
                        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
                        label = "storeTabFg",
                    )
                    val labelStyle = MiuixTheme.textStyles.body2.copy(
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.graphicsLayer {
                            val amount = press.value
                            scaleX = if (motion) 1f - 0.035f * amount else 1f
                            scaleY = scaleX
                            alpha = if (motion) 1f else 1f - 0.12f * amount
                        },
                    ) {
                        if (item?.icon != null) {
                            Icon(
                                imageVector = ImageVector.vectorResource(item.icon),
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = item?.label.orEmpty(),
                            color = textColor,
                            style = labelStyle,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val count = item?.count ?: 0
                        AnimatedVisibility(
                            visible = count > 0,
                            enter = if (motion) {
                                fadeIn(tween(Motion.MICRO)) + expandHorizontally(tween(Motion.MICRO), clip = false)
                            } else EnterTransition.None,
                            exit = if (motion) {
                                fadeOut(tween(Motion.MICRO)) + shrinkHorizontally(tween(Motion.MICRO), clip = false)
                            } else ExitTransition.None,
                        ) {
                            var lastCount by remember { mutableIntStateOf(count.coerceAtLeast(1)) }
                            androidx.compose.runtime.SideEffect { if (count > 0) lastCount = count }
                            val displayCount = if (count > 0) count else lastCount
                            AnimatedContent(
                                targetState = displayCount,
                                transitionSpec = {
                                    if (motion) {
                                        val dir = if (targetState >= initialState) 1 else -1
                                        (fadeIn(tween(Motion.MICRO)) + slideInVertically(tween(Motion.MICRO, easing = Motion.Decelerate)) { dir * it / 4 }) togetherWith
                                            (fadeOut(tween(Motion.PRESS)) + slideOutVertically(tween(Motion.PRESS)) { -dir * it / 4 })
                                    } else {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    }.using(
                                        SizeTransform(clip = false) { _, _ ->
                                            if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                                        },
                                    )
                                },
                                label = "storeTabCount",
                            ) { shownCount ->
                                Text(
                                    text = shownCount.toString(),
                                    color = textColor,
                                    style = labelStyle.copy(fontFeatureSettings = "tnum"),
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
}
