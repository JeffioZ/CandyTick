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
}
