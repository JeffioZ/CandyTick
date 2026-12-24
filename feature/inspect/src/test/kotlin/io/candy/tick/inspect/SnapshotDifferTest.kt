package io.candy.tick.inspect

import io.candy.tick.inspect.snapshot.SnapshotDiffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotDifferTest {

    @Test
    fun `detects added, removed, changed, and moved items accurately`() {
        val oldApp = SnapshotAppRecord(
            packageName = "com.example.demo",
            label = "Demo",
            versionName = "1.0",
            versionCode = 10,
            firstInstallTime = 1000L,
            lastUpdateTime = 2000L,
            abi = AbiCode.ARMV7,
            targetSdk = 34,
            minSdk = 26,
            compileSdk = 34,
            packageSizeBytes = 10_000_000L,
            isSystem = false,
            nativeLibs = listOf(
                SnapshotNativeEntry("libfoo.so", 100_000L),
                SnapshotNativeEntry("libold.so", 50_000L),
            ),
            services = listOf("com.example.old.SyncService"),
        )
        val newApp = oldApp.copy(
            versionName = "2.0",
            versionCode = 20,
            lastUpdateTime = 3000L,
            abi = AbiCode.ARMV8,
            targetSdk = 36,
            packageSizeBytes = 12_000_000L,
            nativeLibs = listOf(
                SnapshotNativeEntry("libfoo.so", 150_000L),
                SnapshotNativeEntry("libnew.so", 80_000L),
            ),
            services = listOf("com.example.newpkg.SyncService"),
        )

        val diffs = SnapshotDiffer.computeDiffs(listOf(oldApp), listOf(newApp))
        assertEquals(1, diffs.size)
        val d = diffs.first()
        assertTrue(d.hasAdded)
        assertTrue(d.hasRemoved)
        assertTrue(d.hasChanged)
        assertTrue(d.hasMoved)

        assertEquals(DiffKind.CHANGED, d.nativeDiffs.first { it.name == "libfoo.so" }.kind)
        assertEquals(DiffKind.ADDED, d.nativeDiffs.first { it.name == "libnew.so" }.kind)
        assertEquals(DiffKind.REMOVED, d.nativeDiffs.first { it.name == "libold.so" }.kind)
        assertEquals(DiffKind.MOVED, d.serviceDiffs.single().kind)

        val report = SnapshotDiffer.generateTextReport(d, useIec = false)
        assertTrue(report.contains("com.example.demo"))
        assertTrue(report.contains("libnew.so"))
        assertTrue(report.contains("SyncService"))
    }

    @Test
    fun `omits arrow when dex class count is unchanged`() {
        val oldApp = SnapshotAppRecord(
            packageName = "com.example.dex",
            label = "DexApp",
            versionName = "1.0",
            versionCode = 1,
            firstInstallTime = 1000L,
            lastUpdateTime = 2000L,
            abi = AbiCode.ARMV8,
            targetSdk = 35,
            minSdk = 26,
            compileSdk = 35,
            packageSizeBytes = 10_000L,
            isSystem = false,
            packageEntries = listOf(
                SnapshotPackageEntry("classes.dex", sizeBytes = 1000L, crc32 = 111L, classCount = 50),
            ),
        )
        val newApp = oldApp.copy(
            versionName = "1.1",
            versionCode = 2,
            lastUpdateTime = 3000L,
            packageEntries = listOf(
                SnapshotPackageEntry("classes.dex", sizeBytes = 2000L, crc32 = 222L, classCount = 50),
            ),
        )
        val diff = SnapshotDiffer.computeDiffs(listOf(oldApp), listOf(newApp)).single()
        val dexDetail = diff.packageDiffs.single().newDetail.orEmpty()
        assertTrue(dexDetail.contains("50 classes"))
        assertTrue(!dexDetail.contains("50 classes → 50 classes"))
    }

    @Test
    fun metaOnlyUpdateDoesNotMarkRowChanged() {
        val oldApp = SnapshotAppRecord(
            packageName = "com.example.metaonly",
            label = "MetaOnly",
            versionName = "1.0.0",
            versionCode = 1L,
            firstInstallTime = 100L,
            lastUpdateTime = 100L,
            abi = AbiCode.ARMV8,
            targetSdk = 35,
            minSdk = 24,
            compileSdk = 35,
            isSystem = false,
            packageSizeBytes = 1000L,
        )
        val newApp = oldApp.copy(
            versionName = "1.0.1",
            versionCode = 2L,
            packageSizeBytes = 1200L,
            lastUpdateTime = 200L,
        )
        val diff = SnapshotDiffer.computeDiffs(listOf(oldApp), listOf(newApp)).single()
        assertTrue(diff.hasMetaChanged)
        assertTrue(diff.hasChanged)
        assertTrue(!diff.hasComponentChanges)
        assertTrue(!diff.hasRowAdded)
        assertTrue(!diff.hasRowRemoved)
        assertTrue(!diff.hasRowChanged)
        assertTrue(!diff.hasRowMoved)
    }
}
