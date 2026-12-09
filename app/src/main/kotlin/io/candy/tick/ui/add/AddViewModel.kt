package io.candy.tick.ui.add

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.candy.tick.data.model.DiscoverCategory
import io.candy.tick.data.model.DiscoverResult
import io.candy.tick.data.RepoInfo
import io.candy.tick.data.RepoInfoResult
import io.candy.tick.data.RepoRepository
import io.candy.tick.data.RepoSearchPage
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.model.isMaintainedWithin
import io.candy.tick.data.model.TrackedRepo
import io.candy.tick.util.UrlParser
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AddViewModel(
    private val repository: RepoRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** 输入框识别为直链 / owner/repo 时的单条命中卡状态（点按进入统一二级预览页） */
    @Immutable
    sealed interface DirectMatchState {
        data object Idle : DirectMatchState
        data object Loading : DirectMatchState
        data class Loaded(val info: RepoInfo) : DirectMatchState
        data class Failed(val error: SourceError) : DirectMatchState
    }

    @Immutable
    data class DiscoverPageState(
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val error: SourceError? = null,
        val isStale: Boolean = false,
        val trending: List<RepoInfo> = emptyList(),
        val randomPool: List<RepoInfo> = emptyList(),
        val randomLoading: Boolean = false,
        val randomPicks: List<RepoInfo> = emptyList(),
        val randomAllSubscribed: Boolean = false,
    )

    @Immutable
    data class DiscoverState(
        val category: DiscoverCategory = DiscoverCategory.ANDROID,
        val pages: Map<DiscoverCategory, DiscoverPageState> = emptyMap(),
    ) {
        fun page(cat: DiscoverCategory): DiscoverPageState = pages[cat] ?: DiscoverPageState()
        val activePage: DiscoverPageState get() = page(category)
    }

    @Immutable
    data class UiState(
        val input: String = "",
        val parseError: Boolean = false, // 无法识别的 GitHub 链接
        val directMatch: DirectMatchState = DirectMatchState.Idle,
        val searching: Boolean = false,
        val searched: Boolean = false, // 已完成过一次搜索（区分「还没搜」与「无结果」）
        val results: RepoSearchPage = RepoSearchPage(),
        val resultPackages: Map<Long, String> = emptyMap(),
        val searchError: SourceError? = null,
        val discover: DiscoverState = DiscoverState(),
        val discoverPackages: Map<Long, String> = emptyMap(),
        val subscribedIds: Set<Long> = emptySet(),
    )

    private val draft = savedState.get<String>("input").orEmpty()
    private val _state = MutableStateFlow(
        UiState(
            input = draft,
            parseError = UrlParser.looksLikeUrl(draft) && UrlParser.parse(draft) == null,
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    // 同一输入区只允许一个搜索或直链查询请求持有结果。
    private var lookupJob: Job? = null
    private var discoverJob: Job? = null
    private var discoverRandomJob: Job? = null
    private var activeDiscoverCategory: DiscoverCategory = DiscoverCategory.ANDROID
    private val seenRandomByCategory = mutableMapOf<DiscoverCategory, MutableSet<Long>>()

    init {
        val parsed = UrlParser.parse(draft)
        if (parsed != null) {
            lookupJob = viewModelScope.launch { fetchDirectMatch(parsed.first, parsed.second) }
        } else if (savedState.get<Boolean>("submitted") == true && draft.isNotBlank()) {
            submit()
        } else {
            loadDiscover(DiscoverCategory.ANDROID)
        }
        viewModelScope.launch {
            repository.state.map { it.repos }.distinctUntilChanged().collect { repos ->
                val subscribed = repos.mapTo(HashSet()) { it.id }
                _state.update { current ->
                    val directList = (current.directMatch as? DirectMatchState.Loaded)?.let { listOf(it.info) }.orEmpty()
                    val combinedResults = current.results.repositories + directList
                    val resultPkgs = if (combinedResults.isNotEmpty()) {
                        combinedResults.linkedPackages(repos)
                    } else current.resultPackages
                    val allDiscoverRepos = current.discover.pages.values.flatMap { it.trending + it.randomPool }
                    val discoverPkgs = if (allDiscoverRepos.isNotEmpty()) {
                        allDiscoverRepos.linkedPackages(repos)
                    } else current.discoverPackages
                    val updatedPages = current.discover.pages.mapValues { (_, page) ->
                        val effectivePool = page.randomPool.ifEmpty { page.trending }.filter { it.isMaintainedWithin() }
                        val allSub = effectivePool.isNotEmpty() && effectivePool.all { it.githubId in subscribed }
                        if (allSub == page.randomAllSubscribed) page else page.copy(randomAllSubscribed = allSub)
                    }
                    if (subscribed == current.subscribedIds &&
                        resultPkgs == current.resultPackages &&
                        discoverPkgs == current.discoverPackages &&
                        updatedPages == current.discover.pages
                    ) {
                        current
                    } else {
                        current.copy(
                            subscribedIds = subscribed,
                            resultPackages = resultPkgs,
                            discoverPackages = discoverPkgs,
                            discover = current.discover.copy(pages = updatedPages),
                        )
                    }
                }
            }
        }
    }

    private fun List<RepoInfo>.linkedPackages(repos: List<TrackedRepo>): Map<Long, String> {
        val ids = mapTo(HashSet()) { it.githubId }
        return buildMap {
            for (repo in repos) {
                if (repo.id in ids) repo.linkedPackage?.let { put(repo.id, it) }
            }
        }
    }

    fun onInput(text: String) {
        lookupJob?.cancel()
        val parsed = UrlParser.parse(text)
        savedState["input"] = text
        savedState["submitted"] = false
        _state.update {
            it.copy(
                input = text,
                searchError = null,
                searched = false,
                searching = false,
                results = RepoSearchPage(),
                resultPackages = emptyMap(),
                parseError = parsed == null && UrlParser.looksLikeUrl(text),
                directMatch = DirectMatchState.Idle,
            )
        }
        if (parsed == null) {
            val discover = _state.value.discover
            val active = discover.activePage
            if (text.isEmpty() && active.trending.isEmpty() && !active.loading && active.error == null) {
                loadDiscover(discover.category)
            }
            return
        }
        // 250ms debounce：裸 owner/repo 逐字输入的中间态不再各发一次请求（匿名限额 60/h 很贵）
        lookupJob = viewModelScope.launch {
            delay(250)
            fetchDirectMatch(parsed.first, parsed.second)
        }
    }

    fun retryDirectMatch() {
        val parsed = UrlParser.parse(_state.value.input) ?: return
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch { fetchDirectMatch(parsed.first, parsed.second) }
    }

    /** 直链回车直达二级预览页前取消尚未发出的 250ms 去抖查询，避免浪费一次 API 配额 */
    fun cancelPendingLookup() {
        lookupJob?.cancel()
    }

    private suspend fun fetchDirectMatch(owner: String, repo: String) {
        _state.update { it.copy(directMatch = DirectMatchState.Loading) }
        try {
            when (val result = repository.addPreview(owner, repo)) {
                is RepoInfoResult.Fetched -> {
                    val info = result.info
                    val packages = listOf(info).linkedPackages(repository.state.value.repos)
                    _state.update {
                        it.copy(
                            directMatch = DirectMatchState.Loaded(info),
                            resultPackages = packages,
                        )
                    }
                }
                RepoInfoResult.NotModified -> {
                    _state.update { it.copy(directMatch = DirectMatchState.Failed(SourceError.Http(304))) }
                }
            }
        } catch (e: SourceException) {
            _state.update { it.copy(directMatch = DirectMatchState.Failed(e.error)) }
        }
    }

    /** 关键词搜索（直链提交由 AddScreen 直接进入二级预览页，避免重复请求） */
    fun submit() {
        val current = _state.value
        val text = current.input
        if (text.isBlank() || current.parseError || UrlParser.parse(text) != null) return
        lookupJob?.cancel()
        savedState["submitted"] = true
        lookupJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    searching = true,
                    searchError = null,
                    results = RepoSearchPage(),
                    resultPackages = emptyMap(),
                    directMatch = DirectMatchState.Idle,
                )
            }
            try {
                val results = repository.search(text)
                val packages = results.repositories.linkedPackages(repository.state.value.repos)
                _state.update { it.copy(searching = false, searched = true, results = results, resultPackages = packages) }
            } catch (e: SourceException) {
                _state.update { it.copy(searching = false, searchError = e.error) }
            }
        }
    }

    // ---- 空态发现流（热门榜单 + 随机推荐） ----

    fun selectDiscoverCategory(category: DiscoverCategory) {
        val currentPage = _state.value.discover.page(category)
        if (category == activeDiscoverCategory && (currentPage.loading || currentPage.randomLoading)) return
        val freshInMemory = repository.cachedDiscoverIfFresh(category) != null
        if (currentPage.trending.isNotEmpty() && !currentPage.isStale && freshInMemory) {
            discoverJob?.cancel()
            discoverRandomJob?.cancel()
            activeDiscoverCategory = category
            val needRandomPool = (currentPage.randomPool.isEmpty() || repository.cachedDiscoverRandomPoolIfFresh(category) == null) &&
                !currentPage.randomLoading
            val keepExistingPicks = currentPage.randomPicks.isNotEmpty()
            _state.update { state ->
                val cleanedPages = state.discover.pages.mapValues { (cat, page) ->
                    when {
                        cat == category && needRandomPool && !keepExistingPicks -> page.copy(randomLoading = true)
                        cat != category && (page.loading || page.randomLoading) ->
                            page.copy(loading = false, randomLoading = false)
                        else -> page
                    }
                }
                state.copy(discover = state.discover.copy(category = category, pages = cleanedPages))
            }
            if (needRandomPool) {
                loadRandomPool(category, forceRefresh = false, keepExistingPicks = keepExistingPicks)
            }
            return
        }
        loadDiscover(category)
    }

    fun retryDiscover(category: DiscoverCategory = _state.value.discover.category, forceRefresh: Boolean = false) {
        loadDiscover(category, forceRefresh = forceRefresh)
    }

    fun shuffleRandomPicks(category: DiscoverCategory = _state.value.discover.category) {
        val current = _state.value
        val page = current.discover.page(category)
        if (page.randomLoading) return
        val effectivePool = page.randomPool.ifEmpty { page.trending }
        if (effectivePool.isEmpty()) {
            if (!page.loading) loadDiscover(category)
            return
        }
        val seen = seenRandomByCategory.getOrPut(category) { mutableSetOf() }
        val currentIds = page.randomPicks.mapTo(HashSet()) { it.githubId }
        val topIds = page.trending.take(3).mapTo(HashSet()) { it.githubId }
        val (picks, allSubscribed) = pickRandomRepos(
            trending = effectivePool,
            subscribedIds = current.subscribedIds,
            currentIds = currentIds,
            seenIds = seen,
            excludeTopIds = topIds,
        )
        _state.update { state ->
            val updated = state.discover.page(category).copy(
                randomPicks = picks,
                randomAllSubscribed = allSubscribed,
            )
            state.copy(
                discover = state.discover.copy(
                    pages = state.discover.pages + (category to updated),
                ),
            )
        }
    }

    private fun loadDiscover(category: DiscoverCategory, forceRefresh: Boolean = false) {
        discoverJob?.cancel()
        discoverRandomJob?.cancel()
        activeDiscoverCategory = category
        if (forceRefresh) {
            seenRandomByCategory[category]?.clear()
        } else {
            val fastTrending = repository.cachedDiscoverIfFresh(category)
            if (fastTrending != null) {
                val fastRandom = repository.cachedDiscoverRandomPoolIfFresh(category)
                applyDiscoverLoaded(
                    category,
                    DiscoverResult(fastTrending, isStale = false),
                    prefetchedRandomPool = fastRandom,
                    expectingRandomPool = fastRandom == null,
                )
                if (fastRandom == null) {
                    loadRandomPool(category, forceRefresh = false, keepExistingPicks = false)
                }
                return
            }
        }
        val fastRandom = if (forceRefresh) null else repository.cachedDiscoverRandomPoolIfFresh(category)
        discoverJob = viewModelScope.launch {
            _state.update { state ->
                val cleaned = state.discover.pages.mapValues { (cat, page) ->
                    if (cat != category && (page.loading || page.randomLoading)) {
                        page.copy(loading = false, randomLoading = false)
                    } else page
                }
                val prev = cleaned[category] ?: DiscoverPageState()
                val nextPage = prev.copy(
                    loading = true,
                    error = null,
                    randomPool = fastRandom ?: prev.randomPool,
                    randomLoading = fastRandom == null && (forceRefresh || prev.randomPicks.isEmpty()),
                )
                state.copy(
                    discover = state.discover.copy(
                        category = category,
                        pages = cleaned + (category to nextPage),
                    ),
                )
            }

            var prefetchedRandom: List<RepoInfo>? = fastRandom
            var randomNeedsRefresh = fastRandom == null
            if (!forceRefresh) {
                val cachedTrending = repository.readCachedDiscover(category)
                val cachedRandom = fastRandom?.let { RepoRepository.CachedDiscoverSnapshot(it, isFresh = true) }
                    ?: repository.readCachedDiscoverRandomPool(category)
                if (category != activeDiscoverCategory) return@launch
                prefetchedRandom = cachedRandom?.repositories
                randomNeedsRefresh = cachedRandom == null || !cachedRandom.isFresh
                if (cachedTrending != null) {
                    if (cachedTrending.isFresh) {
                        applyDiscoverLoaded(
                            category,
                            DiscoverResult(cachedTrending.repositories, isStale = false),
                            prefetchedRandomPool = prefetchedRandom,
                            expectingRandomPool = prefetchedRandom == null,
                            keepExistingPicks = true,
                        )
                        if (randomNeedsRefresh) {
                            loadRandomPool(
                                category,
                                forceRefresh = false,
                                keepExistingPicks = prefetchedRandom != null ||
                                    _state.value.discover.page(category).randomPicks.isNotEmpty(),
                            )
                        }
                        return@launch
                    }
                    // SWR：磁盘有旧缓存但已过 TTL，先立即展示旧内容，再在后台静默拉取最新数据
                    applyDiscoverLoaded(
                        category,
                        DiscoverResult(cachedTrending.repositories, isStale = false),
                        prefetchedRandomPool = prefetchedRandom,
                        expectingRandomPool = prefetchedRandom == null,
                        keepLoading = true,
                        keepExistingPicks = true,
                    )
                }
            }

            if (randomNeedsRefresh) {
                val keepPicks = !forceRefresh &&
                    (prefetchedRandom != null || _state.value.discover.page(category).randomPicks.isNotEmpty())
                loadRandomPool(category, forceRefresh = forceRefresh, keepExistingPicks = keepPicks)
            }

            try {
                val result = repository.loadDiscover(category, forceRefresh = forceRefresh)
                applyDiscoverLoaded(
                    category,
                    result,
                    prefetchedRandomPool = prefetchedRandom.takeUnless { randomNeedsRefresh },
                    keepExistingPicks = !forceRefresh,
                )
            } catch (e: SourceException) {
                if (category == activeDiscoverCategory) {
                    _state.update { state ->
                        val prev = state.discover.page(category)
                        state.copy(
                            discover = state.discover.copy(
                                pages = state.discover.pages + (category to prev.copy(loading = false, error = e.error)),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun loadRandomPool(
        category: DiscoverCategory,
        forceRefresh: Boolean,
        keepExistingPicks: Boolean = false,
    ) {
        discoverRandomJob?.cancel()
        discoverRandomJob = viewModelScope.launch {
            if (!keepExistingPicks) {
                _state.update { state ->
                    val prev = state.discover.page(category)
                    if (prev.randomLoading) state else state.copy(
                        discover = state.discover.copy(
                            pages = state.discover.pages + (category to prev.copy(randomLoading = true)),
                        ),
                    )
                }
            }
            try {
                val result = repository.loadDiscoverRandomPool(category, forceRefresh = forceRefresh)
                if (category != activeDiscoverCategory) return@launch
                applyRandomPoolLoaded(category, result.repositories, keepExistingPicks = keepExistingPicks)
            } catch (_: SourceException) {
                // 限流或断网且无独立池缓存：静默降级至下方榜单中的 1 年维护仓库，不打断浏览
                if (category != activeDiscoverCategory) return@launch
                applyRandomPoolFallback(category, keepExistingPicks = keepExistingPicks)
            }
        }
    }

    private fun applyDiscoverLoaded(
        category: DiscoverCategory,
        result: DiscoverResult,
        prefetchedRandomPool: List<RepoInfo>? = null,
        expectingRandomPool: Boolean = false,
        keepLoading: Boolean = false,
        keepExistingPicks: Boolean = true,
    ) {
        if (category != activeDiscoverCategory) return
        val repos = repository.state.value.repos
        val subscribed = repos.mapTo(HashSet()) { it.id }
        val seen = seenRandomByCategory.getOrPut(category) { mutableSetOf() }
        val topIds = result.repositories.take(3).mapTo(HashSet()) { it.githubId }
        _state.update { state ->
            val cleaned = state.discover.pages.mapValues { (cat, page) ->
                if (cat != category && (page.loading || page.randomLoading)) {
                    page.copy(loading = false, randomLoading = false)
                } else page
            }
            val prev = cleaned[category] ?: DiscoverPageState()
            val pool = prefetchedRandomPool ?: prev.randomPool
            val waitingRandom = (prev.randomLoading || expectingRandomPool) && pool.isEmpty()
            val (picks, allSubscribed) = when {
                waitingRandom -> emptyList<RepoInfo>() to false
                keepExistingPicks && prev.randomPicks.isNotEmpty() && pool.isNotEmpty() ->
                    prev.randomPicks to prev.randomAllSubscribed
                else -> pickRandomRepos(
                    trending = pool.ifEmpty { result.repositories },
                    subscribedIds = subscribed,
                    currentIds = emptySet(),
                    seenIds = seen,
                    excludeTopIds = topIds,
                )
            }
            val newPage = DiscoverPageState(
                loading = keepLoading,
                loaded = true,
                error = null,
                isStale = result.isStale,
                trending = result.repositories,
                randomPool = pool,
                randomLoading = waitingRandom,
                randomPicks = picks,
                randomAllSubscribed = allSubscribed,
            )
            val newPages = cleaned + (category to newPage)
            val allPackages = newPages.values.flatMap { it.trending + it.randomPool }.linkedPackages(repos)
            state.copy(
                subscribedIds = subscribed,
                discoverPackages = allPackages,
                discover = state.discover.copy(
                    category = category,
                    pages = newPages,
                ),
            )
        }
    }

    private fun applyRandomPoolLoaded(
        category: DiscoverCategory,
        pool: List<RepoInfo>,
        keepExistingPicks: Boolean = false,
    ) {
        val repos = repository.state.value.repos
        val subscribed = repos.mapTo(HashSet()) { it.id }
        val seen = seenRandomByCategory.getOrPut(category) { mutableSetOf() }
        _state.update { state ->
            val prev = state.discover.page(category)
            val topIds = prev.trending.take(3).mapTo(HashSet()) { it.githubId }
            val effectivePool = pool.filter { it.isMaintainedWithin() }.ifEmpty { prev.trending }
            val (picks, allSubscribed) = if (keepExistingPicks && prev.randomPicks.isNotEmpty()) {
                val allSub = effectivePool.isNotEmpty() && effectivePool.all { it.githubId in subscribed }
                prev.randomPicks to allSub
            } else {
                pickRandomRepos(
                    trending = effectivePool,
                    subscribedIds = subscribed,
                    currentIds = emptySet(),
                    seenIds = seen,
                    excludeTopIds = topIds,
                )
            }
            val updated = prev.copy(
                randomPool = pool,
                randomLoading = false,
                randomPicks = picks,
                randomAllSubscribed = allSubscribed,
            )
            val newPages = state.discover.pages + (category to updated)
            val allPackages = newPages.values.flatMap { it.trending + it.randomPool }.linkedPackages(repos)
            state.copy(
                subscribedIds = subscribed,
                discoverPackages = allPackages,
                discover = state.discover.copy(pages = newPages),
            )
        }
    }

    private fun applyRandomPoolFallback(
        category: DiscoverCategory,
        keepExistingPicks: Boolean = false,
    ) {
        val repos = repository.state.value.repos
        val subscribed = repos.mapTo(HashSet()) { it.id }
        val seen = seenRandomByCategory.getOrPut(category) { mutableSetOf() }
        _state.update { state ->
            val prev = state.discover.page(category)
            val topIds = prev.trending.take(3).mapTo(HashSet()) { it.githubId }
            val (picks, allSubscribed) = if (keepExistingPicks && prev.randomPicks.isNotEmpty()) {
                prev.randomPicks to prev.randomAllSubscribed
            } else if (prev.trending.isNotEmpty()) {
                pickRandomRepos(
                    trending = prev.trending,
                    subscribedIds = subscribed,
                    currentIds = emptySet(),
                    seenIds = seen,
                    excludeTopIds = topIds,
                )
            } else {
                emptyList<RepoInfo>() to false
            }
            val updated = prev.copy(
                randomLoading = false,
                randomPicks = picks,
                randomAllSubscribed = allSubscribed,
            )
            state.copy(
                discover = state.discover.copy(pages = state.discover.pages + (category to updated)),
            )
        }
    }
}

/**
 * 从候选池抽取随机推荐：
 * 1. 严格过滤 1 年内仍有维护（未归档且最近推送在 365 天内）的仓库；
 * 2. 排除所有已订阅仓库；
 * 3. 优先避开下方榜单前 3 名，避免与首屏撞车；
 * 4. 优先从未在本轮展示过的候选中抽取，全部轮完一圈后再重置。
 */
internal fun pickRandomRepos(
    trending: List<RepoInfo>,
    subscribedIds: Set<Long>,
    currentIds: Set<Long>,
    seenIds: MutableSet<Long>,
    count: Int = 2,
    excludeTopIds: Set<Long> = trending.take(3).mapTo(HashSet()) { it.githubId },
    now: Instant = Instant.now(),
): Pair<List<RepoInfo>, Boolean> {
    val maintained = trending.filter { it.isMaintainedWithin(now = now) }
    if (maintained.isEmpty()) return emptyList<RepoInfo>() to false
    val unsubscribed = maintained.filterNot { it.githubId in subscribedIds }
    if (unsubscribed.isEmpty()) return emptyList<RepoInfo>() to true

    val nonTopUnsubscribed = unsubscribed.filterNot { it.githubId in excludeTopIds }
    val pool = if (nonTopUnsubscribed.size >= count) nonTopUnsubscribed else unsubscribed

    var candidates = pool.filter { it.githubId !in currentIds && it.githubId !in seenIds }
    if (candidates.size < count) {
        seenIds.clear()
        candidates = pool.filter { it.githubId !in currentIds }
        if (candidates.size < count) {
            candidates = pool
        }
    }
    val picks = candidates.shuffled().take(count)
    picks.forEach { seenIds.add(it.githubId) }
    return picks to false
}
