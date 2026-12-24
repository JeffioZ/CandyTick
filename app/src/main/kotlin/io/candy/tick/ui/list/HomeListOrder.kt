package io.candy.tick.ui.list

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.candy.tick.ui.common.Motion
import kotlin.math.roundToInt

internal const val HOME_LIST_FOOTER_KEY = "list-end"

/** Only IDs survive a home-screen visit. Every displayed row still comes from the latest UiState. */
@Immutable
internal data class HomeListOrder(
    val ids: List<Long>,
    val pinned: Set<Long>,
    val sort: SortOrder,
    val query: String,
) {
    fun whileReading(previous: HomeListOrder): HomeListOrder {
        if (sort != previous.sort || query != previous.query || ids == previous.ids) return this
        // Keep the relative order of existing rows. New rows and explicitly (un)pinned
        // rows take their current rank without applying unrelated, deferred rank changes.
        val kept = previous.ids.toMutableSet().apply {
            retainAll(ids.toSet())
            if (query.isEmpty() && pinned != previous.pinned) {
                removeAll { (it in pinned) != (it in previous.pinned) }
            }
        }
        val reading = previous.ids.filter { it in kept }.iterator()
        return copy(ids = ids.map { if (it in kept) reading.next() else it })
    }

    /**
     * 离开首页（非 RESUMED）期间暂缓插入新订阅的仓库，等返回落稳后再合入并播放下让动画；
     * 已删除项立即滤除（防止 live lookup 缺失），空态→首条或排序/搜索变化时不延迟。
     */
    fun deferNewcomersWhilePaused(previous: HomeListOrder): HomeListOrder {
        if (previous.ids.isEmpty() || sort != previous.sort || query != previous.query) return this
        val liveIds = ids.toSet()
        val kept = previous.ids.filter { it in liveIds }
        if (kept.isEmpty()) return this
        val keptSet = kept.toSet()
        return copy(ids = kept, pinned = pinned.filterTo(mutableSetOf()) { it in keptSet })
    }
}

/** 归一化进度（1f→0f）专用无回弹弹簧：0.001f 阈值避免长距离末尾 3~4px 跳停 */
private val ReorderSpringSpec: FiniteAnimationSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Motion.REORDER_STIFFNESS,
    visibilityThreshold = 0.001f,
)

internal sealed class HomeRowMotion(
    private val spec: FiniteAnimationSpec<Float>,
    val handlesFade: Boolean = false,
) {
    protected val remaining = Animatable(1f)
    var active by mutableStateOf(true)
        private set

    fun modifier(id: Any): Modifier = if (active) animatedModifier(id) else Modifier
    open fun currentTranslationY(id: Any): Int = 0
    protected abstract fun animatedModifier(id: Any): Modifier

    suspend fun play(scrolling: Boolean) {
        try {
            if (active && !scrolling) remaining.animateTo(0f, spec)
        } finally {
            active = false
        }
    }
}

/** 列表滚在半路时切换排序回到顶部的兜底过渡：原地轻淡入 + 10dp 柔和落位，不拿旧滚动坐标乱飞 */
private class SortReveal(private val changedIds: Set<Long>) : HomeRowMotion(
    spec = tween(Motion.PANEL, easing = Motion.Decelerate),
    handlesFade = true,
) {
    override fun animatedModifier(id: Any): Modifier =
        if (id is Long && id in changedIds) Modifier.graphicsLayer {
            val r = remaining.value
            alpha = 1f - 0.50f * r
            translationY = 10.dp.toPx() * r
        } else Modifier
}

/** Only animate between two measured positions in the viewport. A lazy list can otherwise
 * synthesize an origin or a destination at its edge for items that have moved off screen. */
private class HomeRowPlacement(
    private val listState: LazyListState,
    private val oldTops: Map<Any, Int>,
    private val raisedId: Long?,
    spec: FiniteAnimationSpec<Float> = tween(Motion.PANEL, easing = Motion.Decelerate),
    private val allowPartial: Boolean = false,
    private val fadeNewcomers: Boolean = false,
    private val staggerNewcomers: Boolean = false,
    private val lastCardId: Long? = null,
) : HomeRowMotion(spec = spec, handlesFade = fadeNewcomers) {
    private val distances by derivedStateOf {
        val layout = listState.layoutInfo
        buildMap<Any, Int> {
            for (item in layout.visibleItemsInfo) {
                val key = item.key
                if (key !is Long && key != HOME_LIST_FOOTER_KEY) continue
                val oldTop = oldTops[key] ?: continue
                val newTop = item.offset
                val inViewport = if (allowPartial) {
                    newTop < layout.viewportEndOffset && newTop + item.size > layout.viewportStartOffset
                } else {
                    newTop >= layout.viewportStartOffset && newTop + item.size <= layout.viewportEndOffset
                }
                if (oldTop != newTop && inViewport) put(key, oldTop - newTop)
            }
        }
    }

    private fun distanceFor(id: Any): Int {
        distances[id]?.let { return it }
        // 删卡前页脚在屏外、删后滑入屏内时，继承最后一张卡的正向补位位移，避免与卡片穿插重叠
        if (id == HOME_LIST_FOOTER_KEY && id !in oldTops && lastCardId != null) {
            return (distances[lastCardId] ?: 0).coerceAtLeast(0)
        }
        return 0
    }

    override fun currentTranslationY(id: Any): Int =
        if (active && !listState.isScrollInProgress) (distanceFor(id) * remaining.value).roundToInt() else 0

    override fun animatedModifier(id: Any): Modifier {
        if (id == HOME_LIST_FOOTER_KEY) {
            return Modifier.graphicsLayer {
                translationY = if (listState.isScrollInProgress) 0f else distanceFor(id) * remaining.value
            }
        }
        if (id !in oldTops) {
            return if (fadeNewcomers) {
                Modifier.graphicsLayer {
                    val r = if (listState.isScrollInProgress) 0f else remaining.value
                    if (staggerNewcomers) {
                        // 前 30% 进度让原首卡先向下让出空间，后 70% 平滑淡入并轻微落位，避免首帧新旧卡重叠
                        val reveal = ((1f - r - 0.30f) / 0.70f).coerceIn(0f, 1f)
                        alpha = reveal
                        translationY = -8.dp.toPx() * (1f - reveal)
                    } else {
                        alpha = 1f - 0.65f * r
                        translationY = 10.dp.toPx() * r
                    }
                }
            } else Modifier
        }
        // 向上晋升（oldTop > newTop）或显式置顶的卡片临时浮在上层，避免被下让卡片遮挡
        val layer = if (id == raisedId || (distances[id] ?: 0) > 0) Modifier.zIndex(1f) else Modifier
        return layer.graphicsLayer {
            translationY = if (listState.isScrollInProgress) 0f else (distances[id] ?: 0) * remaining.value
        }
    }
}

private data class OrderChange(
    val motion: HomeRowMotion? = null,
    val anchorIndex: Int? = null,
    val anchorOffset: Int = 0,
)

internal data class HomeRows(val items: List<ListViewModel.RepoListItem>, val motion: HomeRowMotion?) {
    val revealingSort: Boolean get() = motion?.handlesFade == true && motion.active
}

@Composable
internal fun rememberHomeRows(
    vm: ListViewModel,
    state: ListViewModel.UiState,
    listState: LazyListState,
    resumed: Boolean,
    motionEnabled: Boolean,
    holdOrder: Boolean,
    keepReadingOrder: Boolean,
    headerCount: Int = 0,
): HomeRows {
    val ranked = remember(state.items, state.sortOrder, state.query) {
        HomeListOrder(
            ids = state.items.map { it.repo.id },
            pinned = state.items.mapNotNullTo(mutableSetOf()) { if (it.repo.pinnedAt != null) it.repo.id else null },
            sort = state.sortOrder,
            query = state.query.trim(),
        )
    }
    val atTop by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.totalItemsCount > 0 && !listState.isScrollInProgress &&
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }
    val useLatest = resumed && atTop && !keepReadingOrder
    val order = remember(vm, ranked, useLatest, holdOrder, resumed, motionEnabled) {
        val previous = vm.displayedHomeOrder
        when {
            previous == null -> ranked
            // Keep rendering fresh card data while the sheet owns the sorting interaction.
            holdOrder -> ranked.copy(sort = previous.sort).whileReading(previous)
            !resumed && motionEnabled -> ranked.deferNewcomersWhilePaused(previous)
            useLatest -> ranked
            else -> ranked.whileReading(previous)
        }
    }
    val prevMotionRef = remember(vm) { object { var value: HomeRowMotion? = null } }
    val change = remember(vm, listState, order) {
        val previous = vm.displayedHomeOrder
        if (previous == null || order.ids.isEmpty()) return@remember OrderChange()
        if (order.query != previous.query) return@remember OrderChange(anchorIndex = 0)
        if (previous.ids == order.ids) return@remember OrderChange()

        val canAnimate = resumed && motionEnabled && !holdOrder && !listState.isScrollInProgress
        val layout = listState.layoutInfo
        val prevMotion = prevMotionRef.value
        fun visualTop(key: Any, offset: Int): Int =
            offset + Snapshot.withoutReadObservation { prevMotion?.currentTranslationY(key) ?: 0 }
        if (order.sort != previous.sort) {
            val sortMotion = if (!canAnimate) {
                null
            } else if (atTop) {
                val oldTops = buildMap<Any, Int> {
                    for (row in layout.visibleItemsInfo) {
                        val key = row.key
                        if (key !is Long && key != HOME_LIST_FOOTER_KEY) continue
                        if (row.offset < layout.viewportEndOffset && row.offset + row.size > layout.viewportStartOffset) {
                            put(key, visualTop(key, row.offset))
                        }
                    }
                }
                HomeRowPlacement(
                    listState = listState,
                    oldTops = oldTops,
                    raisedId = null,
                    spec = ReorderSpringSpec,
                    allowPartial = true,
                    fadeNewcomers = true,
                )
            } else {
                SortReveal(buildSet {
                    order.ids.forEachIndexed { index, id ->
                        if (previous.ids.getOrNull(index) != id) add(id)
                    }
                })
            }
            return@remember OrderChange(motion = sortMotion, anchorIndex = 0)
        }

        val pin = if (order.query.isEmpty() && order.pinned != previous.pinned) {
            val changed = (order.pinned - previous.pinned) + (previous.pinned - order.pinned)
            changed.singleOrNull()?.takeIf { it in previous.ids && it in order.ids }?.let { id ->
                planHomePinPlacement(previous.ids, order.ids, id, layout, atTop, headerCount = headerCount)
            }
        } else null
        val membershipChanged = previous.ids.size != order.ids.size || previous.ids.toSet() != order.ids.toSet()
        if (pin == null && !membershipChanged) {
            // 同步后名次变动（仅在顶部生效；滚在半路时已由 whileReading 锁死顺序，不会触达此处）
            val syncOldTops = if (canAnimate && atTop) {
                buildMap<Any, Int> {
                    for (row in layout.visibleItemsInfo) {
                        val key = row.key
                        if (key !is Long && key != HOME_LIST_FOOTER_KEY) continue
                        if (row.offset < layout.viewportEndOffset && row.offset + row.size > layout.viewportStartOffset) {
                            put(key, visualTop(key, row.offset))
                        }
                    }
                }
            } else emptyMap()
            return@remember OrderChange(
                motion = if (syncOldTops.isEmpty()) null else HomeRowPlacement(
                    listState = listState,
                    oldTops = syncOldTops,
                    raisedId = null,
                    spec = ReorderSpringSpec,
                    allowPartial = true,
                    fadeNewcomers = true,
                ),
                anchorIndex = if (atTop) 0 else null,
            )
        }
        val allowPartial = pin == null && membershipChanged
        val oldTops = if (canAnimate) {
            buildMap<Any, Int> {
                for (row in layout.visibleItemsInfo) {
                    val key = row.key
                    val included = when {
                        key is Long -> pin == null || key in pin.animatedIds
                        key == HOME_LIST_FOOTER_KEY -> pin == null
                        else -> false
                    }
                    if (!included) continue
                    val inBounds = if (allowPartial) {
                        row.offset < layout.viewportEndOffset && row.offset + row.size > layout.viewportStartOffset
                    } else {
                        row.offset >= layout.viewportStartOffset && row.offset + row.size <= layout.viewportEndOffset
                    }
                    if (inBounds) put(key, visualTop(key, row.offset))
                }
            }
        } else emptyMap()
        val hasNewcomers = pin == null && membershipChanged && order.ids.any { it !in previous.ids }
        OrderChange(
            motion = if (oldTops.isEmpty()) null else HomeRowPlacement(
                listState = listState,
                oldTops = oldTops,
                raisedId = pin?.raisedId,
                spec = if (hasNewcomers) ReorderSpringSpec else tween(Motion.PANEL, easing = Motion.Decelerate),
                allowPartial = allowPartial,
                fadeNewcomers = hasNewcomers,
                staggerNewcomers = hasNewcomers,
                lastCardId = if (pin == null && membershipChanged) order.ids.lastOrNull() else null,
            ),
            anchorIndex = pin?.anchorIndex ?: if (atTop) 0 else null,
            anchorOffset = pin?.anchorScrollOffset ?: 0,
        )
    }
    val motion = change.motion?.takeIf { motionEnabled && resumed && !holdOrder }
    SideEffect {
        prevMotionRef.value = motion
        if (vm.displayedHomeOrder != order) {
            vm.displayedHomeOrder = order
            change.anchorIndex?.let { listState.requestScrollToItem(it, change.anchorOffset) }
        }
    }
    val scrolling = motion != null && listState.isScrollInProgress
    LaunchedEffect(motion, scrolling) { motion?.play(scrolling) }
    val items = remember(state.items, ranked.ids, order.ids) {
        if (order.ids == ranked.ids) state.items else {
            val live = state.items.associateBy { it.repo.id }
            order.ids.map { live.getValue(it) }
        }
    }
    return HomeRows(items, motion)
}
