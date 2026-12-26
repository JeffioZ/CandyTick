package io.candy.tick.data

import io.candy.tick.data.model.DiscoverCacheCodec
import io.candy.tick.data.model.DiscoverCategory
import io.candy.tick.data.model.DiscoverResult
import io.candy.tick.util.runQuietly
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 热门发现与随机推荐池缓存仓库（从 RepoRepository.kt 拆离）：
 * 维护内存 + 磁盘 4 小时 TTL 缓存与限流/离线优雅降级。
 */
internal class DiscoverCacheStore(
    private val cacheDir: File,
    private val providerLookup: (String) -> SourceProvider,
) {
    private val discoverMemory = ConcurrentHashMap<DiscoverCategory, Pair<Long, List<RepoInfo>>>()
    private val discoverRandomMemory = ConcurrentHashMap<DiscoverCategory, Pair<Long, List<RepoInfo>>>()

    fun clearMemory() {
        discoverMemory.clear()
        discoverRandomMemory.clear()
    }

    fun cachedDiscoverIfFresh(
        category: DiscoverCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): List<RepoInfo>? {
        val cached = discoverMemory[category] ?: return null
        return cached.second.take(RepoRepository.DISCOVER_PAGE_SIZE)
            .takeIf { (nowEpochMs - cached.first) in 0L until RepoRepository.DISCOVER_CACHE_TTL_MS }
    }

    fun cachedDiscoverRandomPoolIfFresh(
        category: DiscoverCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): List<RepoInfo>? {
        val cached = discoverRandomMemory[category] ?: return null
        return cached.second.takeIf { (nowEpochMs - cached.first) in 0L until RepoRepository.DISCOVER_CACHE_TTL_MS }
    }

    suspend fun readCachedDiscover(
        category: DiscoverCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): RepoRepository.CachedDiscoverSnapshot? {
        val cached = readDiscoverCache(category, randomPool = false) ?: return null
        val items = cached.second.take(RepoRepository.DISCOVER_PAGE_SIZE)
        if (items.isEmpty()) return null
        return RepoRepository.CachedDiscoverSnapshot(
            repositories = items,
            isFresh = (nowEpochMs - cached.first) in 0L until RepoRepository.DISCOVER_CACHE_TTL_MS,
        )
    }

    suspend fun readCachedDiscoverRandomPool(
        category: DiscoverCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): RepoRepository.CachedDiscoverSnapshot? {
        val cached = readDiscoverCache(category, randomPool = true) ?: return null
        if (cached.second.isEmpty()) return null
        return RepoRepository.CachedDiscoverSnapshot(
            repositories = cached.second,
            isFresh = (nowEpochMs - cached.first) in 0L until RepoRepository.DISCOVER_CACHE_TTL_MS,
        )
    }

    suspend fun loadDiscoverRandomPool(
        category: DiscoverCategory,
        forceRefresh: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): DiscoverResult {
        val cached = readDiscoverCache(category, randomPool = true)
        if (!forceRefresh && cached != null && (nowEpochMs - cached.first) in 0L until RepoRepository.DISCOVER_CACHE_TTL_MS) {
            return DiscoverResult(cached.second, isStale = false)
        }
        return try {
            val page = providerLookup(PROVIDER_GITHUB).search(
                query = category.buildRandomPoolQuery(),
                sort = category.randomSort,
                order = category.randomOrder,
                perPage = RepoRepository.DISCOVER_RANDOM_POOL_SIZE,
            )
            writeDiscoverCache(category, nowEpochMs, page.repositories, randomPool = true)
            DiscoverResult(page.repositories, isStale = false)
        } catch (e: SourceException) {
            if (cached != null && cached.second.isNotEmpty()) {
                DiscoverResult(cached.second, isStale = true)
            } else {
                throw e
            }
        }
    }

    suspend fun loadDiscover(
        category: DiscoverCategory,
        forceRefresh: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): DiscoverResult {
        val cached = readDiscoverCache(category, randomPool = false)
        if (!forceRefresh && cached != null && (nowEpochMs - cached.first) in 0L until RepoRepository.DISCOVER_CACHE_TTL_MS) {
            return DiscoverResult(cached.second.take(RepoRepository.DISCOVER_PAGE_SIZE), isStale = false)
        }
        return try {
            val page = providerLookup(PROVIDER_GITHUB).search(
                query = category.buildQuery(),
                sort = category.sort,
                order = category.order,
                perPage = RepoRepository.DISCOVER_PAGE_SIZE,
            )
            val topItems = page.repositories.take(RepoRepository.DISCOVER_PAGE_SIZE)
            writeDiscoverCache(category, nowEpochMs, topItems, randomPool = false)
            DiscoverResult(topItems, isStale = false)
        } catch (e: SourceException) {
            if (cached != null && cached.second.isNotEmpty()) {
                DiscoverResult(cached.second.take(RepoRepository.DISCOVER_PAGE_SIZE), isStale = true)
            } else {
                throw e
            }
        }
    }

    private suspend fun readDiscoverCache(
        category: DiscoverCategory,
        randomPool: Boolean = false,
    ): Pair<Long, List<RepoInfo>>? {
        val memory = if (randomPool) discoverRandomMemory else discoverMemory
        memory[category]?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = discoverCacheFile(category, randomPool)
            if (!file.isFile) return@withContext null
            val parsed = runCatching { DiscoverCacheCodec.decode(file.readText()) }.getOrNull()
            if (parsed == null) {
                runQuietly { file.delete() }
                null
            } else {
                memory[category] = parsed
                parsed
            }
        }
    }

    private suspend fun writeDiscoverCache(
        category: DiscoverCategory,
        fetchedAtEpochMs: Long,
        items: List<RepoInfo>,
        randomPool: Boolean = false,
    ) {
        val memory = if (randomPool) discoverRandomMemory else discoverMemory
        memory[category] = fetchedAtEpochMs to items
        withContext(Dispatchers.IO) {
            var tmp: File? = null
            runQuietly {
                val file = discoverCacheFile(category, randomPool)
                file.parentFile?.mkdirs()
                val tmpFile = File(file.parentFile, "${file.name}.${System.nanoTime()}.tmp")
                tmp = tmpFile
                tmpFile.writeText(DiscoverCacheCodec.encode(fetchedAtEpochMs, items))
                try {
                    java.nio.file.Files.move(
                        tmpFile.toPath(),
                        file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    java.nio.file.Files.move(
                        tmpFile.toPath(),
                        file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            }
            tmp?.let { if (it.exists()) runQuietly { it.delete() } }
        }
    }

    private fun discoverCacheFile(category: DiscoverCategory, randomPool: Boolean = false): File {
        val prefix = if (randomPool) "random_" else ""
        return File(File(cacheDir, "discover"), "$prefix${category.name.lowercase()}.json")
    }
}
