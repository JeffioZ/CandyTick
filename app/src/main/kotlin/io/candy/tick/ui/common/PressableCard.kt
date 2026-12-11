package io.candy.tick.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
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

/** 卡内分隔线：Miuix 原生 [HorizontalDivider]（默认 `0.5dp` 极细线）。 */
@Composable
fun SectionDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = CandyStroke.Hairline,
    )
}
