package io.candy.tick.data

import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.model.ApkPublication
import io.candy.tick.data.model.DownloadedApk
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.RepoActivity
import io.candy.tick.data.model.SnapshotDiff
import io.candy.tick.data.model.TrackedRepo
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RepoRepositoryTest {
    @get:Rule val temporary = TemporaryFolder()
    private val tracked = TrackedRepo(42, "o", "r", addedAt = Instant.EPOCH)
    private val info = RepoInfo(
        githubId = 42, owner = "o", repo = "r", stars = 0, pushedAt = null, archived = false,
        description = null, etag = null, defaultBranch = "main",
    )

    @Test fun removingRepoDuringRefreshCannotRestoreItsSnapshot() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val repo = repository {
            entered.complete(Unit)
            release.await()
            RepoInfoResult.Fetched(info)
        }
        repo.restoreRepo(tracked, info.toSnapshot())
        val refresh = async { repo.refreshRepo(tracked.id) }
        entered.await()
        repo.removeRepo(tracked.id)
        release.complete(Unit)
        refresh.await()
        assertTrue(repo.state.value.repos.isEmpty())
        assertTrue(repo.state.value.snapshots.isEmpty())
    }

    @Test fun concurrentAddsAndUndoKeepOneRepository() = runBlocking {
        val repo = repository { RepoInfoResult.Fetched(info) }
        val results = (1..8).map { async { repo.addRepo(info) } }.awaitAll()
        assertEquals(1, results.count { it is RepoRepository.AddResult.Added })
        assertEquals(7, results.count { it == RepoRepository.AddResult.Duplicate })
        repo.restoreRepo(tracked, info.toSnapshot())
        assertEquals(1, repo.state.value.repos.size)
    }

    @Test fun linkingAppWithMatchingCustomNamePreservesItsOrigin() = runBlocking {
        val repo = repository { RepoInfoResult.Fetched(info) }
        repo.restoreRepo(tracked.copy(noteName = "Custom"), null)
        repo.setLinkedPackage(tracked.id, "pkg", "Custom")
        assertFalse(repo.state.value.repos.single().autoNote)
        repo.setLinkedPackage(tracked.id, null)
        assertEquals("Custom", repo.state.value.repos.single().noteName)
    }

    @Test fun firstReleaseIsNewOnlyAfterObservingAnEmptyReleaseList() {
        val unknown = info.toSnapshot()
        val release = unknown.copy(latestReleaseTag = "1")
        assertFalse(SnapshotDiff.hasNewActivity(unknown, release))
        assertTrue(SnapshotDiff.hasNewActivity(unknown.copy(releaseBaselineKnown = true), release))
    }

    @Test fun unlinkedRepoTracksNonApkReleasesAndMarksNewOnesUnread() = runBlocking {
        var page = SyncReleasesResult.Page(
            listOf(ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z"))),
            etag = "etag-1",
        )
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { page },
        )
        repo.restoreRepo(tracked, info.toSnapshot())

        // Initial sync establishes baseline with no unread tags
        repo.syncLatestReleaseTag(tracked.id)
        val initial = repo.state.value.snapshots.getValue(tracked.id)
        assertTrue(initial.anyReleaseBaselineKnown)
        assertEquals("v1.0.0", initial.latestRelease?.tag)
        assertNull(initial.latestApk)
        assertNull(initial.currentReleaseTag)
        assertTrue(initial.activity.unreadReleaseTags.isEmpty())

        // Subsequent non-APK release updates latestRelease, marks unread, and reports activity for unlinked
        page = SyncReleasesResult.Page(
            listOf(
                ReleaseRecord("v1.1.0", null, Instant.parse("2026-11-10T00:00:00Z")),
                ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z")),
            ),
            etag = "etag-2",
        )
        repo.syncLatestReleaseTag(tracked.id)
        val updated = repo.state.value.snapshots.getValue(tracked.id)
        assertEquals("v1.1.0", updated.latestRelease?.tag)
        assertNull(updated.latestApk)
        assertNull(updated.currentReleaseTag)
        assertEquals(setOf("v1.1.0"), updated.activity.unreadReleaseTags)
        assertTrue(SnapshotDiff.hasNewActivity(initial, updated, linked = false))
        assertFalse(SnapshotDiff.hasNewActivity(initial, updated, linked = true))
    }

    @Test fun legacySnapshotWithoutAnyReleaseBaselineSkipsOldEtagOnceWithoutUnread() = runBlocking {
        val seenEtags = mutableListOf<String?>()
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { etag ->
                seenEtags += etag
                if (etag == null) {
                    SyncReleasesResult.Page(
                        listOf(ReleaseRecord("v2.0.0", null, Instant.parse("2026-11-05T00:00:00Z"))),
                        etag = "new-etag",
                    )
                } else {
                    SyncReleasesResult.NotModified
                }
            },
        )
        repo.restoreRepo(
            tracked,
            info.toSnapshot().copy(releaseBaselineKnown = true, releasePageEtag = "old-etag"),
        )

        repo.syncLatestReleaseTag(tracked.id)
        val first = repo.state.value.snapshots.getValue(tracked.id)
        assertEquals(listOf<String?>(null), seenEtags)
        assertTrue(first.anyReleaseBaselineKnown)
        assertEquals("v2.0.0", first.latestRelease?.tag)
        assertEquals("new-etag", first.releasePageEtag)
        assertTrue(first.activity.unreadReleaseTags.isEmpty())

        repo.syncLatestReleaseTag(tracked.id)
        assertEquals(listOf(null, "new-etag"), seenEtags)
    }

    @Test fun markCardReleaseSeenClearsBatchedUnreadForUnlinkedNonApkRepo() = runBlocking {
        var page = SyncReleasesResult.Page(
            listOf(ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z"))),
            etag = "e1",
        )
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { page },
        )
        repo.restoreRepo(tracked, info.toSnapshot())
        repo.syncLatestReleaseTag(tracked.id)

        page = SyncReleasesResult.Page(
            listOf(
                ReleaseRecord("v1.2.0", null, Instant.parse("2026-11-03T00:00:00Z")),
                ReleaseRecord("v1.1.0", null, Instant.parse("2026-11-02T00:00:00Z")),
                ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z")),
            ),
            etag = "e2",
        )
        repo.syncLatestReleaseTag(tracked.id)
        val unread = repo.state.value.snapshots.getValue(tracked.id).activity.unreadReleaseTags
        assertEquals(setOf("v1.2.0", "v1.1.0"), unread)

        repo.markCardReleaseSeen(tracked, "v1.2.0", unread)
        assertTrue(repo.state.value.snapshots.getValue(tracked.id).activity.unreadReleaseTags.isEmpty())
    }

    @Test fun markActivityReadClearsOrphanUnreadCommitsWhenHeadMatchesSnapshot() = runBlocking {
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { SyncReleasesResult.NotModified },
        )
        val snapshot = info.toSnapshot().copy(
            lastCommitSha = "57621da",
            activity = RepoActivity(unreadCommitShas = setOf("orphan-sha-not-in-page")),
        )
        repo.restoreRepo(tracked, snapshot)

        // 旧缓存顶部与快照最新游标不一致时，不误清后台未读
        repo.markActivityRead(
            id = tracked.id,
            commitShas = setOf("old-cached-head"),
            visibleCommitHead = "old-cached-head",
            displayedUnreadCommits = setOf("orphan-sha-not-in-page"),
            expectedAddedAt = tracked.addedAt,
            expectedBranch = tracked.branch,
        )
        assertEquals(
            setOf("orphan-sha-not-in-page"),
            repo.state.value.snapshots.getValue(tracked.id).activity.unreadCommitShas,
        )

        // 看到与快照一致的最新提交顶部时，连同不在已加载页中的孤立/深页未读一并清零
        repo.markActivityRead(
            id = tracked.id,
            commitShas = setOf("6e4e195", "57621da"),
            visibleCommitHead = "57621da",
            displayedUnreadCommits = setOf("orphan-sha-not-in-page"),
            expectedAddedAt = tracked.addedAt,
            expectedBranch = tracked.branch,
        )
        val after = repo.state.value.snapshots.getValue(tracked.id).activity
        assertTrue(after.unreadCommitShas.isEmpty())
        assertEquals("57621da", after.recentlyViewedCommits.lastOrNull())
    }

    @Test fun markActivityReadClearsOrphanUnreadReleasesWhenHeadMatchesSnapshot() = runBlocking {
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { SyncReleasesResult.NotModified },
        )
        val snapshot = info.toSnapshot().copy(
            latestRelease = io.candy.tick.data.model.ApkPublication("v2.0.0", Instant.parse("2026-11-30T00:00:00Z")),
            anyReleaseBaselineKnown = true,
            activity = RepoActivity(unreadReleaseTags = setOf("v1.9.0-deleted")),
        )
        repo.restoreRepo(tracked, snapshot)

        // 旧缓存顶部与快照最新 release 不一致时，保留未读
        repo.markActivityRead(
            id = tracked.id,
            releaseTags = setOf("v1.8.0"),
            visibleReleaseHead = "v1.8.0",
            displayedUnreadReleases = setOf("v1.9.0-deleted"),
            expectedAddedAt = tracked.addedAt,
            expectedBranch = tracked.branch,
        )
        assertEquals(
            setOf("v1.9.0-deleted"),
            repo.state.value.snapshots.getValue(tracked.id).activity.unreadReleaseTags,
        )

        // 看到最新 release 顶部时，连同已删除/深页的旧未读一并清零
        repo.markActivityRead(
            id = tracked.id,
            releaseTags = setOf("v2.0.0"),
            visibleReleaseHead = "v2.0.0",
            displayedUnreadReleases = setOf("v1.9.0-deleted"),
            expectedAddedAt = tracked.addedAt,
            expectedBranch = tracked.branch,
        )
        assertTrue(repo.state.value.snapshots.getValue(tracked.id).activity.unreadReleaseTags.isEmpty())
    }

    @Test fun refreshRepoPreservesLatestReleaseAndAnyReleaseBaseline() = runBlocking {
        val updatedInfo = info.copy(stars = 99, etag = "info-2")
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(updatedInfo) },
            fetchReleases = {
                SyncReleasesResult.Page(
                    listOf(ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z"))),
                    etag = "r1",
                )
            },
        )
        repo.restoreRepo(tracked, info.toSnapshot())
        repo.syncLatestReleaseTag(tracked.id)

        repo.refreshRepo(tracked.id)
        val after = repo.state.value.snapshots.getValue(tracked.id)
        assertEquals(99, after.stars)
        assertTrue(after.anyReleaseBaselineKnown)
        assertEquals("v1.0.0", after.latestRelease?.tag)
    }

    @Test fun linkedRepoIgnoresNonApkReleases() = runBlocking {
        val linkedRepo = tracked.copy(linkedPackage = "com.example.app")
        val apk = listOf(ApkAsset("app.apk", "https://example.com/app.apk", 1024L))
        var page = SyncReleasesResult.Page(
            listOf(ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z"), apkAssets = apk)),
            etag = "e1",
        )
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { page },
        )
        repo.restoreRepo(linkedRepo, info.toSnapshot())
        repo.syncLatestReleaseTag(linkedRepo.id)
        val baseline = repo.state.value.snapshots.getValue(linkedRepo.id)

        page = SyncReleasesResult.Page(
            listOf(
                ReleaseRecord("v1.1.0-win", null, Instant.parse("2026-11-10T00:00:00Z")),
                ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z"), apkAssets = apk),
            ),
            etag = "e2",
        )
        repo.syncLatestReleaseTag(linkedRepo.id)
        val after = repo.state.value.snapshots.getValue(linkedRepo.id)
        assertTrue(after.activity.unreadReleaseTags.isEmpty())
        assertEquals("v1.0.0", after.currentReleaseTag)
        assertEquals("v1.1.0-win", after.latestRelease?.tag)
        assertFalse(SnapshotDiff.hasNewActivity(baseline, after, linked = true))
    }

    @Test fun nonApkReleaseMoveBackDoesNotMarkUnreadAndCompletePageClearsRemovedTags() = runBlocking {
        var page = SyncReleasesResult.Page(
            listOf(
                ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z")),
            ),
            etag = "e1",
        )
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { page },
        )
        repo.restoreRepo(tracked, info.toSnapshot())
        repo.syncLatestReleaseTag(tracked.id)

        page = SyncReleasesResult.Page(
            listOf(
                ReleaseRecord("v2.0.0", null, Instant.parse("2026-11-10T00:00:00Z")),
                ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z")),
            ),
            etag = "e2",
        )
        repo.syncLatestReleaseTag(tracked.id)
        assertEquals(setOf("v2.0.0"), repo.state.value.snapshots.getValue(tracked.id).activity.unreadReleaseTags)

        // v2.0.0 is deleted so v1.0.0 becomes top again: movedBack suppresses unread, complete page prunes v2.0.0
        page = SyncReleasesResult.Page(
            listOf(
                ReleaseRecord("v1.0.0", null, Instant.parse("2026-11-01T00:00:00Z")),
            ),
            etag = "e3",
        )
        repo.syncLatestReleaseTag(tracked.id)
        val afterDelete = repo.state.value.snapshots.getValue(tracked.id)
        assertEquals("v1.0.0", afterDelete.latestRelease?.tag)
        assertTrue(afterDelete.activity.unreadReleaseTags.isEmpty())
    }

    @Test fun unlinkedRepoDetectsNewerStablePublishedAfterOutOfOrderBeta() = runBlocking {
        // 复现 WhiteBr1ck/agy-powertools 并行发布线：GitHub /releases 把更早发布的 beta 排在列表首位，
        // 后发布的正式版 v2.19.16 落在索引第 2 位；按 publishedAt 倒序后应识别并标未读。
        var page = SyncReleasesResult.Page(
            listOf(
                ReleaseRecord("v2.20.0-beta.14", null, Instant.parse("2026-12-04T23:12:48Z"), prerelease = true),
                ReleaseRecord("v2.20.0-beta.13", null, Instant.parse("2026-12-04T10:34:00Z"), prerelease = true),
                ReleaseRecord("v2.19.15", null, Instant.parse("2026-12-04T13:15:23Z"), prerelease = false),
            ),
            etag = "e1",
        )
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { page },
        )
        repo.restoreRepo(tracked, info.toSnapshot())
        repo.syncLatestReleaseTag(tracked.id)
        val baseline = repo.state.value.snapshots.getValue(tracked.id)
        assertEquals("v2.20.0-beta.14", baseline.latestRelease?.tag)
        assertTrue(baseline.activity.unreadReleaseTags.isEmpty())

        page = SyncReleasesResult.Page(
            listOf(
                ReleaseRecord("v2.20.0-beta.14", null, Instant.parse("2026-12-04T23:12:48Z"), prerelease = true),
                ReleaseRecord("v2.20.0-beta.13", null, Instant.parse("2026-12-04T10:34:00Z"), prerelease = true),
                ReleaseRecord("v2.19.16", null, Instant.parse("2026-12-04T23:52:44Z"), prerelease = false),
                ReleaseRecord("v2.19.15", null, Instant.parse("2026-12-04T13:15:23Z"), prerelease = false),
            ),
            etag = "e2",
        )
        repo.syncLatestReleaseTag(tracked.id)
        val updated = repo.state.value.snapshots.getValue(tracked.id)
        assertEquals("v2.19.16", updated.latestRelease?.tag)
        assertEquals(setOf("v2.19.16"), updated.activity.unreadReleaseTags)
        assertTrue(SnapshotDiff.hasNewActivity(baseline, updated, linked = false))
    }

    @Test fun promotesRollingReleaseByAssetUpdateTimeWithoutPromotingOldStable() = runBlocking {
        // 复现 tiann/iDroid：beta 首次创建于 12-14，但 APK 附件于 12-18 原地更新；
        // v0.10 于 12-17 发布；旧正式版 v0.8 虽在 12-18 补传了校验文件，但不是滚动 tag，不得被顶到前面。
        val tDec18 = Instant.parse("2026-12-18T04:04:20Z")
        val tDec17 = Instant.parse("2026-12-17T10:34:25Z")
        val tDec14 = Instant.parse("2026-12-14T09:48:17Z")
        val tDec13 = Instant.parse("2026-12-13T10:00:00Z")
        val stable = ReleaseRecord(
            tagName = "v0.10",
            name = "iDroid 0.10",
            publishedAt = tDec17,
            apkAssets = listOf(ApkAsset("iDroid-v0.10.apk", "https://example/0.10.apk", 100L, updatedAt = tDec17)),
            prerelease = false,
        )
        val rollingBeta = ReleaseRecord(
            tagName = "beta",
            name = "iDroid beta 0.10-126-g376a4c9",
            publishedAt = tDec14,
            apkAssets = listOf(ApkAsset("iDroid-beta.apk", "https://example/beta.apk", 120L, updatedAt = tDec18)),
            prerelease = true,
        )
        val oldStableWithLateAsset = ReleaseRecord(
            tagName = "v0.8",
            name = "iDroid 0.8",
            publishedAt = tDec13,
            apkAssets = listOf(ApkAsset("iDroid-v0.8.apk", "https://example/0.8.apk", 90L, updatedAt = tDec18)),
            prerelease = false,
        )

        val ordered = listOf(stable, rollingBeta, oldStableWithLateAsset).promoteUpdatedRollingReleases()
        assertEquals(listOf("beta", "v0.10", "v0.8"), ordered.map { it.tagName })

        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { SyncReleasesResult.Page(listOf(stable, rollingBeta, oldStableWithLateAsset), etag = "e1") },
        )
        repo.restoreRepo(tracked.copy(linkedPackage = "run.idroid.app"), info.toSnapshot())
        repo.syncLatestReleaseTag(tracked.id)
        val snap = repo.state.value.snapshots.getValue(tracked.id)
        assertEquals("beta", snap.latestApk?.tag)
        assertEquals("0.10-126-g376a4c9", snap.latestApk?.resolvedVersion)
        assertEquals(tDec18, snap.latestApk?.publishedAt)

        // 滚动 tag 的已下载缓存：资产更新后 matchesAsset 必须返回 false
        val savedOldBeta = DownloadedApk(
            fileName = "iDroid-beta.apk",
            version = "beta",
            assetName = "iDroid-beta.apk",
            assetUpdatedAt = tDec14,
            assetSize = 110L,
        )
        assertFalse(savedOldBeta.matchesAsset(rollingBeta.apkAssets.first()))
        val savedCurrentBeta = savedOldBeta.copy(assetUpdatedAt = tDec18, assetSize = 120L)
        assertTrue(savedCurrentBeta.matchesAsset(rollingBeta.apkAssets.first()))
    }

    @Test fun resolvesAndCachesSameBaseCommitHashOrderViaCompareApi() = runBlocking {
        // 复现 wxxsfxyzm/InstallerX-Revived：远端 26.12.4c51e23 vs 本机 26.12.7e5b766（本机较新）
        var compareCalls = 0
        var nextResult: CommitCompareResult = CommitCompareResult.Ordered(-1)
        val repo = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { SyncReleasesResult.Page(emptyList(), null) },
            compareCommits = { baseSha, headSha ->
                compareCalls++
                assertEquals("7e5b766", baseSha)
                assertEquals("4c51e23", headSha)
                nextResult
            },
        )
        repo.restoreRepo(tracked.copy(linkedPackage = "com.rosan.installer.x"), info.toSnapshot())

        // 常规可比版本不触发任何 Compare 请求
        assertNull(repo.resolveCommitVersionOrder(tracked.id, "26.12.4c51e23", "26.09"))
        assertEquals(0, compareCalls)

        // 首次触发并缓存「本机版本较新 (-1)」
        assertEquals(-1, repo.resolveCommitVersionOrder(tracked.id, "26.12.4c51e23", "26.12.7e5b766"))
        assertEquals(1, compareCalls)
        val snap = repo.state.value.snapshots.getValue(tracked.id)
        assertEquals(-1, snap.compareWithInstalled("26.12.4c51e23", "26.12.7e5b766"))
        assertTrue(snap.installedIsUpToDate("26.12.4c51e23", "26.12.7e5b766"))

        // 再次调用命中缓存，不再请求
        assertEquals(-1, repo.resolveCommitVersionOrder(tracked.id, "26.12.4c51e23", "26.12.7e5b766"))
        assertEquals(1, compareCalls)

        // 同步仓库 info 后仍保留已缓存的 commitVersionOrder
        repo.refreshRepo(tracked.id)
        assertEquals(-1, repo.state.value.snapshots.getValue(tracked.id).compareWithInstalled("26.12.4c51e23", "26.12.7e5b766"))

        // 失败（网络/限流）不缓存；Incomparable（404/diverged）缓存 null 不再重复查
        nextResult = CommitCompareResult.Failed
        val repo2 = repositoryWithSync(
            fetchInfo = { RepoInfoResult.Fetched(info) },
            fetchReleases = { SyncReleasesResult.Page(emptyList(), null) },
            compareCommits = { _, _ ->
                compareCalls++
                nextResult
            },
        )
        repo2.restoreRepo(tracked, info.toSnapshot())
        assertNull(repo2.resolveCommitVersionOrder(tracked.id, "26.12.4c51e23", "26.12.7e5b766"))
        assertEquals(2, compareCalls)
        nextResult = CommitCompareResult.Incomparable
        assertNull(repo2.resolveCommitVersionOrder(tracked.id, "26.12.4c51e23", "26.12.7e5b766"))
        assertEquals(3, compareCalls)
        assertNull(repo2.resolveCommitVersionOrder(tracked.id, "26.12.4c51e23", "26.12.7e5b766"))
        assertEquals(3, compareCalls)
    }

    private fun repository(fetch: suspend () -> RepoInfoResult): RepoRepository =
        repositoryWithSync(fetchInfo = fetch, fetchReleases = { SyncReleasesResult.Page(emptyList(), null) })

    private fun repositoryWithSync(
        fetchInfo: suspend () -> RepoInfoResult,
        fetchReleases: suspend (String?) -> SyncReleasesResult,
        compareCommits: suspend (String, String) -> CommitCompareResult = { _, _ -> CommitCompareResult.Failed },
    ): RepoRepository {
        val files = temporary.newFolder()
        val store = AppStateStore(files, temporary.newFolder())
        val provider = object : SourceProvider {
            override suspend fun repoInfo(owner: String, repo: String, etag: String?) = fetchInfo()
            override suspend fun commits(owner: String, repo: String, page: Int, sha: String?) = emptyList<CommitRecord>()
            override suspend fun releases(owner: String, repo: String, page: Int, perPage: Int) = emptyList<ReleaseRecord>()
            override suspend fun releasesForSync(owner: String, repo: String, etag: String?) = fetchReleases(etag)
            override suspend fun compareCommits(owner: String, repo: String, baseSha: String, headSha: String) =
                compareCommits(baseSha, headSha)
        }
        return RepoRepository(store, mapOf(PROVIDER_GITHUB to provider), files)
    }
}
