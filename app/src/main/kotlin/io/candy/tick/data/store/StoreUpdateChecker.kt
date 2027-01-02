package io.candy.tick.data.store

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.candy.tick.data.AppStateStore
import io.candy.tick.data.download.ApkVerifier
import io.candy.tick.data.download.SignatureVerdict
import io.candy.tick.data.model.StoreAppUpdate
import io.candy.tick.data.model.StoreAppChecks
import io.candy.tick.data.model.StoreHealth
import io.candy.tick.data.model.AppState
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.model.StoreSignatureRecord
import io.candy.tick.data.model.StoreSourceCheck
import io.candy.tick.data.model.StoreState
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@androidx.compose.runtime.Immutable
data class StoreCheckProgress(
    val completed: Int,
    val total: Int,
    val runningStoreIds: List<String>,
)

data class StoreCheckSummary(
    val checkedStores: Int,
    val failedStores: List<String>,
    val updatableCount: Int,
    val newlyDiscovered: Map<String, Long>,
    val skippedByThrottle: Boolean = false,
    val complete: Boolean = true,
)

enum class SingleStoreCheckResult { FOUND, UP_TO_DATE, INCOMPLETE, NO_ELIGIBLE_STORE }

/** Serialize full checks, single checks and install events across all entry points. */
class StoreUpdateChecker(
    private val context: Context,
    private val stateStore: AppStateStore,
    private val sources: Map<String, StoreSource>,
    private val installedAppCache: InstalledAppCache,
) {
    private val _progress = MutableStateFlow<StoreCheckProgress?>(null)
    val progress: StateFlow<StoreCheckProgress?> = _progress.asStateFlow()
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()
    private val checkMutex = Mutex()
    private val fullCheckLock = Any()
    private var fullCheck: CompletableDeferred<StoreCheckSummary>? = null

    suspend fun checkAll(force: Boolean = false): StoreCheckSummary {
        while (true) {
            val request = CompletableDeferred<StoreCheckSummary>()
            val running = synchronized(fullCheckLock) {
                val active = fullCheck
                if (active == null || active.isCompleted) fullCheck = request
                fullCheck ?: request
            }
            if (running === request) return runFullCheck(request, force)
            try {
                val result = running.await()
                if (!force || !result.skippedByThrottle) {
                    // The caller that ran the check owns any new-version notification.
                    return result.copy(newlyDiscovered = emptyMap())
                }
            } catch (_: CancellationException) {
                // A worker or screen can leave while another caller still needs the result.
                currentCoroutineContext().ensureActive()
            }
        }
    }

    private suspend fun runFullCheck(
        request: CompletableDeferred<StoreCheckSummary>,
        force: Boolean,
    ): StoreCheckSummary {
        try {
            val result = withContext(Dispatchers.IO) {
                checkMutex.withLock {
                    try {
                        var summary = checkAllLocked(force)
                        while (summary == null) {
                            // A scope change during the check invalidates its result for every caller.
                            summary = checkAllLocked(true)
                        }
                        summary
                    } finally {
                        _progress.value = null
                        _checking.value = false
                    }
                }
            }
            request.complete(result)
            return result
        } catch (failure: Throwable) {
            request.completeExceptionally(failure)
            throw failure
        } finally {
            synchronized(fullCheckLock) {
                if (fullCheck === request) fullCheck = null
            }
        }
    }

    private suspend fun checkAllLocked(force: Boolean): StoreCheckSummary? {
        val start = stateStore.state.value
        val prefs = start.settings.storePrefs
        if (!prefs.enabled) return summary(start, checked = 0, complete = false)
        val ids = prefs.enabledStores.filter { it in sources }.distinct()
        if (ids.isEmpty()) return summary(start, checked = 0, complete = false)

        val lastAttempt = start.storeState.lastAttemptAt ?: start.storeState.lastCheckedAt
        val elapsed = lastAttempt?.let { Duration.between(it, Instant.now()) }
        val scopeNeedsCheck = start.storeState.needsScopeCheck(prefs)
        if (!force && !scopeNeedsCheck && elapsed != null && !elapsed.isNegative && elapsed < AUTO_CHECK_THROTTLE) {
            return summary(start, checked = 0, complete = start.storeState.effectiveLastCheckComplete(prefs) == true)
                .copy(skippedByThrottle = true)
        }
        _checking.value = true
        val scan = installedAppCache.refresh(prefs.includeSystemApps)
        val storesToQuery = if (scan.apps.isEmpty() && !scan.complete) emptyList() else ids
        val installed = scan.apps.filter { it.packageName !in prefs.excludedPackages && (prefs.includeSystemApps || !it.isSystemApp) }
        val oem = StoreSystemAppPolicy.deviceOemStoreId()
        _progress.value = if (storesToQuery.isEmpty()) null else StoreCheckProgress(0, storesToQuery.size, storesToQuery)
        val results = coroutineScope {
            storesToQuery.map { id ->
                async {
                    val eligible = installed.filter { StoreSystemAppPolicy.isStoreEligibleForApp(it, id, oem) }
                    val prior = start.storeState.health[id]?.takeIf { scan.complete && start.storeState.lastCheckComplete == false }
                    val reusableVersions = if (prior == null) emptyMap() else eligible
                        .filter { local ->
                            prior.confirmedVersions[local.packageName] == local.versionCode &&
                                StoreCatalog.checksFor(start.storeState, local)[id]?.let {
                                    it.confirmedAt != null && !it.pending
                                } == true
                        }.associate { it.packageName to it.versionCode }
                    val result = sources.getValue(id).queryWithCoverage(
                        eligible, PER_STORE_TIMEOUT_MS, prior?.nextPackage, reusableVersions,
                    )
                    _progress.update { it?.copy(completed = it.completed + 1, runningStoreIds = it.runningStoreIds - id) }
                    id to result
                }
            }.awaitAll().toMap()
        }
        val failed = results.filterValues { it.unconfirmed.isNotEmpty() }.keys.toList()
        val now = Instant.now()
        val discovered = mutableMapOf<String, Long>()
        var scopeChanged = false
        val saved = stateStore.updateAndConfirm { cur ->
            val currentPrefs = cur.settings.storePrefs
            if (!currentPrefs.enabled ||
                prefs.enabledStores.toSet() != currentPrefs.enabledStores.toSet() ||
                prefs.includeSystemApps != currentPrefs.includeSystemApps || prefs.excludedPackages != currentPrefs.excludedPackages ||
                (StoreCatalog.ID_FDROID in ids && prefs.fdroidMirror != currentPrefs.fdroidMirror) ||
                (StoreCatalog.ID_XIAOMI in ids && prefs.xiaomiGrayProbe != currentPrefs.xiaomiGrayProbe)
            ) {
                scopeChanged = true
                return@updateAndConfirm cur
            }
            val signatures = cur.storeState.signatures.toMutableMap()
            val merged = if (scan.complete) mutableMapOf() else cur.storeState.updates.toMutableMap()
            val checks = if (scan.complete) mutableMapOf() else cur.storeState.sourceChecks.toMutableMap()
            val seenVersions = cur.storeState.seenUpdateVersions.toMutableMap()
            for (local in installed) {
                val pkg = local.packageName
                val eligible = ids.filter { StoreSystemAppPolicy.isStoreEligibleForApp(local, it, oem) }
                val appChecks = recordSourceChecks(local, eligible, results, cur.storeState, now)
                if (appChecks.sources.isEmpty()) checks.remove(pkg) else checks[pkg] = appChecks
                val old = cur.storeState.updates[pkg]
                val previous = old?.let { StoreCatalog.confirmedCandidate(it, currentPrefs, cur.storeState, local) }
                val seenThrough = maxOf(seenVersions[pkg] ?: 0L, currentPrefs.skippedVersions[pkg] ?: 0L)
                if (seenThrough > (seenVersions[pkg] ?: 0L)) seenVersions[pkg] = seenThrough
                val entry = mergePackage(local, results, cur, signatures, now, oem)
                if (entry == null) {
                    merged.remove(pkg)
                    continue
                }
                val best = StoreCatalog.actionableCandidate(entry, currentPrefs, signatures, local) {
                    appChecks.sources[it.storeId]?.confirms(it) == true
                }
                val foundNow = best?.takeIf {
                    results[it.storeId]?.let { result ->
                        result.checkedNow(pkg) && result.updates[pkg]?.versionCode == it.versionCode
                    } == true
                }
                val availableNow = foundNow != null && foundNow.versionCode > (previous?.versionCode ?: 0L)
                merged[pkg] = entry.copy(unread = best != null && (availableNow || old?.unread == true))
                if (foundNow != null && foundNow.versionCode > seenThrough) {
                    seenVersions[pkg] = foundNow.versionCode
                    discovered[pkg] = foundNow.versionCode
                }
            }
            val health = cur.storeState.health.toMutableMap()
            // Carry partial coverage only while a timed-out source is making progress. A persistent
            // failure must not prevent healthy packages from getting a fresh check on the next round.
            val resumeRound = scan.complete && results.values.any {
                it.nextPackage != null && it.confirmedVersions.size > it.checkedEarlier.size
            }
            for (id in storesToQuery) {
                val result = results.getValue(id)
                health[id] = StoreHealth(
                    consecutiveFailures = if (id in failed) (health[id]?.consecutiveFailures ?: 0) + 1 else 0,
                    lastError = result.error,
                    nextPackage = result.nextPackage,
                    confirmedVersions = if (resumeRound) result.confirmedVersions else emptyMap(),
                )
            }
            val complete = scan.complete && failed.isEmpty()
            cur.copy(storeState = cur.storeState.copy(
                updates = merged, signatures = signatures, health = health, lastAttemptAt = now,
                lastCheckedAt = if (complete) now else cur.storeState.lastCheckedAt,
                lastCheckComplete = complete, lastFailedStoreIds = failed, seenUpdateVersions = seenVersions,
                sourceChecks = checks,
                checkedStores = if (scan.complete) storesToQuery.toSet() else cur.storeState.checkedStores,
                checkedIncludeSystemApps = if (scan.complete) prefs.includeSystemApps else cur.storeState.checkedIncludeSystemApps,
                checkedFdroidMirror = if (scan.complete) {
                    if (StoreCatalog.ID_FDROID in storesToQuery) prefs.fdroidMirror else null
                } else cur.storeState.checkedFdroidMirror,
                checkedXiaomiGrayProbe = if (scan.complete) {
                    if (StoreCatalog.ID_XIAOMI in storesToQuery) prefs.xiaomiGrayProbe else null
                } else cur.storeState.checkedXiaomiGrayProbe,
            ))
        }
        if (scopeChanged) return null
        val finalState = stateStore.state.value
        return summary(finalState, storesToQuery.size, finalState.storeState.lastCheckComplete == true)
            .copy(newlyDiscovered = if (saved) discovered else emptyMap())
    }

    private fun recordSourceChecks(
        local: LocalInstalledApp,
        eligible: List<String>,
        results: Map<String, StoreQueryResult>,
        state: StoreState,
        now: Instant,
    ): StoreAppChecks {
        val prior = StoreCatalog.checksFor(state, local)
        val pkg = local.packageName
        val entries = buildMap {
            for (id in eligible) {
                val result = results[id]
                val previous = prior[id]
                val next = when {
                    result == null || pkg in result.unconfirmed -> (previous ?: StoreSourceCheck()).copy(pending = true)
                    pkg in result.checkedEarlier -> previous
                    else -> StoreSourceCheck(
                        confirmedAt = now,
                        versionCode = result.updates[pkg]?.versionCode?.takeIf { it > local.versionCode },
                    )
                }
                if (next != null) put(id, next)
            }
        }
        return StoreAppChecks(local.versionCode, local.signatureSha256, entries)
    }

    private fun mergePackage(
        local: LocalInstalledApp,
        results: Map<String, StoreQueryResult>,
        state: AppState,
        signatures: MutableMap<String, StoreSignatureRecord>,
        now: Instant,
        oem: String? = StoreSystemAppPolicy.deviceOemStoreId(),
    ): StoreAppUpdate? {
        val pkg = local.packageName
        val previous = state.storeState.updates[pkg]
        val prefs = state.settings.storePrefs
        val candidates = prefs.enabledStores.distinct().mapNotNull { id ->
            if (!StoreSystemAppPolicy.isStoreEligibleForApp(local, id, oem)) return@mapNotNull null
            val result = results[id]
            val fresh = result?.updates?.get(pkg)
            val old = previous?.candidates?.firstOrNull { it.storeId == id }
            val cached = old?.takeIf { result == null || !result.checkedNow(pkg) }
            val candidate = if (cached != null && (fresh == null || cached.versionCode > fresh.versionCode)) cached else fresh
            candidate?.takeIf { it.versionCode > local.versionCode }?.also { rel ->
                val key = state.storeState.signatureKey(pkg, id)
                if (rel === fresh && old?.versionCode == rel.versionCode && old.checksum.isNotBlank() &&
                    !rel.matchesArtifactChecksum(old.checksum)) signatures.remove(key)
                if (rel === fresh && local.signatureSha256.isNotBlank() && rel.signerSha256s.size == 1) {
                    val verdict = ApkVerifier.compareSignatures(local.signatureSha256.split('+').toSet(), rel.signerSha256s.toSet())
                    if (verdict == SignatureVerdict.MATCH && validSignatureVerdict(signatures[key], local.signatureSha256, rel) != SignatureVerdict.DIFFERENT) {
                        signatures[key] = StoreSignatureRecord("MATCH", local.signatureSha256, rel.versionCode, rel.checksum)
                    }
                }
            }
        }
        if (candidates.isEmpty()) return null
        return StoreAppUpdate(
            packageName = pkg, displayName = local.displayName, installedVersionCode = local.versionCode,
            installedVersionName = local.versionName, isSystemApp = local.isSystemApp, installedCertSha256 = local.signatureSha256,
            candidates = candidates,
            checkedAt = if (results.any { (id, r) -> StoreSystemAppPolicy.isStoreEligibleForApp(local, id, oem) && r.checkedNow(pkg) }) {
                now
            } else previous?.checkedAt ?: now,
            unread = previous?.unread == true,
        )
    }

    suspend fun checkSingleApp(local: LocalInstalledApp): SingleStoreCheckResult = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            val currentCode = runCatching { context.packageManager.getPackageInfo(local.packageName, 0).longVersionCode }.getOrNull()
            if (currentCode != local.versionCode) return@withLock SingleStoreCheckResult.INCOMPLETE
            val prefs = stateStore.state.value.settings.storePrefs
            if (!prefs.enabled) return@withLock SingleStoreCheckResult.NO_ELIGIBLE_STORE
            val oem = StoreSystemAppPolicy.deviceOemStoreId()
            val ids = prefs.enabledStores.distinct().filter { it in sources && StoreSystemAppPolicy.isStoreEligibleForApp(local, it, oem) }
            if (ids.isEmpty() || local.packageName in prefs.excludedPackages || (local.isSystemApp && !prefs.includeSystemApps)) {
                return@withLock SingleStoreCheckResult.NO_ELIGIBLE_STORE
            }
            val results = coroutineScope {
                ids.map { id -> async { id to sources.getValue(id).queryWithCoverage(listOf(local), 35_000L) } }.awaitAll().toMap()
            }
            var status = SingleStoreCheckResult.INCOMPLETE
            stateStore.update { cur ->
                val latestPrefs = cur.settings.storePrefs
                if (local.packageName in latestPrefs.excludedPackages || (local.isSystemApp && !latestPrefs.includeSystemApps)) {
                    status = SingleStoreCheckResult.NO_ELIGIBLE_STORE
                    return@update cur
                }
                var currentResults = if (prefs.fdroidMirror == latestPrefs.fdroidMirror) results else results - StoreCatalog.ID_FDROID
                if (prefs.xiaomiGrayProbe != latestPrefs.xiaomiGrayProbe) {
                    currentResults = currentResults - StoreCatalog.ID_XIAOMI
                }
                val sigs = cur.storeState.signatures.toMutableMap()
                val now = Instant.now()
                val entry = mergePackage(local, currentResults, cur, sigs, now, oem)
                val currentIds = latestPrefs.enabledStores.distinct().filter { it in sources && StoreSystemAppPolicy.isStoreEligibleForApp(local, it, oem) }
                val appChecks = recordSourceChecks(local, currentIds, currentResults, cur.storeState, now)
                val best = entry?.let {
                    StoreCatalog.actionableCandidate(it, latestPrefs, sigs, local, includeSkipped = true) { release ->
                        appChecks.sources[release.storeId]?.confirms(release) == true
                    }
                }
                status = when {
                    currentIds.isEmpty() -> SingleStoreCheckResult.NO_ELIGIBLE_STORE
                    best != null && currentResults[best.storeId]?.let {
                        it.checkedNow(local.packageName) && it.updates[local.packageName]?.versionCode == best.versionCode
                    } == true -> SingleStoreCheckResult.FOUND
                    currentIds.any { id -> currentResults[id]?.unconfirmed?.isNotEmpty() != false } -> SingleStoreCheckResult.INCOMPLETE
                    else -> SingleStoreCheckResult.UP_TO_DATE
                }
                val updates = if (entry == null) cur.storeState.updates - local.packageName
                    else cur.storeState.updates + (local.packageName to entry)
                val seen = cur.storeState.seenUpdateVersions
                val version = best?.versionCode?.takeIf { status == SingleStoreCheckResult.FOUND }
                val seenVersions = if (version != null && version > (seen[local.packageName] ?: 0L)) {
                    seen + (local.packageName to version)
                } else seen
                val checks = if (appChecks.sources.isEmpty()) cur.storeState.sourceChecks - local.packageName
                    else cur.storeState.sourceChecks + (local.packageName to appChecks)
                cur.copy(storeState = cur.storeState.copy(
                    updates = updates, signatures = sigs, seenUpdateVersions = seenVersions, sourceChecks = checks,
                ))
            }
            status
        }
    }

    /** 装包完成后即时清理已升至最新版本的记录与已追平的忽略标记，并保持更高版本候选的 sourceChecks 有效。 */
    suspend fun reconcilePackage(packageName: String) = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            val pkgInfo = runCatching {
                context.packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            }.getOrNull() ?: return@withLock
            val installedCode = pkgInfo.longVersionCode
            val installedName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: installedCode.toString()
            val installedCert = InstalledAppScanner.extractSignatureSha256(pkgInfo.signingInfo)
            stateStore.update { st ->
                val current = st.storeState.updates[packageName]
                val effectiveCert = installedCert.ifEmpty { current?.installedCertSha256.orEmpty() }
                val nextUpdates = if (current == null) {
                    st.storeState.updates
                } else {
                    val remaining = current.candidates.filter { it.versionCode > installedCode }
                    if (remaining.isEmpty()) {
                        st.storeState.updates - packageName
                    } else {
                        st.storeState.updates + (packageName to current.copy(
                            installedVersionCode = installedCode,
                            installedVersionName = installedName,
                            installedCertSha256 = effectiveCert,
                            candidates = remaining,
                        ))
                    }
                }
                val existingChecks = st.storeState.sourceChecks[packageName]
                val certChanged = current != null && current.installedCertSha256 != effectiveCert
                val versionChanged = current != null && current.installedVersionCode != installedCode
                val nextSourceChecks = when {
                    existingChecks == null -> st.storeState.sourceChecks
                    certChanged || (current != null && nextUpdates[packageName] == null) ->
                        st.storeState.sourceChecks - packageName
                    current == null && (
                        existingChecks.installedVersionCode != installedCode ||
                            existingChecks.installedCertSha256 != effectiveCert
                        ) -> st.storeState.sourceChecks - packageName
                    nextUpdates[packageName] != null && versionChanged -> {
                        if (existingChecks.installedCertSha256 != effectiveCert ||
                            existingChecks.installedVersionCode != current.installedVersionCode
                        ) {
                            st.storeState.sourceChecks - packageName
                        } else {
                            val survivingStores = nextUpdates.getValue(packageName).candidates.mapTo(HashSet()) { it.storeId }
                            val filteredSources = existingChecks.sources.filterKeys { it in survivingStores }
                            if (filteredSources.isEmpty()) {
                                st.storeState.sourceChecks - packageName
                            } else {
                                st.storeState.sourceChecks + (packageName to existingChecks.copy(
                                    installedVersionCode = installedCode,
                                    sources = filteredSources,
                                ))
                            }
                        }
                    }
                    else -> st.storeState.sourceChecks
                }
                val skippedThrough = st.settings.storePrefs.skippedVersions[packageName]
                val nextPrefs = if (skippedThrough != null && skippedThrough <= installedCode) {
                    st.settings.storePrefs.copy(skippedVersions = st.settings.storePrefs.skippedVersions - packageName)
                } else {
                    st.settings.storePrefs
                }
                val nextObserved = st.storeState.observedPreferencePackages.intersect(nextPrefs.trackedPackages)
                if (nextUpdates == st.storeState.updates &&
                    nextSourceChecks == st.storeState.sourceChecks &&
                    nextPrefs == st.settings.storePrefs &&
                    nextObserved == st.storeState.observedPreferencePackages
                ) {
                    st
                } else {
                    st.copy(
                        settings = st.settings.copy(storePrefs = nextPrefs),
                        storeState = st.storeState.copy(
                            updates = nextUpdates,
                            sourceChecks = nextSourceChecks,
                            observedPreferencePackages = nextObserved,
                        ),
                    )
                }
            }
        }
    }

    /** 根据全量本机应用扫描结果清理已在外部升级的过期更新记录与已追平的忽略版本号。 */
    suspend fun reconcileInstalledApps(scan: InstalledAppScan) = withContext(Dispatchers.IO) {
        if (scan.apps.isEmpty()) return@withContext
        checkMutex.withLock {
            stateStore.update { st -> reconcileInstalledAppsState(st, scan) }
        }
    }

    /** A queued uninstall broadcast may arrive after a reinstall or after a full check. */
    suspend fun removePackage(packageName: String): Boolean = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            if (!isConfirmedUninstalled(packageName)) return@withLock false
            stateStore.update { state ->
                state.withoutRemovedPackages(setOf(packageName), state.storeState.observedPreferencePackages - packageName)
            }
            true
        }
    }

    /** Catch uninstalls missed while stopped. A restored preference has no observation on this device yet. */
    suspend fun reconcileTrackedPackages() = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            val start = stateStore.state.value
            val tracked = start.settings.storePrefs.trackedPackages
            val observed = start.storeState.observedPreferencePackages
            if (tracked.isEmpty() && observed.isEmpty() || needsInstalledAppsPermission(context)) return@withLock
            val present = mutableSetOf<String>()
            val missing = mutableSetOf<String>()
            for (pkg in tracked) {
                when (installedOrArchived(pkg)) {
                    true -> present += pkg
                    false -> if (pkg in observed) missing += pkg
                    null -> Unit
                }
            }
            if (needsInstalledAppsPermission(context) ||
                (missing.isEmpty() && present.all { it in observed } && tracked.containsAll(observed))
            ) return@withLock
            stateStore.update { state ->
                val current = state.settings.storePrefs.trackedPackages
                val previous = state.storeState.observedPreferencePackages
                val removed = missing.intersect(current).intersect(previous)
                state.withoutRemovedPackages(removed, (previous + present).intersect(current) - removed)
            }
        }
    }

    internal fun isConfirmedUninstalled(packageName: String): Boolean =
        !needsInstalledAppsPermission(context) && installedOrArchived(packageName) == false

    private fun installedOrArchived(packageName: String): Boolean? = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 35) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.MATCH_ARCHIVED_PACKAGES))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: RuntimeException) {
        null
    }

    private fun AppState.withoutRemovedPackages(removed: Set<String>, observed: Set<String>): AppState {
        if (removed.isEmpty()) {
            return if (observed == storeState.observedPreferencePackages) this
            else copy(storeState = storeState.copy(observedPreferencePackages = observed))
        }
        val prefs = settings.storePrefs
        return copy(
            settings = settings.copy(storePrefs = prefs.copy(
                excludedPackages = prefs.excludedPackages - removed,
                skippedVersions = prefs.skippedVersions - removed,
                pinnedSources = prefs.pinnedSources - removed,
            )),
            storeState = storeState.copy(
                updates = storeState.updates - removed,
                sourceChecks = storeState.sourceChecks - removed,
                signatures = storeState.signatures.filterKeys { it.substringBefore('|') !in removed },
                health = storeState.health.mapValues { (_, health) ->
                    if (removed.none { it in health.confirmedVersions }) health
                    else health.copy(confirmedVersions = health.confirmedVersions - removed)
                },
                observedPreferencePackages = observed,
            ),
        )
    }

    private fun summary(state: AppState, checked: Int, complete: Boolean) = StoreCheckSummary(
        checkedStores = checked,
        failedStores = state.storeState.lastFailedStoreIds,
        updatableCount = state.storeState.updates.values.count {
            StoreCatalog.confirmedCandidate(it, state.settings.storePrefs, state.storeState) != null
        },
        newlyDiscovered = emptyMap(),
        complete = complete,
    )

    companion object {
        private const val PER_STORE_TIMEOUT_MS = 90_000L
        private val AUTO_CHECK_THROTTLE = Duration.ofMinutes(30)

        internal fun reconcileInstalledAppsState(st: AppState, scan: InstalledAppScan): AppState {
            if (scan.apps.isEmpty()) return st
            val byPkg = scan.apps.associateBy { it.packageName }
            var updatesChanged = false
            var checksChanged = false
            val nextUpdates = st.storeState.updates.toMutableMap()
            val nextChecks = st.storeState.sourceChecks.toMutableMap()
            for ((pkg, entry) in st.storeState.updates) {
                val local = byPkg[pkg] ?: continue
                val remaining = entry.candidates.filter { it.versionCode > local.versionCode }
                if (remaining.isEmpty()) {
                    nextUpdates.remove(pkg)
                    updatesChanged = true
                    if (nextChecks.remove(pkg) != null) checksChanged = true
                } else if (
                    remaining.size != entry.candidates.size ||
                    entry.installedVersionCode != local.versionCode ||
                    entry.installedVersionName != local.versionName ||
                    entry.installedCertSha256 != local.signatureSha256
                ) {
                    nextUpdates[pkg] = entry.copy(
                        installedVersionCode = local.versionCode,
                        installedVersionName = local.versionName,
                        installedCertSha256 = local.signatureSha256,
                        candidates = remaining,
                    )
                    updatesChanged = true
                    val existingChecks = nextChecks[pkg]
                    if (existingChecks != null) {
                        val certChanged = entry.installedCertSha256 != local.signatureSha256
                        val versionChanged = entry.installedVersionCode != local.versionCode
                        if (certChanged ||
                            existingChecks.installedCertSha256 != local.signatureSha256
                        ) {
                            nextChecks.remove(pkg)
                            checksChanged = true
                        } else if (versionChanged) {
                            if (existingChecks.installedVersionCode != entry.installedVersionCode) {
                                nextChecks.remove(pkg)
                            } else {
                                val survivingStores = remaining.mapTo(HashSet()) { it.storeId }
                                val filteredSources = existingChecks.sources.filterKeys { it in survivingStores }
                                if (filteredSources.isEmpty()) {
                                    nextChecks.remove(pkg)
                                } else {
                                    nextChecks[pkg] = existingChecks.copy(
                                        installedVersionCode = local.versionCode,
                                        sources = filteredSources,
                                    )
                                }
                            }
                            checksChanged = true
                        }
                    }
                }
            }
            val nextSkipped = st.settings.storePrefs.skippedVersions.filterNot { (pkg, skippedThrough) ->
                val local = byPkg[pkg]
                local != null && skippedThrough <= local.versionCode
            }
            val skippedChanged = nextSkipped.size != st.settings.storePrefs.skippedVersions.size
            if (!updatesChanged && !checksChanged && !skippedChanged) return st
            val nextPrefs = if (skippedChanged) {
                st.settings.storePrefs.copy(skippedVersions = nextSkipped)
            } else {
                st.settings.storePrefs
            }
            val nextObserved = st.storeState.observedPreferencePackages.intersect(nextPrefs.trackedPackages)
            return st.copy(
                settings = st.settings.copy(storePrefs = nextPrefs),
                storeState = st.storeState.copy(
                    updates = if (updatesChanged) nextUpdates else st.storeState.updates,
                    sourceChecks = if (checksChanged) nextChecks else st.storeState.sourceChecks,
                    observedPreferencePackages = nextObserved,
                ),
            )
        }

        /** 校验签名缓存是否仍与当前本机证书一致；若重装后证书变更则视为 UNKNOWN。 */
        internal fun validSignatureVerdict(
            record: StoreSignatureRecord?,
            localCertSha256: String,
            candidate: StoreReleaseInfo? = null,
        ): SignatureVerdict = StoreCatalog.validSignatureVerdict(record, localCertSha256, candidate)
    }
}
