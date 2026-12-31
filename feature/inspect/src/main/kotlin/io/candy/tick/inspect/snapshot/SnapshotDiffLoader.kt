package io.candy.tick.inspect.snapshot

import io.candy.tick.inspect.SnapshotAppRecord
import io.candy.tick.inspect.SnapshotDiffItem
import io.candy.tick.inspect.SnapshotMeta
import io.candy.tick.inspect.rules.RulesDatabase
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Lightweight installed-package fingerprint for delta comparison and resume checks. */
data class SnapshotPackageStamp(
    val versionCode: Long,
    val lastUpdateTime: Long,
)

/**
 * Pure-Kotlin partition of baseline vs currently installed packages.
 * Packages in [unchangedPackages] require zero JSON deserialization, zero APK scanning,
 * and zero diff calculation.
 */
data class SnapshotDeltaPlan(
    val unchangedPackages: Set<String>,
    val changedPackages: List<String>,
    val addedPackages: List<String>,
    val removedPackages: List<String>,
) {
    val needBaselineJson: List<String> get() = changedPackages + removedPackages
    val needCurrentScan: List<String> get() = changedPackages + addedPackages
}

fun planSnapshotDelta(
    baselineStamps: Map<String, SnapshotItemStamp>,
    installedStamps: Map<String, SnapshotPackageStamp>,
): SnapshotDeltaPlan {
    val unchanged = linkedSetOf<String>()
    val changed = mutableListOf<String>()
    val added = mutableListOf<String>()
    for ((pkg, installed) in installedStamps) {
        val base = baselineStamps[pkg]
        when {
            base == null -> added += pkg
            base.entriesScanned &&
                base.versionCode == installed.versionCode &&
                base.lastUpdateTime == installed.lastUpdateTime -> unchanged += pkg
            else -> changed += pkg
        }
    }
    val removed = mutableListOf<String>()
    for (pkg in baselineStamps.keys) {
        if (pkg !in installedStamps) {
            removed += pkg
        }
    }
    return SnapshotDeltaPlan(
        unchangedPackages = unchanged,
        changedPackages = changed,
        addedPackages = added,
        removedPackages = removed,
    )
}

/**
 * Guard against ROM package-list hiccups or revoked query permission causing mass false removals.
 */
fun isSuspiciousSnapshotRemoval(
    baselineCount: Int,
    removedCount: Int,
    installedCount: Int,
    threshold: Int = 30,
): Boolean = baselineCount > 0 && removedCount > threshold && installedCount < baselineCount / 2

data class SnapshotDiffPayload(
    val snapshots: List<SnapshotMeta>,
    val activeTimestamp: Long?,
    val currentAppCount: Int,
    val currentStamps: Map<String, SnapshotPackageStamp>,
    val diffs: List<SnapshotDiffItem>,
    val useIec: Boolean,
    val rulesRevision: Int,
    val contentChangedLabel: String,
    val suspiciousRemoval: Boolean = false,
)

/**
 * Delta-only snapshot diff loader with single-flight background prewarming.
 *
 * Cold-start cost drops from deserializing 300-500 full JSON records + re-scanning all changed APKs
 * to reading lightweight SQLite stamps + `getInstalledPackages(0)` + deserializing/scanning only
 * the packages that actually changed since the last run.
 */
class SnapshotDiffLoader(
    private val database: SnapshotDatabase,
    private val captureEngine: SnapshotCaptureEngine,
    private val rulesDatabase: RulesDatabase,
) {
    private val loadMutex = Mutex()
    private val prewarmLock = Any()
    private val epoch = AtomicLong(0L)

    @Volatile
    private var prewarmed: SnapshotDiffPayload? = null

    /** Non-blocking memory peek safe for main-thread ViewModel initialization. */
    fun peekPrewarmed(
        useIec: Boolean,
        contentChangedLabel: String,
    ): SnapshotDiffPayload? {
        val candidate = synchronized(prewarmLock) { prewarmed } ?: return null
        return candidate.takeIf {
            !it.suspiciousRemoval &&
                it.useIec == useIec &&
                it.contentChangedLabel == contentChangedLabel &&
                it.rulesRevision == rulesDatabase.revision.value
        }
    }

    fun invalidatePrewarm() {
        synchronized(prewarmLock) {
            epoch.incrementAndGet()
            prewarmed = null
        }
    }

    fun updatePrewarmed(payload: SnapshotDiffPayload) {
        if (!payload.suspiciousRemoval) {
            synchronized(prewarmLock) {
                prewarmed = payload
            }
        }
    }

    suspend fun prewarm(
        useIec: Boolean,
        contentChangedLabel: String,
    ): SnapshotDiffPayload = loadMutex.withLock {
        peekPrewarmed(useIec, contentChangedLabel)?.let { return@withLock it }
        val startEpoch = synchronized(prewarmLock) { epoch.get() }
        val payload = computeDeltaPayload(
            baselineTimestamp = null,
            useIec = useIec,
            contentChangedLabel = contentChangedLabel,
            skipCurrentCache = false,
        )
        synchronized(prewarmLock) {
            if (epoch.get() == startEpoch && !payload.suspiciousRemoval) {
                prewarmed = payload
            }
        }
        payload
    }

    suspend fun loadDiff(
        baselineTimestamp: Long? = null,
        useIec: Boolean,
        contentChangedLabel: String,
        forceRescan: Boolean = false,
        clearCache: Boolean = false,
        allowReusePrewarm: Boolean = true,
    ): SnapshotDiffPayload = loadMutex.withLock {
        if (clearCache) {
            invalidatePrewarm()
            database.clearCurrentCache()
        } else if (allowReusePrewarm && !forceRescan && baselineTimestamp == null) {
            peekPrewarmed(useIec, contentChangedLabel)?.let { return@withLock it }
        }

        val startEpoch = synchronized(prewarmLock) { epoch.get() }
        val payload = computeDeltaPayload(
            baselineTimestamp = baselineTimestamp,
            useIec = useIec,
            contentChangedLabel = contentChangedLabel,
            skipCurrentCache = clearCache || forceRescan,
        )
        synchronized(prewarmLock) {
            if (epoch.get() == startEpoch &&
                !payload.suspiciousRemoval &&
                (payload.snapshots.isEmpty() || payload.activeTimestamp == payload.snapshots.firstOrNull()?.timestamp)
            ) {
                prewarmed = payload
            }
        }
        payload
    }

    private suspend fun computeDeltaPayload(
        baselineTimestamp: Long?,
        useIec: Boolean,
        contentChangedLabel: String,
        skipCurrentCache: Boolean,
    ): SnapshotDiffPayload {
        val metas = database.listSnapshots()
        if (metas.isEmpty()) {
            return SnapshotDiffPayload(
                snapshots = emptyList(),
                activeTimestamp = null,
                currentAppCount = 0,
                currentStamps = emptyMap(),
                diffs = emptyList(),
                useIec = useIec,
                rulesRevision = rulesDatabase.revision.value,
                contentChangedLabel = contentChangedLabel,
            )
        }
        val chosenTs = baselineTimestamp?.takeIf { ts -> metas.any { it.timestamp == ts } }
            ?: metas.first().timestamp

        val baselineStamps = database.loadSnapshotStamps(chosenTs)
        val installedInfos = captureEngine.queryInstalledPackageInfos()
            .filter { it.applicationInfo != null }
        val installedByPkg = installedInfos.associateBy { it.packageName }
        val installedStamps = buildMap<String, SnapshotPackageStamp>(installedInfos.size) {
            for (pi in installedInfos) {
                put(
                    pi.packageName,
                    SnapshotPackageStamp(
                        versionCode = pi.longVersionCode,
                        lastUpdateTime = pi.lastUpdateTime,
                    ),
                )
            }
        }

        val plan = planSnapshotDelta(baselineStamps, installedStamps)
        val baselineRecords = database.loadSnapshotItemsByPackages(chosenTs, plan.needBaselineJson)
        val currentCacheRecords = if (skipCurrentCache) {
            emptyMap()
        } else {
            database.loadCurrentCacheRecords(plan.needCurrentScan)
        }

        val packagesToCapture = plan.needCurrentScan.mapNotNull { installedByPkg[it] }
        val currentDeltaRecords = captureEngine.capturePackages(
            packages = packagesToCapture,
            reuseCache = currentCacheRecords,
            trustEmptyPackageEntries = true,
        )

        val recordsToUpsert = currentDeltaRecords.filter { rec ->
            val cached = currentCacheRecords[rec.packageName]
            cached == null ||
                cached.versionCode != rec.versionCode ||
                cached.lastUpdateTime != rec.lastUpdateTime
        }
        val suspiciousRemoval = isSuspiciousSnapshotRemoval(
            baselineCount = baselineStamps.size,
            removedCount = plan.removedPackages.size,
            installedCount = installedStamps.size,
        )
        if (recordsToUpsert.isNotEmpty() || (!suspiciousRemoval && plan.removedPackages.isNotEmpty())) {
            database.syncCurrentCache(
                upsert = recordsToUpsert,
                pruneNotInPackages = if (suspiciousRemoval) null else installedStamps.keys,
            )
        }

        val rulesRevisionAtStart = rulesDatabase.revision.value
        val diffs = withContext(Dispatchers.IO) {
            SnapshotDiffer.computeDiffs(
                baseline = baselineRecords.values.toList(),
                current = currentDeltaRecords,
                ruleLookup = { name, type -> rulesDatabase.match(name, type) },
                useIec = useIec,
                contentChangedLabel = contentChangedLabel,
            )
        }
        return SnapshotDiffPayload(
            snapshots = metas,
            activeTimestamp = chosenTs,
            currentAppCount = installedStamps.size,
            currentStamps = installedStamps,
            diffs = diffs,
            useIec = useIec,
            rulesRevision = rulesRevisionAtStart,
            contentChangedLabel = contentChangedLabel,
            suspiciousRemoval = suspiciousRemoval,
        )
    }
}
