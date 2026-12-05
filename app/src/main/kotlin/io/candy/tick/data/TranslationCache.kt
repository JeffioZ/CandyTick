package io.candy.tick.data

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 译文两级缓存（纯 JVM 同步 LRU + `cacheDir/translations/` 磁盘持久化）。
 * 按 `(targetLang, model, sourceText)` 哈希落盘，同一篇 README / 更新日志只消费一次 Token；
 * 磁盘文件纳入 [CacheManager] 统一清理。
 */
internal class TranslationCache(private val cacheDir: File?) {

    private val lock = Any()
    private val memory = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }

    private fun digestKey(targetLang: String, model: String, source: String): String {
        val raw = "$targetLang|$model|$source"
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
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
            runCatching {
                file.parentFile?.mkdirs()
                tmp = File(file.parentFile, "${file.name}.${System.nanoTime()}.tmp")
                tmp.writeText(translated, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(translated, Charsets.UTF_8)
                }
            }
            tmp?.let { if (it.exists()) runCatching { it.delete() } }
        }
    }

    fun clearMemory() {
        synchronized(lock) { memory.clear() }
    }

    companion object {
        const val DIR_NAME = "translations"
        private const val MAX_MEMORY_ENTRIES = 400
    }
}
