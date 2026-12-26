package io.candy.tick.data

import android.content.Context
import io.candy.tick.data.model.AppState
import io.candy.tick.data.translation.TranslationCache
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 磁盘缓存与崩溃日志管理：仓库 APK（apks/{repoId}/）、商店 APK（apks/store/）、自身更新 APK（updates/）、
 * 分享临时文件（cache/shares/）、商店索引（cache/store-index/）、榜单推荐（cache/discover/）、
 * README 缓存（cache/readme/）、译文缓存（cache/translations/）、图片缓存（cache/image_cache/）与崩溃日志。
 * 「清理缓存」只清安装包与可重建缓存（不动订阅数据与设备状态）；崩溃日志由专属浮层独立管理；App 启动时回收孤儿目录。
 */
class CacheManager(
    private val context: Context,
    private val protectedStorePackages: () -> Set<String> = { emptySet() },
    private val protectedRepoIds: () -> Set<Long> = { emptySet() },
    private val isSelfUpdateBusy: () -> Boolean = { false },
    private val clearLiveImageCache: () -> Long? = { null },
    private val skipStoreIndexDir: () -> Boolean = { false },
) {

    internal class ScannedFile(private val file: File, private val isProtected: () -> Boolean = { false }) {
        val bytes = file.length()
        private val modifiedAt = file.lastModified()

        fun delete(): Long =
            if (!isProtected() && file.lastModified() == modifiedAt && file.length() == bytes && file.delete()) bytes else 0L
    }

    internal class CacheInfo(
        private val files: List<ScannedFile>,
        val apkBytes: Long = files.sumOf { it.bytes },
        val otherBytes: Long = 0L,
        private val cleanOther: () -> Long = { 0L },
    ) {
        val totalBytes = apkBytes + otherBytes

        fun clean(): Long = files.sumOf { it.delete() } + cleanOther()
    }

    private val apksRoot: File get() = File(context.filesDir, "apks")
    private val previewApksDir: File get() = File(context.cacheDir, PREVIEW_APKS_DIR)
    private val updatesDir: File get() = File(context.filesDir, "updates")
    private val sharesDir: File get() = File(context.cacheDir, "shares")
    private val storeIndexDir: File get() = File(context.cacheDir, "store-index")
    private val discoverDir: File get() = File(context.cacheDir, "discover")
    private val readmeDir: File get() = File(context.cacheDir, ReadmeCache.DIR_NAME)
    private val translationsDir: File get() = File(context.cacheDir, TranslationCache.DIR_NAME)
    private val imageCacheDir: File get() = File(context.cacheDir, "image_cache")
    private val crashLogFile: File
        get() = File(context.noBackupFilesDir ?: context.filesDir, "crash.log")
    private val legacyExternalCrashLogFile: File?
        get() = runCatching { context.getExternalFilesDir(null) }.getOrNull()?.let { File(it, "crash.log") }
    private val legacyExternalExitLogFile: File?
        get() = runCatching { context.getExternalFilesDir(null) }.getOrNull()?.let { File(it, "exit.log") }

    /** Use the files counted in this scan for APKs; rebuildable cache dirs are swept live on clean. */
    internal fun scan(): CacheInfo {
        val storeRoot = File(apksRoot, "store")
        val manualRoot = File(apksRoot, "manual")
        val busyStore = protectedStorePackages()
        val busyRepos = protectedRepoIds()
        val busySelf = isSelfUpdateBusy()
        var apkBytes = 0L
        var otherBytes = 0L
        val apkFiles = buildList {
            for (file in sequenceOf(apksRoot, previewApksDir, updatesDir).flatMap { it.walkTopDown() }) {
                if (!file.isFile || file.isDownloadPart()) continue
                val parent = file.parentFile
                val pkg = parent?.takeIf { it.parentFile == storeRoot || it.parentFile == manualRoot }?.name
                val repoId = parent?.takeIf { it.parentFile == apksRoot || it.parentFile == previewApksDir }?.name?.toLongOrNull()
                val inUpdates = parent == updatesDir
                val scanned = when {
                    pkg != null -> if (pkg in busyStore) null else ScannedFile(file) { pkg in protectedStorePackages() }
                    repoId != null -> if (repoId in busyRepos) null else ScannedFile(file) { repoId in protectedRepoIds() }
                    inUpdates -> if (busySelf) null else ScannedFile(file) { isSelfUpdateBusy() }
                    else -> ScannedFile(file)
                } ?: continue
                add(scanned)
                apkBytes += scanned.bytes
            }
        }
        for (file in otherCacheDirs().flatMap { it.walkTopDown() }) {
            if (!file.isFile || file.isDownloadPart() || file.isLockFile() || file.isTempFile()) continue
            otherBytes += file.length()
        }
        val tempCutoff = System.currentTimeMillis() - ACTIVE_TEMP_GRACE_MS
        for (entry in idleTopLevelCacheEntries(tempCutoff)) {
            if (entry.isFile) {
                otherBytes += entry.length()
            } else if (entry.isDirectory) {
                for (child in entry.walkTopDown()) {
                    if (child.isFile) otherBytes += child.length()
                }
            }
        }
        return CacheInfo(
            files = apkFiles,
            apkBytes = apkBytes,
            otherBytes = otherBytes,
            cleanOther = ::cleanOtherCacheDirs,
        )
    }

    private fun otherCacheDirs(): Sequence<File> =
        sequenceOf(sharesDir, storeIndexDir, discoverDir, readmeDir, translationsDir, imageCacheDir)

    private fun idleTopLevelCacheEntries(cutoffMs: Long): List<File> =
        context.cacheDir.listFiles().orEmpty().filter { entry ->
            entry.lastModified() < cutoffMs && (
                (entry.isFile && entry.name.startsWith("inspect_apk_") && entry.name.endsWith(".apk")) ||
                    (entry.isDirectory && entry.name.startsWith("bundle-install-"))
                )
        }

    /**
     * 可重建缓存不做 mtime/size 校验、直接现场遍历删除：
     * 图片/磁盘缓存后台线程在 scan() 与 clean() 之间可能刷写索引，
     * 若沿用 APK 的快照校验会跳过这些文件导致第一次清理后仍残留缓存。
     * 存活中的 Coil 磁盘缓存与 F-Droid 索引目录改由各自锁/官方 API 清理，防止破坏打开的句柄或 journal。
     */
    private fun cleanOtherCacheDirs(): Long {
        var freed = 0L
        val liveImageFreed = clearLiveImageCache()
        if (liveImageFreed != null) {
            freed += liveImageFreed
        }
        val skipStoreIndex = skipStoreIndexDir()
        for (root in otherCacheDirs()) {
            if (root == imageCacheDir && liveImageFreed != null) continue
            if (root == storeIndexDir && skipStoreIndex) continue
            if (!root.exists()) continue
            for (entry in root.walkBottomUp()) {
                if (entry == root) continue
                if (entry.isDirectory) {
                    entry.delete() // Succeeds only when empty.
                } else if (entry.isFile && !entry.isDownloadPart() && !entry.isLockFile() && !entry.isTempFile()) {
                    val len = entry.length()
                    if (entry.delete()) freed += len
                }
            }
        }
        val tempCutoff = System.currentTimeMillis() - ACTIVE_TEMP_GRACE_MS
        for (entry in idleTopLevelCacheEntries(tempCutoff)) {
            if (entry.isFile) {
                val len = entry.length()
                if (entry.delete()) freed += len
            } else if (entry.isDirectory) {
                for (child in entry.walkBottomUp()) {
                    if (child.isDirectory) {
                        child.delete()
                    } else if (child.isFile) {
                        val len = child.length()
                        if (child.delete()) freed += len
                    }
                }
            }
        }
        return freed
    }

    internal fun crashLogBytes(): Long {
        val primary = crashLogFile.takeIf { it.isFile }?.length() ?: 0L
        if (primary > 0L) return primary
        return legacyExternalCrashLogFile?.takeIf { it.isFile }?.length() ?: 0L
    }

    internal fun readCrashLog(): String? = runCatching {
        crashLogFile.takeIf { it.isFile && it.length() > 0 }?.readText()
            ?: legacyExternalCrashLogFile?.takeIf { it.isFile && it.length() > 0 }?.readText()
    }.getOrNull()

    internal fun clearCrashLog(): Boolean = runCatching {
        val primaryOk = !crashLogFile.exists() || crashLogFile.delete()
        val legacyOk = legacyExternalCrashLogFile?.let { !it.exists() || it.delete() } ?: true
        legacyExternalExitLogFile?.let { if (it.exists()) it.delete() }
        primaryOk && legacyOk
    }.getOrDefault(false)

    /**
     * Use the restored snapshot to reclaim files left by earlier processes.
     * Current-process downloads may already be running when this scan reaches their directory.
     */
    fun cleanStaleFiles(restored: AppState, corruptReset: Boolean = false) {
        val marker = File(context.noBackupFilesDir, AppStateStore.RECOVERY_MARKER)
        val recoveryTime = marker.takeIf { it.isFile }?.lastModified()
        // 减去 2 秒容差，兼容 1 秒精度文件系统的 mtime 截断与轻微 NTP 时钟校时
        val startedAt = System.currentTimeMillis() -
            (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()) -
            CLOCK_GRANULARITY_MARGIN_MS
        if (!corruptReset) {
            fun reclaimable(file: File): Boolean = file.isFile && file.lastModified() < startedAt &&
                (recoveryTime == null || file.isDownloadPart() || file.lastModified() > recoveryTime)
            val retained = restored.repos.associate { it.id to it.downloadedApk?.fileName }
            val busyRepos = protectedRepoIds()
            apksRoot.listFiles()?.forEach { dir ->
                if (dir.name == "store" && dir.isDirectory) {
                    dir.listFiles()?.forEach { pkgDir ->
                        val record = restored.storeState.downloaded[pkgDir.name]
                        // Older records did not describe their splits. Keep their files until explicitly cleared.
                        val names = record?.store?.let { it.splits.toSet() + record.fileName }
                        pkgDir.listFiles()?.forEach { file ->
                            if (reclaimable(file) && pkgDir.name !in protectedStorePackages() &&
                                (record == null || names != null && file.name !in names || file.isDownloadPart())
                            ) file.delete()
                        }
                        pkgDir.delete()
                    }
                    return@forEach
                }
                if (dir.name == "manual" && dir.isDirectory) {
                    dir.listFiles()?.forEach { pkgDir ->
                        if (pkgDir.name in protectedStorePackages()) return@forEach
                        pkgDir.listFiles()?.forEach { file ->
                            if (reclaimable(file)) file.delete()
                        }
                        pkgDir.delete()
                    }
                    dir.delete()
                    return@forEach
                }
                val id = dir.name.toLongOrNull() ?: return@forEach
                if (id in busyRepos) return@forEach
                val keep = retained[id]
                dir.listFiles()?.forEach { file ->
                    if (reclaimable(file) && file.name != keep) file.delete()
                }
                if (id !in retained) dir.delete() // Succeeds only when empty.
            }
            if (!isSelfUpdateBusy()) {
                updatesDir.listFiles()?.forEach { file ->
                    if (reclaimable(file) && file.name != restored.downloadedSelfUpdate?.fileName) {
                        file.delete()
                    }
                }
            }
        }
        cleanExpiredShares(context)
        cleanExpiredPreviewApks(context)
        cleanStaleCacheTempFiles(startedAt)
    }

    private fun cleanStaleCacheTempFiles(startedAt: Long) {
        for (dir in sequenceOf(discoverDir, readmeDir, translationsDir)) {
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.isTempFile() && file.lastModified() < startedAt) {
                    file.delete()
                }
            }
        }
        context.cacheDir.listFiles()?.forEach { entry ->
            if (entry.lastModified() >= startedAt) return@forEach
            if (entry.isFile && entry.name.startsWith("inspect_apk_") && entry.name.endsWith(".apk")) {
                entry.delete()
            } else if (entry.isDirectory && entry.name.startsWith("bundle-install-")) {
                entry.deleteRecursively()
            }
        }
        val rulesStaging = File(File(context.filesDir, "inspect_rules"), "staging")
        if (rulesStaging.isDirectory && rulesStaging.lastModified() < startedAt) {
            rulesStaging.deleteRecursively()
        }
    }

    private fun File.isDownloadPart(): Boolean = name.endsWith(".part") || name.substringAfterLast(".part-", "").toLongOrNull() != null

    private fun File.isTempFile(): Boolean = name.endsWith(".tmp")

    private fun File.isLockFile(): Boolean = name.equals("lock", ignoreCase = true) || name.endsWith(".lock", ignoreCase = true)

    companion object {
        const val PREVIEW_APKS_DIR = "preview_apks"
        private const val ACTIVE_TEMP_GRACE_MS = 10L * 60L * 1000L
        private const val CLOCK_GRANULARITY_MARGIN_MS = 2_000L

        private fun cleanExpiredShares(context: Context) {
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
            File(context.cacheDir, "shares").listFiles()?.forEach {
                if (it.isFile && it.lastModified() < cutoff) it.delete()
            }
        }

        private fun cleanExpiredPreviewApks(context: Context) {
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
            val root = File(context.cacheDir, PREVIEW_APKS_DIR)
            if (!root.exists()) return
            for (entry in root.walkBottomUp()) {
                if (entry == root) continue
                if (entry.isDirectory) {
                    entry.delete()
                } else if (entry.isFile && entry.lastModified() < cutoff) {
                    entry.delete()
                }
            }
        }

        internal fun createShareFile(context: Context, backup: Boolean): File {
            val dir = File(context.cacheDir, "shares").apply { mkdirs() }
            cleanExpiredShares(context)
            return if (backup) File.createTempFile("CandyTick-backup-", ".json", dir)
                else File.createTempFile("CandyTick-crash-", ".txt", dir)
        }
    }
}
