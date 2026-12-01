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
    style: TextStyle = MiuixTheme.textStyles.title4,
    animateText: Boolean = false,
) {
    val duration = if (animateText && rememberMotionEnabled()) Motion.PHASE else 0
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
        contentAlignment = Alignment.Center,
    ) {
        if (animateText) {
            AnimatedContent(
                targetState = text,
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    (fadeIn(tween(duration)) togetherWith fadeOut(tween(duration / 2)))
                        .using(SizeTransform(clip = false) { _, _ -> tween(duration, easing = Motion.Decelerate) })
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
) {
    val scope = rememberCoroutineScope()
    val animated = rememberMotionEnabled()
    val onClick: (() -> Unit)? = if (canScroll) {
        { scope.launch { scrollToTop(animated) } }
    } else null
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .titleAction(onClick)
            .sizeIn(minWidth = 48.dp, minHeight = minHeight),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = MiuixTheme.textStyles.title4.fontSize,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            color = MiuixTheme.colorScheme.onSurface,
        )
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

/** A centered, tappable title in Miuix's inset-aware small app bar. */
@Composable
internal fun CenteredScrollToTopBar(
    title: String,
    onBack: () -> Unit,
    onTitleClick: () -> Unit,
    endActionWidth: Dp = 48.dp,
    endAction: (@Composable () -> Unit)? = null,
) {
    val backInset = TopAppBarDefaults.NavigationIconPadding
    SmallTopAppBar(
        title = "",
        color = Color.Transparent,
        navigationIconPadding = 0.dp,
        navigationIcon = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ScrollToTopTitle(
                    text = title,
                    onClick = onTitleClick,
                    modifier = Modifier.padding(horizontal = backInset + maxOf(48.dp, endActionWidth)),
                    style = MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.Medium),
                )
                PressIconButton(
                    onClick = onBack,
                    contentDescription = stringResource(R.string.back),
                    containerColor = Color.Unspecified,
                    glass = true,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = backInset),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onBackground,
                    )
                }
                if (endAction != null) {
                    Box(modifier = Modifier.align(Alignment.CenterEnd).padding(end = backInset)) {
                        endAction()
                    }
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
    // 长距离先跳到目标附近再动画收尾：直达 0 的长动画途经未测量内容
    //（如第一个版本展开的更新日志）时会中途重新估算目标，表现为
    //「先滚到一半停顿、再滚到顶」的两段式
    if (firstVisibleItemIndex > 1) scrollToItem(1)
    animateScrollToItem(0)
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
