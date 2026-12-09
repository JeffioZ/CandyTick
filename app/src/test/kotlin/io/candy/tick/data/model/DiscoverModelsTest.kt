package io.candy.tick.data.model

import io.candy.tick.data.AppStateStore
import io.candy.tick.data.PROVIDER_GITHUB
import io.candy.tick.data.RepoInfo
import io.candy.tick.data.RepoInfoResult
import io.candy.tick.data.RepoRepository
import io.candy.tick.data.RepoSearchPage
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.SourceProvider
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiscoverModelsTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun sampleRepo(id: Long) = RepoInfo(
        githubId = id,
        owner = "owner$id",
        repo = "repo$id",
        stars = (1000 + id).toInt(),
        pushedAt = Instant.parse("2026-11-01T00:00:00Z"),
        archived = false,
        description = "Sample $id",
        etag = null,
        defaultBranch = "main",
        forks = 10,
        openIssues = 2,
        license = "MIT",
        ownerAvatar = "https://example.com/$id.png",
        htmlUrl = "https://github.com/owner$id/repo$id",
    )

    @Test fun categoryQueriesContainExpectedDateWindows() {
        val today = LocalDate.of(2026, 12, 2)
        assertEquals("topic:android-app archived:false pushed:>=2026-09-03 stars:>100", DiscoverCategory.ANDROID.buildQuery(today))
        assertEquals("topic:android-app archived:false created:>=2026-06-05 stars:30..5000", DiscoverCategory.NEW_APPS.buildQuery(today))
        assertEquals("archived:false created:>=2026-11-18 stars:>100", DiscoverCategory.TRENDING.buildQuery(today))
        assertEquals(
            "topic:android-app archived:false pushed:>=2025-12-02 stars:50..5000",
            DiscoverCategory.ANDROID.buildRandomPoolQuery(today),
        )
        assertEquals(
            "topic:android-app archived:false pushed:>=2025-12-02 created:>=2025-12-02 stars:20..1000",
            DiscoverCategory.NEW_APPS.buildRandomPoolQuery(today),
        )
        assertEquals(
            "archived:false pushed:>=2025-12-02 stars:100..5000",
            DiscoverCategory.TRENDING.buildRandomPoolQuery(today),
        )
    }

    @Test fun maintainedWithinChecksArchiveAndPushedWindow() {
        val now = Instant.parse("2026-12-05T00:00:00Z")
        assertTrue(sampleRepo(1).copy(pushedAt = Instant.parse("2026-01-01T00:00:00Z"), archived = false).isMaintainedWithin(365, now))
        assertFalse(sampleRepo(2).copy(pushedAt = Instant.parse("2026-11-01T00:00:00Z"), archived = true).isMaintainedWithin(365, now))
        assertFalse(sampleRepo(3).copy(pushedAt = Instant.parse("2025-11-01T00:00:00Z"), archived = false).isMaintainedWithin(365, now))
        assertFalse(sampleRepo(4).copy(pushedAt = null, archived = false).isMaintainedWithin(365, now))
    }

    @Test fun cacheCodecRoundTripsAndHandlesCorruptInput() {
        val items = listOf(sampleRepo(1), sampleRepo(2))
        val encoded = DiscoverCacheCodec.encode(123456L, items)
        val decoded = DiscoverCacheCodec.decode(encoded)
        assertEquals(123456L, decoded?.first)
        assertEquals(items, decoded?.second)
        assertNull(DiscoverCacheCodec.decode("{not-json"))
    }

    @Test fun loadDiscoverUsesFreshCacheAndFallsBackToStaleOnNetworkError() = runBlocking {
        var calls = 0
        var shouldFail = false
        val provider = object : SourceProvider {
            override suspend fun repoInfo(owner: String, repo: String, etag: String?) = RepoInfoResult.NotModified
            override suspend fun commits(owner: String, repo: String, page: Int, sha: String?) = emptyList<CommitRecord>()
            override suspend fun releases(owner: String, repo: String, page: Int, perPage: Int) = emptyList<ReleaseRecord>()
            override suspend fun search(query: String, sort: String?, order: String, perPage: Int): RepoSearchPage {
                calls++
                if (shouldFail) throw SourceException(SourceError.NetworkUnreachable)
                return RepoSearchPage(repositories = listOf(sampleRepo(10), sampleRepo(11)))
            }
        }
        val files = temporary.newFolder("files")
        val cache = temporary.newFolder("cache")
        val repo = RepoRepository(
            store = AppStateStore(files, temporary.newFolder("backup")),
            providers = mapOf(PROVIDER_GITHUB to provider),
            filesDir = files,
            cacheDir = cache,
        )

        val t0 = 1_000_000L
        val first = repo.loadDiscover(DiscoverCategory.ANDROID, nowEpochMs = t0)
        assertEquals(2, first.repositories.size)
        assertFalse(first.isStale)
        assertEquals(1, calls)

        // 10 分钟后仍在 TTL 内：命中缓存，不发网络请求
        val second = repo.loadDiscover(DiscoverCategory.ANDROID, nowEpochMs = t0 + 10 * 60 * 1000L)
        assertFalse(second.isStale)
        assertEquals(1, calls)

        // 超过 TTL 且网络失败：降级返回过期缓存
        shouldFail = true
        val expiredTime = t0 + RepoRepository.DISCOVER_CACHE_TTL_MS + 1L
        val diskSnapshot = repo.readCachedDiscover(DiscoverCategory.ANDROID, nowEpochMs = expiredTime)
        assertEquals(2, diskSnapshot?.repositories?.size)
        assertFalse(diskSnapshot?.isFresh ?: true)
        val stale = repo.loadDiscover(
            DiscoverCategory.ANDROID,
            nowEpochMs = expiredTime,
        )
        assertTrue(stale.isStale)
        assertEquals(2, stale.repositories.size)
        assertEquals(2, calls)

        // 清空内存缓存与磁盘后，再次加载会重新发起网络请求
        shouldFail = false
        repo.clearMemoryCaches()
        File(cache, "discover").deleteRecursively()
        val reloaded = repo.loadDiscover(DiscoverCategory.ANDROID, nowEpochMs = t0 + 1000L)
        assertFalse(reloaded.isStale)
        assertEquals(3, calls)
    }
}
