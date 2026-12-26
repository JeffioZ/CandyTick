package io.candy.tick.data

import android.content.Context
import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CacheManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun testContext(): Context {
        val filesDir = tempFolder.newFolder("files")
        val cacheDir = tempFolder.newFolder("cache")
        return object : ContextWrapper(null) {
            override fun getFilesDir(): File = filesDir
            override fun getCacheDir(): File = cacheDir
        }
    }

    @Test
    fun cleanSweepsModifiedAndNewlyCreatedImageAndRebuildableCachesInOnePass() {
        val ctx = testContext()
        val manager = CacheManager(ctx)

        val imgCache = File(ctx.cacheDir, "image_cache").apply { mkdirs() }
        val indexFile = File(imgCache, "journal").apply { writeBytes(ByteArray(128)) }
        val lockFile = File(imgCache, "lock").apply { writeBytes(ByteArray(16)) }
        val readmeDir = File(ctx.cacheDir, "readme").apply { mkdirs() }
        val readmeFile = File(readmeDir, "a.json").apply { writeText("hello") }
        val writingTmp = File(readmeDir, "writing.json.123.tmp").apply { writeText("partial") }

        val firstScan = manager.scan()
        assertEquals(0L, firstScan.apkBytes)
        assertEquals(128L + 5L, firstScan.otherBytes)

        // Simulate image cache modifying journal + writing a new cache entry between scan() and clean().
        indexFile.writeBytes(ByteArray(256))
        indexFile.setLastModified(indexFile.lastModified() + 5_000L)
        val flushedEntry = File(imgCache, "f_000001").apply { writeBytes(ByteArray(64)) }
        val newReadme = File(readmeDir, "b.json").apply { writeText("world!") }

        val freed = firstScan.clean()

        assertEquals(256L + 64L + 5L + 6L, freed)
        assertFalse(indexFile.exists())
        assertFalse(flushedEntry.exists())
        assertFalse(readmeFile.exists())
        assertFalse(newReadme.exists())
        assertTrue("Lock file must be preserved", lockFile.exists())
        assertTrue("In-flight .tmp file must be preserved", writingTmp.exists())

        val afterScan = manager.scan()
        assertEquals(0L, afterScan.totalBytes)
    }

    @Test
    fun cleanPreservesModifiedApkAndProtectedStorePackage() {
        val ctx = testContext()
        var protectedPkgs = setOf("com.example.busy")
        val manager = CacheManager(ctx, protectedStorePackages = { protectedPkgs })

        val repoApkDir = File(ctx.filesDir, "apks/42").apply { mkdirs() }
        val repoApk = File(repoApkDir, "app.apk").apply { writeBytes(ByteArray(100)) }
        val busyDir = File(ctx.filesDir, "apks/store/com.example.busy").apply { mkdirs() }
        val busyApk = File(busyDir, "base.apk").apply { writeBytes(ByteArray(200)) }
        val idleDir = File(ctx.filesDir, "apks/store/com.example.idle").apply { mkdirs() }
        val idleApk = File(idleDir, "base.apk").apply { writeBytes(ByteArray(300)) }

        val scan = manager.scan()
        assertEquals(400L, scan.apkBytes)

        // Simulate repo APK being replaced with a newer download before clean().
        repoApk.writeBytes(ByteArray(150))
        repoApk.setLastModified(repoApk.lastModified() + 5_000L)

        val freed = scan.clean()
        assertEquals(300L, freed)
        assertTrue("Modified APK must not be deleted", repoApk.exists())
        assertTrue("Protected store APK must not be deleted", busyApk.exists())
        assertFalse("Unprotected unchanged APK should be deleted", idleApk.exists())
    }

    @Test
    fun cleanProtectsActiveManualPackageAndSweepsIdleManualApk() {
        val ctx = testContext()
        val manager = CacheManager(ctx, protectedStorePackages = { setOf("com.example.manual.busy") })

        val busyManual = File(ctx.filesDir, "apks/manual/com.example.manual.busy").apply { mkdirs() }
        val busyApk = File(busyManual, "active.apk").apply { writeBytes(ByteArray(180)) }
        val idleManual = File(ctx.filesDir, "apks/manual/com.example.manual.idle").apply { mkdirs() }
        val idleApk = File(idleManual, "stale.apk").apply { writeBytes(ByteArray(240)) }

        val scan = manager.scan()
        assertEquals(240L, scan.apkBytes)

        val freed = scan.clean()
        assertEquals(240L, freed)
        assertTrue("Protected manual APK must not be deleted", busyApk.exists())
        assertFalse("Idle manual APK should be deleted", idleApk.exists())
    }

    @Test
    fun cleanProtectsActiveRepoSelfUpdateAndDelegatesLiveImageCache() {
        val ctx = testContext()
        var liveImageCleared = false
        val manager = CacheManager(
            context = ctx,
            protectedRepoIds = { setOf(7L) },
            isSelfUpdateBusy = { true },
            clearLiveImageCache = {
                liveImageCleared = true
                512L
            },
        )

        val busyRepo = File(ctx.filesDir, "apks/7").apply { mkdirs() }
        val busyRepoApk = File(busyRepo, "active.apk").apply { writeBytes(ByteArray(100)) }
        val idleRepo = File(ctx.filesDir, "apks/8").apply { mkdirs() }
        val idleRepoApk = File(idleRepo, "idle.apk").apply { writeBytes(ByteArray(200)) }
        val selfUpdateDir = File(ctx.filesDir, "updates").apply { mkdirs() }
        val selfUpdateApk = File(selfUpdateDir, "self.apk").apply { writeBytes(ByteArray(300)) }
        val imgDir = File(ctx.cacheDir, "image_cache").apply { mkdirs() }
        val journal = File(imgDir, "journal").apply { writeBytes(ByteArray(128)) }

        val scan = manager.scan()
        assertEquals(200L, scan.apkBytes)
        val freed = scan.clean()

        assertEquals(200L + 512L, freed)
        assertTrue("Live image cache callback must be invoked", liveImageCleared)
        assertTrue("Live Coil journal must not be deleted raw from disk", journal.exists())
        assertTrue("Protected repo APK must not be deleted", busyRepoApk.exists())
        assertTrue("Protected self-update APK must not be deleted", selfUpdateApk.exists())
        assertFalse("Idle repo APK should be deleted", idleRepoApk.exists())
    }
}
