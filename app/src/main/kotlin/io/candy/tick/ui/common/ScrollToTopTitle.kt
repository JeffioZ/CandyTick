package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import io.candy.tick.R
import kotlin.math.abs
import kotlinx.coroutines.launch
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.verticalScrollBar
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ScrollToTopTitle(
    text: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actionLabel: Int = R.string.scroll_to_top,
    style: TextStyle = MiuixTheme.textStyles.title3,
    alignment: Alignment = Alignment.CenterStart,
    animateText: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val motion = rememberMotionEnabled()
    @Composable
    fun titleText(value: String) {
        Text(
            text = value,
            style = style,
            color = MiuixTheme.colorScheme.onBackground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Box(
        modifier = modifier
            .titleAction(onClick, actionLabel)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        contentAlignment = alignment,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (animateText) {
                AnimatedContent(
                    targetState = text,
                    contentAlignment = alignment,
                    transitionSpec = {
                        statusTextTransition(
                            motion = motion,
                            sizeTransform = SizeTransform(clip = false) { _, _ ->
                                if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                            },
                        )
                    },
                    label = "scrollToTopTitle",
                ) { titleText(it) }
            } else {
                titleText(text)
            }
            if (trailing != null) {
                Spacer(Modifier.width(6.dp))
                trailing()
            }
        }
    }
}

@Composable
private fun Modifier.titleAction(onClick: (() -> Unit)?, actionLabel: Int = R.string.scroll_to_top): Modifier {
    if (onClick == null) return semantics { heading() }
    var focused by remember { mutableStateOf(false) }
    val focusRing = if (focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard) {
        Modifier.squircleBorder(
            width = io.candy.tick.ui.theme.CandyStroke.Focus,
            color = MiuixTheme.colorScheme.primaryVariant,
            cornerRadius = io.candy.tick.ui.theme.CandyRadius.Inner,
        )
    } else Modifier
    return this
        .then(focusRing)
        .onFocusChanged { focused = it.isFocused }
        .clickable(
            interactionSource = null,
            indication = null,
            onClickLabel = stringResource(actionLabel),
            role = Role.Button,
            onClick = onClick,
        )
        .semantics { heading() }
}

/** Keep the title and buttons in one measured row. Very narrow windows can scroll to every action. */
@Composable
internal fun TopBarActionRow(minimum: Dp, content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = TopAppBarDefaults.NavigationIconPadding)) {
        val row = if (maxWidth < minimum) {
            Modifier.horizontalScroll(rememberScrollState()).width(minimum)
        } else Modifier.fillMaxWidth()
        Row(row, verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** 二级页面统一顶栏：返回钮 + 左对齐 title3 标题 + 可选右侧操作槽（支持液态玻璃与实底回退）。 */
@Composable
internal fun SecondaryScrollToTopBar(
    title: String,
    onBack: () -> Unit,
    onTitleClick: () -> Unit,
    backdrop: Backdrop? = null,
    isContentScrolled: Boolean = false,
    endActions: (@Composable RowScope.() -> Unit)? = null,
    bottomContent: (@Composable () -> Unit)? = null,
    enableBarProgressiveBlur: Boolean = true,
) {
    if (LocalGlassEffectEnabled.current && backdrop != null) {
        val bg = MiuixTheme.colorScheme.background
        val topBandBrush = when {
            !enableBarProgressiveBlur -> SolidColor(Color.Transparent)
            bottomContent != null -> Brush.verticalGradient(
                0.0f to bg.copy(alpha = 0.82f),
                0.45f to bg.copy(alpha = 0.28f),
                1.0f to Color.Transparent,
            )
            else -> GlassTopAppBarDefaults.bandBrush(bg)
        }
        GlassTopAppBar(
            title = "",
            isContentScrolled = isContentScrolled,
            expandable = false,
            progressiveBlur = enableBarProgressiveBlur,
            backdrop = backdrop,
            bandBrush = topBandBrush,
            navigationIcon = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = GlassTopAppBarDefaults.HorizontalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TopBarIconButton(
                        onClick = onBack,
                        contentDescription = stringResource(R.string.back),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    ScrollToTopTitle(
                        text = title,
                        onClick = onTitleClick,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = if (endActions != null) 8.dp else 0.dp),
                    )
                    if (endActions != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                        ) {
                            endActions()
                        }
                    }
                }
            },
            bottomContent = {
                bottomContent?.invoke()
            },
        )
        return
    }
    val backInset = TopAppBarDefaults.NavigationIconPadding
    val topBarContent: @Composable () -> Unit = {
        SmallTopAppBar(
            title = "",
            color = MiuixTheme.colorScheme.background,
            navigationIconPadding = 0.dp,
            navigationIcon = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = backInset),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PressIconButton(
                        onClick = onBack,
                        contentDescription = stringResource(R.string.back),
                        containerColor = Color.Unspecified,
                        outlined = true,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    ScrollToTopTitle(
                        text = title,
                        onClick = onTitleClick,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier.weight(1f).padding(end = 4.dp),
                    )
                    if (endActions != null) {
                        endActions()
                    }
                }
            },
        )
    }
    if (bottomContent != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.background),
        ) {
            topBarContent()
            bottomContent()
        }
    } else {
        topBarContent()
    }
}

internal suspend fun LazyListState.scrollToTop(animated: Boolean) {
    if (!canScrollBackward && !isScrollInProgress) return
    if (!animated) {
        scrollToItem(0)
        return
    }
    val info = layoutInfo
    val viewportH = info.viewportSize.height.coerceAtLeast(1)
    // 超远距离（超过 ~10 项或超长单 Item > 3 屏）先无感拉近，避免长距离久滚
    val landing = info.visibleItemsInfo.size.coerceIn(4, 6)
    when {
        firstVisibleItemIndex > landing + 6 -> scrollToItem(landing)
        firstVisibleItemScrollOffset > viewportH * 3 ->
            scrollToItem(firstVisibleItemIndex, viewportH * 3)
    }

    // 单段连续阻尼帧驱动回顶，替代 LazyListState.animateScrollToItem(0)：
    // - 连续速度曲线，不等高分组（设置页）不再「先顿一下再起第二段」
    // - 限制最大速度（约 4.5 屏/秒），详情页不一闪而过、首页单帧不集中塞爆重组
    // - 运行在 scroll {} 内，用户手指介入立即打断
    scroll {
        val maxSpeed = viewportH * 4.5f
        val minSpeed = viewportH * 0.10f
        var currentSpeed = minSpeed
        var lastNanos = 0L
        var elapsedSec = 0f
        while (canScrollBackward && elapsedSec < 1.2f) {
            val frameNanos = withFrameNanos { it }
            if (lastNanos == 0L) {
                lastNanos = frameNanos
                continue
            }
            val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            lastNanos = frameNanos
            elapsedSec += dt

            val curInfo = layoutInfo
            val visible = curInfo.visibleItemsInfo
            val item0 = visible.firstOrNull { it.index == 0 }
            val remainingPx = when {
                firstVisibleItemIndex == 0 -> firstVisibleItemScrollOffset.toFloat()
                item0 != null -> (-item0.offset).coerceAtLeast(0).toFloat()
                else -> {
                    val avgStride = if (visible.isNotEmpty()) {
                        visible.sumOf { it.size }.toFloat() / visible.size + curInfo.mainAxisItemSpacing
                    } else {
                        viewportH * 0.25f
                    }
                    firstVisibleItemIndex * avgStride + firstVisibleItemScrollOffset
                }
            }
            if (remainingPx <= 1.5f) {
                scrollBy(-remainingPx)
                break
            }
            val targetSpeed = (remainingPx * 8.5f).coerceIn(minSpeed, maxSpeed)
            val blend = (dt * 24f).coerceIn(0f, 1f)
            currentSpeed += (targetSpeed - currentSpeed) * blend
            val step = minOf(currentSpeed * dt, remainingPx)
            val consumed = scrollBy(-step)
            if (abs(consumed) < 0.5f) break
        }
    }
    if (canScrollBackward) scrollToItem(0)
}

internal suspend fun ScrollState.scrollToTop(animated: Boolean) {
    if (value == 0 && !isScrollInProgress) return
    if (animated) animateScrollTo(0) else scrollTo(0)
}

/**
 * 长列表右侧轻量滚动指示条（miuix 0.9.5 零重组 Modifier.Node 实现）：
 * 显式关闭交互（interactive = false），避免右缘 24dp 触控区与系统返回手势、
 * 卡片滑删及右侧动作钮竞争；3.64dp 宽 + 3.46dp 右边距落在列表行右侧留白内，不超一屏自动隐藏。
 */
@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun Modifier.candyScrollBar(
    state: ScrollableState,
    trackPadding: PaddingValues = PaddingValues(0.dp),
): Modifier = verticalScrollBar(
    state = state,
    trackPadding = trackPadding,
    interactive = false,
)
