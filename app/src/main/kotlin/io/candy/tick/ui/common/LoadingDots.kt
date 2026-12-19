package io.candy.tick.ui.common

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.SyncStatus
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

/** 短抖动不点亮；与下拉刷新头的最短驻留共用同一档时长 */
private val BusyRevealDelayMillis = Motion.PROGRESS.toLong()
private const val LoadingDotsCycleMillis = 950
private const val LoadingDotsAlphaFloor = 0.28f

/** 关闭系统动画时的固定阶梯透明度（顺时针 TL / TR / BR / BL），避免四点等亮被误读为网格菜单图标 */
private val StaticDotAlphas = floatArrayOf(0.64f, 0.28f, 0.42f, 1.0f)

/** C1 连续的 A/B 折中亮度曲线：18% 平滑亮起 + 82% 柔和拖尾衰减 */
private fun hybridDotIntensity(distance: Float): Float {
    val decaySpan = 0.82f
    return if (distance <= decaySpan) {
        val t = distance / decaySpan
        val wave = 0.5f + 0.5f * cos(t * PI).toFloat()
        wave.coerceAtLeast(0f).pow(1.35f)
    } else {
        val t = (distance - decaySpan) / (1f - decaySpan)
        0.5f - 0.5f * cos(t * PI).toFloat()
    }
}

/**
 * 2×2 四点顺时针流光加载指示器（纯亮度调制，无位移/缩放抖动）。
 *
 * 尺寸口径：
 * - `12.dp`：紧凑行内（`footnote2` / 卡片副文 / 翻译胶囊）
 * - `13.dp`：`SyncDots` 顶栏槽位（与结束态无框笔触符号同框同心居中）
 * - `14.dp`（默认）：按钮内联（对齐 `18.dp` 按钮图标墨量）、标准行内与 `16.dp` 行高槽位
 * - `18.dp`：独立等待位点（分页底栏、弹窗/整页居中加载）
 *
 * Pass a null description when adjacent text already describes the operation.
 */
@Composable
fun LoadingDots(
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.primaryVariant,
    size: Dp = 14.dp,
    contentDescription: String? = stringResource(R.string.loading),
) {
    val phase = if (rememberMotionEnabled()) {
        rememberInfiniteTransition(label = "loadingDots").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(LoadingDotsCycleMillis, easing = LinearEasing)),
            label = "chase",
        )
    } else null
    Canvas(
        modifier = modifier
            .statusSemantics(contentDescription, busy = true)
            .size(size),
    ) {
        val fraction = phase?.value
        val box = this.size.minDimension
        val diameter = box * 0.42f
        val gap = box * 0.16f
        val radius = diameter / 2f
        val offset = (diameter + gap) / 2f
        repeat(4) { index ->
            val alpha = if (fraction == null) {
                StaticDotAlphas[index]
            } else {
                val distance = ((fraction - index * 0.25f) % 1f + 1f) % 1f
                LoadingDotsAlphaFloor + (1f - LoadingDotsAlphaFloor) * hybridDotIntensity(distance)
            }
            val cx = center.x + if (index == 1 || index == 2) offset else -offset
            val cy = center.y + if (index == 2 || index == 3) offset else -offset
            drawCircle(
                color = color,
                radius = radius,
                center = Offset(cx, cy),
                alpha = alpha,
            )
        }
    }
}

private fun Modifier.statusSemantics(label: String?, busy: Boolean): Modifier =
    if (label == null) this else semantics {
        contentDescription = label
        if (busy) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }

/** Hide brief operations during navigation. Once visible, allow one readable beat. */
@Composable
internal fun <T : Any> rememberBusyValue(value: T?): T? {
    // 复挂首帧已处于忙碌态（如切页签/返回页面）时直接落稳显示，不先闪 300ms 空闲文案再切忙碌
    var shown by remember { mutableStateOf(value) }
    if (value != null || shown != null) {
        var shownAt by remember { mutableLongStateOf(if (value != null) SystemClock.uptimeMillis() else 0L) }
        LaunchedEffect(value) {
            if (value == null) {
                waitForMinimumDisplay(shownAt)
            } else if (shown == null) {
                delay(BusyRevealDelayMillis)
                shownAt = SystemClock.uptimeMillis()
            }
            shown = value
        }
    }
    return shown
}

private suspend fun waitForMinimumDisplay(shownAt: Long) {
    delay(Motion.PHASE - (SystemClock.uptimeMillis() - shownAt))
}

/**
 * 主动触发的加载/重试最短驻留兜底：点击瞬间即刻显露（0ms 延迟），若请求在极短时间内结束
 * （例如断网/限流 15ms 返回失败）则至少稳稳展示 [minDwellMs]，避免 loading 一闪而过像没点中。
 * 系统关闭动画时直接透传不额外停留。
 */
@Composable
internal fun rememberMinDwellBusy(busy: Boolean, minDwellMs: Long = 380L): Boolean {
    val motionEnabled = rememberMotionEnabled()
    var shown by remember { mutableStateOf(busy) }
    var shownAt by remember { mutableLongStateOf(if (busy) SystemClock.uptimeMillis() else 0L) }
    LaunchedEffect(busy, motionEnabled) {
        if (busy) {
            if (!shown) {
                shown = true
                shownAt = SystemClock.uptimeMillis()
            }
        } else if (shown) {
            if (motionEnabled && minDwellMs > 0L) {
                val remaining = minDwellMs - (SystemClock.uptimeMillis() - shownAt)
                if (remaining > 0L) delay(remaining)
            }
            shown = false
        }
    }
    return busy || shown
}

/** 被动页面首屏加载三态：100ms 宽限留白 → 居中指示器（露出至少 360ms）→ 落定内容/空态。 */
internal enum class PassiveLoadPhase { GRACE, LOADING, SETTLED }

/**
 * 被动页面加载双向防闪烁（DESIGN.md §4.1）：
 * - `< graceMs` 内返回数据时静默直出内容，不闪转圈；
 * - 超过 `graceMs` 才显露加载态，一旦显露至少驻留 `minDwellMs` 再切内容，杜绝 1–3 帧闪灭；
 * - 关闭系统动画时零延迟透传。
 */
@Composable
internal fun rememberPassiveLoadingPhase(
    loading: Boolean,
    graceMs: Long = 100L,
    minDwellMs: Long = 360L,
): PassiveLoadPhase {
    val motionEnabled = rememberMotionEnabled()
    var phase by remember {
        mutableStateOf(
            when {
                !loading -> PassiveLoadPhase.SETTLED
                !motionEnabled -> PassiveLoadPhase.LOADING
                else -> PassiveLoadPhase.GRACE
            },
        )
    }
    var shownAt by remember { mutableLongStateOf(if (phase == PassiveLoadPhase.LOADING) SystemClock.uptimeMillis() else 0L) }
    LaunchedEffect(loading, motionEnabled) {
        if (loading) {
            if (phase != PassiveLoadPhase.LOADING) {
                if (!motionEnabled || graceMs <= 0L) {
                    shownAt = SystemClock.uptimeMillis()
                    phase = PassiveLoadPhase.LOADING
                } else {
                    phase = PassiveLoadPhase.GRACE
                    delay(graceMs)
                    shownAt = SystemClock.uptimeMillis()
                    phase = PassiveLoadPhase.LOADING
                }
            }
        } else {
            if (phase == PassiveLoadPhase.LOADING && motionEnabled && minDwellMs > 0L) {
                val remaining = minDwellMs - (SystemClock.uptimeMillis() - shownAt)
                if (remaining > 0L) delay(remaining)
            }
            phase = PassiveLoadPhase.SETTLED
        }
    }
    return phase
}

/** 首页标题槽状态：区分 GitHub 同步、结果态与无卡时的商店检查 */
private sealed interface SyncDotVisual {
    data object Idle : SyncDotVisual
    data class RepoRunning(val run: SyncStatus.Running) : SyncDotVisual
    data class RepoDone(val done: SyncStatus.Done) : SyncDotVisual
    data object ExtraRunning : SyncDotVisual
}

/** 渲染字形键：商店检查与仓库同步共用同一 Busy 槽，交接时不重置四点轮转 */
private sealed interface SyncDotGlyph {
    data object Idle : SyncDotGlyph
    data object Busy : SyncDotGlyph
    data class Done(val done: SyncStatus.Done) : SyncDotGlyph
}

/**
 * 首页标题右侧的四点加载与完成／失败符。
 * 固定宽度占位槽（宽度由调用方的 modifier 给）——槽常在，标题再长 dots 也不会被挤出/挤进 actions 区；
 * 300ms 延迟防闪（短抖动不点亮），结束后停一拍再收；无更新卡片时可复用显示商店检查进行中状态。
 */
@Composable
fun SyncDots(
    running: SyncStatus.Running?,
    done: SyncStatus.Done?,
    modifier: Modifier = Modifier,
    extraBusy: Boolean = false,
    extraBusyLabel: String? = null,
) {
    var visual by remember { mutableStateOf<SyncDotVisual>(SyncDotVisual.Idle) }
    var revealedRun by remember { mutableStateOf<SyncStatus.Running?>(null) }
    var shownAt by remember { mutableLongStateOf(0L) }
    val result = if (running == null) done else null
    val latestExtraBusy by rememberUpdatedState(extraBusy)
    // 仅在仓库同步与 2 秒结果停留均已结束后响应 extraBusy，既不打断三点/✓✕，也能在衔接商店检查后正常收尾
    val repoActive = running != null || (result != null && result.run === revealedRun)
    val idleExtraBusy = extraBusy && !repoActive
    LaunchedEffect(running, result, idleExtraBusy) {
        if (running != null) {
            when (val current = visual) {
                is SyncDotVisual.RepoRunning if current.run === running -> Unit
                is SyncDotVisual.ExtraRunning -> {
                    revealedRun = running
                    visual = SyncDotVisual.RepoRunning(running)
                }
                else -> {
                    visual = SyncDotVisual.Idle
                    revealedRun = null
                    delay(BusyRevealDelayMillis)
                    revealedRun = running
                    shownAt = SystemClock.uptimeMillis()
                    visual = SyncDotVisual.RepoRunning(running)
                }
            }
        } else {
            if (visual is SyncDotVisual.RepoRunning) waitForMinimumDisplay(shownAt)
            // A quick sync can finish before its dots appear. Only conclude a wave the user saw.
            val completed = result?.takeIf { it.run === revealedRun }
            if (completed != null) {
                visual = SyncDotVisual.RepoDone(completed)
                // Toast 已接棒播报更新/失败结果，标题图标统一停留 2s 即可利落退场
                delay(2_000L)
                revealedRun = null
                if (latestExtraBusy) {
                    shownAt = SystemClock.uptimeMillis()
                    visual = SyncDotVisual.ExtraRunning
                } else {
                    visual = SyncDotVisual.Idle
                }
            } else if (idleExtraBusy) {
                if (visual !is SyncDotVisual.ExtraRunning) {
                    visual = SyncDotVisual.Idle
                    delay(BusyRevealDelayMillis)
                    shownAt = SystemClock.uptimeMillis()
                    visual = SyncDotVisual.ExtraRunning
                }
            } else {
                if (visual is SyncDotVisual.ExtraRunning) waitForMinimumDisplay(shownAt)
                visual = SyncDotVisual.Idle
            }
        }
    }

    val motionEnabled = rememberMotionEnabled()
    val label = when (val current = visual) {
        SyncDotVisual.Idle -> null
        is SyncDotVisual.RepoRunning -> stringResource(R.string.notif_syncing_repos)
        SyncDotVisual.ExtraRunning -> extraBusyLabel ?: stringResource(R.string.loading)
        is SyncDotVisual.RepoDone -> when {
            current.done.allFailed -> pluralStringResource(R.plurals.sync_result_all_failed, current.done.failed, current.done.failed)
            current.done.failed > 0 -> pluralStringResource(R.plurals.sync_result_partial_failed, current.done.failed, current.done.failed)
            else -> stringResource(R.string.refresh_done)
        }
    }
    val scheme = MiuixTheme.colorScheme
    val isBusy = visual is SyncDotVisual.RepoRunning || visual is SyncDotVisual.ExtraRunning
    val glyph = when (val current = visual) {
        SyncDotVisual.Idle -> SyncDotGlyph.Idle
        is SyncDotVisual.RepoRunning, SyncDotVisual.ExtraRunning -> SyncDotGlyph.Busy
        is SyncDotVisual.RepoDone -> SyncDotGlyph.Done(current.done)
    }
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        // One semantic node describes the target while both glyphs are drawn during the transition.
        AnimatedContent(
            targetState = glyph,
            modifier = Modifier.size(18.dp).statusSemantics(label, busy = isBusy),
            transitionSpec = {
                val spec = when {
                    !motionEnabled -> EnterTransition.None togetherWith ExitTransition.None
                    // 四点 → ✓/✕：四点先快退，结果图标错峰微缩淡入，避免同位重影发糊
                    initialState is SyncDotGlyph.Busy && targetState is SyncDotGlyph.Done -> {
                        val enterDelay = 60
                        (fadeIn(tween(Motion.MICRO, delayMillis = enterDelay, easing = Motion.Decelerate)) +
                            scaleIn(
                                tween(Motion.MICRO, delayMillis = enterDelay, easing = Motion.Decelerate),
                                initialScale = 0.78f,
                            )) togetherWith fadeOut(tween(Motion.PRESS))
                    }
                    // ✓/✕ → 四点（衔接商店检查）：结果图标先快退，四点错峰淡入不重叠
                    initialState is SyncDotGlyph.Done && targetState is SyncDotGlyph.Busy -> {
                        fadeIn(tween(Motion.MICRO, delayMillis = 60, easing = Motion.Decelerate)) togetherWith
                            fadeOut(tween(Motion.PRESS))
                    }
                    else -> {
                        fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                            fadeOut(tween(Motion.MICRO))
                    }
                }
                spec.using(null)
            },
            label = "syncStatus",
        ) { status ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (status) {
                    SyncDotGlyph.Idle -> Unit
                    // 13dp 外框与结束态无框笔触符号严格同框同心居中
                    SyncDotGlyph.Busy -> LoadingDots(size = 13.dp, contentDescription = null)
                    is SyncDotGlyph.Done -> {
                        val semantic = io.candy.tick.ui.theme.LocalCandySemanticColors.current
                        val tint = when {
                            status.done.allFailed -> semantic.error
                            status.done.failed > 0 -> semantic.warning
                            else -> scheme.primaryVariant
                        }
                        Canvas(modifier = Modifier.size(13.dp)) {
                            val box = size.minDimension
                            when {
                                status.done.allFailed -> {
                                    val stroke = box * 0.146f
                                    val pad = box * 0.185f
                                    drawLine(
                                        color = tint,
                                        start = Offset(pad, pad),
                                        end = Offset(box - pad, box - pad),
                                        strokeWidth = stroke,
                                        cap = StrokeCap.Round,
                                    )
                                    drawLine(
                                        color = tint,
                                        start = Offset(box - pad, pad),
                                        end = Offset(pad, box - pad),
                                        strokeWidth = stroke,
                                        cap = StrokeCap.Round,
                                    )
                                }
                                status.done.failed > 0 -> {
                                    val stroke = box * 0.154f
                                    drawLine(
                                        color = tint,
                                        start = Offset(box * 0.5f, box * 0.14f),
                                        end = Offset(box * 0.5f, box * 0.57f),
                                        strokeWidth = stroke,
                                        cap = StrokeCap.Round,
                                    )
                                    drawCircle(
                                        color = tint,
                                        radius = box * 0.088f,
                                        center = Offset(box * 0.5f, box * 0.83f),
                                    )
                                }
                                else -> {
                                    val stroke = box * 0.146f
                                    val path = Path().apply {
                                        moveTo(box * 0.123f, box * 0.523f)
                                        lineTo(box * 0.385f, box * 0.785f)
                                        lineTo(box * 0.877f, box * 0.231f)
                                    }
                                    drawPath(
                                        path = path,
                                        color = tint,
                                        style = Stroke(
                                            width = stroke,
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
