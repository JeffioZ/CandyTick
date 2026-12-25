package io.candy.tick.inspect

import io.candy.tick.inspect.snapshot.SnapshotDiffer
import io.candy.tick.inspect.snapshot.SnapshotItemStamp
import io.candy.tick.inspect.snapshot.SnapshotPackageStamp
import io.candy.tick.inspect.snapshot.isSuspiciousSnapshotRemoval
import io.candy.tick.inspect.snapshot.planSnapshotDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotDeltaPlannerTest {

    @Test
    fun `planSnapshotDelta skips unchanged modern records and flags legacy unscanned or mutated apps`() {
        val baselineStamps = mapOf(
            "com.unchanged.app" to SnapshotItemStamp("com.unchanged.app", 10L, 1000L, entriesScanned = true),
            "com.unchanged.rro" to SnapshotItemStamp("com.unchanged.rro", 1L, 500L, entriesScanned = true),
            "com.legacy.unscanned" to SnapshotItemStamp("com.legacy.unscanned", 2L, 600L, entriesScanned = false),
            "com.updated.version" to SnapshotItemStamp("com.updated.version", 5L, 700L, entriesScanned = true),
            "com.updated.time" to SnapshotItemStamp("com.updated.time", 6L, 800L, entriesScanned = true),
            "com.removed.app" to SnapshotItemStamp("com.removed.app", 3L, 900L, entriesScanned = true),
        )
        val installedStamps = mapOf(
            "com.unchanged.app" to SnapshotPackageStamp(10L, 1000L),
            "com.unchanged.rro" to SnapshotPackageStamp(1L, 500L),
            "com.legacy.unscanned" to SnapshotPackageStamp(2L, 600L),
            "com.updated.version" to SnapshotPackageStamp(6L, 700L),
            "com.updated.time" to SnapshotPackageStamp(6L, 850L),
            "com.added.app" to SnapshotPackageStamp(1L, 2000L),
        )

        val plan = planSnapshotDelta(baselineStamps, installedStamps)

        assertEquals(setOf("com.unchanged.app", "com.unchanged.rro"), plan.unchangedPackages)
        assertEquals(
            setOf("com.legacy.unscanned", "com.updated.version", "com.updated.time"),
            plan.changedPackages.toSet(),
        )
        assertEquals(listOf("com.added.app"), plan.addedPackages)
        assertEquals(listOf("com.removed.app"), plan.removedPackages)

        assertEquals(
            setOf("com.legacy.unscanned", "com.updated.version", "com.updated.time", "com.removed.app"),
            plan.needBaselineJson.toSet(),
        )
        assertEquals(
            setOf("com.legacy.unscanned", "com.updated.version", "com.updated.time", "com.added.app"),
            plan.needCurrentScan.toSet(),
        )
    }

    @Test
    fun `isSuspiciousSnapshotRemoval protects cache from truncated package lists`() {
        assertFalse(isSuspiciousSnapshotRemoval(baselineCount = 0, removedCount = 0, installedCount = 0))
        assertFalse(isSuspiciousSnapshotRemoval(baselineCount = 300, removedCount = 10, installedCount = 290))
        assertFalse(isSuspiciousSnapshotRemoval(baselineCount = 300, removedCount = 40, installedCount = 260))
        assertTrue(isSuspiciousSnapshotRemoval(baselineCount = 300, removedCount = 299, installedCount = 1))
        assertTrue(isSuspiciousSnapshotRemoval(baselineCount = 100, removedCount = 60, installedCount = 40))
    }

    @Test
    fun `delta subset diff equals full baseline-vs-current diff`() {
        val unchanged1 = sampleRecord("com.unchanged.one", versionCode = 1L, lastUpdateTime = 1000L)
        val unchanged2 = sampleRecord("com.unchanged.two", versionCode = 2L, lastUpdateTime = 1500L)
        val oldChanged = sampleRecord(
            "com.changed.app",
            versionCode = 10L,
            lastUpdateTime = 2000L,
            services = listOf("com.changed.OldSvc"),
        )
        val newChanged = oldChanged.copy(
            versionName = "2.0",
            versionCode = 11L,
            lastUpdateTime = 3000L,
            services = listOf("com.changed.NewSvc"),
        )
        val removed = sampleRecord("com.removed.app", versionCode = 4L, lastUpdateTime = 1800L)
        val added = sampleRecord("com.added.app", versionCode = 1L, lastUpdateTime = 3000L)

        val fullBaseline = listOf(unchanged1, unchanged2, oldChanged, removed)
        val fullCurrent = listOf(unchanged1, unchanged2, newChanged, added)

        val baselineStamps = fullBaseline.associate {
            it.packageName to SnapshotItemStamp(it.packageName, it.versionCode, it.lastUpdateTime, entriesScanned = true)
        }
        val installedStamps = fullCurrent.associate {
            it.packageName to SnapshotPackageStamp(it.versionCode, it.lastUpdateTime)
        }
        val plan = planSnapshotDelta(baselineStamps, installedStamps)
        val baselineByPkg = fullBaseline.associateBy { it.packageName }
        val currentByPkg = fullCurrent.associateBy { it.packageName }

        val fullDiffs = SnapshotDiffer.computeDiffs(fullBaseline, fullCurrent)
        val deltaDiffs = SnapshotDiffer.computeDiffs(
            baseline = plan.needBaselineJson.mapNotNull { baselineByPkg[it] },
            current = plan.needCurrentScan.mapNotNull { currentByPkg[it] },
        )

        assertEquals(fullDiffs, deltaDiffs)
        assertEquals(listOf("com.added.app", "com.changed.app", "com.removed.app"), deltaDiffs.map { it.packageName })
    }

    private fun sampleRecord(
        pkg: String,
        versionCode: Long,
        lastUpdateTime: Long,
        services: List<String> = emptyList(),
    ): SnapshotAppRecord = SnapshotAppRecord(
        packageName = pkg,
        label = pkg,
        versionName = "1.0",
        versionCode = versionCode,
        firstInstallTime = 100L,
        lastUpdateTime = lastUpdateTime,
        abi = AbiCode.ARMV8,
        targetSdk = 35,
        minSdk = 26,
        compileSdk = 35,
        packageSizeBytes = 1_000_000L,
        isSystem = false,
        packageEntries = listOf(SnapshotPackageEntry("classes.dex", 10_000L, 1234L, 50)),
        services = services,
    )
}
