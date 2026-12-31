package io.candy.tick.ui.inspect

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.candy.tick.di.AppContainer
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.AppSortMode
import io.candy.tick.inspect.InspectAppItem
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.PackageChangeKind
import io.candy.tick.inspect.SnapshotAppRecord
import io.candy.tick.inspect.SnapshotDiffItem
import io.candy.tick.inspect.SnapshotMeta
import io.candy.tick.inspect.appFilterBitmask
import io.candy.tick.inspect.snapshot.SnapshotDiffPayload
import io.candy.tick.inspect.snapshot.SnapshotDiffer
import io.candy.tick.inspect.snapshot.SnapshotPackageStamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

import androidx.compose.runtime.Immutable
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private const val SNAPSHOT_CAPTURE_MIN_DWELL_MS = 420L
private val SEARCH_SPLIT_REGEX = Regex("\\s+")

@Immutable
internal data class SnapshotUiState(
    val loading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val capturing: Boolean = false,
    val snapshots: List<SnapshotMeta> = emptyList(),
    val activeTimestamp: Long? = null,
    val currentAppCount: Int = 0,
    val diffs: List<SnapshotDiffItem> = emptyList(),
)

private data class InspectAppFilterKey(
    val showOverlays: Boolean,
    val showSystemFrameworkApps: Boolean,
    val showSystemApps: Boolean,
    val show64BitApps: Boolean,
    val show32BitApps: Boolean,
    val bitmask: Int,
)

private data class InspectAppSortKey(
    val sortMode: AppSortMode,
    val sortAscending: Boolean,
)

private fun InspectPrefs.toFilterKey() = InspectAppFilterKey(
    showOverlays = showOverlays,
    showSystemFrameworkApps = showSystemFrameworkApps,
    showSystemApps = showSystemApps,
    show64BitApps = show64BitApps,
    show32BitApps = show32BitApps,
    bitmask = appFilterBitmask(),
)

private fun InspectPrefs.toSortKey() = InspectAppSortKey(
    sortMode = sortMode,
    sortAscending = sortAscending,
)

private fun filterVisibleSnapshotDiffs(
    diffs: List<SnapshotDiffItem>,
    hideNoCompChange: Boolean,
): List<SnapshotDiffItem> = if (!hideNoCompChange) {
    diffs
} else {
    diffs.filter { item ->
        item.isNewInstalled ||
            item.isDeleted ||
            item.hasComponentChanges
    }
}

private fun filterVisibleSnapshotDiffs(
    diffs: List<SnapshotDiffItem>,
    prefs: InspectPrefs,
): List<SnapshotDiffItem> = filterVisibleSnapshotDiffs(diffs, prefs.snapshotHideNoCompChange)

internal fun filterInspectBaseApps(
    apps: List<InspectAppItem>,
    prefs: InspectPrefs,
): List<InspectAppItem> = filterInspectBaseApps(apps, prefs.toFilterKey())

private fun filterInspectBaseApps(
    apps: List<InspectAppItem>,
    filter: InspectAppFilterKey,
): List<InspectAppItem> = apps.filter { app ->
    val passSystem = when {
        app.isOverlay -> filter.showOverlays
        app.isSystemFramework -> filter.showSystemFrameworkApps
        app.isSystem -> filter.showSystemApps
        else -> true
    }
    val passAbi = when {
        AbiCode.is64Bit(app.abi) -> filter.show64BitApps
        AbiCode.is32Bit(app.abi) -> filter.show32BitApps
        else -> true
    }
    passSystem && passAbi
}

private fun sortInspectApps(
    apps: List<InspectAppItem>,
    sortMode: AppSortMode,
    sortAscending: Boolean,
): List<InspectAppItem> {
    if (apps.size <= 1) return apps
    val collator = java.text.Collator.getInstance().apply {
        strength = java.text.Collator.SECONDARY
    }
    val collationCache = HashMap<String, java.text.CollationKey>(apps.size)
    fun nameKey(label: String): java.text.CollationKey =
        collationCache.getOrPut(label) { collator.getCollationKey(label) }
    fun compareNames(a: InspectAppItem, b: InspectAppItem): Int {
        val c = nameKey(a.label).compareTo(nameKey(b.label))
        return if (c != 0) c else a.packageName.compareTo(b.packageName)
    }
    val asc = sortAscending
    return when (sortMode) {
        AppSortMode.NAME -> apps.sortedWith { a, b ->
            val c = compareNames(a, b)
            if (asc) c else -c
        }
        AppSortMode.UPDATE_TIME -> apps.sortedWith { a, b ->
            val c = a.lastUpdateTime.compareTo(b.lastUpdateTime)
            if (c != 0) if (asc) c else -c else compareNames(a, b)
        }
        AppSortMode.INSTALL_TIME -> apps.sortedWith { a, b ->
            val c = a.firstInstallTime.compareTo(b.firstInstallTime)
            if (c != 0) if (asc) c else -c else compareNames(a, b)
        }
        AppSortMode.SIZE -> apps.sortedWith { a, b ->
            val c = a.packageSizeBytes.compareTo(b.packageSizeBytes)
            if (c != 0) if (asc) c else -c else compareNames(a, b)
        }
        AppSortMode.TARGET_API -> apps.sortedWith { a, b ->
            val c = a.targetSdk.compareTo(b.targetSdk)
            if (c != 0) if (asc) c else -c else compareNames(a, b)
        }
    }
}

internal class InspectViewModel(
    private val container: AppContainer,
) : ViewModel() {

    val prefs: StateFlow<InspectPrefs> = container.inspectPrefsStore.state

    private val initialPrefs = container.inspectPrefsStore.current
    private val initialCachedApps = container.appInspector.peekCachedApps()
    private val initialBaseFiltered = if (initialCachedApps.isNotEmpty()) {
        filterInspectBaseApps(initialCachedApps, initialPrefs)
    } else {
        emptyList()
    }
    private val initialFilteredApps = if (initialBaseFiltered.isNotEmpty()) {
        sortInspectApps(initialBaseFiltered, initialPrefs.sortMode, initialPrefs.sortAscending)
    } else {
        emptyList()
    }
    private val initialAppsBaseCount = if (initialCachedApps.isNotEmpty()) {
        initialBaseFiltered.size
    } else {
        container.inspectPrefsStore.cachedAppsTabCount(initialPrefs.appFilterBitmask()) ?: 0
    }
    private val initialContentChangedLabel =
        container.appContext.getString(io.candy.tick.R.string.inspect_snap_content_changed)
    private val initialPrewarmedSnapshot =
        container.snapshotDiffLoader.peekPrewarmed(
            useIec = initialPrefs.snapshotUseIecUnit,
            contentChangedLabel = initialContentChangedLabel,
        )
    private val initialSnapshotState = if (initialPrewarmedSnapshot != null) {
        SnapshotUiState(
            loading = false,
            hasLoadedOnce = true,
            snapshots = initialPrewarmedSnapshot.snapshots,
            activeTimestamp = initialPrewarmedSnapshot.activeTimestamp,
            currentAppCount = if (initialPrewarmedSnapshot.snapshots.isEmpty()) {
                initialCachedApps.size
            } else {
                initialPrewarmedSnapshot.currentAppCount
            },
            diffs = initialPrewarmedSnapshot.diffs,
        )
    } else {
        SnapshotUiState()
    }
    private val initialVisibleDiffs = filterVisibleSnapshotDiffs(initialSnapshotState.diffs, initialPrefs)
    private val initialSnapshotBadgeCount = if (initialSnapshotState.hasLoadedOnce) {
        if (initialSnapshotState.snapshots.isNotEmpty()) initialVisibleDiffs.size else 0
    } else {
        container.inspectPrefsStore.cachedSnapshotDiffCount(initialPrefs.snapshotHideNoCompChange) ?: 0
    }

    private val _allApps = MutableStateFlow(initialCachedApps)
    private val _appsReady = MutableStateFlow(initialCachedApps.isNotEmpty())
    private val _appsLoading = MutableStateFlow(initialCachedApps.isEmpty())
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _appsSearchQuery = MutableStateFlow("")
    val appsSearchQuery: StateFlow<String> = _appsSearchQuery.asStateFlow()

    private val appFilterFlow = prefs.map { it.toFilterKey() }.distinctUntilChanged()
    private val appSortFlow = prefs.map { it.toSortKey() }.distinctUntilChanged()
    private val hideNoCompFlow = prefs.map { it.snapshotHideNoCompChange }.distinctUntilChanged()

    private data class FilteredAppsSnapshot(
        val apps: List<InspectAppItem>,
        val filterBitmask: Int,
        val ready: Boolean,
    )

    private data class VisibleDiffsSnapshot(
        val diffs: List<SnapshotDiffItem>,
        val hasLoadedOnce: Boolean,
        val hasSnapshots: Boolean,
        val hideNoComp: Boolean,
    )

    private val baseFilteredSnapshot: StateFlow<FilteredAppsSnapshot> = combine(
        _allApps,
        appFilterFlow,
        _appsReady,
    ) { apps, filter, ready ->
        FilteredAppsSnapshot(
            apps = filterInspectBaseApps(apps, filter),
            filterBitmask = filter.bitmask,
            ready = ready,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            FilteredAppsSnapshot(
                apps = initialBaseFiltered,
                filterBitmask = initialPrefs.appFilterBitmask(),
                ready = initialCachedApps.isNotEmpty(),
            ),
        )

    private val baseFilteredApps: StateFlow<List<InspectAppItem>> = baseFilteredSnapshot
        .map { it.apps }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialBaseFiltered)

    val appsBaseCount: StateFlow<Int> = baseFilteredSnapshot
        .map { snap ->
            if (snap.ready) {
                container.inspectPrefsStore.saveAppsTabCount(snap.filterBitmask, snap.apps.size)
                snap.apps.size
            } else {
                container.inspectPrefsStore.cachedAppsTabCount(snap.filterBitmask) ?: 0
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialAppsBaseCount)

    val filteredApps: StateFlow<List<InspectAppItem>> = combine(
        baseFilteredApps,
        appSortFlow,
        _appsSearchQuery,
    ) { apps, sort, query ->
        val tokens = query.trim().split(SEARCH_SPLIT_REGEX).filter { it.isNotEmpty() }
        val filtered = if (tokens.isEmpty()) {
            apps
        } else {
            apps.filter { app ->
                tokens.all { token ->
                    app.label.contains(token, ignoreCase = true) ||
                        app.packageName.contains(token, ignoreCase = true) ||
                        app.versionName.contains(token, ignoreCase = true)
                }
            }
        }
        sortInspectApps(filtered, sort.sortMode, sort.sortAscending)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialFilteredApps)

    private val _snapshotState = MutableStateFlow(initialSnapshotState)
    val snapshotState: StateFlow<SnapshotUiState> = _snapshotState.asStateFlow()

    /** Isolated high-frequency capture progress flow so 500 progress updates never retrigger diff filtering or root recompositions. */
    private val _captureProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val captureProgress: StateFlow<Pair<Int, Int>?> = _captureProgress.asStateFlow()

    private val _snapshotPatching = MutableStateFlow(false)
    val snapshotPatching: StateFlow<Boolean> = _snapshotPatching.asStateFlow()

    private val _snapshotSearchQuery = MutableStateFlow("")
    val snapshotSearchQuery: StateFlow<String> = _snapshotSearchQuery.asStateFlow()

    private val snapshotInputFlow = _snapshotState
        .map { Triple(it.diffs, it.hasLoadedOnce, it.snapshots.isNotEmpty()) }
        .distinctUntilChanged()

    private val visibleDiffsSnapshot: StateFlow<VisibleDiffsSnapshot> = combine(
        snapshotInputFlow,
        hideNoCompFlow,
    ) { (diffs, hasLoadedOnce, hasSnapshots), hideNoComp ->
        VisibleDiffsSnapshot(
            diffs = filterVisibleSnapshotDiffs(diffs, hideNoComp),
            hasLoadedOnce = hasLoadedOnce,
            hasSnapshots = hasSnapshots,
            hideNoComp = hideNoComp,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            VisibleDiffsSnapshot(
                diffs = initialVisibleDiffs,
                hasLoadedOnce = initialSnapshotState.hasLoadedOnce,
                hasSnapshots = initialSnapshotState.snapshots.isNotEmpty(),
                hideNoComp = initialPrefs.snapshotHideNoCompChange,
            ),
        )

    val visibleDiffs: StateFlow<List<SnapshotDiffItem>> = visibleDiffsSnapshot
        .map { it.diffs }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialVisibleDiffs)

    val snapshotTabBadgeCount: StateFlow<Int> = visibleDiffsSnapshot
        .map { snap ->
            if (snap.hasLoadedOnce) {
                val count = if (snap.hasSnapshots) snap.diffs.size else 0
                container.inspectPrefsStore.saveSnapshotDiffCount(snap.hideNoComp, count)
                count
            } else {
                container.inspectPrefsStore.cachedSnapshotDiffCount(snap.hideNoComp) ?: 0
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialSnapshotBadgeCount)

    val filteredDiffs: StateFlow<List<SnapshotDiffItem>> = combine(
        visibleDiffs,
        _snapshotSearchQuery,
    ) { diffs, query ->
        val tokens = query.trim().split(SEARCH_SPLIT_REGEX).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) {
            diffs
        } else {
            diffs.filter { item ->
                tokens.all { token ->
                    item.displayLabel.contains(token, ignoreCase = true) ||
                        item.oldLabel?.contains(token, ignoreCase = true) == true ||
                        item.newLabel?.contains(token, ignoreCase = true) == true ||
                        item.packageName.contains(token, ignoreCase = true)
                }
            }
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialVisibleDiffs)

    private val capturingGuard = AtomicBoolean(false)

    private var cachedCurrentStamps: Map<String, SnapshotPackageStamp>? =
        initialPrewarmedSnapshot?.takeIf { it.snapshots.isNotEmpty() }?.currentStamps
    private val packageChangeMonitor = container.createPackageChangeMonitor()
    private val snapshotMutex = Mutex()
    private var resumeSyncJob: Job? = null
    private var pendingResumeSync = false
    private var appsRefreshing = false
    private var pendingAppsReload = false
    private var pendingAppsForceFull = false
    private var pendingAppsShowIndicator = false
    private var pendingSnapshotReload = false
    private var pendingBaselineTimestamp: Long? = null
    private var pendingSnapshotForceRescan = false
    private var pendingSnapshotClearCache = false

    init {
        bootstrapApps()
        if (initialPrewarmedSnapshot == null) {
            loadSnapshotDiff()
        }
        syncRulesInBackground()
        packageChangeMonitor.start(viewModelScope)
        viewModelScope.launch {
            packageChangeMonitor.changes.collect { batch ->
                refreshApps(useIncrementalCache = true, showLoadingIndicator = false)
                val snapshotChanges = batch.filterValues { it != PackageChangeKind.CHANGED }
                if (snapshotChanges.isNotEmpty()) {
                    patchSnapshotPackages(snapshotChanges)
                }
            }
        }
        viewModelScope.launch {
            var lastSignal = container.inspectReloadSignal.value
            container.inspectReloadSignal.collect { signal ->
                if (signal != lastSignal) {
                    lastSignal = signal
                    container.inspectPrefsStore.clearTabCountCache()
                    container.snapshotDiffLoader.invalidatePrewarm()
                    _appsReady.value = false
                    container.appInspector.clearCachedApps()
                    refreshApps(useIncrementalCache = false, showLoadingIndicator = true)
                    loadSnapshotDiff(forceRescan = true, clearCache = true)
                }
            }
        }
        viewModelScope.launch {
            var lastSnapshotSignal = container.snapshotReloadSignal.value
            container.snapshotReloadSignal.collect { signal ->
                if (signal != lastSnapshotSignal) {
                    lastSnapshotSignal = signal
                    loadSnapshotDiff(forceRescan = false)
                }
            }
        }
    }

    private fun bootstrapApps() {
        if (initialCachedApps.isNotEmpty()) {
            refreshApps(useIncrementalCache = true, showLoadingIndicator = false)
            return
        }
        viewModelScope.launch {
            val cached = container.appInspector.loadCachedApps()
            if (cached.isNotEmpty()) {
                _allApps.value = cached
                _appsReady.value = true
                _appsLoading.value = false
                refreshApps(useIncrementalCache = true, showLoadingIndicator = false)
            } else {
                refreshApps(useIncrementalCache = false, showLoadingIndicator = true)
            }
        }
    }

    private fun syncRulesInBackground() {
        viewModelScope.launch {
            val p = container.inspectPrefsStore.current
            val wifiOnly = container.appStateStore.state.value.settings.wifiOnly
            val result = container.rulesUpdater.syncIfNeeded(
                preferredRepo = p.rulesRepo,
                allowAutoUpdate = p.rulesAutoUpdate,
                wifiOnly = wifiOnly,
                isUnmeteredNetwork = container.isUnmeteredNetwork(),
                lastCheckAt = container.inspectPrefsStore.lastRulesCheckAt,
                lastAttemptAt = container.inspectPrefsStore.lastRulesAttemptAt,
                onCheckRecorded = { container.inspectPrefsStore.lastRulesCheckAt = it },
                onAttemptRecorded = { container.inspectPrefsStore.lastRulesAttemptAt = it },
            )
            if (result is io.candy.tick.inspect.rules.RulesSyncResult.Updated &&
                _snapshotState.value.snapshots.isNotEmpty()
            ) {
                loadSnapshotDiff(forceRescan = false)
            }
        }
    }

    override fun onCleared() {
        resumeSyncJob?.cancel()
        packageChangeMonitor.stop()
        super.onCleared()
    }

    /**
     * 回前台兜底校对：系统在后台可能冻结/丢弃动态 PACKAGE_* 广播，
     * 通过轻量级包指纹比对当前内存态，仅在确实发生装卸/更新/启停变化时才触发局部增量刷新。
     * 同时借鉴 LibChecker 防止国产 ROM 偶发返回残缺包列表导致误判满屏卸载。
     */
    fun syncOnResume() {
        val snapStateNow = _snapshotState.value
        if (snapStateNow.loading && !snapStateNow.hasLoadedOnce) {
            return
        }
        if (snapStateNow.loading || snapStateNow.capturing) {
            pendingResumeSync = true
            return
        }
        if (resumeSyncJob?.isActive == true) return
        resumeSyncJob = viewModelScope.launch {
            var stamps = container.appInspector.loadInstalledPackageStamps()
            if (stamps.isEmpty()) return@launch

            val currentApps = _allApps.value
            val cachedStamps = cachedCurrentStamps
            val knownPackages = when {
                currentApps.isNotEmpty() -> currentApps.mapTo(hashSetOf()) { it.packageName }
                !cachedStamps.isNullOrEmpty() -> cachedStamps.keys.toHashSet()
                else -> emptySet()
            }
            if (knownPackages.isNotEmpty() && isSuspiciousMassRemoval(knownPackages, stamps)) {
                delay(PACKAGE_RETRY_DELAY_MS)
                stamps = container.appInspector.loadInstalledPackageStamps()
                if (stamps.isEmpty() || isSuspiciousMassRemoval(knownPackages, stamps)) {
                    return@launch
                }
            }

            val appsChanged = currentApps.isNotEmpty() && (
                currentApps.size != stamps.size ||
                    currentApps.any { app ->
                        val stamp = stamps[app.packageName] ?: return@any true
                        stamp.versionCode != app.versionCode ||
                            stamp.lastUpdateTime != app.lastUpdateTime ||
                            stamp.isEnabled != app.isEnabled ||
                            stamp.sourceDir != app.sourceDir
                    }
                )

            val snapshotChanges = buildMap<String, PackageChangeKind> {
                val latestSnapState = _snapshotState.value
                val latestStamps = cachedCurrentStamps
                if (latestSnapState.snapshots.isNotEmpty() && latestStamps != null) {
                    for (pkg in stamps.keys) {
                        val prev = latestStamps[pkg]
                        val stamp = stamps.getValue(pkg)
                        if (prev == null) {
                            put(pkg, PackageChangeKind.ADDED)
                        } else if (stamp.versionCode != prev.versionCode || stamp.lastUpdateTime != prev.lastUpdateTime) {
                            put(pkg, PackageChangeKind.REPLACED)
                        }
                    }
                    for (pkg in latestStamps.keys) {
                        if (pkg !in stamps) {
                            put(pkg, PackageChangeKind.REMOVED)
                        }
                    }
                }
            }

            if (appsChanged) {
                refreshApps(useIncrementalCache = true, showLoadingIndicator = false)
            }
            if (snapshotChanges.isNotEmpty()) {
                patchSnapshotPackages(snapshotChanges, allowTransientRetry = false)
            }
        }
    }

    private fun isSuspiciousMassRemoval(
        knownPackages: Set<String>,
        stamps: Map<String, io.candy.tick.inspect.engine.InstalledPackageStamp>,
    ): Boolean {
        var missing = 0
        for (pkg in knownPackages) {
            if (pkg !in stamps && ++missing > LARGE_REMOVAL_THRESHOLD) {
                return stamps.size < knownPackages.size / 2
            }
        }
        return false
    }

    /**
     * 单包局部增量更新快照差异（借鉴 LibChecker SnapshotListSyncCoordinator.updatePackages）：
     * 仅按包名查基线并重新扫描发生装卸/更新的包，原地合并进 `diffs` 并增量同步缓存表，避免全量重扫与顶部 loading 闪烁。
     */
    private fun patchSnapshotPackages(
        changes: Map<String, PackageChangeKind>,
        allowTransientRetry: Boolean = true,
    ) {
        if (changes.isEmpty()) return
        val initial = _snapshotState.value
        if (initial.loading || initial.capturing) {
            pendingResumeSync = true
            return
        }
        if (initial.snapshots.isEmpty() || initial.activeTimestamp == null || cachedCurrentStamps == null) {
            if (initial.snapshots.isNotEmpty()) {
                loadSnapshotDiff(forceRescan = true)
            }
            return
        }
        viewModelScope.launch {
            snapshotMutex.withLock {
                val curState = _snapshotState.value
                val activeTs = curState.activeTimestamp ?: return@withLock
                val currentStamps = cachedCurrentStamps ?: return@withLock
                if (curState.snapshots.isEmpty() || curState.capturing) return@withLock

                val indicatorJob = launch {
                    delay(PATCH_INDICATOR_DELAY_MS)
                    _snapshotPatching.value = true
                }
                try {
                    val baselineMap = container.snapshotDatabase.loadSnapshotItemsByPackages(activeTs, changes.keys)
                    val currentStampsMap = currentStamps.toMutableMap()
                    val patchedCurrent = linkedMapOf<String, SnapshotAppRecord>()
                    val upsertCache = mutableListOf<SnapshotAppRecord>()
                    val removeCache = mutableListOf<String>()
                    val actuallyChanged = linkedSetOf<String>()

                    for ((pkg, kind) in changes) {
                        val prevStamp = currentStampsMap[pkg]
                        val baseline = baselineMap[pkg]
                        val fresh = capturePackageWithRetry(
                            packageName = pkg,
                            kind = kind,
                            baseline = baseline,
                            previousStamp = prevStamp,
                            allowTransientRetry = allowTransientRetry,
                        )
                        val changed = when {
                            prevStamp == null && fresh == null -> false
                            prevStamp != null && fresh != null &&
                                prevStamp.versionCode == fresh.versionCode &&
                                prevStamp.lastUpdateTime == fresh.lastUpdateTime -> false
                            else -> true
                        }
                        if (changed) {
                            if (fresh == null) {
                                currentStampsMap.remove(pkg)
                                removeCache += pkg
                            } else {
                                currentStampsMap[pkg] = SnapshotPackageStamp(
                                    versionCode = fresh.versionCode,
                                    lastUpdateTime = fresh.lastUpdateTime,
                                )
                                patchedCurrent[pkg] = fresh
                                if (baseline != null && fresh === baseline) {
                                    removeCache += pkg
                                } else {
                                    upsertCache += fresh
                                }
                            }
                            actuallyChanged += pkg
                        }
                    }

                    if (actuallyChanged.isEmpty()) return@withLock

                    val updatedStamps = currentStampsMap.toMap()
                    cachedCurrentStamps = updatedStamps
                    container.snapshotDatabase.syncCurrentCache(
                        upsert = upsertCache,
                        removePackages = removeCache,
                    )

                    val subBaseline = actuallyChanged.mapNotNull { baselineMap[it] }
                    val subCurrent = actuallyChanged.mapNotNull { patchedCurrent[it] }
                    val useIec = container.inspectPrefsStore.current.snapshotUseIecUnit
                    val contentChangedLabel = container.appContext.getString(io.candy.tick.R.string.inspect_snap_content_changed)
                    val updatedDiffs = withContext(Dispatchers.Default) {
                        SnapshotDiffer.computeDiffs(
                            baseline = subBaseline,
                            current = subCurrent,
                            ruleLookup = { name, type -> container.rulesDatabase.match(name, type) },
                            useIec = useIec,
                            contentChangedLabel = contentChangedLabel,
                        )
                    }
                    val mergedDiffs = (curState.diffs.filterNot { it.packageName in actuallyChanged } + updatedDiffs)
                        .sortedWith(compareByDescending<SnapshotDiffItem> { it.updateTime }.thenBy { it.packageName })

                    _snapshotState.value = curState.copy(
                        currentAppCount = updatedStamps.size,
                        diffs = mergedDiffs,
                    )
                    if (activeTs == curState.snapshots.firstOrNull()?.timestamp) {
                        container.snapshotDiffLoader.updatePrewarmed(
                            SnapshotDiffPayload(
                                snapshots = curState.snapshots,
                                activeTimestamp = activeTs,
                                currentAppCount = updatedStamps.size,
                                currentStamps = updatedStamps,
                                diffs = mergedDiffs,
                                useIec = useIec,
                                rulesRevision = container.rulesDatabase.revision.value,
                                contentChangedLabel = contentChangedLabel,
                            ),
                        )
                    } else {
                        container.snapshotDiffLoader.invalidatePrewarm()
                    }
                } finally {
                    indicatorJob.cancel()
                    _snapshotPatching.value = false
                }
            }
        }
    }

    private suspend fun capturePackageWithRetry(
        packageName: String,
        kind: PackageChangeKind,
        baseline: SnapshotAppRecord?,
        previousStamp: SnapshotPackageStamp?,
        allowTransientRetry: Boolean,
    ): SnapshotAppRecord? {
        val maxAttempts = if (allowTransientRetry && kind != PackageChangeKind.REMOVED) 3 else 1
        var result: SnapshotAppRecord? = null
        for (attempt in 0 until maxAttempts) {
            if (attempt > 0) delay(PACKAGE_RETRY_DELAY_MS)
            result = container.snapshotCaptureEngine.captureSinglePackage(
                packageName = packageName,
                baseline = baseline,
            )
            val settled = when (kind) {
                PackageChangeKind.ADDED -> result != null
                PackageChangeKind.REPLACED -> result != null && (
                    previousStamp == null ||
                        result.versionCode != previousStamp.versionCode ||
                        result.lastUpdateTime != previousStamp.lastUpdateTime
                    )
                PackageChangeKind.REMOVED, PackageChangeKind.CHANGED -> true
            }
            if (settled) break
        }
        return result
    }

    fun refreshApps(
        useIncrementalCache: Boolean = false,
        showLoadingIndicator: Boolean = true,
    ) {
        if (appsRefreshing) {
            pendingAppsReload = true
            if (!useIncrementalCache) pendingAppsForceFull = true
            if (showLoadingIndicator) pendingAppsShowIndicator = true
            return
        }
        appsRefreshing = true
        viewModelScope.launch {
            var incremental = useIncrementalCache
            var showIndicator = showLoadingIndicator
            try {
                do {
                    pendingAppsReload = false
                    if (showIndicator || _allApps.value.isEmpty()) {
                        _appsLoading.value = true
                    }
                    try {
                        val cacheMap = if (incremental && _allApps.value.isNotEmpty()) {
                            _allApps.value.associateBy { it.packageName }
                        } else {
                            emptyMap()
                        }
                        val fresh = container.appInspector.loadInstalledApps(cacheMap)
                        if (fresh != _allApps.value) {
                            _allApps.value = fresh
                            container.appInspector.saveCachedApps(fresh)
                        }
                    } finally {
                        _appsReady.value = true
                        _appsLoading.value = false
                    }
                    incremental = !pendingAppsForceFull
                    showIndicator = pendingAppsShowIndicator
                    pendingAppsForceFull = false
                    pendingAppsShowIndicator = false
                } while (pendingAppsReload)
            } finally {
                appsRefreshing = false
            }
        }
    }

    fun setAppsSearchQuery(query: String) {
        _appsSearchQuery.value = query
    }

    fun setSnapshotSearchQuery(query: String) {
        _snapshotSearchQuery.value = query
    }

    fun updatePrefs(transform: (InspectPrefs) -> InspectPrefs) {
        container.inspectPrefsStore.update(transform)
    }

    fun selectSortMode(mode: AppSortMode) {
        container.inspectPrefsStore.update { cur ->
            if (cur.sortMode == mode) {
                cur.copy(sortAscending = !cur.sortAscending)
            } else {
                cur.copy(sortModeKey = mode.key, sortAscending = mode.defaultAscending)
            }
        }
    }

    fun loadSnapshotDiff(
        baselineTimestamp: Long? = null,
        forceRescan: Boolean = false,
        clearCache: Boolean = false,
    ) {
        if (_snapshotState.value.loading || _snapshotState.value.capturing) {
            if (baselineTimestamp != null || forceRescan || clearCache) {
                pendingSnapshotReload = true
                if (baselineTimestamp != null) pendingBaselineTimestamp = baselineTimestamp
                if (forceRescan) pendingSnapshotForceRescan = true
                if (clearCache) pendingSnapshotClearCache = true
            }
            return
        }
        _snapshotState.value = _snapshotState.value.copy(loading = true)
        viewModelScope.launch {
            snapshotMutex.withLock {
                var nextBaseline = baselineTimestamp
                var nextForce = forceRescan
                var nextClearCache = clearCache
                do {
                    pendingSnapshotReload = false
                    pendingBaselineTimestamp = null
                    pendingSnapshotForceRescan = false
                    pendingSnapshotClearCache = false
                    if (nextClearCache) {
                        cachedCurrentStamps = null
                    }
                    _snapshotState.value = _snapshotState.value.copy(loading = true)
                    try {
                        val effectiveBaseline = nextBaseline ?: _snapshotState.value.activeTimestamp
                        val useIec = container.inspectPrefsStore.current.snapshotUseIecUnit
                        val contentChangedLabel = container.appContext.getString(io.candy.tick.R.string.inspect_snap_content_changed)
                        val payload = container.snapshotDiffLoader.loadDiff(
                            baselineTimestamp = effectiveBaseline,
                            useIec = useIec,
                            contentChangedLabel = contentChangedLabel,
                            forceRescan = nextForce,
                            clearCache = nextClearCache,
                            allowReusePrewarm = !nextForce && !nextClearCache && effectiveBaseline == null,
                        )
                        if (payload.snapshots.isEmpty()) {
                            cachedCurrentStamps = null
                            _snapshotState.value = SnapshotUiState(
                                loading = false,
                                hasLoadedOnce = true,
                                snapshots = emptyList(),
                                activeTimestamp = null,
                                currentAppCount = _allApps.value.size,
                                diffs = emptyList(),
                            )
                            return@withLock
                        }
                        cachedCurrentStamps = payload.currentStamps
                        _snapshotState.value = SnapshotUiState(
                            loading = false,
                            hasLoadedOnce = true,
                            snapshots = payload.snapshots,
                            activeTimestamp = payload.activeTimestamp,
                            currentAppCount = payload.currentAppCount,
                            diffs = payload.diffs,
                        )
                    } finally {
                        if (_snapshotState.value.loading) {
                            _snapshotState.value = _snapshotState.value.copy(loading = false, hasLoadedOnce = true)
                        }
                    }
                    nextBaseline = pendingBaselineTimestamp
                    nextForce = pendingSnapshotForceRescan
                    nextClearCache = pendingSnapshotClearCache
                } while (pendingSnapshotReload && !_snapshotState.value.capturing)
            }
            if (pendingResumeSync) {
                pendingResumeSync = false
                syncOnResume()
            }
        }
    }

    fun captureAndSaveSnapshot(
        keepPrevious: Boolean,
        onDone: (Int) -> Unit = {},
        onError: () -> Unit = {},
    ) {
        if (!capturingGuard.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                snapshotMutex.withLock {
                    val startedAt = SystemClock.uptimeMillis()
                    _captureProgress.value = 0 to 0
                    _snapshotState.value = _snapshotState.value.copy(capturing = true)
                    try {
                        val latestTs = container.snapshotDatabase.listSnapshots().firstOrNull()?.timestamp
                        val baselineStamps = if (latestTs != null) {
                            container.snapshotDatabase.loadSnapshotStamps(latestTs)
                        } else {
                            emptyMap()
                        }
                        val baselineMap = if (latestTs != null) {
                            container.snapshotDatabase.loadSnapshotItems(latestTs).associateBy { it.packageName }
                        } else {
                            emptyMap()
                        }
                        val deltaCache = container.snapshotDatabase.loadAllCurrentCacheRecords()
                        val reuseMap = buildMap(baselineMap.size + deltaCache.size) {
                            putAll(baselineMap)
                            putAll(deltaCache)
                        }
                        val allEntriesScanned = baselineStamps.values.all { it.entriesScanned }
                        val captured = container.snapshotCaptureEngine.captureCurrentState(
                            baselineByPackage = reuseMap,
                            onProgress = { done, total ->
                                _captureProgress.value = done to total
                            },
                            trustEmptyPackageEntries = allEntriesScanned,
                        )
                        val ts = System.currentTimeMillis()
                        container.snapshotDatabase.saveSnapshot(
                            timestamp = ts,
                            items = captured,
                            keepPrevious = keepPrevious,
                            autoRemoveThreshold = container.inspectPrefsStore.current.snapshotAutoRemoveThreshold,
                        )
                        val newStamps = captured.associate {
                            it.packageName to SnapshotPackageStamp(
                                versionCode = it.versionCode,
                                lastUpdateTime = it.lastUpdateTime,
                            )
                        }
                        cachedCurrentStamps = newStamps
                        val metas = container.snapshotDatabase.listSnapshots()
                        container.snapshotDiffLoader.updatePrewarmed(
                            SnapshotDiffPayload(
                                snapshots = metas,
                                activeTimestamp = ts,
                                currentAppCount = captured.size,
                                currentStamps = newStamps,
                                diffs = emptyList(),
                                useIec = container.inspectPrefsStore.current.snapshotUseIecUnit,
                                rulesRevision = container.rulesDatabase.revision.value,
                                contentChangedLabel = container.appContext.getString(io.candy.tick.R.string.inspect_snap_content_changed),
                            ),
                        )
                        // 主动触发保存：0ms 即刻展示居中 loading 并锁按钮，至少稳稳驻留 420ms 再同步切回并弹已保存提示；系统关闭动画时直接透传
                        val motionEnabled = android.provider.Settings.Global.getFloat(
                            container.appContext.contentResolver,
                            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                            1f,
                        ) != 0f
                        val elapsed = SystemClock.uptimeMillis() - startedAt
                        if (motionEnabled && elapsed < SNAPSHOT_CAPTURE_MIN_DWELL_MS) {
                            delay(SNAPSHOT_CAPTURE_MIN_DWELL_MS - elapsed)
                        }
                        _captureProgress.value = null
                        _snapshotState.value = SnapshotUiState(
                            loading = false,
                            hasLoadedOnce = true,
                            capturing = false,
                            snapshots = metas,
                            activeTimestamp = ts,
                            currentAppCount = captured.size,
                            diffs = emptyList(),
                        )
                        onDone(captured.size)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        _captureProgress.value = null
                        _snapshotState.value = _snapshotState.value.copy(capturing = false)
                        onError()
                    } finally {
                        _captureProgress.value = null
                        if (_snapshotState.value.capturing) {
                            _snapshotState.value = _snapshotState.value.copy(capturing = false)
                        }
                    }
                }
                if (pendingResumeSync) {
                    pendingResumeSync = false
                    syncOnResume()
                }
            } finally {
                capturingGuard.set(false)
            }
        }
    }

    fun deleteSnapshot(timestamp: Long) {
        viewModelScope.launch {
            val nextTs = snapshotMutex.withLock {
                container.snapshotDatabase.deleteSnapshot(timestamp)
                container.snapshotDiffLoader.invalidatePrewarm()
                val remaining = container.snapshotDatabase.listSnapshots()
                val chosen = if (_snapshotState.value.activeTimestamp == timestamp) {
                    remaining.firstOrNull()?.timestamp
                } else {
                    _snapshotState.value.activeTimestamp
                }
                _snapshotState.value = _snapshotState.value.copy(
                    snapshots = remaining,
                    activeTimestamp = chosen,
                )
                chosen
            }
            loadSnapshotDiff(baselineTimestamp = nextTs, forceRescan = false)
        }
    }

    companion object {
        private const val PACKAGE_RETRY_DELAY_MS = 120L
        private const val PATCH_INDICATOR_DELAY_MS = 180L
        private const val LARGE_REMOVAL_THRESHOLD = 30

        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = InspectViewModel(container) as T
        }
    }
}
