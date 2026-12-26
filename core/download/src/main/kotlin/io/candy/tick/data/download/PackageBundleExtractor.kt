package io.candy.tick.data.download

import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

/**
 * 安全解包 .apks / .xapk / .apkm 分包归档，按当前设备 ABI 筛选可安装的 split APK 列表（base 排首位）。
 * 含 Zip-Slip 路径校验、条目数与总解压体积上限，避免畸形包引发写盘风险。
 */
object PackageBundleExtractor {

    private const val MAX_TOTAL_ZIP_ENTRIES = 4096
    private const val MAX_APK_ENTRIES = 256
    private const val MAX_EXTRACTED_BYTES = 1024L * 1024L * 1024L // 1 GiB
    private const val MAX_COMPRESSION_RATIO = 100L
    private const val RATIO_CHECK_MIN_BYTES = 10L * 1024L * 1024L

    private val allAbiPatterns: Map<String, Regex> = mapOf(
        "arm64-v8a" to Regex("(?<![a-z0-9])(?:arm64_v8a|arm64-v8a|arm64|aarch64)(?![a-z0-9])", RegexOption.IGNORE_CASE),
        "armeabi-v7a" to Regex("(?<![a-z0-9])(?:armeabi_v7a|armeabi-v7a|armv7a|armv7)(?![a-z0-9])", RegexOption.IGNORE_CASE),
        "x86_64" to Regex("(?<![a-z0-9])(?:x86_64|x86-64|x64|amd64)(?![a-z0-9])", RegexOption.IGNORE_CASE),
        "x86" to Regex("(?<![a-z0-9])x86(?![-_]64|[a-z0-9])", RegexOption.IGNORE_CASE),
    )

    fun extract(
        bundleFile: File,
        outputDir: File,
        supportedAbis: List<String>,
        isCancelled: () -> Boolean = { false },
    ): List<File>? {
        if (!bundleFile.isFile) return null
        if (!outputDir.exists() && !outputDir.mkdirs()) return null
        val rootCanonical = outputDir.canonicalFile
        val extracted = mutableListOf<File>()
        var totalBytes = 0L
        var totalEntries = 0

        fun failAndCleanup(): List<File>? {
            extracted.forEach { io.candy.tick.util.runQuietly { it.delete() } }
            return null
        }

        try {
            ZipFile(bundleFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    if (isCancelled()) return failAndCleanup()
                    if (++totalEntries > MAX_TOTAL_ZIP_ENTRIES) return failAndCleanup()
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val rawName = entry.name.replace('\\', '/')
                    if (!rawName.endsWith(".apk", ignoreCase = true)) continue
                    if (rawName.split('/').any { it == ".." }) return failAndCleanup()
                    if (extracted.size >= MAX_APK_ENTRIES) return failAndCleanup()
                    val baseName = rawName.substringAfterLast('/')
                    if (baseName.isBlank() || baseName == ".apk") continue
                    // 扁平落盘并用序号防重名，杜绝 Zip-Slip
                    val safeName = "${extracted.size}_$baseName"
                    val target = File(outputDir, safeName)
                    if (!target.canonicalFile.path.startsWith(rootCanonical.path + File.separator)) return failAndCleanup()
                    val compressedSize = entry.compressedSize
                    var entryBytes = 0L
                    extracted += target
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (isCancelled()) return failAndCleanup()
                                val n = input.read(buf)
                                if (n < 0) break
                                entryBytes += n
                                totalBytes += n
                                if (totalBytes > MAX_EXTRACTED_BYTES) return failAndCleanup()
                                if (compressedSize > 0L && entryBytes > RATIO_CHECK_MIN_BYTES &&
                                    entryBytes / compressedSize > MAX_COMPRESSION_RATIO
                                ) {
                                    return failAndCleanup()
                                }
                                output.write(buf, 0, n)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            return failAndCleanup()
        }

        if (extracted.isEmpty()) return null
        return selectInstallOrder(extracted, supportedAbis)
    }

    /**
     * 排序与 ABI 过滤：
     * 1. base APK 放首位；
     * 2. 非 ABI split（语言/DPI/功能模块）全部保留；
     * 3. ABI split 仅保留匹配本机最高优先级 ABI 的条目（若全不匹配则保守保留全部，交系统判定）。
     */
    fun selectInstallOrder(files: List<File>, supportedAbis: List<String>): List<File> {
        if (files.size <= 1) return files
        val base = files.firstOrNull { isExactBaseApk(originalEntryName(it.name)) }
            ?: files.firstOrNull { isLikelyBaseApk(originalEntryName(it.name)) }
        val abiTagged = mutableMapOf<File, Set<String>>()
        val nonAbi = mutableListOf<File>()
        for (file in files) {
            if (file == base) continue
            val orig = originalEntryName(file.name)
            val matchedAbis = allAbiPatterns.filterValues { it.containsMatchIn(orig) }.keys
            if (matchedAbis.isEmpty()) {
                nonAbi += file
            } else {
                abiTagged[file] = matchedAbis
            }
        }
        val selectedAbiFiles = if (abiTagged.isEmpty() || supportedAbis.isEmpty()) {
            abiTagged.keys.toList()
        } else {
            val bestAbi = supportedAbis.firstOrNull { abi -> abiTagged.values.any { abi in it } }
            if (bestAbi != null) {
                abiTagged.filterValues { bestAbi in it }.keys.toList()
            } else {
                abiTagged.keys.toList()
            }
        }
        val ordered = buildList {
            if (base != null) add(base)
            addAll(nonAbi)
            addAll(selectedAbiFiles)
        }
        return ordered.ifEmpty { files }
    }

    private fun originalEntryName(safeName: String): String =
        safeName.substringAfter('_', safeName).lowercase(Locale.ROOT)

    private fun isExactBaseApk(name: String): Boolean =
        name == "base.apk" || name == "base-master.apk"

    private fun isLikelyBaseApk(name: String): Boolean {
        if (isExactBaseApk(name)) return true
        if (name.startsWith("base-") || name.startsWith("split_") || name.startsWith("config.") || name.contains("config.")) return false
        return allAbiPatterns.values.none { it.containsMatchIn(name) }
    }
}
