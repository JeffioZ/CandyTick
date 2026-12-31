package io.candy.tick.ui.list

import io.candy.tick.data.RepoDownloadHost
import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.candy.tick.CandyTickApp
import io.candy.tick.data.RepoRepository
import io.candy.tick.data.model.RepoReleaseCheck
import io.candy.tick.data.SourceError
import io.candy.tick.data.model.SyncStatus
import io.candy.tick.data.sortedByPublishedAtDesc
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.data.model.RepoSnapshot
import io.candy.tick.data.model.RepoStatus
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.TrackedRepo
import io.candy.tick.data.model.statusAt
import io.candy.tick.util.VersionCompare
import io.candy.tick.util.installedVersionName
import java.time.Instant
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * 同一轮同步可以跨页面继续工作：离开时递增 [visitEpoch] 清掉顶栏残帧，
 * 离开时已结束的同步记入 [dismissedDoneRun] 防止返回重播；
 * 返回时若同一轮仍在 [SyncStatus.Running] 且未被下拉接管，顶栏继续展示四点动画。
 */
internal class HomeTitleSync {
    var visitEpoch by mutableIntStateOf(0)
        private set
    var dismissedDoneRun by mutableStateOf<SyncStatus.Running?>(null)
        private set
    var pullOwnedRun by mutableStateOf<SyncStatus.Running?>(null)

    fun leave(status: SyncStatus) {
        when (status) {
            is SyncStatus.Running -> visitEpoch++
            is SyncStatus.Done -> {
                dismissedDoneRun = status.run
                visitEpoch++
            }
            SyncStatus.Idle -> Unit
        }
    }

    fun shouldAnimate(status: SyncStatus): Boolean =
        status is SyncStatus.Running && status !== pullOwnedRun

    fun shouldShowDone(done: SyncStatus.Done): Boolean =
        done.run !== pullOwnedRun && !isDoneDismissed(done)

    fun isDoneDismissed(done: SyncStatus.Done): Boolean =
        done.run === dismissedDoneRun
}

/** 同步中不提前为新发现的未读解锁「一键已读」；本轮开始前已解锁则保持稳定不闪灭。 */
internal fun nextMarkAllReadReady(
    previous: Boolean,
    hasAnyUnread: Boolean,
    syncInProgress: Boolean,
): Boolean = when {
    !hasAnyUnread -> false
    !syncInProgress -> true
    else -> previous
}

/** 同步中不提前为新发现的未读/可更新解锁筛选胶囊；本轮开始前已解锁则保持稳定不闪灭。 */
internal fun nextFilterChipReady(
    previous: Boolean,
    hasMatches: Boolean,
    syncInProgress: Boolean,
): Boolean = when {
    !hasMatches -> false
    !syncInProgress -> true
    else -> previous
}

class ListViewModel(
    private val repository: RepoRepository,
    private val downloadHost: RepoDownloadHost,
    private val context: Application,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    // @Immutable（含 List 字段的值对象承诺只读）：RepoListItem/CardExtras 稳定后，
    // 下载进度 tick / 搜索输入 / 展开切换等任意 state 变化下，自身参数未变的卡片
    // 可被 Compose equals 跳过重组——列表主路径的重组收敛点
    @Immutable
    data class RepoListItem(
        val repo: TrackedRepo,
        val snapshot: RepoSnapshot?,
        val error: SourceError?,
        val installedVersion: String? = null,
    ) {
        private val linked get() = repo.linkedPackage != null
        private val releaseComparison = snapshot?.currentComparableVersion?.let { comparable ->
            snapshot.compareWithInstalled(comparable, installedVersion)
        }
        val updateAvailable get() = releaseComparison != null && releaseComparison > 0
        fun comparisonFor(tag: String, comparable: String = tag): Int? = when {
            tag == snapshot?.currentReleaseTag -> releaseComparison
            linked -> snapshot?.compareWithInstalled(comparable, installedVersion)
                ?: installedVersion?.let { VersionCompare.compareInstalled(comparable, it) }
            else -> null
        }
        val status: RepoStatus get() = snapshot?.statusAt() ?: RepoStatus.UNKNOWN
        private val commitDate = snapshot?.lastCommitDate
        private val trackedRelease = snapshot?.trackedRelease(linked)
        val releaseIsLatest = trackedRelease?.publishedAt?.let { commitDate == null || it >= commitDate } == true
        val activityAt: Instant? = if (releaseIsLatest) trackedRelease?.publishedAt else commitDate ?: snapshot?.pushedAt
    }

    enum class CardLoad { IDLE, INITIAL, USER_REFRESH, BACKGROUND }

    enum class HomeFilter { ALL, UPDATABLE, UNREAD }

    @Immutable
    data class CardExtras(
        val addedAt: Instant,
        val commitBranch: String?,
        val commits: List<CommitRecord>? = null,
        val latestRelease: ReleaseRecord? = null,
        val load: CardLoad = CardLoad.IDLE,
        val commitsFailed: Boolean = false,
        val releasesFailed: Boolean = false,
        val releaseCheckOrder: Long = 0L,
        val error: SourceError? = null,
    ) {
        val failed: Boolean get() = load == CardLoad.IDLE && (commitsFailed || releasesFailed)
    }

    @Immutable
    data class UiState(
        val items: List<RepoListItem> = emptyList(),
        val refreshing: Boolean = false,
        val bannerRetrying: Boolean = false,
        val sortOrder: SortOrder = SortOrder(),
        val query: String = "",
        val filter: HomeFilter = HomeFilter.ALL,
        val totalCount: Int = 0,
        val updatableCount: Int = 0,
        val unreadCount: Int = 0,
        val updatableChipReady: Boolean = false,
        val unreadChipReady: Boolean = false,
        val banner: SourceError? = null,
        val expanded: Set<Long> = emptySet(),
        val updatableIds: Set<Long> = emptySet(), // 有可比新版的仓库（折叠卡直显标识）
        val cards: Map<Long, CardExtras> = emptyMap(),
        val markAllReadReady: Boolean = false,
    )

    sealed interface Event {
        data class Removed(val repo: TrackedRepo, val snapshot: RepoSnapshot?) : Event
        data class MarkedAllRead(val count: Int) : Event
    }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    private val query = savedState.getStateFlow("query", "")
    private val homeFilterName = savedState.getStateFlow("home_filter", HomeFilter.ALL.name)
    private val refreshing = MutableStateFlow(false)
    internal val manualRefresh: StateFlow<Boolean> = refreshing
    private val bannerRetrying = MutableStateFlow(false)
    private val refreshingCards = MutableStateFlow<Set<Long>>(emptySet())
    internal val manualCardRefresh: StateFlow<Set<Long>> = refreshingCards
    private val banner = MutableStateFlow<SourceError?>(null)
    private val repoErrors = MutableStateFlow<Map<Long, SourceError>>(emptyMap())
    private val expanded = MutableStateFlow<Set<Long>>(emptySet())
    private val cards = MutableStateFlow<Map<Long, CardExtras>>(emptyMap())
    private val cardJobs = mutableMapOf<Long, Job>()

    // 展开时 stale 重拉的会话级节流：拉过一次不再因「有新版」重复拉（配额敏感）；
    // 新活动（changed）或新一轮刷新会重新解锁
    private val silentLoaded = MutableStateFlow<Set<Long>>(emptySet())

    // ON_RESUME 递增：安装完成后重算 updatableIds/版本行（本机版本读 PM 非响应式）
    private val resumeTick = MutableStateFlow(0)

    private val installedVersions = combine(
        repository.state.map { state -> state.repos.mapNotNull { it.linkedPackage }.toSet() }.distinctUntilChanged(),
        resumeTick,
    ) { packages, _ ->
        packages.associateWith { pkg -> installedVersionName(context, pkg) }
    }.flowOn(Dispatchers.IO)


    // If the remote head changes, refresh any cached preview the next time it is shown.
    private var lastSnapshots: Map<Long, RepoSnapshot> = emptyMap()
    private val previewRetryAttempted = mutableMapOf<Long, String>()

    /** 自动同步信号（打开即同步 / 定时）：首页细线 + 结果胶囊消费 */
    private val workerSync = (context.applicationContext as CandyTickApp).container.syncStatus
    private val homeSync = MutableStateFlow(workerSync.value)
    val syncStatus: StateFlow<SyncStatus> = homeSync
    internal val titleSync = HomeTitleSync()
    // Main-thread presentation state, retained for the same back-stack entry across STOP/START.
    internal var displayedHomeOrder: HomeListOrder? = null

    init {
        viewModelScope.launch {
            workerSync.collectLatest { status ->
                // The worker owns repository metadata. An expanded card may still be fetching the
                // messages for that SHA. Keep this page's indicator until those rows settle too.
                // 后台整轮同步全成功时收起旧的失败横幅（横幅只在手动刷新路径赋值）。
                // 必须在 awaitExpandedPreviews 之前：collectLatest 会被下一状态取消，挂起之后清理可能被跳过
                if (status is SyncStatus.Done) {
                    if (status.failed == 0) banner.value = null
                    status.refreshedReleases.forEach { (id, check) -> applyReleaseSuccess(id, check) }
                    awaitExpandedPreviews()
                }
                if (status is SyncStatus.Running && (refreshing.value || bannerRetrying.value)) titleSync.pullOwnedRun = status
                homeSync.value = status
            }
        }
        viewModelScope.launch {
            (context.applicationContext as CandyTickApp).container.installManager.packageInstalled.collect { pkg ->
                if (repository.state.value.repos.any { it.linkedPackage == pkg }) onAppResume()
            }
        }
        viewModelScope.launch {
            repository.state.collect { newState ->
                val repos = newState.repos.associateBy { it.id }
                val cached = cards.value
                val kept = cached.filter { (id, card) ->
                    val repo = repos[id]
                    repo != null && card.addedAt == repo.addedAt && card.commitBranch == (repo.branch ?: newState.snapshots[id]?.defaultBranch)
                }
                cards.value = kept
                expanded.value = expanded.value.intersect(repos.keys)
                silentLoaded.value = silentLoaded.value.intersect(kept.keys)
                // 从详情页退订不经 remove()：同 id 仓库之后重新订阅时不得继承旧的失败角标
                if (repoErrors.value.keys.any { it !in repos }) repoErrors.value = repoErrors.value.filterKeys { it in repos }
                for (id in expanded.value) {
                    if (id in cached && id !in kept) loadCard(id)
                }
                for ((id, snapshot) in newState.snapshots) {
                    val head = snapshot.lastCommitSha ?: continue
                    val card = cards.value[id] ?: continue
                    if (card.commits != null && card.commits.firstOrNull()?.sha.orEmpty() == head) {
                        previewRetryAttempted.remove(id)
                        continue
                    }
                    val headChanged = head != lastSnapshots[id]?.lastCommitSha
                    val stuckExpandedUnread = id in expanded.value &&
                        snapshot.activity.unreadCommitShas.isNotEmpty() &&
                        card.load == CardLoad.IDLE && !card.failed &&
                        previewRetryAttempted[id] != head
                    if (!headChanged && !stuckExpandedUnread) continue
                    silentLoaded.value -= id
                    if (id in expanded.value) {
                        previewRetryAttempted[id] = head
                        loadCard(id, background = true, knownHead = head)
                    }
                }
                lastSnapshots = newState.snapshots
            }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // 自动备注刷新：应用改名后标题跟随（自定义备注 autoNote=false 永不动）；
            // 旧数据无标记时，值恰等于当前应用名的收编为自动值
            repository.state.value.repos.forEach { tracked ->
                val pkg = tracked.linkedPackage ?: return@forEach
                val label = io.candy.tick.util.labelOf(context, pkg) ?: return@forEach
                when {
                    tracked.autoNote && label != tracked.noteName ->
                        repository.refreshAppLabel(tracked, label)
                    // 收编无标记旧数据：备注为空（旧版手动关联从不写备注）或值恰等于当前应用名
                    !tracked.autoNote && (tracked.noteName == null || tracked.noteName == label) ->
                        repository.refreshAppLabel(tracked, label)
                    // 其余 = 异机导入的旧自动值或标签不可得：不动
                }
            }
        }
        // 同基线不同 Git 哈希（如 26.12.4c51e23 vs 26.12.7e5b766）按需向 GitHub Compare 裁决并写入快照缓存
        viewModelScope.launch {
            combine(repository.state, installedVersions) { s, versions ->
                s.repos.mapNotNull { repo ->
                    val pkg = repo.linkedPackage ?: return@mapNotNull null
                    val rawLocal = versions[pkg] ?: return@mapNotNull null
                    val local = VersionCompare.installedName(rawLocal, repo)
                    val snap = s.snapshots[repo.id] ?: return@mapNotNull null
                    val remote = snap.currentComparableVersion ?: return@mapNotNull null
                    if (VersionCompare.comparableCommitHashes(remote, local) == null) return@mapNotNull null
                    val cached = snap.commitVersionOrder
                    if (cached != null && cached.remote == remote && cached.local == local) return@mapNotNull null
                    Triple(repo.id, remote, local)
                }
            }.distinctUntilChanged().collect { pending ->
                for ((id, remote, local) in pending) {
                    launch { repository.resolveCommitVersionOrder(id, remote, local) }
                }
            }
        }
    }

    private data class OrderRows(
        val live: Map<Long, RepoListItem>,
        val forSorting: Map<Long, RepoListItem>,
        val order: SortOrder,
        val markAllReadReady: Boolean,
        val updatableChipReady: Boolean,
        val unreadChipReady: Boolean,
    )

    private fun rows(
        repos: List<TrackedRepo>,
        snapshots: Map<Long, RepoSnapshot>,
        versions: Map<String, String?>,
    ): Map<Long, RepoListItem> = repos.associate { repo ->
        val snapshot = snapshots[repo.id]
        val installed = versions[repo.linkedPackage]?.let { VersionCompare.installedName(it, repo) }
        repo.id to RepoListItem(repo, snapshot, error = null, installedVersion = installed)
    }

    /** A network batch writes each repo separately. Display each result, but rank existing rows
     * against the last settled batch until both manual refresh and automatic sync have finished. */
    @Volatile private var settledRows: Map<Long, RepoListItem>? = null
    @Volatile private var markAllReadUnlocked: Boolean = false
    @Volatile private var updatableChipUnlocked: Boolean = false
    @Volatile private var unreadChipUnlocked: Boolean = false
    private val batchRunning get() = refreshing.value || bannerRetrying.value || syncStatus.value is SyncStatus.Running
    private val orderRows = combine(
        repository.state,
        installedVersions,
        combine(refreshing, bannerRetrying) { pull, retry -> pull || retry },
        syncStatus,
    ) { _, versions, _, _ ->
        // A batch may start or end during the read. Only promote a snapshot bracketed by idle states.
        val alreadyRunning = batchRunning
        val stored = repository.state.value
        val live = rows(stored.repos, stored.snapshots, versions)
        val order = SortOrder.fromStorage(stored.settings.sortMode)
        val running = alreadyRunning || batchRunning
        // Keep the data used for ranking across sort choices and WhileSubscribed restarts.
        // If the first observation is already mid-sync, use that one baseline until completion.
        val baseline = if (running) settledRows ?: live else live
        settledRows = baseline
        val hasAnyUnread = stored.repos.any { stored.snapshots[it.id]?.activity?.hasUnread == true }
        val hasAnyUpdatable = live.values.any { it.updateAvailable }
        val markAllReadReady = nextMarkAllReadReady(
            previous = markAllReadUnlocked,
            hasAnyUnread = hasAnyUnread,
            syncInProgress = running,
        )
        val updatableChipReady = nextFilterChipReady(
            previous = updatableChipUnlocked,
            hasMatches = hasAnyUpdatable,
            syncInProgress = running,
        )
        val unreadChipReady = nextFilterChipReady(
            previous = unreadChipUnlocked,
            hasMatches = hasAnyUnread,
            syncInProgress = running,
        )
        markAllReadUnlocked = markAllReadReady
        updatableChipUnlocked = updatableChipReady
        unreadChipUnlocked = unreadChipReady
        OrderRows(
            live = live,
            forSorting = if (order.mode.usesSyncData) baseline else live,
            order = order,
            markAllReadReady = markAllReadReady,
            updatableChipReady = updatableChipReady,
            unreadChipReady = unreadChipReady,
        )
    }

    private val retainedFilterIds = MutableStateFlow<Set<Long>>(emptySet())

    private val ordered = combine(orderRows, query, homeFilterName, repoErrors, retainedFilterIds) { rows, text, filterName, errors, retainedIds ->
        val allItems = sortedItems(rows, text, errors)
        val allIds = allItems.mapTo(HashSet()) { it.repo.id }
        val retained = retainedIds.filterTo(mutableSetOf()) { it in allIds }
        val updatableIds = allItems.filter { it.updateAvailable }.mapTo(mutableSetOf()) { it.repo.id }
        val unreadCount = allItems.count { it.snapshot?.activity?.hasUnread == true }
        val requested = runCatching { HomeFilter.valueOf(filterName) }.getOrDefault(HomeFilter.ALL)
        val effectiveFilter = when {
            text.isNotBlank() -> HomeFilter.ALL
            requested == HomeFilter.UPDATABLE && updatableIds.isEmpty() && retained.isEmpty() -> HomeFilter.ALL
            requested == HomeFilter.UNREAD && unreadCount == 0 && retained.isEmpty() -> HomeFilter.ALL
            else -> requested
        }
        if (effectiveFilter != requested && text.isBlank()) {
            savedState["home_filter"] = effectiveFilter.name
        }
        val visibleItems = when (effectiveFilter) {
            HomeFilter.ALL -> allItems
            HomeFilter.UPDATABLE -> allItems.filter { it.repo.id in updatableIds || it.repo.id in retained }
            HomeFilter.UNREAD -> allItems.filter { it.snapshot?.activity?.hasUnread == true || it.repo.id in retained }
        }
        UiState(
            items = visibleItems,
            sortOrder = rows.order,
            query = text,
            filter = effectiveFilter,
            totalCount = allItems.size,
            updatableCount = updatableIds.size,
            unreadCount = unreadCount,
            updatableChipReady = rows.updatableChipReady,
            unreadChipReady = rows.unreadChipReady,
            updatableIds = updatableIds,
            markAllReadReady = rows.markAllReadReady,
        )
    }
    private val feedback = combine(refreshing, bannerRetrying, banner) { loading, retrying, error ->
        Triple(loading, retrying, error)
    }
    val state: StateFlow<UiState> = combine(ordered, feedback, expanded, cards) { list, (loading, retrying, error), expandedIds, previews ->
        list.copy(
            refreshing = loading,
            bannerRetrying = retrying,
            banner = error,
            expanded = expandedIds,
            cards = previews,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialUiState())

    private fun initialUiState(): UiState {
        val stored = repository.state.value
        val live = rows(stored.repos, stored.snapshots, emptyMap())
        val order = SortOrder.fromStorage(stored.settings.sortMode)
        val hasAnyUnread = stored.repos.any { stored.snapshots[it.id]?.activity?.hasUnread == true }
        val markAllReadReady = nextMarkAllReadReady(
            previous = false,
            hasAnyUnread = hasAnyUnread,
            syncInProgress = batchRunning,
        )
        // 本地快照中原本已有的未读直接首帧就位，避免先隐藏再展开推挤列表
        val initialUnreadChipReady = hasAnyUnread
        markAllReadUnlocked = markAllReadReady
        unreadChipUnlocked = initialUnreadChipReady
        val initialOrderRows = OrderRows(
            live = live,
            forSorting = live,
            order = order,
            markAllReadReady = markAllReadReady,
            updatableChipReady = false,
            unreadChipReady = initialUnreadChipReady,
        )
        val initialItems = sortedItems(initialOrderRows, query.value, emptyMap())
        val initialUnreadCount = initialItems.count { it.snapshot?.activity?.hasUnread == true }
        return UiState(
            items = initialItems,
            query = query.value,
            sortOrder = order,
            totalCount = initialItems.size,
            unreadCount = initialUnreadCount,
            updatableChipReady = false,
            unreadChipReady = initialUnreadChipReady,
            markAllReadReady = markAllReadReady,
        )
    }

    private fun sortedItems(
        rows: OrderRows, query: String, errors: Map<Long, SourceError>,
    ): List<RepoListItem> {
        val tokens = query.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        fun RepoListItem.matchesPrimary(token: String): Boolean =
            "${repo.owner}/${repo.repo}".contains(token, ignoreCase = true) ||
                repo.noteName?.contains(token, ignoreCase = true) == true ||
                repo.linkedPackage?.contains(token, ignoreCase = true) == true
        fun RepoListItem.matchesDescription(token: String): Boolean =
            snapshot?.description?.contains(token, ignoreCase = true) == true

        val matching = if (tokens.isEmpty()) {
            rows.live.values
        } else {
            rows.live.values.filter { item ->
                tokens.all { token -> item.matchesPrimary(token) || item.matchesDescription(token) }
            }
        }
        val base = rows.order.comparator()
        val byRank = if (rows.live === rows.forSorting) base else Comparator { a, b ->
            base.compare(rows.forSorting[a.repo.id] ?: a, rows.forSorting[b.repo.id] ?: b)
        }
        // Pins follow the current store even during refresh. Search intentionally ignores pins
        // and prioritizes name/note/package matches ahead of description-only matches.
        val order = if (tokens.isEmpty()) {
            compareByDescending<RepoListItem> { it.repo.pinnedAt }.then(byRank)
        } else {
            compareByDescending<RepoListItem> { item ->
                tokens.all { token -> item.matchesPrimary(token) }
            }.then(byRank)
        }
        return matching.sortedWith(order).map { item ->
            errors[item.repo.id]?.let { item.copy(error = it) } ?: item
        }
    }

    /** 下拉刷新或横幅原地重试：单仓库失败只做角标，全部失败才出横幅（旧数据保留） */
    fun refresh(checkAppUpdates: Boolean = true, fromBanner: Boolean = false) {
        if (refreshing.value || bannerRetrying.value) return
        if (fromBanner) {
            if (!bannerRetrying.compareAndSet(false, true)) return
        } else {
            if (!refreshing.compareAndSet(false, true)) return
        }
        retainedFilterIds.value = emptySet()
        val appContainer = (context.applicationContext as CandyTickApp).container
        if (checkAppUpdates && appContainer.appStateStore.state.value.settings.storePrefs.isActive) {
            // Explicit pulls bypass the store cooldown and run independently of repository sync.
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    appContainer.storeUpdateChecker.checkAll(force = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    android.util.Log.w("ListViewModel", "Manual app update check failed", failure)
                }
            }
        }
        if (repository.state.value.repos.isEmpty()) {
            refreshing.value = false
            bannerRetrying.value = false
            return
        }
        viewModelScope.launch {
            try {
                val activeSync = workerSync.value as? SyncStatus.Running
                if (activeSync != null) {
                    titleSync.pullOwnedRun = activeSync
                    val failedPreviews = cards.value.filter { (id, card) -> id in expanded.value && card.failed }
                    refreshingCards.value = expanded.value
                    val outcome = workerSync.first { it !== activeSync } as? SyncStatus.Done
                    val refreshedReleases = outcome?.takeIf { it.run === activeSync }?.refreshedReleases.orEmpty()
                    refreshedReleases.forEach { (id, check) -> applyReleaseSuccess(id, check) }
                    failedPreviews.forEach { (id, card) -> retryFailedPreview(id, card) }
                    refreshingCards.value = emptySet()
                } else {
                    refreshRepositories()
                }
                // A worker can start or finish while this pull is waiting for a card.
                do {
                    val status = workerSync.value
                    if (status is SyncStatus.Running) {
                        titleSync.pullOwnedRun = status
                        workerSync.first { it !== status }
                    } else {
                        awaitExpandedPreviews()
                    }
                } while (workerSync.value !== status)
            } finally {
                refreshingCards.value = emptySet()
                refreshing.value = false
                bannerRetrying.value = false
            }
        }
    }

    private suspend fun refreshRepositories() {
        // 不在刷新开头清横幅：重试期间横幅先消失再回来 = 闪烁。
        // 手动刷新成功由本函数收尾赋值清空；后台整轮成功在 worker 完成处清（见 init）
        val expandedAtStart = expanded.value
        val failedPreviews = cards.value.filter { (id, card) -> id in expandedAtStart && card.failed }
        refreshingCards.value = expandedAtStart
        val appContainer = (context.applicationContext as CandyTickApp).container
        val errors = try {
            appContainer.fullSyncMutex.withLock {
                repository.refreshAll { id, releaseCheck ->
                    if (releaseCheck != null) applyReleaseSuccess(id, releaseCheck)
                    failedPreviews[id]?.let { retryFailedPreview(id, it) }
                    refreshingCards.value -= id
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            refreshingCards.value = emptySet()
        }
        if (errors != null) {
            repoErrors.value = errors
            val total = repository.state.value.repos.size
            banner.value = if (errors.isNotEmpty() && errors.size >= total) {
                errors.values.firstOrNull()
            } else {
                errors.values.firstOrNull { it is SourceError.RateLimited }
            }
        } else {
            // 整轮管线异常：保留旧错误表、按网络类横幅提示——不能清空错误表伪装成刷新成功
            banner.value = SourceError.NetworkUnreachable
        }
    }

    private fun applyReleaseSuccess(id: Long, check: RepoReleaseCheck) {
        cards.update { map ->
            val card = map[id] ?: return@update map
            if (card.addedAt != check.addedAt || check.order <= card.releaseCheckOrder) return@update map
            map + (id to card.copy(releasesFailed = false, releaseCheckOrder = check.order))
        }
    }

    private fun retryFailedPreview(id: Long, previous: CardExtras) {
        val card = cards.value[id] ?: return
        // A changed head may already have replaced this preview during the repository refresh.
        val samePreview = card == previous.copy(releasesFailed = card.releasesFailed, releaseCheckOrder = card.releaseCheckOrder)
        if (samePreview && card.commitsFailed && id in expanded.value) {
            val head = repository.state.value.snapshots[id]?.lastCommitSha
            loadCard(id, background = true, knownHead = head, loadReleases = false)
        }
    }

    fun markReleaseSeen(repo: TrackedRepo, tag: String, displayedUnread: Set<String>) {
        if (homeFilterName.value == HomeFilter.UNREAD.name) {
            retainedFilterIds.update { it + repo.id }
        }
        viewModelScope.launch {
            repository.markCardReleaseSeen(repo, tag, displayedUnread)
        }
    }

    fun markCommitSeen(item: RepoListItem, sha: String, displayedUnread: Set<String>) {
        if (homeFilterName.value == HomeFilter.UNREAD.name) {
            retainedFilterIds.update { it + item.repo.id }
        }
        val branch = item.repo.branch ?: item.snapshot?.defaultBranch
        viewModelScope.launch {
            repository.markCardCommitSeen(item.repo, branch, sha, displayedUnread)
        }
    }

    fun markAllRead(ids: Set<Long>) {
        if (ids.isEmpty()) return
        retainedFilterIds.value = emptySet()
        viewModelScope.launch {
            val cleared = repository.markAllActivityRead(ids)
            if (cleared > 0) _events.trySend(Event.MarkedAllRead(cleared))
        }
    }

    /** 手动关闭刷新失败横幅（此前只能等下次刷新清掉） */
    fun clearBanner() {
        banner.value = null
    }

    /** 展开卡数据拉取失败后的显式重试（此前恢复路径=收起再展开，不可发现） */
    fun retryCard(id: Long): Job? {
        val failed = cards.value[id]?.takeIf { it.failed } ?: return loadCard(id)
        return loadCard(id, loadReleases = failed.releasesFailed, loadCommits = failed.commitsFailed)
    }

    val hasNotificationSources = repository.state.map {
        it.settings.notificationsEnabled && (it.repos.isNotEmpty() || it.settings.storePrefs.isActive)
    }.distinctUntilChanged()

    internal val storedSortOrder: SortOrder get() = SortOrder.fromStorage(repository.state.value.settings.sortMode)

    internal fun setSortOrder(order: SortOrder) {
        // Publish each tap to the store on the main thread before the disk write suspends.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            repository.updateSettings { it.copy(sortMode = order.storageKey) }
        }
    }

    fun setQuery(text: String) {
        if (text.isNotBlank()) {
            retainedFilterIds.value = emptySet()
        }
        savedState["query"] = text
    }

    fun setFilter(next: HomeFilter) {
        retainedFilterIds.value = emptySet()
        savedState["home_filter"] = next.name
    }

    /** 从安装器返回（ON_RESUME）：递增 epoch 重算「有新版」标识与版本行 */
    fun onAppResume() {
        resumeTick.value++
    }

    /** 一键收起全部展开卡（批量收起各自播放收起动画） */
    fun collapseAll() {
        expanded.value = emptySet()
    }

    fun toggleExpand(id: Long) {
        val next = expanded.value.toMutableSet()
        if (!next.add(id)) next.remove(id)
        expanded.value = next
        if (id in next) {
            val currentFilter = homeFilterName.value
            if (currentFilter == HomeFilter.UNREAD.name || currentFilter == HomeFilter.UPDATABLE.name) {
                retainedFilterIds.update { it + id }
            }
            val card = cards.value[id]
            val snapshotHead = repository.state.value.snapshots[id]?.lastCommitSha
            val commitHeadStale = snapshotHead != null && card?.commits?.firstOrNull()?.sha != snapshotHead
            if (card?.commits == null || id !in silentLoaded.value || commitHeadStale) loadCard(id)
        }
    }

    private suspend fun awaitExpandedPreviews() {
        val stored = repository.state.value
        expanded.value.mapNotNull { id ->
            val repo = stored.repos.firstOrNull { it.id == id } ?: return@mapNotNull null
            val snapshot = stored.snapshots[id]
            val head = snapshot?.lastCommitSha
            val card = cards.value[id]?.takeIf {
                it.addedAt == repo.addedAt && it.commitBranch == (repo.branch ?: snapshot?.defaultBranch)
            }
            when {
                card == null -> loadCard(id, background = true, knownHead = head)
                id in cardJobs -> cardJobs[id]
                head != null && (!card.failed || head != lastSnapshots[id]?.lastCommitSha) &&
                    (card.commits == null || card.commits.firstOrNull()?.sha.orEmpty() != head) ->
                    loadCard(id, background = true, knownHead = head)
                else -> null
            }
        }.joinAll()
        // A branch switch can replace a job while the original requests are settling.
        while (true) {
            val pending = expanded.value.mapNotNull { cardJobs[it] }
            if (pending.isEmpty()) return
            pending.joinAll()
        }
    }

    private fun loadCard(
        id: Long,
        background: Boolean = false,
        knownHead: String? = null,
        loadReleases: Boolean = knownHead == null,
        loadCommits: Boolean = true,
    ): Job? {
        val current = repository.state.value
        val repo = current.repos.firstOrNull { it.id == id } ?: return null
        val branch = repo.branch ?: current.snapshots[id]?.defaultBranch
        val old = cards.value[id]?.takeIf { it.addedAt == repo.addedAt && it.commitBranch == branch }
            ?: CardExtras(addedAt = repo.addedAt, commitBranch = branch)
        if (old.load != CardLoad.IDLE) return cardJobs[id]
        val load = when {
            old.commits == null -> CardLoad.INITIAL
            background -> CardLoad.BACKGROUND
            else -> CardLoad.USER_REFRESH
        }
        val pending = old.copy(load = load)
        cards.value = cards.value + (id to pending)
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                var requestedPreviewHead = knownHead
                val commitsJob = if (loadCommits) async {
                    fetchPreview {
                        if (knownHead == null) repository.commits(id, 1) else repository.previewCommitsAt(id, knownHead)
                    }
                } else null
                // A SHA-only change needs no release query: the version row observes the snapshot.
                val releasesJob = if (loadReleases) async {
                    val check = repository.beginReleaseCheck(repo.addedAt)
                    check to fetchPreview { repository.releases(id, 1) }
                } else null
                val commitsResult = commitsJob?.await()
                var commits = if (commitsJob != null) commitsResult?.first else old.commits
                var commitsError = if (commitsJob != null) commitsResult?.second else old.error.takeIf { old.commitsFailed }
                val releaseResult = releasesJob?.await()
                val releases = releaseResult?.second?.first
                val releasesError = releaseResult?.second?.second
                while (cardJobs[id] === coroutineContext.job) {
                    val latest = repository.state.value
                    val tracked = latest.repos.firstOrNull { it.id == id } ?: return@launch
                    val snapshot = latest.snapshots[id]
                    if (tracked.addedAt != repo.addedAt || (tracked.branch ?: snapshot?.defaultBranch) != branch) return@launch
                    val active = cards.value[id] ?: return@launch
                    val head = snapshot?.lastCommitSha
                    val mismatch = head != null &&
                        (commits == null || commits.firstOrNull()?.sha.orEmpty() != head)
                    val stale = mismatch && head != requestedPreviewHead
                    if (stale && id in expanded.value) {
                        // Only a new target can cause another read. Don't let a late preview move
                        // the repository's head backwards, and catch up if `/commits?page=1` lagged behind `lastCommitSha`.
                        requestedPreviewHead = head
                        val retryCommits = fetchPreview { repository.previewCommitsAt(id, head) }
                        commits = retryCommits.first
                        commitsError = retryCommits.second
                        continue
                    }
                    val order = releaseResult?.first?.order ?: 0L
                    val acceptReleaseResult = order > active.releaseCheckOrder
                    val nextReleasesFailed = if (acceptReleaseResult) releases == null else active.releasesFailed
                    val nextError = when {
                        commits == null -> commitsError
                        nextReleasesFailed -> if (acceptReleaseResult) releasesError else active.error
                        else -> null
                    }
                    val updated = CardExtras(
                        addedAt = repo.addedAt,
                        commitBranch = branch,
                        commits = commits ?: old.commits,
                        latestRelease = if (acceptReleaseResult && releases != null) {
                            if (tracked.linkedPackage != null) {
                                releases.firstOrNull { it.apkAssets.isNotEmpty() }
                            } else {
                                releases.sortedByPublishedAtDesc().firstOrNull { it.tagName.isNotEmpty() }
                            }
                        } else active.latestRelease,
                        commitsFailed = commits == null,
                        releasesFailed = nextReleasesFailed,
                        releaseCheckOrder = if (acceptReleaseResult) order else active.releaseCheckOrder,
                        error = nextError,
                    )
                    if (!updated.failed && !stale) silentLoaded.update { it + id }
                    cards.update { it + (id to updated) }
                    break
                }
            } finally {
                if (cardJobs[id] === coroutineContext.job) cardJobs.remove(id)
            }
        }
        cardJobs[id] = job
        job.start()
        return job
    }

    private suspend fun <T> fetchPreview(fetch: suspend () -> T): Pair<T?, SourceError?> = try {
        fetch() to null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: io.candy.tick.data.SourceException) {
        null to e.error
    } catch (_: Exception) {
        null to null
    }

    /** 乐观删除 + 撤销事件（Snackbar）；撤销 restore 不需要恢复下载会话 */
    fun remove(item: RepoListItem) {
        downloadHost.clear(item.repo.id) // 退订清场：撤掉在跑的下载任务（与详情页删除同口径）
        // 撤销恢复带回同 id 仓库时不该继承旧错误角标
        repoErrors.value = repoErrors.value - item.repo.id
        viewModelScope.launch {
            repository.removeRepo(item.repo.id)
            _events.send(Event.Removed(item.repo, item.snapshot))
        }
    }

    fun restore(repo: TrackedRepo, snapshot: RepoSnapshot?) {
        viewModelScope.launch { repository.restoreRepo(repo, snapshot) }
    }

    /** 置顶 / 取消置顶（卡片左滑 toggle；位置跳变 + 图钉出现即反馈） */
    fun togglePin(item: RepoListItem) {
        viewModelScope.launch { repository.togglePinned(item.repo.id) }
    }
}
