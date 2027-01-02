package io.candy.tick.inspect.engine

import io.candy.tick.inspect.rules.ChartDexClassQuery
import io.candy.tick.inspect.rules.ChartMethodReference
import java.io.File
import java.util.BitSet
import java.util.zip.ZipFile

data class DexScanResult(
    val packages: List<String>,
    val matchedQueries: Set<ChartDexClassQuery>,
)

/**
 * Zero-dependency pure-Kotlin DEX package scanner.
 *
 * Uses DEX sorted-table invariants (`string_ids`, `type_ids`, `method_ids`) for O(Q log N) binary search
 * query matching, adjacent-package raw byte-slice deduplication during `class_defs` scanning,
 * and direct pre-sized decompression without double-copying.
 */
object DexPackageScanner {

    private const val MIN_DEX_HEADER_SIZE = 112
    private const val MAX_DEX_ENTRY_BYTES = 24 * 1024 * 1024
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

    private val FOUR_SEG_PREFIXES_3 = setOf(
        "com.google.android",
        "com.huawei.hms",
        "com.tencent.mars",
        "com.bytedance.sdk",
    )

    private val FOUR_SEG_PREFIXES_2 = setOf(
        "com.android",
    )

    private val TWO_SEG_ROOTS = setOf(
        "androidx", "kotlinx", "kotlin", "android",
    )

    private val SKIPPED_ROOTS = setOf(
        "java", "javax", "sun", "dalvik",
    )

    internal data class DexHeader(
        val stringIdsSize: Int,
        val stringIdsOff: Int,
        val typeIdsSize: Int,
        val typeIdsOff: Int,
        val protoIdsSize: Int,
        val protoIdsOff: Int,
        val methodIdsSize: Int,
        val methodIdsOff: Int,
        val classDefsSize: Int,
        val classDefsOff: Int,
    ) {
        fun hasValidClassDefs(totalBytes: Int): Boolean =
            classDefsSize > 0 &&
                classDefsOff >= MIN_DEX_HEADER_SIZE &&
                classDefsOff.toLong() + classDefsSize.toLong() * CLASS_DEF_ITEM_SIZE <= totalBytes

        fun hasValidMethodIds(totalBytes: Int): Boolean =
            methodIdsSize > 0 &&
                methodIdsOff >= MIN_DEX_HEADER_SIZE &&
                methodIdsOff.toLong() + methodIdsSize.toLong() * METHOD_ID_ITEM_SIZE <= totalBytes
    }

    internal fun parseHeader(bytes: ByteArray): DexHeader? {
        if (bytes.size < MIN_DEX_HEADER_SIZE) return null
        if (bytes[0] != 0x64.toByte() ||
            bytes[1] != 0x65.toByte() ||
            bytes[2] != 0x78.toByte() ||
            bytes[3] != 0x0A.toByte()
        ) {
            return null
        }
        val stringIdsSize = BinaryIo.readIntLe(bytes, STRING_IDS_SIZE_OFF)
        val stringIdsOff = BinaryIo.readIntLe(bytes, STRING_IDS_OFF)
        val typeIdsSize = BinaryIo.readIntLe(bytes, TYPE_IDS_SIZE_OFF)
        val typeIdsOff = BinaryIo.readIntLe(bytes, TYPE_IDS_OFF)
        if (stringIdsSize <= 0 || typeIdsSize <= 0) return null
        if (stringIdsOff < MIN_DEX_HEADER_SIZE || typeIdsOff < MIN_DEX_HEADER_SIZE) return null
        if (stringIdsOff.toLong() + stringIdsSize.toLong() * 4L > bytes.size) return null
        if (typeIdsOff.toLong() + typeIdsSize.toLong() * 4L > bytes.size) return null
        return DexHeader(
            stringIdsSize = stringIdsSize,
            stringIdsOff = stringIdsOff,
            typeIdsSize = typeIdsSize,
            typeIdsOff = typeIdsOff,
            protoIdsSize = BinaryIo.readIntLe(bytes, PROTO_IDS_SIZE_OFF),
            protoIdsOff = BinaryIo.readIntLe(bytes, PROTO_IDS_OFF),
            methodIdsSize = BinaryIo.readIntLe(bytes, METHOD_IDS_SIZE_OFF),
            methodIdsOff = BinaryIo.readIntLe(bytes, METHOD_IDS_OFF),
            classDefsSize = BinaryIo.readIntLe(bytes, CLASS_DEFS_SIZE_OFF),
            classDefsOff = BinaryIo.readIntLe(bytes, CLASS_DEFS_OFF),
        )
    }

    fun scanApkPaths(
        apkPaths: List<String>,
        ownPackageName: String,
    ): List<String> = scanApkPathsWithQueries(apkPaths, ownPackageName, emptySet()).packages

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
                        val bytes = runCatching {
                            zip.getInputStream(entry).use { input ->
                                BinaryIo.readBytesBounded(
                                    input = input,
                                    expectedSize = entry.size,
                                    maxBytes = MAX_DEX_ENTRY_BYTES,
                                    minBytes = MIN_DEX_HEADER_SIZE,
                                    isCancelled = isCancelled,
                                )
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
     * Evaluates declarative [ChartDexClassQuery] entries against a single DEX binary buffer
     * using O(Q log N) binary search on sorted DEX tables (`string_ids`, `type_ids`, `method_ids`),
     * with automatic fallback for non-standard unsorted synthetic DEX tables.
     */
    internal fun matchQueriesInDexBytes(
        bytes: ByteArray,
        queries: Collection<ChartDexClassQuery>,
    ): Set<ChartDexClassQuery> {
        if (queries.isEmpty()) return emptySet()
        val hdr = parseHeader(bytes) ?: return emptySet()

        val stringCache = HashMap<Int, String>(32)
        var cachedChars = 0L
        fun readStringById(idx: Int): String? {
            if (idx < 0 || idx >= hdr.stringIdsSize) return null
            stringCache[idx]?.let { return it.takeIf { s -> s.isNotEmpty() } }
            val off = BinaryIo.readIntLe(bytes, hdr.stringIdsOff + idx * 4)
            val decoded = if (off < MIN_DEX_HEADER_SIZE || off >= bytes.size) "" else readMutf8String(bytes, off)
            if (cachedChars + decoded.length <= 8_000_000L) {
                stringCache[idx] = decoded
                cachedChars += decoded.length
            }
            return decoded.takeIf { it.isNotEmpty() }
        }

        fun readTypeById(typeIdx: Int): String? {
            if (typeIdx < 0 || typeIdx >= hdr.typeIdsSize) return null
            val descIdx = BinaryIo.readIntLe(bytes, hdr.typeIdsOff + typeIdx * 4)
            return readStringById(descIdx)
        }

        val stringsSorted = isStringPoolSorted(bytes, hdr.stringIdsOff, hdr.stringIdsSize)
        val typesSorted = stringsSorted && isTypePoolSorted(bytes, hdr.typeIdsOff, hdr.typeIdsSize)

        // 1. String constants lookup: O(Q log S) via binary search on sorted string_ids
        val neededStrings = LinkedHashSet<String>()
        for (q in queries) neededStrings += q.stringConstants
        val foundStrings = if (neededStrings.isNotEmpty()) {
            findExactStringsInPool(bytes, hdr.stringIdsOff, hdr.stringIdsSize, neededStrings, stringsSorted)
        } else {
            emptySet()
        }

        // 2. Class-name matching via sorted type_ids -> defined class BitSet (zero string decode!)
        val queriesNeedingClassName = queries.filter { it.name != null }
        val matchedClassNameQueries = LinkedHashSet<ChartDexClassQuery>()
        if (queriesNeedingClassName.isNotEmpty() && hdr.hasValidClassDefs(bytes.size)) {
            if (typesSorted) {
                var definedTypes: BitSet? = null
                fun ensureDefinedTypes(): BitSet {
                    definedTypes?.let { return it }
                    val bs = BitSet(hdr.typeIdsSize)
                    for (i in 0 until hdr.classDefsSize) {
                        val cid = BinaryIo.readIntLe(bytes, hdr.classDefsOff + i * CLASS_DEF_ITEM_SIZE)
                        if (cid in 0 until hdr.typeIdsSize) bs.set(cid)
                    }
                    definedTypes = bs
                    return bs
                }
                for (q in queriesNeedingClassName) {
                    val m = q.name ?: continue
                    val targetBytes = encodeMutf8(m.value)
                    val matched = when (m.operator) {
                        "equal" -> {
                            val typeIdx = binarySearchTypeExact(bytes, hdr, targetBytes)
                            typeIdx >= 0 && ensureDefinedTypes().get(typeIdx)
                        }
                        "starts_with" -> {
                            val startIdx = lowerBoundTypePrefix(bytes, hdr, targetBytes)
                            if (startIdx >= hdr.typeIdsSize) {
                                false
                            } else {
                                val bs = ensureDefinedTypes()
                                var idx = startIdx
                                var hit = false
                                while (idx < hdr.typeIdsSize && typeStartsWithBytes(bytes, hdr, idx, targetBytes)) {
                                    if (bs.get(idx)) {
                                        hit = true
                                        break
                                    }
                                    idx++
                                }
                                hit
                            }
                        }
                        else -> false
                    }
                    if (matched) matchedClassNameQueries += q
                }
            } else {
                // Fallback for non-standard unsorted DEX
                val pending = LinkedHashSet(queriesNeedingClassName)
                for (i in 0 until hdr.classDefsSize) {
                    if (pending.isEmpty()) break
                    val classIdx = BinaryIo.readIntLe(bytes, hdr.classDefsOff + i * CLASS_DEF_ITEM_SIZE)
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
        }

        // 3. Method references: binary search type_ids for definingClass -> binary search method_ids by class_idx
        val queriesNeedingMethods = queries.filter { q ->
            q.methodReferences.isNotEmpty() &&
                (q.name == null || q in matchedClassNameQueries) &&
                (q.stringConstants.isEmpty() || q.stringConstants.any { it in foundStrings })
        }
        val matchedMethodRefs = LinkedHashSet<ChartMethodReference>()
        if (queriesNeedingMethods.isNotEmpty() && hdr.hasValidMethodIds(bytes.size)) {
            val neededMethods = LinkedHashSet<ChartMethodReference>()
            for (q in queriesNeedingMethods) neededMethods += q.methodReferences
            val methodsSorted = typesSorted && isMethodPoolSorted(bytes, hdr.methodIdsOff, hdr.methodIdsSize)
            if (methodsSorted) {
                val byClass = HashMap<String, MutableList<ChartMethodReference>>()
                for (ref in neededMethods) {
                    byClass.getOrPut(ref.definingClass) { ArrayList() }.add(ref)
                }
                for ((definingClass, refs) in byClass) {
                    val classIdx = binarySearchTypeExact(bytes, hdr, encodeMutf8(definingClass))
                    if (classIdx < 0) continue
                    val firstMethod = lowerBoundMethodByClass(bytes, hdr.methodIdsOff, hdr.methodIdsSize, classIdx)
                    if (firstMethod >= hdr.methodIdsSize) continue
                    val pending = LinkedHashSet(refs)
                    var idx = firstMethod
                    while (idx < hdr.methodIdsSize && pending.isNotEmpty()) {
                        val base = hdr.methodIdsOff + idx * METHOD_ID_ITEM_SIZE
                        if (BinaryIo.readU16Le(bytes, base) != classIdx) break
                        val nameIdx = BinaryIo.readIntLe(bytes, base + 4)
                        val methodName = readStringById(nameIdx)
                        if (methodName != null) {
                            val protoIdx = BinaryIo.readU16Le(bytes, base + 2)
                            var cachedParams: List<String>? = null
                            val it = pending.iterator()
                            while (it.hasNext()) {
                                val target = it.next()
                                if (target.name != methodName) continue
                                val expectedParams = target.parameterTypes
                                val paramsMatch = if (expectedParams == null) {
                                    true
                                } else {
                                    val actualParams = cachedParams ?: readProtoParameters(
                                        bytes = bytes,
                                        protoIdx = protoIdx,
                                        protoIdsSize = hdr.protoIdsSize,
                                        protoIdsOff = hdr.protoIdsOff,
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
                        idx++
                    }
                }
            } else {
                // Fallback linear scan for unsorted method_ids
                val neededMethodNames = neededMethods.map { it.name }.toSet()
                val neededDefiningClasses = neededMethods.map { it.definingClass }.toSet()
                val pending = LinkedHashSet(neededMethods)
                for (i in 0 until hdr.methodIdsSize) {
                    if (pending.isEmpty()) break
                    val base = hdr.methodIdsOff + i * METHOD_ID_ITEM_SIZE
                    val nameIdx = BinaryIo.readIntLe(bytes, base + 4)
                    val methodName = readStringById(nameIdx) ?: continue
                    if (methodName !in neededMethodNames) continue
                    val classIdx = BinaryIo.readU16Le(bytes, base)
                    val definingClass = readTypeById(classIdx) ?: continue
                    if (definingClass !in neededDefiningClasses) continue
                    val protoIdx = BinaryIo.readU16Le(bytes, base + 2)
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
                                protoIdsSize = hdr.protoIdsSize,
                                protoIdsOff = hdr.protoIdsOff,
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

    private fun isStringPoolSorted(bytes: ByteArray, stringIdsOff: Int, stringIdsSize: Int): Boolean {
        if (stringIdsSize <= 1) return true
        val samples = intArrayOf(0, stringIdsSize / 4, stringIdsSize / 2, (stringIdsSize * 3) / 4, stringIdsSize - 1)
        var prevStart = -1
        for (idx in samples) {
            val off = BinaryIo.readIntLe(bytes, stringIdsOff + idx * 4)
            if (off < MIN_DEX_HEADER_SIZE || off >= bytes.size) return false
            val dataStart = skipUleb128(bytes, off)
            if (prevStart >= 0 && compareMutf8Entries(bytes, prevStart, dataStart) > 0) return false
            prevStart = dataStart
        }
        return true
    }

    private fun isTypePoolSorted(bytes: ByteArray, typeIdsOff: Int, typeIdsSize: Int): Boolean {
        if (typeIdsSize <= 1) return true
        val samples = intArrayOf(0, typeIdsSize / 3, (typeIdsSize * 2) / 3, typeIdsSize - 1)
        var prevDesc = -1
        for (idx in samples) {
            val desc = BinaryIo.readIntLe(bytes, typeIdsOff + idx * 4)
            if (desc < 0 || (prevDesc >= 0 && desc < prevDesc)) return false
            prevDesc = desc
        }
        return true
    }

    private fun isMethodPoolSorted(bytes: ByteArray, methodIdsOff: Int, methodIdsSize: Int): Boolean {
        if (methodIdsSize <= 1) return true
        val samples = intArrayOf(0, methodIdsSize / 3, (methodIdsSize * 2) / 3, methodIdsSize - 1)
        var prevClass = -1
        for (idx in samples) {
            val cls = BinaryIo.readU16Le(bytes, methodIdsOff + idx * METHOD_ID_ITEM_SIZE)
            if (prevClass >= 0 && cls < prevClass) return false
            prevClass = cls
        }
        return true
    }

    private fun findExactStringsInPool(
        bytes: ByteArray,
        stringIdsOff: Int,
        stringIdsSize: Int,
        targets: Set<String>,
        sorted: Boolean,
    ): Set<String> {
        val found = LinkedHashSet<String>()
        val linearFallback = LinkedHashMap<String, ByteArray>()

        if (sorted) {
            for (target in targets) {
                val encoded = encodeMutf8(target)
                // MUTF-8 unsigned byte order matches DEX UTF-16 sort order for ASCII/BMP without U+0000
                if (isAsciiOnly(encoded)) {
                    if (binarySearchStringExact(bytes, stringIdsOff, stringIdsSize, encoded) >= 0) {
                        found += target
                    }
                } else {
                    linearFallback[target] = encoded
                }
            }
            if (linearFallback.isEmpty()) return found
        } else {
            for (target in targets) {
                linearFallback[target] = encodeMutf8(target)
            }
        }

        val minUtf16Len = linearFallback.keys.minOf { it.length }
        val maxUtf16Len = linearFallback.keys.maxOf { it.length }
        for (i in 0 until stringIdsSize) {
            if (linearFallback.isEmpty()) break
            val off = BinaryIo.readIntLe(bytes, stringIdsOff + i * 4)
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
            val it = linearFallback.entries.iterator()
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

    private fun binarySearchStringExact(
        bytes: ByteArray,
        stringIdsOff: Int,
        stringIdsSize: Int,
        target: ByteArray,
    ): Int {
        var lo = 0
        var hi = stringIdsSize - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val off = BinaryIo.readIntLe(bytes, stringIdsOff + mid * 4)
            if (off < MIN_DEX_HEADER_SIZE || off >= bytes.size) return -1
            val dataStart = skipUleb128(bytes, off)
            val cmp = compareMutf8WithBytes(bytes, dataStart, target)
            when {
                cmp < 0 -> lo = mid + 1
                cmp > 0 -> hi = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    private fun binarySearchTypeExact(bytes: ByteArray, hdr: DexHeader, target: ByteArray): Int {
        var lo = 0
        var hi = hdr.typeIdsSize - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val strIdx = BinaryIo.readIntLe(bytes, hdr.typeIdsOff + mid * 4)
            if (strIdx < 0 || strIdx >= hdr.stringIdsSize) return -1
            val off = BinaryIo.readIntLe(bytes, hdr.stringIdsOff + strIdx * 4)
            if (off < MIN_DEX_HEADER_SIZE || off >= bytes.size) return -1
            val dataStart = skipUleb128(bytes, off)
            val cmp = compareMutf8WithBytes(bytes, dataStart, target)
            when {
                cmp < 0 -> lo = mid + 1
                cmp > 0 -> hi = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    private fun lowerBoundTypePrefix(bytes: ByteArray, hdr: DexHeader, prefix: ByteArray): Int {
        var lo = 0
        var hi = hdr.typeIdsSize
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val strIdx = BinaryIo.readIntLe(bytes, hdr.typeIdsOff + mid * 4)
            if (strIdx < 0 || strIdx >= hdr.stringIdsSize) return hdr.typeIdsSize
            val off = BinaryIo.readIntLe(bytes, hdr.stringIdsOff + strIdx * 4)
            if (off < MIN_DEX_HEADER_SIZE || off >= bytes.size) return hdr.typeIdsSize
            val dataStart = skipUleb128(bytes, off)
            if (compareMutf8WithBytes(bytes, dataStart, prefix) < 0) {
                lo = mid + 1
            } else {
                hi = mid
            }
        }
        return lo
    }

    private fun typeStartsWithBytes(bytes: ByteArray, hdr: DexHeader, typeIdx: Int, prefix: ByteArray): Boolean {
        val strIdx = BinaryIo.readIntLe(bytes, hdr.typeIdsOff + typeIdx * 4)
        if (strIdx < 0 || strIdx >= hdr.stringIdsSize) return false
        val off = BinaryIo.readIntLe(bytes, hdr.stringIdsOff + strIdx * 4)
        if (off < MIN_DEX_HEADER_SIZE || off >= bytes.size) return false
        val dataStart = skipUleb128(bytes, off)
        if (dataStart + prefix.size > bytes.size) return false
        for (i in prefix.indices) {
            val b = bytes[dataStart + i]
            if (b == 0.toByte() || b != prefix[i]) return false
        }
        return true
    }

    private fun lowerBoundMethodByClass(
        bytes: ByteArray,
        methodIdsOff: Int,
        methodIdsSize: Int,
        targetClassIdx: Int,
    ): Int {
        var lo = 0
        var hi = methodIdsSize
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val cls = BinaryIo.readU16Le(bytes, methodIdsOff + mid * METHOD_ID_ITEM_SIZE)
            if (cls < targetClassIdx) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun skipUleb128(bytes: ByteArray, start: Int): Int {
        var pos = start
        var shift = 0
        while (pos < bytes.size && shift < 35) {
            val b = bytes[pos++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return pos
    }

    private fun compareMutf8Entries(bytes: ByteArray, startA: Int, startB: Int): Int {
        var a = startA
        var b = startB
        val limit = bytes.size
        while (a < limit && b < limit) {
            val b0a = bytes[a].toInt() and 0xFF
            val b0b = bytes[b].toInt() and 0xFF
            if (b0a < 0x80 && b0b < 0x80) {
                if (b0a != b0b) return b0a - b0b
                if (b0a == 0) return 0
                a++
                b++
                continue
            }
            val cuA: Int
            when {
                b0a == 0 -> cuA = -1
                b0a < 0x80 -> { cuA = b0a; a++ }
                (b0a and 0xE0) == 0xC0 && a + 1 < limit -> {
                    cuA = ((b0a and 0x1F) shl 6) or (bytes[a + 1].toInt() and 0x3F)
                    a += 2
                }
                (b0a and 0xF0) == 0xE0 && a + 2 < limit -> {
                    cuA = ((b0a and 0x0F) shl 12) or
                        ((bytes[a + 1].toInt() and 0x3F) shl 6) or
                        (bytes[a + 2].toInt() and 0x3F)
                    a += 3
                }
                else -> { cuA = b0a; a++ }
            }
            val cuB: Int
            when {
                b0b == 0 -> cuB = -1
                b0b < 0x80 -> { cuB = b0b; b++ }
                (b0b and 0xE0) == 0xC0 && b + 1 < limit -> {
                    cuB = ((b0b and 0x1F) shl 6) or (bytes[b + 1].toInt() and 0x3F)
                    b += 2
                }
                (b0b and 0xF0) == 0xE0 && b + 2 < limit -> {
                    cuB = ((b0b and 0x0F) shl 12) or
                        ((bytes[b + 1].toInt() and 0x3F) shl 6) or
                        (bytes[b + 2].toInt() and 0x3F)
                    b += 3
                }
                else -> { cuB = b0b; b++ }
            }
            if (cuA != cuB) return cuA - cuB
            if (cuA == -1) return 0
        }
        return 0
    }

    private fun compareMutf8WithBytes(bytes: ByteArray, dataStart: Int, target: ByteArray): Int {
        val len = bytes.size
        val targetLen = target.size
        var idx = dataStart
        var ti = 0
        while (ti < targetLen) {
            if (idx >= len) return -1
            val a = bytes[idx].toInt() and 0xFF
            if (a == 0) return -1
            val b = target[ti].toInt() and 0xFF
            if (a < 0x80 && b < 0x80) {
                if (a != b) return a - b
                idx++
                ti++
                continue
            }
            val cuA: Int
            when {
                a < 0x80 -> { cuA = a; idx++ }
                (a and 0xE0) == 0xC0 && idx + 1 < len -> {
                    cuA = ((a and 0x1F) shl 6) or (bytes[idx + 1].toInt() and 0x3F)
                    idx += 2
                }
                (a and 0xF0) == 0xE0 && idx + 2 < len -> {
                    cuA = ((a and 0x0F) shl 12) or
                        ((bytes[idx + 1].toInt() and 0x3F) shl 6) or
                        (bytes[idx + 2].toInt() and 0x3F)
                    idx += 3
                }
                else -> { cuA = a; idx++ }
            }
            val cuB: Int
            when {
                b < 0x80 -> { cuB = b; ti++ }
                (b and 0xE0) == 0xC0 && ti + 1 < targetLen -> {
                    cuB = ((b and 0x1F) shl 6) or (target[ti + 1].toInt() and 0x3F)
                    ti += 2
                }
                (b and 0xF0) == 0xE0 && ti + 2 < targetLen -> {
                    cuB = ((b and 0x0F) shl 12) or
                        ((target[ti + 1].toInt() and 0x3F) shl 6) or
                        (target[ti + 2].toInt() and 0x3F)
                    ti += 3
                }
                else -> { cuB = b; ti++ }
            }
            if (cuA != cuB) return cuA - cuB
        }
        if (idx >= len || bytes[idx] == 0.toByte()) return 0
        return 1
    }

    private fun isAsciiOnly(bytes: ByteArray): Boolean {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v == 0 || v >= 0x80) return false
        }
        return true
    }

    /** Encodes a Java/Kotlin String into DEX MUTF-8 bytes (handles U+0000 and supplementary surrogate pairs). */
    private fun encodeMutf8(s: String): ByteArray {
        var ascii = true
        for (i in 0 until s.length) {
            val c = s[i].code
            if (c == 0 || c >= 0x80) {
                ascii = false
                break
            }
        }
        if (ascii) return s.toByteArray(Charsets.US_ASCII)
        val out = java.io.ByteArrayOutputStream(s.length + 16)
        for (i in 0 until s.length) {
            val c = s[i].code
            when {
                c in 1..0x7F -> out.write(c)
                c <= 0x07FF -> {
                    out.write(0xC0 or (c ushr 6))
                    out.write(0x80 or (c and 0x3F))
                }
                else -> {
                    out.write(0xE0 or (c ushr 12))
                    out.write(0x80 or ((c ushr 6) and 0x3F))
                    out.write(0x80 or (c and 0x3F))
                }
            }
        }
        return out.toByteArray()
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
        val paramsOff = BinaryIo.readIntLe(bytes, protoIdsOff + protoIdx * PROTO_ID_ITEM_SIZE + 8)
        if (paramsOff == 0) return emptyList()
        if (paramsOff < MIN_DEX_HEADER_SIZE || paramsOff.toLong() + 4L > bytes.size.toLong()) return emptyList()
        val count = BinaryIo.readIntLe(bytes, paramsOff)
        if (count <= 0 || count > 255 || paramsOff.toLong() + 4L + count.toLong() * 2L > bytes.size.toLong()) return emptyList()
        val list = ArrayList<String>(count)
        for (i in 0 until count) {
            val typeIdx = BinaryIo.readU16Le(bytes, paramsOff + 4 + i * 2)
            list.add(readTypeById(typeIdx).orEmpty())
        }
        return list
    }

    private fun readMutf8String(bytes: ByteArray, stringDataOff: Int): String {
        val start = skipUleb128(bytes, stringDataOff)
        var pos = start
        val maxEnd = minOf(bytes.size, start + MAX_MUTF8_STRING_BYTES)
        while (pos < maxEnd && bytes[pos] != 0.toByte()) {
            pos++
        }
        if (pos <= start) return ""
        if (pos == maxEnd && pos < bytes.size && bytes[pos] != 0.toByte()) return ""
        return String(bytes, start, pos - start, Charsets.UTF_8)
    }

    /**
     * Parses a single DEX binary buffer and adds normalized package names into [out].
     * Uses adjacent-package raw byte-slice dedup to skip ~95%+ of string decodes & normalizations.
     */
    internal fun extractPackagesFromDexBytes(
        bytes: ByteArray,
        ownPackageLower: String,
        out: MutableSet<String>,
    ) {
        val hdr = parseHeader(bytes) ?: return
        if (!hdr.hasValidClassDefs(bytes.size)) return

        var prevStart = -1
        var prevLen = -1

        for (i in 0 until hdr.classDefsSize) {
            val classIdx = BinaryIo.readIntLe(bytes, hdr.classDefsOff + i * CLASS_DEF_ITEM_SIZE)
            if (classIdx < 0 || classIdx >= hdr.typeIdsSize) continue
            val descriptorIdx = BinaryIo.readIntLe(bytes, hdr.typeIdsOff + classIdx * 4)
            if (descriptorIdx < 0 || descriptorIdx >= hdr.stringIdsSize) continue
            val stringDataOff = BinaryIo.readIntLe(bytes, hdr.stringIdsOff + descriptorIdx * 4)
            if (stringDataOff < MIN_DEX_HEADER_SIZE || stringDataOff >= bytes.size) continue

            val pos = skipUleb128(bytes, stringDataOff)
            if (pos >= bytes.size || bytes[pos] != 'L'.code.toByte()) continue
            val start = pos + 1
            var end = start
            val maxEnd = minOf(bytes.size, start + 4096)
            var lastSlash = -1
            var nonAscii = false
            while (end < maxEnd) {
                val b = bytes[end].toInt() and 0xFF
                if (b == 0 || b == ';'.code) break
                if (b == '/'.code) lastSlash = end
                else if (b >= 0x80) nonAscii = true
                end++
            }
            if (lastSlash <= start) continue
            val pkgLen = lastSlash - start

            // Fast path: identical raw package slice as previous class_def (~95% hit rate in real DEXs)
            if (pkgLen == prevLen && prevStart >= 0 && sliceEquals(bytes, prevStart, start, pkgLen)) {
                continue
            }
            prevStart = start
            prevLen = pkgLen

            val rawPkg = if (!nonAscii) {
                val chars = CharArray(pkgLen)
                for (j in 0 until pkgLen) {
                    val b = bytes[start + j].toInt() and 0xFF
                    chars[j] = if (b == '/'.code) '.' else b.toChar()
                }
                String(chars)
            } else {
                String(bytes, start, pkgLen, Charsets.UTF_8).replace('/', '.')
            }
            val normalized = normalizePackagePrefix(rawPkg, ownPackageLower) ?: continue
            out += normalized
        }
    }

    private fun sliceEquals(bytes: ByteArray, offA: Int, offB: Int, len: Int): Boolean {
        for (j in 0 until len) {
            if (bytes[offA + j] != bytes[offB + j]) return false
        }
        return true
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
        if (first.length <= 1) return null

        val firstLower = first.lowercase()
        if (firstLower in SKIPPED_ROOTS) return null

        val targetSegments = when {
            parts.size >= 4 && "${parts[0]}.${parts[1]}.${parts[2]}".lowercase() in FOUR_SEG_PREFIXES_3 -> 4
            parts.size >= 3 && "${parts[0]}.${parts[1]}".lowercase() in FOUR_SEG_PREFIXES_2 -> minOf(parts.size, 3)
            firstLower in THREE_SEG_ROOTS -> minOf(parts.size, 3)
            firstLower in TWO_SEG_ROOTS -> minOf(parts.size, 2)
            else -> 1
        }
        val candidate = parts.take(targetSegments).joinToString(".")
        if (targetSegments == 2 && parts[1].length <= 1 && firstLower in THREE_SEG_ROOTS) return null
        return candidate
    }

    internal fun isTopLevelDex(name: String): Boolean {
        if ('/' in name || !name.startsWith("classes") || !name.endsWith(".dex")) return false
        val mid = name.removePrefix("classes").removeSuffix(".dex")
        return mid.isEmpty() || mid.all { it.isDigit() }
    }

    internal fun dexOrder(name: String): Int =
        name.removePrefix("classes").removeSuffix(".dex").toIntOrNull() ?: 1
}
