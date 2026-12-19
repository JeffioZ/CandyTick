package io.candy.tick.inspect

import io.candy.tick.inspect.engine.ElfAnalyzer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElfAnalyzerTest {

    @Test
    fun `rejects non-ELF bytes`() {
        val info = ElfAnalyzer.parseElfBytes(ByteArray(128))
        assertFalse(info.isElf)
        assertFalse(info.is16KbAligned)
        assertEquals("Not ELF", info.elfClassLabel)
    }

    @Test
    fun `detects ELF64 16KB aligned PT_LOAD`() {
        val elf = buildMinimalElf64(pAlign = 16_384L)
        val info = ElfAnalyzer.parseElfBytes(elf)
        assertTrue(info.isElf)
        assertTrue(info.is64Bit)
        assertEquals(16_384L, info.minPageSize)
        assertTrue(info.is16KbAligned)
        assertEquals("ELF64", info.elfClassLabel)
        assertEquals("16 KB", info.pageSizeLabel)
    }

    @Test
    fun `detects ELF64 4KB unaligned PT_LOAD`() {
        val elf = buildMinimalElf64(pAlign = 4_096L)
        val info = ElfAnalyzer.parseElfBytes(elf)
        assertTrue(info.isElf)
        assertTrue(info.is64Bit)
        assertEquals(4_096L, info.minPageSize)
        assertFalse(info.is16KbAligned)
        assertEquals("4 KB", info.pageSizeLabel)
    }

    @Test
    fun `fails 16KB check when ELF is 16KB aligned but ZIP offset is 4KB aligned`() {
        val elf = buildMinimalElf64(pAlign = 16_384L)
        val unaligned = ElfAnalyzer.parseElfBytes(elf, zipAlignment = 4_096L)
        assertTrue(unaligned.isElf16KbAligned)
        assertFalse(unaligned.isZip16KbAligned)
        assertFalse(unaligned.is16KbAligned)
        assertEquals("4 KB", unaligned.zipAlignmentLabel)

        val aligned = ElfAnalyzer.parseElfBytes(elf, zipAlignment = 16_384L)
        assertTrue(aligned.isElf16KbAligned)
        assertTrue(aligned.isZip16KbAligned)
        assertTrue(aligned.is16KbAligned)
        assertEquals("16 KB", aligned.zipAlignmentLabel)
    }

    @Test
    fun `reads exact uncompressed entry data offsets from ZIP archive`() {
        val tmp = java.io.File.createTempFile("elf-offset-test", ".apk")
        try {
            val payload = buildMinimalElf64(pAlign = 16_384L)
            java.util.zip.ZipOutputStream(tmp.outputStream()).use { zos ->
                val entry = java.util.zip.ZipEntry("lib/arm64-v8a/libtest.so").apply {
                    method = java.util.zip.ZipEntry.STORED
                    size = payload.size.toLong()
                    compressedSize = payload.size.toLong()
                    crc = java.util.zip.CRC32().apply { update(payload) }.value
                    // Pad local header extra field so data offset lands on exact 16 KiB boundary
                    val fixedHeaderEnd = 30 + name.toByteArray(Charsets.UTF_8).size
                    val padLen = (16_384 - (fixedHeaderEnd % 16_384)) % 16_384
                    extra = ByteArray(padLen)
                }
                zos.putNextEntry(entry)
                zos.write(payload)
                zos.closeEntry()
            }
            val offsets = ElfAnalyzer.readZipDataOffsets(tmp, setOf("lib/arm64-v8a/libtest.so"))
            val offset = offsets.getValue("lib/arm64-v8a/libtest.so")
            assertEquals(16_384L, offset)
            assertEquals(16_384L, ElfAnalyzer.alignmentFromDataOffset(offset))
            assertEquals(4_096L, ElfAnalyzer.alignmentFromDataOffset(20_480L))
            assertEquals(-1L, ElfAnalyzer.alignmentFromDataOffset(0L))
        } finally {
            tmp.delete()
        }
    }

    private fun buildMinimalElf64(pAlign: Long): ByteArray {
        val bytes = ByteArray(128)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        // Magic
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2 // ELFCLASS64
        bytes[5] = 1 // ELFDATA2LSB
        buf.putShort(16, 3) // ET_DYN
        buf.putShort(18, 183) // EM_AARCH64
        buf.putLong(32, 64L) // e_phoff = 64
        buf.putShort(54, 56) // e_phentsize = 56
        buf.putShort(56, 1) // e_phnum = 1
        // Program header at offset 64
        buf.putInt(64, 1) // PT_LOAD
        buf.putLong(64 + 48, pAlign)
        return bytes
    }
}
