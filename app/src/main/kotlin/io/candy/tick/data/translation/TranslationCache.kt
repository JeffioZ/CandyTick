package io.candy.tick.data.translation

import io.candy.tick.core.data.TwoTierDiskCache
import java.io.File

/**
 * 译文两级缓存（纯 JVM 同步 LRU + `cacheDir/translations/` 磁盘持久化）。
 * 按 `(targetLang, model, sourceText)` 哈希落盘，同一篇 README / 更新日志只消费一次 Token；
 * 磁盘目录受最大条目数与总体积双重上限保护，并纳入 [io.candy.tick.data.CacheManager] 统一清理。
 */
internal class TranslationCache(cacheDir: File?) {

    private val store = TwoTierDiskCache<String>(
        cacheDir = cacheDir,
        dirName = DIR_NAME,
        fileExtension = "txt",
        maxMemoryEntries = MAX_MEMORY_ENTRIES,
        maxMemoryWeight = MAX_MEMORY_CHARS,
        maxDiskEntries = MAX_DISK_ENTRIES,
        maxDiskBytes = MAX_DISK_BYTES,
        pruneEveryWrites = PRUNE_EVERY_WRITES,
        weightOf = { it.length.toLong() },
        decode = { input -> input.readBytes().toString(Charsets.UTF_8).takeIf { it.isNotEmpty() } },
        encode = { text, output -> output.write(text.toByteArray(Charsets.UTF_8)) },
    )

    private fun digestKey(targetLang: String, model: String, source: String): String =
        store.hashKey("$targetLang|$model|$source")

    fun peek(targetLang: String, model: String, source: String): String? =
        store.peekByHash(digestKey(targetLang, model, source))

    suspend fun get(targetLang: String, model: String, source: String): String? =
        store.getByHash(digestKey(targetLang, model, source))

    suspend fun put(targetLang: String, model: String, source: String, translated: String) {
        if (translated.isBlank()) return
        store.putByHash(digestKey(targetLang, model, source), translated)
    }

    fun clearMemory() = store.clearMemory()

    companion object {
        const val DIR_NAME = "translations"
        private const val MAX_MEMORY_ENTRIES = 400
        private const val MAX_MEMORY_CHARS = 2_000_000L
        internal const val MAX_DISK_ENTRIES = 500
        internal const val MAX_DISK_BYTES = 4L * 1024L * 1024L
        private const val PRUNE_EVERY_WRITES = 20
    }
}
