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
class CacheManager(private val context: Context, private val protectedStorePackages: () -> Set<String> = { emptySet() }) {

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
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "crash.log")

    /** Use the files counted in this scan for APKs; rebuildable cache dirs are swept live on clean. */
    internal fun scan(): CacheInfo {
        val storeRoot = File(apksRoot, "store")
        val manualRoot = File(apksRoot, "manual")
        val busy = protectedStorePackages()
        var apkBytes = 0L
        var otherBytes = 0L
        val apkFiles = buildList {
            for (file in sequenceOf(apksRoot, previewApksDir, updatesDir).flatMap { it.walkTopDown() }) {
                if (!file.isFile || file.isDownloadPart()) continue
                val pkg = file.parentFile?.takeIf { it.parentFile == storeRoot || it.parentFile == manualRoot }?.name
                val scanned = when {
                    pkg == null -> ScannedFile(file)
                    pkg in busy -> null
                    else -> ScannedFile(file) { pkg in protectedStorePackages() }
                } ?: continue
                add(scanned)
                apkBytes += scanned.bytes
            }
        }
        for (file in otherCacheDirs().flatMap { it.walkTopDown() }) {
            if (!file.isFile || file.isDownloadPart() || file.isLockFile() || file.isTempFile()) continue
            otherBytes += file.length()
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

    /**
     * 可重建缓存不做 mtime/size 校验、直接现场遍历删除：
     * 图片/磁盘缓存后台线程在 scan() 与 clean() 之间可能刷写索引，
     * 若沿用 APK 的快照校验会跳过这些文件导致第一次清理后仍残留缓存。
     * 仍跳过 .part 临时文件与 .lock 锁文件，并顺手回收空子目录。
     */
    private fun cleanOtherCacheDirs(): Long {
        var freed = 0L
        for (root in otherCacheDirs()) {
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
        return freed
    }

    internal fun crashLogBytes(): Long = crashLogFile.takeIf { it.isFile }?.length() ?: 0L

    internal fun readCrashLog(): String? =
        runCatching { crashLogFile.takeIf { it.isFile && it.length() > 0 }?.readText() }.getOrNull()

    internal fun clearCrashLog(): Boolean =
        runCatching { !crashLogFile.exists() || crashLogFile.delete() }.getOrDefault(false)

    /**
     * Use the restored snapshot to reclaim files left by earlier processes.
     * Current-process downloads may already be running when this scan reaches their directory.
     */
    fun cleanStaleFiles(restored: AppState, corruptReset: Boolean = false) {
        val marker = File(context.noBackupFilesDir, AppStateStore.RECOVERY_MARKER)
        val recoveryTime = marker.takeIf { it.isFile }?.lastModified()
        val startedAt = System.currentTimeMillis() -
            (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime())
        if (!corruptReset) {
            fun reclaimable(file: File): Boolean = file.isFile && file.lastModified() < startedAt &&
                (recoveryTime == null || file.isDownloadPart() || file.lastModified() > recoveryTime)
            val retained = restored.repos.associate { it.id to it.downloadedApk?.fileName }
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
                val keep = retained[id]
                dir.listFiles()?.forEach { file ->
                    if (reclaimable(file) && file.name != keep) file.delete()
                }
                if (id !in retained) dir.delete() // Succeeds only when empty.
            }
            updatesDir.listFiles()?.forEach { file ->
                if (reclaimable(file) && file.name != restored.downloadedSelfUpdate?.fileName) {
                    file.delete()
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
    }

    private fun File.isDownloadPart(): Boolean = name.endsWith(".part") || name.substringAfterLast(".part-", "").toLongOrNull() != null

    private fun File.isTempFile(): Boolean = name.endsWith(".tmp")

    private fun File.isLockFile(): Boolean = name.equals("lock", ignoreCase = true) || name.endsWith(".lock", ignoreCase = true)

    companion object {
        const val PREVIEW_APKS_DIR = "preview_apks"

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
