package io.candy.tick.inspect.engine

import io.candy.tick.inspect.rules.ChartDexClassQuery
import io.candy.tick.inspect.rules.ChartMethodReference
import java.io.File
import java.util.zip.ZipFile

data class DexScanResult(
    val packages: List<String>,
    val matchedQueries: Set<ChartDexClassQuery>,
)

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
    private const val MAX_DEX_FILES_PER_APP = 64
    private const val MAX_MUTF8_STRING_BYTES = 64 * 1024

    private const val STRING_IDS_SIZE_OFF = 56
    private const val STRING_IDS_OFF = 60
    private const val TYPE_IDS_SIZE_OFF = 64
    private const val TYPE_IDS_OFF = 68
    private const val PROTO_IDS_SIZE_OFF = 72
    private const val PROTO_IDS_OFF = 76
    private const val METHOD_IDS_SIZE_OFF = 88
    private const val METHOD_IDS_OFF = 92
    private const val CLASS_DEFS_SIZE_OFF = 96
    private const val CLASS_DEFS_OFF = 100
    private const val PROTO_ID_ITEM_SIZE = 12
    private const val METHOD_ID_ITEM_SIZE = 8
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
    ): List<String> = scanApkPathsWithQueries(apkPaths, ownPackageName, emptySet()).packages

    /**
     * Scans `classes*.dex` entries in a single pass, returning both normalized third-party package
     * prefixes (for the DEX tab) and matched declarative [ChartDexClassQuery] entries.
     */
    fun scanApkPathsWithQueries(
        apkPaths: List<String>,
        ownPackageName: String,
        queries: Set<ChartDexClassQuery>,
        isCancelled: () -> Boolean = { false },
    ): DexScanResult {
        val packages = LinkedHashSet<String>(256)
        val matchedQueries = LinkedHashSet<ChartDexClassQuery>()
        val remainingQueries = LinkedHashSet(queries)
        var scannedDexCount = 0
        val ownPrefix = ownPackageName.trim().lowercase()

        for (path in apkPaths) {
            if (scannedDexCount >= MAX_DEX_FILES_PER_APP || isCancelled() || Thread.currentThread().isInterrupted) break
            val file = File(path)
            if (!file.isFile) continue
            io.candy.tick.util.runQuietly {
                ZipFile(file).use { zip ->
                    val dexEntries = zip.entries().asSequence()
                        .filter { !it.isDirectory && isTopLevelDex(it.name) }
                        .sortedBy { dexOrder(it.name) }
                        .toList()
                    for (entry in dexEntries) {
                        if (scannedDexCount >= MAX_DEX_FILES_PER_APP || isCancelled() || Thread.currentThread().isInterrupted) break
                        if ((entry.size in 0L..MIN_DEX_HEADER_SIZE.toLong()) || entry.size > MAX_DEX_ENTRY_BYTES) continue
                        scannedDexCount++
                        val initialCap = if (entry.size > MIN_DEX_HEADER_SIZE && entry.size <= MAX_DEX_ENTRY_BYTES) {
                            entry.size.toInt()
                        } else {
                            64 * 1024
                        }
                        val bytes = runCatching {
                            zip.getInputStream(entry).use { input ->
                                val out = java.io.ByteArrayOutputStream(initialCap)
                                val buf = ByteArray(16 * 1024)
                                var total = 0L
                                while (true) {
                                    if (isCancelled() || Thread.currentThread().isInterrupted) return@use null
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    total += read
                                    if (total > MAX_DEX_ENTRY_BYTES) return@use null
                                    out.write(buf, 0, read)
                                }
                                if (total < MIN_DEX_HEADER_SIZE) null else out.toByteArray()
                            }
                        }.getOrNull() ?: continue
                        extractPackagesFromDexBytes(bytes, ownPrefix, packages)
                        if (remainingQueries.isNotEmpty()) {
                            val hits = matchQueriesInDexBytes(bytes, remainingQueries)
                            if (hits.isNotEmpty()) {
                                matchedQueries += hits
                                remainingQueries -= hits
                            }
                        }
                    }
                }
            }
        }
        return DexScanResult(
            packages = packages.sorted(),
            matchedQueries = matchedQueries,
        )
    }

    /**
     * Evaluates declarative [ChartDexClassQuery] entries against a single DEX binary buffer.
     * Supports class descriptor matching (`name`), `stringConstants`, and `methodReferences`.
     */
    internal fun matchQueriesInDexBytes(
        bytes: ByteArray,
        queries: Collection<ChartDexClassQuery>,
    ): Set<ChartDexClassQuery> {
        if (queries.isEmpty() || bytes.size < MIN_DEX_HEADER_SIZE) return emptySet()
        if (bytes[0] != 0x64.toByte() ||
            bytes[1] != 0x65.toByte() ||
            bytes[2] != 0x78.toByte() ||
            bytes[3] != 0x0A.toByte()
        ) {
            return emptySet()
        }

        val stringIdsSize = readIntLe(bytes, STRING_IDS_SIZE_OFF)
        val stringIdsOff = readIntLe(bytes, STRING_IDS_OFF)
        val typeIdsSize = readIntLe(bytes, TYPE_IDS_SIZE_OFF)
        val typeIdsOff = readIntLe(bytes, TYPE_IDS_OFF)
        val protoIdsSize = readIntLe(bytes, PROTO_IDS_SIZE_OFF)
        val protoIdsOff = readIntLe(bytes, PROTO_IDS_OFF)
        val methodIdsSize = readIntLe(bytes, METHOD_IDS_SIZE_OFF)
        val methodIdsOff = readIntLe(bytes, METHOD_IDS_OFF)
        val classDefsSize = readIntLe(bytes, CLASS_DEFS_SIZE_OFF)
        val classDefsOff = readIntLe(bytes, CLASS_DEFS_OFF)

        if (stringIdsSize <= 0 || typeIdsSize <= 0) return emptySet()
        if (stringIdsOff < MIN_DEX_HEADER_SIZE || typeIdsOff < MIN_DEX_HEADER_SIZE) return emptySet()
        if (stringIdsOff.toLong() + stringIdsSize.toLong() * 4L > bytes.size) return emptySet()
        if (typeIdsOff.toLong() + typeIdsSize.toLong() * 4L > bytes.size) return emptySet()

        val stringCache = HashMap<Int, String>()
        var cachedChars = 0L
        fun readStringById(idx: Int): String? {
            if (idx < 0 || idx >= stringIdsSize) return null
            stringCache[idx]?.let { return it.takeIf { s -> s.isNotEmpty() } }
            val off = readIntLe(bytes, stringIdsOff + idx * 4)
            val decoded = if (off < MIN_DEX_HEADER_SIZE || off >= bytes.size) "" else readMutf8String(bytes, off)
            if (cachedChars + decoded.length <= 8_000_000L) {
                stringCache[idx] = decoded
                cachedChars += decoded.length
            }
            return decoded.takeIf { it.isNotEmpty() }
        }

        fun readTypeById(typeIdx: Int): String? {
            if (typeIdx < 0 || typeIdx >= typeIdsSize) return null
            val descIdx = readIntLe(bytes, typeIdsOff + typeIdx * 4)
            return readStringById(descIdx)
        }

        // 1. Collect all needed string constants across queries so we scan string_ids at most once
        val neededStrings = LinkedHashSet<String>()
        for (q in queries) neededStrings += q.stringConstants
        val foundStrings = if (neededStrings.isNotEmpty()) {
            findExactStringsInPool(bytes, stringIdsOff, stringIdsSize, neededStrings)
        } else {
            emptySet()
        }

        // 2. Collect all class-name queries and check against class_defs at most once
        val queriesNeedingClassName = queries.filter { it.name != null }
        val matchedClassNameQueries = LinkedHashSet<ChartDexClassQuery>()
        if (queriesNeedingClassName.isNotEmpty() &&
            classDefsSize > 0 &&
            classDefsOff >= MIN_DEX_HEADER_SIZE &&
            classDefsOff.toLong() + classDefsSize.toLong() * CLASS_DEF_ITEM_SIZE <= bytes.size
        ) {
            val pending = LinkedHashSet(queriesNeedingClassName)
            for (i in 0 until classDefsSize) {
                if (pending.isEmpty()) break
                val classIdx = readIntLe(bytes, classDefsOff + i * CLASS_DEF_ITEM_SIZE)
                val desc = readTypeById(classIdx) ?: continue
                val it = pending.iterator()
                while (it.hasNext()) {
                    val q = it.next()
                    val m = q.name ?: continue
                    val ok = when (m.operator) {
                        "equal" -> desc == m.value
                        "starts_with" -> desc.startsWith(m.value)
                        else -> false
                    }
                    if (ok) {
                        matchedClassNameQueries += q
                        it.remove()
                    }
                }
            }
        }

        // 3. Only scan method_ids for queries that already passed name & stringConstants checks
        val queriesNeedingMethods = queries.filter { q ->
            q.methodReferences.isNotEmpty() &&
                (q.name == null || q in matchedClassNameQueries) &&
                (q.stringConstants.isEmpty() || q.stringConstants.any { it in foundStrings })
        }
        val matchedMethodRefs = LinkedHashSet<ChartMethodReference>()
        if (queriesNeedingMethods.isNotEmpty() &&
            methodIdsSize > 0 &&
            methodIdsOff >= MIN_DEX_HEADER_SIZE &&
            methodIdsOff.toLong() + methodIdsSize.toLong() * METHOD_ID_ITEM_SIZE <= bytes.size
        ) {
            val neededMethods = LinkedHashSet<ChartMethodReference>()
            for (q in queriesNeedingMethods) neededMethods += q.methodReferences
            val neededMethodNames = neededMethods.map { it.name }.toSet()
            val neededDefiningClasses = neededMethods.map { it.definingClass }.toSet()
            val pending = LinkedHashSet(neededMethods)

            for (i in 0 until methodIdsSize) {
                if (pending.isEmpty()) break
                val base = methodIdsOff + i * METHOD_ID_ITEM_SIZE
                val nameIdx = readIntLe(bytes, base + 4)
                val methodName = readStringById(nameIdx) ?: continue
                if (methodName !in neededMethodNames) continue

                val classIdx = readU16Le(bytes, base)
                val definingClass = readTypeById(classIdx) ?: continue
                if (definingClass !in neededDefiningClasses) continue

                val protoIdx = readU16Le(bytes, base + 2)
                var cachedParams: List<String>? = null
                val it = pending.iterator()
                while (it.hasNext()) {
                    val target = it.next()
                    if (target.name != methodName || target.definingClass != definingClass) continue
                    val expectedParams = target.parameterTypes
                    val paramsMatch = if (expectedParams == null) {
                        true
                    } else {
                        val actualParams = cachedParams ?: readProtoParameters(
                            bytes = bytes,
                            protoIdx = protoIdx,
                            protoIdsSize = protoIdsSize,
                            protoIdsOff = protoIdsOff,
                            readTypeById = ::readTypeById,
                        ).also { cachedParams = it }
                        actualParams == expectedParams
                    }
                    if (paramsMatch) {
                        matchedMethodRefs += target
                        it.remove()
                    }
                }
            }
        }

        val result = LinkedHashSet<ChartDexClassQuery>()
        for (q in queries) {
            val nameOk = q.name == null || q in matchedClassNameQueries
            val stringsOk = q.stringConstants.isEmpty() || q.stringConstants.any { it in foundStrings }
            val methodsOk = q.methodReferences.isEmpty() || q.methodReferences.any { it in matchedMethodRefs }
            if (nameOk && stringsOk && methodsOk) {
                result += q
            }
        }
        return result
    }

    private fun findExactStringsInPool(
        bytes: ByteArray,
        stringIdsOff: Int,
        stringIdsSize: Int,
        targets: Set<String>,
    ): Set<String> {
        val targetBytes = targets.associateWith { it.toByteArray(Charsets.UTF_8) }
        val minUtf16Len = targets.minOf { it.length }
        val maxUtf16Len = targets.maxOf { it.length }
        val remaining = LinkedHashMap(targetBytes)
        val found = LinkedHashSet<String>()

        for (i in 0 until stringIdsSize) {
            if (remaining.isEmpty()) break
            val off = readIntLe(bytes, stringIdsOff + i * 4)
            if (off < MIN_DEX_HEADER_SIZE || off >= bytes.size) continue
            var pos = off
            var utf16Len = 0
            var shift = 0
            while (pos < bytes.size && shift < 35) {
                val b = bytes[pos++].toInt() and 0xFF
                utf16Len = utf16Len or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
            }
            if (utf16Len < minUtf16Len || utf16Len > maxUtf16Len) continue
            val it = remaining.entries.iterator()
            while (it.hasNext()) {
                val (str, expected) = it.next()
                if (pos + expected.size < bytes.size &&
                    bytes[pos + expected.size] == 0.toByte() &&
                    bytesRegionEquals(bytes, pos, expected)
                ) {
                    found += str
                    it.remove()
                }
            }
        }
        return found
    }

    private fun bytesRegionEquals(bytes: ByteArray, offset: Int, expected: ByteArray): Boolean {
        for (i in expected.indices) {
            if (bytes[offset + i] != expected[i]) return false
        }
        return true
    }

    private fun readProtoParameters(
        bytes: ByteArray,
        protoIdx: Int,
        protoIdsSize: Int,
        protoIdsOff: Int,
        readTypeById: (Int) -> String?,
    ): List<String> {
        if (protoIdx < 0 || protoIdx >= protoIdsSize) return emptyList()
        if (protoIdsOff < MIN_DEX_HEADER_SIZE || protoIdsOff.toLong() + protoIdsSize.toLong() * PROTO_ID_ITEM_SIZE > bytes.size) {
            return emptyList()
        }
        val paramsOff = readIntLe(bytes, protoIdsOff + protoIdx * PROTO_ID_ITEM_SIZE + 8)
        if (paramsOff == 0) return emptyList()
        if (paramsOff < MIN_DEX_HEADER_SIZE || paramsOff.toLong() + 4L > bytes.size.toLong()) return emptyList()
        val count = readIntLe(bytes, paramsOff)
        if (count <= 0 || count > 255 || paramsOff.toLong() + 4L + count.toLong() * 2L > bytes.size.toLong()) return emptyList()
        val list = ArrayList<String>(count)
        for (i in 0 until count) {
            val typeIdx = readU16Le(bytes, paramsOff + 4 + i * 2)
            list.add(readTypeById(typeIdx).orEmpty())
        }
        return list
    }

    private fun readMutf8String(bytes: ByteArray, stringDataOff: Int): String {
        var pos = stringDataOff
        var shift = 0
        while (pos < bytes.size && shift < 35) {
            val b = bytes[pos++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
            shift += 7
        }
        val start = pos
        val maxEnd = minOf(bytes.size, start + MAX_MUTF8_STRING_BYTES)
        while (pos < maxEnd && bytes[pos] != 0.toByte()) {
            pos++
        }
        if (pos <= start) return ""
        if (pos == maxEnd && pos < bytes.size && bytes[pos] != 0.toByte()) return ""
        return String(bytes, start, pos - start, Charsets.UTF_8)
    }

    private fun readU16Le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)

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
        val maxEnd = minOf(bytes.size, start + 4096)
        var lastSlash = -1
        while (end < maxEnd) {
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
