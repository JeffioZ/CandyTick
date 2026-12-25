package io.candy.tick.ui.common

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 全应用统一的多形态窗口适配规格（手机竖屏 / 横屏 / 折叠屏 / 平板 / 分屏）：
 * - 手机竖屏（< 600dp）：保持原有全宽布局与底部导航栏，零视觉回退；
 * - 中等宽屏（600–839dp，折叠屏内屏竖持 / 分屏）与矮横屏（height < 480dp）：
 *   侧栏采用紧凑宽度（172dp），避免 262dp 宽侧栏挤压内容区；
 * - 大屏展开态（≥ 840dp 且 height ≥ 480dp，平板 / 折叠屏横持）：侧栏使用原生 250dp 宽栏；
 * - 宽屏内容列按模式分档：阅读/设置/弹层限宽 640dp（最佳行长），列表/商店/分析等操作页放宽至 720dp。
 */
internal object AdaptiveLayout {
    val RailBreakpoint: Dp = 600.dp
    val ExpandedRailBreakpoint: Dp = 840.dp
    val ShortHeightBreakpoint: Dp = 480.dp
    val MaxReadContentWidth: Dp = 640.dp
    val MaxOperateContentWidth: Dp = 720.dp
    val MaxContentWidth: Dp = MaxReadContentWidth
    val CompactGlassRailWidth: Dp = 172.dp

    fun shouldUseNavigationRail(maxWidth: Dp): Boolean = maxWidth >= RailBreakpoint

    fun isShortViewport(maxHeight: Dp): Boolean = maxHeight < ShortHeightBreakpoint

    /**
     * 计算液态玻璃侧边导航栏展开宽度：
     * - 平板/折叠屏横持（width ≥ 840dp 且 height ≥ 480dp）使用 Miuix 默认展开宽度（250dp）；
     * - 折叠屏内屏竖持、分屏（600–839dp）或手机横屏（height < 480dp）收敛为 172dp，
     *   在 5 语言 + 1.3× 字号 + 99+ 角标下不截断的同时为内容区多留出 78dp 宽度。
     */
    fun glassRailExpandedWidth(
        maxWidth: Dp,
        maxHeight: Dp,
        defaultExpandedWidth: Dp,
    ): Dp {
        if (maxWidth >= ExpandedRailBreakpoint && !isShortViewport(maxHeight)) {
            return defaultExpandedWidth
        }
        return minOf(CompactGlassRailWidth, defaultExpandedWidth)
    }

    /**
     * 计算液态玻璃侧栏在布局阶段为内容区让出的水平偏移（px）：
     * 防止任何异常比例把内容区挤压至 0px。
     */
    fun computeGlassRailContentInsetPx(
        railFootprintPx: Float,
        progress: Float,
        maxWidthPx: Int,
    ): Int {
        if (maxWidthPx <= 0 || railFootprintPx <= 0f) return 0
        val clampedProgress = progress.coerceIn(0f, 1f)
        return (railFootprintPx * clampedProgress)
            .roundToInt()
            .coerceIn(0, (maxWidthPx - 1).coerceAtLeast(0))
    }

    /**
     * 计算底部弹层内部视口高度（同时兼容常规竖屏/平板与 360–411dp 矮横屏）：
     * - 常规高度（≥ 600dp）：等价于 `(windowHeight * fraction).coerceIn(minHeight, maxHeight)`，竖屏零变化；
     * - 矮横屏 / 矮分屏：先按 `windowHeight * maxViewportFraction` 封顶，避免固定 minHeight 撑破屏幕顶/底边。
     */
    fun sheetViewportHeight(
        windowHeight: Dp,
        fraction: Float,
        minHeight: Dp,
        maxHeight: Dp,
        maxViewportFraction: Float = 0.56f,
    ): Dp {
        val safeCeiling = (windowHeight * maxViewportFraction).coerceAtLeast(120.dp)
        val effectiveMax = minOf(maxHeight, safeCeiling)
        val effectiveMin = minOf(minHeight, effectiveMax)
        return (windowHeight * fraction).coerceIn(effectiveMin, effectiveMax)
    }
}
