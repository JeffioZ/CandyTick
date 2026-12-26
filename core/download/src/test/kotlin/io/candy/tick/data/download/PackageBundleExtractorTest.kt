package io.candy.tick.data.download

import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackageBundleExtractorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `extract rejects zip slip path traversal entries`() {
        val bundle = tempFolder.newFile("traversal.apks")
        ZipOutputStream(bundle.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.apk"))
            zos.write(byteArrayOf(1, 2, 3, 4))
            zos.closeEntry()
        }
        val outDir = tempFolder.newFolder("out_traversal")
        assertNull(PackageBundleExtractor.extract(bundle, outDir, listOf("arm64-v8a")))
        assertEquals(0, outDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `extract rejects zip bomb exceeding compression ratio guard`() {
        val bundle = tempFolder.newFile("bomb.apks")
        // 12 MiB of zeros compresses to ~12 KiB (>1000x ratio, well above 100x limit & 10 MiB threshold)
        val zeros = ByteArray(64 * 1024)
        ZipOutputStream(bundle.outputStream()).use { zos ->
            zos.setLevel(Deflater.BEST_COMPRESSION)
            zos.putNextEntry(ZipEntry("base.apk"))
            repeat(192) { zos.write(zeros) } // 12 MiB
            zos.closeEntry()
        }
        val outDir = tempFolder.newFolder("out_bomb")
        assertNull(PackageBundleExtractor.extract(bundle, outDir, listOf("arm64-v8a")))
        assertEquals(0, outDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `extract orders exact base apk first and distinguishes x86 from x86_64`() {
        val bundle = tempFolder.newFile("splits.apks")
        ZipOutputStream(bundle.outputStream()).use { zos ->
            listOf(
                "splits/base-en.apk",
                "splits/config.x86.apk",
                "splits/config.x86_64.apk",
                "splits/config.arm64_v8a.apk",
                "splits/base.apk",
            ).forEach { name ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(name.toByteArray())
                zos.closeEntry()
            }
        }
        val outDir = tempFolder.newFolder("out_splits")
        val selected = PackageBundleExtractor.extract(bundle, outDir, listOf("x86_64", "x86"))
        assertNotNull(selected)
        val names = selected!!.map { it.name.substringAfter('_') }
        assertEquals("base.apk", names.first())
        assertTrue(names.contains("base-en.apk"))
        assertTrue(names.contains("config.x86_64.apk"))
        assertTrue(!names.contains("config.x86.apk"))
        assertTrue(!names.contains("config.arm64_v8a.apk"))
    }

    @Test
    fun `extract cleans up partial files when cancelled`() {
        val bundle = tempFolder.newFile("cancel.apks")
        ZipOutputStream(bundle.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("base.apk"))
            zos.write(ByteArray(1024) { 7 })
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("config.arm64_v8a.apk"))
            zos.write(ByteArray(1024) { 9 })
            zos.closeEntry()
        }
        val outDir = tempFolder.newFolder("out_cancel")
        var checks = 0
        val result = PackageBundleExtractor.extract(
            bundleFile = bundle,
            outputDir = outDir,
            supportedAbis = listOf("arm64-v8a"),
            isCancelled = { ++checks >= 3 },
        )
        assertNull(result)
        assertEquals(0, outDir.listFiles()?.size ?: 0)
    }
}
