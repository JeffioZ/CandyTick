package io.candy.tick.ui.inspect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.candy.tick.di.AppContainer
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.AppSortMode
import io.candy.tick.inspect.InspectAppItem
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.SnapshotAppRecord
import io.candy.tick.inspect.SnapshotDiffItem
import io.candy.tick.inspect.SnapshotMeta
import io.candy.tick.inspect.snapshot.SnapshotDiffer
import kotlinx.coroutines.Dispatchers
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

internal data class SnapshotUiState(
    val loading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val capturing: Boolean = false,
    val captureProgress: Pair<Int, Int>? = null,
    val snapshots: List<SnapshotMeta> = emptyList(),
    val activeTimestamp: Long? = null,
    val currentAppCount: Int = 0,
    val diffs: List<SnapshotDiffItem> = emptyList(),
)

internal class InspectViewModel(
    private val container: AppContainer,
) : ViewModel() {

    val prefs: StateFlow<InspectPrefs> = container.inspectPrefsStore.state

    private val _allApps = MutableStateFlow<List<InspectAppItem>>(emptyList())
    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _appsSearchQuery = MutableStateFlow("")
    val appsSearchQuery: StateFlow<String> = _appsSearchQuery.asStateFlow()

    val filteredApps: StateFlow<List<InspectAppItem>> = combine(
        _allApps,
        prefs,
        _appsSearchQuery,
    ) { apps, p, query ->
        val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val filtered = apps.filter { app ->
            val passSystem = when {
                app.isOverlay -> p.showOverlays
                app.isSystemFramework -> p.showSystemFrameworkApps
                app.isSystem -> p.showSystemApps
                else -> true
            }
            val passAbi = when {
                AbiCode.is64Bit(app.abi) -> p.show64BitApps
                AbiCode.is32Bit(app.abi) -> p.show32BitApps
                else -> true
            }
            val passQuery = tokens.isEmpty() || tokens.all { token ->
                app.label.contains(token, ignoreCase = true) ||
                    app.packageName.contains(token, ignoreCase = true) ||
                    app.versionName.contains(token, ignoreCase = true)
            }
            passSystem && passAbi && passQuery
        }
        val sorted = when (p.sortMode) {
            AppSortMode.NAME -> filtered.sortedBy { it.label.lowercase() }
            AppSortMode.UPDATE_TIME -> filtered.sortedBy { it.lastUpdateTime }
            AppSortMode.INSTALL_TIME -> filtered.sortedBy { it.firstInstallTime }
            AppSortMode.SIZE -> filtered.sortedBy { it.packageSizeBytes }
            AppSortMode.TARGET_API -> filtered.sortedBy { it.targetSdk }
        }
        if (p.sortAscending) sorted else sorted.reversed()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _snapshotState = MutableStateFlow(SnapshotUiState())
    val snapshotState: StateFlow<SnapshotUiState> = _snapshotState.asStateFlow()

    private val _snapshotSearchQuery = MutableStateFlow("")
    val snapshotSearchQuery: StateFlow<String> = _snapshotSearchQuery.asStateFlow()

    val filteredDiffs: StateFlow<List<SnapshotDiffItem>> = combine(
        _snapshotState,
        prefs,
        _snapshotSearchQuery,
    ) { snap, p, query ->
        val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        snap.diffs.filter { item ->
            val passNoComp = !p.snapshotHideNoCompChange ||
                item.isNewInstalled ||
                item.isDeleted ||
                item.hasComponentChanges
            val passQuery = tokens.isEmpty() || tokens.all { token ->
                item.displayLabel.contains(token, ignoreCase = true) ||
                    item.oldLabel?.contains(token, ignoreCase = true) == true ||
                    item.newLabel?.contains(token, ignoreCase = true) == true ||
                    item.packageName.contains(token, ignoreCase = true)
            }
            passNoComp && passQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var cachedCurrentSnapshot: List<SnapshotAppRecord>? = null
    private val packageChangeMonitor = container.createPackageChangeMonitor()
    private val snapshotMutex = Mutex()
    private var appsRefreshing = false
    private var pendingAppsReload = false
    private var pendingAppsForceFull = false
    private var pendingAppsShowIndicator = false
    private var pendingSnapshotReload = false
    private var pendingBaselineTimestamp: Long? = null
    private var pendingSnapshotForceRescan = false

    init {
        bootstrapApps()
        loadSnapshotDiff()
        syncRulesInBackground()
        packageChangeMonitor.start(viewModelScope)
        viewModelScope.launch {
            packageChangeMonitor.changes.collect {
                refreshApps(useIncrementalCache = true, showLoadingIndicator = true)
                loadSnapshotDiff(forceRescan = true)
            }
        }
        viewModelScope.launch {
            var lastSignal = container.inspectReloadSignal.value
            container.inspectReloadSignal.collect { signal ->
                if (signal != lastSignal) {
                    lastSignal = signal
                    container.appInspector.clearCachedApps()
                    refreshApps(useIncrementalCache = false, showLoadingIndicator = true)
                    loadSnapshotDiff(forceRescan = true)
                }
            }
        }
    }

    private fun bootstrapApps() {
        viewModelScope.launch {
            val cached = container.appInspector.loadCachedApps()
            if (cached.isNotEmpty()) {
                _allApps.value = cached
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
        packageChangeMonitor.stop()
        super.onCleared()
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
                val defaultAsc = mode == AppSortMode.NAME
                cur.copy(sortModeKey = mode.key, sortAscending = defaultAsc)
            }
        }
    }

    fun loadSnapshotDiff(baselineTimestamp: Long? = null, forceRescan: Boolean = false) {
        if (_snapshotState.value.loading || _snapshotState.value.capturing) {
            if (baselineTimestamp != null || forceRescan) {
                pendingSnapshotReload = true
                if (baselineTimestamp != null) pendingBaselineTimestamp = baselineTimestamp
                if (forceRescan) pendingSnapshotForceRescan = true
            }
            return
        }
        viewModelScope.launch {
            snapshotMutex.withLock {
                var nextBaseline = baselineTimestamp
                var nextForce = forceRescan
                do {
                    pendingSnapshotReload = false
                    pendingBaselineTimestamp = null
                    pendingSnapshotForceRescan = false
                    _snapshotState.value = _snapshotState.value.copy(loading = true)
                    try {
                        val metas = container.snapshotDatabase.listSnapshots()
                        if (metas.isEmpty()) {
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
                        val chosenTs = nextBaseline?.takeIf { ts -> metas.any { it.timestamp == ts } }
                            ?: _snapshotState.value.activeTimestamp?.takeIf { ts -> metas.any { it.timestamp == ts } }
                            ?: metas.first().timestamp

                        val baselineItems = container.snapshotDatabase.loadSnapshotItems(chosenTs)
                        val baselineMap = baselineItems.associateBy { it.packageName }
                        val currentItems = if (!nextForce && cachedCurrentSnapshot != null) {
                            cachedCurrentSnapshot!!
                        } else {
                            container.snapshotCaptureEngine.captureCurrentState(baselineMap).also {
                                cachedCurrentSnapshot = it
                            }
                        }
                        val useIec = container.inspectPrefsStore.current.snapshotUseIecUnit
                        val contentChangedLabel = container.appContext.getString(io.candy.tick.R.string.inspect_snap_content_changed)
                        val diffs = withContext(Dispatchers.Default) {
                            SnapshotDiffer.computeDiffs(
                                baseline = baselineItems,
                                current = currentItems,
                                ruleLookup = { name, type -> container.rulesDatabase.match(name, type) },
                                useIec = useIec,
                                contentChangedLabel = contentChangedLabel,
                            )
                        }
                        _snapshotState.value = SnapshotUiState(
                            loading = false,
                            hasLoadedOnce = true,
                            snapshots = metas,
                            activeTimestamp = chosenTs,
                            currentAppCount = currentItems.size,
                            diffs = diffs,
                        )
                    } finally {
                        if (_snapshotState.value.loading) {
                            _snapshotState.value = _snapshotState.value.copy(loading = false, hasLoadedOnce = true)
                        }
                    }
                    nextBaseline = pendingBaselineTimestamp
                    nextForce = pendingSnapshotForceRescan
                } while (pendingSnapshotReload && !_snapshotState.value.capturing)
            }
        }
    }

    fun captureAndSaveSnapshot(keepPrevious: Boolean, onDone: (Int) -> Unit = {}) {
        if (_snapshotState.value.capturing) return
        viewModelScope.launch {
            snapshotMutex.withLock {
                _snapshotState.value = _snapshotState.value.copy(
                    capturing = true,
                    captureProgress = 0 to 0,
                )
                try {
                    val latestTs = container.snapshotDatabase.listSnapshots().firstOrNull()?.timestamp
                    val baselineMap = if (latestTs != null) {
                        container.snapshotDatabase.loadSnapshotItems(latestTs).associateBy { it.packageName }
                    } else {
                        emptyMap()
                    }
                    val captured = container.snapshotCaptureEngine.captureCurrentState(
                        baselineByPackage = baselineMap,
                        onProgress = { done, total ->
                            _snapshotState.value = _snapshotState.value.copy(captureProgress = done to total)
                        },
                    )
                    val ts = System.currentTimeMillis()
                    container.snapshotDatabase.saveSnapshot(
                        timestamp = ts,
                        items = captured,
                        keepPrevious = keepPrevious,
                        autoRemoveThreshold = container.inspectPrefsStore.current.snapshotAutoRemoveThreshold,
                    )
                    cachedCurrentSnapshot = captured
                    val metas = container.snapshotDatabase.listSnapshots()
                    _snapshotState.value = SnapshotUiState(
                        loading = false,
                        hasLoadedOnce = true,
                        capturing = false,
                        captureProgress = null,
                        snapshots = metas,
                        activeTimestamp = ts,
                        currentAppCount = captured.size,
                        diffs = emptyList(),
                    )
                    onDone(captured.size)
                } finally {
                    if (_snapshotState.value.capturing) {
                        _snapshotState.value = _snapshotState.value.copy(capturing = false, captureProgress = null)
                    }
                }
            }
        }
    }

    fun deleteSnapshot(timestamp: Long) {
        viewModelScope.launch {
            val nextTs = snapshotMutex.withLock {
                container.snapshotDatabase.deleteSnapshot(timestamp)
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
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = InspectViewModel(container) as T
        }
    }
}
