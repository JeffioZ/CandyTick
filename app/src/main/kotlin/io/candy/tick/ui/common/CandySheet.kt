package io.candy.tick.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.DarkWindowDimming
import io.candy.tick.ui.theme.LightWindowDimming
import io.candy.tick.ui.theme.LocalDarkTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 浮层内部卡片统一实底色（DESIGN.md §2.2 & §6.5）：
 * - 浅色模式 L3 浮层为纯白 `#FFFFFF`，内部卡片使用 L0 `#F4F6F9` 形成清晰明度差；
 * - 深色模式 L3 浮层为 `#252A34`，内部卡片使用 L1 `#171A20` 拉开清晰明度差、避免与浮层融边。
 */
@Composable
internal fun sheetCardColor(): Color {
    val scheme = MiuixTheme.colorScheme
    return if (LocalDarkTheme.current) scheme.surfaceContainer else scheme.background
}

/**
 * 浮层内独立图形磁贴底色（应用语言 / 同步频率 / 导入导出等 56dp 无外框图标磁贴统一复用）：
 * - 深色模式 L3 浮层（`#252A34`）上用 L1（`#171A20`）拉开明度差；
 * - 浅色模式 L3 浮层（`#FFFFFF`）上用 L2（`#EAEFF5`）拉开明度差。
 */
@Composable
internal fun sheetTileColor(): Color {
    val scheme = MiuixTheme.colorScheme
    return if (LocalDarkTheme.current) scheme.surfaceContainer else scheme.surfaceContainerHigh
}

/** 浮层内无底块可点项（如可视化选择器的外框）的静止底色：与 L3 浮层同底 */
@Composable
internal fun sheetInteractiveBaseColor(): Color = MiuixTheme.colorScheme.surfaceContainerHighest

/** 浮层内卡片/区块外框描边色：统一走 `outline`（深色下与 L3 浮层拉开清晰边界，避免与 `dividerLine` 融边） */
@Composable
internal fun sheetCardBorderColor(): Color = MiuixTheme.colorScheme.outline

/** 浮层内部分隔线色：统一走 `dividerLine` */
@Composable
internal fun sheetDividerColor(): Color = MiuixTheme.colorScheme.dividerLine

/**
 * 浮层内选中行底色：
 * - 浅色 L3（`#FFFFFF`）上 `primaryContainer`（`#E8EFFD`）明度与色相区分已足够鲜明；
 * - 深色 L3（`#252A34`）上 `DarkPrimaryContainer`（`#1C2A4A`）明度几乎一致会融边，改用 `primary` 22% 叠亮抬出清晰层次（兼容 Monet）。
 */
@Composable
internal fun sheetSelectedRowColor(): Color {
    val scheme = MiuixTheme.colorScheme
    return if (LocalDarkTheme.current) scheme.primary.copy(alpha = 0.22f) else scheme.primaryContainer
}

/** 浮层内选中行细描边：深浅模式统一主色细边明确轮廓（深色 38% / 浅色 22%，兼容 Monet）。 */
@Composable
internal fun sheetSelectedRowBorderColor(): Color {
    val scheme = MiuixTheme.colorScheme
    return scheme.primary.copy(alpha = if (LocalDarkTheme.current) 0.38f else 0.22f)
}

/** 浮层内选中行右侧强调图标色：深色走亮主色 `primaryVariant` 提升辨识度，浅色走 `onPrimaryContainer`。 */
@Composable
internal fun sheetSelectedAccentColor(): Color {
    val scheme = MiuixTheme.colorScheme
    return if (LocalDarkTheme.current) scheme.primaryVariant else scheme.onPrimaryContainer
}

/**
 * 浮层被动关闭确认拍（状态选择型浮层与「全部恢复」统一使用）：
 * 点击后先执行 [onConfirmAction] 让选中环/按钮反馈在眼前亮出 [delayMillis]（默认 110ms），
 * 再触发 [onDismiss] 优雅收起浮层；内置防连点锁，低动效模式 0ms 直关。
 */
@Composable
internal fun rememberDelayedDismiss(
    show: Boolean,
    delayMillis: Long = 110L,
    onDismiss: () -> Unit,
): ((() -> Unit) -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    var dismissing by remember(show) { mutableStateOf(false) }
    return remember(show, motionEnabled, delayMillis, scope) {
        { onConfirmAction ->
            if (!dismissing) {
                dismissing = true
                onConfirmAction()
                if (motionEnabled && delayMillis > 0L) {
                    scope.launch {
                        kotlinx.coroutines.delay(delayMillis)
                        latestOnDismiss()
                    }
                } else {
                    latestOnDismiss()
                }
            }
        }
    }
}

private val ListTopEdgeFeatherHeight = 20.dp
private val ListTopEdgeFeatherScrollRange = 28.dp

private fun listEdgeFeatherBrush(
    bg: Color,
    strength: Float,
    startY: Float = 0f,
    endY: Float,
): Brush {
    val stops = Array(17) { i ->
        val t = i / 16f
        val smooth = t * t * t * (t * (6f * t - 15f) + 10f)
        t to bg.copy(alpha = (1f - smooth) * strength)
    }
    return Brush.verticalGradient(colorStops = stops, startY = startY, endY = endY)
}

/** 首页内联搜索栏展开态的顶部实底与过渡羽化遮罩绘制。 */
internal fun DrawScope.drawSearchHeaderVeil(
    bg: Color,
    veilAlpha: Float,
    solidHeightPx: Float,
    scrollProgress: Float,
    featherHeight: Dp = ListTopEdgeFeatherHeight,
    brushCache: FeatherBrushCache? = null,
) {
    if (veilAlpha <= 0.001f || solidHeightPx <= 0f) return
    val clampedScroll = scrollProgress.coerceIn(0f, 1f)
    val featherPx = featherHeight.toPx()
    drawRect(
        color = bg.copy(alpha = veilAlpha),
        topLeft = Offset.Zero,
        size = Size(size.width, solidHeightPx),
    )
    if (clampedScroll > 0.001f && featherPx > 0f) {
        val strength = veilAlpha * clampedScroll
        val startY = solidHeightPx
        val endY = solidHeightPx + featherPx
        val brush = brushCache?.get(bg = bg, strength = strength, startY = startY, endY = endY)
            ?: listEdgeFeatherBrush(bg = bg, strength = strength, startY = startY, endY = endY)
        drawRect(
            brush = brush,
            topLeft = Offset(0f, solidHeightPx),
            size = Size(size.width, featherPx),
        )
    }
}

/** 列表是否已离开顶部（首帧即同步检查偏移量，避免返回恢复时顶栏闪烁）。 */
internal val LazyListState.isScrolledPastTop: Boolean
    get() = firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0 || canScrollBackward

/** 按列表滚动距离在 0..[range] 内连续计算顶缘羽化强度（仅在绘制期读取，零重组） */
internal fun Density.topFeatherProgress(
    listState: LazyListState,
    range: Dp = ListTopEdgeFeatherScrollRange,
): Float {
    if (!listState.isScrolledPastTop) return 0f
    if (listState.firstVisibleItemIndex > 0) return 1f
    val rangePx = range.toPx()
    if (rangePx <= 0f) return 1f
    return (listState.firstVisibleItemScrollOffset / rangePx).coerceIn(0f, 1f)
}

/** 按 ScrollState 滚动距离在 0..[range] 内连续计算顶缘羽化强度（仅在绘制期读取，零重组） */
internal fun Density.topFeatherProgress(
    scrollState: ScrollState,
    range: Dp = ListTopEdgeFeatherScrollRange,
): Float {
    if (scrollState.value <= 0) return 0f
    val rangePx = range.toPx()
    if (rangePx <= 0f) return 1f
    return (scrollState.value / rangePx).coerceIn(0f, 1f)
}

internal class FeatherBrushCache {
    private var bg: Color = Color.Unspecified
    private var strength: Float = Float.NaN
    private var startY: Float = Float.NaN
    private var endY: Float = Float.NaN
    private var cached: Brush? = null

    fun get(bg: Color, strength: Float, startY: Float, endY: Float): Brush {
        val current = cached
        if (current != null && this.bg == bg && this.strength == strength && this.startY == startY && this.endY == endY) {
            return current
        }
        val created = listEdgeFeatherBrush(bg = bg, strength = strength, startY = startY, endY = endY)
        this.bg = bg
        this.strength = strength
        this.startY = startY
        this.endY = endY
        this.cached = created
        return created
    }
}

/** 固定头部（顶栏 / 搜索栏 / 分段页签）下方列表顶缘的柔和过渡遮罩。 */
@Composable
internal fun Modifier.topEdgeFeather(
    progress: Density.() -> Float,
    enabled: Boolean = true,
    height: Dp = ListTopEdgeFeatherHeight,
    topOffset: Dp = 0.dp,
): Modifier {
    val bg = MiuixTheme.colorScheme.background
    val motionEnabled = rememberMotionEnabled()
    val brushCache = remember { FeatherBrushCache() }
    val gateState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0f,
        animationSpec = if (motionEnabled) tween(Motion.PANEL) else snap(),
        label = "topEdgeFeatherGate",
    )
    return this.drawWithContent {
        drawContent()
        val gate = gateState.value
        if (gate <= 0.001f) return@drawWithContent
        val strength = progress().coerceIn(0f, 1f) * gate
        if (strength <= 0.001f) return@drawWithContent
        val topPx = topOffset.toPx().coerceAtLeast(0f)
        val featherPx = height.toPx().coerceAtMost((size.height - topPx).coerceAtLeast(0f))
        if (featherPx > 0f) {
            drawRect(
                brush = brushCache.get(bg, strength, startY = topPx, endY = topPx + featherPx),
                topLeft = Offset(0f, topPx),
                size = Size(size.width, featherPx),
            )
        }
    }
}

/**
 * 追踪当前正在展示（含退场动画期）的业务底部弹层数量，供全局 `UpdateSheet` 避让，避免并发叠层产生双重遮罩。
 */
internal object CandySheetTracker {
    private val activeTokens = LinkedHashSet<Any>()
    var activeCount by mutableIntStateOf(0)
        private set

    fun setActive(token: Any, active: Boolean) {
        val changed = if (active) activeTokens.add(token) else activeTokens.remove(token)
        if (changed) activeCount = activeTokens.size
    }
}

/**
 * 全应用底部弹层统一封装（基于 miuix-ui 0.9.5-rc04 `OverlayBottomSheet`）：
 * - 统一采用 L3 实底表面（`surfaceContainerHighest`）+ `20dp` 顶圆角 + `windowDimming` 遮罩；
 * - 显式处理底部导航栏与软键盘避让（DESIGN.md §6.3），彻底停用 `GlassBottomSheet`。
 */
@Composable
internal fun CandySheet(
    show: Boolean,
    onDismissRequest: (() -> Unit)?,
    modifier: Modifier = Modifier,
    title: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    toastClearance: Dp = 0.dp,
    trackOccupancy: Boolean = true,
    content: @Composable () -> Unit,
) {
    val releaseOccupancy: (() -> Unit)? = if (trackOccupancy) {
        val occupancyToken = remember { Any() }
        var trackedShown by remember { mutableStateOf(false) }
        val latestShow by rememberUpdatedState(show)
        DisposableEffect(occupancyToken) {
            onDispose { CandySheetTracker.setActive(occupancyToken, false) }
        }
        LaunchedEffect(show) {
            if (show) {
                trackedShown = true
                CandySheetTracker.setActive(occupancyToken, true)
            } else if (trackedShown) {
                // 正常路径在 onDismissFinished 退场结束时释放，这里留 600ms 兜底防异常路径遗留计数
                kotlinx.coroutines.delay(600L)
                if (!latestShow) {
                    trackedShown = false
                    CandySheetTracker.setActive(occupancyToken, false)
                }
            }
        }
        remember(occupancyToken) {
            {
                if (!latestShow) {
                    trackedShown = false
                    CandySheetTracker.setActive(occupancyToken, false)
                }
            }
        }
    } else {
        null
    }
    if (toastClearance > 0.dp) {
        val clearanceToken = remember { Any() }
        DisposableEffect(show, toastClearance) {
            if (show) {
                Feedback.setOverlayBottomClearance(clearanceToken, toastClearance)
            } else {
                Feedback.clearOverlayBottomClearance(clearanceToken)
            }
            onDispose { Feedback.clearOverlayBottomClearance(clearanceToken) }
        }
    }
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val topEdgeBorder = if (dark) Color.White.copy(alpha = 0.08f) else scheme.outline
    val squircle = isSquircleEnabled()
    val windowWidthPx = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toFloat()
    OverlayBottomSheet(
        show = show,
        modifier = modifier.drawWithCache {
            val strokePx = CandyStroke.Hairline.toPx()
            val radiusPx = CandyRadius.Sheet.toPx()
            val fullWidth = windowWidthPx > 0f && kotlin.math.abs(size.width - windowWidthPx) < 2f
            val innerWidth = size.width - strokePx
            val innerHeight = size.height + radiusPx
            val path = if (strokePx > 0f && innerWidth > 0f && innerHeight > 0f) {
                Path().apply {
                    addSquircleRect(
                        width = innerWidth,
                        height = innerHeight,
                        cornerRadius = (radiusPx - strokePx / 2f).coerceAtLeast(0f),
                        squircleEnabled = squircle,
                    )
                }
            } else {
                null
            }
            onDrawWithContent {
                drawContent()
                if (path != null) {
                    // 全宽贴屏时仅保留顶边与顶圆角弧段（留 1.15× 余量兼容 Squircle 超椭圆过渡），宽屏居中时保留完整两侧边
                    clipRect(bottom = if (fullWidth) (radiusPx * 1.15f).coerceAtMost(size.height) else size.height) {
                        translate(strokePx / 2f, strokePx / 2f) {
                            drawPath(path, topEdgeBorder, style = Stroke(width = strokePx))
                        }
                    }
                }
            }
        },
        title = title,
        startAction = startAction,
        backgroundColor = scheme.surfaceContainerHighest,
        cornerRadius = CandyRadius.Sheet,
        // 固定使用色板冷墨遮罩（DESIGN.md §2.2），避免 Monet 模式下被覆写为纯黑
        dimColor = if (dark) DarkWindowDimming else LightWindowDimming,
        insideMargin = DpSize(0.dp, 0.dp),
        defaultWindowInsetsPadding = false,
        renderInRootScaffold = true,
        allowDismiss = onDismissRequest != null,
        onDismissRequest = onDismissRequest ?: {},
        onDismissFinished = {
            releaseOccupancy?.invoke()
            onDismissFinished?.invoke()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .imePadding(),
        ) {
            content()
        }
    }
}
