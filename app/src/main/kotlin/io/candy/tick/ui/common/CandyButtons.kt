package io.candy.tick.ui.common

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import kotlin.math.roundToInt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixIndication
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable

/** 主操作按钮：使用主题 primary / onPrimary 槽位（浅色白字、深色深墨字）。 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busyText: String? = null,
    @DrawableRes leadingIcon: Int? = null,
) {
    val shownBusyText = rememberBusyValue(busyText)
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val interactive = enabled && busyText == null && shownBusyText == null
    val busy = busyText != null || shownBusyText != null
    val dark = LocalDarkTheme.current
    val activeBg = scheme.primary
    val bg = when {
        dark && busy -> activeBg.copy(alpha = 0.82f)
        interactive || busy -> activeBg
        else -> scheme.disabledPrimaryButton
    }
    val contentColor = if (interactive || busy) scheme.onPrimary else scheme.disabledOnPrimaryButton
    // 实色主按钮统一走黑色压暗 + Miuix 原生 SinkFeedback 物理下沉
    val buttonIndication = remember { MiuixIndication(color = Color.Black) }
    val interactionSource = remember { MutableInteractionSource() }
    val sinkModifier = if (motion && interactive) {
        Modifier.pressable(interactionSource = interactionSource, indication = SinkFeedback())
    } else Modifier
    CompositionLocalProvider(LocalIndication provides buttonIndication) {
        Button(
            onClick = onClick,
            modifier = modifier.then(sinkModifier),
            enabled = interactive,
            cornerRadius = CandyRadius.Control,
            interactionSource = interactionSource,
            colors = ButtonDefaults.buttonColors(
                color = bg,
                disabledColor = bg,
                contentColor = contentColor,
                disabledContentColor = contentColor,
            ),
        ) {
            ButtonBusyContent(
                text = text,
                busyText = shownBusyText,
                leadingIcon = leadingIcon,
                motion = motion,
                label = "primaryBtnContent",
            )
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busyText: String? = null,
    @DrawableRes leadingIcon: Int? = null,
) {
    val shownBusyText = rememberBusyValue(busyText)
    val scheme = MiuixTheme.colorScheme
    val isDark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val inSheet = LocalInSheetSurface.current
    val isGlassSheet = inSheet && isGlassSheetSurface()
    val motion = rememberMotionEnabled()
    val interactive = enabled && busyText == null && shownBusyText == null
    val busy = busyText != null || shownBusyText != null
    val bg = when {
        interactive || busy -> when {
            isGlassSheet -> sheetCardColor()
            isDark && inSheet -> scheme.onSurface.copy(alpha = 0.08f).compositeOver(scheme.surfaceContainerHighest)
            isDark -> scheme.surfaceContainerHigh
            else -> scheme.secondary
        }
        else -> when {
            isGlassSheet -> sheetCardColor().copy(alpha = 0.55f)
            isDark -> scheme.disabledSecondary
            else -> scheme.disabledSecondary
        }
    }
    val contentColor = when {
        interactive || busy -> scheme.onSecondary
        else -> if (isDark) scheme.onSurfaceContainerVariant.copy(alpha = 0.68f) else scheme.disabledOnSecondary
    }
    val borderColor = when {
        isGlassSheet -> sheetCardBorderColor()
        isDark -> scheme.onSurface.copy(alpha = 0.14f)
        else -> scheme.outline
    }
    val interactionSource = remember { MutableInteractionSource() }
    val sinkModifier = if (motion && interactive) {
        Modifier.pressable(interactionSource = interactionSource, indication = SinkFeedback())
    } else Modifier
    Button(
        onClick = onClick,
        modifier = modifier
            .then(sinkModifier)
            .squircleBorder(
                width = io.candy.tick.ui.theme.CandyStroke.Hairline,
                color = borderColor,
                cornerRadius = CandyRadius.Control,
            ),
        enabled = interactive,
        cornerRadius = CandyRadius.Control,
        interactionSource = interactionSource,
        colors = ButtonDefaults.buttonColors(
            color = bg,
            disabledColor = bg,
            contentColor = contentColor,
            disabledContentColor = contentColor,
        ),
    ) {
        ButtonBusyContent(
            text = text,
            busyText = shownBusyText,
            leadingIcon = leadingIcon,
            motion = motion,
            label = "secondaryBtnContent",
        )
    }
}

@Composable
private fun ButtonBusyContent(
    text: String,
    busyText: String?,
    @DrawableRes leadingIcon: Int?,
    motion: Boolean,
    label: String,
) {
    // 刷新类按钮（ic_refresh）进入忙碌态时保持原图标原地旋转，仅交叉淡入文字，避免图标切换成跳跃圆点造成视觉跳动
    if (leadingIcon == R.drawable.ic_refresh) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(leadingIcon),
                contentDescription = null,
                tint = LocalContentColor.current,
                modifier = Modifier
                    .size(18.dp)
                    .refreshRotation(busyText != null),
            )
            AnimatedContent(
                targetState = busyText ?: text,
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    statusTextTransition(
                        motion = motion,
                        sizeTransform = SizeTransform(clip = false) { _, _ ->
                            if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                        },
                    )
                },
                label = "${label}RefreshLabel",
                modifier = Modifier.weight(1f, fill = false),
            ) { currentText ->
                Text(
                    text = currentText,
                    style = MiuixTheme.textStyles.button,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        return
    }
    AnimatedContent(
        targetState = Triple(busyText, leadingIcon, text),
        contentAlignment = Alignment.Center,
        transitionSpec = {
            statusTextTransition(
                motion = motion,
                sizeTransform = SizeTransform(clip = false) { _, _ ->
                    if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                },
            )
        },
        label = label,
    ) { (currentBusy, currentIcon, currentText) ->
        if (currentBusy != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LoadingDots(color = LocalContentColor.current, contentDescription = null)
                Text(
                    text = currentBusy,
                    style = MiuixTheme.textStyles.button,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        } else if (currentIcon != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(currentIcon),
                    contentDescription = null,
                    tint = LocalContentColor.current,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = currentText,
                    style = MiuixTheme.textStyles.button,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        } else {
            Text(
                text = currentText,
                style = MiuixTheme.textStyles.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 危险操作按钮：error 容器 + onError 文字，用于移除仓库这类不可撤销的动作。 */
@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = io.candy.tick.ui.theme.LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val buttonIndication = remember { MiuixIndication(color = Color.Black) }
    val interactionSource = remember { MutableInteractionSource() }
    val sinkModifier = if (motion) {
        Modifier.pressable(interactionSource = interactionSource, indication = SinkFeedback())
    } else Modifier
    CompositionLocalProvider(LocalIndication provides buttonIndication) {
        Button(
            onClick = onClick,
            modifier = modifier.then(sinkModifier),
            cornerRadius = CandyRadius.Control,
            interactionSource = interactionSource,
            colors = ButtonDefaults.buttonColors(color = semantic.error, contentColor = semantic.onError),
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 顶栏图标操作钮：
 * - 开启液态玻璃时使用 Miuix 原生 [GlassIconButton]，位于 [top.yukonga.miuix.kmp.glass.GlassTopAppBar] 内自动继承
 *   顶栏 Backdrop 与滚动浮起玻璃材质；
 * - 关闭或 API < 33 时自动回退为原有 [PressIconButton]（实底 40dp 圆形钮）。
 */
@Composable
fun TopBarIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalGlassEffectEnabled.current) {
        val a11yModifier = modifier
            .semantics {
                if (!contentDescription.isNullOrEmpty()) this.contentDescription = contentDescription
                if (!enabled) disabled()
            }
            .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = 0.38f })
        GlassIconButton(
            onClick = { if (enabled) onClick() },
            surfaceAlpha = 1f,
            modifier = a11yModifier,
            content = content,
        )
    } else {
        PressIconButton(
            onClick = onClick,
            contentDescription = contentDescription,
            modifier = modifier,
            containerColor = containerColor,
            outlined = true,
            enabled = enabled,
            content = content,
        )
    }
}

/**
 * 图标按钮统一封装：优先委托 Miuix 原生 [IconButton]（零自绘描边 + 原生 MiuixIndication）：
 * - `outlined = true`（顶栏圆形操作按钮）：采用 Miuix 推荐的 40dp 圆形实底（默认 `surfaceContainer`，
 *   高亮态可传 `primaryContainer`）+ 外围 4dp 留白，保持 48dp 布局槽位与相邻按钮 8dp 视觉呼吸间距；
 * - `outlined = false`（卡片/输入框内轻量图标）：48dp 透明热区；
 * - 仅在需要长按回调时退回标准 `combinedClickable` 兼容长按语义。
 */
@Composable
fun PressIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") tintInset: Dp = Dp.Unspecified,
    containerColor: Color = Color.Transparent,
    @Suppress("UNUSED_PARAMETER") border: BorderStroke? = null,
    outlined: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    content: @Composable () -> Unit,
) {
    val canClick = enabled && !busy
    val scheme = MiuixTheme.colorScheme
    val bgColor = when {
        outlined -> if (containerColor == Color.Unspecified) scheme.surfaceContainer else containerColor
        containerColor == Color.Unspecified || containerColor == scheme.surfaceContainer -> Color.Transparent
        else -> containerColor
    }
    val visualSize = if (outlined) 40.dp else 48.dp
    if (onLongClick == null) {
        IconButton(
            onClick = onClick,
            modifier = modifier
                .then(if (outlined) Modifier.padding(4.dp) else Modifier)
                .semantics { contentDescription?.let { this.contentDescription = it } }
                .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = 0.38f }),
            enabled = canClick,
            minWidth = visualSize,
            minHeight = visualSize,
            backgroundColor = bgColor,
        ) {
            content()
        }
        return
    }
    Box(
        modifier = modifier
            .then(if (outlined) Modifier.padding(4.dp) else Modifier)
            .size(visualSize)
            .clip(CircleShape)
            .background(bgColor, CircleShape)
            .combinedClickable(
                enabled = canClick,
                role = Role.Button,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics { contentDescription?.let { this.contentDescription = it } }
            .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = 0.38f }),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private const val REFRESH_SPIN_DURATION_MS = 850
// 恒定减速度二次缓出：f(t) = 2t - t^2，初斜率严格为 2.0、末斜率严格为 0，用于全应用刷新图标与匀速旋转 C1 速度无缝衔接
internal val RefreshCoastOut = Easing { t -> t * (2f - t) }

/**
 * 全应用统一的刷新图标旋转修饰符：
 * - 忙碌期：850ms/圈 顺时针匀速旋转（v0 = 360° / 850ms）；
 * - 结束期：沿顺时针方向用恒定减速度二次缓出滑行至最近 180° 对称位（`ic_refresh` 180° 中心对称），
 *   时长按 T = 2 * remaining / v0 精确匹配匀速段初速度，避免任何突然加速猛冲或突兀硬跳；
 * - 减弱动效开启时直接保持 0° 静止。
 */
@Composable
internal fun Modifier.refreshRotation(spinning: Boolean): Modifier {
    val motionEnabled = rememberMotionEnabled()
    val angle = remember { Animatable(0f) }
    LaunchedEffect(spinning, motionEnabled) {
        if (!motionEnabled) {
            angle.snapTo(0f)
            return@LaunchedEffect
        }
        if (spinning) {
            while (true) {
                val start = ((angle.value % 360f) + 360f) % 360f
                angle.snapTo(start)
                angle.animateTo(
                    targetValue = start + 360f,
                    animationSpec = tween(durationMillis = REFRESH_SPIN_DURATION_MS, easing = LinearEasing),
                )
            }
        } else {
            val mod180 = ((angle.value % 180f) + 180f) % 180f
            if (mod180 > 2f) {
                val remaining = 180f - mod180
                val settleMs = (remaining * (2f * REFRESH_SPIN_DURATION_MS / 360f))
                    .roundToInt()
                    .coerceIn(50, 620)
                angle.snapTo(mod180)
                angle.animateTo(
                    targetValue = 180f,
                    animationSpec = tween(durationMillis = settleMs, easing = RefreshCoastOut),
                )
            }
            if (angle.value != 0f) {
                angle.snapTo(0f)
            }
        }
    }
    return graphicsLayer { rotationZ = angle.value }
}

/** The field can still be focused after Back or a preview dismissed the keyboard. */
@Composable
internal fun clearTextFieldAction(focus: FocusRequester, onClear: () -> Unit): () -> Unit {
    val keyboard = LocalSoftwareKeyboardController.current
    return {
        onClear()
        focus.requestFocus()
        keyboard?.show()
    }
}

/** 输入框尾部图标按钮。48dp 热区 + end=4dp 使 24dp 图标到右缘 16dp，与 TextField 左侧 16dp 及上下留白对称。 */
@Composable
internal fun TextFieldActionButton(
    onClick: () -> Unit,
    @DrawableRes icon: Int = R.drawable.ic_close,
    @StringRes actionLabel: Int = R.string.clear_input,
) {
    val scheme = MiuixTheme.colorScheme
    PressIconButton(
        onClick = onClick,
        contentDescription = stringResource(actionLabel),
        tintInset = 6.dp,
        modifier = Modifier.padding(end = 4.dp),
        containerColor = Color.Transparent,
    ) {
        // 图标交叉淡入（令牌显隐等条件换图）：瞬切会与按压色块的 ~100ms 保持期打架
        androidx.compose.animation.Crossfade(
            targetState = icon,
            animationSpec = if (rememberMotionEnabled()) {
                tween(Motion.MICRO)
            } else {
                androidx.compose.animation.core.snap()
            },
            label = "fieldActionIcon",
        ) { res ->
            Icon(
                imageVector = ImageVector.vectorResource(res),
                contentDescription = null,
                tint = scheme.onBackgroundVariant,
            )
        }
    }
}
