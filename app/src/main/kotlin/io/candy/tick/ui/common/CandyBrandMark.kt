package io.candy.tick.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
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
import kotlin.math.pow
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
 * 关于页「节拍声场 · Cadence Aura」单帧状态（复用于单实例以避免 120Hz 逐帧分配）。
 * 静止态所有字段归零/归 1，渲染结果与静态桌面图标完全一致。
 */
class CadenceBadgeFrame {
    var liftScale: Float = 1f
    var auraEnergy: Float = 0f
    var innerCharge: Float = 0f
    var ringRotDeg: Float = 0f
    var coreScale: Float = 1f
    var dotRadialKick: Float = 0f
    var dotScale: Float = 1f
    var dotGlint: Float = 0f
    var sheenProgress: Float = -1f

    fun reset() {
        liftScale = 1f
        auraEnergy = 0f
        innerCharge = 0f
        ringRotDeg = 0f
        coreScale = 1f
        dotRadialKick = 0f
        dotScale = 1f
        dotGlint = 0f
        sheenProgress = -1f
    }
}

internal data class CadenceRippleSnapshot(
    var startNanos: Long = -1L,
    var durationNanos: Long = 760_000_000L,
    var strong: Boolean = true,
    var withSpark: Boolean = false,
)

/**
 * 零空闲帧率 + 零逐帧分配的「节拍声场 + Tap-to-Tick」状态机。
 */
internal class CadenceAuraController {
    private var introStartNanos: Long = -1L
    private var lastTapNanos: Long = -1L
    private val ripples = Array(5) { CadenceRippleSnapshot() }
    private var rippleCursor = 0

    fun reset() {
        introStartNanos = -1L
        lastTapNanos = -1L
        for (r in ripples) r.startNanos = -1L
    }

    fun startIntro(nowNanos: Long) {
        introStartNanos = nowNanos
        spawnRipple(nowNanos + 16_000_000L, strong = true, withSpark = true)
        spawnRipple(nowNanos + 160_000_000L, strong = false, withSpark = false)
    }

    fun triggerTap(nowNanos: Long) {
        lastTapNanos = nowNanos
        spawnRipple(nowNanos, strong = true, withSpark = true)
    }

    private fun spawnRipple(startNanos: Long, strong: Boolean, withSpark: Boolean) {
        val slot = ripples[rippleCursor]
        rippleCursor = (rippleCursor + 1) % ripples.size
        slot.startNanos = startNanos
        slot.durationNanos = if (strong) 760_000_000L else 660_000_000L
        slot.strong = strong
        slot.withSpark = withSpark
    }

    fun prune(nowNanos: Long) {
        if (introStartNanos >= 0L && nowNanos - introStartNanos >= INTRO_DURATION_NANOS) {
            introStartNanos = -1L
        }
        if (lastTapNanos >= 0L && nowNanos - lastTapNanos >= TAP_DURATION_NANOS) {
            lastTapNanos = -1L
        }
        for (r in ripples) {
            if (r.startNanos >= 0L && nowNanos - r.startNanos >= r.durationNanos) {
                r.startNanos = -1L
            }
        }
    }

    fun isActive(nowNanos: Long): Boolean {
        if (introStartNanos >= 0L && nowNanos - introStartNanos < INTRO_DURATION_NANOS) return true
        if (lastTapNanos >= 0L && nowNanos - lastTapNanos < TAP_DURATION_NANOS) return true
        for (r in ripples) {
            if (r.startNanos >= 0L && nowNanos - r.startNanos < r.durationNanos) return true
        }
        return false
    }

    fun fillFrame(nowNanos: Long, out: CadenceBadgeFrame): CadenceBadgeFrame {
        out.reset()
        if (nowNanos <= 0L) return out

        if (introStartNanos >= 0L && nowNanos >= introStartNanos) {
            val p = ((nowNanos - introStartNanos).toFloat() / INTRO_DURATION_NANOS.toFloat()).coerceIn(0f, 1f)
            if (p < 1f) {
                val liftT = segmentProgress(p, 0.0f, 0.56f)
                out.liftScale = 1f + 0.05f * sin(easeOutCubic(liftT) * Math.PI).toFloat()
                out.auraEnergy = sin(easeOutCubic(segmentProgress(p, 0.0f, 0.86f)) * Math.PI).toFloat()
                out.innerCharge = sin(easeOutCubic(segmentProgress(p, 0.02f, 0.64f)) * Math.PI).toFloat()

                val rotWave = sin(easeOutCubic(segmentProgress(p, 0.0f, 0.70f)) * Math.PI).toFloat()
                out.ringRotDeg = -12f * rotWave * (1f - segmentProgress(p, 0.35f, 0.72f))

                val ct = segmentProgress(p, 0.08f, 0.58f)
                out.coreScale = 1f + 0.09f * sin(ct * Math.PI).toFloat()

                val kt = segmentProgress(p, 0.32f, 0.72f)
                val kWave = if (kt > 0f && kt < 1f) sin(kt * Math.PI).toFloat() else 0f
                out.dotRadialKick = 1.9f * kWave
                out.dotScale = 1f + 0.16f * kWave
                out.dotGlint = kWave

                val st = segmentProgress(p, 0.42f, 0.90f)
                if (st > 0f && st < 1f) out.sheenProgress = easeInOutCubic(st)
            }
        }

        if (lastTapNanos >= 0L && nowNanos >= lastTapNanos) {
            val tp = ((nowNanos - lastTapNanos).toFloat() / TAP_DURATION_NANOS.toFloat()).coerceIn(0f, 1f)
            if (tp < 1f) {
                val tapLift = sin(easeOutCubic(segmentProgress(tp, 0.0f, 0.55f)) * Math.PI).toFloat()
                out.liftScale = maxOf(out.liftScale, 1f + 0.04f * tapLift)
                out.auraEnergy = maxOf(out.auraEnergy, sin(easeOutCubic(tp) * Math.PI).toFloat() * 0.85f)
                out.innerCharge = maxOf(out.innerCharge, sin(easeOutCubic(segmentProgress(tp, 0.0f, 0.68f)) * Math.PI).toFloat() * 0.85f)

                val rt = segmentProgress(tp, 0.0f, 0.58f)
                out.ringRotDeg += -6f * sin(rt * Math.PI).toFloat() * (1f - rt)

                val kt = segmentProgress(tp, 0.02f, 0.50f)
                val kw = if (kt > 0f && kt < 1f) sin(kt * Math.PI).toFloat() else 0f
                out.dotRadialKick = maxOf(out.dotRadialKick, 2.0f * kw)
                out.dotScale = maxOf(out.dotScale, 1f + 0.20f * kw)
                out.dotGlint = maxOf(out.dotGlint, kw)

                val st = segmentProgress(tp, 0.10f, 0.76f)
                if (st > 0f && st < 1f) out.sheenProgress = easeInOutCubic(st)
            }
        }

        return out
    }

    /**
     * 在图标背后的无裁切画布上绘制瞬态钴蓝/冰蓝辉光与方圆渐变波纹（静止态 0 绘制、不占布局高度）。
     * 配色严格跟随页面底色 [darkSurface]（而非桌面图标深浅），保证「深色图标 + 浅色底」与「浅色图标 + 深色底」均有清晰对比度。
     */
    fun drawOuterAura(
        scope: DrawScope,
        darkSurface: Boolean,
        nowNanos: Long,
        auraEnergy: Float,
        cornerRadiusPx: Float,
    ) {
        if (nowNanos <= 0L) return
        val cx = scope.size.width / 2f
        val cy = scope.size.height / 2f
        val iconHalf = scope.size.minDimension / 2f
        val dpScale = scope.size.minDimension / 64f

        // 1. 瞬态底层氛围辉光（静止态 auraEnergy == 0f，外扩半径 <= 24dp 止步于上下 24dp 光学净距内，不侵入下方胶囊）
        if (auraEnergy > 0.005f) {
            val glowAlpha = auraEnergy * (if (darkSurface) 0.30f else 0.28f)
            val glowRadius = (44f + auraEnergy * 12f) * dpScale
            val primaryGlow = if (darkSurface) Color(0xFF60A5FA) else Color(0xFF2658D6)
            val cyanGlow = Color(0xFF38BDF8)
            scope.drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to primaryGlow.copy(alpha = glowAlpha),
                        0.55f to cyanGlow.copy(alpha = glowAlpha * (if (darkSurface) 0.42f else 0.36f)),
                        1.0f to Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = Offset(cx, cy),
            )
        }

        // 2. 突破图标边界的同心节拍声波纹（最大外扩 22dp，与上下 24dp 净距留出清晰安全边界）
        for (r in ripples) {
            if (r.startNanos < 0L || nowNanos < r.startNanos) continue
            val rt = ((nowNanos - r.startNanos).toFloat() / r.durationNanos.toFloat()).coerceIn(0f, 1f)
            if (rt >= 1f) continue

            val e = easeOutQuart(rt)
            val fade = (1f - rt).pow(1.5f)
            val half = iconHalf + e * (if (r.strong) 22f else 18f) * dpScale
            val rr = (cornerRadiusPx + e * (if (r.strong) 18f else 15f) * dpScale).coerceAtMost(half)
            val alpha = fade * when {
                r.strong && darkSurface -> 0.48f
                r.strong -> 0.44f
                darkSurface -> 0.28f
                else -> 0.26f
            }
            val waveColor = (if (darkSurface) Color(0xFF7DD3FC) else Color(0xFF2658D6)).copy(alpha = alpha)
            val strokeW = (if (r.strong) 1.35f else 1.0f) * (1f - e * 0.45f) * dpScale

            scope.drawRoundRect(
                color = waveColor,
                topLeft = Offset(cx - half, cy - half),
                size = Size(half * 2f, half * 2f),
                cornerRadius = CornerRadius(rr, rr),
                style = Stroke(width = strokeW),
            )

            // 解析精确距离：圆角矩形 -45° 对角弧面距中心 = √2 * (half - rr) + rr
            if (r.withSpark && rt < 0.85f) {
                val exactDist = SQRT_2 * (half - rr) + rr
                val sparkX = cx + exactDist * COS_MINUS_45
                val sparkY = cy + exactDist * SIN_MINUS_45
                val sparkColor = (if (darkSurface) Color(0xFFBAE6FD) else Color(0xFF2658D6))
                    .copy(alpha = fade * (if (darkSurface) 0.90f else 0.85f))
                scope.drawCircle(
                    color = sparkColor,
                    radius = (2.1f - e * 1.0f) * dpScale,
                    center = Offset(sparkX, sparkY),
                )
            }
        }
    }

    private companion object {
        const val INTRO_DURATION_NANOS = 840_000_000L
        const val TAP_DURATION_NANOS = 500_000_000L
        const val SQRT_2 = 1.4142135f
        const val COS_MINUS_45 = 0.70710677f
        const val SIN_MINUS_45 = -0.70710677f
    }
}

/**
 * 按桌面自适应图标真实 72dp 可视视口比例绘制的缩略预览块（浅色 / 深色 / 跟随系统左右双拼）。
 *
 * [internalFrameProvider] 以 lambda 形式在 Draw 阶段延迟读取，做到动画全程 0 重组；
 * 默认 `null` 为纯静态路径，保持既有调用点零额外开销。
 */
@Composable
fun CandyAppIconBadge(
    mode: AppIconMode,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    cornerRadius: Dp = 14.dp,
    internalFrameProvider: (() -> CadenceBadgeFrame)? = null,
) {
    val iconShape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .size(size)
            .clip(iconShape)
            .drawWithCache {
                val strokePx = io.candy.tick.ui.theme.CandyStroke.Hairline.toPx()
                val halfStroke = strokePx / 2f
                val strokeCorner = (cornerRadius.toPx() - halfStroke).coerceAtLeast(0f)
                val borderCorner = CornerRadius(strokeCorner, strokeCorner)
                val borderSize = Size(
                    (this.size.width - strokePx).coerceAtLeast(0f),
                    (this.size.height - strokePx).coerceAtLeast(0f),
                )
                val borderTopLeft = Offset(halfStroke, halfStroke)

                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val unit = this.size.minDimension / 72f

                fun buildTileCache(dark: Boolean): CachedIconTile {
                    fun pt(x108: Float, y108: Float): Offset = Offset(
                        x = cx + (x108 - 54f) * unit,
                        y = cy + (y108 - 54f) * unit,
                    )
                    val skyColor = if (dark) IconSkyDark else IconSkyLight
                    val cyanColor = if (dark) IconCyanDark else IconCyanLight
                    return CachedIconTile(
                        dark = dark,
                        bgBrush = Brush.linearGradient(
                            colorStops = if (dark) IconBgDarkStops else IconBgLightStops,
                            start = pt(22f, 14f),
                            end = pt(88f, 96f),
                        ),
                        skyBrush = Brush.radialGradient(
                            colors = listOf(skyColor, skyColor.copy(alpha = 0f)),
                            center = pt(34f, 24f),
                            radius = (if (dark) 54f else 58f) * unit,
                        ),
                        cyanBrush = Brush.radialGradient(
                            colors = listOf(cyanColor, cyanColor.copy(alpha = 0f)),
                            center = pt(84f, 86f),
                            radius = (if (dark) 40f else 42f) * unit,
                        ),
                        skyCenter = pt(34f, 24f),
                        skyRadius = (if (dark) 54f else 58f) * unit,
                        cyanCenter = pt(84f, 86f),
                        cyanRadius = (if (dark) 40f else 42f) * unit,
                        ringBrush = Brush.verticalGradient(
                            colorStops = IconRingStops,
                            startY = cy - 24f * unit,
                            endY = cy + 24f * unit,
                        ),
                        borderColor = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
                    )
                }

                val lightTile = if (mode != AppIconMode.DARK) buildTileCache(dark = false) else null
                val darkTile = if (mode != AppIconMode.LIGHT) buildTileCache(dark = true) else null
                val darkHalfPath = if (mode == AppIconMode.SYSTEM) {
                    Path().apply {
                        addRect(
                            Rect(
                                left = this@drawWithCache.size.width / 2f,
                                top = 0f,
                                right = this@drawWithCache.size.width,
                                bottom = this@drawWithCache.size.height,
                            ),
                        )
                    }
                } else {
                    null
                }

                onDrawBehind {
                    val frame = internalFrameProvider?.invoke()

                    fun drawCachedTile(tile: CachedIconTile) {
                        drawRect(brush = tile.bgBrush)
                        drawRect(brush = tile.skyBrush)
                        drawRect(brush = tile.cyanBrush)

                        // 入场 / 点击瞬间的底板天光与青碧微充能提亮
                        val charge = frame?.innerCharge ?: 0f
                        if (charge > 0.01f) {
                            val skyBoost = (if (tile.dark) Color(0xFF60A5FA) else Color(0xFFA5CCFF))
                                .copy(alpha = charge * (if (tile.dark) 0.24f else 0.22f))
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(skyBoost, Color.Transparent),
                                    center = tile.skyCenter,
                                    radius = tile.skyRadius,
                                ),
                            )
                            val cyanBoost = Color(0xFF38BDF8).copy(alpha = charge * 0.20f)
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(cyanBoost, Color.Transparent),
                                    center = tile.cyanCenter,
                                    radius = tile.cyanRadius,
                                ),
                            )
                        }

                        drawCadenceAdaptiveViewport(
                            dark = tile.dark,
                            ringBrush = tile.ringBrush,
                            frame = frame,
                        )

                        // 斜向釉面掠光（仅在动效段掠过，静止态零绘制）
                        val sheenT = frame?.sheenProgress ?: -1f
                        if (sheenT in 0f..1f) {
                            val span = this@onDrawBehind.size.width
                            val sweepX = -span * 0.55f + sheenT * (span * 2.1f)
                            val bandHalf = span * 0.28f
                            val peakAlpha = if (tile.dark) 0.20f else 0.28f
                            drawRect(
                                brush = Brush.linearGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Transparent,
                                        0.5f to Color.White.copy(alpha = peakAlpha),
                                        1.0f to Color.Transparent,
                                    ),
                                    start = Offset(sweepX - bandHalf, 0f),
                                    end = Offset(sweepX + bandHalf, this@onDrawBehind.size.height),
                                ),
                            )
                        }

                        drawRoundRect(
                            color = tile.borderColor,
                            topLeft = borderTopLeft,
                            size = borderSize,
                            cornerRadius = borderCorner,
                            style = Stroke(width = strokePx),
                        )
                    }

                    when (mode) {
                        AppIconMode.LIGHT -> lightTile?.let(::drawCachedTile)
                        AppIconMode.DARK -> darkTile?.let(::drawCachedTile)
                        AppIconMode.SYSTEM -> {
                            lightTile?.let(::drawCachedTile)
                            if (darkHalfPath != null && darkTile != null) {
                                clipPath(darkHalfPath) {
                                    drawCachedTile(darkTile)
                                }
                            }
                        }
                    }
                }
            },
    )
}

private class CachedIconTile(
    val dark: Boolean,
    val bgBrush: Brush,
    val skyBrush: Brush,
    val cyanBrush: Brush,
    val skyCenter: Offset,
    val skyRadius: Float,
    val cyanCenter: Offset,
    val cyanRadius: Float,
    val ringBrush: Brush,
    val borderColor: Color,
)

private fun segmentProgress(t: Float, start: Float, end: Float): Float =
    ((t - start) / (end - start)).coerceIn(0f, 1f)

private fun easeOutCubic(x: Float): Float {
    val inv = 1f - x
    return 1f - inv * inv * inv
}

private fun easeOutQuart(x: Float): Float {
    val inv = 1f - x
    return 1f - inv * inv * inv * inv
}

private fun easeInOutCubic(x: Float): Float =
    if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f

private fun DrawScope.drawCadenceAdaptiveViewport(
    dark: Boolean,
    ringBrush: Brush,
    frame: CadenceBadgeFrame?,
) {
    // 108dp 画布居中 72dp 可视视口映射到当前 Canvas（P1 黄金比例 + S1 洁净下投影）
    val unit = size.minDimension / 72f
    val ringRadius = 18.2f * unit
    val strokeWidth = 5.2f * unit

    val ringRotDeg = frame?.ringRotDeg ?: 0f
    val coreScale = frame?.coreScale ?: 1f
    val dotRadialKick = frame?.dotRadialKick ?: 0f
    val dotScale = frame?.dotScale ?: 1f
    val dotGlint = frame?.dotGlint ?: 0f

    val coreRadius = 7.0f * unit * coreScale
    val tickRadius = 3.3f * unit * dotScale
    val dotOrbitRadius = (18.2f + dotRadialKick) * unit
    val rad = Math.toRadians(-45.0 + ringRotDeg.toDouble())
    val dotCenter = Offset(
        x = center.x + (dotOrbitRadius * cos(rad)).toFloat(),
        y = center.y + (dotOrbitRadius * sin(rad)).toFloat(),
    )

    // S1 三层洁净下投影（世界坐标系恒定正下方，不随摆轮微旋偏斜）
    val shadowLayers = if (dark) DarkShadowLayers else LightShadowLayers
    for (layer in shadowLayers) {
        val dy = layer.offsetY * unit
        val shadowCenter = Offset(center.x, center.y + dy)
        val shadowDotCenter = Offset(dotCenter.x, dotCenter.y + dy)
        drawArc(
            color = layer.color,
            startAngle = -8f + ringRotDeg,
            sweepAngle = 286f,
            useCenter = false,
            topLeft = Offset(shadowCenter.x - ringRadius, shadowCenter.y - ringRadius),
            size = Size(ringRadius * 2f, ringRadius * 2f),
            style = Stroke(width = layer.strokeWidth * unit, cap = StrokeCap.Round),
        )
        drawCircle(
            color = layer.color,
            radius = layer.coreRadius * unit * coreScale,
            center = shadowCenter,
        )
        drawCircle(
            color = layer.color,
            radius = layer.dotRadius * unit * dotScale,
            center = shadowDotCenter,
        )
    }

    // 286° 霜白浮雕刻度环（垂直渐变恒定竖直，仅起止角随摆轮微旋）
    drawArc(
        brush = ringBrush,
        startAngle = -8f + ringRotDeg,
        sweepAngle = 286f,
        useCenter = false,
        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
        size = Size(ringRadius * 2f, ringRadius * 2f),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )

    // 环顶缘克制瓷面高光弧（光源固定左上）
    drawArc(
        color = Color.White.copy(alpha = if (dark) 0.55f else 0.70f),
        startAngle = 211f + ringRotDeg * 0.4f,
        sweepAngle = 67f,
        useCenter = false,
        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
        size = Size(ringRadius * 2f, ringRadius * 2f),
        style = Stroke(width = 1.05f * unit, cap = StrokeCap.Round),
    )

    // 中心冰透琉璃核
    val coreHighlightCenter = Offset(center.x - 2.5f * unit * coreScale, center.y - 2.9f * unit * coreScale)
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = IconCoreStops,
            center = coreHighlightCenter,
            radius = (9.0f * unit * coreScale).coerceAtLeast(1f),
        ),
        radius = coreRadius,
        center = center,
    )
    val specCenter = Offset(center.x - 2.3f * unit * coreScale, center.y - 2.6f * unit * coreScale)
    rotate(degrees = -30f, pivot = specCenter) {
        drawOval(
            color = Color.White.copy(alpha = 0.78f),
            topLeft = Offset(specCenter.x - 1.7f * unit * coreScale, specCenter.y - 1.05f * unit * coreScale),
            size = Size(3.4f * unit * coreScale, 2.1f * unit * coreScale),
        )
    }

    // 1:30 冰白蓝韵节拍点（高光固定左上，击拍/落锁时点亮内部微高光）
    val dotHighlightCenter = Offset(dotCenter.x - 1.07f * unit * dotScale, dotCenter.y - 1.23f * unit * dotScale)
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = IconDotStops,
            center = dotHighlightCenter,
            radius = (4.5f * unit * dotScale).coerceAtLeast(1f),
        ),
        radius = tickRadius,
        center = dotCenter,
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.45f + dotGlint * 0.50f),
        radius = (0.82f + dotGlint * 0.35f) * unit * dotScale,
        center = Offset(dotCenter.x - 0.97f * unit * dotScale, dotCenter.y - 1.03f * unit * dotScale),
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
