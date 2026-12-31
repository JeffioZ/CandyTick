package io.candy.tick.inspect.engine

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * `feature:inspect` 共用底层二进制读数与有界流读取工具，取代 AXML / DEX / ELF / Snapshot 中的重复实现。
 */
internal object BinaryIo {

    fun readU16Le(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or ((buf[offset + 1].toInt() and 0xFF) shl 8)

    fun readIntLe(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)

    fun readU32Le(buf: ByteArray, offset: Int): Long =
        (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24)

    fun readInt64Le(buf: ByteArray, offset: Int): Long =
        readU32Le(buf, offset) or (readU32Le(buf, offset + 4) shl 32)

    /**
     * 读取有界输入流到字节数组。已知精确大小时直接一次分配目标 `ByteArray`（避免 `ByteArrayOutputStream.toByteArray()` 二次拷贝）。
     */
    fun readBytesBounded(
        input: InputStream,
        expectedSize: Long,
        maxBytes: Int,
        minBytes: Int = 0,
        isCancelled: () -> Boolean = { false },
    ): ByteArray? {
        if (expectedSize > maxBytes.toLong()) return null
        if (expectedSize in minBytes.toLong()..maxBytes.toLong() && expectedSize > 0L) {
            val size = expectedSize.toInt()
            val out = ByteArray(size)
            var off = 0
            while (off < size) {
                if (isCancelled() || Thread.currentThread().isInterrupted) return null
                val n = input.read(out, off, size - off)
                if (n <= 0) break
                off += n
            }
            if (off < minBytes) return null
            // Check whether stream had extra trailing bytes beyond declared size
            if (off == size) {
                val extra = input.read()
                if (extra < 0) return out
                if (size >= maxBytes) return null
                // Rare mismatch with declared entry.size: fall back to dynamic buffer
                val cap = minOf(size.toLong() + 16_384L, maxBytes.toLong()).toInt()
                val dyn = ByteArrayOutputStream(cap)
                dyn.write(out)
                dyn.write(extra)
                return readRemainingInto(input, dyn, size + 1, maxBytes, isCancelled)
            }
            return out.copyOf(off)
        }
        val cap = if (expectedSize in 1L..maxBytes.toLong()) expectedSize.toInt() else 16 * 1024
        val dyn = ByteArrayOutputStream(cap)
        val result = readRemainingInto(input, dyn, 0, maxBytes, isCancelled) ?: return null
        return if (result.size < minBytes) null else result
    }

    private fun readRemainingInto(
        input: InputStream,
        out: ByteArrayOutputStream,
        initialTotal: Int,
        maxBytes: Int,
        isCancelled: () -> Boolean,
    ): ByteArray? {
        val buf = ByteArray(16 * 1024)
        var total = initialTotal
        while (true) {
            if (isCancelled() || Thread.currentThread().isInterrupted) return null
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
