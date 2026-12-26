package io.candy.tick.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.candy.tick.data.CacheManager
import io.candy.tick.data.GitHubApi
import io.candy.tick.data.RepoRepository
import io.candy.tick.data.SelfUpdater
import io.candy.tick.data.SourceException
import io.candy.tick.data.translation.TranslationKeyStore
import io.candy.tick.data.translation.Translator
import io.candy.tick.data.model.AppIconMode
import io.candy.tick.data.model.MeteredDownloadPolicy
import io.candy.tick.data.model.Settings
import io.candy.tick.data.model.SyncFrequency
import io.candy.tick.data.model.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: RepoRepository,
    private val githubApi: GitHubApi,
    private val selfUpdater: SelfUpdater,
    private val cacheManager: CacheManager,
    private val reconcileStoreDownloads: suspend () -> Unit,
    private val translationKeyStore: TranslationKeyStore,
    private val translator: Translator,
    private val clearExtraMemoryCaches: () -> Unit = {},
    private val clearStoreIndexDiskCaches: suspend () -> Long = { 0L },
) : ViewModel() {

    enum class TokenTest { TESTING, REMOVING, VALID, REMOVED, INVALID, NETWORK, SAVE_FAILED }

    sealed interface TranslationSaveResult {
        data object Saved : TranslationSaveResult
        data object InvalidKey : TranslationSaveResult
        data object ModelNotFound : TranslationSaveResult
        data object RateLimited : TranslationSaveResult
        data class NetworkError(val code: String) : TranslationSaveResult
        data object SaveFailed : TranslationSaveResult
    }

    data class UiState(
        val settings: Settings = Settings(),
        val selfUpdate: SelfUpdater.State = SelfUpdater.State.Idle,
        val selfUpdatePrerelease: Boolean = false,
        val tokenInput: String = "",
        val tokenTest: TokenTest? = null,
        val tokenRejected: Boolean = false,
        val rateLimit: GitHubApi.RateLimitInfo? = null,
        val rateLimitLoading: Boolean = false,
        val localVersion: String? = null,
    )

    private data class TokenTransient(
        val input: String,
        val test: TokenTest?,
        val rateLimitLoading: Boolean,
    )

    // 回填已保存的 Token：重进设置页能看到现值，而非空白
    private val tokenInput = MutableStateFlow(repository.state.value.settings.githubToken ?: "")
    private val tokenTest = MutableStateFlow<TokenTest?>(null)
    private val rateLimitLoading = MutableStateFlow(false)
    // 设置页展示的额度快照：只在进入设置/打开弹窗/手动刷新/保存清空 Token 时更新，
    // 避免后台 SyncJobService 并发同步期间数字逐条跳动
    private val displayedRateLimit = MutableStateFlow(githubApi.rateLimit.value)
    private var tokenValidation: Job? = null
    private var rateLimitJob: Job? = null
    @Volatile private var lastRateLimitSuccessMs: Long = 0L
    private val localVersion = selfUpdater.localVersionName()

    private val tokenTransient = combine(tokenInput, tokenTest, rateLimitLoading, ::TokenTransient)

    val state: StateFlow<UiState> = combine(
        repository.state,
        selfUpdater.state,
        tokenTransient,
        githubApi.tokenRejected,
        displayedRateLimit,
    ) { s, update, transient, rejected, rateLimit ->
        UiState(
            settings = s.settings,
            selfUpdate = update,
            selfUpdatePrerelease = when (update) {
                is SelfUpdater.State.NewVersion -> update.isPrerelease
                is SelfUpdater.State.Downloaded -> selfUpdater.releaseMeta.value
                    ?.takeIf { it.tag == update.tag }
                    ?.isPrerelease == true
                else -> false
            },
            tokenInput = transient.input,
            tokenTest = transient.test,
            tokenRejected = rejected,
            rateLimit = rateLimit,
            rateLimitLoading = transient.rateLimitLoading,
            localVersion = localVersion,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState(
        settings = repository.state.value.settings,
        selfUpdate = selfUpdater.state.value,
        selfUpdatePrerelease = when (val initial = selfUpdater.state.value) {
            is SelfUpdater.State.NewVersion -> initial.isPrerelease
            is SelfUpdater.State.Downloaded -> selfUpdater.releaseMeta.value
                ?.takeIf { it.tag == initial.tag }
                ?.isPrerelease == true
            else -> false
        },
        tokenInput = tokenInput.value,
        tokenRejected = githubApi.tokenRejected.value,
        rateLimit = displayedRateLimit.value,
        localVersion = localVersion,
    ))

    private fun mutateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        mutateSettings { it.copy(themeMode = mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        mutateSettings { it.copy(dynamicColor = enabled) }
    }

    fun setGlassEffect(enabled: Boolean) {
        mutateSettings { it.copy(glassEffect = enabled) }
    }

    fun setAppIconMode(mode: AppIconMode) {
        io.candy.tick.util.AppIconManager.schedule(mode)
        mutateSettings { it.copy(appIconMode = mode) }
    }

    fun setSyncFrequency(frequency: SyncFrequency) {
        mutateSettings { it.copy(syncFrequency = frequency) }
    }

    fun setWifiOnly(enabled: Boolean) {
        mutateSettings { it.copy(wifiOnly = enabled) }
    }

    fun setMeteredDownloadPolicy(policy: MeteredDownloadPolicy) {
        mutateSettings { it.copy(storePrefs = it.storePrefs.copy(meteredDownloadPolicy = policy)) }
    }

    fun setNotifications(enabled: Boolean) {
        mutateSettings { it.copy(notificationsEnabled = enabled) }
    }

    fun setSelfUpdateCheck(enabled: Boolean) {
        mutateSettings { it.copy(selfUpdateCheck = enabled) }
    }

    fun setLanguage(tag: String) {
        mutateSettings { it.copy(language = tag) }
    }

    fun setAutoInstallDownload(enabled: Boolean) {
        mutateSettings { it.copy(autoInstallDownload = enabled) }
    }

    fun setSelfUpdateDownload(enabled: Boolean) {
        mutateSettings { if (it.selfUpdateCheck) it.copy(selfUpdateAutoDownload = enabled) else it }
    }

    suspend fun restoreDefaultSettings(): RepoRepository.SettingsRestoreSnapshot? {
        val snapshot = repository.restoreDefaultSettings()
        if (snapshot != null) {
            io.candy.tick.util.AppIconManager.schedule(snapshot.restoredSettings.appIconMode)
        }
        return snapshot
    }

    // ---- Token ----

    /**
     * 存储未就绪时 updateSettings 会无限等待；限时后转 SAVE_FAILED，
     * 让弹窗给出失败出口而不是停在「验证中」。
     */
    private suspend fun persistSettings(transform: (Settings) -> Settings): Boolean =
        withTimeoutOrNull(3_000L) { repository.updateSettingsAndConfirm(transform) } == true

    fun onTokenInput(text: String) {
        tokenValidation?.cancel()
        tokenInput.value = text
        tokenTest.value = null
    }

    /** 显式移除已保存的 GitHub 令牌并切回匿名额度。 */
    fun removeToken() {
        if (tokenTest.value == TokenTest.REMOVING) return
        tokenValidation?.cancel()
        tokenTest.value = TokenTest.REMOVING
        tokenValidation = viewModelScope.launch {
            if (!persistSettings { it.copy(githubToken = null, githubUsername = null) }) {
                tokenTest.value = TokenTest.SAVE_FAILED
                return@launch
            }
            tokenInput.value = ""
            // 保存成功后才清被拒标记与旧 5000 额度，避免匿名模式下继续残留旧额度数字
            githubApi.clearTokenRejected()
            displayedRateLimit.value = null
            lastRateLimitSuccessMs = 0L
            tokenTest.value = TokenTest.REMOVED
            refreshRateLimit(force = true)
        }
    }

    /** 仅将已通过验证的草稿写入设置，空草稿用于移除原凭据。 */
    fun saveAndTestToken() {
        val token = tokenInput.value.trim().takeIf { it.isNotBlank() }
        if (token == null) {
            removeToken()
            return
        }
        tokenValidation?.cancel()
        tokenValidation = viewModelScope.launch {
            tokenTest.value = TokenTest.TESTING
            val result = try {
                when (val validation = githubApi.validateToken(token)) {
                    is GitHubApi.TokenValidation.Valid -> {
                        if (!persistSettings {
                                it.copy(githubToken = token, githubUsername = validation.username)
                            }
                        ) {
                            tokenTest.value = TokenTest.SAVE_FAILED
                            return@launch
                        }
                        githubApi.clearTokenRejected()
                        validation.rateLimit?.let {
                            githubApi.applyRateLimit(it)
                            displayedRateLimit.value = it
                            lastRateLimitSuccessMs = android.os.SystemClock.elapsedRealtime()
                        } ?: refreshRateLimit(force = true)
                        TokenTest.VALID
                    }
                    GitHubApi.TokenValidation.Invalid -> TokenTest.INVALID
                }
            } catch (e: SourceException) {
                TokenTest.NETWORK
            } catch (_: IllegalArgumentException) {
                // 粘贴了换行或非 HTTP header 字符。
                TokenTest.INVALID
            }
            tokenTest.value = result
        }
    }

    /** 免费查询当前 GitHub core 额度，并在已有 Token 但未缓存用户名时顺手补拉一次 */
    fun refreshRateLimit(force: Boolean = false, onFailed: (() -> Unit)? = null) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && (rateLimitJob?.isActive == true || (lastRateLimitSuccessMs > 0L && now - lastRateLimitSuccessMs < 5_000L))) {
            return
        }
        rateLimitJob?.cancel()
        rateLimitJob = viewModelScope.launch {
            rateLimitLoading.value = true
            try {
                val fetched = githubApi.fetchRateLimit()
                if (fetched != null) {
                    displayedRateLimit.value = fetched
                    lastRateLimitSuccessMs = android.os.SystemClock.elapsedRealtime()
                } else if (force) {
                    onFailed?.invoke()
                }
                val settings = repository.state.value.settings
                if (!settings.githubToken.isNullOrBlank() &&
                    settings.githubUsername.isNullOrBlank() &&
                    !githubApi.tokenRejected.value
                ) {
                    val username = githubApi.fetchUsername()
                    if (!username.isNullOrBlank()) {
                        persistSettings { current ->
                            if (current.githubToken == settings.githubToken) current.copy(githubUsername = username)
                            else current
                        }
                    }
                }
            } finally {
                if (rateLimitJob === coroutineContext[Job]) {
                    rateLimitLoading.value = false
                }
            }
        }
    }

    /** sheet 关闭时丢弃未保存的编辑：输入框重置为已保存值，消灭幽灵草稿（所见即所存） */
    fun resetTokenDraft() {
        tokenValidation?.cancel()
        tokenInput.value = repository.state.value.settings.githubToken ?: ""
        tokenTest.value = null
    }

    // ---- 翻译服务 ----

    suspend fun readTranslationApiKey(): String = withContext(Dispatchers.IO) {
        translationKeyStore.read().orEmpty()
    }

    suspend fun fetchTranslationBalance(providerId: String, baseUrl: String, apiKey: String): String? =
        translator.fetchBalance(providerId, baseUrl, apiKey)

    /** 先探测连通性，再确认落盘配置（保留最新 totalTokens）并写入加密密钥。 */
    suspend fun verifyAndSaveTranslation(
        providerId: String,
        baseUrl: String,
        model: String,
        apiKey: String,
    ): TranslationSaveResult {
        val trimmedUrl = baseUrl.trim()
        val trimmedModel = model.trim()
        val trimmedKey = apiKey.trim()
        return when (val res = translator.verifyConfig(trimmedUrl, trimmedModel, trimmedKey)) {
            Translator.VerifyResult.Valid -> {
                val previousConfig = repository.state.value.settings.translationConfig
                val configSaved = persistSettings { s ->
                    s.copy(
                        translationConfig = s.translationConfig.copy(
                            providerId = providerId,
                            baseUrl = trimmedUrl,
                            model = trimmedModel,
                        ),
                    )
                }
                if (!configSaved) return TranslationSaveResult.SaveFailed
                val keySaved = withContext(Dispatchers.IO) { translationKeyStore.write(trimmedKey) }
                if (!keySaved) {
                    persistSettings { s -> s.copy(translationConfig = previousConfig) }
                    return TranslationSaveResult.SaveFailed
                }
                translator.clearMemoryCache()
                TranslationSaveResult.Saved
            }
            Translator.VerifyResult.InvalidKey -> TranslationSaveResult.InvalidKey
            Translator.VerifyResult.ModelNotFound -> TranslationSaveResult.ModelNotFound
            Translator.VerifyResult.RateLimited -> TranslationSaveResult.RateLimited
            is Translator.VerifyResult.NetworkError -> TranslationSaveResult.NetworkError(res.code)
        }
    }

    suspend fun removeTranslationKey(): Boolean {
        val ok = withContext(Dispatchers.IO) { translationKeyStore.write(null) }
        if (ok) translator.clearMemoryCache()
        return ok
    }

    // ---- 缓存清理 & 崩溃日志 ----

    internal data class CacheState(
        val scan: CacheManager.CacheInfo? = null,
        val cleaning: Boolean = false,
    ) {
        val scanning: Boolean get() = scan == null
        val apkBytes: Long get() = scan?.apkBytes ?: 0L
        val otherBytes: Long get() = scan?.otherBytes ?: 0L
        val totalBytes: Long get() = scan?.totalBytes ?: 0L
    }

    private val _cacheState = MutableStateFlow(CacheState())
    internal val cacheState: StateFlow<CacheState> = _cacheState.asStateFlow()
    private var cacheScan: Job? = null

    /** 设置页恢复时后台静默刷新缓存体积（供行尾展示；清理进行中不覆盖状态） */
    fun refreshCacheScan() {
        if (_cacheState.value.cleaning) return
        cacheScan?.cancel()
        cacheScan = viewModelScope.launch {
            val scan = withContext(Dispatchers.IO) { cacheManager.scan() }
            if (!_cacheState.value.cleaning) {
                _cacheState.value = CacheState(scan)
            }
        }
    }

    /** 点击「清理缓存」行时现扫一次并返回最新快照（1~3ms，防后台刚下完 APK 误判空） */
    internal suspend fun scanCacheNow(): CacheManager.CacheInfo {
        cacheScan?.cancel()
        val scan = withContext(Dispatchers.IO) { cacheManager.scan() }
        if (!_cacheState.value.cleaning) {
            _cacheState.value = CacheState(scan)
        }
        return scan
    }

    /**
     * 执行清理。返回释放的字节数（挂起直到完成——调用方用 loading 阻断动画包裹）。
     * 同步清空 downloadedApk 记录（UI 状态自动变更）+ SelfUpdater 状态复位 + 重扫更新行尾体积。
     */
    suspend fun cleanCache(): Long {
        val shown = _cacheState.value
        val scan = shown.scan ?: return 0L
        if (shown.cleaning || !_cacheState.compareAndSet(shown, shown.copy(cleaning = true))) return 0L
        var refreshed: CacheManager.CacheInfo? = null
        return try {
            // 文件已删后，即使 UI 离场也要核对相应记录。
            withContext(NonCancellable + Dispatchers.IO) {
                repository.clearMemoryCaches()
                translator.clearMemoryCache()
                clearExtraMemoryCaches()
                val freed = scan.clean() + clearStoreIndexDiskCaches()
                repository.clearMissingDownloads()
                repository.clearMemoryCaches()
                translator.clearMemoryCache()
                clearExtraMemoryCaches()
                selfUpdater.clearMissingDownload()
                reconcileStoreDownloads()
                refreshed = cacheManager.scan()
                freed
            }
        } finally {
            _cacheState.value = CacheState(scan = refreshed ?: _cacheState.value.scan, cleaning = false)
        }
    }

    suspend fun crashLogBytes(): Long = withContext(Dispatchers.IO) { cacheManager.crashLogBytes() }

    suspend fun readCrashLog(): String? = withContext(Dispatchers.IO) { cacheManager.readCrashLog() }

    suspend fun clearCrashLog(): Boolean = withContext(Dispatchers.IO) { cacheManager.clearCrashLog() }

    // ---- 备份 ----

    /** null = 数据未就绪：调用方应中止分享并提示，而不是把空备份送进分享流 */
    suspend fun exportSubscriptions(): String? = withContext(Dispatchers.Default) { repository.exportState() }

    suspend fun importSubscriptions(text: String): Int = withContext(Dispatchers.Default) { repository.importState(text) }

    suspend fun importSubscriptions(input: java.io.InputStream): Int = withContext(Dispatchers.IO) { repository.importState(input) }

}
