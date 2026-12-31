package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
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
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.LocalRootBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.pressable

/** 浮层内容当前是否渲染在玻璃面上（由 [CandyDialog] 的玻璃分支提供），供浮层内输入框切换为 GlassTextField */
internal val LocalGlassSheetSurface = androidx.compose.runtime.staticCompositionLocalOf { false }

/** 当前内容是否位于 [CandyDialog] 浮层内（含实底与玻璃两种模式），供实底输入框与控件自动适配浮层色阶 */
internal val LocalInSheetSurface = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * 浮层内克制按压反馈：
 * - 浅色液态玻璃浮层中，`SheetCard` 亮白底（~245）仅比外层玻璃面（~228）高约 17 级，
 *   全局默认 10% 黑叠色会把按下行压到 ~225，低于外层底板并导致首/末行轮廓融底；
 * - 深色实底浮层中，L1 卡片（#171A20）比 L3 浮层（#252A34）暗 14 级，默认 10% 白叠色会越过 L3 造成层级倒挂；
 * - 按浮层表面档位收轻叠色深度，既保留清晰即时的按压/聚焦反馈，又保持卡片轮廓与圆角完整不融底。
 */
private data class SheetPressIndication(
    val color: Color,
    val pressedAlpha: Float,
    val hoverFocusAlpha: Float,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        SheetPressIndicationNode(interactionSource, color, pressedAlpha, hoverFocusAlpha)
}

private class SheetPressIndicationNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
    private val pressedAlpha: Float,
    private val hoverFocusAlpha: Float,
) : Modifier.Node(), DrawModifierNode {
    private val alphaAnim = Animatable(0f)
    private var animJob: kotlinx.coroutines.Job? = null

    override fun onAttach() {
        coroutineScope.launch {
            var pressCount = 0
            var hoverCount = 0
            var focusCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressCount++
                    is PressInteraction.Release -> pressCount = (pressCount - 1).coerceAtLeast(0)
                    is PressInteraction.Cancel -> pressCount = (pressCount - 1).coerceAtLeast(0)
                    is HoverInteraction.Enter -> hoverCount++
                    is HoverInteraction.Exit -> hoverCount = (hoverCount - 1).coerceAtLeast(0)
                    is FocusInteraction.Focus -> focusCount++
                    is FocusInteraction.Unfocus -> focusCount = (focusCount - 1).coerceAtLeast(0)
                }
                val target = when {
                    pressCount > 0 -> pressedAlpha
                    hoverCount > 0 || focusCount > 0 -> hoverFocusAlpha
                    else -> 0f
                }
                val duration = if (target > alphaAnim.value) 80 else 150
                animJob?.cancel()
                animJob = launch {
                    alphaAnim.animateTo(target, animationSpec = tween(durationMillis = duration)) {
                        invalidateDraw()
                    }
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val a = alphaAnim.value
        if (a > 0.001f) {
            drawRect(color = color.copy(alpha = a))
        }
    }
}

@Composable
private fun rememberSheetIndication(
    isGlass: Boolean,
    dark: Boolean,
): androidx.compose.foundation.Indication {
    val fallback = LocalIndication.current
    val tint = MiuixTheme.colorScheme.onBackground
    return when {
        isGlass && !dark -> remember(tint) {
            SheetPressIndication(color = tint, pressedAlpha = 0.045f, hoverFocusAlpha = 0.03f)
        }
        isGlass && dark -> remember(tint) {
            SheetPressIndication(color = tint, pressedAlpha = 0.06f, hoverFocusAlpha = 0.04f)
        }
        dark -> remember(tint) {
            SheetPressIndication(color = tint, pressedAlpha = 0.05f, hoverFocusAlpha = 0.035f)
        }
        else -> fallback
    }
}

/**
 * 浮层内部卡片统一底色（DESIGN.md §2.2 & §6.5；开启液态玻璃时改用 [GlassCardDefaults.color] 半透明填充）：
 * - 浅色模式 L3 浮层为纯白 `#FFFFFF`，内部卡片使用 L0 `#F4F6F9` 形成清晰明度差；
 * - 深色模式 L3 浮层为 `#252A34`，内部卡片使用 L1 `#171A20` 拉开清晰明度差、避免与浮层融边。
 */
@Composable
internal fun sheetCardColor(): Color {
    // 玻璃浮层内改用 miuix 官方 GlassCard 的半透明填充，让模糊后的页面透出，避免实色「膏药」
    if (isGlassSheetSurface()) return GlassCardDefaults.color()
    val scheme = MiuixTheme.colorScheme
    return if (LocalDarkTheme.current) scheme.surfaceContainer else scheme.background
}

/** 浮层当前是否渲染为玻璃面（开关开启 且 根 Backdrop 可用）；与 [CandyDialog] / [CandyConfirmDialog] 判定一致 */
@Composable
internal fun isGlassSheetSurface(): Boolean =
    LocalGlassEffectEnabled.current && LocalRootBackdrop.current != null

/** 浮层内卡片/区块外框描边色：统一走 `outline`（深色下与 L3 浮层拉开清晰边界，避免与 `dividerLine` 融边） */
@Composable
internal fun sheetCardBorderColor(): Color = MiuixTheme.colorScheme.outline

/**
 * 浮层内部分隔线色（4 态自适配：浅/深色 × 实底/液态玻璃，并兼容 Monet 动态取色）：
 * - 浅色实底浮层内卡片为 L0 (`#F4F6F9`)，普通 `dividerLine` (`#E6EBF2`) 对比度仅 1.10:1 几乎隐身；
 * - 液态玻璃浮层上半透明表面同样会吞掉固定实色分隔线；
 * - 统一改用基于 `onSurface` 的半透明发丝线（浅底 10%、深底/浅玻璃 11%、深玻璃 12%），在 0.5dp 线宽下保持清晰克制。
 */
@Composable
internal fun sheetDividerColor(): Color {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val alpha = when {
        isGlassSheetSurface() -> if (dark) 0.12f else 0.11f
        dark -> 0.11f
        else -> 0.10f
    }
    return scheme.onSurface.copy(alpha = alpha)
}

/**
 * 浮层内统一卡片容器（Miuix 原生 [Card]，零自绘描边）：
 * 浅色 L3 浮层内嵌 L0 实底卡片，深色 L3 浮层内嵌 L1 实底卡片，靠色阶与 Squircle 圆角建立层次。
 */
@Composable
internal fun SheetCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CandyRadius.Control,
    backgroundColor: Color = sheetCardColor(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = cornerRadius,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(color = backgroundColor),
        content = content,
    )
}

/**
 * 浮层内「危险次级操作」按钮（删除安装包、清空崩溃日志等）：中性底 + 细描边 + 警示色图标与文字，
 * 层级低于 [PrimaryButton] / [SecondaryButton]，不抢主操作风头。描边保留是因为它是按钮而非卡片，
 * 半透明玻璃面上需要边缘来界定可点击范围。
 */
@Composable
internal fun SheetDestructiveAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @androidx.annotation.DrawableRes iconRes: Int = R.drawable.ic_delete,
    maxLines: Int = 1,
    tabularNumbers: Boolean = false,
) {
    val semantic = io.candy.tick.ui.theme.LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val pressSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (motion) {
                    Modifier.pressable(pressSrc, top.yukonga.miuix.kmp.utils.SinkFeedback())
                } else Modifier,
            )
            .squircleSurface(color = sheetCardColor(), cornerRadius = CandyRadius.Control)
            .squircleBorder(
                width = CandyStroke.Hairline,
                color = sheetCardBorderColor(),
                cornerRadius = CandyRadius.Control,
            )
            .clickable(
                interactionSource = pressSrc,
                indication = androidx.compose.foundation.LocalIndication.current,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, androidx.compose.ui.Alignment.CenterHorizontally),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(iconRes),
            contentDescription = null,
            tint = semantic.error,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2.copy(
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                fontFeatureSettings = if (tabularNumbers) "tnum" else null,
            ),
            color = semantic.error,
            maxLines = maxLines,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

/**
 * 浮层内选中行底色：
 * - 浅色 L3（`#FFFFFF`）上 `primaryContainer`（`#E8F0FE`）明度与色相区分已足够鲜明；
 * - 深色 L3 上 `DarkPrimaryContainer` 明度偏暗，改用克制的 `primary` 叠色（液态玻璃 14%、实底 16%），
 *   既与深色卡片拉开清晰钴蓝层次，又避免过高 alpha 在深色玻璃上泛白发灰（兼容 Monet）。
 */
@Composable
internal fun sheetSelectedRowColor(): Color {
    val scheme = MiuixTheme.colorScheme
    if (!LocalDarkTheme.current) return scheme.primaryContainer
    val alpha = if (isGlassSheetSurface()) 0.14f else 0.16f
    return scheme.primary.copy(alpha = alpha)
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
    // 开启液态玻璃时由 GlassTopAppBar(progressiveBlur = true) 接管顶部渐进模糊，不再叠加手写纯色羽化
    if (LocalGlassEffectEnabled.current) return this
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
 * 居中多行说明文本（首帧同步防孤儿折行）：
 * - 单行能放下或自然折行已均衡时原样展示；
 * - 末行过短（中文 ≤ 4 字、英文仅 1 词或末行宽不足前一行 30%）时，在不增加总行数的前提下
 *   优先在语义标点（`，。；、：`、` · ` 或英文 `, ; . `）后断行，既不劈开中文词组，也不出现孤儿尾字。
 */
@Composable
internal fun BalancedCenteredText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    fillWidth: Boolean = false,
) {
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val maxWidthPx = constraints.maxWidth
        val displayText = remember(text, style, maxWidthPx) {
            resolveBalancedCenteredText(text, style, maxWidthPx, textMeasurer)
        }
        Text(
            text = displayText,
            style = style,
            color = color,
            textAlign = TextAlign.Center,
            minLines = minLines,
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
        )
    }
}

@Composable
private fun SheetSummaryText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    BalancedCenteredText(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = color,
        modifier = modifier,
        fillWidth = true,
    )
}

private fun resolveBalancedCenteredText(
    text: String,
    style: TextStyle,
    maxWidthPx: Int,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
): String {
    if (maxWidthPx <= 0 || text.contains('\n')) return text
    val measureConstraints = Constraints(maxWidth = maxWidthPx)
    val base = textMeasurer.measure(text = text, style = style, constraints = measureConstraints)
    if (base.lineCount <= 1) return text

    val lastLine = base.lineCount - 1
    val lastText = text.substring(
        base.getLineStart(lastLine),
        base.getLineEnd(lastLine, visibleEnd = true),
    ).trim()
    val lastWidth = (base.getLineRight(lastLine) - base.getLineLeft(lastLine)).coerceAtLeast(0f)
    val prevWidth = (base.getLineRight(lastLine - 1) - base.getLineLeft(lastLine - 1)).coerceAtLeast(0f)
    val hasCjk = text.any { it.code in 0x4E00..0x9FFF || it.code in 0x3400..0x4DBF }
    val isOrphan = if (hasCjk) {
        lastText.length <= 4 || (prevWidth > 0f && lastWidth / prevWidth < 0.30f)
    } else {
        !lastText.contains(' ') || (prevWidth > 0f && lastWidth / prevWidth < 0.30f)
    }
    if (!isOrphan) return text

    val candidates = buildList {
        for (i in 1 until text.length - 1) {
            val ch = text[i]
            val next = text[i + 1]
            val isCjkBreak = (ch == '，' || ch == '。' || ch == '；' || ch == '、' || ch == '：' || ch == '·') &&
                next != '）' && next != '」' && next != '”' && next != '》'
            val isAsciiBreak = (ch == ',' || ch == ';' || ch == '.') && next == ' '
            if (isCjkBreak || isAsciiBreak) add(i + 1)
        }
    }
    if (candidates.isEmpty()) return text

    var bestText: String? = null
    var bestRatio = 0f
    for (breakIdx in candidates) {
        val left = text.substring(0, breakIdx).trimEnd()
        val right = text.substring(breakIdx).trimStart()
        if (left.isEmpty() || right.isEmpty()) continue
        val candidate = "$left\n$right"
        val measured = textMeasurer.measure(text = candidate, style = style, constraints = measureConstraints)
        if (measured.lineCount > base.lineCount) continue
        var minW = Float.MAX_VALUE
        var maxW = 0f
        for (line in 0 until measured.lineCount) {
            val w = (measured.getLineRight(line) - measured.getLineLeft(line)).coerceAtLeast(0f)
            if (w < minW) minW = w
            if (w > maxW) maxW = w
        }
        if (maxW <= 0f) continue
        val ratio = minW / maxW
        if (ratio > bestRatio) {
            bestRatio = ratio
            bestText = candidate
        }
    }
    return bestText ?: text
}

/**
 * 全应用浮层统一封装（基于 miuix-ui 0.9.5-rc08 原生 `OverlayBottomSheet`）：
 * - 全应用唯一浮层载体：贴底贴边、20dp 顶圆角、支持手势下拉关闭；
 * - 统一采用 L3 实底表面（`surfaceContainerHighest`）+ 色板冷墨遮罩（`DarkWindowDimming` / `LightWindowDimming`）；
 * - 统一处理导航栏与软键盘避让、[CandySheetTracker] 占位计数及 [toastClearance] 避让。
 */
@Composable
internal fun CandyDialog(
    show: Boolean,
    onDismissRequest: (() -> Unit)?,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    onDismissFinished: (() -> Unit)? = null,
    toastClearance: Dp = 0.dp,
    trackOccupancy: Boolean = true,
    contentHorizontalPadding: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    val releaseOccupancy = rememberOverlayOccupancyRelease(show, trackOccupancy)
    DismissKeyboardOnOverlayToggle(show)
    LaunchedEffect(show) {
        if (show) Feedback.dismissActionable()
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
    val glassEnabled = LocalGlassEffectEnabled.current
    val rootBackdrop = LocalRootBackdrop.current
    val dim = if (dark) DarkWindowDimming else LightWindowDimming
    val bodyContent: @Composable () -> Unit = {
        // 底板通底铺满，内部内容统一避让横屏挖孔/三键栏、底部手势条与软键盘，并在宽屏下居中限宽 640dp 对齐主内容列
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                        .union(
                            WindowInsets.navigationBars.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                            ),
                        ),
                )
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = AdaptiveLayout.MaxContentWidth)
                    .fillMaxWidth()
                    .testTag("candy_sheet_body")
                    .padding(horizontal = contentHorizontalPadding)
                    .padding(top = if (title == null) 12.dp else 0.dp, bottom = 16.dp),
            ) {
                if (!summary.isNullOrBlank()) {
                    SheetSummaryText(
                        text = summary,
                        color = scheme.onSurfaceContainerVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .padding(bottom = 14.dp),
                    )
                }
                content()
            }
        }
    }
    val useGlass = glassEnabled && rootBackdrop != null
    val sheetIndication = rememberSheetIndication(isGlass = useGlass, dark = dark)
    if (useGlass) {
        GlassBottomSheet(
            show = show,
            onDismissRequest = onDismissRequest ?: {},
            backdrop = rootBackdrop,
            modifier = modifier,
            title = title,
            cornerRadius = CandyRadius.Sheet,
            containerColor = GlassBottomSheetDefaults.containerColor(),
            dimColor = dim,
            insideMargin = DpSize(0.dp, 0.dp),
            defaultWindowInsetsPadding = false,
            renderInRootScaffold = true,
            allowDismiss = onDismissRequest != null,
            onDismissFinished = {
                releaseOccupancy?.invoke()
                onDismissFinished?.invoke()
            },
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalGlassSheetSurface provides true,
                LocalInSheetSurface provides true,
                LocalIndication provides sheetIndication,
            ) {
                bodyContent()
            }
        }
    } else {
        OverlayBottomSheet(
            show = show,
            modifier = modifier,
            title = title,
            backgroundColor = scheme.surfaceContainerHighest,
            cornerRadius = CandyRadius.Sheet,
            // 固定使用色板冷墨遮罩（DESIGN.md §2.2），避免 Monet 模式下被覆写为纯黑
            dimColor = dim,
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
            androidx.compose.runtime.CompositionLocalProvider(
                LocalInSheetSurface provides true,
                LocalIndication provides sheetIndication,
            ) {
                bodyContent()
            }
        }
    }
}

/**
 * 全应用短确认/提示对话框（基于 miuix-glass 原生 [GlassDialog]）：
 * - 开启液态玻璃时采样 [LocalRootBackdrop] 呈现通透玻璃质感与高光描边；
 * - 关闭液态玻璃或 API < 33 时自动传入 `backdrop = null` 回退 L3 实底表面；
 * - 统一处理软键盘收起与 [CandySheetTracker] 占位计数。
 */
@Composable
internal fun CandyConfirmDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    onDismissFinished: (() -> Unit)? = null,
    trackOccupancy: Boolean = true,
    content: @Composable () -> Unit,
) {
    val releaseOccupancy = rememberOverlayOccupancyRelease(show, trackOccupancy)
    DismissKeyboardOnOverlayToggle(show)
    LaunchedEffect(show) {
        if (show) Feedback.dismissActionable()
    }
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val glassEnabled = LocalGlassEffectEnabled.current
    val backdrop = if (glassEnabled) LocalRootBackdrop.current else null
    val sheetIndication = rememberSheetIndication(isGlass = backdrop != null, dark = dark)
    GlassDialog(
        show = show,
        onDismissRequest = onDismissRequest,
        backdrop = backdrop,
        modifier = modifier,
        title = title,
        summary = summary,
        containerColor = if (backdrop != null) GlassDialogDefaults.containerColor() else scheme.surfaceContainerHighest,
        dimColor = if (dark) DarkWindowDimming else LightWindowDimming,
        renderInRootScaffold = true,
        onDismissFinished = {
            releaseOccupancy?.invoke()
            onDismissFinished?.invoke()
        },
        content = {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalInSheetSurface provides true,
                LocalGlassSheetSurface provides (backdrop != null),
                LocalIndication provides sheetIndication,
                content = content,
            )
        },
    )
}

/** [CandyConfirmDialog] 内部统一操作按钮，直接委托 [GlassDialogButton]。 */
@Composable
internal fun CandyConfirmButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
    enabled: Boolean = true,
) {
    GlassDialogButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        role = role,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.button,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

/** 排序弹窗单选项模型，供订阅列表排序与商店已安装排序共用。 */
internal data class SortSheetOption<T>(
    val value: T,
    val title: String,
    val summary: String,
    val ascending: Boolean,
)

/**
 * 全应用统一的排序弹窗（基于 [CandyDialog] + 原生 [SheetCard] + Miuix 原生 [top.yukonga.miuix.kmp.basic.BasicComponent]）：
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
    CandyDialog(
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
                        targetValue = if (isCurrent) selectedAccent else scheme.onSurface,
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
