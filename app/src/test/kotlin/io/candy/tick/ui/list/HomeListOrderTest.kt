package io.candy.tick.ui.list

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeListOrderTest {
    private val defaultSort = SortOrder()

    @Test fun defersNewcomersWhilePausedUntilHomeResumes() {
        val previous = HomeListOrder(ids = listOf(1L, 2L, 3L), pinned = setOf(1L), sort = defaultSort, query = "")
        val ranked = HomeListOrder(ids = listOf(99L, 1L, 2L, 3L), pinned = setOf(1L), sort = defaultSort, query = "")

        val deferred = ranked.deferNewcomersWhilePaused(previous)
        assertEquals(listOf(1L, 2L, 3L), deferred.ids)
        assertEquals(setOf(1L), deferred.pinned)
    }

    @Test fun dropsDeletedItemsImmediatelyWhileStillDeferringNewcomers() {
        val previous = HomeListOrder(ids = listOf(1L, 2L, 3L), pinned = setOf(1L, 2L), sort = defaultSort, query = "")
        val ranked = HomeListOrder(ids = listOf(99L, 1L, 3L), pinned = setOf(1L), sort = defaultSort, query = "")

        val deferred = ranked.deferNewcomersWhilePaused(previous)
        assertEquals(listOf(1L, 3L), deferred.ids)
        assertEquals(setOf(1L), deferred.pinned)
    }

    @Test fun doesNotDeferWhenTransitioningFromEmptyOrAllRemoved() {
        val empty = HomeListOrder(ids = emptyList(), pinned = emptySet(), sort = defaultSort, query = "")
        val firstRepo = HomeListOrder(ids = listOf(99L), pinned = emptySet(), sort = defaultSort, query = "")
        assertEquals(listOf(99L), firstRepo.deferNewcomersWhilePaused(empty).ids)

        val previous = HomeListOrder(ids = listOf(1L), pinned = emptySet(), sort = defaultSort, query = "")
        val replaced = HomeListOrder(ids = listOf(99L), pinned = emptySet(), sort = defaultSort, query = "")
        assertEquals(listOf(99L), replaced.deferNewcomersWhilePaused(previous).ids)
    }
}
