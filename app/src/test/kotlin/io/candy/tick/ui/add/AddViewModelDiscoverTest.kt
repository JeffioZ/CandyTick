package io.candy.tick.ui.add

import io.candy.tick.data.RepoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddViewModelDiscoverTest {

    private fun repo(id: Long) = RepoInfo(
        githubId = id,
        owner = "o$id",
        repo = "r$id",
        stars = (1000 - id).toInt(),
        pushedAt = null,
        archived = false,
        description = null,
        etag = null,
        defaultBranch = "main",
    )

    @Test fun excludesSubscribedAndPrefersNonTop3() {
        val trending = (1L..10L).map(::repo)
        val subscribed = setOf(4L, 5L)
        val seen = mutableSetOf<Long>()

        val (picks, allSubscribed) = pickRandomRepos(
            trending = trending,
            subscribedIds = subscribed,
            currentIds = emptySet(),
            seenIds = seen,
            count = 2,
        )

        assertFalse(allSubscribed)
        assertEquals(2, picks.size)
        assertTrue(picks.none { it.githubId in subscribed })
        // 避开榜单前 3 名（1, 2, 3）
        assertTrue(picks.none { it.githubId in setOf(1L, 2L, 3L) })
    }

    @Test fun cyclesWithoutImmediateRepeatAndResetsWhenExhausted() {
        val trending = (1L..7L).map(::repo) // 非 Top3 为 4,5,6,7（共 4 个）
        val seen = mutableSetOf<Long>()

        val (first, _) = pickRandomRepos(trending, emptySet(), emptySet(), seen, count = 2)
        val firstIds = first.mapTo(HashSet()) { it.githubId }
        val (second, _) = pickRandomRepos(trending, emptySet(), firstIds, seen, count = 2)
        val secondIds = second.mapTo(HashSet()) { it.githubId }

        assertTrue(firstIds.intersect(secondIds).isEmpty())
        assertEquals(setOf(4L, 5L, 6L, 7L), firstIds + secondIds)

        // 全部轮完一圈后再抽，会自动重置 seenIds 并继续避开当前正在展示的卡片
        val (third, _) = pickRandomRepos(trending, emptySet(), secondIds, seen, count = 2)
        assertEquals(2, third.size)
        assertTrue(third.none { it.githubId in secondIds })
    }

    @Test fun returnsAllSubscribedWhenNoCandidateLeft() {
        val trending = listOf(repo(1), repo(2))
        val (picks, allSubscribed) = pickRandomRepos(
            trending = trending,
            subscribedIds = setOf(1L, 2L),
            currentIds = emptySet(),
            seenIds = mutableSetOf(),
        )
        assertTrue(picks.isEmpty())
        assertTrue(allSubscribed)
    }
}
