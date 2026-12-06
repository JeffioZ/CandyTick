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
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全应用统一的骨架屏呼吸参数（对齐 DESIGN.md §4.2）：
 * L2 实底占位条（`surfaceContainerHigh`），克制亮度呼吸 alpha `0.45 ↔ 0.85`（周期 `1100ms`）；
 * 低动效模式保持静态 `0.65`，并在 draw 阶段读取动画状态，零重组开销。
 */
internal const val SKELETON_STATIC_ALPHA = 0.65f

@Composable
internal fun rememberSkeletonPulseState(motionEnabled: Boolean = rememberMotionEnabled()): State<Float>? =
    if (motionEnabled) {
        rememberInfiniteTransition(label = "skeletonPulse").animateFloat(
            initialValue = 0.45f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(1100, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "skeletonAlpha",
        )
    } else null

@Composable
internal fun skeletonBaseColor(): Color = MiuixTheme.colorScheme.surfaceContainerHigh
