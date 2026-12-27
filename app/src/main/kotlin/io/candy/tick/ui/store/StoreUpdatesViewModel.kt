package io.candy.tick.ui.store

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.candy.tick.data.AppStateStore
import io.candy.tick.data.model.StoreAppUpdate
import io.candy.tick.data.model.StorePreferences
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.model.StoreSignatureRecord
import io.candy.tick.data.model.StoreSourceCheck
import io.candy.tick.data.model.StoreState
import io.candy.tick.data.model.withStorePreferenceFor
import io.candy.tick.data.store.InstalledAppCache
import io.candy.tick.data.store.InstalledAppScan
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreSystemAppPolicy
import io.candy.tick.data.store.StoreCheckSummary
import io.candy.tick.data.store.SingleStoreCheckResult
import io.candy.tick.data.store.StoreCheckProgress
import io.candy.tick.data.store.ManualDownloadState
import io.candy.tick.data.store.ManualLookupResult
import io.candy.tick.data.store.StoreDownloadHost
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.data.store.StoreUpdateChecker
import io.candy.tick.util.runQuietly
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class StoreFilterTab { UPDATABLE, ALL_INSTALLED, SKIPPED }

@Immutable
data class StoreUpdateRowItem(
    val local: LocalInstalledApp,
    val update: StoreAppUpdate?,
    val best: StoreReleaseInfo?,
    val skippedThrough: Long?,
    val task: StoreTaskState?,
    val sourceChecks: Map<String, StoreSourceCheck?> = emptyMap(),
    val downloadedBytes: Long = 0L,
    val isExcluded: Boolean = false,
) {
    fun isVersionSkipped(versionCode: Long): Boolean = skippedThrough?.let { versionCode <= it } == true
    val hasActiveSkip: Boolean get() = !isExcluded && skippedThrough != null && skippedThrough > local.versionCode
    val hasNewerThanSkipped: Boolean get() = !isExcluded && best != null && skippedThrough != null && best.versionCode > skippedThrough
    val isSkipped: Boolean get() = hasActiveSkip && !hasNewerThanSkipped
    fun isConfirmed(release: StoreReleaseInfo): Boolean = sourceChecks[release.storeId]?.confirms(release) == true
    val hasPendingCandidate: Boolean get() = !isExcluded && best?.let { !isConfirmed(it) } == true && !isSkipped
    val hasAvailableUpdate: Boolean get() = !isExcluded && best?.let(::isConfirmed) == true && !isSkipped

    // A manually selected alternative stays installable in its own source sheet.
    val recommendedTask: StoreTaskState?
        get() = when {
            isExcluded -> null
            task is StoreTaskState.ReadyToInstall && (isSkipped || !task.matches(best)) -> null
            task is StoreTaskState.Failed && isSkipped -> null
            else -> task
        }

    val displayedRelease: StoreReleaseInfo?
        get() {
            val active = recommendedTask ?: return best
            return update?.candidates?.firstOrNull { release ->
                release.storeId == active.storeId && when (active) {
                    is StoreTaskState.Failed -> release.versionCode == active.versionCode
                    is StoreTaskState.ReadyToInstall -> active.matches(release)
                    else -> release.versionName == active.versionName
                }
            }
        }
}

@Immutable
data class StoreUpdatesUiState(
    val enabledStores: List<String> = emptyList(),
    val updatable: List<StoreUpdateRowItem> = emptyList(),
    val allInstalled: List<StoreUpdateRowItem> = emptyList(),
    val skipped: List<StoreUpdateRowItem> = emptyList(),
    val lastCheckedAt: Instant? = null,
    val refreshing: Boolean = false,
    val installedLoaded: Boolean = true,
    val hasCachedUpdates: Boolean = false,
    val signatures: Map<String, StoreSignatureRecord> = emptyMap(),
    val lastCheckComplete: Boolean? = null,
    val needsScopeCheck: Boolean = false,
    val failedStores: Map<String, String?> = emptyMap(),
    val autoInstall: Boolean = true,
    val pinnedSources: Map<String, String> = emptyMap(),
    val downloadedCount: Int = 0,
    val downloadedCacheBytes: Long = 0L,
    val includeSystemApps: Boolean = false,
    val installedSortMode: io.candy.tick.data.model.InstalledAppSortMode = io.candy.tick.data.model.InstalledAppSortMode.NAME,
    val installedSortAscending: Boolean = true,
    val excludedCount: Int = 0,
) {
    val availableCount: Int get() = updatable.count { it.hasAvailableUpdate }
    val pendingCandidateCount: Int get() = updatable.count { it.hasPendingCandidate }
    val scannedAppCount: Int get() = (allInstalled.size - excludedCount).coerceAtLeast(0)
}

internal data class StoreBatchPlan(
    val downloads: List<Pair<LocalInstalledApp, StoreReleaseInfo>>,
    val ready: List<Pair<String, StoreTaskState.ReadyToInstall>>,
) {
    val count: Int get() = downloads.size + ready.size
    val estimatedBytes: Long? get() = downloads.sumOf { it.second.exactSizeBytes?.takeIf { bytes -> bytes > 0L } ?: return null }
}

internal fun StoreUpdatesUiState.batchPlan(canInstall: Boolean): StoreBatchPlan {
    val downloads = mutableListOf<Pair<LocalInstalledApp, StoreReleaseInfo>>()
    val ready = mutableListOf<Pair<String, StoreTaskState.ReadyToInstall>>()
    for (row in updatable) {
        val release = row.best ?: continue
        if (row.isSkipped) continue
        when (val task = row.recommendedTask) {
            null, is StoreTaskState.Failed -> if (row.isConfirmed(release)) downloads += row.local to release
            is StoreTaskState.ReadyToInstall -> if ((canInstall || task.extraFileNames.isEmpty()) && autoInstall && task.signatureVerified && !task.is32BitWarning) {
                ready += row.local.packageName to task
            }
            else -> Unit
        }
    }
    return StoreBatchPlan(downloads, ready)
}

class StoreUpdatesViewModel(
    app: Application,
    private val stateStore: AppStateStore,
    private val installedCache: InstalledAppCache,
    private val checker: StoreUpdateChecker,
    private val downloadHost: StoreDownloadHost,
) : AndroidViewModel(app) {

    private val refreshingFlow = MutableStateFlow(false)
    /** 独立暴露检查进度流，避免每完成一家商店就重算整个百行应用列表并触发整页重组。 */
    val checkProgress: StateFlow<StoreCheckProgress?> = checker.progress
    val checking: StateFlow<Boolean> = checker.checking
    val manualDownloadState: StateFlow<ManualDownloadState> = downloadHost.manualState
    /** 与 refresh() 主线程同步更新，供下拉刷新头同步回读，避免 uiState 异步合流导致刷新头先收起再重弹。 */
    val refreshing: StateFlow<Boolean> = refreshingFlow.asStateFlow()
    private val installedRefreshingFlow = MutableStateFlow(false)
    val installedRefreshing: StateFlow<Boolean> = installedRefreshingFlow.asStateFlow()
    private val skippedRefreshingFlow = MutableStateFlow(false)
    val skippedRefreshing: StateFlow<Boolean> = skippedRefreshingFlow.asStateFlow()
    private val _singleCheckPackage = MutableStateFlow<String?>(null)
    val singleCheckPackage: StateFlow<String?> = _singleCheckPackage.asStateFlow()

    private val storeSlice = stateStore.state
        .map { Triple(it.settings.storePrefs, it.storeState, it.settings.autoInstallDownload) }
        .distinctUntilChanged()

    val tasks = downloadHost.states

    val uiState: StateFlow<StoreUpdatesUiState> = combine(
        storeSlice,
        installedCache.scan,
        tasks.distinctUntilChanged { before, after ->
            before.keys == after.keys && before.all { (pkg, old) ->
                val current = after[pkg]
                old == current || (old is StoreTaskState.Downloading && current is StoreTaskState.Downloading &&
                    old.storeId == current.storeId && old.versionName == current.versionName)
            }
        },
        refreshingFlow,
    ) { slice, installed, tasks, refreshing ->
        buildUiState(slice.first, slice.second, installed, tasks, refreshing, slice.third)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = buildUiState(
            prefs = stateStore.state.value.settings.storePrefs,
            storeState = stateStore.state.value.storeState,
            installed = installedCache.scan.value,
            tasks = downloadHost.states.value,
            refreshing = false,
            autoInstall = stateStore.state.value.settings.autoInstallDownload,
        ),
    )

    init {
        viewModelScope.launch {
            val state = stateStore.state.value
            val prefs = state.settings.storePrefs
            if (state.storeState.lastCheckComplete != null) installedCache.ensureLoaded(prefs.includeSystemApps)
        }
    }

    fun refresh(onComplete: ((StoreCheckSummary) -> Unit)? = null) {
        if (!refreshingFlow.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            var summary: StoreCheckSummary? = null
            try {
                summary = checker.checkAll(force = true)
            } finally {
                // 批量商店常在 200~400ms 返回，补足最短停留时间避免「正在检查」状态一闪而过
                val remaining = MIN_REFRESH_DISPLAY_MS - (SystemClock.elapsedRealtime() - startedAt)
                if (remaining > 0L) delay(remaining)
                refreshingFlow.value = false
                summary?.let { onComplete?.invoke(it) }
            }
        }
    }

    /** 仅重扫本机已安装应用列表并与本地状态核对，不发商店网络请求、不干扰「可更新」检查态。 */
    fun refreshInstalledApps() {
        if (!installedRefreshingFlow.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                runQuietly {
                    val prefs = stateStore.state.value.settings.storePrefs
                    val scan = installedCache.refresh(prefs.includeSystemApps)
                    checker.reconcileInstalledApps(scan)
                }
            } finally {
                val remaining = MIN_LOCAL_REFRESH_DISPLAY_MS - (SystemClock.elapsedRealtime() - startedAt)
                if (remaining > 0L) delay(remaining)
                installedRefreshingFlow.value = false
            }
        }
    }

    /** 仅刷新「已忽略」页签：重扫本机状态清理已卸载/已升级项，并对当前已忽略应用精准复查是否有更高版本。 */
    fun refreshSkippedApps() {
        if (!skippedRefreshingFlow.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                var scanned: InstalledAppScan? = null
                runQuietly {
                    val prefs = stateStore.state.value.settings.storePrefs
                    scanned = installedCache.refresh(prefs.includeSystemApps).also {
                        checker.reconcileInstalledApps(it)
                    }
                }
                val latestScan = scanned
                if (latestScan != null) {
                    val latestPrefs = stateStore.state.value.settings.storePrefs
                    val skippedApps = latestScan.apps.filter { local ->
                        val skippedThrough = latestPrefs.skippedVersions[local.packageName]
                        skippedThrough != null &&
                            skippedThrough > local.versionCode &&
                            local.packageName !in latestPrefs.excludedPackages &&
                            (latestPrefs.includeSystemApps || !local.isSystemApp)
                    }
                    for (local in skippedApps) {
                        runQuietly { checker.checkSingleApp(local) }
                    }
                }
            } finally {
                val remaining = MIN_LOCAL_REFRESH_DISPLAY_MS - (SystemClock.elapsedRealtime() - startedAt)
                if (remaining > 0L) delay(remaining)
                skippedRefreshingFlow.value = false
            }
        }
    }

    private fun buildUiState(
        prefs: StorePreferences,
        storeState: StoreState,
        installed: InstalledAppScan?,
        tasks: Map<String, StoreTaskState>,
        refreshing: Boolean,
        autoInstall: Boolean,
    ): StoreUpdatesUiState {
        val updates = storeState.updates
        val sigs = storeState.signatures
        val oem = StoreSystemAppPolicy.deviceOemStoreId()
        val rows = installed?.apps.orEmpty().filter { prefs.includeSystemApps || !it.isSystemApp }.map { local ->
            val excluded = local.packageName in prefs.excludedPackages
            val rawUpd = if (excluded) null else updates[local.packageName]
            val filteredCandidates = rawUpd?.let { StoreCatalog.eligibleCandidates(it, prefs, local) }.orEmpty()
            val upd = if (rawUpd != null && filteredCandidates.isNotEmpty()) {
                rawUpd.copy(candidates = filteredCandidates)
            } else null
            val best = upd?.let {
                StoreCatalog.confirmedCandidate(it, prefs, storeState, local)
                    ?: StoreCatalog.actionableCandidate(it, prefs, sigs, local)
                    ?: StoreCatalog.actionableCandidate(it, prefs, sigs, local, includeSkipped = true)
            }
            val results = if (excluded) emptyMap() else StoreCatalog.checksFor(storeState, local)
            StoreUpdateRowItem(
                local = local,
                update = upd,
                best = best,
                skippedThrough = if (excluded) null else prefs.skippedVersions[local.packageName],
                task = if (excluded) null else tasks[local.packageName]?.takeUnless { task ->
                    task is StoreTaskState.Failed && filteredCandidates.none {
                        it.storeId == task.storeId && it.versionCode == task.versionCode
                    }
                },
                sourceChecks = if (excluded) emptyMap() else prefs.enabledStores
                    .filter { StoreSystemAppPolicy.isStoreEligibleForApp(local, it, oem) }
                    .associateWith { results[it] },
                downloadedBytes = storeState.downloaded[local.packageName]?.store?.verifiedLengths?.sum() ?: 0L,
                isExcluded = excluded,
            )
        }
        val clearableDownloads = storeState.downloaded.entries.filter { (pkg, _) ->
            val t = tasks[pkg]
            t !is StoreTaskState.Downloading && t !is StoreTaskState.Verifying && t !is StoreTaskState.Installing
        }
        return StoreUpdatesUiState(
            enabledStores = prefs.enabledStores,
            // 进行中或失败的任务保留在「可更新」页，避免签名不兼容自动过滤后卡片静默消失、用户看不到红字原因；
            // 同状态内用户应用默认排在系统应用前，便于快速定位日常更新。
            updatable = rows.filter { !it.isExcluded && ((it.best != null && !it.isSkipped) || it.recommendedTask != null) }
                .sortedWith(
                    compareBy<StoreUpdateRowItem> { it.hasPendingCandidate && it.recommendedTask == null }
                        .thenBy { it.local.isSystemApp },
                ),
            allInstalled = rows,
            skipped = rows.filter { !it.isExcluded && it.isSkipped },
            lastCheckedAt = storeState.lastCheckedAt,
            refreshing = refreshing,
            installedLoaded = installed != null,
            hasCachedUpdates = updates.values.any { it.candidates.isNotEmpty() },
            signatures = sigs,
            lastCheckComplete = storeState.effectiveLastCheckComplete(prefs, installed?.complete),
            needsScopeCheck = storeState.needsScopeCheck(prefs),
            failedStores = storeState.lastFailedStoreIds.filter { it in prefs.enabledStores }
                .associateWith { storeState.health[it]?.lastError },
            autoInstall = autoInstall,
            pinnedSources = prefs.pinnedSources,
            downloadedCount = clearableDownloads.size,
            downloadedCacheBytes = clearableDownloads.sumOf { it.value.store?.verifiedLengths?.sum() ?: 0L },
            includeSystemApps = prefs.includeSystemApps,
            installedSortMode = prefs.installedSortMode,
            installedSortAscending = prefs.installedSortAscending,
            excludedCount = rows.count { it.isExcluded },
        )
    }

    fun selectInstalledSort(mode: io.candy.tick.data.model.InstalledAppSortMode) {
        viewModelScope.launch {
            stateStore.update { st ->
                val prefs = st.settings.storePrefs
                val nextAscending = if (prefs.installedSortMode == mode) !prefs.installedSortAscending else mode.defaultAscending
                st.copy(
                    settings = st.settings.copy(
                        storePrefs = prefs.copy(
                            installedSortMode = mode,
                            installedSortAscending = nextAscending,
                        ),
                    ),
                )
            }
        }
    }

    fun startUpdate(local: LocalInstalledApp, release: StoreReleaseInfo, meteredConfirmed: Boolean) {
        downloadHost.startUpdate(local, release, meteredConfirmed)
    }

    fun checkSingleApp(local: LocalInstalledApp, onDone: (SingleStoreCheckResult) -> Unit) {
        if (!_singleCheckPackage.compareAndSet(null, local.packageName)) return
        viewModelScope.launch {
            try {
                onDone(checker.checkSingleApp(local))
            } finally {
                _singleCheckPackage.value = null
            }
        }
    }

    internal fun updateAll(plan: StoreBatchPlan, meteredConfirmed: Boolean, canInstall: Boolean): Int {
        // A confirmation applies only to the packages and versions shown when it opened.
        val current = uiState.value.batchPlan(canInstall)
        val downloads = current.downloads.filter { (app, release) ->
            plan.downloads.any { (approvedApp, approvedRelease) ->
                approvedApp.packageName == app.packageName && approvedRelease == release
            }
        }
        val installs = current.ready.count { (pkg, expected) ->
            (pkg to expected) in plan.ready && downloadHost.installReady(pkg, expected, requestPermission = false)
        }
        return installs + downloadHost.updateAll(downloads, meteredConfirmed)
    }

    fun installReady(packageName: String, expected: StoreTaskState.ReadyToInstall) {
        downloadHost.installReady(packageName, expected)
    }

    fun cancelDownload(packageName: String) = downloadHost.cancel(packageName)

    suspend fun lookupManualLatest(local: LocalInstalledApp, storeId: String): ManualLookupResult =
        downloadHost.lookupLatest(local, storeId)

    fun startManualDownload(local: LocalInstalledApp, release: StoreReleaseInfo, meteredConfirmed: Boolean): Boolean =
        downloadHost.startManualDownload(local, release, meteredConfirmed)

    fun installManualReady(packageName: String) = downloadHost.installManualReady(packageName)

    fun cancelManualDownload() = downloadHost.cancelManualDownload()

    fun clearManualFailure() = downloadHost.clearManualFailure()

    fun clearFailure(packageName: String) = downloadHost.clearFailure(packageName)

    fun deleteDownloaded(packageName: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            val freed = downloadHost.deleteDownloaded(packageName)
            onDone(freed)
        }
    }

    fun clearAllDownloaded(onDone: (Long) -> Unit) {
        viewModelScope.launch {
            val freed = downloadHost.clearAllDownloaded()
            onDone(freed)
        }
    }

    fun setSkippedVersion(packageName: String, versionCode: Long?, expected: Long? = null) {
        if (versionCode != null && expected == null) downloadHost.clearFailure(packageName)
        updatePreference(packageName) { prefs ->
            val skipped = prefs.skippedVersions
            if (expected != null && skipped[packageName] != expected) prefs
            else prefs.copy(skippedVersions = if (versionCode == null) skipped - packageName else skipped + (packageName to versionCode))
        }
    }

    fun skipAllUpdatable(targets: List<Pair<String, Long>>): Map<String, Long?> {
        if (targets.isEmpty()) return emptyMap()
        targets.forEach { (pkg, _) -> downloadHost.clearFailure(pkg) }
        val currentSkipped = stateStore.state.value.settings.storePrefs.skippedVersions
        val previous = targets.associate { (pkg, _) -> pkg to currentSkipped[pkg] }
        viewModelScope.launch {
            stateStore.update { st ->
                targets.fold(st) { acc, (pkg, code) ->
                    acc.withStorePreferenceFor(pkg, observed = true) { prefs ->
                        prefs.copy(skippedVersions = prefs.skippedVersions + (pkg to code))
                    }
                }
            }
        }
        return previous
    }

    fun unskipAll(packages: List<String>): Map<String, Long?> {
        if (packages.isEmpty()) return emptyMap()
        val currentSkipped = stateStore.state.value.settings.storePrefs.skippedVersions
        val previous = packages.mapNotNull { pkg -> currentSkipped[pkg]?.let { pkg to it } }.toMap()
        if (previous.isEmpty()) return emptyMap()
        viewModelScope.launch {
            stateStore.update { st ->
                previous.keys.fold(st) { acc, pkg ->
                    acc.withStorePreferenceFor(pkg, observed = true) { prefs ->
                        prefs.copy(skippedVersions = prefs.skippedVersions - pkg)
                    }
                }
            }
        }
        return previous
    }

    fun restoreSkippedVersions(previous: Map<String, Long?>) {
        if (previous.isEmpty()) return
        viewModelScope.launch {
            stateStore.update { st ->
                previous.entries.fold(st) { acc, (pkg, code) ->
                    acc.withStorePreferenceFor(pkg, observed = true) { prefs ->
                        val next = if (code == null) prefs.skippedVersions - pkg else prefs.skippedVersions + (pkg to code)
                        prefs.copy(skippedVersions = next)
                    }
                }
            }
        }
    }

    fun cancelAllDownloads(packages: List<String>): Int =
        downloadHost.cancelAll(packages)

    fun excludePackage(packageName: String) {
        downloadHost.cancel(packageName)
        downloadHost.clearFailure(packageName)
        updatePreference(packageName) { it.copy(excludedPackages = it.excludedPackages + packageName) }
    }

    fun unexcludePackage(packageName: String) {
        updatePreference(packageName) { it.copy(excludedPackages = it.excludedPackages - packageName) }
    }

    fun unexcludeAll(packages: List<String>): Set<String> {
        if (packages.isEmpty()) return emptySet()
        val currentExcluded = stateStore.state.value.settings.storePrefs.excludedPackages
        val targetSet = packages.filterTo(LinkedHashSet()) { it in currentExcluded }
        if (targetSet.isEmpty()) return emptySet()
        viewModelScope.launch {
            stateStore.update { st ->
                targetSet.fold(st) { acc, pkg ->
                    acc.withStorePreferenceFor(pkg, observed = true) { prefs ->
                        prefs.copy(excludedPackages = prefs.excludedPackages - pkg)
                    }
                }
            }
        }
        return targetSet
    }

    fun restoreExcludedPackages(packages: Set<String>) {
        if (packages.isEmpty()) return
        viewModelScope.launch {
            stateStore.update { st ->
                packages.fold(st) { acc, pkg ->
                    acc.withStorePreferenceFor(pkg, observed = true) { prefs ->
                        prefs.copy(excludedPackages = prefs.excludedPackages + pkg)
                    }
                }
            }
        }
    }

    fun pinSource(packageName: String, storeId: String?) {
        updatePreference(packageName) { prefs ->
            val pins = if (storeId == null) prefs.pinnedSources - packageName else prefs.pinnedSources + (packageName to storeId)
            prefs.copy(pinnedSources = pins)
        }
    }

    fun clearSignatureVerdict(packageName: String, storeId: String) {
        downloadHost.clearFailure(packageName)
        viewModelScope.launch {
            stateStore.update { st ->
                val key = st.storeState.signatureKey(packageName, storeId)
                if (key !in st.storeState.signatures) st
                else st.copy(storeState = st.storeState.copy(signatures = st.storeState.signatures - key))
            }
        }
    }

    private fun updatePreference(packageName: String, change: (StorePreferences) -> StorePreferences) {
        viewModelScope.launch {
            stateStore.update { st ->
                st.withStorePreferenceFor(packageName, observed = true, transform = change)
            }
        }
    }

    fun isMeteredNetwork(): Boolean =
        !(getApplication<Application>() as io.candy.tick.CandyTickApp).container.networkMonitor.isUnmetered()

    fun shouldPromptMetered(sizeBytes: Long): Boolean {
        if (!isMeteredNetwork()) return false
        return stateStore.state.value.settings.storePrefs.meteredDownloadPolicy.requiresConfirmation(sizeBytes)
    }

    companion object {
        private const val MIN_REFRESH_DISPLAY_MS = 700L
        private const val MIN_LOCAL_REFRESH_DISPLAY_MS = 380L
    }
}
