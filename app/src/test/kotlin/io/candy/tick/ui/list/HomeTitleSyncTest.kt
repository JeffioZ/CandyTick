package io.candy.tick.ui.list

import io.candy.tick.data.model.SyncStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTitleSyncTest {
    @Test fun returningDuringTheSameRunClearsStaleFrameButResumesRunningIndicator() {
        val title = HomeTitleSync()
        val first = SyncStatus.Running()
        val done = SyncStatus.Done(first, changed = 1, failed = 0)
        assertFalse(title.shouldAnimate(SyncStatus.Idle))
        assertTrue(title.shouldAnimate(first))
        assertEquals(0, title.visitEpoch)

        // Leaving while idle must not bump visitEpoch or disrupt unrelated indicators.
        title.leave(SyncStatus.Idle)
        assertEquals(0, title.visitEpoch)

        // Leaving while still running bumps visitEpoch to reset in-flight visuals,
        // but returning while the same run is still active shows the indicator again.
        title.leave(first)
        assertEquals(1, title.visitEpoch)
        assertTrue(title.shouldAnimate(first))
        assertFalse(title.isDoneDismissed(done))
        assertTrue(title.shouldShowDone(done))

        // Leaving after Done bumps visitEpoch and suppresses replaying that completion.
        title.leave(done)
        assertEquals(2, title.visitEpoch)
        assertTrue(title.isDoneDismissed(done))
        assertFalse(title.shouldShowDone(done))

        // A pull-owned run stays suppressed on the title bar.
        val second = SyncStatus.Running()
        title.pullOwnedRun = second
        val secondDone = SyncStatus.Done(second, changed = 1, failed = 0)
        assertFalse(title.shouldAnimate(second))
        assertFalse(title.isDoneDismissed(secondDone))
        assertFalse(title.shouldShowDone(secondDone))
    }

    @Test fun markAllReadReadyWaitsForActiveSyncUnlessAlreadyUnlocked() {
        // New unread discovered during an active sync stays hidden until sync settles.
        assertFalse(nextMarkAllReadReady(previous = false, hasAnyUnread = true, syncInProgress = true))
        // Once sync finishes, unread unlocks the action.
        assertTrue(nextMarkAllReadReady(previous = false, hasAnyUnread = true, syncInProgress = false))
        // Existing unlocked action stays visible across a subsequent sync or tab return.
        assertTrue(nextMarkAllReadReady(previous = true, hasAnyUnread = true, syncInProgress = true))
        // Clearing all unread resets the gate.
        assertFalse(nextMarkAllReadReady(previous = true, hasAnyUnread = false, syncInProgress = false))
        assertFalse(nextMarkAllReadReady(previous = true, hasAnyUnread = false, syncInProgress = true))
    }

    @Test fun filterChipReadyWaitsForActiveSyncUnlessAlreadyUnlocked() {
        assertFalse(nextFilterChipReady(previous = false, hasMatches = true, syncInProgress = true))
        assertTrue(nextFilterChipReady(previous = false, hasMatches = true, syncInProgress = false))
        assertTrue(nextFilterChipReady(previous = true, hasMatches = true, syncInProgress = true))
        assertFalse(nextFilterChipReady(previous = true, hasMatches = false, syncInProgress = false))
        assertFalse(nextFilterChipReady(previous = true, hasMatches = false, syncInProgress = true))
    }
}
