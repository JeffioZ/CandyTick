package io.candy.tick.ui.common

import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全应用统一的骨架屏呼吸参数（复用自详情页 DetailListLoading）：
 * 使用低对比度 `onSurface`（浅色 0.08 / 深色 0.11）并在 draw 阶段读取动画状态，避免高反差闪烁与重组开销。
 */
@Composable
internal fun rememberSkeletonPulseState(motionEnabled: Boolean = rememberMotionEnabled()): State<Float>? =
    if (motionEnabled) {
        rememberInfiniteTransition(label = "skeletonPulse").animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "skeletonAlpha",
        )
    } else null

@Composable
internal fun skeletonBaseColor(): Color {
    val maxAlpha = if (LocalDarkTheme.current) 0.11f else 0.08f
    return MiuixTheme.colorScheme.onSurface.copy(alpha = maxAlpha)
}
