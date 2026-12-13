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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.data.model.AppIconMode
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

// V3-B 海蓝宝石（浅色） + Dark-2 炭墨极夜（深色）+ 同源霜白琉璃前景，与 ic_launcher_{bg,fg}_{light,dark}.xml 严格对齐
private val IconBgLightStops = arrayOf(
    0.0f to Color(0xFF4585FF),
    0.52f to Color(0xFF295EE0),
    1.0f to Color(0xFF1C44BA),
)
private val IconSkyLight = Color(0x70A5CCFF)
private val IconCyanLight = Color(0x5738BDF8)

private val IconBgDarkStops = arrayOf(
    0.0f to Color(0xFF222836),
    0.55f to Color(0xFF151922),
    1.0f to Color(0xFF0D1017),
)
private val IconSkyDark = Color(0x2660A5FA)
private val IconCyanDark = Color(0x1A38BDF8)

private val IconRingStops = arrayOf(
    0.0f to Color(0xFFFFFFFF),
    0.68f to Color(0xFFF2F7FF),
    1.0f to Color(0xFFDCEBFF),
)
private val IconCoreStops = arrayOf(
    0.0f to Color(0xFFFFFFFF),
    0.52f to Color(0xFFE4F3FF),
    1.0f to Color(0xFF9BC9FF),
)
private val IconDotStops = arrayOf(
    0.0f to Color(0xFFF7FCFF),
    0.48f to Color(0xFFC9E9FF),
    1.0f to Color(0xFF85C5FA),
)

private data class ShadowLayer(
    val offsetY: Float,
    val strokeWidth: Float,
    val coreRadius: Float,
    val dotRadius: Float,
    val color: Color,
)

private val LightShadowLayers = listOf(
    ShadowLayer(2.8f, 6.6f, 7.7f, 3.8f, Color(0x14102A7A)),
    ShadowLayer(1.9f, 5.8f, 7.3f, 3.5f, Color(0x1A102A7A)),
    ShadowLayer(1.2f, 5.2f, 7.0f, 3.3f, Color(0x12102A7A)),
)

private val DarkShadowLayers = listOf(
    ShadowLayer(2.8f, 6.6f, 7.7f, 3.8f, Color(0x2402050D)),
    ShadowLayer(1.9f, 5.8f, 7.3f, 3.5f, Color(0x2E02050D)),
    ShadowLayer(1.2f, 5.2f, 7.0f, 3.3f, Color(0x1F02050D)),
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
            val unit = this@Canvas.size.minDimension / 72f
            fun pt(x108: Float, y108: Float): Offset = Offset(
                x = center.x + (x108 - 54f) * unit,
                y = center.y + (y108 - 54f) * unit,
            )

            drawRect(
                brush = Brush.linearGradient(
                    colorStops = if (dark) IconBgDarkStops else IconBgLightStops,
                    start = pt(22f, 14f),
                    end = pt(88f, 96f),
                ),
            )
            val skyColor = if (dark) IconSkyDark else IconSkyLight
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(skyColor, skyColor.copy(alpha = 0f)),
                    center = pt(34f, 24f),
                    radius = (if (dark) 54f else 58f) * unit,
                ),
            )
            val cyanColor = if (dark) IconCyanDark else IconCyanLight
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(cyanColor, cyanColor.copy(alpha = 0f)),
                    center = pt(84f, 86f),
                    radius = (if (dark) 40f else 42f) * unit,
                ),
            )

            drawCadenceAdaptiveViewport(dark = dark)

            val tileBorder = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
            drawRoundRect(
                color = tileBorder,
                topLeft = Offset(halfStroke, halfStroke),
                size = Size(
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
    // 108dp 画布居中 72dp 可视视口映射到当前 Canvas（P1 黄金比例 + S1 洁净下投影）
    val unit = size.minDimension / 72f
    val ringRadius = 18.2f * unit
    val strokeWidth = 5.2f * unit
    val coreRadius = 7.0f * unit
    val tickRadius = 3.3f * unit
    val rad = Math.toRadians(-45.0)
    val dotCenter = Offset(
        x = center.x + (ringRadius * cos(rad)).toFloat(),
        y = center.y + (ringRadius * sin(rad)).toFloat(),
    )

    // S1 三层洁净下投影（仅向正下方偏移，顶部零脏边）
    val shadowLayers = if (dark) DarkShadowLayers else LightShadowLayers
    for (layer in shadowLayers) {
        val dy = layer.offsetY * unit
        val shadowCenter = Offset(center.x, center.y + dy)
        val shadowDotCenter = Offset(dotCenter.x, dotCenter.y + dy)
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
        colorStops = IconRingStops,
        startY = center.y - 24f * unit,
        endY = center.y + 24f * unit,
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

    // 环顶缘克制瓷面高光弧
    drawArc(
        color = Color.White.copy(alpha = if (dark) 0.55f else 0.70f),
        startAngle = 211f,
        sweepAngle = 67f,
        useCenter = false,
        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
        size = Size(ringRadius * 2f, ringRadius * 2f),
        style = Stroke(width = 1.05f * unit, cap = StrokeCap.Round),
    )

    // 中心冰透琉璃核
    val coreHighlightCenter = Offset(center.x - 2.5f * unit, center.y - 2.9f * unit)
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = IconCoreStops,
            center = coreHighlightCenter,
            radius = 9.0f * unit,
        ),
        radius = coreRadius,
        center = center,
    )
    val specCenter = Offset(center.x - 2.3f * unit, center.y - 2.6f * unit)
    rotate(degrees = -30f, pivot = specCenter) {
        drawOval(
            color = Color.White.copy(alpha = 0.76f),
            topLeft = Offset(specCenter.x - 1.7f * unit, specCenter.y - 1.05f * unit),
            size = Size(3.4f * unit, 2.1f * unit),
        )
    }

    // 1:30 冰白蓝韵节拍点
    val dotHighlightCenter = Offset(dotCenter.x - 1.07f * unit, dotCenter.y - 1.23f * unit)
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = IconDotStops,
            center = dotHighlightCenter,
            radius = 4.5f * unit,
        ),
        radius = tickRadius,
        center = dotCenter,
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.45f),
        radius = 0.82f * unit,
        center = Offset(dotCenter.x - 0.97f * unit, dotCenter.y - 1.03f * unit),
    )
}

private fun DrawScope.drawCadenceGlyph(
    ringColor: Color,
    coreColor: Color,
    compactOptical: Boolean,
) {
    val unit = size.minDimension / 24f
    val ringRadius = (if (compactOptical) 8.0f else 8.4f) * unit
    val strokeWidth = (if (compactOptical) 2.6f else 2.25f) * unit
    val coreRadius = (if (compactOptical) 3.2f else 3.25f) * unit
    val tickRadius = (if (compactOptical) 1.5f else 1.4f) * unit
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
