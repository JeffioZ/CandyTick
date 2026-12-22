package io.candy.tick.ui.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.AppIconImage
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.rememberMotionEnabled
import androidx.compose.foundation.LocalIndication
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val LinkActionSize = 48.dp
private val LinkRowMinHeight = 48.dp

private enum class LinkTrailingMode { CHEVRON, SUGGESTED, CHANGE_ONLY, CHANGE_AND_UNLINK }

private sealed interface LinkLeadingState {
    data object Pending : LinkLeadingState
    data object Placeholder : LinkLeadingState
    data class App(val bitmap: ImageBitmap) : LinkLeadingState
}

@Composable
internal fun AppLinkRow(
    appIcon: ImageBitmap?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    splitLeadingClick: Boolean = false,
    suggested: Boolean = false,
    iconPending: Boolean = false,
    onChangeApp: (() -> Unit)? = null,
    onUnlink: (() -> Unit)? = null,
    label: @Composable () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val duration = if (motionEnabled) Motion.PHASE else 0
    val surface = if (suggested) scheme.tertiaryContainer else scheme.surfaceContainerHigh
    val indication = LocalIndication.current
    val wholeRowClickable = onClick != null && !splitLeadingClick
    val rowAction = if (!wholeRowClickable) Modifier else Modifier.clickable(
        interactionSource = null,
        indication = indication,
        role = Role.Button,
        onClick = onClick,
    )
    val leadingAction = if (!splitLeadingClick || onClick == null) Modifier else Modifier.clickable(
        interactionSource = null,
        indication = indication,
        role = Role.Button,
        onClickLabel = stringResource(R.string.nav_inspect),
        onClick = onClick,
    )
    val leadingState = when {
        appIcon != null -> LinkLeadingState.App(appIcon)
        iconPending -> LinkLeadingState.Pending
        else -> LinkLeadingState.Placeholder
    }
    val trailingMode = when {
        onChangeApp == null -> LinkTrailingMode.CHEVRON
        suggested -> LinkTrailingMode.SUGGESTED
        onUnlink != null -> LinkTrailingMode.CHANGE_AND_UNLINK
        else -> LinkTrailingMode.CHANGE_ONLY
    }
    Row(
        // 圆角同卡内其他色块（版本卡标题行、APK 行、首页展开行）：CandyRadius.Inner (10dp)
        // 最小高度对齐头卡「添加仓库 / 下载更新」按钮（48dp），消除订阅与下载切换时的高度跳变
        modifier.fillMaxWidth()
            .squircleSurface(color = surface, cornerRadius = io.candy.tick.ui.theme.CandyRadius.Inner)
            .then(rowAction).heightIn(min = LinkRowMinHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = LinkRowMinHeight)
                .then(leadingAction),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(LinkActionSize), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = leadingState,
                    contentAlignment = Alignment.Center,
                    transitionSpec = {
                        (fadeIn(tween(duration)) togetherWith fadeOut(tween(duration / 2))).using(null)
                    },
                    label = "linkLeadingIcon",
                ) { state ->
                    when (state) {
                        is LinkLeadingState.App -> AppIconImage(state.bitmap, 22.dp, 6.dp)
                        LinkLeadingState.Pending -> Box(Modifier.size(22.dp))
                        LinkLeadingState.Placeholder -> LinkGlyph(R.drawable.ic_link)
                    }
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { label() }
            if (splitLeadingClick && onClick != null) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = scheme.onBackgroundVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(end = 10.dp).size(14.dp),
                )
            }
        }
        if (splitLeadingClick && onClick != null && trailingMode != LinkTrailingMode.CHEVRON) {
            val isDark = io.candy.tick.ui.theme.LocalDarkTheme.current
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(14.dp)
                    .background(scheme.onSurface.copy(alpha = if (isDark) 0.22f else 0.18f)),
            )
        }
        AnimatedContent(
            targetState = trailingMode,
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = {
                (fadeIn(tween(duration)) togetherWith fadeOut(tween(duration / 2)))
                    .using(SizeTransform(clip = true) { _, _ -> tween(duration, easing = Motion.Decelerate) })
            },
            label = "linkTrailingActions",
        ) { mode ->
            val currentMode = mode == trailingMode
            @Composable
            fun changeButton(icon: Int, descRes: Int) {
                PressIconButton(
                    onClick = { onChangeApp?.invoke() },
                    enabled = currentMode && onChangeApp != null,
                    contentDescription = stringResource(descRes),
                    tintInset = 6.dp,
                    containerColor = surface,
                ) { LinkGlyph(icon) }
            }
            when (mode) {
                LinkTrailingMode.CHEVRON -> Box(Modifier.size(LinkActionSize), contentAlignment = Alignment.Center) {
                    LinkGlyph(R.drawable.ic_chevron_right)
                }
                LinkTrailingMode.SUGGESTED -> changeButton(R.drawable.ic_more, R.string.detail_link_app_other)
                LinkTrailingMode.CHANGE_ONLY -> changeButton(R.drawable.ic_link, R.string.detail_link_change)
                LinkTrailingMode.CHANGE_AND_UNLINK -> Row(verticalAlignment = Alignment.CenterVertically) {
                    changeButton(R.drawable.ic_link, R.string.detail_link_change)
                    PressIconButton(
                        onClick = { onUnlink?.invoke() },
                        enabled = currentMode && onUnlink != null,
                        contentDescription = stringResource(R.string.detail_unlink),
                        tintInset = 6.dp,
                        containerColor = surface,
                    ) {
                        LinkGlyph(R.drawable.ic_unlink)
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkGlyph(icon: Int) {
    Icon(
        imageVector = ImageVector.vectorResource(icon),
        contentDescription = null,
        tint = MiuixTheme.colorScheme.onBackgroundVariant,
        modifier = Modifier.size(14.dp),
    )
}
