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
