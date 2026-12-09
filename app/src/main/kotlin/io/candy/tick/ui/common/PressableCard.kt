package io.candy.tick.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Shared surface and press indication for tappable repository and commit cards. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PressableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionModifier: Modifier = Modifier,
    onClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val maxAlpha = pressTint(LocalDarkTheme.current)
    val motionEnabled = rememberMotionEnabled()
    val indication = remember(scheme.surfaceContainer, scheme.onSurfaceContainer, maxAlpha, motionEnabled) {
        CardPressIndication(scheme.surfaceContainer, scheme.onSurfaceContainer, maxAlpha, motionEnabled)
    }
    CandyCard(
        modifier = modifier,
        cornerRadius = CandyRadius.Card,
        insideMargin = PaddingValues(0.dp),
        containerColor = scheme.surfaceContainer,
        contentColor = scheme.onSurfaceContainer,
    ) {
        val clickModifier = if (onLongClick == null) {
            Modifier.clickable(
                interactionSource = null,
                indication = indication,
                // 整卡可点：补按钮语义，TalkBack 播报「点按两次即可…」而不是普通文本
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick,
            )
        } else {
            Modifier.combinedClickable(
                interactionSource = null,
                indication = indication,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                onClick = onClick,
            )
        }
        Column(
            modifier = interactionModifier.fillMaxWidth().then(clickModifier),
            content = content,
        )
    }
}

private data class CardPressIndication(
    val surface: Color,
    val foreground: Color,
    val maxAlpha: Float,
    val animated: Boolean,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        CardPressNode(interactionSource, surface, foreground, maxAlpha, animated)
}

private class CardPressNode(
    private val source: InteractionSource,
    private val surface: Color,
    private val foreground: Color,
    private val maxAlpha: Float,
    private val animated: Boolean,
) : Modifier.Node(), DrawModifierNode {
    private var amount = Animatable(0f)
    private var focused by mutableStateOf(false)

    override fun onAttach() {
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            collectPressTint(source, amount, animated = animated) { focused = it }
        }
    }

    override fun onDetach() {
        amount = Animatable(0f)
        focused = false
    }

    override fun ContentDrawScope.draw() {
        val strength = if (focused) 1f else amount.value
        if (strength > 0f) drawRect(lerp(surface, foreground, maxAlpha * strength))
        drawContent()
    }
}

/** A scroll container can emit Press and Release in the same frame. Keep a confirmed tap visible
 * for one rendered frame plus a short hold, without delaying click delivery or tinting a cancelled drag.
 */
@Composable
fun rememberRowPressTint(
    surface: Color = MiuixTheme.colorScheme.surfaceContainer,
    holdMillis: Long = Motion.PRESS.toLong(),
    fadeOutMillis: Int = Motion.MICRO,
): Pair<MutableInteractionSource, Color> {
    val source = remember { MutableInteractionSource() }
    val amount = remember { Animatable(0f) }
    var focused by remember { mutableStateOf(false) }
    val motionEnabled = rememberMotionEnabled()
    LaunchedEffect(source, motionEnabled, holdMillis, fadeOutMillis) {
        collectPressTint(
            source = source,
            amount = amount,
            animated = motionEnabled,
            holdMillis = holdMillis,
            fadeOutMillis = fadeOutMillis,
        ) { focused = it }
    }
    val scheme = MiuixTheme.colorScheme
    val maxAlpha = pressTint(LocalDarkTheme.current)
    val alpha = if (focused) maxAlpha else maxAlpha * amount.value
    return source to scheme.onSurfaceContainer.copy(alpha = alpha).compositeOver(surface)
}

/**
 * 浮层 56dp 独立磁贴按压遮罩极性（按磁贴自身明暗而非全局主题决定，避免浅色磁贴在深色模式下叠白纱隐身、深色磁贴在浅色模式下叠黑纱隐身）：
 * - [AUTO]：常规单色磁贴（跟随当前主题浅黑/深白）；
 * - [LIGHT]：纯浅色缩略图（恒用黑纱）；
 * - [DARK]：纯深色缩略图（恒用白纱）；
 * - [SPLIT]：垂直正中左浅右深双拼缩略图（左半黑纱、右半白纱）。
 */
internal enum class TilePressTone { AUTO, LIGHT, DARK, SPLIT }

internal data class TilePressState(
    val interactionSource: MutableInteractionSource,
    val tileScale: Float,
    val leftScrim: Color,
    val rightScrim: Color,
    val labelAlpha: Float,
    val focusBackground: Color,
)

@Composable
internal fun rememberTilePressState(
    tone: TilePressTone = TilePressTone.AUTO,
): TilePressState {
    val source = remember { MutableInteractionSource() }
    val isPressed by source.collectIsPressedAsState()
    val amount = remember { Animatable(0f) }
    var focused by remember { mutableStateOf(false) }
    val motionEnabled = rememberMotionEnabled()
    val dark = LocalDarkTheme.current
    val scheme = MiuixTheme.colorScheme
    LaunchedEffect(source, motionEnabled) {
        collectPressTint(
            source = source,
            amount = amount,
            animated = motionEnabled,
            holdMillis = Motion.PRESS.toLong(),
            fadeOutMillis = Motion.MICRO,
        ) { focused = it }
    }
    val progress = amount.value
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isPressed && motionEnabled) 0.95f else 1f,
        animationSpec = if (motionEnabled) {
            tween(durationMillis = if (isPressed) Motion.PRESS else 120, easing = Motion.Decelerate)
        } else {
            androidx.compose.animation.core.snap()
        },
        label = "tilePressScale",
    )
    val (leftScrim, rightScrim) = when (tone) {
        TilePressTone.LIGHT -> {
            val c = Color.Black.copy(alpha = 0.14f * progress)
            c to c
        }
        TilePressTone.DARK -> {
            val c = Color.White.copy(alpha = 0.18f * progress)
            c to c
        }
        TilePressTone.SPLIT -> {
            Color.Black.copy(alpha = 0.14f * progress) to Color.White.copy(alpha = 0.18f * progress)
        }
        TilePressTone.AUTO -> {
            val c = if (dark) {
                Color.White.copy(alpha = 0.14f * progress)
            } else {
                Color.Black.copy(alpha = 0.10f * progress)
            }
            c to c
        }
    }
    val labelAlpha = 1f - 0.30f * progress
    val focusBg = if (focused) {
        scheme.onSurfaceContainer.copy(alpha = if (dark) 0.08f else 0.06f)
    } else {
        Color.Transparent
    }
    return TilePressState(
        interactionSource = source,
        tileScale = scale,
        leftScrim = leftScrim,
        rightScrim = rightScrim,
        labelAlpha = labelAlpha,
        focusBackground = focusBg,
    )
}

/** 在磁贴内部绘制按压遮罩（支持纯色与左右双拼分纱）。 */
internal fun Modifier.tilePressScrim(state: TilePressState): Modifier =
    this.drawWithContent {
        drawContent()
        val leftA = state.leftScrim.alpha
        val rightA = state.rightScrim.alpha
        if (leftA <= 0.001f && rightA <= 0.001f) return@drawWithContent
        if (state.leftScrim == state.rightScrim) {
            drawRect(state.leftScrim)
        } else {
            val halfW = size.width / 2f
            drawRect(
                color = state.leftScrim,
                topLeft = androidx.compose.ui.geometry.Offset.Zero,
                size = androidx.compose.ui.geometry.Size(halfW, size.height),
            )
            drawRect(
                color = state.rightScrim,
                topLeft = androidx.compose.ui.geometry.Offset(halfW, 0f),
                size = androidx.compose.ui.geometry.Size(size.width - halfW, size.height),
            )
        }
    }

/** 按压染色强度（区分深浅极性）：浅色 16% 柔和深灰，深色 9% 避免暗底叠加浅白发亮突兀。 */
internal const val PRESS_TINT_LIGHT = 0.16f
internal const val PRESS_TINT_DARK = 0.09f

internal fun pressTint(dark: Boolean): Float = if (dark) PRESS_TINT_DARK else PRESS_TINT_LIGHT

internal suspend fun collectPressTint(
    source: InteractionSource,
    amount: Animatable<Float, AnimationVector1D>,
    animated: Boolean = true,
    holdMillis: Long = Motion.PRESS.toLong(),
    fadeOutMillis: Int = Motion.MICRO,
    onFocusChange: (Boolean) -> Unit,
) {
    val activeFocus = mutableSetOf<FocusInteraction.Focus>()
    source.interactions.onEach {
        when (it) {
            is FocusInteraction.Focus -> if (activeFocus.add(it)) onFocusChange(true)
            is FocusInteraction.Unfocus -> if (activeFocus.remove(it.focus)) onFocusChange(activeFocus.isNotEmpty())
        }
    }.filterIsInstance<PressInteraction>().collectLatest { interaction ->
        when (interaction) {
            is PressInteraction.Press -> amount.snapTo(1f)
            is PressInteraction.Release -> {
                if (!animated) {
                    amount.snapTo(0f)
                } else {
                    amount.snapTo(1f)
                    withFrameNanos { }
                    if (holdMillis > 0L) delay(holdMillis)
                    amount.animateTo(0f, tween(fadeOutMillis))
                }
            }
            is PressInteraction.Cancel -> amount.snapTo(0f)
        }
    }
}

/** 卡内分隔线，默认全宽 `0.5dp` 极细线（DESIGN.md §2.3），可通过 [modifier] 添加左右内缩。 */
@Composable
fun SectionDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(io.candy.tick.ui.theme.CandyStroke.Hairline)
            .background(MiuixTheme.colorScheme.dividerLine),
    )
}
