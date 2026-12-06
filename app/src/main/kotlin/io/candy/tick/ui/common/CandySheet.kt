package io.candy.tick.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.progressiveBlur
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 根页面液态玻璃采样层（API 33+ 非空；API 29-32 或当前页含硬件 WebView 时为 null，自动降级为不透明表面） */
internal val LocalAppBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 根 `LayerBackdrop` 引用计数抑制器：
 * Chromium WebView 硬件合成层与 Compose 离屏 `GraphicsLayer`（`layerBackdrop` 采样）冲突，
 * 打开底部浮层/提示胶囊时会引发 WebView 图块闪烁；页面挂载 WebView 期间通过此控制器临时停用根采样层，
 * 浮层与提示胶囊自动回退不透明表面，切离后立即恢复液态玻璃效果。
 */
internal class AppBackdropController {
    private var suppressCount by mutableIntStateOf(0)
    val suppressed: Boolean get() = suppressCount > 0

    fun suppress(): () -> Unit {
        suppressCount++
        var released = false
        return {
            if (!released) {
                released = true
                suppressCount = (suppressCount - 1).coerceAtLeast(0)
            }
        }
    }
}

internal val LocalAppBackdropController = compositionLocalOf<AppBackdropController?> { null }

/**
 * 浮层内部卡片统一底色：
 * - API 33+ 液态玻璃浮层内：使用微半透层，卡片随玻璃一起透光，不再像不透明贴纸；
 * - API 29-32 不透明降级态：沿用柔和实色层（浅色 background / 深色 surfaceContainerHigh）。
 */
@Composable
internal fun sheetCardColor(): Color {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    return if (LocalAppBackdrop.current != null) {
        if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.045f)
    } else {
        if (dark) scheme.surfaceContainerHigh else scheme.background
    }
}

/** 浮层内无底块可点项（如可视化选择器的外框）的静止底色：玻璃态透明、降级态与浮层同底 */
@Composable
internal fun sheetInteractiveBaseColor(): Color =
    if (LocalAppBackdrop.current != null) Color.Transparent else MiuixTheme.colorScheme.surfaceContainer

/**
 * 浮层内部分隔线与细描边色：
 * - API 33+ 液态玻璃浮层内：浅色 `dividerLine` (#E4E8E6) 叠在半透灰底 (`Black 4.5%`) 上对比度近 1:1，
 *   改用半透明黑/白细线确保清晰又克制；
 * - API 29-32 不透明降级态：沿用 `scheme.dividerLine`。
 */
@Composable
internal fun sheetDividerColor(): Color {
    val dark = LocalDarkTheme.current
    return if (LocalAppBackdrop.current != null) {
        if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f)
    } else {
        MiuixTheme.colorScheme.dividerLine
    }
}

/** 对齐 Miuix 0.9.5-rc03 GlassTopAppBarKt 的渐进衰减曲线（pow(x, 0.6)） */
private val TopBarProgressiveGradient = ProgressiveBlur.Top.copy(curve = 0.6f)

/** 对齐 Miuix 0.9.5 TopAppBarBandBrush 的 16 段 Perlin smootherstep 渐变遮罩，首尾一二阶导数归零消除马赫带 */
private fun topBarSmootherstepBrush(bg: Color, strength: Float): Brush {
    val stops = Array(17) { i ->
        val t = i / 16f
        val smooth = t * t * t * (t * (6f * t - 15f) + 10f)
        t to bg.copy(alpha = 0.9f * (1f - smooth) * strength)
    }
    return Brush.verticalGradient(colorStops = stops)
}

private val TopBarFeatherInset = 4.dp
private val TopBarFeatherTail = 24.dp
private val ListTopEdgeFeatherHeight = 20.dp
private val ListTopEdgeFeatherScrollRange = 28.dp

/**
 * 单矩形统一的顶栏实底 + 16 段纯 Perlin smootherstep 羽化渐变：
 * 首尾一二阶导数全归零（消除亮色背景斜率突变产生的马赫带白光），单次 drawRect 杜绝两矩形亚像素接缝。
 */
private fun topBarUnifiedFeatherBrush(
    bg: Color,
    strength: Float,
    solidHeight: Float,
    totalHeight: Float,
): Brush {
    val solidStop = (solidHeight / totalHeight).coerceIn(0f, 1f)
    val featherSpan = (1f - solidStop).coerceAtLeast(0f)
    val solidColor = bg.copy(alpha = strength)
    val stops = ArrayList<Pair<Float, Color>>(18)
    if (solidStop > 0f) {
        stops.add(0f to solidColor)
    }
    for (i in 0..16) {
        val t = i / 16f
        val smooth = t * t * t * (t * (6f * t - 15f) + 10f)
        val pos = solidStop + t * featherSpan
        stops.add(pos to bg.copy(alpha = (1f - smooth) * strength))
    }
    return Brush.verticalGradient(colorStops = stops.toTypedArray(), startY = 0f, endY = totalHeight)
}

/**
 * 固定头部下方列表顶缘 16 段纯 Perlin smootherstep 渐变：
 * 顶边 t=0 处一二阶导数归零，消除与上方纯色间隙衔接时的马赫带亮线；配合滚动距离跟手驱动，无盖幕感。
 */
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

/**
 * 叠放在持续延伸至顶栏后方列表之上的可展开头部遮罩（如首页搜索框）：
 * 随 [veilAlpha] 在 0..[solidHeightPx] 内与顶栏模糊平滑交叉淡化，并在底部衔接 20dp 纯 smootherstep 羽化尾；
 * [scrollProgress] 满值时走单矩形统一渐变（零亚像素接缝），未满时按滚动距离连续渐入。
 */
internal fun DrawScope.drawSearchHeaderVeil(
    bg: Color,
    veilAlpha: Float,
    solidHeightPx: Float,
    scrollProgress: Float,
    featherHeight: Dp = ListTopEdgeFeatherHeight,
) {
    if (veilAlpha <= 0.001f || solidHeightPx <= 0f) return
    val clampedScroll = scrollProgress.coerceIn(0f, 1f)
    val featherPx = featherHeight.toPx()
    if (clampedScroll <= 0.001f || featherPx <= 0f) {
        drawRect(
            color = bg.copy(alpha = veilAlpha),
            topLeft = Offset.Zero,
            size = Size(size.width, solidHeightPx),
        )
        return
    }
    if (clampedScroll >= 0.999f) {
        val totalHeight = solidHeightPx + featherPx
        drawRect(
            brush = topBarUnifiedFeatherBrush(
                bg = bg,
                strength = veilAlpha,
                solidHeight = solidHeightPx,
                totalHeight = totalHeight,
            ),
            topLeft = Offset.Zero,
            size = Size(size.width, totalHeight),
        )
    } else {
        drawRect(
            color = bg.copy(alpha = veilAlpha),
            topLeft = Offset.Zero,
            size = Size(size.width, solidHeightPx),
        )
        drawRect(
            brush = listEdgeFeatherBrush(
                bg = bg,
                strength = veilAlpha * clampedScroll,
                startY = solidHeightPx,
                endY = solidHeightPx + featherPx,
            ),
            topLeft = Offset(0f, solidHeightPx),
            size = Size(size.width, featherPx),
        )
    }
}

/**
 * 顶栏背后渐进模糊层（API 33+）：对齐 miuix 0.9.5-rc03 GlassTopAppBar 官方参数
 * （[top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults.ProgressiveBlurRadius] 32dp +
 * `ProgressiveBlur.Top.copy(curve = 0.6f)` + 16 段 Perlin smootherstep 遮罩）；
 * 仅在列表离开顶部（[active] = true）时平滑渐入，静止在顶部零离屏采样开销；
 * 无模糊采样源（[backdrop] 为 null，如 README WebView 页签或 API 29-32）时降级为
 * 单层「顶栏实底护字 + 内缩 4dp 起笔、向下延展 24dp 的纯 smootherstep 羽化尾」，无接缝无白光；
 * 只走 miuix-blur 引擎，不触发 glassPanel 着色器。
 */
@Composable
internal fun Modifier.topBarProgressiveBlur(
    backdrop: Backdrop?,
    active: Boolean = true,
): Modifier {
    val bg = MiuixTheme.colorScheme.background
    val motionEnabled = rememberMotionEnabled()
    val strength by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = if (motionEnabled) tween(Motion.PANEL) else snap(),
        label = "topBarBlurStrength",
    )
    if (backdrop == null) {
        return this.drawBehind {
            if (strength <= 0.001f) return@drawBehind
            val insetPx = TopBarFeatherInset.toPx().coerceAtMost(size.height)
            val solidHeight = (size.height - insetPx).coerceAtLeast(0f)
            val totalHeight = size.height + TopBarFeatherTail.toPx()
            if (totalHeight > 0f) {
                drawRect(
                    brush = topBarUnifiedFeatherBrush(bg, strength, solidHeight = solidHeight, totalHeight = totalHeight),
                    topLeft = Offset.Zero,
                    size = Size(size.width, totalHeight),
                )
            }
        }
    }
    // drawBackdrop 常驻修饰符链（不在首次滚动时动态挂载），避免首次下滑触发布局重排掉帧
    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { RectangleShape },
            effects = {
                if (strength > 0.001f) {
                    val r = top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults.ProgressiveBlurRadius.toPx() * strength
                    progressiveBlur(r, r, TopBarProgressiveGradient)
                }
            },
        )
        .drawBehind {
            if (strength > 0.001f) {
                drawRect(brush = topBarSmootherstepBrush(bg, strength))
            }
        }
}

/**
 * 列表是否已离开顶部（供顶栏渐进模糊等首帧视觉门控使用）：
 * Navigation 3 返回恢复 `rememberLazyListState` 时，`firstVisibleItemIndex/Offset` 在首帧即已恢复，
 * 而 `canScrollBackward` 要等首次布局后才变为 true；同步检查偏移量可避免返回瞬间顶栏先透明再重跑模糊淡入动画。
 */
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

/**
 * 固定头部（搜索框 / 分段页签）下方的滚动区顶部柔和羽化遮罩：
 * 强度由 [progress] 随滚动距离在绘制阶段连续驱动（避免轻触 1px 突然盖幕），[enabled] 切换时走
 * `Motion.PANEL` 平滑开合；采用 22dp 二次衰减渐变，既消除卡片顶边硬切线，又不留偏灰雾带。
 * 若配合 `Modifier.verticalScroll` 使用，须写在 `verticalScroll` 之前以对齐视口顶边。
 */
@Composable
internal fun Modifier.topEdgeFeather(
    progress: Density.() -> Float,
    enabled: Boolean = true,
    height: Dp = ListTopEdgeFeatherHeight,
): Modifier {
    val bg = MiuixTheme.colorScheme.background
    val motionEnabled = rememberMotionEnabled()
    val gate by animateFloatAsState(
        targetValue = if (enabled) 1f else 0f,
        animationSpec = if (motionEnabled) tween(Motion.PANEL) else snap(),
        label = "topEdgeFeatherGate",
    )
    return this.drawWithContent {
        drawContent()
        if (gate <= 0.001f) return@drawWithContent
        val strength = progress().coerceIn(0f, 1f) * gate
        if (strength <= 0.001f) return@drawWithContent
        val featherPx = height.toPx().coerceAtMost(size.height)
        if (featherPx > 0f) {
            drawRect(
                brush = listEdgeFeatherBrush(bg, strength, endY = featherPx),
                topLeft = Offset.Zero,
                size = Size(size.width, featherPx),
            )
        }
    }
}

/**
 * 全应用的底部弹层挂载于根 Scaffold，使用 [GlassBottomSheet] 的默认背景遮罩。
 * 支持玻璃效果时面板采样背后的页面，旧系统使用不透明面板。内容区预留导航栏空间。
 */
@Composable
internal fun CandySheet(
    show: Boolean,
    onDismissRequest: (() -> Unit)?,
    modifier: Modifier = Modifier,
    title: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    GlassBottomSheet(
        show = show,
        backdrop = LocalAppBackdrop.current,
        modifier = modifier,
        renderInRootScaffold = true,
        title = title,
        startAction = startAction,
        containerColor = MiuixTheme.colorScheme.surfaceContainer,
        allowDismiss = onDismissRequest != null,
        onDismissRequest = onDismissRequest ?: {},
        onDismissFinished = onDismissFinished,
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
        ) {
            content()
        }
    }
}
