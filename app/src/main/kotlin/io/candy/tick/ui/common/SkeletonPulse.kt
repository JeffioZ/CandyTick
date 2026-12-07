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
 * 全应用统一的骨架屏呼吸参数（对齐 DESIGN.md §4.2）：
 * 以 `onSurface` 为基准色在 L1 实底卡片上做克制的明暗呼吸（单程 `900ms` / 完整周期 `1.8s`）：
 * - 亮色：alpha `0.04 ↔ 0.12`（#F5F6F8 ↔ #E2E6EC），静态中值 `0.08`（#ECEEF1）
 * - 暗色：alpha `0.045 ↔ 0.145`（#21252D ↔ #373C47），静态中值 `0.095`（#2C303A）
 * 低动效模式与复挂静态骨架保持中值，并在 draw 阶段读取动画状态，零重组开销。
 */
@Composable
internal fun skeletonStaticAlpha(): Float = if (LocalDarkTheme.current) 0.095f else 0.08f

@Composable
internal fun rememberSkeletonPulseState(motionEnabled: Boolean = rememberMotionEnabled()): State<Float>? {
    if (!motionEnabled) return null
    val dark = LocalDarkTheme.current
    return rememberInfiniteTransition(label = "skeletonPulse").animateFloat(
        initialValue = if (dark) 0.045f else 0.04f,
        targetValue = if (dark) 0.145f else 0.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
}

@Composable
internal fun skeletonBaseColor(): Color = MiuixTheme.colorScheme.onSurface
