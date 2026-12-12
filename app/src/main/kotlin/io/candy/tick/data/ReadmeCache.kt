package io.candy.tick.data

import io.candy.tick.util.runQuietly
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * README Markdown 与 ETag 缓存（纯 JVM 同步 LRU + `cacheDir/readme/` 磁盘持久化）。
 * 磁盘缓存文件纳入 [CacheManager] 统计与清理。
 */
internal class ReadmeCache(private val cacheDir: File?) {

    @Serializable
    private data class DiskEntry(
        val path: String,
        val branch: String,
        val markdown: String,
        val htmlUrl: String,
        val etag: String? = null,
        val fetchedAtMs: Long = 0L,
    ) {
        fun toDocument() = ReadmeDocument(
            path = path,
            branch = branch,
            markdown = markdown,
            htmlUrl = htmlUrl,
            etag = etag,
        )
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val memoryLock = Any()
    private val writeCounter = AtomicInteger(0)
    private val memory = object : LinkedHashMap<String, ReadmeDocument>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ReadmeDocument>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }

    private fun key(repoId: Long, branch: String?, path: String?): String =
        "$repoId|${branch.orEmpty()}|${path.orEmpty()}"

    private fun diskFile(cacheKey: String): File? {
        val root = cacheDir ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(cacheKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return File(File(root, DIR_NAME), "$digest.json")
    }

    fun peek(repoId: Long, branch: String?, path: String?): ReadmeDocument? =
        synchronized(memoryLock) { memory[key(repoId, branch, path)] }

    suspend fun read(repoId: Long, branch: String?, path: String?): ReadmeDocument? {
        val k = key(repoId, branch, path)
        synchronized(memoryLock) { memory[k] }?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = diskFile(k) ?: return@withContext null
            if (!file.isFile) return@withContext null
            val parsed = runCatching {
                json.decodeFromString<DiskEntry>(file.readText(Charsets.UTF_8)).toDocument()
            }.getOrNull()
            if (parsed == null) {
                runQuietly { file.delete() }
                null
            } else {
                val now = System.currentTimeMillis()
                if (now - file.lastModified() >= TOUCH_INTERVAL_MS) {
                    runQuietly { file.setLastModified(now) }
                }
                synchronized(memoryLock) { memory[k] = parsed }
                parsed
            }
        }
    }

    suspend fun write(repoId: Long, branch: String?, path: String?, doc: ReadmeDocument) {
        val k = key(repoId, branch, path)
        synchronized(memoryLock) { memory[k] = doc }
        withContext(Dispatchers.IO) {
            val file = diskFile(k) ?: return@withContext
            var tmp: File? = null
            runQuietly {
                file.parentFile?.mkdirs()
                tmp = File(file.parentFile, "${file.name}.${System.nanoTime()}.tmp")
                val entry = DiskEntry(
                    path = doc.path,
                    branch = doc.branch,
                    markdown = doc.markdown,
                    htmlUrl = doc.htmlUrl,
                    etag = doc.etag,
                    fetchedAtMs = System.currentTimeMillis(),
                )
                tmp.writeText(json.encodeToString(DiskEntry.serializer(), entry), Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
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
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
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

    suspend fun evict(repoId: Long, branch: String?, path: String?) {
        val k = key(repoId, branch, path)
        synchronized(memoryLock) { memory.remove(k) }
        withContext(Dispatchers.IO) {
            diskFile(k)?.let { file -> runCatching { if (file.exists()) file.delete() } }
        }
    }

    fun clearMemory() {
        synchronized(memoryLock) { memory.clear() }
    }

    companion object {
        const val DIR_NAME = "readme"
        private const val MAX_MEMORY_ENTRIES = 12
        internal const val MAX_DISK_ENTRIES = 60
        internal const val MAX_DISK_BYTES = 8L * 1024L * 1024L
        private const val PRUNE_EVERY_WRITES = 10
        private const val TOUCH_INTERVAL_MS = 10L * 60L * 1000L
    }
}
