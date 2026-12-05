package io.candy.tick.ui.add

import io.candy.tick.data.RepoInfo
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddViewModelDiscoverTest {

    private val fixedNow = Instant.parse("2026-12-05T00:00:00Z")

    private fun repo(
        id: Long,
        pushedAt: Instant? = Instant.parse("2026-10-01T00:00:00Z"),
        archived: Boolean = false,
    ) = RepoInfo(
        githubId = id,
        owner = "o$id",
        repo = "r$id",
        stars = (1000 - id).toInt(),
        pushedAt = pushedAt,
        archived = archived,
        description = null,
        etag = null,
        defaultBranch = "main",
    )

    @Test fun excludesSubscribedAndPrefersNonTop3() {
        val trending = (1L..10L).map { repo(it) }
        val subscribed = setOf(4L, 5L)
        val seen = mutableSetOf<Long>()

        val (picks, allSubscribed) = pickRandomRepos(
            trending = trending,
            subscribedIds = subscribed,
            currentIds = emptySet(),
            seenIds = seen,
            count = 2,
            now = fixedNow,
        )

        assertFalse(allSubscribed)
        assertEquals(2, picks.size)
        assertTrue(picks.none { it.githubId in subscribed })
        // 避开榜单前 3 名（1, 2, 3）
        assertTrue(picks.none { it.githubId in setOf(1L, 2L, 3L) })
    }

    @Test fun cyclesWithoutImmediateRepeatAndResetsWhenExhausted() {
        val trending = (1L..7L).map { repo(it) } // 非 Top3 为 4,5,6,7（共 4 个）
        val seen = mutableSetOf<Long>()

        val (first, _) = pickRandomRepos(trending, emptySet(), emptySet(), seen, count = 2, now = fixedNow)
        val firstIds = first.mapTo(HashSet()) { it.githubId }
        val (second, _) = pickRandomRepos(trending, emptySet(), firstIds, seen, count = 2, now = fixedNow)
        val secondIds = second.mapTo(HashSet()) { it.githubId }

        assertTrue(firstIds.intersect(secondIds).isEmpty())
        assertEquals(setOf(4L, 5L, 6L, 7L), firstIds + secondIds)

        // 全部轮完一圈后再抽，会自动重置 seenIds 并继续避开当前正在展示的卡片
        val (third, _) = pickRandomRepos(trending, emptySet(), secondIds, seen, count = 2, now = fixedNow)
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
            now = fixedNow,
        )
        assertTrue(picks.isEmpty())
        assertTrue(allSubscribed)
    }

    @Test fun excludesArchivedAndUnmaintainedOverOneYear() {
        val pool = listOf(
            repo(1, pushedAt = Instant.parse("2025-11-01T00:00:00Z")), // 超过 1 年停更
            repo(2, pushedAt = Instant.parse("2026-11-01T00:00:00Z"), archived = true), // 已归档
            repo(3, pushedAt = null), // 未知推送时间
            repo(4, pushedAt = Instant.parse("2026-06-01T00:00:00Z")), // 1 年内维护
            repo(5, pushedAt = Instant.parse("2026-11-20T00:00:00Z")), // 1 年内维护
        )
        val (picks, allSubscribed) = pickRandomRepos(
            trending = pool,
            subscribedIds = emptySet(),
            currentIds = emptySet(),
            seenIds = mutableSetOf(),
            count = 2,
            excludeTopIds = emptySet(),
            now = fixedNow,
        )
        assertFalse(allSubscribed)
        assertEquals(setOf(4L, 5L), picks.mapTo(HashSet()) { it.githubId })
    }
}
