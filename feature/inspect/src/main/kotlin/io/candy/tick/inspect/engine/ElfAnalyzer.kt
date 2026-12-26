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
 * Mirrors LibChecker's `ElfParser` + `NativeLibraryAnalyzer` without native/JNI deps.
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

    private const val PT_LOAD = 1
    private const val PT_DYNAMIC = 2

    private const val SHT_SYMTAB = 2
    private const val SHT_STRTAB = 3
    private const val SHT_DYNAMIC = 6
    private const val SHT_DYNSYM = 11

    private const val DT_NULL = 0L
    private const val DT_NEEDED = 1L

    private const val MAX_ELF_PARSE_BYTES = 12 * 1024 * 1024

    /**
     * Pure JVM ELF parser. Safe to unit test without Android framework.
     */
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

        // 1. Parse Program Headers for PT_LOAD minPageSize (16 KB alignment check)
        var minPageSize = Long.MAX_VALUE
        val minPhEntSize = if (is64) 56 else 32
        if (phOff > 0 && phEntSize >= minPhEntSize && phNum in 1..4096) {
            for (i in 0 until phNum) {
                val entryOff = phOff + i.toLong() * phEntSize
                if (entryOff < 0 || entryOff > bytes.size.toLong() - phEntSize) break
                val off = entryOff.toInt()
                val pType = buf.getInt(off)
                if (pType == PT_LOAD) {
                    val pAlign = if (is64) {
                        buf.getLong(off + 48)
                    } else {
                        buf.getInt(off + 28).toLong() and 0xFFFFFFFFL
                    }
                    if (pAlign > 0L && pAlign < minPageSize) {
                        minPageSize = pAlign
                    }
                }
            }
        }
        if (minPageSize == Long.MAX_VALUE) minPageSize = -1L

        // 2. Parse Section Headers for .symtab (stripped), SHT_DYNAMIC (DT_NEEDED), .dynstr (JNI_OnLoad)
        var hasSymtab = false
        var hasSectionHeaders = false
        var dynOff = -1L
        var dynSize = -1L
        var dynLink = -1
        var dynsymLink = -1
        val sectionOffsets = LongArray(shNum.coerceIn(0, 4096))
        val sectionSizes = LongArray(shNum.coerceIn(0, 4096))
        val sectionTypes = IntArray(shNum.coerceIn(0, 4096))

        if (shOff > 0 && shEntSize >= (if (is64) 64 else 40) && shNum in 1..4096) {
            val sectionTableBytes = shNum.toLong() * shEntSize
            if (shOff <= bytes.size.toLong() - sectionTableBytes) {
                hasSectionHeaders = true
                for (i in 0 until shNum) {
                    val entryOff = shOff + i.toLong() * shEntSize
                    if (entryOff < 0 || entryOff > bytes.size.toLong() - shEntSize) break
                    val off = entryOff.toInt()
                    val sType = buf.getInt(off + 4)
                    val sOffset = if (is64) buf.getLong(off + 24) else (buf.getInt(off + 16).toLong() and 0xFFFFFFFFL)
                    val sSize = if (is64) buf.getLong(off + 32) else (buf.getInt(off + 20).toLong() and 0xFFFFFFFFL)
                    val sLink = if (is64) buf.getInt(off + 40) else buf.getInt(off + 24)

                    sectionTypes[i] = sType
                    sectionOffsets[i] = sOffset
                    sectionSizes[i] = sSize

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
            }
        }

        val neededLibs = mutableListOf<String>()
        if (dynOff >= 0 && dynOff < bytes.size.toLong() && dynSize > 0 &&
            dynLink in sectionOffsets.indices && sectionTypes[dynLink] == SHT_STRTAB
        ) {
            val strOff = sectionOffsets[dynLink]
            val strSize = sectionSizes[dynLink]
            val entryStep = if (is64) 16 else 8
            var cur = dynOff
            val maxAvail = bytes.size.toLong() - dynOff
            val end = dynOff + minOf(dynSize, maxAvail)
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

        val dynStrIdx = when {
            dynsymLink in sectionOffsets.indices && sectionTypes[dynsymLink] == SHT_STRTAB -> dynsymLink
            dynLink in sectionOffsets.indices && sectionTypes[dynLink] == SHT_STRTAB -> dynLink
            else -> -1
        }
        val hasJniOnLoad = if (dynStrIdx >= 0) {
            val sOff = sectionOffsets[dynStrIdx]
            val sSize = sectionSizes[dynStrIdx]
            containsAsciiToken(bytes, sOff, sSize, "JNI_OnLoad")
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
        if (entrySize > MAX_ELF_PARSE_BYTES) {
            // Read header + program headers only for huge .so files (>12 MiB) so we still get 16KB alignment
            val head = ByteArray(64 * 1024)
            var total = 0
            while (total < head.size) {
                val read = input.read(head, total, head.size - total)
                if (read <= 0) break
                total += read
            }
            return parseElfBytes(head.copyOf(total), zipAlignment)
        }
        val out = java.io.ByteArrayOutputStream(
            if (entrySize in 1..MAX_ELF_PARSE_BYTES) entrySize.toInt() else 64 * 1024,
        )
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > MAX_ELF_PARSE_BYTES) {
                val full = out.toByteArray()
                return parseElfBytes(full.copyOf(minOf(full.size, 64 * 1024)), zipAlignment)
            }
            out.write(buf, 0, read)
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
        if (abiSet.isEmpty() || AbiCode.NO_LIBS in abiSet) return AbiCode.NO_LIBS

        val multiArch = (ai.flags and ApplicationInfo.FLAG_MULTIARCH) != 0
        val supported = abiSet.filter { abi ->
            Build.SUPPORTED_ABIS.contains(AbiCode.label(abi))
        }.ifEmpty { abiSet.toList() }

        val selected = when {
            AbiCode.ARMV8 in supported -> AbiCode.ARMV8
            AbiCode.ARMV7 in supported -> AbiCode.ARMV7
            AbiCode.ARMV5 in supported -> AbiCode.ARMV5
            AbiCode.X86_64 in supported -> AbiCode.X86_64
            AbiCode.X86 in supported -> AbiCode.X86
            AbiCode.MIPS64 in supported -> AbiCode.MIPS64
            AbiCode.MIPS in supported -> AbiCode.MIPS
            AbiCode.RISCV64 in supported -> AbiCode.RISCV64
            AbiCode.RISCV32 in supported -> AbiCode.RISCV32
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
                    val zipOffsets = if (parseElf && storedEntryNames.isNotEmpty()) {
                        readZipDataOffsets(apkFile, storedEntryNames)
                    } else {
                        emptyMap()
                    }
                    for ((entry, dir, libName) in candidateEntries) {
                        val zipAlignment = if (parseElf && entry.method == ZipEntry.STORED) {
                            zipOffsets[entry.name]?.let(::alignmentFromDataOffset) ?: -1L
                        } else {
                            -1L
                        }
                        val elf = if (parseElf) {
                            runCatching {
                                zip.getInputStream(entry).use { stream ->
                                    parseElfStream(stream, entry.size, zipAlignment = zipAlignment)
                                }
                            }.getOrElse { ElfInfo(zipAlignment = zipAlignment) }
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
                }
            }.onFailure { /* ignore unreadable split */ }
        }

        // Fallback to extracted nativeLibraryDir if APKs yielded no libs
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
                                so.inputStream().use { parseElfStream(it, so.length()) }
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
                        val entry: ZipEntry = entries.nextElement()
                        val name = entry.name
                        if (!name.startsWith("lib/") || !name.endsWith(".so")) continue
                        val abiDir = name.substringAfter("lib/").substringBefore('/')
                        AbiCode.fromDirName(abiDir)?.let { result += it }
                    }
                }
            }.onFailure { /* ignore unreadable apk */ }
        }
        if (result.isEmpty() && !isExternalApk) {
            ai.splitSourceDirs?.forEach { path ->
                val fn = path.substringAfterLast('/')
                if (fn.startsWith("split_config.") && fn.endsWith(".apk")) {
                    val token = fn.removePrefix("split_config.").removeSuffix(".apk").replace('_', '-')
                    AbiCode.fromDirName(token)?.let { result += it }
                }
            }
        }
        // Fallback to extracted nativeLibraryDir (common for system/priv-app pre-extracted .so)
        if (result.isEmpty() && !isExternalApk) {
            val nativeDirPath = ai.nativeLibraryDir
            if (!nativeDirPath.isNullOrBlank()) {
                val nativeDir = File(nativeDirPath)
                val soFiles = nativeDir.listFiles()?.filter { it.isFile && it.name.endsWith(".so") }.orEmpty()
                if (soFiles.isNotEmpty()) {
                    val mapped = abiFromNativeLibDirName(nativeDir.name)
                    if (mapped != null) {
                        result += mapped
                    } else {
                        val elf = runCatching {
                            soFiles.first().inputStream().use { parseElfStream(it, soFiles.first().length()) }
                        }.getOrNull()
                        if (elf != null && elf.isElf) {
                            result += if (elf.is64Bit) AbiCode.ARMV8 else AbiCode.ARMV7
                        }
                    }
                }
            }
        }
        if (result.isEmpty()) result += AbiCode.NO_LIBS
        return result
    }

    /**
     * Pure JVM helper: computes the power-of-two alignment of an uncompressed ZIP entry's data offset,
     * capped at 64 KiB so values like 16384 map cleanly to 16 KB.
     */
    internal fun alignmentFromDataOffset(dataOffset: Long): Long {
        if (dataOffset <= 0L) return -1L
        return java.lang.Long.lowestOneBit(dataOffset).coerceAtMost(65_536L)
    }

    /**
     * Reads uncompressed entry data offsets directly from the APK Central Directory (supports Zip64).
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
                var cdSize = readUInt32Le(eocd, 12)
                var cdOffset = readUInt32Le(eocd, 16)
                if (cdSize == ZIP_UINT32_MAX || cdOffset == ZIP_UINT32_MAX) {
                    val locatorOffset = eocdOffset - ZIP64_LOCATOR_SIZE
                    if (locatorOffset < 0L) return@use emptyMap()
                    val locator = ByteArray(ZIP64_LOCATOR_SIZE)
                    raf.seek(locatorOffset)
                    raf.readFully(locator)
                    if (readUInt32Le(locator, 0) != ZIP64_LOCATOR_SIG) return@use emptyMap()
                    val zip64EocdOffset = readInt64Le(locator, 8)
                    if (zip64EocdOffset < 0L || zip64EocdOffset > fileSize - ZIP64_EOCD_MIN_SIZE) return@use emptyMap()
                    val zip64Eocd = ByteArray(ZIP64_EOCD_MIN_SIZE)
                    raf.seek(zip64EocdOffset)
                    raf.readFully(zip64Eocd)
                    if (readUInt32Le(zip64Eocd, 0) != ZIP64_EOCD_SIG) return@use emptyMap()
                    cdSize = readInt64Le(zip64Eocd, 40)
                    cdOffset = readInt64Le(zip64Eocd, 48)
                }
                if (cdOffset < 0L || cdSize < 0L || cdOffset > fileSize) return@use emptyMap()

                val result = mutableMapOf<String, Long>()
                val remaining = entryNames.toMutableSet()
                var cur = cdOffset
                val end = cdOffset + minOf(cdSize, fileSize - cdOffset)
                val header = ByteArray(ZIP_CD_HEADER_SIZE)
                val localHeader = ByteArray(ZIP_LOCAL_HEADER_SIZE)

                while (cur <= end - ZIP_CD_HEADER_SIZE && remaining.isNotEmpty()) {
                    raf.seek(cur)
                    raf.readFully(header)
                    if (readUInt32Le(header, 0) != ZIP_CD_SIG) break
                    val nameLen = readUInt16Le(header, 28)
                    val extraLen = readUInt16Le(header, 30)
                    val commentLen = readUInt16Le(header, 32)
                    val advance = ZIP_CD_HEADER_SIZE.toLong() + nameLen + extraLen + commentLen
                    if (advance > fileSize - cur) break
                    val nextOffset = cur + advance

                    val nameBytes = ByteArray(nameLen)
                    raf.readFully(nameBytes)
                    val name = nameBytes.toString(Charsets.UTF_8)
                    if (name in remaining) {
                        val extra = if (extraLen > 0) ByteArray(extraLen).also { raf.readFully(it) } else ByteArray(0)
                        val localOffset = readLocalHeaderOffset(header, extra)
                        if (localOffset >= 0L && localOffset <= fileSize - ZIP_LOCAL_HEADER_SIZE) {
                            raf.seek(localOffset)
                            raf.readFully(localHeader)
                            if (readUInt32Le(localHeader, 0) == ZIP_LOCAL_HEADER_SIG) {
                                val localNameLen = readUInt16Le(localHeader, 26)
                                val localExtraLen = readUInt16Le(localHeader, 28)
                                val localDelta = ZIP_LOCAL_HEADER_SIZE.toLong() + localNameLen + localExtraLen
                                if (localDelta <= fileSize - localOffset) {
                                    val dataOffset = localOffset + localDelta
                                    if (dataOffset in 1..fileSize) {
                                        result[name] = dataOffset
                                        remaining.remove(name)
                                    }
                                }
                            }
                        }
                    }
                    cur = nextOffset
                }
                result
            }
        }.getOrDefault(emptyMap())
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
                val commentLen = readUInt16Le(buf, i + 20)
                if (i + ZIP_EOCD_MIN_SIZE + commentLen == searchSize) {
                    return start + i
                }
            }
            i--
        }
        return -1L
    }

    private fun readLocalHeaderOffset(cdHeader: ByteArray, extra: ByteArray): Long {
        val rawSize = readUInt32Le(cdHeader, 24)
        val rawCompressedSize = readUInt32Le(cdHeader, 20)
        val rawLocalOffset = readUInt32Le(cdHeader, 42)
        if (rawLocalOffset != ZIP_UINT32_MAX) return rawLocalOffset
        var pos = 0
        while (pos + 4 <= extra.size) {
            val tag = readUInt16Le(extra, pos)
            val dataLen = readUInt16Le(extra, pos + 2)
            pos += 4
            if (pos + dataLen > extra.size) break
            if (tag == 0x0001) {
                var fieldPos = pos
                if (rawSize == ZIP_UINT32_MAX) fieldPos += 8
                if (rawCompressedSize == ZIP_UINT32_MAX) fieldPos += 8
                if (fieldPos + 8 <= pos + dataLen) {
                    return readInt64Le(extra, fieldPos)
                }
            }
            pos += dataLen
        }
        return -1L
    }

    private fun readUInt16Le(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or ((buf[offset + 1].toInt() and 0xFF) shl 8)

    private fun readUInt32Le(buf: ByteArray, offset: Int): Long =
        (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24)

    private fun readInt64Le(buf: ByteArray, offset: Int): Long =
        readUInt32Le(buf, offset) or (readUInt32Le(buf, offset + 4) shl 32)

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

    private fun containsAsciiToken(bytes: ByteArray, tableOff: Long, tableSize: Long, token: String): Boolean {
        val maxLen = bytes.size.toLong()
        if (tableOff < 0L || tableSize <= 0L || tableOff >= maxLen) return false
        val start = tableOff.toInt()
        val avail = minOf(tableSize, maxLen - tableOff)
        val end = (tableOff + avail).toInt()
        if (start >= end) return false
        val needle = token.toByteArray(Charsets.US_ASCII)
        if (needle.isEmpty() || end - start < needle.size) return false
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
