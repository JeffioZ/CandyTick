package io.candy.tick.ui.detail

import io.candy.tick.CandyTickApp
import io.candy.tick.data.RepoDownloadState
import io.candy.tick.data.RepoDownloadHost
import android.content.Context
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.candy.tick.data.COMMITS_PER_PAGE
import io.candy.tick.data.InstallManager
import io.candy.tick.data.PROVIDER_GITHUB
import io.candy.tick.data.RELEASES_PER_PAGE
import io.candy.tick.data.ReadmeDocument
import io.candy.tick.data.ReadmeLoadResult
import io.candy.tick.data.RepoInfo
import io.candy.tick.data.RepoInfoResult
import io.candy.tick.data.RepoRepository
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.isInaccessible
import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.model.ApkPublication
import io.candy.tick.data.model.BranchInfo
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.data.model.RepoSnapshot
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.TrackedRepo
import io.candy.tick.data.model.DownloadedApk
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

sealed interface DetailTarget {
    val routeKey: String

    data class Tracked(val repoId: Long) : DetailTarget {
        override val routeKey: String get() = "detail-$repoId"
    }

    data class Preview(
        val owner: String,
        val repo: String,
        val repoId: Long? = null,
        val provider: String = PROVIDER_GITHUB,
    ) : DetailTarget {
        override val routeKey: String get() = "preview-$provider-${owner.lowercase()}/${repo.lowercase()}"
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DetailViewModel(
    val target: DetailTarget,
    private val repository: RepoRepository,
    private val installManager: InstallManager,
    private val downloadHost: RepoDownloadHost,
    context: Context,
    initialTab: DetailTab = DetailTab.README,
) : ViewModel() {

    val repoId: Long get() = resolvedRepoId.value ?: -1L

    @Immutable
    data class ReadmeNavTarget(
        val path: String? = null,
        val ref: String? = null,
    )

    @Immutable
    data class UiState(
        val repo: TrackedRepo? = null,
        val previewInfo: RepoInfo? = null,
        val previewBranch: String? = null,
        val previewProvider: String = PROVIDER_GITHUB,
        val previewFailed: SourceError? = null,
        val addingSubscription: Boolean = false,
        val snapshot: RepoSnapshot? = null,
        val manualRefresh: Boolean = false,
        val bannerRetrying: Boolean = false,
        val snapshotLoading: Boolean = false,
        val banner: SourceError? = null,
        /** 源已明确不可访问（404/Token 无权）：徽章与首页同口径翻「不可访问」，成功刷新即复位 */
        val sourceGone: Boolean = false,
        val tab: DetailTab = DetailTab.README,
        val linkSuggestion: Pair<String, String>? = null, // (包名, 应用标签)，唯一匹配时才有
        val readme: ReadmeDocument? = null,
        val readmeLoading: Boolean = false,
        val readmeReloading: Boolean = false,
        val readmeNotFound: Boolean = false,
        val readmeError: SourceError? = null,
        val readmeStale: Boolean = false,
        val readmeStack: List<ReadmeNavTarget> = emptyList(),
        val readmeTargetPath: String? = null,
        val readmeTargetRef: String? = null,
        val commits: List<CommitRecord> = emptyList(),
        val commitsLoading: Boolean = false,
        val commitsEnd: Boolean = false,
        val commitsFailed: Boolean = false,
        val commitsError: SourceError? = null,
        val commitsPagingPaused: Boolean = false,
        val releases: List<ReleaseRecord> = emptyList(),
        val requestedRelease: ReleaseRecord? = null,
        val releasesLoading: Boolean = false,
        val releasesEnd: Boolean = false,
        val releasesFailed: Boolean = false,
        val releasesError: SourceError? = null,
        val releasesPagingPaused: Boolean = false,
        // page1 重载进行中（仅 refresh 触发）：footer 用它压掉与刷新头重复的小点，
        // 完成即清。翻页加载（load-more）不走这个标记，小点照常
        val commitsReloading: Boolean = false,
        val releasesReloading: Boolean = false,
        val download: RepoDownloadState? = null,
        val previewDownloadedApk: DownloadedApk? = null,
        val selectedAssets: Map<String, ApkAsset> = emptyMap(), // releaseKey(tag) → 手选覆盖
        val branches: List<BranchInfo>? = null, // null until a successful response, which may be empty
        val branchesLoading: Boolean = false,
        val branchesFailed: Boolean = false,
        val nextBranchPage: Int? = 1,
        val installEpoch: Int = 0, // ON_RESUME 递增：安装完成后破除版本对比的重组跳过
    ) {
        val isTracked: Boolean get() = repo != null
        val isPreview: Boolean get() = repo == null
        val displayOwner: String? get() = repo?.owner ?: previewInfo?.owner
        val displayRepo: String? get() = repo?.repo ?: previewInfo?.repo
        val displayProvider: String get() = repo?.provider ?: previewProvider
        val displayExplicitBranch: String? get() = if (repo != null) repo.branch else previewBranch
        val displayBranch: String? get() = displayExplicitBranch ?: snapshot?.defaultBranch
        val displayTitle: String? get() = repo?.let { it.noteName?.takeIf(String::isNotBlank) ?: it.repo } ?: previewInfo?.repo
        val displayRepoId: Long? get() = repo?.id ?: previewInfo?.githubId

        val syncing: Boolean get() = snapshotLoading || commitsReloading || releasesReloading || readmeReloading
        val refreshing: Boolean get() = manualRefresh && syncing
        val bannerBusy: Boolean get() = bannerRetrying && syncing

        /** A pull or banner retry joins the active refresh and releases as the last request settles. */
        internal fun withManualRefresh(
            requested: Boolean = manualRefresh,
            fromBanner: Boolean = bannerRetrying,
        ): UiState {
            val active = requested && syncing
            val bannerActive = fromBanner && syncing
            return if (manualRefresh == active && bannerRetrying == bannerActive) this
            else copy(manualRefresh = active, bannerRetrying = bannerActive)
        }

        internal fun forNewBranch(reloadCommits: Boolean = true): UiState = copy(
            readme = null, readmeLoading = false, readmeReloading = false,
            readmeNotFound = false, readmeError = null, readmeStale = false,
            readmeStack = emptyList(), readmeTargetPath = null, readmeTargetRef = null,
            commits = emptyList(), commitsEnd = false, commitsFailed = false, commitsError = null, commitsPagingPaused = false,
            commitsLoading = false, commitsReloading = syncing && reloadCommits,
            banner = banner?.takeUnless { it == SourceError.BranchUnavailable },
        )
    }

    sealed interface Event {
        data class InstallResultEvent(val result: InstallManager.InstallResult) : Event
        data class AutoLinked(val displayName: String) : Event
        data object DownloadMissing : Event
        data class ChoosePackage(val tag: String) : Event
        data object SubscriptionAdded : Event
        data class SubscriptionRemoved(val displayName: String) : Event
    }

    /** 详情页浏览页签：README / 发布 / 提交 */
    enum class DetailTab { README, RELEASES, COMMITS }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    private val initialSeed: RepoInfo? = (target as? DetailTarget.Preview)?.let {
        repository.peekPreviewSeed(it.owner, it.repo, it.provider)
    }

    private val initialTrackedId: Long? = when (target) {
        is DetailTarget.Tracked -> target.repoId
        is DetailTarget.Preview -> {
            val repos = repository.state.value.repos
            val byId = target.repoId?.takeIf { it > 0L } ?: initialSeed?.githubId?.takeIf { it > 0L }
            byId ?: repos.firstOrNull {
                it.provider == target.provider &&
                    it.owner.equals(target.owner, ignoreCase = true) &&
                    it.repo.equals(target.repo, ignoreCase = true)
            }?.id
        }
    }

    private val resolvedRepoId = MutableStateFlow<Long?>(initialTrackedId)

    private val _state = MutableStateFlow(repository.state.value.let { current ->
        val id = initialTrackedId
        val tracked = id?.let { rid -> current.repos.find { it.id == rid } }
        val previewTarget = target as? DetailTarget.Preview
        val seed = if (tracked == null) initialSeed else null
        val snapshot = if (tracked != null) current.snapshots[tracked.id] else seed?.toSnapshot()
        val cache = tracked?.let { DetailHistoryCache.pages(it) }
        val effectiveBranch = tracked?.branch ?: snapshot?.defaultBranch
        val commits = cache?.takeIf { it.branch == effectiveBranch }?.commits
        val releases = cache?.releases
        val cacheId = tracked?.id ?: seed?.githubId?.takeIf { it > 0L }
        val cachedReadme = cacheId?.let { repository.peekCachedReadme(it, effectiveBranch, null) }
        UiState(
            repo = tracked,
            previewInfo = seed,
            previewProvider = previewTarget?.provider ?: PROVIDER_GITHUB,
            snapshot = snapshot,
            snapshotLoading = tracked == null && seed == null,
            tab = initialTab,
            readme = cachedReadme,
            commits = commits.orEmpty(), commitsEnd = commits != null && commits.size < COMMITS_PER_PAGE,
            releases = releases.orEmpty(), releasesEnd = releases != null && releases.size < RELEASES_PER_PAGE,
        )
    })
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val appContext: Context = context.applicationContext
    private fun apkDirFor(id: Long): File = File(appContext.filesDir, "apks/$id")
    private fun currentRepoId(): Long? = _state.value.repo?.id ?: resolvedRepoId.value
    private val commitCursor = HistoryCursor(COMMITS_PER_PAGE, CommitRecord::sha)
    private val releaseCursor = HistoryCursor(RELEASES_PER_PAGE, ReleaseRecord::tagName)
    private val completedBranchDates = mutableSetOf<String>()
    private var anonymousDateRequests = 0
    private var commitsGen = 0 // 提交列表代数：切分支/刷新时 +1，迟到的旧响应作废
    private var releasesGen = 0 // 版本列表代数：刷新时 +1，迟到的旧页响应作废
    private var readmeGen = 0 // README 代数：切分支/切文档/刷新时 +1，迟到的旧响应作废
    private var pullReadmeGen: Int? = null // 标记当前 pendingPull 关联的 README 请求代数，防止被切文档/切分支打断后卡死刷新态
    // Main-thread requests update their cursors independently. During a pull, only their
    // network results are held; downloads, installation and user choices stay live in _state.
    private var pendingPull: UiState? = null

    private fun detachReadmeFromPull() {
        pullReadmeGen = null
        if (pendingPull?.readmeReloading == true) {
            updateHistory { it.copy(readmeReloading = false).withManualRefresh() }
        }
    }

    private fun updateHistory(change: (UiState) -> UiState) {
        val shown = _state.value
        val pending = pendingPull
        val next = change(pending ?: shown)
        if (next.refreshing) {
            pendingPull = next
            _state.value = shown.copy(
                manualRefresh = true, snapshotLoading = true,
                readmeReloading = next.readmeReloading,
                commitsReloading = next.commitsReloading,
                commitsLoading = next.commitsReloading && !shown.commitsEnd && !shown.commitsFailed,
                releasesReloading = next.releasesReloading,
                releasesLoading = next.releasesReloading && !shown.releasesEnd && !shown.releasesFailed,
            )
        } else if (pending != null) {
            val applyPullReadme = pullReadmeGen == readmeGen
            pullReadmeGen = null
            pendingPull = null
            val store = repository.state.value
            val id = currentRepoId()
            val tracked = id?.let { rid -> store.repos.firstOrNull { it.id == rid } }
            _state.value = shown.copy(
                repo = tracked,
                previewInfo = next.previewInfo,
                snapshot = if (tracked != null) store.snapshots[tracked.id] ?: shown.snapshot else next.snapshot,
                manualRefresh = false, snapshotLoading = next.snapshotLoading, banner = next.banner,
                sourceGone = next.sourceGone,
                readme = if (applyPullReadme) next.readme else shown.readme,
                readmeLoading = if (applyPullReadme) next.readmeLoading else shown.readmeLoading,
                readmeReloading = false,
                readmeNotFound = if (applyPullReadme) next.readmeNotFound else shown.readmeNotFound,
                readmeError = if (applyPullReadme) next.readmeError else shown.readmeError,
                readmeStale = if (applyPullReadme) next.readmeStale else shown.readmeStale,
                commits = next.commits, commitsEnd = next.commitsEnd, commitsFailed = next.commitsFailed, commitsError = next.commitsError,
                commitsLoading = next.commitsLoading, commitsReloading = next.commitsReloading, commitsPagingPaused = next.commitsPagingPaused,
                releases = next.releases, releasesEnd = next.releasesEnd, releasesFailed = next.releasesFailed, releasesError = next.releasesError,
                releasesLoading = next.releasesLoading, releasesReloading = next.releasesReloading, releasesPagingPaused = next.releasesPagingPaused,
            )
        } else {
            _state.value = next
        }
    }

    private data class LinkedAppKey(val owner: String, val repo: String, val pkg: String?, val dismissed: Boolean)

    private fun TrackedRepo.linkKey() = LinkedAppKey(owner, repo, linkedPackage, autoLinkDismissed)

    // A candidate belongs to the repository and installed apps, independently of the current link.
    private var suggestionLookup: Pair<String, Int>? = null

    private suspend fun resolveSuggestion(id: Long, owner: String, repo: String) {
        val lookup = repo to _state.value.installEpoch
        if (lookup == suggestionLookup) return
        val candidate = withContext(Dispatchers.IO) {
            // 自家仓库：containment 的应用池排除自身，永远找不到——显式自荐。
            // 手动取消关联只压「自动重连」（dismissed），建议条仍应给出手动重连入口
            if (owner.equals(io.candy.tick.data.SelfUpdater.APP_OWNER, ignoreCase = true) &&
                repo.equals(io.candy.tick.data.SelfUpdater.APP_REPO, ignoreCase = true)
            ) {
                io.candy.tick.util.AppMatcher.selfCandidate(appContext)
            } else {
                io.candy.tick.util.AppMatcher.containmentSuggestion(appContext, repo)
            }
        }
        if (repository.state.value.repos.find { it.id == id }?.repo != repo) return
        if (suggestionLookup?.let { it.first == repo && it.second > lookup.second } == true) return
        suggestionLookup = lookup
        _state.update { it.copy(linkSuggestion = candidate?.let { app -> app.packageName to app.label }) }
    }

    init {
        viewModelScope.launch {
            _state.map { s ->
                val repo = s.repo
                val remote = s.snapshot?.currentComparableVersion
                if (repo != null && repo.linkedPackage != null && remote != null) {
                    Triple(repo, remote, s.installEpoch)
                } else null
            }.distinctUntilChanged().collect { triple ->
                val (repo, remote, _) = triple ?: return@collect
                val local = withContext(Dispatchers.IO) {
                    io.candy.tick.util.installedVersionName(appContext, repo)
                } ?: return@collect
                if (io.candy.tick.util.VersionCompare.comparableCommitHashes(remote, local) != null) {
                    repository.resolveCommitVersionOrder(repo.id, remote, local)
                }
            }
        }
        viewModelScope.launch {
            resolvedRepoId.filterNotNull().distinctUntilChanged().flatMapLatest { id ->
                repository.state.map { s -> id to s }
            }.collect { (id, s) ->
                val tracked = s.repos.find { it.id == id }
                _state.update {
                    val shown = it.repo
                    if (tracked == null && it.previewInfo != null) {
                        // 纯预览态，或从 RoutePreview 原地添加后又移除：保留内存快照与当前分支，原地降级回预览态
                        if (shown != null) suggestionLookup = null
                        return@update if (shown == null) it else it.copy(
                            repo = null,
                            previewBranch = shown.branch,
                            snapshot = it.snapshot ?: it.previewInfo.toSnapshot(),
                            linkSuggestion = null,
                            download = null,
                        )
                    }
                    val holdOverview = it.refreshing && tracked != null && shown != null && tracked.addedAt == shown.addedAt
                    it.copy(
                        repo = if (holdOverview && (tracked.owner != shown.owner || tracked.repo != shown.repo)) {
                            tracked.copy(owner = shown.owner, repo = shown.repo)
                        } else tracked,
                        snapshot = when {
                            holdOverview -> it.snapshot
                            tracked != null -> s.snapshots[id] ?: it.snapshot
                            else -> s.snapshots[id]
                        },
                        linkSuggestion = if (it.repo?.repo == tracked?.repo) it.linkSuggestion else null,
                    )
                }
            }
        }
        viewModelScope.launch {
            resolvedRepoId.filterNotNull().distinctUntilChanged().flatMapLatest { id ->
                combine(
                    repository.state.map { state ->
                        state.repos.find { it.id == id }?.linkKey()
                    }.distinctUntilChanged(),
                    _state.map { it.installEpoch }.distinctUntilChanged(),
                ) { key, _ -> id to key }
            }.conflate().collect { (id, key) ->
                if (key == null) return@collect
                if (key.pkg != null) {
                    val installed = withContext(Dispatchers.IO) {
                        try {
                            appContext.packageManager.getPackageInfo(key.pkg, 0)
                            true
                        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                            false
                        } catch (_: SecurityException) {
                            true // A visibility restriction is not evidence of an uninstall.
                        }
                    }
                    if (!installed && repository.state.value.repos.find { it.id == id }?.linkKey() == key) {
                        repository.setLinkedPackage(id, null, autoClear = true, expectedPackage = key.pkg)
                    }
                } else {
                    val auto = if (key.dismissed) null else withContext(Dispatchers.IO) {
                        io.candy.tick.util.AppMatcher.bestAutoMatch(appContext, key.owner, key.repo)
                    }
                    if (repository.state.value.repos.find { it.id == id }?.linkKey() != key) return@collect
                    if (auto != null) {
                        if (repository.setLinkedPackage(id, auto.packageName, newLabel = auto.label, onlyIfUnlinked = true)) {
                            _events.send(Event.AutoLinked(auto.label.ifBlank { auto.packageName }))
                        }
                    } else {
                        resolveSuggestion(id, key.owner, key.repo)
                    }
                }
            }
        }
        viewModelScope.launch {
            installManager.packageInstalled.collect { pkg ->
                val id = currentRepoId() ?: return@collect
                val repo = repository.state.value.repos.find { it.id == id } ?: return@collect
                if (repo.linkedPackage == pkg || repo.linkedPackage == null) onAppResume()
            }
        }
        viewModelScope.launch {
            downloadHost.autoLinked.collect { (id, displayName) ->
                if (id == currentRepoId()) _events.send(Event.AutoLinked(displayName))
            }
        }
        viewModelScope.launch {
            resolvedRepoId.filterNotNull().distinctUntilChanged().flatMapLatest { id ->
                installManager.resultsFor(id)
            }.collect { result ->
                _events.send(Event.InstallResultEvent(result))
            }
        }
        // 下载进度与未订阅临时包按 repoId 重绑：App 级宿主持有状态，离开详情页不中断
        viewModelScope.launch {
            resolvedRepoId.filterNotNull().distinctUntilChanged().flatMapLatest { id ->
                combine(
                    downloadHost.states.map { it[id] },
                    downloadHost.previewDownloads.map { it[id] },
                ) { transfer, previewApk -> transfer to previewApk }
            }.collect { (transfer, previewApk) ->
                _state.update { it.copy(download = transfer, previewDownloadedApk = previewApk) }
            }
        }
        when {
            _state.value.isTracked -> refresh(silent = true)
            _state.value.previewInfo != null -> loadActivePreviewTab()
            else -> loadInitialPreview()
        }
    }

    private fun loadActivePreviewTab() {
        when (_state.value.tab) {
            DetailTab.README -> ensureReadmeLoaded()
            DetailTab.RELEASES -> {
                val s = _state.value
                if (!s.releasesLoading && !s.releasesReloading && s.releases.isEmpty() && !s.releasesEnd && !s.releasesFailed) {
                    loadReleases()
                }
            }
            DetailTab.COMMITS -> {
                val s = _state.value
                if (!s.commitsLoading && !s.commitsReloading && s.commits.isEmpty() && !s.commitsEnd && !s.commitsFailed) {
                    loadCommits()
                }
            }
        }
    }

    fun retryInitialPreview() {
        if (_state.value.isTracked || _state.value.previewInfo != null) {
            refresh()
            return
        }
        loadInitialPreview()
    }

    private fun loadInitialPreview() {
        val previewTarget = target as? DetailTarget.Preview ?: return
        _state.update { it.copy(snapshotLoading = true, previewFailed = null, banner = null) }
        viewModelScope.launch {
            try {
                when (val res = repository.addPreview(previewTarget.owner, previewTarget.repo, previewTarget.provider)) {
                    is RepoInfoResult.Fetched -> {
                        val info = res.info
                        repository.putPreviewSeed(info, previewTarget.provider)
                        val existingTracked = repository.state.value.repos.find { it.id == info.githubId }
                        resolvedRepoId.value = info.githubId
                        if (existingTracked != null) {
                            _state.update {
                                it.copy(
                                    repo = existingTracked,
                                    previewInfo = info,
                                    snapshot = repository.state.value.snapshots[info.githubId] ?: info.toSnapshot(),
                                    snapshotLoading = false,
                                    previewFailed = null,
                                )
                            }
                            refresh(silent = true)
                        } else {
                            val cachedReadme = repository.peekCachedReadme(info.githubId, info.defaultBranch, null)
                            _state.update {
                                it.copy(
                                    previewInfo = info,
                                    snapshot = info.toSnapshot(),
                                    snapshotLoading = false,
                                    previewFailed = null,
                                    readme = it.readme ?: cachedReadme,
                                )
                            }
                            loadActivePreviewTab()
                        }
                    }
                    RepoInfoResult.NotModified -> {
                        _state.update { it.copy(snapshotLoading = false, previewFailed = SourceError.Http(304)) }
                    }
                }
            } catch (e: SourceException) {
                _state.update { it.copy(snapshotLoading = false, previewFailed = e.error) }
            } catch (_: Exception) {
                _state.update { it.copy(snapshotLoading = false, previewFailed = SourceError.NetworkUnreachable) }
            }
        }
    }

    fun setTab(newTab: DetailTab) {
        _state.update { it.copy(tab = newTab) }
        if (_state.value.isPreview && _state.value.previewInfo == null) return
        when (newTab) {
            DetailTab.README -> ensureReadmeLoaded()
            DetailTab.RELEASES -> {
                val s = _state.value
                if (!s.releasesLoading && !s.releasesReloading && s.releases.isEmpty() && !s.releasesEnd && !s.releasesFailed) {
                    loadReleases()
                }
            }
            DetailTab.COMMITS -> {
                val s = _state.value
                if (!s.commitsLoading && !s.commitsReloading && s.commits.isEmpty() && !s.commitsEnd && !s.commitsFailed) {
                    loadCommits()
                }
            }
        }
    }

    fun ensureReadmeLoaded() {
        val s = _state.value
        if (s.readme != null || s.readmeLoading || s.readmeReloading || s.readmeNotFound || s.readmeError != null) return
        loadReadme(reloading = false, forceRefresh = false)
    }

    fun retryReadme() {
        detachReadmeFromPull()
        loadReadme(reloading = false, forceRefresh = true)
    }

    fun openReadmeFile(path: String, ref: String? = null) {
        val normalized = path.trim('/')
        if (normalized.isEmpty()) return
        val current = _state.value
        if (current.readme != null &&
            current.readme.path.equals(normalized, ignoreCase = true) &&
            (ref == null || ref == current.readme.branch)
        ) {
            return
        }
        val prev = ReadmeNavTarget(path = current.readmeTargetPath, ref = current.readmeTargetRef)
        readmeGen++
        detachReadmeFromPull()
        _state.update {
            it.copy(
                tab = DetailTab.README,
                readme = null,
                readmeLoading = true,
                readmeReloading = false,
                readmeNotFound = false,
                readmeError = null,
                readmeStale = false,
                readmeStack = it.readmeStack + prev,
                readmeTargetPath = normalized,
                readmeTargetRef = ref,
            )
        }
        fetchReadmeDocument(path = normalized, refOverride = ref, forceRefresh = false, gen = readmeGen, isPullReload = false)
    }

    fun navigateReadmeBack() {
        val current = _state.value
        if (current.readmeStack.isEmpty()) {
            if (current.readmeTargetPath != null) resetToDefaultReadme()
            return
        }
        val prev = current.readmeStack.last()
        readmeGen++
        detachReadmeFromPull()
        _state.update {
            it.copy(
                readme = null,
                readmeLoading = true,
                readmeReloading = false,
                readmeNotFound = false,
                readmeError = null,
                readmeStale = false,
                readmeStack = it.readmeStack.dropLast(1),
                readmeTargetPath = prev.path,
                readmeTargetRef = prev.ref,
            )
        }
        fetchReadmeDocument(path = prev.path, refOverride = prev.ref, forceRefresh = false, gen = readmeGen, isPullReload = false)
    }

    fun resetToDefaultReadme() {
        readmeGen++
        detachReadmeFromPull()
        _state.update {
            it.copy(
                readme = null,
                readmeLoading = true,
                readmeReloading = false,
                readmeNotFound = false,
                readmeError = null,
                readmeStale = false,
                readmeStack = emptyList(),
                readmeTargetPath = null,
                readmeTargetRef = null,
            )
        }
        fetchReadmeDocument(path = null, refOverride = null, forceRefresh = false, gen = readmeGen, isPullReload = false)
    }

    /** 根据 README 里的 APK 下载直链定位对应的 ReleaseRecord 与 ApkAsset，供走 CandyTick 下载管道 */
    suspend fun resolveReleaseAssetForDownload(tag: String?, fileName: String): Pair<ReleaseRecord, ApkAsset>? {
        fun findIn(list: List<ReleaseRecord>): Pair<ReleaseRecord, ApkAsset>? {
            val candidates = if (tag != null) list.filter { it.tagName == tag } else list
            for (rel in candidates) {
                val asset = rel.apkAssets.firstOrNull { it.name.equals(fileName, ignoreCase = true) }
                if (asset != null) return rel to asset
            }
            return null
        }
        findIn(_state.value.releases)?.let { return it }
        if (tag == null) return null
        val cur = _state.value
        return try {
            val rel = if (cur.isTracked) {
                val id = cur.repo?.id ?: return null
                repository.releaseByTag(id, tag)
            } else {
                val owner = cur.displayOwner ?: return null
                val repo = cur.displayRepo ?: return null
                repository.previewReleaseByTag(owner, repo, tag, cur.displayProvider)
            } ?: return null
            val asset = rel.apkAssets.firstOrNull { it.name.equals(fileName, ignoreCase = true) } ?: return null
            rel to asset
        } catch (_: Exception) {
            null
        }
    }

    private fun loadReadme(reloading: Boolean, forceRefresh: Boolean) {
        val current = pendingPull ?: _state.value
        readmeGen++
        val gen = readmeGen
        val path = current.readmeTargetPath
        val refOverride = current.readmeTargetRef
        if (reloading) {
            pullReadmeGen = gen
            updateHistory { it.copy(readmeReloading = true, readmeLoading = it.readme == null) }
        } else {
            _state.update {
                it.copy(
                    readmeLoading = true,
                    readmeNotFound = false,
                    readmeError = null,
                )
            }
        }
        fetchReadmeDocument(path = path, refOverride = refOverride, forceRefresh = forceRefresh, gen = gen, isPullReload = reloading)
    }

    private fun fetchReadmeDocument(
        path: String?,
        refOverride: String?,
        forceRefresh: Boolean,
        gen: Int,
        isPullReload: Boolean,
    ) {
        viewModelScope.launch {
            // 若内存无快取，先尝试极速读取磁盘缓存，避免无谓骨架闪烁
            val current = _state.value
            val trackedId = current.repo?.id
            val cacheId = trackedId ?: current.displayRepoId?.takeIf { it > 0L }
            val effectiveBranch = refOverride ?: current.displayBranch
            if (current.readme == null && !forceRefresh && cacheId != null) {
                val disk = repository.readCachedReadme(cacheId, effectiveBranch, path)
                if (disk != null && gen == readmeGen) {
                    _state.update {
                        if (it.readme == null) it.copy(readme = disk, readmeNotFound = false, readmeError = null)
                        else it
                    }
                }
            }
            val result = if (trackedId != null) {
                repository.loadReadme(
                    repoId = trackedId,
                    path = path,
                    refOverride = refOverride,
                    forceRefresh = forceRefresh,
                )
            } else {
                val owner = current.displayOwner
                val repo = current.displayRepo
                if (owner == null || repo == null) {
                    ReadmeLoadResult.NotFound
                } else {
                    repository.previewReadme(
                        owner = owner,
                        repo = repo,
                        providerName = current.displayProvider,
                        branch = effectiveBranch,
                        path = path,
                        cacheRepoId = cacheId,
                        forceRefresh = forceRefresh,
                    )
                }
            }
            if (gen != readmeGen) return@launch
            val apply: (UiState) -> UiState = { s ->
                when (result) {
                    is ReadmeLoadResult.Loaded -> s.copy(
                        readme = result.document,
                        readmeLoading = false,
                        readmeReloading = false,
                        readmeNotFound = false,
                        readmeError = null,
                        readmeStale = result.isStale,
                    )
                    ReadmeLoadResult.NotFound -> s.copy(
                        readme = null,
                        readmeLoading = false,
                        readmeReloading = false,
                        readmeNotFound = true,
                        readmeError = null,
                        readmeStale = false,
                    )
                    is ReadmeLoadResult.Failed -> s.copy(
                        readmeLoading = false,
                        readmeReloading = false,
                        readmeNotFound = false,
                        readmeError = if (s.readme == null) result.error else null,
                        readmeStale = s.readme != null,
                    )
                }.withManualRefresh()
            }
            if (isPullReload) updateHistory(apply) else _state.update(apply)
        }
    }

    fun protectReadingRows(tab: DetailTab, ids: Set<String>, headerInView: Boolean = false) {
        if (tab == DetailTab.README) return
        val current = _state.value
        val cursor = if (tab == DetailTab.COMMITS) commitCursor else releaseCursor
        val reloading = if (tab == DetailTab.COMMITS) current.commitsReloading else current.releasesReloading
        cursor.readingIds = if (reloading && !current.manualRefresh) ids else emptySet()
        cursor.headerInView = headerInView
    }

    /** A notification or a package selection can target a release outside the loaded history. */
    suspend fun findRelease(tag: String): SourceError? {
        return try {
            val cur = _state.value
            val release = if (cur.isTracked) {
                val id = cur.repo?.id ?: return SourceError.NotFound
                repository.releaseByTag(id, tag)
            } else {
                val owner = cur.displayOwner ?: return SourceError.NotFound
                val repo = cur.displayRepo ?: return SourceError.NotFound
                repository.previewReleaseByTag(owner, repo, tag, cur.displayProvider)
            }
            if (release?.tagName != tag) return SourceError.NotFound
            _state.update { it.copy(requestedRelease = release) }
            null
        } catch (e: io.candy.tick.data.SourceException) {
            e.error
        }
    }

    fun markVisibleActivity(
        releaseTags: Set<String> = emptySet(),
        commitShas: Set<String> = emptySet(),
        clearOlderOnHead: Boolean = false,
    ) {
        if (releaseTags.isEmpty() && commitShas.isEmpty()) return
        val history = _state.value
        val repo = history.repo ?: return // 预览态不记录活动已读
        val id = repo.id
        val linked = repo.linkedPackage != null
        val releaseHead = history.releases.take(RELEASES_PER_PAGE)
            .firstOrNull { if (linked) it.apkAssets.isNotEmpty() else it.tagName.isNotEmpty() }
            ?.tagName?.takeIf { it in releaseTags }
        val commitHead = history.commits.firstOrNull()?.sha?.takeIf { it in commitShas }
        val activity = history.snapshot?.activity
        // 正常浏览看到当前列表顶部时，一并确认同批旧未读（对齐首页卡片口径）：
        // 1) 已加载列表内的旧未读可直接确认；
        // 2) 当顶部条目与快照最新游标一致时（由 Repository 在写锁内校验），连同不在当前已加载页中的
        //    深页/强推覆盖/孤立未读一并清零，避免详情页永久滞留未读圆点；旧缓存未刷完时仍保护新到达更新。
        val trackedReleaseTag = history.snapshot?.trackedReleaseTag(linked)
        val onReleaseHead = clearOlderOnHead && activity != null && activity.unreadReleaseTags.isNotEmpty() &&
            (releaseHead != null ||
                history.releases.firstOrNull()?.tagName in releaseTags ||
                (trackedReleaseTag != null && trackedReleaseTag in releaseTags))
        val ackReleaseTags = if (onReleaseHead) {
            val loaded = history.releases.mapTo(HashSet(history.releases.size)) { it.tagName }
            val older = activity.unreadReleaseTags.filterTo(LinkedHashSet()) { it in loaded && it !in releaseTags }
            if (older.isEmpty()) releaseTags else older + releaseTags
        } else releaseTags
        val displayedUnreadReleases = if (onReleaseHead) activity.unreadReleaseTags else emptySet()
        val onCommitHead = clearOlderOnHead && activity != null && activity.unreadCommitShas.isNotEmpty() &&
            commitHead != null
        val ackCommitShas = if (onCommitHead) {
            val loaded = history.commits.mapTo(HashSet(history.commits.size)) { it.sha }
            val older = activity.unreadCommitShas.filterTo(LinkedHashSet()) { it in loaded && it !in commitShas }
            if (older.isEmpty()) commitShas else older + commitShas
        } else commitShas
        val displayedUnreadCommits = if (onCommitHead) activity.unreadCommitShas else emptySet()
        viewModelScope.launch {
            repository.markActivityRead(
                id = id,
                releaseTags = ackReleaseTags,
                commitShas = ackCommitShas,
                visibleReleaseHead = releaseHead,
                visibleCommitHead = commitHead,
                displayedUnreadReleases = displayedUnreadReleases,
                displayedUnreadCommits = displayedUnreadCommits,
                expectedAddedAt = repo.addedAt,
                expectedBranch = repo.branch,
            )
        }
    }

    fun loadBranches() {
        if (_state.value.branches == null) loadNextBranchPage()
    }

    fun loadNextBranchPage() {
        val current = _state.value
        val page = current.nextBranchPage ?: return
        if (current.branchesLoading) return
        _state.update { it.copy(branchesLoading = true, branchesFailed = false) }
        viewModelScope.launch {
            val trackedId = current.repo?.id
            val result = if (trackedId != null) {
                repository.branchPage(trackedId, page)
            } else {
                val owner = current.displayOwner
                val repo = current.displayRepo
                if (owner != null && repo != null) repository.previewBranchPage(owner, repo, page, current.displayProvider) else null
            }
            if (result == null) {
                _state.update { it.copy(branchesLoading = false, branchesFailed = true) }
                return@launch
            }
            _state.update { state ->
                val branches = (state.branches.orEmpty() + result.names.map { BranchInfo(it, null) })
                    .distinctBy { it.name }.sortedBy { it.name != state.snapshot?.defaultBranch }
                state.copy(
                    branches = branches, branchesLoading = false,
                    nextBranchPage = if (result.hasNext) page + 1 else null,
                )
            }
        }
    }

    /** Runs in the picker's scope; dismissing it also cancels the remaining HTTP calls. */
    suspend fun loadVisibleBranchDates(visible: List<String>) {
        val wanted = visible.filterNot { it in completedBranchDates }
        if (wanted.isEmpty()) return
        val current = _state.value
        val startRequest: (String) -> Boolean = {
            val anonymous = !(appContext as CandyTickApp).container.githubApi.hasToken
            if (anonymous && anonymousDateRequests >= 20) false else {
                if (anonymous) anonymousDateRequests++
                true
            }
        }
        val onDate: (String, Instant?) -> Unit = { name, date ->
            completedBranchDates.add(name)
            if (date != null) _state.update { state ->
                state.copy(branches = state.branches?.map { row ->
                    if (row.name == name) row.copy(tipDate = date) else row
                })
            }
        }
        val trackedId = current.repo?.id
        if (trackedId != null) {
            repository.branchDates(trackedId, wanted, startRequest = startRequest, onDate = onDate)
        } else {
            val owner = current.displayOwner ?: return
            val repo = current.displayRepo ?: return
            repository.previewBranchDates(owner, repo, wanted, current.displayProvider, startRequest = startRequest, onDate = onDate)
        }
    }

    /** 切换浏览分支：已订阅落库 / 预览态仅存内存 + 重置提交列表与 README 栈（发布列表仍按仓库级，不动） */
    fun setBranch(branch: String?) {
        val cur = _state.value
        if (cur.displayExplicitBranch == branch) return
        viewModelScope.launch {
            val trackedId = cur.repo?.id
            if (trackedId != null) {
                repository.setBranch(trackedId, branch)
            }
            commitCursor.reset()
            commitsGen++
            readmeGen++
            detachReadmeFromPull()
            val reloadCommits = trackedId != null || _state.value.tab == DetailTab.COMMITS
            pendingPull = pendingPull?.forNewBranch(reloadCommits)?.let {
                if (trackedId == null) it.copy(previewBranch = branch) else it
            }?.withManualRefresh()
            _state.update {
                val reset = it.forNewBranch(reloadCommits)
                (if (trackedId == null) reset.copy(previewBranch = branch) else reset).withManualRefresh()
            }
            if (reloadCommits) {
                loadCommits()
            }
            if (_state.value.tab == DetailTab.README) {
                loadReadme(reloading = false, forceRefresh = false)
            }
        }
    }

    /** The header and active pages are independent. Start each once for this visit,
     * keeping previous results visible until their replacements arrive. */
    fun refresh(silent: Boolean = false, fromBanner: Boolean = false) {
        val cur = _state.value
        if (!cur.isTracked && cur.previewInfo == null) {
            loadInitialPreview()
            return
        }
        if (!silent && cur.requestedRelease != null) _state.update { it.copy(requestedRelease = null) }
        if ((pendingPull ?: _state.value).syncing) {
            // A user pull or banner retry can take over the requests already started on entry.
            if (!silent && pendingPull == null) updateHistory {
                val commits = commitCursor.takeHeldPage()
                val releases = releaseCursor.takeHeldPage()
                if (commits != null) commitsGen++
                if (releases != null) releasesGen++
                it.copy(
                    commits = commits?.rows ?: it.commits, commitsEnd = commits?.end ?: it.commitsEnd,
                    commitsFailed = commits == null && it.commitsFailed, commitsError = if (commits == null) it.commitsError else null, commitsLoading = commits == null && it.commitsLoading,
                    commitsPagingPaused = commits == null && it.commitsPagingPaused,
                    releases = releases?.rows ?: it.releases, releasesEnd = releases?.end ?: it.releasesEnd,
                    releasesFailed = releases == null && it.releasesFailed, releasesError = if (releases == null) it.releasesError else null, releasesLoading = releases == null && it.releasesLoading,
                    releasesPagingPaused = releases == null && it.releasesPagingPaused,
                ).withManualRefresh(requested = !fromBanner, fromBanner = fromBanner)
            }
            return
        }
        val isTrackedNow = cur.isTracked
        val shouldReloadReadme = cur.tab == DetailTab.README || cur.readme != null
        val shouldReloadCommits = isTrackedNow || cur.tab == DetailTab.COMMITS || cur.commits.isNotEmpty()
        val shouldReloadReleases = isTrackedNow || cur.tab == DetailTab.RELEASES || cur.releases.isNotEmpty()
        if (shouldReloadCommits) {
            commitCursor.startReload()
            commitsGen++
        }
        if (shouldReloadReleases) {
            releaseCursor.startReload()
            releasesGen++
        }
        updateHistory {
            it.copy(
                manualRefresh = !silent && !fromBanner,
                bannerRetrying = !silent && fromBanner,
                snapshotLoading = true,
                banner = if (fromBanner) it.banner else null,
                readmeReloading = shouldReloadReadme,
                commitsLoading = false, commitsReloading = shouldReloadCommits, commitsPagingPaused = false,
                releasesLoading = false, releasesReloading = shouldReloadReleases, releasesPagingPaused = false,
            )
        }
        if (shouldReloadReadme) {
            loadReadme(reloading = true, forceRefresh = !silent)
        }
        if (shouldReloadCommits) loadCommits()
        if (shouldReloadReleases) loadReleases()
        viewModelScope.launch {
            val trackedId = _state.value.repo?.id
            if (trackedId != null) {
                val checkedBranch = repository.state.value.repos.firstOrNull { it.id == trackedId }?.branch
                val error = try {
                    repository.refreshRepo(trackedId)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    SourceError.NetworkUnreachable
                }
                val currentBranch = repository.state.value.repos.firstOrNull { it.id == trackedId }?.branch
                updateHistory {
                    val banner = when {
                        error == SourceError.BranchUnavailable && checkedBranch != currentBranch -> it.banner
                        error == null && it.banner == SourceError.BranchUnavailable -> it.banner
                        else -> error
                    }
                    it.copy(
                        snapshotLoading = false,
                        banner = banner,
                        sourceGone = error?.isInaccessible == true,
                    ).withManualRefresh()
                }
            } else {
                val owner = cur.displayOwner
                val repo = cur.displayRepo
                var fetchedInfo: RepoInfo? = null
                val error = if (owner == null || repo == null) {
                    SourceError.NotFound
                } else {
                    try {
                        when (val res = repository.addPreview(owner, repo, cur.displayProvider)) {
                            is RepoInfoResult.Fetched -> {
                                fetchedInfo = res.info
                                repository.putPreviewSeed(res.info, cur.displayProvider)
                                resolvedRepoId.value = res.info.githubId
                                null
                            }
                            RepoInfoResult.NotModified -> null
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: SourceException) {
                        e.error
                    } catch (_: Exception) {
                        SourceError.NetworkUnreachable
                    }
                }
                updateHistory {
                    val nextSnapshot = fetchedInfo?.toSnapshot()?.copy(
                        latestRelease = it.snapshot?.latestRelease,
                    ) ?: it.snapshot
                    it.copy(
                        previewInfo = fetchedInfo ?: it.previewInfo,
                        snapshot = nextSnapshot,
                        snapshotLoading = false,
                        banner = error,
                        sourceGone = error?.isInaccessible == true,
                    ).withManualRefresh()
                }
            }
        }
    }

    fun loadCommits() {
        val current = pendingPull ?: _state.value
        if (current.commitsLoading) return
        if (!current.commitsReloading && (current.commitsEnd || current.manualRefresh || commitCursor.pagingPaused)) return
        val page = if (current.commitsReloading) 1 else commitCursor.nextPage
        val gen = commitsGen
        updateHistory { it.copy(commitsLoading = true) }
        viewModelScope.launch {
            val trackedId = current.repo?.id
            val store = repository.state.value
            val tracked = trackedId?.let { rid -> store.repos.firstOrNull { it.id == rid } }
            val branch = current.displayBranch
            val explicitBranch = current.displayExplicitBranch
            val cache = if (page == 1 && tracked != null) DetailHistoryCache.pages(tracked) else null
            val request = cache?.let { ++it.commitRequest }
            var unavailable = false
            var failureError: SourceError? = null
            val data = try {
                if (tracked != null) {
                    repository.commits(tracked.id, page)
                } else {
                    val owner = current.displayOwner
                    val repo = current.displayRepo
                    if (owner != null && repo != null) {
                        repository.previewCommits(owner, repo, page, explicitBranch, current.displayProvider)
                    } else null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: io.candy.tick.data.SourceException) {
                unavailable = explicitBranch != null && e.error == SourceError.BranchUnavailable
                failureError = e.error
                null
            } catch (_: Exception) {
                failureError = SourceError.NetworkUnreachable
                null
            }
            if (gen != commitsGen) return@launch
            if (cache != null && cache.commitRequest == request && data != null) {
                cache.branch = branch
                cache.commits = data.take(COMMITS_PER_PAGE)
            }
            updateHistory {
                val result = commitCursor.accept(it.commits, it.commitsEnd, page, data, it.commitsReloading && !it.manualRefresh)
                it.copy(
                    commits = result.rows,
                    commitsLoading = false, commitsReloading = false,
                    commitsPagingPaused = commitCursor.pagingPaused && !result.end,
                    commitsFailed = data == null, commitsError = if (data == null) failureError else null, commitsEnd = result.end,
                    // 任一页加载成功即证明配额可用：滞留的限流横幅随之收起（不再等下一轮仓库刷新）
                    banner = when {
                        unavailable -> SourceError.BranchUnavailable
                        data != null && (it.banner is SourceError.RateLimited || it.banner == SourceError.BranchUnavailable) -> null
                        else -> it.banner
                    },
                ).withManualRefresh()
            }
        }
    }

    fun loadReleases() {
        val current = pendingPull ?: _state.value
        if (current.releasesLoading) return
        if (!current.releasesReloading && (current.releasesEnd || current.manualRefresh || releaseCursor.pagingPaused)) return
        val page = if (current.releasesReloading) 1 else releaseCursor.nextPage
        val gen = releasesGen
        updateHistory { it.copy(releasesLoading = true) }
        viewModelScope.launch {
            val trackedId = current.repo?.id
            val tracked = trackedId?.let { rid -> repository.state.value.repos.firstOrNull { it.id == rid } }
            val cache = if (page == 1 && tracked != null) DetailHistoryCache.pages(tracked) else null
            val request = cache?.let { ++it.releaseRequest }
            var releaseFailureError: SourceError? = null
            val data = try {
                if (tracked != null) {
                    repository.releases(tracked.id, page)
                } else {
                    val owner = current.displayOwner
                    val repo = current.displayRepo
                    if (owner != null && repo != null) {
                        repository.previewReleases(owner, repo, page, current.displayProvider)
                    } else null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: io.candy.tick.data.SourceException) {
                releaseFailureError = e.error
                null
            } catch (_: Exception) {
                releaseFailureError = SourceError.NetworkUnreachable
                null
            }
            if (gen != releasesGen) return@launch
            if (cache != null && cache.releaseRequest == request && data != null) {
                cache.releases = data.take(RELEASES_PER_PAGE)
            }
            updateHistory {
                val result = releaseCursor.accept(it.releases, it.releasesEnd, page, data, it.releasesReloading && !it.manualRefresh)
                val nextSnapshot = if (it.isPreview && page == 1 && !data.isNullOrEmpty() && it.snapshot != null) {
                    val latest = data.firstOrNull { r -> r.tagName.isNotEmpty() }
                    if (latest != null) {
                        it.snapshot.copy(latestRelease = latest.toPublication())
                    } else it.snapshot
                } else it.snapshot
                it.copy(
                    snapshot = nextSnapshot,
                    releases = result.rows,
                    releasesLoading = false, releasesReloading = false,
                    releasesPagingPaused = releaseCursor.pagingPaused && !result.end,
                    releasesFailed = data == null, releasesError = if (data == null) releaseFailureError else null, releasesEnd = result.end,
                    // 同 loadCommits：加载成功即证明配额可用，限流横幅收起
                    banner = if (data != null && it.banner is SourceError.RateLimited) null else it.banner,
                ).withManualRefresh()
            }
        }
    }

    /** 预览态一键添加订阅：落库后由 repository.state 自动原地升级为 Tracked 模式 */
    fun addToSubscriptions() {
        val current = _state.value
        if (current.isTracked || current.addingSubscription) return
        val info = current.previewInfo ?: return
        _state.update { it.copy(addingSubscription = true) }
        viewModelScope.launch {
            val result = repository.addRepo(info, branch = current.previewBranch)
            resolvedRepoId.value = info.githubId
            _state.update { it.copy(addingSubscription = false) }
            if (result is RepoRepository.AddResult.Added) {
                _events.send(Event.SubscriptionAdded)
            }
        }
    }

    fun selectAsset(releaseKey: String, asset: ApkAsset) {
        _state.update { it.copy(selectedAssets = it.selectedAssets + (releaseKey to asset)) }
    }

    /** 下载 APK → App 级宿主（支持已订阅与未订阅预览直下；离开详情页不中断） */
    fun downloadAsset(release: ReleaseRecord, asset: ApkAsset, fromHeader: Boolean = false) {
        val id = currentRepoId() ?: return
        if (_state.value.isTracked) {
            markVisibleActivity(releaseTags = setOf(release.tagName))
        }
        downloadHost.download(
            repoId = id,
            release = release,
            asset = asset,
            fromHeader = fromHeader,
        )
    }

    /** 取消下载：停任务 + 清半成品，状态归位让动作区回到「下载」相 */
    fun cancelDownload() {
        val id = currentRepoId() ?: return
        downloadHost.cancel(id)
    }

    fun retryDownload(release: ReleaseRecord, asset: ApkAsset) = downloadAsset(release, asset)

    /** 从安装器返回（ON_RESUME）：本机版本可能已变，递增 epoch 触发全部版本对比重算 */
    fun onAppResume() {
        _state.update { it.copy(installEpoch = it.installEpoch + 1) }
    }

    /**
     * 头部「下载更新」入口：只精确匹配最新 tag 的 release（盲下列表第一条可能拿到
     * 比已装更旧的版本）；列表未加载到或无 APK 资产时切到版本页签让用户直视。
     */
    fun downloadUpdate() {
        val s = _state.value
        if (!s.isTracked) return
        val tag = s.snapshot?.currentReleaseTag ?: return
        val release = s.releases.find { it.tagName == tag } ?: s.requestedRelease?.takeIf { it.tagName == tag } ?: run {
            choosePackage(tag)
            return
        }
        val picked = io.candy.tick.util.ApkPicker.pickWithPreference(
            release.apkAssets,
            android.os.Build.SUPPORTED_ABIS.toList(),
            preferredPattern = s.repo?.preferredAssetPattern,
        )
        val asset = release.apkAssets.find { it.name == s.selectedAssets[release.tagName]?.name } ?: picked.asset ?: run {
            choosePackage(tag)
            return
        }
        val failed = s.download as? RepoDownloadState.Failed
        val wrongAsset = failed?.releaseKey == tag && failed.assetName == asset.name &&
            failed.local == RepoDownloadState.LocalFailure.TARGET_MISMATCH
        if (io.candy.tick.util.ApkPicker.packageExtension(asset.name) != "apk" || wrongAsset) {
            choosePackage(tag)
            return
        }
        // fromHeader 必传：头部入口的进度只在头部显示（此前漏传 → 点下载无进度条，
        // 下载完自动拉起安装，用户看到的是「没进度直接安装」）
        downloadAsset(release, asset, fromHeader = true)
    }

    private fun choosePackage(tag: String) {
        setTab(DetailTab.RELEASES)
        viewModelScope.launch { _events.send(Event.ChoosePackage(tag)) }
    }

    fun setIncludePrerelease(include: Boolean) {
        val id = _state.value.repo?.id ?: return
        viewModelScope.launch {
            repository.setIncludePrerelease(id, include)
            repository.syncLatestReleaseTag(id, forNotification = false)
        }
    }

    /** 下载保留复用：已下载过的文件直接安装（兼容已订阅与未订阅预览临时包） */
    fun installDownloaded(record: DownloadedApk, fromHeader: Boolean = false) {
        val id = currentRepoId() ?: return
        val isTrackedRecord = repository.state.value.repos.find { it.id == id }?.downloadedApk == record
        val isPreviewRecord = !fromHeader && downloadHost.previewDownloads.value[id] == record
        if (!isTrackedRecord && !isPreviewRecord) return
        val file = if (isTrackedRecord) {
            File(apkDirFor(id), record.fileName)
        } else {
            File(File(appContext.cacheDir, io.candy.tick.data.CacheManager.PREVIEW_APKS_DIR), "$id/${record.fileName}")
        }
        if (!file.isFile) {
            viewModelScope.launch {
                downloadHost.deleteRecord(id, record)
                _events.send(Event.DownloadMissing)
            }
            return
        }
        viewModelScope.launch {
            if (!downloadHost.installRetained(id, record, fromHeader) && fromHeader) {
                choosePackage(record.version)
            }
        }
    }

    /** Only remove the file the user saw, even if a newer transfer finishes during the tap. */
    fun deleteDownloaded(record: DownloadedApk) {
        val id = currentRepoId() ?: return
        viewModelScope.launch {
            downloadHost.deleteRecord(id, record)
        }
    }

    /** 关联 / 解除；newLabel 供手选与建议路径传入（自定义备注由 autoNote 标记保护） */
    fun setLinkedApp(packageName: String?, newLabel: String? = null) {
        val repo = _state.value.repo ?: return
        val id = repo.id
        viewModelScope.launch {
            if (packageName == null) {
                val previous = repo.linkedPackage ?: return@launch
                // Prepare the next row while its current linked app is still visible.
                resolveSuggestion(id, repo.owner, repo.repo)
                repository.setLinkedPackage(id, null, expectedPackage = previous)
            } else {
                repository.setLinkedPackage(id, packageName, newLabel)
            }
        }
    }

    /** 详情页删除入口（确认对话框后调用；下载的 APK 文件保留） */
    fun removeRepo(onRemoved: () -> Unit) {
        val current = _state.value
        val tracked = current.repo ?: return
        val id = tracked.id
        val downgradeToPreview = target is DetailTarget.Preview && current.previewInfo != null
        val displayName = tracked.noteName?.takeIf(String::isNotBlank) ?: tracked.repo
        // 退订清场：撤掉在跑的下载任务（否则孤儿 job 会继续下完并给已退订仓库自动装包）
        downloadHost.clear(id)
        viewModelScope.launch {
            repository.removeRepo(id)
            if (downgradeToPreview) {
                _events.send(Event.SubscriptionRemoved(displayName))
            } else {
                onRemoved()
            }
        }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null, bannerRetrying = false) }
}

private data class HistoryPage<T>(val rows: List<T>, val end: Boolean)

private class HistoryCursor<T>(private val pageSize: Int, private val key: (T) -> String) {
    var readingIds: Set<String> = emptySet()
    var headerInView = false
    var nextPage = 1
        private set
    var pagingPaused = false
        private set
    private var heldFirstPage: List<T>? = null
    private var needsTailAnchor = false

    fun startReload() {
        readingIds = emptySet()
        headerInView = false
        heldFirstPage = null
        needsTailAnchor = false
        pagingPaused = false
    }

    fun reset() {
        startReload()
        nextPage = 1
    }

    fun takeHeldPage(): HistoryPage<T>? {
        val received = heldFirstPage ?: return null
        startReload()
        return accept(emptyList(), false, 1, received, false)
    }

    fun accept(
        previous: List<T>, previousEnd: Boolean, page: Int, received: List<T>?, silentReload: Boolean,
    ): HistoryPage<T> {
        if (received == null) {
            if (page > 1 || previous.isEmpty()) {
                nextPage = page
                return HistoryPage(previous, false)
            }
            return HistoryPage(previous, previousEnd)
        }
        if (needsTailAnchor && page > 1) {
            // Page numbers can shift under a reader. Only append after the actual last row.
            val tail = previous.lastOrNull()?.let(key)
            val index = received.indexOfFirst { key(it) == tail }
            if (index < 0) {
                pagingPaused = true
                return HistoryPage(previous, previousEnd)
            }
            needsTailAnchor = false
            nextPage = page + 1
            return HistoryPage((previous + received.drop(index + 1)).distinctBy(key), received.size < pageSize)
        }

        val rows = mergePage(previous, page, received, key)
        // A header-anchored list can push a visible row off-screen even when its key survives.
        val displacesReader = silentReload && readingIds.any { id ->
            val before = previous.indexOfFirst { key(it) == id }
            val after = rows.indexOfFirst { key(it) == id }
            before >= 0 && (after < 0 || previous[before] != rows[after] || headerInView && before != after)
        }
        if (displacesReader) {
            heldFirstPage = received
            // If the refreshed list has the same tail, it also tells us exactly where to resume.
            needsTailAnchor = rows.lastOrNull()?.let(key) != previous.lastOrNull()?.let(key)
            pagingPaused = received.size < pageSize
            nextPage = if (needsTailAnchor) maxOf(2, nextPage) else 2
            return HistoryPage(previous, previousEnd)
        }
        nextPage = page + 1
        return HistoryPage(rows, received.size < pageSize)
    }
}

/**
 * Pages fields are main-thread only; [clear] only calls [LruCache.evictAll] and is safe from any thread.
 * Null means never loaded; an empty list is a successful empty page.
 */
private object DetailHistoryCache {
    private data class Key(val id: Long, val addedAt: Instant, val provider: String, val owner: String, val repo: String)

    class Pages {
        var branch: String? = null
        var commits: List<CommitRecord>? = null
        var releases: List<ReleaseRecord>? = null
        // Another detail entry (e.g. opened from a notification) can start a newer first-page request.
        var commitRequest = 0L
        var releaseRequest = 0L
    }

    private val recent = LruCache<Key, Pages>(6)

    fun pages(repo: TrackedRepo): Pages {
        val key = Key(repo.id, repo.addedAt, repo.provider, repo.owner, repo.repo)
        return recent.get(key) ?: Pages().also { recent.put(key, it) }
    }

    fun clear() {
        recent.evictAll()
    }
}

internal fun clearDetailHistoryCache() {
    DetailHistoryCache.clear()
}

/** A new first page replaces the snapshot (including an empty page). Later pages can overlap
 * when new commits/releases are published between requests. */
internal fun <T, K> mergePage(previous: List<T>, page: Int, received: List<T>?, key: (T) -> K): List<T> {
    if (received == null) return previous
    return (if (page == 1) received else previous + received).distinctBy(key)
}
