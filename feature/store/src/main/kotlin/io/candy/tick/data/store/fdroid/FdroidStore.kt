package io.candy.tick.data.store.fdroid

import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.model.FdroidMirror
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreDownloadSpec
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreQueryResult
import io.candy.tick.data.store.StoreQuerySpeed
import io.candy.tick.data.store.StoreSource
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * F-Droid / IzzyOnDroid 适配器：
 * 下载并按 ETag / Last-Modified 缓存 index-v2.json 到私有缓存目录，流式扫描本机已装包。
 */
class FdroidStore(
    override val id: String,
    private val cacheDir: File,
    private val mirrorProvider: () -> FdroidMirror = { FdroidMirror.TUNA },
    httpClient: OkHttpClient? = null,
) : StoreSource {
    override val speed: StoreQuerySpeed = StoreQuerySpeed.LOCAL_INDEX

    private data class IndexRevision(
        val base: String,
        val etag: String,
        val lastModified: String,
        val length: Long,
        val modified: Long,
    )
    private data class ParsedIndex(
        val revision: IndexRevision,
        val installedBuilds: Map<String, Pair<Long, String>>,
        val result: StoreQueryResult,
    )

    private val syncMutex = Mutex()
    @Volatile
    private var lastScan: ParsedIndex? = null

    override fun clearMemoryCache() {
        lastScan = null
    }

    override suspend fun clearDiskCache(): Long = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        syncMutex.withLock {
            lastScan = null
            val dir = File(cacheDir, "store-index/$id")
            if (!dir.exists()) return@withLock 0L
            var freed = 0L
            for (entry in dir.walkBottomUp()) {
                if (entry == dir) continue
                if (entry.isDirectory) {
                    entry.delete()
                } else if (entry.isFile && !entry.name.endsWith(".tmp") && !entry.name.endsWith(".part")) {
                    val len = entry.length()
                    if (entry.delete()) freed += len
                }
            }
            freed
        }
    }
    private val indexClient = httpClient ?: StoreHttp.client.newBuilder()
        .readTimeout(90L, TimeUnit.SECONDS)
        .callTimeout(300L, TimeUnit.SECONDS)
        .build()

    override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> = checkBatch(apps).updates

    override suspend fun checkBatch(apps: List<LocalInstalledApp>): StoreQueryResult {
        if (apps.isEmpty()) return StoreQueryResult(emptyMap())
        val repoBase = FdroidProtocol.repoBaseUrl(id, mirrorProvider())
        val installed = apps.associateBy { it.packageName }
        return syncMutex.withLock { readIndex(repoBase, installed) }
    }

    override suspend fun fetchLatest(app: LocalInstalledApp): StoreQueryResult {
        val repoBase = FdroidProtocol.repoBaseUrl(id, mirrorProvider())
        val dir = File(cacheDir, "store-index/$id")
        val indexFile = File(dir, "index-v2.json")
        val urlFile = File(dir, "index-v2.url")
        val probe = app.copy(versionCode = 0L)
        val probeMap = mapOf(probe.packageName to probe)
        return syncMutex.withLock {
            val sameBase = urlFile.isFile && runCatching { urlFile.readText().trim() == repoBase }.getOrDefault(false)
            if (sameBase && indexFile.isFile) {
                val cached = runCatching {
                    val unconfirmed = mutableSetOf<String>()
                    val updates = indexFile.inputStream().use {
                        FdroidProtocol.scanUpdates(it, id, repoBase, probeMap, unconfirmed = unconfirmed)
                    }
                    StoreQueryResult(updates, unconfirmed, error = "InvalidIndexEntry".takeIf { unconfirmed.isNotEmpty() })
                }.getOrNull()
                if (cached != null) return@withLock cached
                indexFile.delete()
            }
            readIndex(repoBase, probeMap, rememberScan = false)
        }
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        val previousBase = FdroidMirror.entries.map { FdroidProtocol.repoBaseUrl(id, it) }
            .firstOrNull { release.downloadUrl.startsWith("$it/") } ?: throw SourceException(SourceError.NotFound)
        val currentBase = FdroidProtocol.repoBaseUrl(id, mirrorProvider())
        return StoreDownloadSpec(
            url = currentBase + release.downloadUrl.removePrefix(previousBase),
            sizeBytes = release.sizeBytes,
            exactSizeBytes = release.exactSizeBytes,
            expectedHash = FdroidProtocol.expectedSha256(release.checksum) ?: throw SourceException(SourceError.NotFound),
            headers = mapOf("User-Agent" to "CandyTick"),
        )
    }

    private suspend fun readIndex(
        repoBase: String,
        apps: Map<String, LocalInstalledApp>,
        rememberScan: Boolean = true,
    ): StoreQueryResult {
        val dir = File(cacheDir, "store-index/$id").apply { mkdirs() }
        val indexFile = File(dir, "index-v2.json")
        val etagFile = File(dir, "index-v2.etag")
        val lastModifiedFile = File(dir, "index-v2.last-modified")
        val urlFile = File(dir, "index-v2.url")
        val sameBase = urlFile.isFile && runCatching { urlFile.readText().trim() == repoBase }.getOrDefault(false)
        val savedEtag = if (sameBase && indexFile.isFile && etagFile.isFile) {
            runCatching { etagFile.readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
        } else null
        val savedLastModified = if (sameBase && indexFile.isFile && lastModifiedFile.isFile) {
            runCatching { lastModifiedFile.readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
        } else null
        val hasValidator = savedEtag != null || savedLastModified != null
        if (!hasValidator) lastScan = null

        fun revision(etag: String, lastModified: String) =
            IndexRevision(repoBase, etag, lastModified, indexFile.length(), indexFile.lastModified())

        fun remember(etag: String?, lastModified: String?, result: StoreQueryResult): StoreQueryResult {
            if (!rememberScan) return result
            val tag = etag?.trim().orEmpty()
            val mod = lastModified?.trim().orEmpty()
            lastScan = if (tag.isNotBlank() || mod.isNotBlank()) {
                ParsedIndex(revision(tag, mod), apps.mapValues { (_, app) -> app.versionCode to app.signatureSha256 }, result)
            } else null
            return result
        }

        fun scan(file: File): StoreQueryResult {
            val unconfirmed = mutableSetOf<String>()
            val updates = file.inputStream().use { FdroidProtocol.scanUpdates(it, id, repoBase, apps, unconfirmed = unconfirmed) }
            return StoreQueryResult(updates, unconfirmed, error = "InvalidIndexEntry".takeIf { unconfirmed.isNotEmpty() })
        }
        suspend fun fetch(etag: String?, lastModified: String?): StoreQueryResult? {
            val request = Request.Builder().url(FdroidProtocol.indexUrl(repoBase)).header("User-Agent", "CandyTick")
                .apply {
                    if (etag != null) header("If-None-Match", etag)
                    if (lastModified != null) header("If-Modified-Since", lastModified)
                }.build()
            val part = File.createTempFile("index-v2-", ".part", dir)
            try {
                val validators = StoreHttp.executeBlocking(request, indexClient) { response ->
                    if (response.code == 304 && (etag != null || lastModified != null)) return@executeBlocking null
                    if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
                    response.body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            var written = 0L
                            val maxIndexBytes = 256L * 1024 * 1024
                            while (true) {
                                val read = input.read(buf)
                                if (read < 0) break
                                written += read
                                if (written > maxIndexBytes) {
                                    throw SourceException(SourceError.NetworkUnreachable, detailCode = "INDEX_TOO_LARGE")
                                }
                                output.write(buf, 0, read)
                            }
                        }
                    }
                    response.header("ETag").orEmpty() to response.header("Last-Modified").orEmpty()
                } ?: return null
                val (newEtag, newLastModified) = validators
                val result = scan(part)
                currentCoroutineContext().ensureActive()
                // With no validators after a crash the next request must fetch a full index.
                if (etagFile.exists() && !etagFile.delete() && etagFile.exists()) {
                    throw java.io.IOException("Failed to remove stale etag file")
                }
                if (lastModifiedFile.exists() && !lastModifiedFile.delete() && lastModifiedFile.exists()) {
                    throw java.io.IOException("Failed to remove stale lastModified file")
                }
                io.candy.tick.core.data.AtomicFiles.moveReplacing(part, indexFile)
                urlFile.writeText(repoBase)
                if (newEtag.isNotBlank()) etagFile.writeText(newEtag)
                if (newLastModified.isNotBlank()) lastModifiedFile.writeText(newLastModified)
                return remember(newEtag, newLastModified, result)
            } finally {
                part.delete()
            }
        }
        val fetched = try {
            fetch(savedEtag, savedLastModified)
        } catch (e: SourceException) {
            // 网络超时/不可达且本地存在同源完整索引缓存时，优雅降级扫描本地缓存而非整源失败
            if (sameBase && indexFile.isFile && e.detailCode != "INDEX_TOO_LARGE" &&
                (e.error == SourceError.Timeout || e.error == SourceError.NetworkUnreachable)
            ) {
                null
            } else {
                throw e
            }
        }
        fetched?.let { return it }
        val previous = lastScan
        if (hasValidator && previous != null &&
            previous.revision == revision(savedEtag.orEmpty(), savedLastModified.orEmpty()) &&
            apps.all { (pkg, app) -> previous.installedBuilds[pkg] == (app.versionCode to app.signatureSha256) }
        ) {
            val cached = previous.result
            val unconfirmed = cached.unconfirmed.intersect(apps.keys)
            return cached.copy(updates = cached.updates.filterKeys { it in apps }, unconfirmed = unconfirmed,
                error = cached.error.takeIf { unconfirmed.isNotEmpty() })
        }
        return try {
            remember(savedEtag, savedLastModified, scan(indexFile))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Old releases could cache a truncated 200 response and then keep receiving 304.
            requireNotNull(fetch(null, null))
        }
    }
}
