package io.candy.tick.ui.store

import io.candy.tick.data.model.StoreAppUpdate
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.model.StoreSourceCheck
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreDownloadFailure
import io.candy.tick.data.store.StoreTaskState
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreUpdateRowItemTest {

    private val local = LocalInstalledApp(
        packageName = "com.example.demo",
        displayName = "Demo",
        versionCode = 100L,
        versionName = "1.0.0",
        isSystemApp = false,
    )

    private val release = StoreReleaseInfo(
        storeId = "samsung",
        versionCode = 200L,
        versionName = "2.0.0",
        sizeBytes = 1024L,
    )

    private val confirmedCheck = mapOf(
        "samsung" to StoreSourceCheck(confirmedAt = Instant.EPOCH, versionCode = 200L, pending = false),
    )

    private val update = StoreAppUpdate(
        packageName = local.packageName,
        displayName = local.displayName,
        installedVersionCode = local.versionCode,
        installedVersionName = local.versionName,
        isSystemApp = false,
        candidates = listOf(release),
    )

    @Test
    fun `skipped row suppresses failed task and available update`() {
        val failed = StoreTaskState.Failed(
            storeId = "samsung",
            versionCode = 200L,
            reason = StoreDownloadFailure.VERIFY_ARCHIVE,
        )
        val row = StoreUpdateRowItem(
            local = local,
            update = update,
            best = release,
            skippedThrough = 200L,
            task = failed,
            sourceChecks = confirmedCheck,
        )

        assertTrue(row.isSkipped)
        assertFalse(row.hasAvailableUpdate)
        assertNull(row.recommendedTask)
    }

    @Test
    fun `active failure remains visible when not skipped even if best candidate was filtered`() {
        val failed = StoreTaskState.Failed(
            storeId = "samsung",
            versionCode = 200L,
            reason = StoreDownloadFailure.SIGNATURE_MISMATCH,
        )
        val row = StoreUpdateRowItem(
            local = local,
            update = update,
            best = null,
            skippedThrough = null,
            task = failed,
            sourceChecks = confirmedCheck,
        )

        assertFalse(row.isSkipped)
        assertFalse(row.hasAvailableUpdate)
        assertEquals(failed, row.recommendedTask)
    }

    @Test
    fun `excluded row suppresses update, skip, and task state`() {
        val failed = StoreTaskState.Failed(
            storeId = "samsung",
            versionCode = 200L,
            reason = StoreDownloadFailure.NETWORK,
        )
        val row = StoreUpdateRowItem(
            local = local,
            update = update,
            best = release,
            skippedThrough = 200L,
            task = failed,
            sourceChecks = confirmedCheck,
            isExcluded = true,
        )

        assertTrue(row.isExcluded)
        assertFalse(row.isSkipped)
        assertFalse(row.hasAvailableUpdate)
        assertFalse(row.hasPendingCandidate)
        assertNull(row.recommendedTask)
    }
}
