package io.candy.tick.data.translation

import io.candy.tick.util.runQuietly
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 译文两级缓存（纯 JVM 同步 LRU + `cacheDir/translations/` 磁盘持久化）。
 * 按 `(targetLang, model, sourceText)` 哈希落盘，同一篇 README / 更新日志只消费一次 Token；
 * 磁盘目录受最大条目数与总体积双重上限保护，并纳入 [io.candy.tick.data.CacheManager] 统一清理。
 */
internal class TranslationCache(private val cacheDir: File?) {

    private val lock = Any()
    private val writeCounter = AtomicInteger(0)
    private val memory = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }

    private fun digestKey(targetLang: String, model: String, source: String): String {
        val raw = "$targetLang|$model|$source"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val chars = CharArray(32)
        for (i in 0 until 16) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX[v ushr 4]
            chars[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(chars)
    }

    private fun diskFile(hash: String): File? {
        val root = cacheDir ?: return null
        return File(File(root, DIR_NAME), "$hash.txt")
    }

    fun peek(targetLang: String, model: String, source: String): String? =
        synchronized(lock) { memory[digestKey(targetLang, model, source)] }

    suspend fun get(targetLang: String, model: String, source: String): String? {
        val hash = digestKey(targetLang, model, source)
        synchronized(lock) { memory[hash] }?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = diskFile(hash) ?: return@withContext null
            if (!file.isFile) return@withContext null
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotEmpty() }
            if (text != null) {
                val now = System.currentTimeMillis()
                if (now - file.lastModified() >= TOUCH_INTERVAL_MS) {
                    runQuietly { file.setLastModified(now) }
                }
                synchronized(lock) { memory[hash] = text }
            }
            text
        }
    }

    suspend fun put(targetLang: String, model: String, source: String, translated: String) {
        if (translated.isBlank()) return
        val hash = digestKey(targetLang, model, source)
        synchronized(lock) { memory[hash] = translated }
        withContext(Dispatchers.IO) {
            val file = diskFile(hash) ?: return@withContext
            var tmp: File? = null
            runQuietly {
                file.parentFile?.mkdirs()
                tmp = File(file.parentFile, "${file.name}.${System.nanoTime()}.tmp")
                tmp.writeText(translated, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(translated, Charsets.UTF_8)
                }
            }
            tmp?.let { if (it.exists()) runQuietly { it.delete() } }
            val count = writeCounter.incrementAndGet()
            if (count == 1 || count % PRUNE_EVERY_WRITES == 0) {
                pruneDiskIfNeeded(file.parentFile)
            }
        }
    }

    private fun pruneDiskIfNeeded(dir: File?) {
        if (dir == null || !dir.isDirectory) return
        val staleBefore = System.currentTimeMillis() - STALE_TMP_MS
        dir.listFiles { f -> f.isFile && f.name.endsWith(".tmp") && f.lastModified() < staleBefore }
            ?.forEach { runQuietly { it.delete() } }
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") } ?: return
        var totalBytes = files.sumOf { it.length() }
        if (files.size <= MAX_DISK_ENTRIES && totalBytes <= MAX_DISK_BYTES) return
        val sorted = files.sortedBy { it.lastModified() }
        var remaining = sorted.size
        for (file in sorted) {
            if (remaining <= MAX_DISK_ENTRIES && totalBytes <= MAX_DISK_BYTES) break
            val len = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                remaining--
                totalBytes = (totalBytes - len).coerceAtLeast(0L)
            }
        }
    }

    fun clearMemory() {
        synchronized(lock) { memory.clear() }
    }

    companion object {
        const val DIR_NAME = "translations"
        private const val MAX_MEMORY_ENTRIES = 400
        internal const val MAX_DISK_ENTRIES = 500
        internal const val MAX_DISK_BYTES = 4L * 1024L * 1024L
        private const val PRUNE_EVERY_WRITES = 20
        private const val STALE_TMP_MS = 5L * 60_000L
        private const val TOUCH_INTERVAL_MS = 10L * 60L * 1000L
        private val HEX = "0123456789abcdef".toCharArray()
    }
}
