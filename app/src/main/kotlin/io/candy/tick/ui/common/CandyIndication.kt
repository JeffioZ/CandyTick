package io.candy.tick.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.theme.LocalDarkTheme
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.interfaces.HoldDownInteraction
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * App 标准按压反馈的 indication 形态，挂在主题根部的 LocalIndication 上，供走默认
 * indication 的组件使用（miuix Button、BasicComponent 等）。与 [rememberRowPressTint]
 * 共用 [collectPressTint] 的时间线：按下即显、松手保持 80ms、150ms 淡出。
 *
 * 以 [color] 的半透明染色画在内容之下：表面是什么底色都等效于「向 [color] 染色」，
 * 文字与图标不被压暗。底色画在 clickable 之后的组件不会显示它；这类组件
 * （[PressIconButton] 等）都自绘染色。
 */
@Immutable
class CandyIndication(
    private val color: Color,
    private val maxAlpha: Float = PRESS_TINT_LIGHT,
    private val animated: Boolean = true,
    private val insetX: Dp = 0.dp,
    private val insetY: Dp = 0.dp,
    private val cornerRadius: Dp = 0.dp,
    private val holdMillis: Long = Motion.PRESS.toLong(),
    private val fadeOutMillis: Int = Motion.MICRO,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        Node(interactionSource, color, maxAlpha, animated, insetX, insetY, cornerRadius, holdMillis, fadeOutMillis)

    override fun hashCode(): Int {
        var result = color.hashCode()
        result = 31 * result + maxAlpha.hashCode()
        result = 31 * result + animated.hashCode()
        result = 31 * result + insetX.hashCode()
        result = 31 * result + insetY.hashCode()
        result = 31 * result + cornerRadius.hashCode()
        result = 31 * result + holdMillis.hashCode()
        result = 31 * result + fadeOutMillis
        return result
    }

    override fun equals(other: Any?): Boolean =
        other is CandyIndication &&
            other.color == color &&
            other.maxAlpha == maxAlpha &&
            other.animated == animated &&
            other.insetX == insetX &&
            other.insetY == insetY &&
            other.cornerRadius == cornerRadius &&
            other.holdMillis == holdMillis &&
            other.fadeOutMillis == fadeOutMillis

    private class Node(
        private val source: InteractionSource,
        private val color: Color,
        private val maxAlpha: Float,
        private val animated: Boolean,
        private val insetX: Dp,
        private val insetY: Dp,
        private val cornerRadius: Dp,
        private val holdMillis: Long,
        private val fadeOutMillis: Int,
    ) : Modifier.Node(),
        DrawModifierNode {
        private var amount = Animatable(0f)
        private var focused by mutableStateOf(false)

        override fun onAttach() {
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                collectPressTint(
                    source = HoldAsPress(source),
                    amount = amount,
                    animated = animated,
                    holdMillis = holdMillis,
                    fadeOutMillis = fadeOutMillis,
                ) { focused = it }
            }
        }

        override fun onDetach() {
            amount = Animatable(0f)
            focused = false
        }

        override fun ContentDrawScope.draw() {
            // 键盘/方向键聚焦时常显：库组件自身没有焦点环，这是它们唯一的焦点指示
            val strength = if (focused) 1f else amount.value
            if (strength > 0f) {
                val ix = insetX.toPx()
                val iy = insetY.toPx()
                val r = cornerRadius.toPx()
                if (ix > 0f || iy > 0f || r > 0f) {
                    val w = (size.width - ix * 2f).coerceAtLeast(0f)
                    val h = (size.height - iy * 2f).coerceAtLeast(0f)
                    if (w > 0f && h > 0f) {
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(ix, iy),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(r, r),
                            alpha = maxAlpha * strength,
                        )
                    }
                } else {
                    drawRect(color, alpha = maxAlpha * strength)
                }
            }
            drawContent()
        }
    }
}

/**
 * 原地展开/收起触发行专用的即时退场按压反馈：松手保留一帧确认后即以 150ms 平滑淡出（去掉 80ms 驻留），
 * 避免与紧邻展开的面板/加载占位块黏连出「慢半拍」观感，同时保持顺滑退场节奏。
 */
@Composable
internal fun rememberImmediatePressIndication(): CandyIndication {
    val color = MiuixTheme.colorScheme.onBackground
    val dark = LocalDarkTheme.current
    val motionEnabled = rememberMotionEnabled()
    return remember(color, dark, motionEnabled) {
        CandyIndication(
            color = color,
            maxAlpha = pressTint(dark),
            animated = motionEnabled,
            holdMillis = 0L,
        )
    }
}

/**
 * 卡内次级平铺行专用的内缩圆角按压反馈（绘制层内缩，不缩减 48dp 触控热区）。
 */
@Composable
internal fun rememberInsetRowIndication(
    cornerRadius: Dp,
    insetX: Dp = 4.dp,
    insetY: Dp = 3.dp,
): CandyIndication {
    val color = MiuixTheme.colorScheme.onBackground
    val dark = LocalDarkTheme.current
    val motionEnabled = rememberMotionEnabled()
    return remember(color, dark, motionEnabled, insetX, insetY, cornerRadius) {
        CandyIndication(
            color = color,
            maxAlpha = pressTint(dark),
            animated = motionEnabled,
            insetX = insetX,
            insetY = insetY,
            cornerRadius = cornerRadius,
        )
    }
}

/**
 * miuix 的长按保持（HoldDown）折算成普通按压，走同一条反馈时间线；其余交互（含焦点）
 * 原样透传——[collectPressTint] 靠焦点交互决定键盘聚焦时是否常显。
 */
private class HoldAsPress(private val delegate: InteractionSource) : InteractionSource {
    override val interactions: Flow<Interaction> = delegate.interactions.map { interaction ->
        when (interaction) {
            is PressInteraction -> interaction
            is HoldDownInteraction.HoldDown -> PressInteraction.Press(Offset.Zero)
            is HoldDownInteraction.Release -> PressInteraction.Release(PressInteraction.Press(Offset.Zero))
            else -> interaction
        }
    }
}
