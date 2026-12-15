package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import top.yukonga.miuix.kmp.anim.DecelerateEasing

/**
 * 动效令牌（全 App 唯一来源，40 处调用点审计后收敛；改动档位先看这里）。
 *
 * 时长与减速曲线供各组件共用：
 * - PRESS     80ms  按压染色（反馈下限：快到不抢手）
 * - MICRO    150ms  微反馈：淡入淡出、列表项增删、小展开、圆心点
 * - PHASE    180ms  同容器相变（AnimatedContent + SizeTransform 必须同拍）
 * - PANEL    220ms  面板展开/横幅/搜索框/滑动提交回位
 * - PROGRESS 300ms  进度条平滑（线性：进度本身单调，easing 会骗人）
 *
 * 不并入的两处例外：
 * - 导航转场（AppNavHost.navSpec）：覆盖式全滑入——新页 100% 不透明滑入 + 旧页 25%
 *   视差、无 fade，这才是系统 Activity 的真实形态（交叉淡化时代「镜像 Activity」的
 *   说法并不成立）；predictive 返回另用线性曲线（手势 seek 要求位移与手指一致）；
 * - LoadingDots 950ms / EchoPing 2600ms：装饰循环（受 rememberMotionEnabled 降级保护）。
 */
object Motion {
    /** 按压染色档 */
    const val PRESS = 80

    /** 微反馈档 */
    const val MICRO = 150

    /** 相变档 */
    const val PHASE = 180

    /** 面板档 */
    const val PANEL = 220

    /** 较大尺寸/面板转场档（260ms） */
    const val NAV = 260

    /** 进度平滑档 */
    const val PROGRESS = 300

    /** 首页列表排序与同步重排的无回弹弹簧刚度（自然落位约 400~440ms，短距轻快、长距舒展） */
    const val REORDER_STIFFNESS = 260f

    /** 进出场 slide/expand 的减速曲线（miuix 官方 anim 包，HyperOS 落位手感） */
    val Decelerate = DecelerateEasing()

    /** 全站 App / 仓库卡片列表统一的临界阻尼无回弹补位弹簧（与首页 HomeRowPlacement 同源） */
    fun reorderSpringSpec(): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = REORDER_STIFFNESS,
    )

}

internal fun <S> AnimatedContentTransitionScope<S>.downloadActionTransition(
    duration: Int = Motion.PHASE,
    clip: Boolean = false,
): ContentTransform {
    if (duration <= 0) {
        return (EnterTransition.None togetherWith ExitTransition.None).using(
            SizeTransform(clip = clip) { _, _ -> snap() },
        )
    }
    val exitDuration = 110
    val enterDelay = 100
    val enterDuration = Motion.PANEL
    val sizeDuration = maxOf(duration, Motion.NAV)
    val enter = fadeIn(tween(enterDuration, delayMillis = enterDelay, easing = Motion.Decelerate)) +
        scaleIn(tween(enterDuration, delayMillis = enterDelay, easing = Motion.Decelerate), initialScale = 0.97f)
    val exit = fadeOut(tween(exitDuration))
    return (enter togetherWith exit).using(
        SizeTransform(clip = clip) { _, _ -> tween(sizeDuration, easing = Motion.Decelerate) },
    )
}

/**
 * 0dp ↔ 内容空间揭示动效（如商店卡片底部进度区展开/收起、头卡从无更新态展开）：
 * 无 enterDelay 空窗与 scaleIn 缩弹，高度与淡入 0ms 同步推进，退场快于进场（80ms vs 150ms）。
 */
internal fun <S> AnimatedContentTransitionScope<S>.revealActionTransition(
    motion: Boolean,
    entering: Boolean,
    clip: Boolean = true,
): ContentTransform {
    if (!motion) {
        return (EnterTransition.None togetherWith ExitTransition.None).using(
            SizeTransform(clip = clip) { _, _ -> snap() },
        )
    }
    val enter = fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
    val exit = fadeOut(tween(Motion.PRESS))
    val sizeDuration = if (entering) Motion.PANEL else Motion.PHASE
    return (enter togetherWith exit).using(
        SizeTransform(clip = clip) { _, _ -> tween(sizeDuration, easing = Motion.Decelerate) },
    )
}

/**
 * 同位状态文案错峰切换（Fade-through）：
 * 旧文案先以 PRESS(80ms) 快退，新文案错峰 PRESS/2(40ms) 后以 MICRO(150ms, Decelerate) 淡入，
 * 避免新旧汉字在同位重叠产生重影，且默认不触发容器尺寸抖动；关闭系统动画时立即硬切。
 */
internal fun <S> AnimatedContentTransitionScope<S>.statusTextTransition(
    motion: Boolean,
    sizeTransform: SizeTransform? = null,
): ContentTransform {
    if (!motion) {
        return (EnterTransition.None togetherWith ExitTransition.None).using(
            sizeTransform?.let { SizeTransform(clip = it.clip) { _, _ -> snap() } },
        )
    }
    return (
        fadeIn(tween(Motion.MICRO, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate)) togetherWith
            fadeOut(tween(Motion.PRESS))
        ).using(sizeTransform)
}

private val LocalMotionEnabled = compositionLocalOf { true }

/** Share one observer across the application, including when the setting changes at runtime. */
@Composable
internal fun ProvideMotionPreference(content: @Composable () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val setting = android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
    fun isEnabled() = android.provider.Settings.Global.getFloat(resolver, setting, 1f) != 0f
    var enabled by remember(resolver) { mutableStateOf(isEnabled()) }
    DisposableEffect(resolver) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { enabled = isEnabled() }
        }
        resolver.registerContentObserver(android.provider.Settings.Global.getUriFor(setting), false, observer)
        enabled = isEnabled()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    CompositionLocalProvider(LocalMotionEnabled provides enabled, content = content)
}

@Composable
fun rememberMotionEnabled(): Boolean = LocalMotionEnabled.current

/**
 * 全应用统一的垂直折叠显隐容器（展开 PANEL+Decelerate / 淡入 MICRO，收起 PHASE+Decelerate / 淡出 PRESS）：
 * 收口全仓 20+ 处复制粘贴的 `AnimatedVisibility(expandVertically/shrinkVertically)` 样板。
 */
@Composable
internal fun CandyExpandableVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberMotionEnabled(),
    expandFrom: Alignment.Vertical = Alignment.Bottom,
    shrinkTowards: Alignment.Vertical = Alignment.Bottom,
    label: String = "CandyExpandableVisibility",
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (motionEnabled) {
            expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate), expandFrom = expandFrom) +
                fadeIn(tween(Motion.MICRO))
        } else EnterTransition.None,
        exit = if (motionEnabled) {
            shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate), shrinkTowards = shrinkTowards) +
                fadeOut(tween(Motion.PRESS))
        } else ExitTransition.None,
        label = label,
        content = content,
    )
}
