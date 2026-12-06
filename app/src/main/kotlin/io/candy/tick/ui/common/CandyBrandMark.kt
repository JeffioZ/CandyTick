package io.candy.tick.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.data.model.AppIconMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

// 极简节拍环（Minimal Cadence Ring）方案 A 色板，与 ic_launcher_{bg,fg}_{light,dark}.xml 严格对齐
private val IconBgLightTop = Color(0xFFFAFBFD)
private val IconBgLightBottom = Color(0xFFE6ECF5)
private val IconGlowLight = Color(0x0F2558D4)
private val IconRingLight = Color(0xFF2558D4)
private val IconCoreLight = Color(0xFF1A3E99)

private val IconBgDarkTop = Color(0xFF1A2130)
private val IconBgDarkBottom = Color(0xFF0E121B)
private val IconGlowDark = Color(0x246B96FF)
private val IconRingDark = Color(0xFF6B96FF)
private val IconCoreDark = Color(0xFFB5CEFF)

/**
 * CandyTick 极简节拍环品牌符号（单一矢量源）。
 * 默认跟随当前主题色（含浅/深色与 Android 12+ 动态取色），小尺寸（<= 24dp）自动启用光学补偿几何。
 */
@Composable
fun CandyBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    ringColor: Color = MiuixTheme.colorScheme.primary,
    coreColor: Color = MiuixTheme.colorScheme.primaryVariant,
) {
    val compactOptical = size <= 24.dp
    Canvas(modifier = modifier.size(size)) {
        drawCadenceGlyph(
            ringColor = ringColor,
            coreColor = coreColor,
            compactOptical = compactOptical,
        )
    }
}

/**
 * 按桌面自适应图标真实 72dp 可视视口比例绘制的缩略预览块（浅色 / 深色 / 跟随系统左右双拼）。
 */
@Composable
fun CandyAppIconBadge(
    mode: AppIconMode,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    cornerRadius: Dp = 14.dp,
) {
    val iconShape = RoundedCornerShape(cornerRadius)
    val borderColor = MiuixTheme.colorScheme.outline

    Canvas(
        modifier = modifier
            .size(size)
            .clip(iconShape)
            .border(io.candy.tick.ui.theme.CandyStroke.Hairline, borderColor, iconShape),
    ) {
        fun drawTile(dark: Boolean) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (dark) listOf(IconBgDarkTop, IconBgDarkBottom) else listOf(IconBgLightTop, IconBgLightBottom),
                ),
            )
            val glowColor = if (dark) IconGlowDark else IconGlowLight
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(glowColor, glowColor.copy(alpha = 0f)),
                    center = Offset(this@Canvas.size.width * 0.5f, this@Canvas.size.height * 0.5f),
                    radius = this@Canvas.size.minDimension * 0.78f,
                ),
            )
            drawCadenceAdaptiveViewport(
                ringColor = if (dark) IconRingDark else IconRingLight,
                coreColor = if (dark) IconCoreDark else IconCoreLight,
            )
        }

        when (mode) {
            AppIconMode.LIGHT -> drawTile(dark = false)
            AppIconMode.DARK -> drawTile(dark = true)
            AppIconMode.SYSTEM -> {
                drawTile(dark = false)
                val darkHalf = Path().apply {
                    addRect(
                        Rect(
                            left = this@Canvas.size.width / 2f,
                            top = 0f,
                            right = this@Canvas.size.width,
                            bottom = this@Canvas.size.height,
                        ),
                    )
                }
                clipPath(darkHalf) {
                    drawTile(dark = true)
                }
            }
        }
    }
}

private fun DrawScope.drawCadenceAdaptiveViewport(
    ringColor: Color,
    coreColor: Color,
) {
    // 108dp 画布居中 72dp 可视视口映射到当前 Canvas
    val unit = size.minDimension / 72f
    val ringRadius = 21.5f * unit
    val strokeWidth = 5.6f * unit
    val coreRadius = 8.6f * unit
    val tickRadius = 3.8f * unit

    drawArc(
        color = ringColor,
        startAngle = -8f,
        sweepAngle = 286f,
        useCenter = false,
        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
        size = Size(ringRadius * 2f, ringRadius * 2f),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )
    drawCircle(
        color = coreColor,
        radius = coreRadius,
        center = center,
    )
    val rad = Math.toRadians(-45.0)
    val dotCenter = Offset(
        x = center.x + (ringRadius * cos(rad)).toFloat(),
        y = center.y + (ringRadius * sin(rad)).toFloat(),
    )
    drawCircle(
        color = ringColor,
        radius = tickRadius,
        center = dotCenter,
    )
}

private fun DrawScope.drawCadenceGlyph(
    ringColor: Color,
    coreColor: Color,
    compactOptical: Boolean,
) {
    val unit = size.minDimension / 24f
    val ringRadius = (if (compactOptical) 8.0f else 8.4f) * unit
    val strokeWidth = (if (compactOptical) 2.7f else 2.2f) * unit
    val coreRadius = (if (compactOptical) 3.2f else 3.3f) * unit
    val tickRadius = (if (compactOptical) 1.85f else 1.5f) * unit
    val startAngle = if (compactOptical) 0f else -8f
    val sweepAngle = if (compactOptical) 270f else 286f

    drawArc(
        color = ringColor,
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
        size = Size(ringRadius * 2f, ringRadius * 2f),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )
    drawCircle(
        color = coreColor,
        radius = coreRadius,
        center = center,
    )
    val rad = Math.toRadians(-45.0)
    val dotCenter = Offset(
        x = center.x + (ringRadius * cos(rad)).toFloat(),
        y = center.y + (ringRadius * sin(rad)).toFloat(),
    )
    drawCircle(
        color = ringColor,
        radius = tickRadius,
        center = dotCenter,
    )
}
