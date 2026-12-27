package io.candy.tick.di

import android.content.Context
import io.candy.tick.data.AppStateStore
import io.candy.tick.data.GitHubApi
import io.candy.tick.data.GitHubProvider
import io.candy.tick.data.InstallManager
import io.candy.tick.data.Notifications
import io.candy.tick.data.PROVIDER_GITHUB
import io.candy.tick.data.RepoDownloadHost
import io.candy.tick.data.RepoRepository
import io.candy.tick.data.CacheManager
import io.candy.tick.data.SelfUpdater
import io.candy.tick.data.model.SyncStatus
import io.candy.tick.data.translation.TranslationKeyStore
import io.candy.tick.data.translation.Translator
import kotlinx.coroutines.launch
import io.candy.tick.data.download.ApkDownloader
import io.candy.tick.data.store.InstalledAppCache
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadHost
import io.candy.tick.data.store.StoreSource
import io.candy.tick.data.store.StoreUpdateChecker
import io.candy.tick.data.store.appchina.AppchinaStore
import io.candy.tick.data.store.coolapk.CoolapkStore
import io.candy.tick.data.store.fdroid.FdroidStore
import io.candy.tick.data.store.honor.HonorStore
import io.candy.tick.data.store.huawei.HuaweiStore
import io.candy.tick.data.store.lenovo.LenovoStore
import io.candy.tick.data.store.nubia.NubiaStore
import io.candy.tick.data.store.oppo.OppoStore
import io.candy.tick.data.store.samsung.SamsungStore
import io.candy.tick.data.store.taptap.TapTapStore
import io.candy.tick.data.store.tencent.TencentStore
import io.candy.tick.data.store.vivo.VivoStore
import io.candy.tick.data.store.wandoujia.WandoujiaStore
import io.candy.tick.data.store.xiaomi.XiaomiStore
import io.candy.tick.util.forAppLanguage
import io.candy.tick.worker.SyncScheduler
import java.io.File
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import okhttp3.OkHttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** 手动 DI（design.md：页面少，框架是负资产） */
class AppContainer(
    context: Context,
    internal val isAppVisible: () -> Boolean,
    internal val isAppResumed: StateFlow<Boolean> = MutableStateFlow(true),
) {

    internal val appContext: Context = context.applicationContext

    val dispatcherProvider: io.candy.tick.core.common.DispatcherProvider =
        io.candy.tick.core.common.DefaultDispatcherProvider

    val coldStartAppearanceStore: io.candy.tick.core.data.ColdStartAppearanceStore by lazy {
        io.candy.tick.core.data.ColdStartAppearanceStore(appContext)
    }

    val secretVault: io.candy.tick.core.data.SecretVault by lazy {
        io.candy.tick.core.data.SecretVault(appContext.noBackupFilesDir)
    }

    val networkMonitor: io.candy.tick.core.network.NetworkMonitor by lazy {
        io.candy.tick.core.network.AndroidNetworkMonitor(appContext)
    }

    private val appExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.e("CandyTickApp", "Uncaught exception in appScope", throwable)
    }

    /** 安装结果与更新任务跨页面存活（带兜底异常处理器，防止后台收集器未捕获异常杀进程）。 */
    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + appExceptionHandler)

    /** 进程唯一根 OkHttpClient：所有业务客户端经 newBuilder() 派生，共享连接池与线程池，仅阻断 HTTPS→HTTP 明文降级重定向（允许 HTTP→HTTPS 升级）。 */
    internal val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followSslRedirects(true)
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                val response = chain.proceed(request)
                if (request.url.isHttps && response.isRedirect) {
                    val location = response.header("Location")
                    val target = location?.let { request.url.resolve(it) }
                    if (target != null && !target.isHttps) {
                        response.close()
                        throw java.net.ProtocolException("Refused HTTPS-to-HTTP redirect to ${target.host}")
                    }
                }
                response
            }
            .build()
    }

    /** 前后台全量同步共享互斥锁：防止手动下拉刷新与 SyncJobService 并发双倍消耗 GitHub 配额。 */
    internal val fullSyncMutex = Mutex()

    private val appStateStoreLazy = lazy {
        AppStateStore(
            context = context,
            sharedSecretVault = secretVault,
        )
    }
    val appStateStore: AppStateStore by appStateStoreLazy

    val githubAccelEngine: io.candy.tick.data.accel.GitHubAccelerationEngine by lazy {
        io.candy.tick.data.accel.GitHubAccelerationEngine(
            stateStore = appStateStore,
            scope = appScope,
            baseClient = httpClient,
        )
    }

    /** 供 Markdown 图片与大图查看器共用：共享根连接池并叠加 GitHub 公开静态资源加速拦截器与整体超时上限。 */
    internal val imageHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor(githubAccelEngine.interceptor())
            .build()
    }

    fun trimMemoryCaches(level: Int) {
        io.candy.tick.ui.common.trimMarkdownImageMemoryCache(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            io.candy.tick.ui.common.clearMarkdownParsedStateCache()
            io.candy.tick.ui.detail.clearReadmeChunksCache()
            io.candy.tick.ui.detail.clearDetailHistoryCache()
            if (repoRepositoryLazy.isInitialized()) repoRepository.clearMemoryCaches()
            if (translatorLazy.isInitialized()) translator.clearMemoryCache()
            clearStoreIndexMemoryCaches()
            if (rulesUpdaterLazy.isInitialized()) rulesUpdater.clearDetailCache()
        }
    }

    fun clearAllExtraMemoryCaches() {
        io.candy.tick.ui.common.trimMarkdownImageMemoryCache(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        io.candy.tick.ui.common.clearMarkdownParsedStateCache()
        io.candy.tick.ui.detail.clearReadmeChunksCache()
        io.candy.tick.ui.detail.clearDetailHistoryCache()
        clearStoreIndexMemoryCaches()
        reconcilePreviewDownloadsIfInitialized()
        if (rulesUpdaterLazy.isInitialized()) rulesUpdater.clearDetailCache()
    }

    /** 自动同步信号（SyncJobService 写，首页读）：进度细线 + 结果胶囊；同进程直写无边界问题 */
    val syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)

    val githubApi: GitHubApi by lazy {
        GitHubApi(
            tokenProvider = { appStateStore.state.value.settings.githubToken },
            baseClient = httpClient,
            accelEngine = githubAccelEngine,
        )
    }

    val installManager: InstallManager by lazy {
        InstallManager(
            context = context,
            scope = appScope,
            isAppVisible = isAppVisible,
            languageProvider = { appStateStore.state.value.settings.language },
        )
    }

    val apkDownloader: ApkDownloader by lazy { ApkDownloader(ApkDownloader.defaultClient(httpClient)) }

    private val selfUpdaterLazy = lazy {
        SelfUpdater(
            context = context,
            githubApi = githubApi,
            installManager = installManager,
            store = appStateStore,
            scope = appScope,
            isAppVisible = isAppVisible,
        ).also { updater ->
            updater.observeInstallResults() // 自更新安装失败此前无人消费（详情页专属订阅）
            appScope.launch { updater.state.collect { syncDownloadKeepAlive() } }
        }
    }

    val selfUpdater: SelfUpdater by selfUpdaterLazy

    val syncScheduler: SyncScheduler by lazy {
        SyncScheduler(
            context = appContext,
            appScope = appScope,
            networkMonitor = networkMonitor,
            isSyncBusy = { fullSyncMutex.isLocked || syncStatus.value is SyncStatus.Running },
            runOnOpenSync = { io.candy.tick.worker.SyncRunner.run(appContext, this) },
        )
    }
    val cacheManager: CacheManager by lazy {
        CacheManager(
            context = context,
            protectedStorePackages = {
                if (storeDownloads.isInitialized()) storeDownloadHost.busyPackages() else emptySet()
            },
            protectedRepoIds = {
                if (repoDownloadsLazy.isInitialized()) repoDownloadHost.busyRepoIds() else emptySet()
            },
            isSelfUpdateBusy = {
                selfUpdaterLazy.isInitialized() && selfUpdater.state.value is SelfUpdater.State.Downloading
            },
            clearLiveImageCache = { io.candy.tick.ui.common.clearLiveMarkdownImageCache() },
            skipStoreIndexDir = { storeSourcesLazy.isInitialized() },
        )
    }
    val translationKeyStore: TranslationKeyStore by lazy {
        TranslationKeyStore(secretVault)
    }

    private val translatorLazy = lazy {
        fun isConfigReady(hasKey: Boolean, cfg: io.candy.tick.data.model.TranslationConfig): Boolean =
            hasKey &&
                Translator.chatCompletionsUrl(cfg.baseUrl) != null &&
                cfg.model.isNotBlank()

        val initialConfigured = isConfigReady(
            translationKeyStore.hasKey.value,
            appStateStore.state.value.settings.translationConfig,
        )
        val configuredFlow = combine(translationKeyStore.hasKey, appStateStore.state) { hasKey, st ->
            isConfigReady(hasKey, st.settings.translationConfig)
        }.stateIn(appScope, SharingStarted.Eagerly, initialConfigured)

        Translator(
            configProvider = { appStateStore.state.value.settings.translationConfig },
            apiKeyProvider = { translationKeyStore.read() },
            isConfigured = configuredFlow,
            cacheDir = context.cacheDir,
            onTokensUsed = { delta ->
                appScope.launch {
                    appStateStore.update { st ->
                        val cur = st.settings.translationConfig
                        st.copy(
                            settings = st.settings.copy(
                                translationConfig = cur.copy(totalTokens = cur.totalTokens + delta),
                            ),
                        )
                    }
                }
            },
            baseClient = httpClient,
        )
    }

    val translator: Translator by translatorLazy

    init {
        io.candy.tick.data.store.StoreHttp.installBaseClientProvider { httpClient }
        // 异步预建通知通道：先等状态加载完成再按用户应用内语言建渠道，避免冷启动主线程 Binder IPC 与语言竞态。
        appScope.launch(Dispatchers.IO) {
            io.candy.tick.util.runQuietly {
                appStateStore.awaitLoaded()
                Notifications.ensureChannels(context.forAppLanguage(appStateStore.state.value.settings.language))
            }
        }
    }

    private val repoRepositoryLazy = lazy {
        RepoRepository(
            store = appStateStore,
            providers = mapOf(PROVIDER_GITHUB to GitHubProvider(githubApi)),
            filesDir = context.filesDir,
            hasUsableToken = { githubApi.hasToken },
            cacheDir = context.cacheDir,
        )
    }

    val repoRepository: RepoRepository by repoRepositoryLazy

    /** 仓库 APK 下载宿主（App 级）：离开详情页不中断下载，重进页面按 repoId 重绑进度 */
    private val repoDownloadsLazy = lazy {
        RepoDownloadHost(
            scope = appScope,
            repository = repoRepository,
            githubApi = githubApi,
            installManager = installManager,
            appContext = context,
            isAppVisible = isAppVisible,
        ).also { host ->
            appScope.launch { host.states.collect { syncDownloadKeepAlive() } }
        }
    }

    val repoDownloadHost: RepoDownloadHost by repoDownloadsLazy

    /** 已适配的应用商店数据源集合（单点注册） */
    private val storeSourcesLazy = lazy {
        io.candy.tick.data.store.StoreHttp.installBaseClient(httpClient)
        mapOf<String, StoreSource>(
            StoreCatalog.ID_XIAOMI to XiaomiStore(
                stateDir = File(context.noBackupFilesDir, "xiaomi-store"),
                previousUpdates = { appStateStore.state.value.storeState.updates },
                grayProbeEnabled = { appStateStore.state.value.settings.storePrefs.xiaomiGrayProbe },
            ),
            StoreCatalog.ID_VIVO to VivoStore(),
            StoreCatalog.ID_WANDOUJIA to WandoujiaStore(),
            StoreCatalog.ID_TENCENT to TencentStore(),
            StoreCatalog.ID_COOLAPK to CoolapkStore(),
            StoreCatalog.ID_APPCHINA to AppchinaStore(),
            StoreCatalog.ID_FDROID to FdroidStore(
                id = StoreCatalog.ID_FDROID,
                cacheDir = context.cacheDir,
                mirrorProvider = { appStateStore.state.value.settings.storePrefs.fdroidMirror },
            ),
            StoreCatalog.ID_IZZYONDROID to FdroidStore(
                id = StoreCatalog.ID_IZZYONDROID,
                cacheDir = context.cacheDir,
            ),
            StoreCatalog.ID_OPPO to OppoStore(),
            StoreCatalog.ID_HUAWEI to HuaweiStore(stateDir = File(context.noBackupFilesDir, "huawei-store")),
            StoreCatalog.ID_HONOR to HonorStore(),
            StoreCatalog.ID_SAMSUNG to SamsungStore(stateDir = File(context.noBackupFilesDir, "samsung-store")),
            StoreCatalog.ID_LENOVO to LenovoStore(),
            StoreCatalog.ID_NUBIA to NubiaStore(),
            StoreCatalog.ID_TAPTAP to TapTapStore(),
        )
    }

    val storeSources: Map<String, StoreSource> by storeSourcesLazy

    /** 仅在商店源已初始化时清理其进程内索引解析缓存，避免为清理缓存而提前初始化商店源。 */
    fun clearStoreIndexMemoryCaches() {
        if (!storeSourcesLazy.isInitialized()) return
        storeSources.values.forEach { it.clearMemoryCache() }
    }

    /** 仅在商店源已初始化时在各源内部锁保护下清理磁盘索引缓存（避免与 FdroidStore.syncMutex 竞态）。 */
    suspend fun clearStoreIndexDiskCaches(): Long {
        if (!storeSourcesLazy.isInitialized()) return 0L
        var freed = 0L
        for (source in storeSources.values) {
            freed += source.clearDiskCache()
        }
        return freed
    }

    /** 仅在仓库下载宿主已初始化时核对未订阅临时包记录。 */
    fun reconcilePreviewDownloadsIfInitialized() {
        if (!repoDownloadsLazy.isInitialized()) return
        repoDownloadHost.reconcilePreviewDownloads()
    }

    val installedAppCache: InstalledAppCache by lazy { InstalledAppCache(context) }

    val storeUpdateChecker: StoreUpdateChecker by lazy {
        StoreUpdateChecker(
            context = context,
            stateStore = appStateStore,
            sources = storeSources,
            installedAppCache = installedAppCache,
        )
    }

    private val storeDownloads = lazy {
        StoreDownloadHost(
            scope = appScope,
            appContext = context,
            stateStore = appStateStore,
            downloader = apkDownloader,
            installManager = installManager,
            checker = storeUpdateChecker,
            isAppVisible = isAppVisible,
            isAppResumed = isAppResumed,
            sources = storeSources,
            networkMonitor = networkMonitor,
        ).also { host ->
            appScope.launch { host.states.collect { syncDownloadKeepAlive() } }
            appScope.launch { host.manualState.collect { syncDownloadKeepAlive() } }
            appScope.launch { host.manualBatchState.collect { syncDownloadKeepAlive() } }
        }
    }

    val storeDownloadHost: StoreDownloadHost by storeDownloads

    // ── 应用分析与快照（LibChecker 核心整合，按需惰性初始化） ──
    val inspectReloadSignal = MutableStateFlow(0)
    val snapshotReloadSignal = MutableStateFlow(0)

    val inspectPrefsStore: io.candy.tick.inspect.InspectPrefsStore by lazy {
        io.candy.tick.inspect.InspectPrefsStore(context)
    }

    val rulesDatabase: io.candy.tick.inspect.rules.RulesDatabase by lazy {
        io.candy.tick.inspect.rules.RulesDatabase(context)
    }

    val chartRulesStore: io.candy.tick.inspect.rules.ChartRulesStore by lazy {
        io.candy.tick.inspect.rules.ChartRulesStore(context)
    }

    private val rulesUpdaterLazy = lazy {
        io.candy.tick.inspect.rules.RulesUpdater(
            httpClient = httpClient.newBuilder()
                .connectTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
                .addInterceptor(githubAccelEngine.interceptor())
                .build(),
            directHttpClient = httpClient.newBuilder()
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
                .build(),
            rulesDatabase = rulesDatabase,
            chartRulesStore = chartRulesStore,
        )
    }

    val rulesUpdater: io.candy.tick.inspect.rules.RulesUpdater by rulesUpdaterLazy

    val appInspector: io.candy.tick.inspect.engine.AppInspector by lazy {
        io.candy.tick.inspect.engine.AppInspector(context, rulesDatabase, chartRulesStore)
    }

    val snapshotDatabase: io.candy.tick.inspect.snapshot.SnapshotDatabase by lazy {
        io.candy.tick.inspect.snapshot.SnapshotDatabase(context)
    }

    val snapshotCaptureEngine: io.candy.tick.inspect.snapshot.SnapshotCaptureEngine by lazy {
        io.candy.tick.inspect.snapshot.SnapshotCaptureEngine(context, rulesDatabase)
    }

    val snapshotDiffLoader: io.candy.tick.inspect.snapshot.SnapshotDiffLoader by lazy {
        io.candy.tick.inspect.snapshot.SnapshotDiffLoader(
            database = snapshotDatabase,
            captureEngine = snapshotCaptureEngine,
            rulesDatabase = rulesDatabase,
        )
    }

    fun createPackageChangeMonitor(): io.candy.tick.inspect.PackageChangeMonitor =
        io.candy.tick.inspect.PackageChangeMonitor(appContext)

    fun isUnmeteredNetwork(): Boolean = networkMonitor.isUnmetered()

    /** Lifecycle and cleanup callbacks only need the host when it has active or persisted work (never blocks cold-start main thread). */
    fun existingStoreDownloads(): StoreDownloadHost? {
        if (storeDownloads.isInitialized()) return storeDownloadHost
        if (!appStateStoreLazy.isInitialized()) return null
        return if (appStateStore.state.value.storeState.downloaded.isNotEmpty()) storeDownloadHost else null
    }

    /** 检查是否有活跃下载/校验/安装任务，仅探测已初始化的宿主，避免退后台时提前实例化未使用模块。 */
    fun hasActiveDownloads(): Boolean = activeDownloadCount() > 0

    private fun activeDownloadCount(): Int {
        var count = 0
        if (repoDownloadsLazy.isInitialized()) {
            count += repoDownloadHost.states.value.values.count { it is io.candy.tick.data.RepoDownloadState.Active }
        }
        if (storeDownloads.isInitialized()) {
            count += storeDownloadHost.states.value.values.count {
                it is io.candy.tick.data.store.StoreTaskState.Downloading ||
                    it is io.candy.tick.data.store.StoreTaskState.Verifying ||
                    it is io.candy.tick.data.store.StoreTaskState.Installing
            }
            if (storeDownloadHost.hasActiveManualWork()) count++
        }
        if (selfUpdaterLazy.isInitialized() && selfUpdater.state.value is SelfUpdater.State.Downloading) {
            count++
        }
        return count
    }

    private fun syncDownloadKeepAlive() {
        val count = activeDownloadCount()
        val language = if (appStateStoreLazy.isInitialized()) {
            appStateStore.state.value.settings.language
        } else {
            ""
        }
        io.candy.tick.worker.DownloadKeepAlive.update(
            context = appContext,
            activeDownloads = count,
            language = language,
            isAppVisible = isAppVisible(),
        )
    }

    init {
        appScope.launch {
            isAppResumed.collect { resumed ->
                if (resumed && activeDownloadCount() > 0) {
                    syncDownloadKeepAlive()
                }
            }
        }
    }
}
