package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.DarkWindowDimming
import io.candy.tick.ui.theme.LightWindowDimming
import io.candy.tick.ui.theme.LocalDarkTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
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

/** 浮层内卡片/区块外框描边色：统一走 `outline`（深色下与 L3 浮层拉开清晰边界，避免与 `dividerLine` 融边） */
@Composable
internal fun sheetCardBorderColor(): Color = MiuixTheme.colorScheme.outline

/** 浮层内部分隔线色：统一走 `dividerLine` */
@Composable
internal fun sheetDividerColor(): Color = MiuixTheme.colorScheme.dividerLine

/**
 * 浮层内统一圆角描边卡片容器（miuix 原生 `squircleSurface` + `squircleBorder`）：
 * 收口全应用浮层内反复手写的 `RoundedCornerShape + clip + background + border`。
 */
@Composable
internal fun SheetCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CandyRadius.Control,
    backgroundColor: Color = sheetCardColor(),
    borderColor: Color = sheetCardBorderColor(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleSurface(color = backgroundColor, cornerRadius = cornerRadius)
            .squircleBorder(width = CandyStroke.Hairline, color = borderColor, cornerRadius = cornerRadius),
        content = content,
    )
}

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

@Composable
private fun rememberOverlayOccupancyRelease(
    show: Boolean,
    trackOccupancy: Boolean,
): (() -> Unit)? {
    if (!trackOccupancy) return null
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
    return remember(occupancyToken) {
        {
            if (!latestShow) {
                trackedShown = false
                CandySheetTracker.setActive(occupancyToken, false)
            }
        }
    }
}

/**
 * 弹层显隐切换时统一清焦点并收起软键盘：
 * - 打开时（false → true）：清掉底层页面输入框焦点，避免弹窗/抽屉被残留键盘顶起；
 * - 关闭时（true → false）：清掉浮层内部输入框焦点，避免退场动画期间键盘悬空；
 * - 初始挂载为 `show = false` 时不触发，避免干扰页面正常输入。
 */
@Composable
private fun DismissKeyboardOnOverlayToggle(show: Boolean) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var wasShown by remember { mutableStateOf(false) }
    LaunchedEffect(show) {
        if (show) {
            wasShown = true
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        } else if (wasShown) {
            wasShown = false
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
}

/**
 * 全应用轻量浮层弹窗统一封装（基于 miuix-ui 0.9.5-rc06 `OverlayDialog`）：
 * - 统一采用 L3 实底表面（`surfaceContainerHighest`）+ 色板冷墨遮罩（`DarkWindowDimming` / `LightWindowDimming`）；
 * - 自动纳入 [CandySheetTracker] 占位计数，避免与全局 `UpdateSheet` 并发叠层。
 */
@Composable
internal fun CandyDialog(
    show: Boolean,
    onDismissRequest: (() -> Unit)?,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    onDismissFinished: (() -> Unit)? = null,
    trackOccupancy: Boolean = true,
    content: @Composable () -> Unit,
) {
    val releaseOccupancy = rememberOverlayOccupancyRelease(show, trackOccupancy)
    DismissKeyboardOnOverlayToggle(show)
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    OverlayDialog(
        show = show,
        modifier = modifier,
        title = title,
        summary = summary,
        backgroundColor = scheme.surfaceContainerHighest,
        dimColor = if (dark) DarkWindowDimming else LightWindowDimming,
        renderInRootScaffold = true,
        onDismissRequest = onDismissRequest,
        onDismissFinished = {
            releaseOccupancy?.invoke()
            onDismissFinished?.invoke()
        },
        content = content,
    )
}

/**
 * 全应用底部弹层统一封装（基于 miuix-ui 0.9.5-rc06 `OverlayBottomSheet`）：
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
    val releaseOccupancy = rememberOverlayOccupancyRelease(show, trackOccupancy)
    DismissKeyboardOnOverlayToggle(show)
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
    OverlayBottomSheet(
        show = show,
        modifier = modifier,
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

/** 排序底部弹层单选项模型，供订阅列表排序与商店已安装排序共用。 */
internal data class SortSheetOption<T>(
    val value: T,
    val title: String,
    val summary: String,
    val ascending: Boolean,
)

/**
 * 全应用统一的排序底部弹层（基于 [CandySheet] 贴边抽屉 + [SheetCard] 描边卡片 + Miuix 原生 [top.yukonga.miuix.kmp.basic.BasicComponent]）：
 * 消除订阅页与商店页排序弹层的重复实现，保证选中态、方向箭头旋转、无障碍语义与卡片风格完全一致。
 */
@Composable
internal fun <T> CandySortSheet(
    show: Boolean,
    title: String,
    options: List<SortSheetOption<T>>,
    selectedValue: T,
    directionHint: String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: (() -> Unit)? = null,
) {
    val scroll = rememberScrollState()
    val motionEnabled = rememberMotionEnabled()
    LaunchedEffect(show) {
        if (show) scroll.scrollTo(0)
    }
    CandySheet(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        val scheme = MiuixTheme.colorScheme
        val selectedFill = sheetSelectedRowColor()
        val selectedAccent = sheetSelectedAccentColor()
        val dividerColor = sheetDividerColor()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.65f)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SheetCard {
                options.forEachIndexed { index, option ->
                    val isCurrent = option.value == selectedValue
                    val direction = stringResource(
                        if (option.ascending) R.string.sort_ascending else R.string.sort_descending,
                    )
                    val reverseAction = stringResource(
                        if (option.ascending) R.string.sort_use_descending else R.string.sort_use_ascending,
                    )
                    val rowBg by animateColorAsState(
                        targetValue = if (isCurrent) selectedFill else selectedFill.copy(alpha = 0f),
                        animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                        label = "sortRowBg",
                    )
                    val titleColor by animateColorAsState(
                        targetValue = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurface,
                        animationSpec = if (motionEnabled) tween(Motion.MICRO) else snap(),
                        label = "sortTitleColor",
                    )
                    BasicComponent(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .background(rowBg)
                            .semantics(mergeDescendants = true) {
                                selected = isCurrent
                                if (isCurrent) {
                                    stateDescription = direction
                                    onClick(label = reverseAction, action = null)
                                }
                            },
                        title = option.title,
                        titleColor = BasicComponentDefaults.titleColor(color = titleColor),
                        summary = option.summary,
                        endActions = {
                            var lastAscending by remember { mutableStateOf(option.ascending) }
                            SideEffect { if (isCurrent) lastAscending = option.ascending }
                            AnimatedVisibility(
                                visible = isCurrent,
                                enter = if (motionEnabled) {
                                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                        scaleIn(
                                            tween(Motion.MICRO, easing = Motion.Decelerate),
                                            initialScale = 0.85f,
                                        )
                                } else EnterTransition.None,
                                exit = if (motionEnabled) {
                                    fadeOut(tween(Motion.PRESS)) +
                                        scaleOut(tween(Motion.PRESS), targetScale = 0.85f)
                                } else ExitTransition.None,
                            ) {
                                val arrowRotation = animateFloatAsState(
                                    targetValue = if (lastAscending) 90f else -90f,
                                    animationSpec = if (motionEnabled) {
                                        tween(durationMillis = Motion.PANEL, easing = Motion.Decelerate)
                                    } else snap(),
                                    label = "sortArrowRotation",
                                )
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                                    contentDescription = null,
                                    tint = selectedAccent,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer { rotationZ = arrowRotation.value },
                                )
                            }
                        },
                        onClick = { onSelect(option.value) },
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    )
                    if (index < options.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = CandyStroke.Hairline,
                            color = dividerColor,
                        )
                    }
                }
            }
            Text(
                text = directionHint,
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}
