package io.candy.tick.util

import java.security.MessageDigest

/**
 * 零 Formatter 开销的高性能十六进制编解码与摘要工具，取代全库分散的 `"%02x".format(it)`。
 */
object HexEncoding {

    private val HEX_LOWER = "0123456789abcdef".toCharArray()
    private val HEX_UPPER = "0123456789ABCDEF".toCharArray()

    fun encodeLower(bytes: ByteArray, length: Int = bytes.size): String {
        val count = length.coerceIn(0, bytes.size)
        val out = CharArray(count * 2)
        for (i in 0 until count) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX_LOWER[v ushr 4]
            out[i * 2 + 1] = HEX_LOWER[v and 0x0F]
        }
        return String(out)
    }

    fun encodeUpper(bytes: ByteArray, length: Int = bytes.size): String {
        val count = length.coerceIn(0, bytes.size)
        val out = CharArray(count * 2)
        for (i in 0 until count) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX_UPPER[v ushr 4]
            out[i * 2 + 1] = HEX_UPPER[v and 0x0F]
        }
        return String(out)
    }

    fun encodeColonUpper(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = CharArray(bytes.size * 3 - 1)
        var pos = 0
        for (i in bytes.indices) {
            if (i > 0) out[pos++] = ':'
            val v = bytes[i].toInt() and 0xFF
            out[pos++] = HEX_UPPER[v ushr 4]
            out[pos++] = HEX_UPPER[v and 0x0F]
        }
        return String(out)
    }

    fun digestHex(algorithm: String, data: ByteArray, maxBytes: Int = Int.MAX_VALUE, uppercase: Boolean = false): String {
        val digest = MessageDigest.getInstance(algorithm).digest(data)
        val len = minOf(digest.size, maxBytes)
        return if (uppercase) encodeUpper(digest, len) else encodeLower(digest, len)
    }

    fun sha256Hex(text: String, maxBytes: Int = 32): String =
        digestHex("SHA-256", text.toByteArray(Charsets.UTF_8), maxBytes = maxBytes)

    fun md5Hex(text: String): String =
        digestHex("MD5", text.toByteArray(Charsets.UTF_8))

    fun md5Hex(bytes: ByteArray): String =
        digestHex("MD5", bytes)

    fun sha256Hex(bytes: ByteArray): String =
        digestHex("SHA-256", bytes)
}
