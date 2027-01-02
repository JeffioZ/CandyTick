package io.candy.tick.core.data

import io.candy.tick.util.HexEncoding
import io.candy.tick.util.runQuietly
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 通用两级 LRU 磁盘缓存（内存 LinkedHashMap LRU + 原子落盘 + 单次 stat 裁剪）。
 * 统一服务于 `ReadmeCache` 与 `TranslationCache`，消除重复实现并修复掉电截断与 O(N log N) stat 抖动。
 */
class TwoTierDiskCache<V : Any>(
    private val cacheDir: File?,
    private val dirName: String,
    private val fileExtension: String,
    private val maxMemoryEntries: Int,
    private val maxMemoryWeight: Long = Long.MAX_VALUE,
    private val maxDiskEntries: Int,
    private val maxDiskBytes: Long,
    private val pruneEveryWrites: Int = 10,
    private val syncDisk: Boolean = false,
    private val weightOf: (V) -> Long = { 1L },
    private val decode: (InputStream) -> V?,
    private val encode: (V, OutputStream) -> Unit,
) {
    private val lock = Any()
    private val pruneMutex = Mutex()
    private val writeCounter = AtomicInteger(0)
    private var memoryWeight = 0L
    private var mutationSeq = 0L
    private val pendingDiskSeq = HashMap<String, Long>()
    private val diskStripes = Array(DISK_LOCK_STRIPES) { Mutex() }
    private val memory = LinkedHashMap<String, V>(minOf(maxMemoryEntries, 64).coerceAtLeast(16), 0.75f, true)

    private fun stripeFor(hashedKey: String): Mutex =
        diskStripes[(hashedKey.hashCode() and 0x7FFF_FFFF) % DISK_LOCK_STRIPES]

    fun hashKey(rawKey: String): String = HexEncoding.sha256Hex(rawKey, maxBytes = 16)

    private fun diskFile(hashedKey: String): File? {
        val root = cacheDir ?: return null
        return File(File(root, dirName), "$hashedKey.$fileExtension")
    }

    private fun putMemoryLocked(key: String, value: V) {
        val prev = memory.put(key, value)
        if (prev != null) memoryWeight -= weightOf(prev)
        memoryWeight += weightOf(value)
        val iter = memory.entries.iterator()
        while ((memory.size > maxMemoryEntries || memoryWeight > maxMemoryWeight) && iter.hasNext()) {
            val eldest = iter.next()
            if (eldest.key == key && memory.size == 1) break
            memoryWeight -= weightOf(eldest.value)
            iter.remove()
        }
    }

    fun peekByHash(hashedKey: String): V? = synchronized(lock) { memory[hashedKey] }

    suspend fun getByHash(hashedKey: String): V? {
        val seqAtStart: Long
        synchronized(lock) {
            memory[hashedKey]?.let { return it }
            seqAtStart = mutationSeq
        }
        return withContext(Dispatchers.IO) {
            val file = diskFile(hashedKey) ?: return@withContext null
            if (!file.isFile) return@withContext null
            var deleteCorrupt = false
            val parsed = try {
                file.inputStream().buffered().use(decode).also {
                    if (it == null) deleteCorrupt = true
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: IOException) {
                // Transient I/O failure: do not destroy potentially valid cache file
                null
            } catch (_: Exception) {
                deleteCorrupt = true
                null
            }
            if (parsed == null) {
                if (deleteCorrupt) runQuietly { file.delete() }
                null
            } else {
                val now = System.currentTimeMillis()
                if (now - file.lastModified() >= TOUCH_INTERVAL_MS) {
                    runQuietly { file.setLastModified(now) }
                }
                synchronized(lock) {
                    // Only populate memory if no put/evict/clear raced while reading from disk
                    if (mutationSeq == seqAtStart) {
                        putMemoryLocked(hashedKey, parsed)
                    }
                }
                parsed
            }
        }
    }

    suspend fun putByHash(hashedKey: String, value: V) {
        val mySeq: Long
        synchronized(lock) {
            mySeq = ++mutationSeq
            pendingDiskSeq[hashedKey] = mySeq
            putMemoryLocked(hashedKey, value)
        }
        try {
            withContext(Dispatchers.IO) {
                var writtenFile: File? = null
                stripeFor(hashedKey).withLock {
                    val stillCurrent = synchronized(lock) { pendingDiskSeq[hashedKey] == mySeq }
                    if (!stillCurrent) return@withLock
                    val file = diskFile(hashedKey)
                    if (file != null) {
                        runQuietly {
                            AtomicFiles.writeAtomically(file, sync = syncDisk, uniqueTemp = true) { out ->
                                val buffered = out.buffered()
                                encode(value, buffered)
                                buffered.flush()
                            }
                        }
                        writtenFile = file
                    }
                }
                val file = writtenFile
                if (file != null) {
                    val count = writeCounter.incrementAndGet()
                    if (count == 1 || count % pruneEveryWrites == 0) {
                        pruneDiskIfNeeded(file.parentFile, keepName = file.name)
                    }
                }
            }
        } finally {
            synchronized(lock) {
                if (pendingDiskSeq[hashedKey] == mySeq) pendingDiskSeq.remove(hashedKey)
            }
        }
    }

    suspend fun evictByHash(hashedKey: String) {
        val mySeq: Long
        synchronized(lock) {
            mySeq = ++mutationSeq
            pendingDiskSeq[hashedKey] = mySeq
            memory.remove(hashedKey)?.let { memoryWeight -= weightOf(it) }
        }
        try {
            withContext(Dispatchers.IO) {
                stripeFor(hashedKey).withLock {
                    val stillCurrent = synchronized(lock) { pendingDiskSeq[hashedKey] == mySeq }
                    if (!stillCurrent) return@withLock
                    diskFile(hashedKey)?.let { file -> runQuietly { if (file.exists()) file.delete() } }
                }
            }
        } finally {
            synchronized(lock) {
                if (pendingDiskSeq[hashedKey] == mySeq) pendingDiskSeq.remove(hashedKey)
            }
        }
    }

    fun clearMemory() {
        synchronized(lock) {
            mutationSeq++
            memory.clear()
            memoryWeight = 0L
        }
    }

    private fun pruneDiskIfNeeded(dir: File?, keepName: String? = null) {
        if (dir == null || !dir.isDirectory) return
        if (!pruneMutex.tryLock()) return
        try {
            val now = System.currentTimeMillis()
            val staleBefore = now - STALE_TMP_MS
            val suffix = ".$fileExtension"
            val entries = ArrayList<Triple<File, Long, Long>>()
            var totalBytes = 0L
            dir.listFiles()?.forEach { f ->
                if (!f.isFile) return@forEach
                val name = f.name
                when {
                    name.endsWith(".tmp") -> if (f.lastModified() < staleBefore) runQuietly { f.delete() }
                    name.endsWith(suffix) -> {
                        val len = f.length()
                        totalBytes += len
                        entries.add(Triple(f, len, f.lastModified()))
                    }
                }
            }
            if (entries.size <= maxDiskEntries && totalBytes <= maxDiskBytes) return
            entries.sortBy { it.third }
            var remaining = entries.size
            for ((file, len, _) in entries) {
                if (remaining <= maxDiskEntries && totalBytes <= maxDiskBytes) break
                if (file.name == keepName) continue
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    remaining--
                    totalBytes = (totalBytes - len).coerceAtLeast(0L)
                }
            }
        } finally {
            pruneMutex.unlock()
        }
    }

    companion object {
        private const val STALE_TMP_MS = 5L * 60_000L
        private const val TOUCH_INTERVAL_MS = 10L * 60L * 1000L
        private const val DISK_LOCK_STRIPES = 16
    }
}
