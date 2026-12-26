package io.candy.tick.data.store.xiaomi

import io.candy.tick.util.runQuietly
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.errorCode
import io.candy.tick.data.model.StoreAppUpdate
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadSpec
import io.candy.tick.data.store.StoreHttp
import io.candy.tick.data.store.StoreQueryResult
import io.candy.tick.data.store.StoreQuerySpeed
import io.candy.tick.data.store.StoreSource
import io.candy.tick.data.store.storeCheckErrorCode
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 小米应用商店适配器。持久化设备级 instanceId 稳定灰度分桶；批量响应遗漏既有系统更新包时定向复核；
 * 开启灰度探测后使用固定 5 桶（主桶 + 4 辅助桶，并发 2）合并最高版本并落盘命中桶索引供下载绑定。
 */
class XiaomiStore(
    private val stateDir: File? = null,
    private val httpClient: OkHttpClient = StoreHttp.client,
    private val grayProbeEnabled: () -> Boolean = { false },
    private val previousUpdates: () -> Map<String, StoreAppUpdate>,
) : StoreSource {
    override val id: String = StoreCatalog.ID_XIAOMI
    override val speed: StoreQuerySpeed = StoreQuerySpeed.FAST_BATCH

    private val instanceId: String by lazy { loadOrCreateInstanceId() }
    private val probeBucketIds: List<String> by lazy { loadOrCreateProbeBucketIds() }
    private val hitBuckets: ConcurrentHashMap<String, Pair<Long, Int>> by lazy { loadHitBuckets() }
    private val hitBucketsLock = Any()
    private val dctxMutex = Mutex()
    @Volatile
    private var dctx: String = ""

    private fun bucketId(index: Int): String =
        if (index <= 0) instanceId else probeBucketIds.getOrNull(index - 1) ?: instanceId

    override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> =
        checkBatch(apps).updates

    override suspend fun checkBatch(apps: List<LocalInstalledApp>): StoreQueryResult {
        if (apps.isEmpty()) return StoreQueryResult(emptyMap())
        ensureDctx()
        val first = requestUpdates(apps, bucketIndex = 0)
        val mergedUpdates = LinkedHashMap<String, StoreReleaseInfo>(first.updates)
        val mergedRecognized = LinkedHashSet<String>(first.recognizedPackages)
        val winningBucket = HashMap<String, Int>(first.updates.size)
        first.updates.keys.forEach { winningBucket[it] = 0 }

        if (grayProbeEnabled()) {
            val gate = Semaphore(GRAY_PROBE_CONCURRENCY)
            val hitRateLimit = AtomicBoolean(false)
            val extras = coroutineScope {
                (1..GRAY_PROBE_EXTRA_BUCKETS).map { bucketIdx ->
                    async {
                        if (hitRateLimit.get()) return@async null
                        gate.withPermit {
                            if (hitRateLimit.get()) return@withPermit null
                            try {
                                withTimeoutOrNull(GRAY_PROBE_BUCKET_TIMEOUT_MS) {
                                    bucketIdx to requestUpdates(apps, bucketIndex = bucketIdx)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: SourceException) {
                                if (e.error is SourceError.RateLimited || e.error == SourceError.Http(429)) {
                                    hitRateLimit.set(true)
                                }
                                null
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            for ((bucketIdx, res) in extras) {
                mergedRecognized.addAll(res.recognizedPackages)
                for ((pkg, rel) in res.updates) {
                    val cur = mergedUpdates[pkg]
                    if (cur == null || rel.versionCode > cur.versionCode) {
                        mergedUpdates[pkg] = rel
                        winningBucket[pkg] = bucketIdx
                    }
                }
            }
            updateHitBuckets(
                updates = mergedUpdates,
                winningBucket = winningBucket,
                queriedPackages = apps.mapTo(HashSet(apps.size)) { it.packageName },
            )
        }

        if (apps.size == 1) return StoreQueryResult(mergedUpdates)

        val previous = previousUpdates()
        val missing = apps.filter { app ->
            val old = previous[app.packageName]
            app.isSystemApp && app.packageName !in mergedRecognized &&
                old != null && old.installedVersionCode == app.versionCode &&
                old.candidates.any { it.storeId == id && it.versionCode > app.versionCode }
        }
        if (missing.isEmpty()) return StoreQueryResult(mergedUpdates)

        val realAnchor = apps.firstOrNull { it.packageName == XiaomiProtocol.MIUI_ANCHOR_PKG }
        val reason = try {
            // The two initial HTTP calls have 30s limits. Leave room in the 90s full-check budget.
            val confirmed = withTimeoutOrNull(12_000L) { requestUpdates(missing, realAnchor, bucketIndex = 0) }
            if (confirmed != null) {
                if (confirmed.updates.isNotEmpty()) clearHitBuckets(confirmed.updates.keys)
                return StoreQueryResult(mergedUpdates + confirmed.updates)
            }
            SourceError.Timeout.errorCode
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.storeCheckErrorCode()
        }
        return StoreQueryResult(mergedUpdates, missing.mapTo(mutableSetOf()) { it.packageName }, error = reason)
    }

    private suspend fun requestUpdates(
        apps: List<LocalInstalledApp>,
        installedAnchor: LocalInstalledApp? = null,
        bucketIndex: Int = 0,
    ): XiaomiProtocol.UpdateResult {
        val iid = bucketId(bucketIndex)
        val effectiveDctx = if (bucketIndex == 0) dctx else ""
        val fields = XiaomiProtocol.buildUpdateFields(apps, iid, effectiveDctx, installedAnchor = installedAnchor)
        XiaomiProtocol.signFormForUrl(XiaomiProtocol.UPDATE_URL, fields)
        val body = XiaomiProtocol.encodeForm(fields).toRequestBody(FORM_MEDIA)
        val request = Request.Builder()
            .url(XiaomiProtocol.UPDATE_URL)
            .header("User-Agent", XiaomiProtocol.userAgent())
            .post(body)
            .build()
        return StoreHttp.execute(request, httpClient = httpClient) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            XiaomiProtocol.parseUpdateResult(StoreHttp.readTextBounded(response), apps.associateBy { it.packageName })
        }
    }

    override suspend fun resolveDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
    ): StoreDownloadSpec {
        if (release.appId <= 0L) throw SourceException(SourceError.NotFound, detailCode = "MI:NO_APP_ID")
        ensureDctx()
        val candidateBuckets = buildList {
            val recorded = hitBuckets[app.packageName]?.takeIf { it.first == release.versionCode }?.second
            if (recorded != null) add(recorded)
            if (0 !in this) add(0)
            if (grayProbeEnabled()) {
                for (i in 1..GRAY_PROBE_EXTRA_BUCKETS) {
                    if (i !in this) add(i)
                }
            }
        }
        var lastFailureReason = "NO_APK"
        for (bucketIdx in candidateBuckets) {
            val iid = bucketId(bucketIdx)
            val effectiveDctx = if (bucketIdx == 0) dctx else ""
            val primary = try {
                fetchDownloadSpec(
                    metaUrl = XiaomiProtocol.buildDownloadMetaUrl(app, release, iid, dctx = effectiveDctx),
                    expectedVersion = release.versionCode,
                    ref = "upgrade",
                )
            } catch (e: SourceException) {
                if (e.error == SourceError.NotFound || e.error == SourceError.Http(404)) {
                    XiaomiProtocol.DownloadSpecResult.Failed("HTTP_404")
                } else {
                    throw e
                }
            }
            if (primary is XiaomiProtocol.DownloadSpecResult.Ok) {
                if (bucketIdx > 0) recordHitBucket(app.packageName, release.versionCode, bucketIdx)
                return primary.spec.withFallbackSize(release.sizeBytes)
            }
            // 小米系统应用或部分升级接口走 upgrade 场景常返回空 apks[] 或 404，回退到 detail 场景再取完整包体
            val detail = try {
                fetchDownloadSpec(
                    metaUrl = XiaomiProtocol.buildDetailDownloadMetaUrl(app, release, iid, dctx = effectiveDctx),
                    expectedVersion = release.versionCode,
                    ref = "detail",
                )
            } catch (e: SourceException) {
                if (e.error == SourceError.NotFound || e.error == SourceError.Http(404)) {
                    XiaomiProtocol.DownloadSpecResult.Failed("HTTP_404")
                } else {
                    throw e
                }
            }
            when (detail) {
                is XiaomiProtocol.DownloadSpecResult.Ok -> {
                    if (bucketIdx > 0) recordHitBucket(app.packageName, release.versionCode, bucketIdx)
                    return detail.spec.withFallbackSize(release.sizeBytes)
                }
                is XiaomiProtocol.DownloadSpecResult.Failed -> {
                    lastFailureReason = detail.reason
                }
            }
        }
        throw SourceException(SourceError.NotFound, detailCode = "MI:$lastFailureReason")
    }

    private fun StoreDownloadSpec.withFallbackSize(releaseSize: Long): StoreDownloadSpec =
        if (sizeBytes > 0L || extraParts.isNotEmpty()) this else copy(sizeBytes = releaseSize)

    private suspend fun ensureDctx() {
        if (dctx.isNotBlank()) return
        dctxMutex.withLock {
            if (dctx.isNotBlank()) return@withLock
            StoreHttp.runCatchingCancellable {
                val params = LinkedHashMap(XiaomiProtocol.commonParams(instanceId)).apply {
                    put("xmsfVersion", "70005022")
                }
                val url = XiaomiProtocol.signUrl("${XiaomiProtocol.MARKET_BASE}/expId?${XiaomiProtocol.encodeForm(params)}")
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", XiaomiProtocol.userAgent())
                    .get()
                    .build()
                StoreHttp.execute(request, httpClient = httpClient) { response ->
                    if (!response.isSuccessful) return@execute
                    val text = StoreHttp.readTextBounded(response)
                    val match = Regex(""""dctx"\s*:\s*"([^"]+)"""").find(text)
                    match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { dctx = it }
                }
            }
        }
    }

    private suspend fun fetchDownloadSpec(
        metaUrl: String,
        expectedVersion: Long,
        ref: String,
    ): XiaomiProtocol.DownloadSpecResult {
        val ua = XiaomiProtocol.userAgent()
        val request = Request.Builder()
            .url(metaUrl)
            .header("User-Agent", ua)
            .get()
            .build()
        val headers = mapOf(
            "User-Agent" to ua,
            "ref" to ref,
        )
        return StoreHttp.execute(request, httpClient = httpClient) { response ->
            if (!response.isSuccessful) throw SourceException(SourceError.Http(response.code))
            XiaomiProtocol.parseDownloadSpecResult(StoreHttp.readTextBounded(response), headers = headers, expectedVersion = expectedVersion)
        }
    }

    private fun loadOrCreateInstanceId(): String {
        val file = stateDir?.let { File(it, FILE_INSTANCE_ID) }
        val existing = if (file != null && file.isFile) {
            runCatching { file.readText().trim() }.getOrNull()
        } else {
            null
        }?.takeIf { INSTANCE_ID_REGEX.matches(it) }
        if (existing != null) return existing
        val generated = ByteArray(16).also(Random.Default::nextBytes).joinToString("") { "%02x".format(it) }
        if (file != null) {
            writeTextAtomically(file, generated)
        }
        return generated
    }

    private fun loadOrCreateProbeBucketIds(): List<String> {
        val file = stateDir?.let { File(it, FILE_PROBE_IDS) }
        val existing = if (file != null && file.isFile) {
            runCatching { file.readLines().map(String::trim).filter(INSTANCE_ID_REGEX::matches) }.getOrNull().orEmpty()
        } else emptyList()
        if (existing.size >= GRAY_PROBE_EXTRA_BUCKETS) return existing.take(GRAY_PROBE_EXTRA_BUCKETS)
        val merged = existing.toMutableList()
        while (merged.size < GRAY_PROBE_EXTRA_BUCKETS) {
            val candidate = ByteArray(16).also(Random.Default::nextBytes).joinToString("") { "%02x".format(it) }
            if (candidate != instanceId && candidate !in merged) merged += candidate
        }
        if (file != null) {
            writeTextAtomically(file, merged.joinToString("\n"))
        }
        return merged
    }

    private fun loadHitBuckets(): ConcurrentHashMap<String, Pair<Long, Int>> {
        val map = ConcurrentHashMap<String, Pair<Long, Int>>()
        val file = stateDir?.let { File(it, FILE_HIT_BUCKETS) } ?: return map
        if (!file.isFile) return map
        runQuietly {
            for (line in file.readLines()) {
                val parts = line.split('\t')
                if (parts.size != 3) continue
                val pkg = parts[0].trim()
                val vc = parts[1].trim().toLongOrNull() ?: continue
                val idx = parts[2].trim().toIntOrNull()?.takeIf { it in 1..GRAY_PROBE_EXTRA_BUCKETS } ?: continue
                if (pkg.isNotEmpty()) map[pkg] = vc to idx
            }
        }
        return map
    }

    private fun updateHitBuckets(
        updates: Map<String, StoreReleaseInfo>,
        winningBucket: Map<String, Int>,
        queriedPackages: Set<String>,
    ) {
        synchronized(hitBucketsLock) {
            var changed = false
            for (pkg in queriedPackages) {
                if (pkg !in updates && hitBuckets.remove(pkg) != null) changed = true
            }
            for ((pkg, rel) in updates) {
                val idx = winningBucket[pkg] ?: 0
                if (idx > 0) {
                    val next = rel.versionCode to idx
                    if (hitBuckets.put(pkg, next) != next) changed = true
                } else {
                    if (hitBuckets.remove(pkg) != null) changed = true
                }
            }
            if (changed) persistHitBucketsLocked()
        }
    }

    private fun clearHitBuckets(packages: Collection<String>) {
        synchronized(hitBucketsLock) {
            var changed = false
            for (pkg in packages) {
                if (hitBuckets.remove(pkg) != null) changed = true
            }
            if (changed) persistHitBucketsLocked()
        }
    }

    private fun recordHitBucket(pkg: String, versionCode: Long, bucketIndex: Int) {
        synchronized(hitBucketsLock) {
            val next = versionCode to bucketIndex
            if (hitBuckets.put(pkg, next) != next) persistHitBucketsLocked()
        }
    }

    private fun persistHitBucketsLocked() {
        val dir = stateDir ?: return
        val text = hitBuckets.entries.sortedBy { it.key }
            .joinToString("\n") { (pkg, pair) -> "$pkg\t${pair.first}\t${pair.second}" }
        writeTextAtomically(File(dir, FILE_HIT_BUCKETS), text)
    }

    private fun writeTextAtomically(target: File, text: String) {
        runQuietly {
            val dir = target.parentFile ?: return@runQuietly
            dir.mkdirs()
            val tmp = File.createTempFile(target.name + ".", ".tmp", dir)
            try {
                tmp.writeText(text)
                try {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    companion object {
        private val INSTANCE_ID_REGEX = Regex("^[0-9a-f]{32}$")
        private const val FILE_INSTANCE_ID = "instance-id"
        private const val FILE_PROBE_IDS = "probe-instance-ids"
        private const val FILE_HIT_BUCKETS = "hit-buckets.tsv"
        internal const val GRAY_PROBE_EXTRA_BUCKETS = 4
        private const val GRAY_PROBE_CONCURRENCY = 2
        private const val GRAY_PROBE_BUCKET_TIMEOUT_MS = 10_000L
        private val FORM_MEDIA = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()
    }
}
