package io.candy.tick.data.download

import io.candy.tick.util.ApkPicker
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * 安全解包 .apks / .xapk / .apkm 分包归档，按当前设备 ABI 筛选可安装的 split APK 列表（base 排首位）。
 * 先按 ABI 预筛条目再落盘（节省高达 4 倍磁盘 I/O 与空间），含 Zip-Slip 路径校验、条目数、总解压体积及
 * 压缩比上限保护（兼容 compressedSize <= 0 时的归档级兜底防炸弹）。
 */
object PackageBundleExtractor {

    private const val MAX_TOTAL_ZIP_ENTRIES = 4096
    private const val MAX_APK_ENTRIES = 256
    private const val MAX_EXTRACTED_BYTES = 1024L * 1024L * 1024L // 1 GiB
    private const val MAX_COMPRESSION_RATIO = 100L
    private const val RATIO_CHECK_MIN_BYTES = 10L * 1024L * 1024L
    private const val BUFFER_BYTES = 64 * 1024

    fun extract(
        bundleFile: File,
        outputDir: File,
        supportedAbis: List<String>,
        isCancelled: () -> Boolean = { false },
    ): List<File>? {
        if (!bundleFile.isFile) return null
        if (!outputDir.exists() && !outputDir.mkdirs()) return null
        val rootCanonical = outputDir.canonicalFile
        val bundleSizeBytes = bundleFile.length().coerceAtLeast(1L)
        val extracted = mutableListOf<File>()
        var totalBytes = 0L
        var totalEntries = 0
        var succeeded = false

        try {
            ZipFile(bundleFile).use { zip ->
                val apkCandidates = ArrayList<Pair<ZipEntry, String>>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    if (isCancelled()) return null
                    if (++totalEntries > MAX_TOTAL_ZIP_ENTRIES) return null
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val rawName = entry.name.replace('\\', '/')
                    if (!rawName.endsWith(".apk", ignoreCase = true)) continue
                    if (rawName.split('/').any { it == ".." }) return null
                    if (apkCandidates.size >= MAX_APK_ENTRIES) return null
                    val baseName = rawName.substringAfterLast('/')
                    if (baseName.isBlank() || baseName == ".apk") continue
                    apkCandidates.add(entry to baseName)
                }
                if (apkCandidates.isEmpty()) return null

                // 先在内存中按设备 ABI 选出实际需要的条目并排序，避免将无关 ABI 分包解压落盘
                val orderedCandidates = selectOrderedItems(apkCandidates, supportedAbis) { it.second.lowercase(Locale.ROOT) }
                val buf = ByteArray(BUFFER_BYTES)

                for ((idx, pair) in orderedCandidates.withIndex()) {
                    if (isCancelled()) return null
                    val (entry, baseName) = pair
                    val safeName = "${idx}_$baseName"
                    val target = File(outputDir, safeName)
                    if (!target.canonicalFile.path.startsWith(rootCanonical.path + File.separator)) return null
                    val compressedSize = entry.compressedSize
                    val ratioBase = if (compressedSize > 0L) compressedSize else bundleSizeBytes
                    var entryBytes = 0L
                    extracted += target
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().buffered(BUFFER_BYTES).use { output ->
                            while (true) {
                                if (isCancelled()) return null
                                val n = input.read(buf)
                                if (n < 0) break
                                entryBytes += n
                                totalBytes += n
                                if (totalBytes > MAX_EXTRACTED_BYTES) return null
                                if (entryBytes > RATIO_CHECK_MIN_BYTES &&
                                    entryBytes / ratioBase > MAX_COMPRESSION_RATIO
                                ) {
                                    return null
                                }
                                output.write(buf, 0, n)
                            }
                        }
                    }
                }
            }
            if (extracted.isEmpty()) return null
            succeeded = true
            return extracted
        } catch (_: Exception) {
            return null
        } finally {
            if (!succeeded) {
                extracted.forEach { io.candy.tick.util.runQuietly { it.delete() } }
            }
        }
    }

    /**
     * 排序与 ABI 过滤：
     * 1. base APK 放首位；
     * 2. 非 ABI split（语言/DPI/功能模块）全部保留；
     * 3. ABI split 仅保留匹配本机最高优先级 ABI 的条目（若全不匹配则保守保留全部，交系统判定）。
     */
    fun selectInstallOrder(files: List<File>, supportedAbis: List<String>): List<File> =
        selectOrderedItems(files, supportedAbis) { originalEntryName(it.name) }

    private fun <T> selectOrderedItems(
        items: List<T>,
        supportedAbis: List<String>,
        lowerNameOf: (T) -> String,
    ): List<T> {
        if (items.size <= 1) return items
        val base = items.firstOrNull { isExactBaseApk(lowerNameOf(it)) }
            ?: items.firstOrNull { isLikelyBaseApk(lowerNameOf(it)) }
        val abiTagged = LinkedHashMap<T, Set<String>>()
        val nonAbi = ArrayList<T>()
        for (item in items) {
            if (item == base) continue
            val matchedAbis = ApkPicker.matchedSplitAbis(lowerNameOf(item))
            if (matchedAbis.isEmpty()) {
                nonAbi += item
            } else {
                abiTagged[item] = matchedAbis
            }
        }
        val selectedAbiItems = if (abiTagged.isEmpty() || supportedAbis.isEmpty()) {
            abiTagged.keys.toList()
        } else {
            val bestAbi = supportedAbis.firstOrNull { abi -> abiTagged.values.any { abi in it } }
            if (bestAbi != null) {
                abiTagged.filterValues { bestAbi in it }.keys.toList()
            } else {
                abiTagged.keys.toList()
            }
        }
        val ordered = buildList(items.size) {
            if (base != null) add(base)
            addAll(nonAbi)
            addAll(selectedAbiItems)
        }
        return ordered.ifEmpty { items }
    }

    private fun originalEntryName(safeName: String): String =
        safeName.substringAfter('_', safeName).lowercase(Locale.ROOT)

    private fun isExactBaseApk(name: String): Boolean =
        name == "base.apk" || name == "base-master.apk"

    private fun isLikelyBaseApk(name: String): Boolean {
        if (isExactBaseApk(name)) return true
        if (name.startsWith("base-") || name.startsWith("split_") || name.startsWith("config.") || name.contains("config.")) return false
        return ApkPicker.matchedSplitAbis(name).isEmpty()
    }
}
