package io.candy.tick.inspect.engine

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.ElfInfo
import io.candy.tick.inspect.NativeLibItem
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Pure Kotlin ELF32/ELF64 analyzer + APK native library scanner.
 *
 * Performance & correctness improvements:
 * - Reads APK ZIP Central Directory in a single I/O call (vs 20,000+ unbuffered seek syscalls).
 * - Parses `STORED` `.so` files directly via selective `RandomAccessFile` section reads (<50 KB vs 12 MiB).
 * - Enforces ELF spec `p_align > 1L`, respects `Build.SUPPORTED_ABIS` order, and uses `e_machine` fallback.
 */
object ElfAnalyzer {
    private const val ELF_MAGIC_0: Byte = 0x7F
    private const val ELF_MAGIC_1: Byte = 'E'.code.toByte()
    private const val ELF_MAGIC_2: Byte = 'L'.code.toByte()
    private const val ELF_MAGIC_3: Byte = 'F'.code.toByte()

    private const val ELFCLASS32 = 1
    private const val ELFCLASS64 = 2
    private const val ELFDATA2LSB = 1
    private const val ELFDATA2MSB = 2

    private const val EM_386 = 3
    private const val EM_MIPS = 8
    private const val EM_ARM = 40
    private const val EM_X86_64 = 62
    private const val EM_AARCH64 = 183
    private const val EM_RISCV = 243

    private const val PT_LOAD = 1
    private const val SHT_SYMTAB = 2
    private const val SHT_STRTAB = 3
    private const val SHT_DYNAMIC = 6
    private const val SHT_DYNSYM = 11
    private const val DT_NULL = 0L
    private const val DT_NEEDED = 1L

    private const val MAX_ELF_PARSE_BYTES = 12 * 1024 * 1024
    private const val MAX_CD_BUFFER_BYTES = 16 * 1024 * 1024
    private const val MAX_SELECTIVE_SECTION_BYTES = 4 * 1024 * 1024

    private val JNI_ONLOAD_BYTES = "JNI_OnLoad".toByteArray(Charsets.US_ASCII)

    fun parseElfBytes(bytes: ByteArray, zipAlignment: Long = -1L): ElfInfo {
        if (bytes.size < 52) return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        if (bytes[0] != ELF_MAGIC_0 || bytes[1] != ELF_MAGIC_1 ||
            bytes[2] != ELF_MAGIC_2 || bytes[3] != ELF_MAGIC_3
        ) {
            return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        }

        val elfClass = bytes[4].toInt() and 0xFF
        val elfData = bytes[5].toInt() and 0xFF
        val is64 = when (elfClass) {
            ELFCLASS64 -> true
            ELFCLASS32 -> false
            else -> return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        }
        val order = when (elfData) {
            ELFDATA2LSB -> ByteOrder.LITTLE_ENDIAN
            ELFDATA2MSB -> ByteOrder.BIG_ENDIAN
            else -> return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        }
        if (is64 && bytes.size < 64) return ElfInfo(isElf = false, zipAlignment = zipAlignment)

        val buf = ByteBuffer.wrap(bytes).order(order)
        val eType = buf.getShort(16).toInt() and 0xFFFF
        val eMachine = buf.getShort(18).toInt() and 0xFFFF

        val phOff: Long
        val shOff: Long
        val phEntSize: Int
        val phNum: Int
        val shEntSize: Int
        val shNum: Int
        if (is64) {
            phOff = buf.getLong(32)
            shOff = buf.getLong(40)
            phEntSize = buf.getShort(54).toInt() and 0xFFFF
            phNum = buf.getShort(56).toInt() and 0xFFFF
            shEntSize = buf.getShort(58).toInt() and 0xFFFF
            shNum = buf.getShort(60).toInt() and 0xFFFF
        } else {
            phOff = buf.getInt(28).toLong() and 0xFFFFFFFFL
            shOff = buf.getInt(32).toLong() and 0xFFFFFFFFL
            phEntSize = buf.getShort(42).toInt() and 0xFFFF
            phNum = buf.getShort(44).toInt() and 0xFFFF
            shEntSize = buf.getShort(46).toInt() and 0xFFFF
            shNum = buf.getShort(48).toInt() and 0xFFFF
        }

        // 1. Parse Program Headers for PT_LOAD minPageSize (ELF spec: 0 and 1 both mean no alignment constraint)
        var minPageSize = Long.MAX_VALUE
        val minPhEntSize = if (is64) 56 else 32
        if (phOff > 0 && phEntSize >= minPhEntSize && phNum in 1..4096) {
            for (i in 0 until phNum) {
                val entryOff = phOff + i.toLong() * phEntSize
                if (entryOff < 0 || entryOff > bytes.size.toLong() - phEntSize) break
                val off = entryOff.toInt()
                if (buf.getInt(off) == PT_LOAD) {
                    val pAlign = if (is64) {
                        buf.getLong(off + 48)
                    } else {
                        buf.getInt(off + 28).toLong() and 0xFFFFFFFFL
                    }
                    if (pAlign > 1L && pAlign < minPageSize) {
                        minPageSize = pAlign
                    }
                }
            }
        }
        if (minPageSize == Long.MAX_VALUE) minPageSize = -1L

        // 2. Parse Section Headers only when section table fits within buffer (avoids wasted allocations)
        var hasSymtab = false
        var hasSectionHeaders = false
        var dynOff = -1L
        var dynSize = -1L
        var dynLink = -1
        var dynsymLink = -1
        var sectionOffsets: LongArray? = null
        var sectionSizes: LongArray? = null
        var sectionTypes: IntArray? = null

        val minShEntSize = if (is64) 64 else 40
        if (shOff > 0 && shEntSize >= minShEntSize && shNum in 1..4096) {
            val sectionTableBytes = shNum.toLong() * shEntSize
            if (shOff <= bytes.size.toLong() - sectionTableBytes) {
                hasSectionHeaders = true
                val offsets = LongArray(shNum)
                val sizes = LongArray(shNum)
                val types = IntArray(shNum)
                for (i in 0 until shNum) {
                    val off = (shOff + i.toLong() * shEntSize).toInt()
                    val sType = buf.getInt(off + 4)
                    val sOffset = if (is64) buf.getLong(off + 24) else (buf.getInt(off + 16).toLong() and 0xFFFFFFFFL)
                    val sSize = if (is64) buf.getLong(off + 32) else (buf.getInt(off + 20).toLong() and 0xFFFFFFFFL)
                    val sLink = if (is64) buf.getInt(off + 40) else buf.getInt(off + 24)
                    types[i] = sType
                    offsets[i] = sOffset
                    sizes[i] = sSize
                    when (sType) {
                        SHT_SYMTAB -> hasSymtab = true
                        SHT_DYNAMIC -> {
                            dynOff = sOffset
                            dynSize = sSize
                            dynLink = sLink
                        }
                        SHT_DYNSYM -> dynsymLink = sLink
                    }
                }
                sectionOffsets = offsets
                sectionSizes = sizes
                sectionTypes = types
            }
        }

        val neededLibs = mutableListOf<String>()
        if (sectionOffsets != null && sectionSizes != null && sectionTypes != null) {
            if (dynOff >= 0 && dynOff < bytes.size.toLong() && dynSize > 0 &&
                dynLink in sectionOffsets.indices && sectionTypes[dynLink] == SHT_STRTAB
            ) {
                val strOff = sectionOffsets[dynLink]
                val strSize = sectionSizes[dynLink]
                val entryStep = if (is64) 16 else 8
                var cur = dynOff
                val end = dynOff + minOf(dynSize, bytes.size.toLong() - dynOff)
                while (cur <= end - entryStep && neededLibs.size < 128) {
                    val tag = if (is64) buf.getLong(cur.toInt()) else buf.getInt(cur.toInt()).toLong()
                    val value = if (is64) buf.getLong(cur.toInt() + 8) else (buf.getInt(cur.toInt() + 4).toLong() and 0xFFFFFFFFL)
                    if (tag == DT_NULL) break
                    if (tag == DT_NEEDED) {
                        val libStr = readCString(bytes, strOff, strSize, value)
                        if (!libStr.isNullOrBlank()) neededLibs += libStr
                    }
                    cur += entryStep
                }
            }
        }

        val dynStrIdx = if (sectionOffsets != null && sectionTypes != null) {
            when {
                dynsymLink in sectionOffsets.indices && sectionTypes[dynsymLink] == SHT_STRTAB -> dynsymLink
                dynLink in sectionOffsets.indices && sectionTypes[dynLink] == SHT_STRTAB -> dynLink
                else -> -1
            }
        } else -1

        val hasJniOnLoad = if (dynStrIdx >= 0 && sectionOffsets != null && sectionSizes != null) {
            containsAsciiToken(bytes, sectionOffsets[dynStrIdx], sectionSizes[dynStrIdx], JNI_ONLOAD_BYTES)
        } else {
            false
        }

        return ElfInfo(
            isElf = true,
            is64Bit = is64,
            elfType = eType,
            machine = eMachine,
            minPageSize = minPageSize,
            zipAlignment = zipAlignment,
            isStripped = if (hasSectionHeaders) !hasSymtab else null,
            neededLibs = neededLibs,
            hasJniOnLoad = hasJniOnLoad,
        )
    }

    /**
     * Selective ELF parser for `STORED` `.so` entries directly via [RandomAccessFile]:
     * reads only ELF header + Program Headers + Section Headers + `SHT_DYNAMIC` + `.dynstr` (~8-64 KB total),
     * avoiding 12+ MiB full reads AND supporting full metadata on `>12 MiB` `.so` files.
     */
    internal fun parseElfFromRaf(
        raf: RandomAccessFile,
        baseOffset: Long,
        rawEntrySize: Long,
        zipAlignment: Long = -1L,
    ): ElfInfo {
        if (baseOffset < 0L) return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        val available = (raf.length() - baseOffset).coerceAtLeast(0L)
        val entrySize = minOf(rawEntrySize, available)
        if (entrySize < 52L) return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        val hdrSize = minOf(64L, entrySize).toInt()
        val hdr = ByteArray(hdrSize)
        raf.seek(baseOffset)
        raf.readFully(hdr)
        if (hdr[0] != ELF_MAGIC_0 || hdr[1] != ELF_MAGIC_1 || hdr[2] != ELF_MAGIC_2 || hdr[3] != ELF_MAGIC_3) {
            return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        }
        val elfClass = hdr[4].toInt() and 0xFF
        val elfData = hdr[5].toInt() and 0xFF
        val is64 = when (elfClass) {
            ELFCLASS64 -> true
            ELFCLASS32 -> false
            else -> return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        }
        val order = when (elfData) {
            ELFDATA2LSB -> ByteOrder.LITTLE_ENDIAN
            ELFDATA2MSB -> ByteOrder.BIG_ENDIAN
            else -> return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        }
        if (is64 && hdrSize < 64) return ElfInfo(isElf = false, zipAlignment = zipAlignment)
        val hBuf = ByteBuffer.wrap(hdr).order(order)
        val eType = hBuf.getShort(16).toInt() and 0xFFFF
        val eMachine = hBuf.getShort(18).toInt() and 0xFFFF
        val phOff = if (is64) hBuf.getLong(32) else (hBuf.getInt(28).toLong() and 0xFFFFFFFFL)
        val shOff = if (is64) hBuf.getLong(40) else (hBuf.getInt(32).toLong() and 0xFFFFFFFFL)
        val phEntSize = hBuf.getShort(if (is64) 54 else 42).toInt() and 0xFFFF
        val phNum = hBuf.getShort(if (is64) 56 else 44).toInt() and 0xFFFF
        val shEntSize = hBuf.getShort(if (is64) 58 else 46).toInt() and 0xFFFF
        val shNum = hBuf.getShort(if (is64) 60 else 48).toInt() and 0xFFFF

        // 1. Read Program Headers only
        var minPageSize = Long.MAX_VALUE
        val minPhEntSize = if (is64) 56 else 32
        if (phOff > 0 && phEntSize >= minPhEntSize && phNum in 1..4096) {
            val phBytesLen = phNum.toLong() * phEntSize
            if (phOff <= entrySize - phBytesLen && phBytesLen <= MAX_SELECTIVE_SECTION_BYTES) {
                val phBytes = ByteArray(phBytesLen.toInt())
                raf.seek(baseOffset + phOff)
                raf.readFully(phBytes)
                val pBuf = ByteBuffer.wrap(phBytes).order(order)
                for (i in 0 until phNum) {
                    val off = i * phEntSize
                    if (pBuf.getInt(off) == PT_LOAD) {
                        val pAlign = if (is64) pBuf.getLong(off + 48) else (pBuf.getInt(off + 28).toLong() and 0xFFFFFFFFL)
                        if (pAlign > 1L && pAlign < minPageSize) minPageSize = pAlign
                    }
                }
            }
        }
        if (minPageSize == Long.MAX_VALUE) minPageSize = -1L

        // 2. Read Section Headers only
        var hasSymtab = false
        var hasSectionHeaders = false
        var dynOff = -1L
        var dynSize = -1L
        var dynLink = -1
        var dynsymLink = -1
        var sectionOffsets: LongArray? = null
        var sectionSizes: LongArray? = null
        var sectionTypes: IntArray? = null
        val minShEntSize = if (is64) 64 else 40
        if (shOff > 0 && shEntSize >= minShEntSize && shNum in 1..4096) {
            val shBytesLen = shNum.toLong() * shEntSize
            if (shOff <= entrySize - shBytesLen && shBytesLen <= MAX_SELECTIVE_SECTION_BYTES) {
                hasSectionHeaders = true
                val shBytes = ByteArray(shBytesLen.toInt())
                raf.seek(baseOffset + shOff)
                raf.readFully(shBytes)
                val sBuf = ByteBuffer.wrap(shBytes).order(order)
                val offsets = LongArray(shNum)
                val sizes = LongArray(shNum)
                val types = IntArray(shNum)
                for (i in 0 until shNum) {
                    val off = i * shEntSize
                    val sType = sBuf.getInt(off + 4)
                    val sOffset = if (is64) sBuf.getLong(off + 24) else (sBuf.getInt(off + 16).toLong() and 0xFFFFFFFFL)
                    val sSize = if (is64) sBuf.getLong(off + 32) else (sBuf.getInt(off + 20).toLong() and 0xFFFFFFFFL)
                    val sLink = if (is64) sBuf.getInt(off + 40) else sBuf.getInt(off + 24)
                    types[i] = sType
                    offsets[i] = sOffset
                    sizes[i] = sSize
                    when (sType) {
                        SHT_SYMTAB -> hasSymtab = true
                        SHT_DYNAMIC -> {
                            dynOff = sOffset
                            dynSize = sSize
                            dynLink = sLink
                        }
                        SHT_DYNSYM -> dynsymLink = sLink
                    }
                }
                sectionOffsets = offsets
                sectionSizes = sizes
                sectionTypes = types
            }
        }

        // 3. Read only SHT_DYNAMIC & .dynstr sections
        var dynStrBytes: ByteArray? = null
        var dynStrIdxLoaded = -1
        fun loadStrTab(idx: Int): ByteArray? {
            if (idx == dynStrIdxLoaded) return dynStrBytes
            val offsets = sectionOffsets ?: return null
            val sizes = sectionSizes ?: return null
            val types = sectionTypes ?: return null
            if (idx !in offsets.indices || types[idx] != SHT_STRTAB) return null
            val sOff = offsets[idx]
            val sSize = sizes[idx]
            if (sOff < 0 || sSize <= 0 || sOff > entrySize - sSize || sSize > MAX_SELECTIVE_SECTION_BYTES) return null
            val data = ByteArray(sSize.toInt())
            raf.seek(baseOffset + sOff)
            raf.readFully(data)
            dynStrIdxLoaded = idx
            dynStrBytes = data
            return data
        }

        val neededLibs = mutableListOf<String>()
        if (dynOff >= 0 && dynSize > 0 && dynOff <= entrySize - dynSize && dynSize <= MAX_SELECTIVE_SECTION_BYTES) {
            val strTab = loadStrTab(dynLink)
            if (strTab != null) {
                val dynBytes = ByteArray(dynSize.toInt())
                raf.seek(baseOffset + dynOff)
                raf.readFully(dynBytes)
                val dBuf = ByteBuffer.wrap(dynBytes).order(order)
                val entryStep = if (is64) 16 else 8
                var cur = 0
                while (cur <= dynBytes.size - entryStep && neededLibs.size < 128) {
                    val tag = if (is64) dBuf.getLong(cur) else dBuf.getInt(cur).toLong()
                    val value = if (is64) dBuf.getLong(cur + 8) else (dBuf.getInt(cur + 4).toLong() and 0xFFFFFFFFL)
                    if (tag == DT_NULL) break
                    if (tag == DT_NEEDED) {
                        val libStr = readCString(strTab, 0L, strTab.size.toLong(), value)
                        if (!libStr.isNullOrBlank()) neededLibs += libStr
                    }
                    cur += entryStep
                }
            }
        }

        val targetStrIdx = if (sectionOffsets != null && sectionTypes != null) {
            when {
                dynsymLink in sectionOffsets.indices && sectionTypes[dynsymLink] == SHT_STRTAB -> dynsymLink
                dynLink in sectionOffsets.indices && sectionTypes[dynLink] == SHT_STRTAB -> dynLink
                else -> -1
            }
        } else -1
        val hasJniOnLoad = if (targetStrIdx >= 0) {
            val strTab = loadStrTab(targetStrIdx)
            strTab != null && containsAsciiToken(strTab, 0L, strTab.size.toLong(), JNI_ONLOAD_BYTES)
        } else {
            false
        }

        return ElfInfo(
            isElf = true,
            is64Bit = is64,
            elfType = eType,
            machine = eMachine,
            minPageSize = minPageSize,
            zipAlignment = zipAlignment,
            isStripped = if (hasSectionHeaders) !hasSymtab else null,
            neededLibs = neededLibs,
            hasJniOnLoad = hasJniOnLoad,
        )
    }

    fun parseElfStream(input: InputStream, entrySize: Long, zipAlignment: Long = -1L): ElfInfo {
        val head = ByteArray(64 * 1024)
        var headLen = 0
        while (headLen < head.size) {
            val read = input.read(head, headLen, head.size - headLen)
            if (read <= 0) break
            headLen += read
        }
        if (headLen < head.size || entrySize > MAX_ELF_PARSE_BYTES) {
            return parseElfBytes(if (headLen == head.size) head else head.copyOf(headLen), zipAlignment)
        }
        val extra = input.read()
        if (extra < 0) {
            return parseElfBytes(head, zipAlignment)
        }
        val initialCap = if (entrySize in (head.size + 1L)..MAX_ELF_PARSE_BYTES.toLong()) {
            entrySize.toInt()
        } else {
            128 * 1024
        }
        val out = java.io.ByteArrayOutputStream(initialCap)
        out.write(head)
        out.write(extra)
        val buf = ByteArray(16 * 1024)
        var total = headLen + 1
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > MAX_ELF_PARSE_BYTES) {
                // Exceeded 12 MiB full-parse budget: preserve ELF header / 16 KB alignment via 64 KB prefix
                return parseElfBytes(head, zipAlignment)
            }
            out.write(buf, 0, n)
        }
        return parseElfBytes(out.toByteArray(), zipAlignment)
    }

    fun resolvePrimaryAbi(packageInfo: PackageInfo, isExternalApk: Boolean = false): Int {
        val ai = packageInfo.applicationInfo ?: return AbiCode.ERROR
        if (isOverlayPackage(packageInfo)) return AbiCode.OVERLAY
        val sourceDir = ai.sourceDir ?: return AbiCode.ERROR
        val baseFile = File(sourceDir)
        if (!baseFile.isFile) return AbiCode.NO_LIBS

        val abiSet = scanAbiSet(baseFile, ai, isExternalApk)
        return selectPrimaryAbiFromSet(abiSet, ai)
    }

    /** Derives primary ABI from an already-collected set of ABI directory names (zero extra ZipFile opens). */
    internal fun resolvePrimaryAbiFromDirs(
        packageInfo: PackageInfo,
        abiDirNames: Set<String>,
        isExternalApk: Boolean = false,
    ): Int {
        val ai = packageInfo.applicationInfo ?: return AbiCode.ERROR
        if (isOverlayPackage(packageInfo)) return AbiCode.OVERLAY
        val abiSet = mutableSetOf<Int>()
        for (dir in abiDirNames) {
            AbiCode.fromDirName(dir)?.let { abiSet += it }
        }
        if (abiSet.isEmpty() && !isExternalApk) {
            appendFallbackAbis(ai, abiSet)
        }
        if (abiSet.isEmpty()) abiSet += AbiCode.NO_LIBS
        return selectPrimaryAbiFromSet(abiSet, ai)
    }

    private fun selectPrimaryAbiFromSet(abiSet: Set<Int>, ai: ApplicationInfo): Int {
        if (abiSet.isEmpty() || AbiCode.NO_LIBS in abiSet) return AbiCode.NO_LIBS
        val multiArch = (ai.flags and ApplicationInfo.FLAG_MULTIARCH) != 0
        // Respect device Build.SUPPORTED_ABIS preference order first
        val deviceOrder = Build.SUPPORTED_ABIS
        if (deviceOrder != null) {
            for (abiName in deviceOrder) {
                val code = AbiCode.fromDirName(abiName) ?: continue
                if (code in abiSet) {
                    return if (multiArch) code + AbiCode.MULTI_ARCH else code
                }
            }
        }
        val selected = when {
            AbiCode.ARMV8 in abiSet -> AbiCode.ARMV8
            AbiCode.ARMV7 in abiSet -> AbiCode.ARMV7
            AbiCode.ARMV5 in abiSet -> AbiCode.ARMV5
            AbiCode.X86_64 in abiSet -> AbiCode.X86_64
            AbiCode.X86 in abiSet -> AbiCode.X86
            AbiCode.MIPS64 in abiSet -> AbiCode.MIPS64
            AbiCode.MIPS in abiSet -> AbiCode.MIPS
            AbiCode.RISCV64 in abiSet -> AbiCode.RISCV64
            AbiCode.RISCV32 in abiSet -> AbiCode.RISCV32
            else -> AbiCode.NO_LIBS
        }
        return if (multiArch && selected != AbiCode.NO_LIBS) selected + AbiCode.MULTI_ARCH else selected
    }

    fun scanNativeLibs(
        packageInfo: PackageInfo,
        parseElf: Boolean = true,
    ): Map<String, List<NativeLibItem>> {
        val ai = packageInfo.applicationInfo ?: return emptyMap()
        val files = buildList {
            ai.sourceDir?.let { add(File(it)) }
            ai.splitSourceDirs?.forEach { add(File(it)) }
        }.filter { it.isFile && it.canRead() }

        val grouped = linkedMapOf<String, MutableList<NativeLibItem>>()
        for (apkFile in files) {
            runCatching {
                ZipFile(apkFile).use { zip ->
                    scanNativeLibsFromZip(apkFile, zip, parseElf, grouped)
                }
            }.onFailure { /* ignore unreadable split */ }
        }
        return finalizeNativeLibs(packageInfo, ai, grouped, parseElf)
    }

    internal fun scanNativeLibsFromZip(
        apkFile: File,
        zip: ZipFile,
        parseElf: Boolean,
        grouped: MutableMap<String, MutableList<NativeLibItem>>,
    ) {
        val candidateEntries = mutableListOf<Triple<ZipEntry, String, String>>()
        val storedEntryNames = mutableSetOf<String>()
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory || !entry.name.endsWith(".so")) continue
            val dir = classifyNativeDir(entry.name) ?: continue
            val libName = entry.name.substringAfterLast('/')
            candidateEntries += Triple(entry, dir, libName)
            if (parseElf && entry.method == ZipEntry.STORED) {
                storedEntryNames += entry.name
            }
        }
        if (candidateEntries.isEmpty()) return

        val zipOffsets = if (parseElf && storedEntryNames.isNotEmpty()) {
            readZipDataOffsets(apkFile, storedEntryNames)
        } else {
            emptyMap()
        }

        val raf = if (parseElf && zipOffsets.isNotEmpty()) {
            runCatching { RandomAccessFile(apkFile, "r") }.getOrNull()
        } else null

        try {
            for ((entry, dir, libName) in candidateEntries) {
                val dataOffset = if (parseElf && entry.method == ZipEntry.STORED) zipOffsets[entry.name] else null
                val zipAlignment = dataOffset?.let(::alignmentFromDataOffset) ?: -1L
                val elf = if (parseElf) {
                    if (raf != null && dataOffset != null && entry.size > 0L) {
                        runCatching {
                            parseElfFromRaf(raf, dataOffset, entry.size, zipAlignment = zipAlignment)
                        }.getOrElse { ElfInfo(zipAlignment = zipAlignment) }
                    } else {
                        runCatching {
                            zip.getInputStream(entry).use { stream ->
                                parseElfStream(stream, entry.size, zipAlignment = zipAlignment)
                            }
                        }.getOrElse { ElfInfo(zipAlignment = zipAlignment) }
                    }
                } else {
                    ElfInfo()
                }
                grouped.getOrPut(dir) { mutableListOf() }.add(
                    NativeLibItem(
                        name = libName,
                        abiDir = dir,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        sourcePath = entry.name,
                        apkFileName = apkFile.name,
                        elfInfo = elf,
                    ),
                )
            }
        } finally {
            io.candy.tick.util.runQuietly { raf?.close() }
        }
    }

    internal fun finalizeNativeLibs(
        packageInfo: PackageInfo,
        ai: ApplicationInfo,
        grouped: MutableMap<String, MutableList<NativeLibItem>>,
        parseElf: Boolean,
    ): Map<String, List<NativeLibItem>> {
        if (grouped.isEmpty()) {
            val nativeDirPath = ai.nativeLibraryDir
            if (!nativeDirPath.isNullOrBlank()) {
                val nativeDir = File(nativeDirPath)
                val soFiles = nativeDir.listFiles()?.filter { it.isFile && it.name.endsWith(".so") }.orEmpty()
                if (soFiles.isNotEmpty()) {
                    val dirLabel = AbiCode.label(resolvePrimaryAbi(packageInfo))
                    grouped[dirLabel] = soFiles.map { so ->
                        val elf = if (parseElf) {
                            runCatching {
                                RandomAccessFile(so, "r").use { raf -> parseElfFromRaf(raf, 0L, so.length()) }
                            }.getOrElse { ElfInfo() }
                        } else {
                            ElfInfo()
                        }
                        NativeLibItem(
                            name = so.name,
                            abiDir = dirLabel,
                            sizeBytes = so.length(),
                            sourcePath = so.absolutePath,
                            apkFileName = nativeDir.name,
                            elfInfo = elf,
                        )
                    }.toMutableList()
                }
            }
        }
        return grouped.mapValues { (_, list) -> list.distinctBy { it.name + "@" + it.sourcePath } }
    }

    private fun scanAbiSet(baseFile: File, ai: ApplicationInfo, isExternalApk: Boolean): Set<Int> {
        val result = mutableSetOf<Int>()
        val apks = buildList {
            add(baseFile)
            ai.splitSourceDirs?.forEach { add(File(it)) }
        }
        for (apk in apks) {
            if (!apk.isFile || !apk.canRead()) continue
            runCatching {
                ZipFile(apk).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val name = entries.nextElement().name
                        if (!name.startsWith("lib/") || !name.endsWith(".so")) continue
                        val abiDir = name.substringAfter("lib/").substringBefore('/')
                        AbiCode.fromDirName(abiDir)?.let { result += it }
                    }
                }
            }.onFailure { /* ignore unreadable apk */ }
        }
        if (result.isEmpty() && !isExternalApk) {
            appendFallbackAbis(ai, result)
        }
        if (result.isEmpty()) result += AbiCode.NO_LIBS
        return result
    }

    private fun appendFallbackAbis(ai: ApplicationInfo, result: MutableSet<Int>) {
        ai.splitSourceDirs?.forEach { path ->
            val fn = path.substringAfterLast('/')
            if (fn.startsWith("split_config.") && fn.endsWith(".apk")) {
                val token = fn.removePrefix("split_config.").removeSuffix(".apk").replace('_', '-')
                AbiCode.fromDirName(token)?.let { result += it }
            }
        }
        if (result.isEmpty()) {
            val nativeDirPath = ai.nativeLibraryDir
            if (!nativeDirPath.isNullOrBlank()) {
                val nativeDir = File(nativeDirPath)
                val soFiles = nativeDir.listFiles()?.filter { it.isFile && it.name.endsWith(".so") }.orEmpty()
                if (soFiles.isNotEmpty()) {
                    val mapped = abiFromNativeLibDirName(nativeDir.name)
                    if (mapped != null) {
                        result += mapped
                    } else {
                        val firstSo = soFiles.first()
                        val elf = runCatching {
                            RandomAccessFile(firstSo, "r").use { raf -> parseElfFromRaf(raf, 0L, firstSo.length()) }
                        }.getOrNull()
                        if (elf != null && elf.isElf) {
                            result += abiFromElfMachine(elf)
                        }
                    }
                }
            }
        }
    }

    private fun abiFromElfMachine(elf: ElfInfo): Int = when (elf.machine) {
        EM_AARCH64 -> AbiCode.ARMV8
        EM_ARM -> AbiCode.ARMV7
        EM_X86_64 -> AbiCode.X86_64
        EM_386 -> AbiCode.X86
        EM_RISCV -> if (elf.is64Bit) AbiCode.RISCV64 else AbiCode.RISCV32
        EM_MIPS -> if (elf.is64Bit) AbiCode.MIPS64 else AbiCode.MIPS
        else -> if (elf.is64Bit) AbiCode.ARMV8 else AbiCode.ARMV7
    }

    internal fun alignmentFromDataOffset(dataOffset: Long): Long {
        if (dataOffset <= 0L) return -1L
        return java.lang.Long.lowestOneBit(dataOffset).coerceAtMost(65_536L)
    }

    /**
     * Reads uncompressed entry data offsets directly from the APK Central Directory (supports Zip64).
     * Reads the Central Directory into memory in a single syscall and matches target UTF-8 byte slices
     * without allocating Strings for non-matching entries (~50x-100x faster on large APKs).
     */
    internal fun readZipDataOffsets(file: File, entryNames: Set<String>): Map<String, Long> {
        if (entryNames.isEmpty() || !file.isFile || !file.canRead()) return emptyMap()
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val fileSize = raf.length()
                if (fileSize < ZIP_EOCD_MIN_SIZE) return@use emptyMap()
                val eocdOffset = findEocdOffset(raf, fileSize)
                if (eocdOffset < 0L) return@use emptyMap()

                val eocd = ByteArray(ZIP_EOCD_MIN_SIZE)
                raf.seek(eocdOffset)
                raf.readFully(eocd)
                var cdSize = BinaryIo.readU32Le(eocd, 12)
                var cdOffset = BinaryIo.readU32Le(eocd, 16)
                if (cdSize == ZIP_UINT32_MAX || cdOffset == ZIP_UINT32_MAX) {
                    val locatorOffset = eocdOffset - ZIP64_LOCATOR_SIZE
                    if (locatorOffset < 0L) return@use emptyMap()
                    val locator = ByteArray(ZIP64_LOCATOR_SIZE)
                    raf.seek(locatorOffset)
                    raf.readFully(locator)
                    if (BinaryIo.readU32Le(locator, 0) != ZIP64_LOCATOR_SIG) return@use emptyMap()
                    val zip64EocdOffset = BinaryIo.readInt64Le(locator, 8)
                    if (zip64EocdOffset < 0L || zip64EocdOffset > fileSize - ZIP64_EOCD_MIN_SIZE) return@use emptyMap()
                    val zip64Eocd = ByteArray(ZIP64_EOCD_MIN_SIZE)
                    raf.seek(zip64EocdOffset)
                    raf.readFully(zip64Eocd)
                    if (BinaryIo.readU32Le(zip64Eocd, 0) != ZIP64_EOCD_SIG) return@use emptyMap()
                    cdSize = BinaryIo.readInt64Le(zip64Eocd, 40)
                    cdOffset = BinaryIo.readInt64Le(zip64Eocd, 48)
                }
                if (cdOffset < 0L || cdSize < 0L || cdOffset > fileSize) return@use emptyMap()

                val actualCdSize = minOf(cdSize, fileSize - cdOffset)
                val targetList = ArrayList<Pair<ByteArray, String>>(entryNames.size)
                var minTargetLen = Int.MAX_VALUE
                var maxTargetLen = 0
                for (name in entryNames) {
                    val bytes = name.toByteArray(Charsets.UTF_8)
                    if (bytes.size < minTargetLen) minTargetLen = bytes.size
                    if (bytes.size > maxTargetLen) maxTargetLen = bytes.size
                    targetList.add(bytes to name)
                }

                val result = HashMap<String, Long>(entryNames.size * 2)
                val localHeader = ByteArray(ZIP_LOCAL_HEADER_SIZE)

                if (actualCdSize <= MAX_CD_BUFFER_BYTES) {
                    val cdBuf = ByteArray(actualCdSize.toInt())
                    raf.seek(cdOffset)
                    raf.readFully(cdBuf)
                    var pos = 0
                    val limit = cdBuf.size
                    var remainingCount = targetList.size

                    while (pos <= limit - ZIP_CD_HEADER_SIZE && remainingCount > 0) {
                        if (BinaryIo.readU32Le(cdBuf, pos) != ZIP_CD_SIG) break
                        val nameLen = BinaryIo.readU16Le(cdBuf, pos + 28)
                        val extraLen = BinaryIo.readU16Le(cdBuf, pos + 30)
                        val commentLen = BinaryIo.readU16Le(cdBuf, pos + 32)
                        val advance = ZIP_CD_HEADER_SIZE + nameLen + extraLen + commentLen
                        if (advance < ZIP_CD_HEADER_SIZE || pos + advance > limit) break
                        val nameOff = pos + ZIP_CD_HEADER_SIZE

                        if (nameLen in minTargetLen..maxTargetLen) {
                            var matchedName: String? = null
                            for (i in targetList.indices) {
                                val (tBytes, tName) = targetList[i]
                                if (tBytes.size == nameLen && regionEquals(cdBuf, nameOff, tBytes)) {
                                    matchedName = tName
                                    break
                                }
                            }
                            if (matchedName != null && matchedName !in result) {
                                val localOffset = readLocalHeaderOffset(cdBuf, pos, nameOff + nameLen, extraLen)
                                val dataOffset = readDataOffsetFromLocal(raf, localHeader, localOffset, fileSize)
                                if (dataOffset > 0L) {
                                    result[matchedName] = dataOffset
                                    remainingCount--
                                }
                            }
                        }
                        pos += advance
                    }
                    result
                } else {
                    // Fallback streaming path for enormous >16 MiB Central Directories
                    val remaining = entryNames.toMutableSet()
                    var cur = cdOffset
                    val end = cdOffset + actualCdSize
                    val header = ByteArray(ZIP_CD_HEADER_SIZE)
                    while (cur <= end - ZIP_CD_HEADER_SIZE && remaining.isNotEmpty()) {
                        raf.seek(cur)
                        raf.readFully(header)
                        if (BinaryIo.readU32Le(header, 0) != ZIP_CD_SIG) break
                        val nameLen = BinaryIo.readU16Le(header, 28)
                        val extraLen = BinaryIo.readU16Le(header, 30)
                        val commentLen = BinaryIo.readU16Le(header, 32)
                        val advance = ZIP_CD_HEADER_SIZE.toLong() + nameLen + extraLen + commentLen
                        if (advance > fileSize - cur) break
                        if (nameLen in minTargetLen..maxTargetLen) {
                            val nameBytes = ByteArray(nameLen)
                            raf.readFully(nameBytes)
                            val name = nameBytes.toString(Charsets.UTF_8)
                            if (name in remaining) {
                                val extra = if (extraLen > 0) ByteArray(extraLen).also { raf.readFully(it) } else ByteArray(0)
                                val localOffset = readLocalHeaderOffset(header, 0, 0, extra.size, extra)
                                val dataOffset = readDataOffsetFromLocal(raf, localHeader, localOffset, fileSize)
                                if (dataOffset > 0L) {
                                    result[name] = dataOffset
                                    remaining.remove(name)
                                }
                            }
                        }
                        cur += advance
                    }
                    result
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun readDataOffsetFromLocal(
        raf: RandomAccessFile,
        localHeader: ByteArray,
        localOffset: Long,
        fileSize: Long,
    ): Long {
        if (localOffset < 0L || localOffset > fileSize - ZIP_LOCAL_HEADER_SIZE) return -1L
        raf.seek(localOffset)
        raf.readFully(localHeader)
        if (BinaryIo.readU32Le(localHeader, 0) != ZIP_LOCAL_HEADER_SIG) return -1L
        val localNameLen = BinaryIo.readU16Le(localHeader, 26)
        val localExtraLen = BinaryIo.readU16Le(localHeader, 28)
        val localDelta = ZIP_LOCAL_HEADER_SIZE.toLong() + localNameLen + localExtraLen
        if (localDelta > fileSize - localOffset) return -1L
        val dataOffset = localOffset + localDelta
        return if (dataOffset in 1..fileSize) dataOffset else -1L
    }

    private fun regionEquals(buf: ByteArray, offset: Int, target: ByteArray): Boolean {
        for (i in target.indices) {
            if (buf[offset + i] != target[i]) return false
        }
        return true
    }

    private fun findEocdOffset(raf: RandomAccessFile, fileSize: Long): Long {
        val searchSize = minOf(fileSize, (ZIP_EOCD_MIN_SIZE + 65_535).toLong()).toInt()
        val start = fileSize - searchSize
        val buf = ByteArray(searchSize)
        raf.seek(start)
        raf.readFully(buf)
        var i = searchSize - ZIP_EOCD_MIN_SIZE
        while (i >= 0) {
            if (buf[i] == 0x50.toByte() &&
                buf[i + 1] == 0x4b.toByte() &&
                buf[i + 2] == 0x05.toByte() &&
                buf[i + 3] == 0x06.toByte()
            ) {
                val commentLen = BinaryIo.readU16Le(buf, i + 20)
                if (i + ZIP_EOCD_MIN_SIZE + commentLen == searchSize) {
                    return start + i
                }
            }
            i--
        }
        return -1L
    }

    private fun readLocalHeaderOffset(
        cdBuf: ByteArray,
        cdPos: Int,
        extraOff: Int,
        extraLen: Int,
        extraBuf: ByteArray = cdBuf,
    ): Long {
        val rawSize = BinaryIo.readU32Le(cdBuf, cdPos + 24)
        val rawCompressedSize = BinaryIo.readU32Le(cdBuf, cdPos + 20)
        val rawLocalOffset = BinaryIo.readU32Le(cdBuf, cdPos + 42)
        if (rawLocalOffset != ZIP_UINT32_MAX) return rawLocalOffset
        var pos = extraOff
        val extraEnd = extraOff + extraLen
        while (pos + 4 <= extraEnd) {
            val tag = BinaryIo.readU16Le(extraBuf, pos)
            val dataLen = BinaryIo.readU16Le(extraBuf, pos + 2)
            pos += 4
            if (pos + dataLen > extraEnd) break
            if (tag == 0x0001) {
                var fieldPos = pos
                if (rawSize == ZIP_UINT32_MAX) fieldPos += 8
                if (rawCompressedSize == ZIP_UINT32_MAX) fieldPos += 8
                if (fieldPos + 8 <= pos + dataLen) {
                    return BinaryIo.readInt64Le(extraBuf, fieldPos)
                }
            }
            pos += dataLen
        }
        return -1L
    }

    private const val ZIP_EOCD_MIN_SIZE = 22
    private const val ZIP_CD_HEADER_SIZE = 46
    private const val ZIP_LOCAL_HEADER_SIZE = 30
    private const val ZIP64_LOCATOR_SIZE = 20
    private const val ZIP64_EOCD_MIN_SIZE = 56
    private const val ZIP_UINT32_MAX = 0xFFFFFFFFL
    private const val ZIP_CD_SIG = 0x02014B50L
    private const val ZIP_LOCAL_HEADER_SIG = 0x04034B50L
    private const val ZIP64_LOCATOR_SIG = 0x07064B50L
    private const val ZIP64_EOCD_SIG = 0x06064B50L

    private fun abiFromNativeLibDirName(dirName: String): Int? = when (dirName.lowercase()) {
        "arm64", "arm64-v8a" -> AbiCode.ARMV8
        "arm", "armeabi-v7a" -> AbiCode.ARMV7
        "armeabi" -> AbiCode.ARMV5
        "x86_64" -> AbiCode.X86_64
        "x86" -> AbiCode.X86
        "riscv64" -> AbiCode.RISCV64
        "riscv32" -> AbiCode.RISCV32
        else -> AbiCode.fromDirName(dirName)
    }

    private fun classifyNativeDir(entryName: String): String? {
        val firstSlash = entryName.indexOf('/')
        if (firstSlash <= 0) return null
        val root = entryName.substring(0, firstSlash)
        return when (root) {
            "assets" -> "assets"
            "lib" -> {
                val secondSlash = entryName.indexOf('/', firstSlash + 1)
                val abi = if (secondSlash > 0) entryName.substring(firstSlash + 1, secondSlash) else return null
                abi.takeIf { AbiCode.fromDirName(it) != null }
            }
            else -> null
        }
    }

    fun isOverlayPackage(packageInfo: PackageInfo): Boolean {
        val ai = packageInfo.applicationInfo ?: return false
        return ai.sourceDir?.contains("/overlay/") == true
    }

    private fun readCString(bytes: ByteArray, tableOff: Long, tableSize: Long, offsetInTable: Long): String? {
        val maxLen = bytes.size.toLong()
        if (tableOff < 0L || tableSize <= 0L || offsetInTable < 0L || tableOff >= maxLen) return null
        val avail = minOf(tableSize, maxLen - tableOff)
        if (offsetInTable >= avail) return null
        val start = (tableOff + offsetInTable).toInt()
        val limit = (tableOff + avail).toInt()
        var end = start
        val maxEnd = minOf(limit, start + 512)
        while (end < maxEnd && bytes[end] != 0.toByte()) {
            end++
        }
        return String(bytes, start, end - start, Charsets.UTF_8)
    }

    private fun containsAsciiToken(bytes: ByteArray, tableOff: Long, tableSize: Long, needle: ByteArray): Boolean {
        val maxLen = bytes.size.toLong()
        if (tableOff < 0L || tableSize <= 0L || tableOff >= maxLen) return false
        val start = tableOff.toInt()
        val avail = minOf(tableSize, maxLen - tableOff)
        val end = (tableOff + avail).toInt()
        if (start >= end || needle.isEmpty() || end - start < needle.size) return false
        outer@ for (i in start..(end - needle.size)) {
            if (i > start && bytes[i - 1] != 0.toByte()) continue
            val afterIdx = i + needle.size
            if (afterIdx < end && bytes[afterIdx] != 0.toByte()) continue
            for (j in needle.indices) {
                if (bytes[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }
}
