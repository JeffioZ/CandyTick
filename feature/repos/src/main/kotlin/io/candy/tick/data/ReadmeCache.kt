package io.candy.tick.data

import io.candy.tick.core.data.TwoTierDiskCache
import java.io.File
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/**
 * README Markdown 与 ETag 缓存（纯 JVM 同步 LRU + `cacheDir/readme/` 磁盘持久化）。
 * 磁盘缓存文件纳入 [CacheManager] 统计与清理。
 */
@OptIn(ExperimentalSerializationApi::class)
class ReadmeCache(cacheDir: File?) {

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

    private val store = TwoTierDiskCache<ReadmeDocument>(
        cacheDir = cacheDir,
        dirName = DIR_NAME,
        fileExtension = "json",
        maxMemoryEntries = MAX_MEMORY_ENTRIES,
        maxDiskEntries = MAX_DISK_ENTRIES,
        maxDiskBytes = MAX_DISK_BYTES,
        pruneEveryWrites = PRUNE_EVERY_WRITES,
        decode = { input -> AppJson.EncodeDefaults.decodeFromStream<DiskEntry>(input).toDocument() },
        encode = { doc, output ->
            val entry = DiskEntry(
                path = doc.path,
                branch = doc.branch,
                markdown = doc.markdown,
                htmlUrl = doc.htmlUrl,
                etag = doc.etag,
                fetchedAtMs = System.currentTimeMillis(),
            )
            AppJson.EncodeDefaults.encodeToStream(DiskEntry.serializer(), entry, output)
        },
    )

    private fun hashedKey(repoId: Long, branch: String?, path: String?): String =
        store.hashKey("$repoId|${branch.orEmpty()}|${path.orEmpty()}")

    fun peek(repoId: Long, branch: String?, path: String?): ReadmeDocument? =
        store.peekByHash(hashedKey(repoId, branch, path))

    suspend fun read(repoId: Long, branch: String?, path: String?): ReadmeDocument? =
        store.getByHash(hashedKey(repoId, branch, path))

    suspend fun write(repoId: Long, branch: String?, path: String?, doc: ReadmeDocument) =
        store.putByHash(hashedKey(repoId, branch, path), doc)

    suspend fun evict(repoId: Long, branch: String?, path: String?) =
        store.evictByHash(hashedKey(repoId, branch, path))

    fun clearMemory() = store.clearMemory()

    companion object {
        const val DIR_NAME = "readme"
        private const val MAX_MEMORY_ENTRIES = 12
        const val MAX_DISK_ENTRIES = 60
        const val MAX_DISK_BYTES = 8L * 1024L * 1024L
        private const val PRUNE_EVERY_WRITES = 10
    }
}
