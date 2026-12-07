package io.candy.tick.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * HorizontalPager 跨页签切换控制器：
 * - 相邻页签切换（distance <= 1）走正常 `animateScrollToPage`；
 * - 跨中间页签切换（distance > 1）直接落位目标页，避免中间页一闪而过，
 *   同时保持顶栏滑块平滑过渡、目标页轻淡入并同向微移 12dp；
 * - 用户手指拖拽介入时立即中止跨页动画并归位。
 */
@Stable
internal class PagerTabJumpController(
    private val pagerState: PagerState,
    private val pageCount: Int,
    private val scope: CoroutineScope,
) {
    private var jumping by mutableStateOf(false)
    private var jumpTargetPage by mutableIntStateOf(pagerState.currentPage)
    private val jumpPosition = Animatable(pagerState.currentPage.toFloat())
    private val pageAlpha = Animatable(1f)
    private val pageShift = Animatable(0f)
    private var jumpJob: Job? = null
    private var jumpToken = 0

    val selectedPage: Int by derivedStateOf {
        val maxIndex = (pageCount - 1).coerceAtLeast(0)
        (if (jumping) jumpTargetPage else pagerState.targetPage).coerceIn(0, maxIndex)
    }

    val tabPosition: State<Float> = derivedStateOf {
        val maxIndex = (pageCount - 1).coerceAtLeast(0).toFloat()
        if (jumping) {
            jumpPosition.value.coerceIn(0f, maxIndex)
        } else {
            (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, maxIndex)
        }
    }

    fun selectPage(targetIndex: Int, animated: Boolean) {
        if (targetIndex !in 0 until pageCount) return
        if (jumping && targetIndex == jumpTargetPage) return
        if (!jumping && targetIndex == pagerState.currentPage && abs(pagerState.currentPageOffsetFraction) < 0.01f) return
        val wasJumping = jumping
        val startPos = tabPosition.value
        val distance = abs(targetIndex - pagerState.currentPage)
        val token = ++jumpToken
        jumpJob?.cancel()
        if (!animated) {
            jumping = false
            jumpTargetPage = targetIndex
            jumpJob = scope.launch {
                pageAlpha.snapTo(1f)
                pageShift.snapTo(0f)
                pagerState.scrollToPage(targetIndex)
            }
        } else if (distance > 1 || wasJumping) {
            val dir = if (targetIndex >= startPos) 1f else -1f
            jumpTargetPage = targetIndex
            jumpJob = scope.launch {
                jumping = true
                try {
                    jumpPosition.snapTo(startPos)
                    pageAlpha.snapTo(0.55f)
                    pageShift.snapTo(dir)
                    pagerState.scrollToPage(targetIndex)
                    val spec = tween<Float>(Motion.PANEL, easing = Motion.Decelerate)
                    val slideThumb = launch { jumpPosition.animateTo(targetIndex.toFloat(), spec) }
                    val fadePage = launch { pageAlpha.animateTo(1f, tween(Motion.MICRO, easing = Motion.Decelerate)) }
                    val shiftPage = launch { pageShift.animateTo(0f, spec) }
                    slideThumb.join()
                    fadePage.join()
                    shiftPage.join()
                } finally {
                    if (jumpToken == token) {
                        jumping = false
                        withContext(NonCancellable) {
                            pageAlpha.snapTo(1f)
                            pageShift.snapTo(0f)
                        }
                    }
                }
            }
        } else {
            jumping = false
            jumpTargetPage = targetIndex
            jumpJob = scope.launch {
                pagerState.animateScrollToPage(
                    page = targetIndex,
                    animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                )
            }
        }
    }

    internal suspend fun onUserDragStart() {
        if (!jumping) return
        jumpToken++
        jumpJob?.cancel()
        jumping = false
        pageAlpha.snapTo(1f)
        pageShift.snapTo(0f)
    }

    fun pageModifier(page: Int): Modifier = Modifier.graphicsLayer {
        if (jumping && page == jumpTargetPage) {
            alpha = pageAlpha.value
            translationX = 8.dp.toPx() * pageShift.value
        }
    }
}

@Composable
internal fun rememberPagerTabJumpController(
    pagerState: PagerState,
    pageCount: Int,
): PagerTabJumpController {
    val scope = rememberCoroutineScope()
    val controller = remember(pagerState, pageCount, scope) {
        PagerTabJumpController(pagerState, pageCount, scope)
    }
    LaunchedEffect(pagerState, controller) {
        pagerState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                controller.onUserDragStart()
            }
        }
    }
    return controller
}
