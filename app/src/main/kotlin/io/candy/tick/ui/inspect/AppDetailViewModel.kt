package io.candy.tick.ui.inspect

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.candy.tick.inspect.AppDetailData
import io.candy.tick.inspect.FeatureKind
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.InspectPrefsStore
import io.candy.tick.inspect.engine.AppInspector
import io.candy.tick.inspect.engine.InstalledPackageStamp
import io.candy.tick.inspect.rules.ChartRulesStore
import io.candy.tick.inspect.rules.RulesDatabase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
internal data class AppDetailUiState(
    val loading: Boolean = true,
    val detail: AppDetailData? = null,
    val prefs: InspectPrefs = InspectPrefs(),
    val rulesRevision: Int = 0,
    val dexLoading: Boolean = false,
)

/**
 * 单应用 / 外部 APK 详情 ViewModel（从 2333 行 AppDetailScreen 抽离）：
 * 统一承载应用分析任务、规则库版本变更自动重载、前台返回包变更探测与排序偏好持久化。
 */
internal class AppDetailViewModel(
    private val packageName: String,
    private val apkUri: String?,
    private val appInspector: AppInspector,
    private val rulesDatabase: RulesDatabase,
    private val chartRulesStore: ChartRulesStore,
    private val prefsStore: InspectPrefsStore,
) : ViewModel() {

    private val loading = MutableStateFlow(true)
    private val detail = MutableStateFlow<AppDetailData?>(null)
    private val dexLoading = MutableStateFlow(false)
    private val resumeEpoch = MutableStateFlow(0)
    private var dexScanJob: Job? = null

    @Volatile
    private var hasLoadedOnce = false

    @Volatile
    private var lastLoadedStamp: InstalledPackageStamp? = null

    val state: StateFlow<AppDetailUiState> = combine(
        loading,
        detail,
        prefsStore.state,
        rulesDatabase.revision,
        dexLoading,
    ) { isLoading, data, prefs, rev, isDexLoading ->
        AppDetailUiState(
            loading = isLoading,
            detail = data,
            prefs = prefs,
            rulesRevision = rev,
            dexLoading = isDexLoading,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppDetailUiState(
            loading = true,
            detail = null,
            prefs = prefsStore.current,
            rulesRevision = rulesDatabase.revision.value,
            dexLoading = false,
        ),
    )

    init {
        viewModelScope.launch {
            combine(
                rulesDatabase.revision,
                chartRulesStore.revision,
                prefsStore.state.map { it.snapshotUseIecUnit to it.ruleLanguage }.distinctUntilChanged(),
                resumeEpoch,
            ) { _, _, (useIec, ruleLanguage), _ -> useIec to ruleLanguage }
                .collect { (useIec, ruleLanguage) ->
                    loadDetail(useIec, ruleLanguage)
                }
        }
    }

    private suspend fun loadDetail(useIec: Boolean, ruleLanguage: String) {
        dexScanJob?.cancel()
        dexLoading.value = false
        if (detail.value == null) loading.value = true
        val loaded = if (!apkUri.isNullOrBlank()) {
            appInspector.inspectExternalApk(apkUri, useIec = useIec, ruleLanguage = ruleLanguage)
        } else {
            lastLoadedStamp = appInspector.loadPackageStamp(packageName)
            appInspector.inspectInstalledApp(packageName, useIec = useIec, ruleLanguage = ruleLanguage)
        }
        detail.value = loaded
        hasLoadedOnce = true
        loading.value = false

        if (loaded != null && !loaded.isExternalApk && chartRulesStore.definitions().isNotEmpty()) {
            launchDexScan(loaded, ruleLanguage)
        }
    }

    /**
     * Ensures DEX packages are scanned at most once for the current detail snapshot,
     * reusing any in-flight background scan triggered for declarative cloud features.
     */
    fun ensureDexLoaded() {
        val current = detail.value ?: return
        if (current.isExternalApk || current.preloadedDexLibs != null) return
        if (dexScanJob?.isActive == true) return
        launchDexScan(current, prefsStore.current.ruleLanguage)
    }

    private fun launchDexScan(target: AppDetailData, ruleLanguage: String) {
        dexScanJob?.cancel()
        dexLoading.value = true
        lateinit var job: kotlinx.coroutines.Job
        job = viewModelScope.launch {
            try {
                val (dexItems, cloudBadges) = appInspector.inspectDexAndCloudFeatures(
                    data = target,
                    ruleLanguage = ruleLanguage,
                )
                val current = detail.value ?: return@launch
                if (current !== target) return@launch
                val baseBuiltIn = current.features.filter { it.kind != FeatureKind.CLOUD_RULE }
                val mergedFeatures = if (cloudBadges.isEmpty()) baseBuiltIn else baseBuiltIn + cloudBadges
                detail.value = current.copy(
                    features = if (mergedFeatures == current.features) current.features else mergedFeatures,
                    preloadedDexLibs = dexItems,
                )
            } finally {
                if (dexScanJob === job) {
                    dexLoading.value = false
                }
            }
        }
        dexScanJob = job
    }

    fun onResumeCheckPackageChange() {
        if (!hasLoadedOnce || !apkUri.isNullOrBlank()) return
        viewModelScope.launch {
            val nowStamp = appInspector.loadPackageStamp(packageName)
            if (nowStamp != lastLoadedStamp) {
                resumeEpoch.value += 1
            }
        }
    }

    companion object {
        fun factory(
            packageName: String,
            apkUri: String?,
            appInspector: AppInspector,
            rulesDatabase: RulesDatabase,
            chartRulesStore: ChartRulesStore,
            prefsStore: InspectPrefsStore,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AppDetailViewModel(
                    packageName = packageName,
                    apkUri = apkUri,
                    appInspector = appInspector,
                    rulesDatabase = rulesDatabase,
                    chartRulesStore = chartRulesStore,
                    prefsStore = prefsStore,
                ) as T
        }
    }
}
