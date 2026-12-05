package io.candy.tick.data

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * README HTML 与 ETag 缓存（纯 JVM 同步 LRU + `cacheDir/readme/` 磁盘持久化）。
 * 磁盘缓存文件纳入 [CacheManager] 统计与清理。
 */
internal class ReadmeCache(private val cacheDir: File?) {

    @Serializable
    private data class DiskEntry(
        val path: String,
        val branch: String,
        val html: String,
        val htmlUrl: String,
        val etag: String? = null,
        val fetchedAtMs: Long = 0L,
    ) {
        fun toDocument() = ReadmeDocument(
            path = path,
            branch = branch,
            html = html,
            htmlUrl = htmlUrl,
            etag = etag,
        )
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val memoryLock = Any()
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
                runCatching { file.delete() }
                null
            } else {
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
            runCatching {
                file.parentFile?.mkdirs()
                tmp = File(file.parentFile, "${file.name}.${System.nanoTime()}.tmp")
                val entry = DiskEntry(
                    path = doc.path,
                    branch = doc.branch,
                    html = doc.html,
                    htmlUrl = doc.htmlUrl,
                    etag = doc.etag,
                    fetchedAtMs = System.currentTimeMillis(),
                )
                tmp.writeText(json.encodeToString(DiskEntry.serializer(), entry), Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                }
            }
            tmp?.let { if (it.exists()) runCatching { it.delete() } }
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
    }
}
