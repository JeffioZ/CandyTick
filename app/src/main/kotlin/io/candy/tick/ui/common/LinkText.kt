package io.candy.tick.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.core.net.toUri
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LabelStrongStyle
import io.candy.tick.ui.theme.OpticalCenterLineHeightStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全局轻量文字按钮 / 外部链接统一组件（状态页次级动作、商店浮层底栏、GitHub 外链、Token 帮助共用）：
 * - 原生克制无下划线风格，以 `primaryVariant` + `Medium` 字重 + 光学居中建立可点辨识度；
 * - [showIcon] 为 true 时展示 `15dp` 外链图标，也可通过 [leadingIcon] 指定应用内语义图标；
 * - 外层保证 `48×48dp` 触控热区，内层按压态走全局 `MiuixIndication` + 8dp Squircle 墨迹与键盘焦点环；
 * - [alignInk] 将图标/文字左缘与上方正文对齐（用等量负偏移抵消水平墨迹内衬）。
 */
@Composable
fun LinkText(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showIcon: Boolean = false,
    @DrawableRes leadingIcon: Int? = null,
    textStyle: TextStyle = LabelStrongStyle.copy(lineHeightStyle = OpticalCenterLineHeightStyle),
    spaceAfter: Dp = 0.dp,
    alignInk: Boolean = false,
    alignment: Alignment = Alignment.CenterStart,
    contentColor: Color = Color.Unspecified,
) {
    val inset = maxOf(4.dp, spaceAfter)
    val activeColor = if (contentColor != Color.Unspecified) contentColor else MiuixTheme.colorScheme.primaryVariant
    val tint = if (enabled) {
        activeColor
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    }
    val resolvedIcon = leadingIcon ?: if (showIcon) R.drawable.ic_external_link else null
    val alignedModifier = when {
        !alignInk -> modifier
        alignment == Alignment.CenterEnd || alignment == Alignment.TopEnd || alignment == Alignment.BottomEnd ->
            modifier.offset(x = TextActionInset)
        else -> modifier.offset(x = -TextActionInset)
    }
    CompactTextAction(
        onClick = onClick,
        enabled = enabled,
        // offset(x) 按「起始/结束侧」镜像，RTL 下同样朝外扩抵消墨迹内衬
        modifier = alignedModifier,
        hitAreaPadding = PaddingValues(top = inset, bottom = (inset - spaceAfter).coerceAtLeast(0.dp)),
        alignment = alignment,
        spacing = 5.dp,
    ) {
        if (resolvedIcon != null) {
            Icon(
                imageVector = ImageVector.vectorResource(resolvedIcon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = text,
            style = textStyle,
            color = tint,
        )
    }
}

/** 文字动作墨迹块的水平内衬：按下时色块与图标/文字的间距 */
internal val TextActionInset = 8.dp

/** Keep the tap target generous while the tinted surface hugs the icon and label. */
@Composable
internal fun CompactTextAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hitAreaPadding: PaddingValues = PaddingValues(0.dp),
    enabled: Boolean = true,
    surface: Color = Color.Transparent,
    // 行内文字链用默认 Start（墨迹贴文本流）；行尾独立动作传 Center——48dp 触摸区内
    // 芯片居中后墨迹两侧对称，与邻居/卡片边缘的视觉间距相等（DownloadProgress 取消钮）
    alignment: Alignment = Alignment.CenterStart,
    spacing: Dp = 6.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    var focused by remember { mutableStateOf(false) }
    val focusRing = if (focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard) {
        Modifier.squircleBorder(
            width = CandyStroke.Focus,
            color = MiuixTheme.colorScheme.primaryVariant,
            cornerRadius = CandyRadius.Compact,
        )
    } else Modifier
    Box(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(hitAreaPadding),
        contentAlignment = alignment,
    ) {
        Row(
            modifier = Modifier
                .then(focusRing)
                .squircleSurface(color = surface, cornerRadius = CandyRadius.Compact)
                .indication(source, indication)
                .padding(horizontal = TextActionInset, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

@Composable
internal fun rememberExternalUriHandler(): UriHandler {
    val delegate = LocalUriHandler.current
    val feedback = io.candy.tick.core.ui.LocalFeedbackController.current
    val openFailed = stringResource(R.string.open_failed)
    return remember(delegate, feedback, openFailed) {
        object : UriHandler {
            override fun openUri(uri: String) {
                fun showError() {
                    if (feedback != null) {
                        feedback.show(openFailed, true, null, "E-LINK", null, null, false)
                    } else {
                        Feedback.show(openFailed, isError = true, errorCode = "E-LINK")
                    }
                }
                try {
                    when (uri.toUri().scheme?.lowercase()) {
                        "http", "https", "mailto" -> delegate.openUri(uri)
                        else -> showError()
                    }
                } catch (_: RuntimeException) {
                    showError()
                }
            }
        }
    }
}
