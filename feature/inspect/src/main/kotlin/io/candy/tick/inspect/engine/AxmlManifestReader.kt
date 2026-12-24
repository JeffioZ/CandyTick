package io.candy.tick.inspect.engine

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

/**
 * Lightweight manifest signals extracted directly from binary `AndroidManifest.xml` (AXML),
 * covering fields not exposed by Android's `PackageManager` API (such as `<receiver>`
 * `<intent-filter><action>` declarations and raw `<application>` boolean attributes).
 */
data class ManifestSignals(
    val receiverActions: Set<String> = emptySet(),
    val applicationBoolAttrs: Map<String, Boolean> = emptyMap(),
)

/**
 * Zero-dependency pure-Kotlin Android Binary XML (AXML) reader.
 */
object AxmlManifestReader {

    private const val MAX_MANIFEST_BYTES = 8 * 1024 * 1024
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE = 0x0103

    private const val ATTR_ID_NAME = 0x01010003

    private const val FLAG_UTF8 = 0x0100
    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12

    fun readFromApk(apkFile: File): ManifestSignals {
        if (!apkFile.isFile || !apkFile.canRead()) return ManifestSignals()
        return runCatching {
            ZipFile(apkFile).use { zip -> readFromZip(zip) }
        }.getOrDefault(ManifestSignals())
    }

    fun readFromZip(zip: ZipFile): ManifestSignals {
        val entry = zip.getEntry("AndroidManifest.xml") ?: return ManifestSignals()
        if (entry.isDirectory || entry.size > MAX_MANIFEST_BYTES) return ManifestSignals()
        val bytes = runCatching {
            zip.getInputStream(entry).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_MANIFEST_BYTES) return@use null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return ManifestSignals()
        return parse(bytes)
    }

    internal fun parse(bytes: ByteArray): ManifestSignals {
        if (bytes.size < 8) return ManifestSignals()
        val fileType = readU16Le(bytes, 0)
        val fileHeaderSize = readU16Le(bytes, 2)
        val fileSize = readIntLe(bytes, 4)
        if (fileType != RES_XML_TYPE || fileHeaderSize < 8 || fileHeaderSize > bytes.size) {
            return ManifestSignals()
        }
        val limit = if (fileSize in fileHeaderSize..bytes.size) fileSize else bytes.size

        var strings: List<String> = emptyList()
        var resourceIds = IntArray(0)
        val receiverActions = LinkedHashSet<String>()
        val appBoolAttrs = LinkedHashMap<String, Boolean>()
        val elementStack = ArrayList<String>(8)

        var pos = fileHeaderSize
        while (pos + 8 <= limit) {
            val chunkType = readU16Le(bytes, pos)
            val headerSize = readU16Le(bytes, pos + 2)
            val chunkSize = readIntLe(bytes, pos + 4)
            if (chunkSize < 8 || headerSize < 8 || headerSize > chunkSize || pos + chunkSize > limit) {
                break
            }

            when (chunkType) {
                RES_STRING_POOL_TYPE -> {
                    strings = parseStringPool(bytes, pos, headerSize, chunkSize)
                }

                RES_XML_RESOURCE_MAP_TYPE -> {
                    val count = (chunkSize - headerSize) / 4
                    if (count > 0 && count <= 100_000) {
                        val ids = IntArray(count)
                        val base = pos + headerSize
                        for (i in 0 until count) {
                            ids[i] = readIntLe(bytes, base + i * 4)
                        }
                        resourceIds = ids
                    }
                }

                RES_XML_START_ELEMENT_TYPE -> {
                    if (pos + headerSize + 20 <= pos + chunkSize) {
                        val extOff = pos + headerSize
                        val nameIdx = readIntLe(bytes, extOff + 4)
                        val attrStart = readU16Le(bytes, extOff + 8)
                        val attrSize = readU16Le(bytes, extOff + 10)
                        val attrCount = readU16Le(bytes, extOff + 12)
                        val tagName = strings.getOrNull(nameIdx).orEmpty()
                        val parentTag = elementStack.lastOrNull()
                        val inReceiverIntentFilter = tagName == "action" &&
                            elementStack.size >= 2 &&
                            elementStack[elementStack.size - 1] == "intent-filter" &&
                            elementStack[elementStack.size - 2] == "receiver"
                        val isApplicationTag = tagName == "application" &&
                            (parentTag == null || parentTag == "manifest")

                        if ((inReceiverIntentFilter || isApplicationTag) && attrSize >= 20 && attrCount > 0) {
                            val attrsBase = extOff + attrStart
                            for (i in 0 until attrCount) {
                                val aOff = attrsBase + i * attrSize
                                if (aOff + 20 > pos + chunkSize) break
                                val nsIdx = readIntLe(bytes, aOff)
                                val aNameIdx = readIntLe(bytes, aOff + 4)
                                val rawValIdx = readIntLe(bytes, aOff + 8)
                                val valType = bytes[aOff + 15].toInt() and 0xFF
                                val valData = readIntLe(bytes, aOff + 16)

                                val ns = strings.getOrNull(nsIdx)
                                val attrResId = if (aNameIdx in resourceIds.indices) resourceIds[aNameIdx] else 0
                                val rawName = strings.getOrNull(aNameIdx).orEmpty()
                                val aName = rawName.ifEmpty {
                                    if (attrResId == ATTR_ID_NAME) "name" else ""
                                }
                                if (aName.isEmpty()) continue
                                val isAndroidNs = ns == ANDROID_NS || (ns == null && attrResId == ATTR_ID_NAME)
                                if (!isAndroidNs) continue

                                if (inReceiverIntentFilter && (aName == "name" || attrResId == ATTR_ID_NAME)) {
                                    val action = strings.getOrNull(rawValIdx)
                                        ?: if (valType == TYPE_STRING) strings.getOrNull(valData) else null
                                    if (!action.isNullOrBlank()) {
                                        receiverActions += action
                                    }
                                } else if (isApplicationTag) {
                                    when (valType) {
                                        TYPE_INT_BOOLEAN, TYPE_INT_DEC, TYPE_INT_HEX -> {
                                            appBoolAttrs["android:$aName"] = valData != 0
                                        }
                                        TYPE_STRING -> {
                                            val str = strings.getOrNull(rawValIdx) ?: strings.getOrNull(valData)
                                            if (str.equals("true", ignoreCase = true)) {
                                                appBoolAttrs["android:$aName"] = true
                                            } else if (str.equals("false", ignoreCase = true)) {
                                                appBoolAttrs["android:$aName"] = false
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        elementStack.add(tagName)
                    }
                }

                RES_XML_END_ELEMENT_TYPE -> {
                    if (elementStack.isNotEmpty()) {
                        elementStack.removeAt(elementStack.size - 1)
                    }
                }
            }

            pos += chunkSize
        }

        return ManifestSignals(
            receiverActions = receiverActions,
            applicationBoolAttrs = appBoolAttrs,
        )
    }

    private fun parseStringPool(
        bytes: ByteArray,
        chunkStart: Int,
        headerSize: Int,
        chunkSize: Int,
    ): List<String> {
        if (headerSize < 28) return emptyList()
        val stringCount = readIntLe(bytes, chunkStart + 8)
        val flags = readIntLe(bytes, chunkStart + 16)
        val stringsStart = readIntLe(bytes, chunkStart + 20)
        if (stringCount <= 0 || stringCount > 500_000) return emptyList()

        val offsetsBase = chunkStart + headerSize
        val dataBase = chunkStart + stringsStart
        val chunkEnd = chunkStart + chunkSize
        if (offsetsBase + stringCount.toLong() * 4L > chunkEnd || dataBase > chunkEnd) {
            return emptyList()
        }

        val isUtf8 = (flags and FLAG_UTF8) != 0
        val out = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val relOff = readIntLe(bytes, offsetsBase + i * 4)
            val strOff = dataBase + relOff
            if (relOff < 0 || strOff >= chunkEnd) {
                out.add("")
                continue
            }
            out.add(if (isUtf8) readUtf8String(bytes, strOff, chunkEnd) else readUtf16String(bytes, strOff, chunkEnd))
        }
        return out
    }

    private fun readUtf8String(bytes: ByteArray, offset: Int, limit: Int): String {
        var pos = offset
        if (pos >= limit) return ""
        // Skip UTF-16 char length (1 or 2 bytes)
        val firstCharLen = bytes[pos++].toInt() and 0xFF
        if ((firstCharLen and 0x80) != 0) {
            if (pos >= limit) return ""
            pos++
        }
        if (pos >= limit) return ""
        // Read UTF-8 byte length (1 or 2 bytes)
        var byteLen = bytes[pos++].toInt() and 0xFF
        if ((byteLen and 0x80) != 0) {
            if (pos >= limit) return ""
            byteLen = ((byteLen and 0x7F) shl 8) or (bytes[pos++].toInt() and 0xFF)
        }
        if (byteLen <= 0 || pos + byteLen > limit) return ""
        return String(bytes, pos, byteLen, Charsets.UTF_8)
    }

    private fun readUtf16String(bytes: ByteArray, offset: Int, limit: Int): String {
        var pos = offset
        if (pos + 2 > limit) return ""
        var charLen = readU16Le(bytes, pos)
        pos += 2
        if ((charLen and 0x8000) != 0) {
            if (pos + 2 > limit) return ""
            charLen = ((charLen and 0x7FFF) shl 16) or readU16Le(bytes, pos)
            pos += 2
        }
        val byteLen = charLen * 2
        if (charLen <= 0 || pos + byteLen > limit) return ""
        return String(bytes, pos, byteLen, Charsets.UTF_16LE)
    }

    private fun readU16Le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readIntLe(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
}
