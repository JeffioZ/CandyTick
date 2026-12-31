package io.candy.tick.ui.common

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.runtime.LaunchedEffect
import kotlin.math.roundToInt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.OpticalCenterLineHeightStyle
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixIndication
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable

private data class DisabledButtonColors(
    val bg: Color,
    val fg: Color,
    val border: Color,
)

/**
 * 全站按钮统一的 4 态禁用样式（深/浅 × 实底/液态玻璃浮层）：
 * 避免深色 L3 浮层内禁用按钮无描边凹陷融底、文字发虚，并与上方未选中胶囊保持一致材质。
 */
@Composable
private fun disabledButtonColors(): DisabledButtonColors {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val inSheet = LocalInSheetSurface.current
    val isGlassSheet = inSheet && isGlassSheetSurface()
    val bg = when {
        isGlassSheet -> sheetCardColor()
        dark && inSheet -> scheme.onSurface.copy(alpha = 0.06f).compositeOver(scheme.surfaceContainerHighest)
        else -> scheme.disabledPrimaryButton
    }
    val fg = when {
        isGlassSheet -> scheme.onSurfaceContainerVariant.copy(alpha = if (dark) 0.65f else 0.72f)
        else -> scheme.disabledOnPrimaryButton
    }
    val border = when {
        isGlassSheet -> sheetCardBorderColor()
        dark && inSheet -> scheme.onSurface.copy(alpha = 0.12f)
        dark -> scheme.onSurface.copy(alpha = 0.10f)
        else -> scheme.outline
    }
    return DisabledButtonColors(bg = bg, fg = fg, border = border)
}

/** 主操作按钮：使用主题 primary / onPrimary 槽位（浅色白字、深色深墨字），禁用态自动适配 4 态表面 + 极细轮廓。 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busyText: String? = null,
    @DrawableRes leadingIcon: Int? = null,
    cornerRadius: Dp = CandyRadius.Control,
) {
    val shownBusyText = rememberBusyValue(busyText)
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val interactive = enabled && busyText == null && shownBusyText == null
    val busy = busyText != null || shownBusyText != null
    val dark = LocalDarkTheme.current
    val disabledStyle = disabledButtonColors()
    val activeBg = scheme.primary
    val bg = when {
        dark && busy -> activeBg.copy(alpha = 0.82f)
        interactive || busy -> activeBg
        else -> disabledStyle.bg
    }
    val contentColor = if (interactive || busy) scheme.onPrimary else disabledStyle.fg
    val disabledBorderMod = if (!interactive && !busy) {
        Modifier.squircleBorder(
            width = CandyStroke.Hairline,
            color = disabledStyle.border,
            cornerRadius = cornerRadius,
        )
    } else Modifier
    // 实色主按钮统一走黑色压暗 + Miuix 原生 SinkFeedback 物理下沉
    val buttonIndication = remember { MiuixIndication(color = Color.Black) }
    val interactionSource = remember { MutableInteractionSource() }
    val sinkModifier = if (motion && interactive) {
        Modifier.pressable(interactionSource = interactionSource, indication = SinkFeedback())
    } else Modifier
    CompositionLocalProvider(LocalIndication provides buttonIndication) {
        Button(
            onClick = onClick,
            modifier = modifier
                .heightIn(min = 48.dp)
                .then(sinkModifier)
                .then(disabledBorderMod),
            enabled = interactive,
            cornerRadius = cornerRadius,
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
    val disabledStyle = disabledButtonColors()
    val bg = when {
        interactive || busy -> when {
            isGlassSheet -> sheetCardColor()
            isDark && inSheet -> scheme.onSurface.copy(alpha = 0.08f).compositeOver(scheme.surfaceContainerHighest)
            isDark -> scheme.surfaceContainerHigh
            else -> scheme.secondary
        }
        else -> disabledStyle.bg
    }
    val contentColor = if (interactive || busy) scheme.onSecondary else disabledStyle.fg
    val borderColor = when {
        !interactive && !busy -> disabledStyle.border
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
            .heightIn(min = 48.dp)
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

/**
 * 视觉紧凑占位修饰符：保留子节点完整 `48dp` 触控热区，但对外只上报紧贴可见边的布局高度
 * （如筛选栏 `36dp`、轻文字工具栏 `26dp`），消除 `48dp` 透明热区叠加列表间距导致的过多空白；
 * 当大字体导致内容自然高度超过 `48dp` 时自动按实际高度撑开，绝不裁切。
 */
internal fun Modifier.compactTouchHeight(visualMinHeight: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val minTouchPx = 48.dp.roundToPx()
    val desiredPx = if (placeable.height <= minTouchPx) visualMinHeight.roundToPx() else placeable.height
    val layoutHeight = desiredPx.coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(placeable.width, layoutHeight) {
        placeable.placeRelative(0, (layoutHeight - placeable.height) / 2)
    }
}

internal fun compactTouchHeightModifier(visualMinHeight: Dp): Modifier =
    Modifier.compactTouchHeight(visualMinHeight)

/** 紧凑操作按钮色阶：全应用共享同一 12dp Squircle 外壳、34dp 视觉高度与 SinkFeedback，仅以语义色阶区分层级。 */
enum class CompactActionTone { PRIMARY, TONAL, SECONDARY, DESTRUCTIVE }

/**
 * 全应用统一的紧凑操作按钮（汇总栏批量操作、列表项行尾恢复/操作等）：
 * - 形状与大按钮体系严格同源（[CandyRadius.Control] 12dp Squircle），与全圆角筛选/状态胶囊自然区分；
 * - 外层补足 48dp 最小触控热区，内层保持 34dp 视觉高度与 14×7dp 内边距；
 * - 支持深浅色 × 实底/液态玻璃浮层 4 态对比度自适应，并统一挂接 [SinkFeedback]。
 */
@Composable
fun CompactActionButton(
    text: String,
    tone: CompactActionTone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tabularDigits: Boolean = false,
    @DrawableRes leadingIcon: Int? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val dark = LocalDarkTheme.current
    val inSheet = LocalInSheetSurface.current
    val isGlassSheet = inSheet && isGlassSheetSurface()
    val motion = rememberMotionEnabled()
    val disabledStyle = disabledButtonColors()
    val colorSpec = if (motion) tween<Color>(Motion.PHASE, easing = Motion.Decelerate) else snap()
    val targetBg = if (!enabled) disabledStyle.bg else when (tone) {
        CompactActionTone.PRIMARY -> scheme.primary
        CompactActionTone.TONAL -> scheme.primaryContainer
        CompactActionTone.SECONDARY -> when {
            isGlassSheet -> sheetCardColor()
            dark && inSheet -> scheme.onSurface.copy(alpha = 0.08f).compositeOver(scheme.surfaceContainerHighest)
            else -> scheme.secondary
        }
        CompactActionTone.DESTRUCTIVE -> semantic.errorContainer
    }
    val targetFg = if (!enabled) disabledStyle.fg else when (tone) {
        CompactActionTone.PRIMARY -> scheme.onPrimary
        CompactActionTone.TONAL -> scheme.onPrimaryContainer
        CompactActionTone.SECONDARY -> scheme.onSecondary
        CompactActionTone.DESTRUCTIVE -> semantic.error
    }
    val targetBorder = if (!enabled) disabledStyle.border else when (tone) {
        CompactActionTone.PRIMARY -> Color.Transparent
        CompactActionTone.TONAL -> scheme.primary.copy(alpha = 0.28f)
        CompactActionTone.SECONDARY -> when {
            isGlassSheet -> sheetCardBorderColor()
            dark && inSheet -> scheme.onSurface.copy(alpha = 0.14f)
            else -> scheme.outline
        }
        CompactActionTone.DESTRUCTIVE -> semantic.error.copy(alpha = 0.28f)
    }
    val bg by animateColorAsState(targetValue = targetBg, animationSpec = colorSpec, label = "compactBtnBg")
    val fg by animateColorAsState(targetValue = targetFg, animationSpec = colorSpec, label = "compactBtnFg")
    val border by animateColorAsState(targetValue = targetBorder, animationSpec = colorSpec, label = "compactBtnBorder")
    val pressSrc = remember { MutableInteractionSource() }
    val indication = if (tone == CompactActionTone.PRIMARY && dark) {
        remember { MiuixIndication(color = Color.Black) }
    } else {
        LocalIndication.current
    }
    Box(
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clickable(
                enabled = enabled,
                interactionSource = pressSrc,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .then(if (motion && enabled) Modifier.pressable(pressSrc, SinkFeedback()) else Modifier)
                .heightIn(min = 34.dp)
                .squircleSurface(color = bg, cornerRadius = CandyRadius.Control)
                .squircleBorder(width = CandyStroke.Hairline, color = border, cornerRadius = CandyRadius.Control)
                .indication(pressSrc, indication)
                .animateContentSize(
                    animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = Triple(text, tabularDigits, leadingIcon),
                contentKey = { it.first to it.third },
                transitionSpec = { statusTextTransition(motion) },
                contentAlignment = Alignment.Center,
                label = "compactBtnText",
            ) { (shownText, shownTnum, shownIcon) ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (shownIcon != null) {
                        Icon(
                            imageVector = ImageVector.vectorResource(shownIcon),
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Text(
                        text = shownText,
                        style = MiuixTheme.textStyles.body2.copy(
                            fontWeight = FontWeight.SemiBold,
                            lineHeightStyle = OpticalCenterLineHeightStyle,
                            fontFeatureSettings = if (shownTnum) "tnum" else null,
                        ),
                        color = fg,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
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
            modifier = modifier
                .heightIn(min = 48.dp)
                .then(sinkModifier),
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
 *   顶栏 Backdrop 与滚动浮起玻璃材质；传入自定义 [containerColor] 时透传为玻璃填充色，禁用态屏蔽按压反馈；
 * - 关闭或 API < 33 时自动回退为 [PressIconButton]（40dp 圆形槽位：默认透明无底、按压显圆，高亮态显自定义圆底）。
 */
@Composable
fun TopBarIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    busy: Boolean = false,
    content: @Composable () -> Unit,
) {
    val canClick = enabled && !busy
    val motion = rememberMotionEnabled()
    // 忙碌态延后一个按压释放周期（80ms）再拦截触摸：完整播完第一次松手弹回与波纹，同时屏蔽后续重复点击的空波纹
    var busyPointerLocked by remember { mutableStateOf(false) }
    LaunchedEffect(busy, motion) {
        if (busy) {
            if (motion) delay(Motion.PRESS.toLong())
            busyPointerLocked = true
        } else {
            busyPointerLocked = false
        }
    }
    if (LocalGlassEffectEnabled.current) {
        val targetFill = if (containerColor != Color.Unspecified) {
            containerColor
        } else {
            GlassTopAppBarDefaults.buttonFill()
        }
        val animatedFill by animateColorAsState(
            targetValue = targetFill,
            animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
            label = "topBarGlassFill",
        )
        val animatedAlpha by animateFloatAsState(
            targetValue = if (enabled) 1f else 0.38f,
            animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
            label = "topBarGlassEnabledAlpha",
        )
        val blockPointer = !enabled || busyPointerLocked
        val outerModifier = modifier
            .graphicsLayer { alpha = animatedAlpha }
            .then(
                if (!blockPointer) {
                    Modifier
                } else {
                    Modifier
                        .then(
                            if (!enabled) {
                                Modifier.semantics(mergeDescendants = true) {
                                    if (!contentDescription.isNullOrEmpty()) this.contentDescription = contentDescription
                                    role = Role.Button
                                    disabled()
                                }
                            } else {
                                Modifier
                            },
                        )
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                },
            )
        val innerModifier = if (enabled) {
            Modifier.semantics {
                if (!contentDescription.isNullOrEmpty()) this.contentDescription = contentDescription
            }
        } else {
            Modifier.clearAndSetSemantics { }
        }
        Box(modifier = outerModifier) {
            GlassIconButton(
                onClick = { if (canClick) onClick() },
                surfaceAlpha = 1f,
                fill = animatedFill,
                modifier = innerModifier,
                content = content,
            )
        }
    } else {
        PressIconButton(
            onClick = { if (canClick) onClick() },
            contentDescription = contentDescription,
            modifier = modifier,
            containerColor = containerColor,
            outlined = true,
            enabled = enabled,
            busy = busyPointerLocked,
            content = content,
        )
    }
}

/**
 * 图标按钮统一封装：
 * - `outlined = true`（顶栏圆形操作按钮）：委托 Miuix 原生 [IconButton]，40dp 圆形槽位 + 外围 4dp 留白
 *   （保持 48dp 布局槽位与相邻按钮 8dp 视觉呼吸间距）；默认透明无底、按压显圆，高亮态显自定义圆底；
 * - `outlined = false`（卡片 / 横幅 / 输入框内图标按钮）：外层保留完整透明触控热区（默认 48×48dp），
 *   内层按 [tintInset]（默认 4dp）收出克制的圆形底色与按压反馈，避免并排按钮视觉贴死或撑爆输入框。
 */
@Composable
fun PressIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tintInset: Dp = Dp.Unspecified,
    containerColor: Color = Color.Transparent,
    outlined: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    touchWidth: Dp = 48.dp,
    touchHeight: Dp = 48.dp,
    content: @Composable () -> Unit,
) {
    val canClick = enabled && !busy
    val scheme = MiuixTheme.colorScheme
    val bgColor = when {
        outlined -> if (containerColor == Color.Unspecified) Color.Transparent else containerColor
        containerColor == Color.Unspecified || containerColor == scheme.surfaceContainer -> Color.Transparent
        else -> containerColor
    }
    if (outlined) {
        val visualSize = 40.dp
        val motion = rememberMotionEnabled()
        val animatedAlpha by animateFloatAsState(
            targetValue = if (enabled) 1f else 0.38f,
            animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
            label = "topBarOutlinedEnabledAlpha",
        )
        if (onLongClick == null) {
            IconButton(
                onClick = onClick,
                modifier = modifier
                    .padding(4.dp)
                    .semantics { contentDescription?.let { this.contentDescription = it } }
                    .graphicsLayer { alpha = animatedAlpha },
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
                .padding(4.dp)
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
                .graphicsLayer { alpha = animatedAlpha },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
        return
    }
    val inset = if (tintInset != Dp.Unspecified) tintInset else 4.dp
    val visualSize = (minOf(touchWidth, touchHeight) - inset * 2).coerceAtLeast(24.dp)
    val pressSrc = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    val clickMod = if (onLongClick == null) {
        Modifier.clickable(
            enabled = canClick,
            interactionSource = pressSrc,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier.combinedClickable(
            enabled = canClick,
            interactionSource = pressSrc,
            indication = null,
            role = Role.Button,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    }
    Box(
        modifier = modifier
            .widthIn(min = touchWidth)
            .heightIn(min = touchHeight)
            .then(clickMod)
            .semantics { contentDescription?.let { this.contentDescription = it } },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .clip(CircleShape)
                .background(bgColor, CircleShape)
                .indication(pressSrc, indication)
                .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = 0.38f }),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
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

/**
 * 输入框尾部单图标按钮：
 * - 视觉按压圆收紧至 32dp（20dp 图标 + 6dp 四周留白），避免按下时撑满输入框高度；
 * - 外层保持 44×48dp 触控热区并通过 [compactTouchHeight] 收紧布局占位至 36dp，不撑高紧凑搜索框；
 * - 默认 `end = 4.dp` 使 32dp 视觉圆右缘距框边 10dp、20dp 图标右缘距框边 16dp，与左侧 16dp 文本边距严格对称。
 */
@Composable
internal fun TextFieldActionButton(
    onClick: () -> Unit,
    @DrawableRes icon: Int = R.drawable.ic_close,
    @StringRes actionLabel: Int = R.string.clear_input,
    modifier: Modifier = Modifier.padding(end = 4.dp),
    touchWidth: Dp = 44.dp,
    tintInset: Dp = 6.dp,
) {
    val scheme = MiuixTheme.colorScheme
    PressIconButton(
        onClick = onClick,
        contentDescription = stringResource(actionLabel),
        tintInset = tintInset,
        touchWidth = touchWidth,
        touchHeight = 48.dp,
        modifier = modifier.compactTouchHeight(36.dp),
        containerColor = Color.Transparent,
    ) {
        // 图标交叉淡入（令牌显隐 / 清空与粘贴切换）：瞬切会与按压色块的 ~100ms 保持期打架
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
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * 密码类双按钮输入框尾部容器（清空 + 显隐）：
 * - 每枚按钮 40×48dp 热区 + 4dp 内衬 = 32dp 视觉圆（20dp 图标），两视觉圆净距 8dp 不松散不碰撞；
 * - 容器右距 6dp 使最右按钮视觉圆距框边 10dp、图标距框边 16dp，与全站单按钮输入框右缘 1:1 齐平；
 * - 清空按钮随输入非空平滑滑入/收起，避免显隐图标瞬间硬跳。
 */
@Composable
internal fun TextFieldActionRow(
    showClear: Boolean,
    onClear: () -> Unit,
    @DrawableRes trailingIcon: Int,
    @StringRes trailingActionLabel: Int,
    onTrailingClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = rememberMotionEnabled()
    Row(
        modifier = modifier.padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            visible = showClear,
            enter = if (motion) {
                fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                    expandHorizontally(tween(Motion.PHASE, easing = Motion.Decelerate), expandFrom = Alignment.End)
            } else EnterTransition.None,
            exit = if (motion) {
                fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) +
                    shrinkHorizontally(tween(Motion.MICRO, easing = Motion.Decelerate), shrinkTowards = Alignment.End)
            } else ExitTransition.None,
        ) {
            TextFieldActionButton(
                onClick = onClear,
                modifier = Modifier,
                touchWidth = 40.dp,
                tintInset = 4.dp,
            )
        }
        TextFieldActionButton(
            onClick = onTrailingClick,
            icon = trailingIcon,
            actionLabel = trailingActionLabel,
            modifier = Modifier,
            touchWidth = 40.dp,
            tintInset = 4.dp,
        )
    }
}
