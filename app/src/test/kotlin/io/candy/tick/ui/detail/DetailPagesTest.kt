package io.candy.tick.ui.detail

import io.candy.tick.data.RepoInfo
import io.candy.tick.data.model.BranchInfo
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.RepoActivity
import io.candy.tick.data.model.RepoSnapshot
import io.candy.tick.ui.common.computeElasticRowWidths
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailPagesTest {
    private val previous = listOf("b", "a")

    @Test fun emptyRefreshClearsOldContent() {
        assertEquals(emptyList<String>(), mergePage(previous, 1, emptyList()) { it })
    }

    @Test fun failedRefreshPreservesContent() {
        assertSame(previous, mergePage(previous, 1, null) { it })
    }

    @Test fun overlappingPageKeepsUniqueStableKeys() {
        assertEquals(listOf("b", "a", "z"), mergePage(previous, 2, listOf("a", "z")) { it })
    }

    @Test fun pullJoinsSlowSilentRequestsUntilTheLastResultEvenWhenItFails() {
        val entering = DetailViewModel.UiState(snapshotLoading = true, commitsReloading = true, releasesReloading = true)
        assertFalse(entering.refreshing)
        val pulled = entering.withManualRefresh(requested = true)
        assertTrue(pulled.refreshing)
        assertSame(pulled, pulled.withManualRefresh(requested = true))
        val waiting = pulled.copy(snapshotLoading = false, commitsReloading = false).withManualRefresh()
        assertTrue(waiting.refreshing)
        val done = waiting.copy(releasesReloading = false, releasesFailed = true).withManualRefresh()
        assertFalse(done.manualRefresh)
        assertFalse(done.refreshing)
        assertFalse(done.copy(snapshotLoading = true).refreshing)
    }

    @Test fun changingBranchesDuringRefreshWaitsForTheReplacementPage() {
        val metadataPending = DetailViewModel.UiState(snapshotLoading = true).withManualRefresh(requested = true)
        val nextBranch = metadataPending.forNewBranch().copy(snapshotLoading = false).withManualRefresh()
        assertTrue(nextBranch.refreshing)
        assertFalse(nextBranch.copy(commitsReloading = false).withManualRefresh().manualRefresh)
        assertFalse(DetailViewModel.UiState().forNewBranch().refreshing)
    }

    @Test fun aCompletedOrPaginatingTimelineOffersNoSilentRefreshToJoin() {
        val paginating = DetailViewModel.UiState(commitsLoading = true)
        assertSame(paginating, paginating.withManualRefresh(requested = true))
        val settled = paginating.copy(commitsLoading = false)
        assertSame(settled, settled.withManualRefresh(requested = true))
    }

    @Test fun branchPickerPlacesSelectedFirstAndDefaultSecond() {
        val branches = listOf(
            BranchInfo("alpha", null),
            BranchInfo("main", null),
            BranchInfo("dev", null),
            BranchInfo("release-0.4", null),
        )
        val result = orderBranchPickerItems(
            branches = branches,
            explicitBranch = "dev",
            defaultBranch = "main",
            loaded = true,
            listReady = true,
            keyword = "",
        )
        assertEquals(listOf("dev", "main", "alpha", "release-0.4"), result.branches.map { it.name })
        assertNull(result.missingSelection)
    }

    @Test fun branchPickerFollowDefaultAvoidsDuplicates() {
        val branches = listOf(BranchInfo("alpha", null), BranchInfo("main", null))
        val result = orderBranchPickerItems(
            branches = branches,
            explicitBranch = null,
            defaultBranch = "main",
            loaded = true,
            listReady = true,
            keyword = "",
        )
        assertEquals(listOf("main", "alpha"), result.branches.map { it.name })
        assertNull(result.missingSelection)
    }

    @Test fun branchPickerSynthesizesUnloadedSelectedBranchAtTop() {
        val tip = Instant.parse("2026-12-01T08:00:00Z")
        val branches = listOf(BranchInfo("alpha", null), BranchInfo("main", null))
        val result = orderBranchPickerItems(
            branches = branches,
            explicitBranch = "feat/unloaded",
            defaultBranch = "main",
            loaded = true,
            listReady = false,
            keyword = "",
            selectedTipDate = tip,
        )
        assertEquals(BranchInfo("feat/unloaded", tip), result.pinnedCurrent)
        assertEquals(listOf("main", "alpha"), result.branches.map { it.name })
        assertNull(result.missingSelection)

        val filteredOut = orderBranchPickerItems(
            branches = branches,
            explicitBranch = "feat/unloaded",
            defaultBranch = "main",
            loaded = true,
            listReady = false,
            keyword = "main",
            selectedTipDate = tip,
        )
        assertNull(filteredOut.pinnedCurrent)
        assertEquals(listOf("main"), filteredOut.branches.map { it.name })
    }

    @Test fun branchPickerSurfacesRemovedBranchAsMissingSelection() {
        val branches = listOf(BranchInfo("alpha", null), BranchInfo("main", null))
        val result = orderBranchPickerItems(
            branches = branches,
            explicitBranch = "deleted-branch",
            defaultBranch = "main",
            loaded = true,
            listReady = true,
            keyword = "",
        )
        assertEquals("deleted-branch", result.missingSelection)
        assertEquals(listOf("main", "alpha"), result.branches.map { it.name })
    }

    @Test fun branchPickerKeywordFilterPreservesPriority() {
        val branches = listOf(
            BranchInfo("feat/a", null),
            BranchInfo("main", null),
            BranchInfo("feat/b", null),
        )
        val result = orderBranchPickerItems(
            branches = branches,
            explicitBranch = "feat/b",
            defaultBranch = "main",
            loaded = true,
            listReady = true,
            keyword = "feat",
        )
        assertEquals(listOf("feat/b", "feat/a"), result.branches.map { it.name })
    }

    @Test fun elasticRowWidthsAllocateSpaceWithoutStarvingEitherSide() {
        assertEquals(null to null, computeElasticRowWidths(totalWidth = 300, gap = 6, leftNatural = 120, rightNatural = 80))
        // Right is short -> keeps full width; left gets remaining space
        assertEquals(214 to 80, computeElasticRowWidths(totalWidth = 300, gap = 6, leftNatural = 260, rightNatural = 80))
        // Left is short -> keeps full width; right gets remaining space
        assertEquals(100 to 194, computeElasticRowWidths(totalWidth = 300, gap = 6, leftNatural = 100, rightNatural = 240))
        // Both overflow -> 52% / 48% split
        val (leftMax, rightMax) = computeElasticRowWidths(totalWidth = 300, gap = 6, leftNatural = 240, rightNatural = 220)
        assertEquals(153, leftMax)
        assertEquals(141, rightMax)
    }

    @Test fun previewUiStateExposesDisplayFieldsAndPreservesPreviewBranch() {
        val info = RepoInfo(
            githubId = 42L,
            owner = "CandyOrg",
            repo = "CandyApp",
            stars = 123,
            pushedAt = null,
            archived = false,
            description = "desc",
            etag = null,
            defaultBranch = "main",
        )
        val preview = DetailViewModel.UiState(
            previewInfo = info,
            snapshot = info.toSnapshot(),
            previewBranch = "dev",
        )
        assertTrue(preview.isPreview)
        assertFalse(preview.isTracked)
        assertEquals("CandyOrg", preview.displayOwner)
        assertEquals("CandyApp", preview.displayRepo)
        assertEquals("dev", preview.displayExplicitBranch)
        assertEquals("dev", preview.displayBranch)
        assertEquals(42L, preview.displayRepoId)

        val reset = preview.forNewBranch()
        assertEquals(info, reset.previewInfo)
        assertEquals("dev", reset.previewBranch)
    }

    @Test fun previewTargetUsesCaseInsensitiveStableRouteKey() {
        val a = DetailTarget.Preview(owner = "CandyOrg", repo = "CandyApp")
        val b = DetailTarget.Preview(owner = "candyorg", repo = "candyapp", repoId = 99L)
        assertEquals(a.routeKey, b.routeKey)
    }

    @Test fun staleHistoryDetectionFlagsMissingUnreadReleaseOrCommit() {
        val baseSnapshot = RepoSnapshot(
            stars = 10,
            pushedAt = null,
            archived = false,
            description = null,
            lastSyncAt = Instant.EPOCH,
            etag = null,
        )
        val staleReleaseState = DetailViewModel.UiState(
            snapshot = baseSnapshot.copy(
                activity = RepoActivity(unreadReleaseTags = setOf("v1.1")),
            ),
            releases = listOf(ReleaseRecord(tagName = "v1.0", name = "v1.0", body = "", publishedAt = null)),
        )
        assertTrue(isHistoryStaleAgainstSnapshot(DetailViewModel.DetailTab.RELEASES, staleReleaseState))

        val freshReleaseState = staleReleaseState.copy(
            releases = listOf(
                ReleaseRecord(tagName = "v1.1", name = "v1.1", body = "", publishedAt = null),
                ReleaseRecord(tagName = "v1.0", name = "v1.0", body = "", publishedAt = null),
            ),
        )
        assertFalse(isHistoryStaleAgainstSnapshot(DetailViewModel.DetailTab.RELEASES, freshReleaseState))

        val staleCommitState = DetailViewModel.UiState(
            snapshot = baseSnapshot.copy(
                lastCommitSha = "sha2",
                activity = RepoActivity(unreadCommitShas = setOf("sha2")),
            ),
            commits = listOf(CommitRecord(sha = "sha1", message = "init", author = "dev", date = null)),
        )
        assertTrue(isHistoryStaleAgainstSnapshot(DetailViewModel.DetailTab.COMMITS, staleCommitState))
        assertFalse(
            isHistoryStaleAgainstSnapshot(
                DetailViewModel.DetailTab.COMMITS,
                staleCommitState.copy(
                    commits = listOf(CommitRecord(sha = "sha2", message = "new", author = "dev", date = null)),
                ),
            ),
        )
    }
}
