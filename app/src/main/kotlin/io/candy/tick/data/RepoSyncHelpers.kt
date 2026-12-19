package io.candy.tick.data

import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.TrackedRepo
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 仓库同步与发布排序纯辅助函数（从 RepoRepository.kt 拆离）。
 */
internal fun List<ReleaseRecord>.sortedByPublishedAtDesc(): List<ReleaseRecord> =
    if (size <= 1 || none { it.effectiveTime != null }) this
    else withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<ReleaseRecord>> { it.value.effectiveTime ?: Instant.MIN }
                .thenBy { it.index },
        )
        .map { it.value }

internal fun List<ReleaseRecord>.promoteUpdatedRollingReleases(): List<ReleaseRecord> {
    if (size <= 1 || none { it.isRollingTag && it.hasUpdatedAssets }) return this
    val (rolling, regular) = partition { it.isRollingTag && it.hasUpdatedAssets }
    val sortedRolling = rolling.sortedByDescending { it.effectiveTime ?: Instant.MIN }
    val result = regular.toMutableList()
    for (item in sortedRolling) {
        val t = item.effectiveTime ?: continue
        val insertIdx = result.indexOfFirst { r -> t > (r.effectiveTime ?: Instant.MIN) }
        if (insertIdx >= 0) result.add(insertIdx, item) else result.add(item)
    }
    return result
}

internal fun List<String>.newerThan(previous: String?): List<String> {
    if (previous.isNullOrEmpty()) return this
    val index = indexOf(previous)
    return if (index >= 0) take(index) else take(1)
}

internal suspend fun List<TrackedRepo>.forEachSyncRepo(action: suspend (TrackedRepo) -> Unit) = coroutineScope {
    val next = AtomicInteger()
    repeat(minOf(size, 5)) {
        launch {
            while (true) {
                val repo = getOrNull(next.getAndIncrement()) ?: break
                action(repo)
            }
        }
    }
}
