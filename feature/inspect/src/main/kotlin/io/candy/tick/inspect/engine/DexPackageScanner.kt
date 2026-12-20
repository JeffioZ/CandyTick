package io.candy.tick.inspect.engine

import java.io.File
import java.util.zip.ZipFile

/**
 * Zero-dependency pure-Kotlin DEX package scanner.
 *
 * Parses the standard Dalvik Executable (`classes*.dex`) header, `string_ids`, `type_ids`, and
 * `class_defs` tables directly from APK zip entries to extract deduplicated third-party package
 * prefixes for matching against `LibChecker-Rules` (`RuleType.DEX`).
 */
object DexPackageScanner {

    private const val MIN_DEX_HEADER_SIZE = 112
    private const val MAX_DEX_ENTRY_BYTES = 24 * 1024 * 1024 // 24 MiB safety cap per DEX
    private const val MAX_DEX_FILES_PER_APP = 16

    private const val STRING_IDS_SIZE_OFF = 56
    private const val STRING_IDS_OFF = 60
    private const val TYPE_IDS_SIZE_OFF = 64
    private const val TYPE_IDS_OFF = 68
    private const val CLASS_DEFS_SIZE_OFF = 96
    private const val CLASS_DEFS_OFF = 100
    private const val CLASS_DEF_ITEM_SIZE = 32

    private val THREE_SEG_ROOTS = setOf(
        "com", "org", "io", "net", "cn", "me", "dev", "edu", "gov",
        "tv", "im", "co", "app", "top", "de", "fr", "jp", "ru", "uk", "in", "cc", "xyz",
    )

    private val FOUR_SEG_PREFIXES = setOf(
        "com.google.android",
        "com.android",
        "com.huawei.hms",
        "com.tencent.mars",
        "com.bytedance.sdk",
    )

    private val TWO_SEG_ROOTS = setOf(
        "androidx", "kotlinx", "kotlin", "android", "java", "javax", "dalvik", "sun",
    )

    /**
     * Scans `classes*.dex` entries across the given APK paths and returns sorted, deduplicated
     * normalized package prefixes (excluding [ownPackageName] and obfuscated single-letter roots).
     */
    fun scanApkPaths(
        apkPaths: List<String>,
        ownPackageName: String,
    ): List<String> {
        val packages = LinkedHashSet<String>(256)
        var scannedDexCount = 0
        val ownPrefix = ownPackageName.trim().lowercase()

        for (path in apkPaths) {
            if (scannedDexCount >= MAX_DEX_FILES_PER_APP) break
            val file = File(path)
            if (!file.isFile) continue
            io.candy.tick.util.runQuietly {
                ZipFile(file).use { zip ->
                    val dexEntries = zip.entries().asSequence()
                        .filter { !it.isDirectory && isTopLevelDex(it.name) }
                        .sortedBy { dexOrder(it.name) }
                        .toList()
                    for (entry in dexEntries) {
                        if (scannedDexCount >= MAX_DEX_FILES_PER_APP) break
                        if (entry.size <= MIN_DEX_HEADER_SIZE || entry.size > MAX_DEX_ENTRY_BYTES) continue
                        scannedDexCount++
                        val bytes = runCatching {
                            zip.getInputStream(entry).use { input ->
                                val out = java.io.ByteArrayOutputStream()
                                val buf = ByteArray(16 * 1024)
                                var total = 0L
                                while (true) {
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    total += read
                                    if (total > MAX_DEX_ENTRY_BYTES) return@use null
                                    out.write(buf, 0, read)
                                }
                                out.toByteArray()
                            }
                        }.getOrNull() ?: continue
                        extractPackagesFromDexBytes(bytes, ownPrefix, packages)
                    }
                }
            }
        }
        return packages.sorted()
    }

    /**
     * Parses a single DEX binary buffer and adds normalized package names into [out].
     * Exposed internally for deterministic JVM unit tests.
     */
    internal fun extractPackagesFromDexBytes(
        bytes: ByteArray,
        ownPackageLower: String,
        out: MutableSet<String>,
    ) {
        if (bytes.size < MIN_DEX_HEADER_SIZE) return
        // Validate DEX magic "dex\n"
        if (bytes[0] != 0x64.toByte() ||
            bytes[1] != 0x65.toByte() ||
            bytes[2] != 0x78.toByte() ||
            bytes[3] != 0x0A.toByte()
        ) {
            return
        }

        val stringIdsSize = readIntLe(bytes, STRING_IDS_SIZE_OFF)
        val stringIdsOff = readIntLe(bytes, STRING_IDS_OFF)
        val typeIdsSize = readIntLe(bytes, TYPE_IDS_SIZE_OFF)
        val typeIdsOff = readIntLe(bytes, TYPE_IDS_OFF)
        val classDefsSize = readIntLe(bytes, CLASS_DEFS_SIZE_OFF)
        val classDefsOff = readIntLe(bytes, CLASS_DEFS_OFF)

        if (stringIdsSize <= 0 || typeIdsSize <= 0 || classDefsSize <= 0) return
        if (stringIdsOff < MIN_DEX_HEADER_SIZE || typeIdsOff < MIN_DEX_HEADER_SIZE || classDefsOff < MIN_DEX_HEADER_SIZE) return
        if (stringIdsOff.toLong() + stringIdsSize.toLong() * 4L > bytes.size) return
        if (typeIdsOff.toLong() + typeIdsSize.toLong() * 4L > bytes.size) return
        if (classDefsOff.toLong() + classDefsSize.toLong() * CLASS_DEF_ITEM_SIZE > bytes.size) return

        for (i in 0 until classDefsSize) {
            val classIdx = readIntLe(bytes, classDefsOff + i * CLASS_DEF_ITEM_SIZE)
            if (classIdx < 0 || classIdx >= typeIdsSize) continue
            val descriptorIdx = readIntLe(bytes, typeIdsOff + classIdx * 4)
            if (descriptorIdx < 0 || descriptorIdx >= stringIdsSize) continue
            val stringDataOff = readIntLe(bytes, stringIdsOff + descriptorIdx * 4)
            if (stringDataOff < MIN_DEX_HEADER_SIZE || stringDataOff >= bytes.size) continue

            val rawPkg = readPackageFromDescriptor(bytes, stringDataOff) ?: continue
            val normalized = normalizePackagePrefix(rawPkg, ownPackageLower) ?: continue
            out += normalized
        }
    }

    /**
     * Reads a DEX MUTF-8 descriptor at [stringDataOff] (skipping ULEB128 length prefix) and extracts
     * its dot-separated package name if it is a packaged class (`Lfoo/bar/Baz;`).
     */
    private fun readPackageFromDescriptor(bytes: ByteArray, stringDataOff: Int): String? {
        var pos = stringDataOff
        // Skip ULEB128 utf16_size (1..5 bytes)
        var shift = 0
        while (pos < bytes.size && shift < 35) {
            val b = bytes[pos++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
            shift += 7
        }
        if (pos >= bytes.size || bytes[pos] != 'L'.code.toByte()) return null
        val start = pos + 1
        var end = start
        var lastSlash = -1
        while (end < bytes.size) {
            val b = bytes[end].toInt() and 0xFF
            if (b == 0 || b == ';'.code) break
            if (b == '/'.code) lastSlash = end
            end++
        }
        if (lastSlash <= start) return null
        val len = lastSlash - start
        val chars = CharArray(len)
        for (j in 0 until len) {
            val ch = (bytes[start + j].toInt() and 0xFF).toChar()
            chars[j] = if (ch == '/') '.' else ch
        }
        return String(chars)
    }

    internal fun normalizePackagePrefix(rawPkg: String, ownPackageLower: String): String? {
        if (rawPkg.isEmpty()) return null
        val lower = rawPkg.lowercase()
        if (ownPackageLower.isNotEmpty() &&
            (lower == ownPackageLower || lower.startsWith("$ownPackageLower."))
        ) {
            return null
        }
        val parts = rawPkg.split('.')
        val first = parts[0]
        // Skip obfuscated single-letter root packages (e.g. a, a.b)
        if (first.length <= 1) return null

        val firstLower = first.lowercase()
        // Skip JDK / Android framework internal noise
        if (firstLower == "java" || firstLower == "javax" || firstLower == "sun" || firstLower == "dalvik") {
            return null
        }

        val targetSegments = when {
            parts.size >= 4 && "${parts[0]}.${parts[1]}.${parts[2]}".lowercase() in FOUR_SEG_PREFIXES -> 4
            firstLower in THREE_SEG_ROOTS -> minOf(parts.size, 3)
            firstLower in TWO_SEG_ROOTS -> minOf(parts.size, 2)
            else -> 1
        }
        val candidate = parts.take(targetSegments).joinToString(".")
        // Filter out obfuscated 2nd/3rd segments that are single letters on 2-segment names like "com.a"
        if (targetSegments == 2 && parts[1].length <= 1 && firstLower in THREE_SEG_ROOTS) return null
        return candidate
    }

    private fun readIntLe(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun isTopLevelDex(name: String): Boolean {
        if ('/' in name || !name.startsWith("classes") || !name.endsWith(".dex")) return false
        val mid = name.removePrefix("classes").removeSuffix(".dex")
        return mid.isEmpty() || mid.all { it.isDigit() }
    }

    private fun dexOrder(name: String): Int =
        name.removePrefix("classes").removeSuffix(".dex").toIntOrNull() ?: 1
}
