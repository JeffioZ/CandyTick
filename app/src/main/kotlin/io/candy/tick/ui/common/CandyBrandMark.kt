package io.candy.tick.ui.common

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.data.model.AppIconMode
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

// 极简节拍环（瓷白轻羽 + 亮钴清芯）色板，与 ic_launcher_{bg,fg}_{light,dark}.xml 严格对齐
private val IconBgLightTop = Color(0xFFFFFFFF)
private val IconBgLightBottom = Color(0xFFF6F8FB)
private val IconRingLightTop = Color(0xFF2B60E0)
private val IconRingLightBottom = Color(0xFF2151C9)
private val IconCoreLightTop = Color(0xFF4A84FC)
private val IconCoreLightBottom = Color(0xFF2B62E3)
private val IconDotLightTop = Color(0xFF336AE8)
private val IconDotLightBottom = Color(0xFF2558D4)

private val IconBgDarkTop = Color(0xFF1A2130)
private val IconBgDarkBottom = Color(0xFF0E131D)
private val IconGlowDark = Color(0x0F6B96FF)
private val IconRingDarkTop = Color(0xFF709BFF)
private val IconRingDarkBottom = Color(0xFF5B88F6)
private val IconCoreDarkTop = Color(0xFFC4DAFF)
private val IconCoreDarkBottom = Color(0xFF98BCFF)
private val IconDotDarkTop = Color(0xFF80A8FF)
private val IconDotDarkBottom = Color(0xFF6591FC)

private data class ShadowLayer(
    val strokeWidth: Float,
    val coreRadius: Float,
    val dotRadius: Float,
    val color: Color,
)

private val LightShadowLayers = listOf(
    ShadowLayer(12.0f, 12.2f, 6.4f, Color(0x032558D4)),
    ShadowLayer(10.2f, 11.2f, 5.7f, Color(0x042558D4)),
    ShadowLayer(8.6f, 10.3f, 5.0f, Color(0x052558D4)),
    ShadowLayer(7.2f, 9.5f, 4.4f, Color(0x061F4BB8)),
    ShadowLayer(6.0f, 8.9f, 4.0f, Color(0x051A3E99)),
)

private val DarkShadowLayers = listOf(
    ShadowLayer(11.2f, 11.6f, 6.0f, Color(0x08050811)),
    ShadowLayer(9.4f, 10.6f, 5.3f, Color(0x0A050811)),
    ShadowLayer(7.8f, 9.8f, 4.7f, Color(0x0D04070F)),
    ShadowLayer(6.4f, 9.1f, 4.2f, Color(0x0E03050C)),
)

/**
 * CandyTick 极简节拍环品牌符号（单一矢量源）。
 * 默认跟随当前主题色（含浅/深色与 Android 12+ 动态取色），中心核自动生成亮钴清芯，小尺寸（<= 24dp）自动启用光学补偿几何。
 */
@Composable
fun CandyBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    ringColor: Color = MiuixTheme.colorScheme.primary,
    coreColor: Color = lerp(ringColor, Color.White, if (LocalDarkTheme.current) 0.40f else 0.24f),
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

    Canvas(
        modifier = modifier
            .size(size)
            .clip(iconShape),
    ) {
        val strokePx = io.candy.tick.ui.theme.CandyStroke.Hairline.toPx()
        val halfStroke = strokePx / 2f
        val strokeCorner = (cornerRadius.toPx() - halfStroke).coerceAtLeast(0f)

        fun drawTile(dark: Boolean) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (dark) listOf(IconBgDarkTop, IconBgDarkBottom) else listOf(IconBgLightTop, IconBgLightBottom),
                ),
            )
            if (dark) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(IconGlowDark, IconGlowDark.copy(alpha = 0f)),
                        center = Offset(this@Canvas.size.width * 0.5f, this@Canvas.size.height * 0.5f),
                        radius = this@Canvas.size.minDimension * (34f / 72f),
                    ),
                )
            }
            drawCadenceAdaptiveViewport(dark = dark)
            // 按图标块自身明暗绘制内缩描边，避免浅色主题预览深色图标时出现发白内环，同时双拼由 clipPath 自然分色
            val tileBorder = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
            drawRoundRect(
                color = tileBorder,
                topLeft = Offset(halfStroke, halfStroke),
                size = androidx.compose.ui.geometry.Size(
                    (this@Canvas.size.width - strokePx).coerceAtLeast(0f),
                    (this@Canvas.size.height - strokePx).coerceAtLeast(0f),
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(strokeCorner, strokeCorner),
                style = Stroke(width = strokePx),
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

private fun DrawScope.drawCadenceAdaptiveViewport(dark: Boolean) {
    // 108dp 画布居中 72dp 可视视口映射到当前 Canvas
    val unit = size.minDimension / 72f
    val ringRadius = 21.5f * unit
    val strokeWidth = 5.6f * unit
    val coreRadius = 8.6f * unit
    val tickRadius = 3.8f * unit
    val rad = Math.toRadians(-45.0)
    val dotCenter = Offset(
        x = center.x + (ringRadius * cos(rad)).toFloat(),
        y = center.y + (ringRadius * sin(rad)).toFloat(),
    )

    // 超轻羽化微浮投影（Y +1.8dp）
    val shadowOffsetY = 1.8f * unit
    val shadowCenter = Offset(center.x, center.y + shadowOffsetY)
    val shadowDotCenter = Offset(dotCenter.x, dotCenter.y + shadowOffsetY)
    val shadowLayers = if (dark) DarkShadowLayers else LightShadowLayers
    for (layer in shadowLayers) {
        drawArc(
            color = layer.color,
            startAngle = -8f,
            sweepAngle = 286f,
            useCenter = false,
            topLeft = Offset(shadowCenter.x - ringRadius, shadowCenter.y - ringRadius),
            size = Size(ringRadius * 2f, ringRadius * 2f),
            style = Stroke(width = layer.strokeWidth * unit, cap = StrokeCap.Round),
        )
        drawCircle(
            color = layer.color,
            radius = layer.coreRadius * unit,
            center = shadowCenter,
        )
        drawCircle(
            color = layer.color,
            radius = layer.dotRadius * unit,
            center = shadowDotCenter,
        )
    }

    val ringBrush = Brush.verticalGradient(
        colors = if (dark) listOf(IconRingDarkTop, IconRingDarkBottom) else listOf(IconRingLightTop, IconRingLightBottom),
        startY = center.y - 24f * unit,
        endY = center.y + 24f * unit,
    )
    val coreBrush = Brush.verticalGradient(
        colors = if (dark) listOf(IconCoreDarkTop, IconCoreDarkBottom) else listOf(IconCoreLightTop, IconCoreLightBottom),
        startY = center.y - coreRadius,
        endY = center.y + coreRadius,
    )
    val dotBrush = Brush.verticalGradient(
        colors = if (dark) listOf(IconDotDarkTop, IconDotDarkBottom) else listOf(IconDotLightTop, IconDotLightBottom),
        startY = dotCenter.y - tickRadius,
        endY = dotCenter.y + tickRadius,
    )

    drawArc(
        brush = ringBrush,
        startAngle = -8f,
        sweepAngle = 286f,
        useCenter = false,
        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
        size = Size(ringRadius * 2f, ringRadius * 2f),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )
    drawCircle(
        brush = coreBrush,
        radius = coreRadius,
        center = center,
    )
    drawCircle(
        brush = dotBrush,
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
