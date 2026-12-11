package io.candy.tick.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalDarkTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.onEach
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Shared native Miuix tappable card (pure native [Card] + global [MiuixIndication], zero custom border/node).
 * Uses Compose Main-pass clickable on the inner content so nested controls (e.g. expand row, retry button)
 * consume taps without triggering the parent card's press feedback.
 */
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
    val indication = LocalIndication.current
    Card(
        modifier = modifier,
        cornerRadius = CandyRadius.Card,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(
            color = scheme.surfaceContainer,
            contentColor = scheme.onSurfaceContainer,
        ),
    ) {
        val clickModifier = if (onLongClick == null) {
            Modifier.clickable(
                interactionSource = null,
                indication = indication,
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
            modifier = interactionModifier
                .fillMaxWidth()
                .then(clickModifier),
            content = content,
        )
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

/** 卡内分隔线：Miuix 原生 [HorizontalDivider]（默认 `0.5dp` 极细线）。 */
@Composable
fun SectionDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = CandyStroke.Hairline,
    )
}
