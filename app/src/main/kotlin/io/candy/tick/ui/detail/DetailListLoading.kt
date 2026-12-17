package io.candy.tick.ui.detail

import io.candy.tick.ui.common.statusTextTransition

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.FooterText
import io.candy.tick.ui.common.InlineErrorRow
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.skeletonStaticAlpha
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.rememberSkeletonPulseState
import io.candy.tick.ui.common.skeletonBaseColor
import io.candy.tick.ui.detail.DetailViewModel.DetailTab
import io.candy.tick.ui.theme.CandyCard
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val HistoryItemSpacing = 10.dp
private const val FIRST_PAGE_GRACE_MILLIS = 100L
private val DetailTab.placeholderHeight
    get() = when (this) {
        DetailTab.README -> 240.dp
        DetailTab.COMMITS -> 60.dp
        DetailTab.RELEASES -> 88.dp
    }

/**
 * 首屏骨架防闪烁门控：
 * - 快请求在 [graceMillis] 内返回时直接跳过骨架；
 * - 超过宽限真正露出骨架后，至少停留 [minDwellMillis] 再切正文，避免 1–3 帧闪灭。
 */
@Composable
internal fun firstPagePlaceholderReady(
    pending: Boolean,
    graceMillis: Long = FIRST_PAGE_GRACE_MILLIS,
    minDwellMillis: Long = 360L,
): Boolean {
    val motionEnabled = io.candy.tick.ui.common.rememberMotionEnabled()
    val pastGrace by produceState(false, pending, graceMillis) {
        if (!pending) {
            value = false
        } else {
            delay(graceMillis)
            value = true
        }
    }
    if (minDwellMillis <= 0L || !motionEnabled) return pastGrace
    val dwelling = io.candy.tick.ui.common.rememberMinDwellBusy(
        busy = pastGrace,
        minDwellMs = minDwellMillis,
    )
    return pastGrace || dwelling
}

/**
 * README 专用防闪烁骨架门控：
 * - 磁盘缓存/快网在 [graceMillis] 内返回时完全不展示骨架；
 * - 慢网确实露出骨架后，至少停留 [minDwellMillis] 再切正文，避免 1~2 帧闪一下。
 */
@Composable
internal fun rememberReadmePlaceholderVisible(
    pending: Boolean,
    motionEnabled: Boolean,
    graceMillis: Long = 260L,
    minDwellMillis: Long = 320L,
): Boolean = firstPagePlaceholderReady(
    pending = pending,
    graceMillis = graceMillis,
    minDwellMillis = if (motionEnabled) minDwellMillis else 0L,
)

/** Measure the free space after the tabs (or the notification lookup message). Using the actual
 * viewport accounts for wrapping headers and insets. Keep one card reachable below a tall header. */
@Composable
internal fun historyPlaceholderCount(list: LazyListState, tab: DetailTab, precedingKey: String): Int {
    val cardHeight = with(LocalDensity.current) { tab.placeholderHeight.roundToPx() }
    val count by remember(list, tab, cardHeight, precedingKey) {
        derivedStateOf {
            val layout = list.layoutInfo
            val gap = layout.mainAxisItemSpacing
            val preceding = layout.visibleItemsInfo.firstOrNull { it.key == precedingKey }
            val top = if (preceding != null) preceding.offset + preceding.size + gap else {
                layout.visibleItemsInfo.firstOrNull { it.contentType == tab }?.offset
                    ?: return@derivedStateOf 1
            }
            val available = layout.viewportEndOffset - layout.afterContentPadding - maxOf(top, layout.viewportStartOffset)
            // 铺满首屏可见区域（含底部自然延展一张），与添加页骨架图视觉节奏统一
            ((available + gap) / (cardHeight + gap) + 1).coerceAtLeast(1)
        }
    }
    return count
}

@Composable
internal fun rememberHistoryContentOpacity(
    list: LazyListState, tab: DetailTab, showingPlaceholders: Boolean, motionEnabled: Boolean,
): State<Float> {
    val inView by remember(list, tab) {
        derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.contentType == tab } }
    }
    return animateFloatAsState(
        targetValue = if (motionEnabled && showingPlaceholders && inView) 0f else 1f,
        animationSpec = tween(if (motionEnabled) Motion.MICRO else 0, easing = Motion.Decelerate),
        label = "historyContentOpacity",
    )
}

internal fun LazyItemScope.refreshItemMotion(enabled: Boolean): Modifier = if (enabled) {
    Modifier.animateItem(
        fadeInSpec = tween(Motion.MICRO),
        placementSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
        fadeOutSpec = tween(Motion.MICRO),
    )
} else Modifier

@Composable
private fun Modifier.historyLoadingSemantics(index: Int): Modifier {
    val loading = if (index == 0) stringResource(R.string.loading) else null
    return clearAndSetSemantics {
        if (loading != null) {
            contentDescription = loading
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }
    }
}

@Composable
private fun HistorySkeletonLines(tab: DetailTab, index: Int, modifier: Modifier) {
    val baseColor = skeletonBaseColor()
    val staticAlpha = skeletonStaticAlpha()
    val pulseState = rememberSkeletonPulseState()
    Canvas(modifier.padding(horizontal = 16.dp)) {
        // 在 draw 阶段读动画值，零重组开销；系统关闭动画时保持中值静态骨架（DESIGN.md §4.2）
        val color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha)
        val gap = 8.dp.toPx()
        val meta = 8.dp.toPx()
        val title = if (tab == DetailTab.COMMITS) 12.dp.toPx() else 14.dp.toPx()
        val radius = CornerRadius(io.candy.tick.ui.theme.CandyRadius.Compact.toPx())
        val titleWidth = size.width * if (index % 2 == 0) 0.76f else 0.60f
        val top = ((size.height - title - meta - gap) / 2f).coerceAtLeast(0f)
        fun bar(x: Float, y: Float, width: Float, height: Float) {
            drawRoundRect(color, Offset(x, y), Size(width, height), radius)
        }
        when (tab) {
            DetailTab.README -> {
                val heading = 18.dp.toPx()
                val body = 11.dp.toPx()
                val lineGap = 11.dp.toPx()
                var y = 18.dp.toPx()
                bar(0f, y, size.width * 0.56f, heading)
                y += heading + 16.dp.toPx()
                val widths = floatArrayOf(0.96f, 0.88f, 0.72f, 0.94f, 0.64f)
                for (w in widths) {
                    if (y + body > size.height - 16.dp.toPx()) break
                    bar(0f, y, size.width * w, body)
                    y += body + lineGap
                }
            }
            DetailTab.COMMITS -> {
                bar(0f, top, titleWidth, title)
                bar(0f, top + title + gap, size.width * 0.36f, meta)
                val sha = minOf(56.dp.toPx(), size.width * 0.24f)
                bar(size.width - sha, top + title + gap, sha, meta)
            }
            DetailTab.RELEASES -> {
                bar(0f, top, titleWidth, title)
                bar(0f, top + title + gap, size.width * 0.38f, meta)
            }
        }
    }
}

internal fun LazyListScope.historyPlaceholders(tab: DetailTab, count: Int, motionEnabled: Boolean) {
    val actualCount = if (tab == DetailTab.README) 1 else count
    items(actualCount, key = { "placeholder:${tab.name}:$it" }, contentType = { tab }) { index ->
        val reveal = if (motionEnabled) Modifier.animateItem(
            fadeInSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
            placementSpec = null,
            fadeOutSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
        ) else Modifier
        val gapModifier = if (tab != DetailTab.README) Modifier.padding(bottom = HistoryItemSpacing) else Modifier
        CandyCard(reveal.then(gapModifier).fillMaxWidth().historyLoadingSemantics(index)) {
            HistorySkeletonLines(tab, index, Modifier.fillMaxWidth().height(tab.placeholderHeight))
        }
    }
}

internal val LocalDetailEmptyMinHeight = androidx.compose.runtime.compositionLocalOf {
    androidx.compose.ui.unit.Dp.Unspecified
}

private enum class HistoryFooterState { Idle, Paging, Retrying, Failed, Empty, Changed, End }

@Composable
internal fun LazyItemScope.HistoryFooter(
    state: DetailViewModel.UiState,
    tab: DetailTab,
    displayedCount: Int,
    showPagingIndicator: Boolean,
    modifier: Modifier,
    onLoadMore: () -> Unit,
) {
    val commits = tab == DetailTab.COMMITS
    if (commits && state.commitsFailed && state.banner == io.candy.tick.data.SourceError.BranchUnavailable) return
    val count = if (commits) state.commits.size else state.releases.size
    val end = if (commits) state.commitsEnd else state.releasesEnd
    val failed = if (commits) state.commitsFailed else state.releasesFailed
    val loading = if (commits) state.commitsLoading else state.releasesLoading
    val reloading = if (commits) state.commitsReloading else state.releasesReloading
    val paused = if (commits) state.commitsPagingPaused else state.releasesPagingPaused
    if (!reloading && !loading && !failed && !end && !paused && !state.manualRefresh && count > 0) {
        LaunchedEffect(count) { onLoadMore() }
    }
    val phase = when {
        failed && loading && !reloading -> HistoryFooterState.Retrying
        failed -> HistoryFooterState.Failed
        paused -> HistoryFooterState.Changed
        end && displayedCount == 0 -> HistoryFooterState.Empty
        end -> HistoryFooterState.End
        !reloading && loading && showPagingIndicator -> HistoryFooterState.Paging
        else -> HistoryFooterState.Idle
    }
    // 统一防闪烁兜底：快速失败时 Retrying 至少稳住 380ms（尊重关闭动画），成功则零延迟直出
    val dwellingRetry = io.candy.tick.ui.common.rememberMinDwellBusy(phase == HistoryFooterState.Retrying)
    val shownPhase = if (phase == HistoryFooterState.Failed && dwellingRetry) {
        HistoryFooterState.Retrying
    } else {
        phase
    }
    val motionEnabled = rememberMotionEnabled()
    val emptyMinHeight = LocalDetailEmptyMinHeight.current
    val emptySpace = if (emptyMinHeight != androidx.compose.ui.unit.Dp.Unspecified) {
        Modifier.height(emptyMinHeight)
    } else {
        Modifier.fillParentMaxHeight(0.45f)
    }
    AnimatedContent(
        targetState = shownPhase to displayedCount,
        contentKey = { it.first },
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
        transitionSpec = {
            statusTextTransition(
                motion = motionEnabled,
                sizeTransform = SizeTransform { _, _ ->
                    if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                },
            )
        },
        label = "historyFooter",
    ) { (visiblePhase, visibleCount) ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // Only full-list states reserve this space. Natural content can grow past it on short screens.
            if (visibleCount == 0 && visiblePhase != HistoryFooterState.Idle) Spacer(emptySpace)
            when (visiblePhase) {
                HistoryFooterState.Idle -> Unit
                HistoryFooterState.Paging -> Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    contentAlignment = Alignment.Center,
                ) { LoadingDots(size = 18.dp) }
                HistoryFooterState.Retrying -> Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    LoadingDots(size = 18.dp)
                }
                HistoryFooterState.Failed -> {
                    val message = stringResource(if (commits) R.string.commits_load_failed else R.string.releases_load_failed)
                    val err = if (commits) state.commitsError else state.releasesError
                    val reason = err?.let { io.candy.tick.ui.common.sourceErrorText(it) }
                    val retryEnabled = failed && !loading && !reloading
                    if (visibleCount > 0) {
                        InlineErrorRow(reason ?: message, onRetry = onLoadMore, retryEnabled = retryEnabled)
                    } else {
                        StatusPage(
                            isError = true,
                            title = message,
                            subtitle = reason,
                            actionLabel = stringResource(R.string.retry),
                            onAction = onLoadMore,
                            actionEnabled = retryEnabled,
                        )
                    }
                }
                HistoryFooterState.Empty -> StatusPage(
                    icon = ImageVector.vectorResource(if (commits) R.drawable.ic_git_commit else R.drawable.ic_tag),
                    title = stringResource(if (commits) R.string.detail_no_commits else R.string.detail_no_releases),
                )
                HistoryFooterState.Changed -> top.yukonga.miuix.kmp.basic.Text(
                    text = stringResource(R.string.detail_history_changed),
                    modifier = Modifier.padding(top = 14.dp, start = 16.dp, end = 16.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                )
                HistoryFooterState.End -> FooterText(
                    if (commits) R.plurals.footer_commits else R.plurals.footer_releases,
                    visibleCount,
                )
            }
        }
    }
}
