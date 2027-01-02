package io.candy.tick.core.data

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataCoreRegressionTest {

    @Serializable
    private data class Prefs(val value: Int = 0)

    @Test
    fun `TwoTierDiskCache round-trips, heals corrupt disk files, and prunes to bounds`() = runBlocking {
        val root = Files.createTempDirectory("two_tier_cache_test").toFile()
        try {
            val cache = TwoTierDiskCache<String>(
                cacheDir = root,
                dirName = "items",
                fileExtension = "txt",
                maxMemoryEntries = 2,
                maxDiskEntries = 3,
                maxDiskBytes = 1024L,
                pruneEveryWrites = 1,
                decode = { input ->
                    val s = input.readBytes().toString(Charsets.UTF_8)
                    if (s.startsWith("OK:")) s.removePrefix("OK:") else null
                },
                encode = { v, out -> out.write("OK:$v".toByteArray(Charsets.UTF_8)) },
            )
            val k1 = cache.hashKey("k1")
            cache.putByHash(k1, "hello")
            assertEquals("hello", cache.peekByHash(k1))

            cache.clearMemory()
            assertNull(cache.peekByHash(k1))
            assertEquals("hello", cache.getByHash(k1))

            // Corrupt disk entry should self-heal (delete & return null)
            val kCorrupt = cache.hashKey("corrupt")
            val corruptFile = File(File(root, "items"), "$kCorrupt.txt")
            corruptFile.writeText("BROKEN")
            assertNull(cache.getByHash(kCorrupt))
            assertTrue(!corruptFile.exists())

            // Exceed maxDiskEntries -> prunes down to 3
            for (i in 2..6) {
                cache.putByHash(cache.hashKey("k$i"), "val$i")
            }
            val remaining = File(root, "items").listFiles { f -> f.name.endsWith(".txt") }.orEmpty()
            assertTrue("Expected <= 3 files after prune, got ${remaining.size}", remaining.size <= 3)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `AtomicJsonStore recovers after transient load failure when update succeeds`() = runBlocking {
        val root = Files.createTempDirectory("atomic_recover_test").toFile()
        val target = File(root, "prefs.json")
        try {
            target.writeText("""{"value":1}""")
            org.junit.Assume.assumeTrue(
                "Filesystem does not support revoking owner read permission",
                target.setReadable(false),
            )
            val store = AtomicJsonStore(target, Prefs.serializer(), ::Prefs)
            assertEquals(AtomicJsonStore.SaveStatus.FAILED, store.saveStatus.value)

            // Restore read permission so subsequent updates can persist cleanly
            assertTrue(target.setReadable(true))
            val ok = store.update { it.copy(value = 99) }
            assertTrue(ok)
            assertEquals(AtomicJsonStore.SaveStatus.SAVED, store.saveStatus.value)
            assertEquals(99, store.current.value)

            val reloaded = AtomicJsonStore(target, Prefs.serializer(), ::Prefs)
            assertEquals(99, reloaded.current.value)
        } finally {
            target.setReadable(true)
            root.deleteRecursively()
        }
    }

    @Test
    fun `AtomicFiles archiveCorrupt moves file to custom archiveDir and bounds archive count`() {
        val root = Files.createTempDirectory("atomic_archive_test").toFile()
        val archiveDir = File(root, "no_backup")
        try {
            repeat(5) { idx ->
                val f = File(root, "state.json")
                f.writeText("corrupt-$idx")
                AtomicFiles.archiveCorrupt(f, keepCount = 3, archiveDir = archiveDir)
                assertTrue(!f.exists())
            }
            val archives = archiveDir.listFiles { f -> f.name.endsWith(".corrupt") }.orEmpty()
            assertNotNull(archives)
            assertEquals(3, archives.size)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `TwoTierDiskCache does not delete valid disk file on IOException during decode`() = runBlocking {
        val root = Files.createTempDirectory("two_tier_io_test").toFile()
        try {
            var failIo = false
            val cache = TwoTierDiskCache<String>(
                cacheDir = root,
                dirName = "items",
                fileExtension = "txt",
                maxMemoryEntries = 4,
                maxDiskEntries = 8,
                maxDiskBytes = 4096L,
                decode = { input ->
                    if (failIo) throw java.io.IOException("transient io error")
                    input.readBytes().toString(Charsets.UTF_8)
                },
                encode = { v, out -> out.write(v.toByteArray(Charsets.UTF_8)) },
            )
            val key = cache.hashKey("k-io")
            cache.putByHash(key, "persisted-value")
            cache.clearMemory()

            failIo = true
            assertNull(cache.getByHash(key))
            // Disk file must remain intact after transient IOException
            failIo = false
            assertEquals("persisted-value", cache.getByHash(key))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `AtomicFiles archiveCorrupt propagates IOException when archive target cannot be created`() {
        val root = Files.createTempDirectory("atomic_archive_fail_test").toFile()
        try {
            val f = File(root, "state.json").apply { writeText("corrupt") }
            val blockingFile = File(root, "not_a_dir").apply { writeText("blocker") }
            var threw = false
            try {
                AtomicFiles.archiveCorrupt(f, keepCount = 3, archiveDir = blockingFile)
            } catch (_: java.io.IOException) {
                threw = true
            }
            assertTrue("Expected IOException to propagate when archiveDir is not a directory", threw)
            assertTrue("Source file must still exist after failed move", f.isFile)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `TwoTierDiskCache serializes concurrent put and evict on same key without resurrecting stale value`() = runBlocking {
        val root = Files.createTempDirectory("two_tier_race_test").toFile()
        try {
            val cache = TwoTierDiskCache<String>(
                cacheDir = root,
                dirName = "items",
                fileExtension = "txt",
                maxMemoryEntries = 8,
                maxDiskEntries = 16,
                maxDiskBytes = 4096L,
                decode = { input -> input.readBytes().toString(Charsets.UTF_8) },
                encode = { v, out ->
                    if (v == "v1-slow") Thread.sleep(60L)
                    out.write(v.toByteArray(Charsets.UTF_8))
                },
            )
            val key = cache.hashKey("race-key")

            val firstWrite = async { cache.putByHash(key, "v1-slow") }
            delay(10L)
            val secondWrite = async { cache.putByHash(key, "v2-fast") }
            firstWrite.await()
            secondWrite.await()
            cache.clearMemory()
            assertEquals("v2-fast", cache.getByHash(key))

            val slowPut = async { cache.putByHash(key, "v1-slow") }
            delay(10L)
            val evict = async { cache.evictByHash(key) }
            slowPut.await()
            evict.await()
            cache.clearMemory()
            assertNull("Evicted key must not be resurrected on disk", cache.getByHash(key))
        } finally {
            root.deleteRecursively()
        }
    }
}
