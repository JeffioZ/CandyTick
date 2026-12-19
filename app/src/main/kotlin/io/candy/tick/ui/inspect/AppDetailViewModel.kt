package io.candy.tick.ui.inspect

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.candy.tick.inspect.AppDetailData
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.InspectPrefsStore
import io.candy.tick.inspect.LibSortMode
import io.candy.tick.inspect.engine.AppInspector
import io.candy.tick.inspect.engine.InstalledPackageStamp
import io.candy.tick.inspect.rules.RulesDatabase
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
    private val prefsStore: InspectPrefsStore,
) : ViewModel() {

    private val loading = MutableStateFlow(true)
    private val detail = MutableStateFlow<AppDetailData?>(null)
    private val resumeEpoch = MutableStateFlow(0)

    @Volatile
    private var hasLoadedOnce = false

    @Volatile
    private var lastLoadedStamp: InstalledPackageStamp? = null

    val state: StateFlow<AppDetailUiState> = combine(
        loading,
        detail,
        prefsStore.state,
        rulesDatabase.revision,
    ) { isLoading, data, prefs, rev ->
        AppDetailUiState(loading = isLoading, detail = data, prefs = prefs, rulesRevision = rev)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppDetailUiState(
            loading = true,
            detail = null,
            prefs = prefsStore.current,
            rulesRevision = rulesDatabase.revision.value,
        ),
    )

    init {
        viewModelScope.launch {
            combine(
                rulesDatabase.revision,
                prefsStore.state.map { it.snapshotUseIecUnit }.distinctUntilChanged(),
                resumeEpoch,
            ) { _, useIec, _ -> useIec }
                .collect { useIec ->
                    loadDetail(useIec)
                }
        }
    }

    private suspend fun loadDetail(useIec: Boolean) {
        if (detail.value == null) loading.value = true
        val loaded = if (!apkUri.isNullOrBlank()) {
            appInspector.inspectExternalApk(apkUri, useIec = useIec)
        } else {
            lastLoadedStamp = appInspector.loadPackageStamp(packageName)
            appInspector.inspectInstalledApp(packageName, useIec = useIec)
        }
        detail.value = loaded
        hasLoadedOnce = true
        loading.value = false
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
            prefsStore: InspectPrefsStore,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AppDetailViewModel(
                    packageName = packageName,
                    apkUri = apkUri,
                    appInspector = appInspector,
                    rulesDatabase = rulesDatabase,
                    prefsStore = prefsStore,
                ) as T
        }
    }
}
