package io.candy.tick.inspect.rules

import io.candy.tick.inspect.CloudLibDetail
import io.candy.tick.inspect.CloudLibDetailEntry
import io.candy.tick.inspect.RuleEntity
import io.candy.tick.inspect.RuleType
import io.candy.tick.inspect.RulesRepo
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class RemoteV5Artifact(
    val path: String,
    val sha256: String,
    val size: Long,
    val schemaVersion: Int,
    val minimumReaderVersion: Int,
)

@Serializable
data class RemoteV5Manifest(
    val schemaVersion: Int,
    val dataVersion: Int,
    val sourceRevision: String,
    val compilerRevision: String = "",
    val contentSha256: String = "",
    val ruleCount: Int,
    val minimumReader: Map<String, Int> = emptyMap(),
    val artifacts: Map<String, RemoteV5Artifact> = emptyMap(),
) {
    fun validatedAndroidArtifact(): RemoteV5Artifact {
        require(schemaVersion == 5 && dataVersion > 0 && ruleCount in 1..200_000) {
            "Unsupported rules manifest schema=$schemaVersion dataVersion=$dataVersion"
        }
        val minReader = minimumReader["android"] ?: 5
        require(minReader <= 5) { "Rules require newer reader version $minReader" }
        val artifact = requireNotNull(artifacts["android"]) { "Missing android artifact" }
        require(artifact.schemaVersion == 5 && artifact.minimumReaderVersion <= 5) {
            "Unsupported android artifact schema"
        }
        require(artifact.path == "releases/$dataVersion/android-v5.zip") {
            "Unexpected artifact path ${artifact.path}"
        }
        require(SHA256_REGEX.matches(artifact.sha256) && artifact.size in 1..MAX_ARCHIVE_BYTES) {
            "Invalid artifact checksum or size"
        }
        return artifact
    }

    companion object {
        private val SHA256_REGEX = Regex("[a-f0-9]{64}")
        const val MAX_ARCHIVE_BYTES = 32L * 1024 * 1024
    }
}

@Serializable
private data class RemoteLibDetailResponse(
    val data: List<RemoteLibDetailLocale> = emptyList(),
    val uuid: String = "",
)

@Serializable
private data class RemoteLibDetailLocale(
    val locale: String = "",
    val data: RemoteLibDetailBody = RemoteLibDetailBody(),
)

@Serializable
private data class RemoteLibDetailBody(
    val label: String = "",
    @SerialName("dev_team") val devTeam: String = "",
    @SerialName("rule_contributors") val ruleContributors: List<String> = emptyList(),
    val description: String = "",
    @SerialName("relative_url") val relativeUrl: String = "",
)

sealed interface RulesSyncResult {
    data object Skipped : RulesSyncResult
    data class UpToDate(val dataVersion: Int) : RulesSyncResult
    data class Updated(val dataVersion: Int, val ruleCount: Int) : RulesSyncResult
    data class Failed(val error: Throwable) : RulesSyncResult
}

sealed interface CloudDetailFetchResult {
    data class Found(val detail: CloudLibDetail) : CloudDetailFetchResult
    data object NotFound : CloudDetailFetchResult
    data class Error(val message: String?) : CloudDetailFetchResult
}

/**
 * LibChecker-Rules v5 cloud updater & v4 cloud library detail fetcher.
 * Uses CandyTick's existing OkHttpClient; never transmits GitHub personal tokens to third-party hosts.
 */
class RulesUpdater(
    private val httpClient: OkHttpClient,
    val rulesDatabase: RulesDatabase,
    val chartRulesStore: ChartRulesStore? = null,
    private val directHttpClient: OkHttpClient = httpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val syncMutex = Mutex()
    private val installMutex = Mutex()
    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val detailCacheLock = Any()
    private val detailCache = object : LinkedHashMap<String, CloudDetailFetchResult>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CloudDetailFetchResult>?): Boolean =
            size > MAX_DETAIL_CACHE_ENTRIES
    }
    @Volatile
    private var cachedRevision: Int = -1

    fun clearDetailCache() {
        synchronized(detailCacheLock) {
            detailCache.clear()
        }
    }

    /**
     * Manual one-tap download/update with automatic primary -> fallback repository failover.
     */
    suspend fun downloadLatest(preferredRepo: RulesRepo): Result<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            _syncing.value = true
            try {
                val alternateRepo = if (preferredRepo == RulesRepo.GITLAB) RulesRepo.GITHUB else RulesRepo.GITLAB
                var lastError: Throwable? = null
                for (repo in listOf(preferredRepo, alternateRepo)) {
                    val manifestRes = fetchManifest(repo)
                    val manifest = manifestRes.getOrNull()
                    if (manifest == null) {
                        lastError = manifestRes.exceptionOrNull()
                        continue
                    }
                    val installRes = downloadAndInstall(repo, manifest)
                    val count = installRes.getOrNull()
                    if (count != null) {
                        syncChartBundleBestEffort(repo, force = true)
                        return@withLock Result.success(manifest.dataVersion to count)
                    }
                    lastError = installRes.exceptionOrNull()
                }
                Result.failure(lastError ?: IllegalStateException("Rules download failed"))
            } finally {
                _syncing.value = false
            }
        }
    }

    /**
     * Silent auto-download (on first use when no local DB exists) & periodic auto-update (every 24h).
     * Automatically falls back to the alternate repository if the primary source fails on first download.
     */
    suspend fun syncIfNeeded(
        preferredRepo: RulesRepo,
        allowAutoUpdate: Boolean,
        wifiOnly: Boolean,
        isUnmeteredNetwork: Boolean,
        lastCheckAt: Long,
        lastAttemptAt: Long,
        onCheckRecorded: (Long) -> Unit,
        onAttemptRecorded: (Long) -> Unit,
    ): RulesSyncResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val now = System.currentTimeMillis()
            val local = rulesDatabase.status()
            val chartMissing = chartRulesStore != null && !chartRulesStore.hasLocalCatalog
            if (local.hasLocalDb) {
                if (!allowAutoUpdate) return@withLock RulesSyncResult.Skipped
                val intervalDue = now - lastCheckAt >= AUTO_UPDATE_INTERVAL_MS
                val chartBootstrapDue = chartMissing && (now - lastAttemptAt >= FIRST_DOWNLOAD_RETRY_BACKOFF_MS)
                if (!intervalDue && !chartBootstrapDue) return@withLock RulesSyncResult.Skipped
                if (wifiOnly && !isUnmeteredNetwork) return@withLock RulesSyncResult.Skipped
                if (!intervalDue && chartBootstrapDue) {
                    onAttemptRecorded(now)
                    syncChartBundleBestEffort(preferredRepo, force = false)
                    return@withLock RulesSyncResult.UpToDate(local.dataVersion)
                }
            } else {
                if (wifiOnly && !isUnmeteredNetwork) return@withLock RulesSyncResult.Skipped
                if (now - lastAttemptAt < FIRST_DOWNLOAD_RETRY_BACKOFF_MS) return@withLock RulesSyncResult.Skipped
            }

            onAttemptRecorded(now)
            _syncing.value = true
            try {
                val alternateRepo = if (preferredRepo == RulesRepo.GITLAB) RulesRepo.GITHUB else RulesRepo.GITLAB
                val candidates = listOf(preferredRepo, alternateRepo)

                var lastError: Throwable? = null
                for (repo in candidates) {
                    val manifestRes = fetchManifest(repo)
                    val manifest = manifestRes.getOrNull()
                    if (manifest == null) {
                        lastError = manifestRes.exceptionOrNull()
                        continue
                    }
                    if (!local.hasLocalDb || manifest.dataVersion > local.dataVersion) {
                        val installRes = downloadAndInstall(repo, manifest)
                        val count = installRes.getOrNull()
                        if (count != null) {
                            syncChartBundleBestEffort(repo, force = false)
                            onCheckRecorded(now)
                            return@withLock RulesSyncResult.Updated(manifest.dataVersion, count)
                        }
                        lastError = installRes.exceptionOrNull()
                    } else {
                        syncChartBundleBestEffort(repo, force = false)
                        onCheckRecorded(now)
                        return@withLock RulesSyncResult.UpToDate(local.dataVersion)
                    }
                }
                RulesSyncResult.Failed(lastError ?: IllegalStateException("Rules sync failed"))
            } finally {
                _syncing.value = false
            }
        }
    }

    suspend fun syncChartBundleNow(preferredRepo: RulesRepo) = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            syncChartBundleBestEffort(preferredRepo, force = true)
        }
    }

    /** 先走直连客户端拉取清单（防第三方镜像篡改元数据与哈希），仅直连失败时回退加速客户端。 */
    private suspend fun <T> executeDirectThenFallback(request: Request, parse: (okhttp3.Response) -> T): T {
        val clients = if (directHttpClient === httpClient) listOf(httpClient) else listOf(directHttpClient, httpClient)
        var lastError: Exception? = null
        for (client in clients) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val call = client.newCall(request)
            val cancelHandle = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
                ?.invokeOnCompletion { call.cancel() }
            try {
                return call.execute().use(parse)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                kotlin.coroutines.coroutineContext.ensureActive()
                lastError = e
            } finally {
                cancelHandle?.dispose()
            }
        }
        throw lastError ?: IllegalStateException("Request failed")
    }

    suspend fun fetchManifest(repo: RulesRepo): Result<RemoteV5Manifest> = withContext(Dispatchers.IO) {
        io.candy.tick.util.runCatchingCancellable {
            val url = v5Root(repo) + "manifest.json"
            val request = Request.Builder().url(url).get().build()
            executeDirectThenFallback(request) { response ->
                require(response.isSuccessful) { "HTTP ${response.code}" }
                val body = readBoundedUtf8(response.body, MAX_MANIFEST_BYTES)
                val manifest = json.decodeFromString<RemoteV5Manifest>(body)
                manifest.validatedAndroidArtifact()
                manifest
            }
        }
    }

    suspend fun downloadAndInstall(
        repo: RulesRepo,
        manifest: RemoteV5Manifest,
    ): Result<Int> = installMutex.withLock {
        withContext(Dispatchers.IO) {
            io.candy.tick.util.runCatchingCancellable {
            val artifact = manifest.validatedAndroidArtifact()
            val url = v5Root(repo) + artifact.path
            val dir = rulesDatabase.storageDir
            check(dir.mkdirs() || dir.isDirectory) { "Cannot create rules directory" }

            val stagingDir = File(dir, "staging")
            stagingDir.deleteRecursively()
            check(stagingDir.mkdirs()) { "Cannot create staging directory" }

            val archiveFile = File(stagingDir, "android-v5.zip")
            try {
                val request = Request.Builder().url(url).get().build()
                val call = httpClient.newCall(request)
                val cancelHandle = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
                    ?.invokeOnCompletion { call.cancel() }
                try {
                    call.execute().use { response ->
                        require(response.isSuccessful) { "HTTP ${response.code}" }
                        val digest = MessageDigest.getInstance("SHA-256")
                        var totalBytes = 0L
                        response.body.byteStream().use { input ->
                            FileOutputStream(archiveFile).use { output ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    kotlin.coroutines.coroutineContext.ensureActive()
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    totalBytes += read
                                    require(totalBytes <= RemoteV5Manifest.MAX_ARCHIVE_BYTES) {
                                        "Rule archive exceeds 32 MiB limit"
                                    }
                                    digest.update(buf, 0, read)
                                    output.write(buf, 0, read)
                                }
                                output.fd.sync()
                            }
                        }
                        require(totalBytes == artifact.size) { "Archive size mismatch" }
                        val shaHex = io.candy.tick.util.HexEncoding.encodeLower(digest.digest())
                        require(shaHex == artifact.sha256) { "Archive SHA-256 mismatch" }
                    }
                } catch (e: java.io.IOException) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    throw e
                } finally {
                    cancelHandle?.dispose()
                }

                val extractedDb = File(stagingDir, "rules.db")
                val extractedMeta = File(stagingDir, "metadata.json")
                extractVerifiedZip(archiveFile, extractedDb, extractedMeta)
                val validatedCount = RulesDatabase.validateSqliteFile(extractedDb)

                val targetDb = rulesDatabase.activeDbFile
                val targetMeta = rulesDatabase.activeMetadataFile
                val backupDb = File(dir, "rules.db.bak")
                val backupMeta = File(dir, "metadata.json.bak")

                rulesDatabase.replaceFiles {
                    val hadDb = targetDb.isFile
                    val dbBackedUp = if (hadDb) {
                        backupDb.delete()
                        targetDb.renameTo(backupDb)
                    } else {
                        false
                    }
                    if (hadDb && !dbBackedUp) {
                        error("Failed to back up existing rules.db")
                    }
                    val hadMeta = targetMeta.isFile
                    val metaBackedUp = if (hadMeta) {
                        backupMeta.delete()
                        targetMeta.renameTo(backupMeta)
                    } else {
                        false
                    }
                    val dbPromoted = extractedDb.renameTo(targetDb)
                    val metaPromoted = dbPromoted && (
                        extractedMeta.renameTo(targetMeta) ||
                            runCatching { extractedMeta.copyTo(targetMeta, overwrite = true); true }.getOrDefault(false)
                        )
                    if (!metaPromoted) {
                        targetDb.delete()
                        targetMeta.delete()
                        if (dbBackedUp && backupDb.isFile) backupDb.renameTo(targetDb)
                        if (metaBackedUp && backupMeta.isFile) backupMeta.renameTo(targetMeta)
                        error("Failed to publish rules.db")
                    }
                    backupDb.delete()
                    backupMeta.delete()
                }
                validatedCount
            } finally {
                stagingDir.deleteRecursively()
            }
        }
        }
    }

    /**
     * Best-effort sync for `chart/cloud/v1/chart.bundle` with GitLab <-> GitHub failover.
     * Failures never block or fail the primary `rules.db` update.
     */
    private suspend fun syncChartBundleBestEffort(preferredRepo: RulesRepo, force: Boolean) {
        val store = chartRulesStore ?: return
        val localVersion = store.localBundleVersion()
        val hasLocal = store.hasLocalCatalog
        val alternateRepo = if (preferredRepo == RulesRepo.GITLAB) RulesRepo.GITHUB else RulesRepo.GITLAB
        for (repo in listOf(preferredRepo, alternateRepo)) {
            val manifest = fetchChartManifest(repo).getOrNull() ?: continue
            if (!force && hasLocal && manifest.bundleVersion <= localVersion) {
                return
            }
            if (downloadAndInstallChartBundle(repo, manifest, store).isSuccess) {
                return
            }
        }
    }

    private suspend fun fetchChartManifest(repo: RulesRepo): Result<RemoteChartManifest> = withContext(Dispatchers.IO) {
        io.candy.tick.util.runCatchingCancellable {
            val url = v4Root(repo) + "chart/cloud/v1/manifest.json"
            val request = Request.Builder().url(url).get().build()
            executeDirectThenFallback(request) { response ->
                require(response.isSuccessful) { "HTTP ${response.code}" }
                val body = readBoundedUtf8(response.body, MAX_MANIFEST_BYTES)
                val manifest = json.decodeFromString<RemoteChartManifest>(body)
                manifest.validate()
                manifest
            }
        }
    }

    private suspend fun downloadAndInstallChartBundle(
        repo: RulesRepo,
        manifest: RemoteChartManifest,
        store: ChartRulesStore,
    ): Result<Int> = withContext(Dispatchers.IO) {
        io.candy.tick.util.runCatchingCancellable {
            manifest.validate()
            val url = v4Root(repo) + "chart/cloud/v1/chart.bundle"
            val dir = store.storageDir
            check(dir.mkdirs() || dir.isDirectory) { "Cannot create chart rules directory" }
            val stagingFile = File(dir, "chart.bundle.tmp")
            try {
                val request = Request.Builder().url(url).get().build()
                val call = httpClient.newCall(request)
                val cancelHandle = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
                    ?.invokeOnCompletion { call.cancel() }
                try {
                    call.execute().use { response ->
                        require(response.isSuccessful) { "HTTP ${response.code}" }
                        val digest = MessageDigest.getInstance("SHA-256")
                        var totalBytes = 0L
                        response.body.byteStream().use { input ->
                            FileOutputStream(stagingFile).use { output ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    kotlin.coroutines.coroutineContext.ensureActive()
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    totalBytes += read
                                    require(totalBytes <= RemoteChartManifest.MAX_BUNDLE_BYTES) {
                                        "Chart bundle exceeds size limit"
                                    }
                                    digest.update(buf, 0, read)
                                    output.write(buf, 0, read)
                                }
                                output.fd.sync()
                            }
                        }
                        require(totalBytes == manifest.bundleSize) { "Chart bundle size mismatch" }
                        val shaHex = io.candy.tick.util.HexEncoding.encodeLower(digest.digest())
                        require(shaHex == manifest.bundleSha256) { "Chart bundle SHA-256 mismatch" }
                    }
                } catch (e: java.io.IOException) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    throw e
                } finally {
                    cancelHandle?.dispose()
                }
                store.installFromBundle(stagingFile, manifest)
            } finally {
                stagingFile.delete()
            }
        }
    }

    fun getCachedCloudDetail(
        libName: String,
        ruleType: Int,
        rule: RuleEntity?,
    ): CloudDetailFetchResult? {
        val (_, _, cacheKey) = cloudDetailKey(libName, ruleType, rule)
        return synchronized(detailCacheLock) {
            if (cachedRevision != rulesDatabase.revision.value) return null
            detailCache[cacheKey]
        }
    }

    private fun cloudDetailKey(
        libName: String,
        ruleType: Int,
        rule: RuleEntity?,
    ): Triple<String, String, String> {
        val baseDir = RuleType.categoryDir(ruleType)
        val regexName = rule?.takeIf { it.isRegexRule }?.regexName?.takeIf { it.isNotBlank() }
        val categoryDir = if (regexName != null) "$baseDir/regex" else baseDir
        val pathName = when {
            regexName != null -> regexName
            ruleType == RuleType.NATIVE -> libName
            else -> libName.replace('.', '/')
        }
        return Triple(categoryDir, pathName, "$categoryDir/$pathName")
    }

    suspend fun fetchCloudDetail(
        repo: RulesRepo,
        libName: String,
        ruleType: Int,
        rule: RuleEntity?,
    ): CloudDetailFetchResult = withContext(Dispatchers.IO) {
        val rev = rulesDatabase.revision.value
        synchronized(detailCacheLock) {
            if (cachedRevision != rev) {
                detailCache.clear()
                cachedRevision = rev
            }
        }

        val (categoryDir, pathName, cacheKey) = cloudDetailKey(libName, ruleType, rule)
        if (pathName.isBlank() || pathName.contains("..") || pathName.contains('\\') ||
            pathName.contains('?') || pathName.contains('#') || pathName.contains('%') || pathName.startsWith("/")
        ) {
            return@withContext CloudDetailFetchResult.NotFound
        }
        val pathSegments = pathName.split('/')
        if (pathSegments.any { it.isEmpty() || it == "." || it == ".." }) {
            return@withContext CloudDetailFetchResult.NotFound
        }
        synchronized(detailCacheLock) { detailCache[cacheKey] }?.let { return@withContext it }

        val alternateRepo = if (repo == RulesRepo.GITLAB) RulesRepo.GITHUB else RulesRepo.GITLAB
        var sawNotFound = false
        var lastError: Throwable? = null
        for (candidate in listOf(repo, alternateRepo)) {
            val baseHttpUrl = okhttp3.HttpUrl.run { v4Root(candidate).toHttpUrlOrNull() } ?: continue
            val urlBuilder = baseHttpUrl.newBuilder()
            categoryDir.split('/').filter { it.isNotEmpty() }.forEach { urlBuilder.addPathSegment(it) }
            for (i in pathSegments.indices) {
                val seg = if (i == pathSegments.lastIndex) "${pathSegments[i]}.json" else pathSegments[i]
                urlBuilder.addPathSegment(seg)
            }
            val url = urlBuilder.build()
            val attempt = io.candy.tick.util.runCatchingCancellable {
                val request = Request.Builder().url(url).get().build()
                val call = httpClient.newCall(request)
                val cancelHandle = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
                    ?.invokeOnCompletion { call.cancel() }
                try {
                    call.execute().use { response ->
                        if (response.code == 404) return@runCatchingCancellable null
                        require(response.isSuccessful) { "HTTP ${response.code}" }
                        val maxDetailBytes = 256 * 1024
                        val out = java.io.ByteArrayOutputStream()
                        response.body.byteStream().use { input ->
                            val buf = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                total += read
                                require(total <= maxDetailBytes) { "Cloud detail payload too large" }
                                out.write(buf, 0, read)
                            }
                        }
                        val parsed = json.decodeFromString<RemoteLibDetailResponse>(out.toString(Charsets.UTF_8.name()))
                        CloudLibDetail(
                            uuid = parsed.uuid,
                            entries = parsed.data.map { item ->
                                CloudLibDetailEntry(
                                    locale = item.locale,
                                    label = item.data.label,
                                    devTeam = item.data.devTeam,
                                    ruleContributors = item.data.ruleContributors,
                                    description = item.data.description,
                                    relativeUrl = item.data.relativeUrl,
                                )
                            },
                        )
                    }
                } catch (e: java.io.IOException) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    throw e
                } finally {
                    cancelHandle?.dispose()
                }
            }
            if (attempt.isSuccess) {
                val detail = attempt.getOrNull()
                if (detail != null) {
                    val found = CloudDetailFetchResult.Found(detail)
                    synchronized(detailCacheLock) {
                        if (cachedRevision == rev && rulesDatabase.revision.value == rev) {
                            detailCache[cacheKey] = found
                        }
                    }
                    return@withContext found
                } else {
                    sawNotFound = true
                }
            } else {
                lastError = attempt.exceptionOrNull()
            }
        }

        if (sawNotFound && lastError == null) {
            synchronized(detailCacheLock) {
                if (cachedRevision == rev && rulesDatabase.revision.value == rev) {
                    detailCache[cacheKey] = CloudDetailFetchResult.NotFound
                }
            }
            CloudDetailFetchResult.NotFound
        } else {
            CloudDetailFetchResult.Error(lastError?.message)
        }
    }

    private fun extractVerifiedZip(archive: File, destDb: File, destMeta: File) {
        ZipFile(archive).use { zip ->
            val entries = zip.entries().asSequence().toList()
            val names = entries.map { it.name }.toSet()
            require(entries.size == 2 && names == setOf("rules.db", "metadata.json")) {
                "Unexpected entries in android-v5.zip"
            }
            var expanded = 0L
            for (entry in entries) {
                require(!entry.isDirectory) { "Unexpected directory entry" }
                val limit = if (entry.name == "rules.db") 32L * 1024 * 1024 else 64L * 1024
                val dest = if (entry.name == "rules.db") destDb else destMeta
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(dest).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var entryBytes = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            entryBytes += read
                            expanded += read
                            require(entryBytes <= limit && expanded <= 64L * 1024 * 1024) {
                                "Extracted rule entry exceeds size limit"
                            }
                            output.write(buf, 0, read)
                        }
                        output.fd.sync()
                    }
                }
            }
        }
    }

    private fun readBoundedUtf8(body: okhttp3.ResponseBody, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        body.byteStream().use { input ->
            val buf = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                require(total <= maxBytes) { "Response exceeds $maxBytes byte limit" }
                out.write(buf, 0, read)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val MAX_DETAIL_CACHE_ENTRIES = 200
        private const val AUTO_UPDATE_INTERVAL_MS = 24L * 60 * 60 * 1000
        private const val FIRST_DOWNLOAD_RETRY_BACKOFF_MS = 10L * 60 * 1000
        private const val MAX_MANIFEST_BYTES = 256 * 1024
        private const val GITHUB_V5_ROOT = "https://raw.githubusercontent.com/LibChecker/LibChecker-Rules/rules-data/"
        private const val GITLAB_V5_ROOT = "https://gitlab.com/zhaobozhen/LibChecker-Rules/-/raw/rules-data/"
        private const val GITHUB_V4_ROOT = "https://raw.githubusercontent.com/LibChecker/LibChecker-Rules/v4/"
        private const val GITLAB_V4_ROOT = "https://gitlab.com/zhaobozhen/LibChecker-Rules/-/raw/v4/"

        fun v5Root(repo: RulesRepo): String = when (repo) {
            RulesRepo.GITLAB -> GITLAB_V5_ROOT
            RulesRepo.GITHUB -> GITHUB_V5_ROOT
        }

        fun v4Root(repo: RulesRepo): String = when (repo) {
            RulesRepo.GITLAB -> GITLAB_V4_ROOT
            RulesRepo.GITHUB -> GITHUB_V4_ROOT
        }
    }
}
