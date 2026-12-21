package io.candy.tick.ui.detail

import android.util.LruCache
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.TrackedRepo
import java.time.Instant

/**
 * 详情页发布/提交分页游标状态机与进程级历史缓存（从 DetailViewModel.kt 拆离）。
 */
internal data class HistoryPage<T>(val rows: List<T>, val end: Boolean)

internal class HistoryCursor<T>(private val pageSize: Int, private val key: (T) -> String) {
    var readingIds: Set<String> = emptySet()
    var headerInView = false
    var nextPage = 1
        private set
    var pagingPaused = false
        private set
    private var heldFirstPage: List<T>? = null
    private var needsTailAnchor = false

    fun startReload() {
        readingIds = emptySet()
        headerInView = false
        heldFirstPage = null
        needsTailAnchor = false
        pagingPaused = false
    }

    fun reset() {
        startReload()
        nextPage = 1
    }

    fun takeHeldPage(): HistoryPage<T>? {
        val received = heldFirstPage ?: return null
        startReload()
        return accept(emptyList(), false, 1, received, false)
    }

    fun accept(
        previous: List<T>,
        previousEnd: Boolean,
        page: Int,
        received: List<T>?,
        silentReload: Boolean,
    ): HistoryPage<T> {
        if (received == null) {
            if (page > 1 || previous.isEmpty()) {
                nextPage = page
                return HistoryPage(previous, false)
            }
            return HistoryPage(previous, previousEnd)
        }
        if (needsTailAnchor && page > 1) {
            val tail = previous.lastOrNull()?.let(key)
            val index = received.indexOfFirst { key(it) == tail }
            if (index < 0) {
                pagingPaused = true
                return HistoryPage(previous, previousEnd)
            }
            needsTailAnchor = false
            nextPage = page + 1
            return HistoryPage((previous + received.drop(index + 1)).distinctBy(key), received.size < pageSize)
        }

        val rows = mergePage(previous, page, received, key)
        val displacesReader = silentReload && readingIds.any { id ->
            val before = previous.indexOfFirst { key(it) == id }
            val after = rows.indexOfFirst { key(it) == id }
            before >= 0 && (after < 0 || previous[before] != rows[after] || headerInView && before != after)
        }
        if (displacesReader) {
            heldFirstPage = received
            needsTailAnchor = rows.lastOrNull()?.let(key) != previous.lastOrNull()?.let(key)
            pagingPaused = received.size < pageSize
            nextPage = if (needsTailAnchor) maxOf(2, nextPage) else 2
            return HistoryPage(previous, previousEnd)
        }
        nextPage = page + 1
        return HistoryPage(rows, received.size < pageSize)
    }
}

internal object DetailHistoryCache {
    private data class Key(val id: Long, val addedAt: Instant, val provider: String, val owner: String, val repo: String)

    class Pages {
        var branch: String? = null
        var commits: List<CommitRecord>? = null
        var releases: List<ReleaseRecord>? = null
        var commitRequest = 0L
        var releaseRequest = 0L
    }

    private val recent = LruCache<Key, Pages>(6)

    fun pages(repo: TrackedRepo): Pages {
        val key = Key(repo.id, repo.addedAt, repo.provider, repo.owner, repo.repo)
        return recent.get(key) ?: Pages().also { recent.put(key, it) }
    }

    fun clear() {
        recent.evictAll()
    }
}

internal fun clearDetailHistoryCache() {
    DetailHistoryCache.clear()
}

internal fun isHistoryStaleAgainstSnapshot(
    tab: DetailViewModel.DetailTab,
    state: DetailViewModel.UiState,
): Boolean {
    val snapshot = state.snapshot ?: return false
    return when (tab) {
        DetailViewModel.DetailTab.RELEASES -> {
            if (state.releases.isEmpty()) return false
            val loadedTags = state.releases.mapTo(HashSet(state.releases.size)) { it.tagName }
            if (snapshot.activity.unreadReleaseTags.any { it !in loadedTags }) return true
            val trackedTag = snapshot.trackedReleaseTag(state.repo?.linkedPackage != null)
            trackedTag != null && trackedTag !in loadedTags
        }
        DetailViewModel.DetailTab.COMMITS -> {
            if (state.commits.isEmpty()) return false
            val loadedShas = state.commits.mapTo(HashSet(state.commits.size)) { it.sha }
            if (snapshot.activity.unreadCommitShas.any { it !in loadedShas }) return true
            val headSha = snapshot.lastCommitSha
            headSha != null && headSha !in loadedShas
        }
        DetailViewModel.DetailTab.README -> false
    }
}

internal fun <T, K> mergePage(previous: List<T>, page: Int, received: List<T>?, key: (T) -> K): List<T> {
    if (received == null) return previous
    return (if (page == 1) received else previous + received).distinctBy(key)
}
