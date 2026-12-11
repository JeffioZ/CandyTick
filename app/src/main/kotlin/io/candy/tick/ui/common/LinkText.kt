package io.candy.tick.ui.common

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全局文字链唯一样式（版本历史「查看完整更新说明」、设置「Token 帮助」等外链共用）：
 * footnote1 + 薄荷 primaryVariant + 下划线（色相近时下划线是「可点」的最强信号）。
 * showIcon 时带 13dp external_link 前缀（离开 App 的预期暗示）。
 * 自绘 clickable 无 ripple，padding 计入命中区。
 * [alignInk]：图标/文字落在所在文字流的起点上，而不是墨迹块的左缘（用等量负偏移抵消内衬）；
 * 用于链接正上方有正文、需要左缘对齐的场合。默认关。
 */
@Composable
fun LinkText(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showIcon: Boolean = false,
    spaceAfter: Dp = 0.dp,
    alignInk: Boolean = false,
    alignment: Alignment = Alignment.CenterStart,
) {
    // Count the parent's trailing gap once. The visible surface stays centred between
    // its neighbours even when a large font makes the tap target taller than 48dp.
    val inset = maxOf(8.dp, spaceAfter)
    val tint = if (enabled) {
        MiuixTheme.colorScheme.primaryVariant
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    }
    CompactTextAction(
        onClick = onClick,
        enabled = enabled,
        // offset(x) 按「起始侧」镜像，RTL 下同样是朝文字流起点外扩
        modifier = if (alignInk) modifier.offset(x = -TextActionInset) else modifier,
        hitAreaPadding = PaddingValues(top = inset, bottom = inset - spaceAfter),
        alignment = alignment,
        spacing = 4.dp,
    ) {
        if (showIcon) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_external_link),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1.copy(
                textDecoration = TextDecoration.Underline,
            ),
            color = tint,
        )
    }
}

/** 文字动作墨迹块的水平内衬：按下时色块与图标/文字的间距 */
internal val TextActionInset = 6.dp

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
    Box(
        modifier = modifier
            .clickable(enabled = enabled, interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(hitAreaPadding),
        contentAlignment = alignment,
    ) {
        Row(
            modifier = Modifier
                .squircleSurface(color = surface, cornerRadius = io.candy.tick.ui.theme.CandyRadius.Compact)
                .indication(source, indication)
                .padding(horizontal = TextActionInset, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

@Composable
internal fun rememberExternalUriHandler(): UriHandler {
    val delegate = LocalUriHandler.current
    val openFailed = stringResource(R.string.open_failed)
    return remember(delegate, openFailed) {
        object : UriHandler {
            override fun openUri(uri: String) {
                try {
                    when (uri.toUri().scheme?.lowercase()) {
                        "http", "https", "mailto" -> delegate.openUri(uri)
                        else -> Feedback.show(openFailed, isError = true, errorCode = "E-LINK")
                    }
                } catch (_: RuntimeException) {
                    Feedback.show(openFailed, isError = true, errorCode = "E-LINK")
                }
            }
        }
    }
}
