package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import io.candy.tick.R
import kotlin.math.abs
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.verticalScrollBar
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ScrollToTopTitle(
    text: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actionLabel: Int = R.string.scroll_to_top,
    style: TextStyle = MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.Medium),
    alignment: Alignment = Alignment.CenterStart,
    animateText: Boolean = false,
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
    }
}

/** Occupies the Miuix title row, which already provides the top and bottom spacing. */
@Composable
internal fun SheetScrollToTopTitle(
    text: String,
    canScroll: Boolean,
    scrollToTop: suspend (Boolean) -> Unit,
    // 统一 40dp：使所有带可滚标题的浮层（排序 / 关联应用 / 切换分支）与普通 title 浮层上下留白一致
    minHeight: Dp = 40.dp,
    animateText: Boolean = false,
    subtitle: String? = null,
) {
    val scope = rememberCoroutineScope()
    val animated = rememberMotionEnabled()
    val onClick: (() -> Unit)? = if (canScroll) {
        { scope.launch { scrollToTop(animated) } }
    } else null
    @Composable
    fun titleText(value: String) {
        Text(
            text = value,
            fontSize = MiuixTheme.textStyles.title4.fontSize,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .titleAction(onClick)
            .sizeIn(minWidth = 48.dp, minHeight = minHeight),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (animateText) {
                AnimatedContent(
                    targetState = text,
                    contentAlignment = Alignment.Center,
                    transitionSpec = { statusTextTransition(animated) },
                    label = "sheetScrollToTopTitle",
                ) { titleText(it) }
            } else {
                titleText(text)
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = !subtitle.isNullOrBlank(),
                enter = if (animated) {
                    androidx.compose.animation.expandVertically(
                        animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                    ) + fadeIn(tween(Motion.MICRO))
                } else androidx.compose.animation.EnterTransition.None,
                exit = if (animated) {
                    androidx.compose.animation.shrinkVertically(
                        animationSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                    ) + fadeOut(tween(Motion.PRESS))
                } else androidx.compose.animation.ExitTransition.None,
            ) {
                var lastSubtitle by remember { mutableStateOf(subtitle) }
                if (!subtitle.isNullOrBlank()) lastSubtitle = subtitle
                lastSubtitle?.let { sub ->
                    Text(
                        text = sub,
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Modifier.titleAction(onClick: (() -> Unit)?, actionLabel: Int = R.string.scroll_to_top): Modifier {
    if (onClick == null) return semantics { heading() }
    var focused by remember { mutableStateOf(false) }
    val focusRing = if (focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard) {
        Modifier.border(1.dp, MiuixTheme.colorScheme.primaryVariant, RoundedCornerShape(10.dp))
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

/** 二级页面统一顶栏：返回钮 + 左对齐 title3 标题 + 可选右侧操作槽。 */
@Composable
internal fun SecondaryScrollToTopBar(
    title: String,
    onBack: () -> Unit,
    onTitleClick: () -> Unit,
    endActions: (@Composable RowScope.() -> Unit)? = null,
) {
    val backInset = TopAppBarDefaults.NavigationIconPadding
    SmallTopAppBar(
        title = "",
        color = Color.Transparent,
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
