package io.candy.tick.ui.add

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.candy.tick.data.DiscoverCategory
import io.candy.tick.data.DiscoverResult
import io.candy.tick.data.RepoInfo
import io.candy.tick.data.RepoInfoResult
import io.candy.tick.data.RepoRepository
import io.candy.tick.data.RepoSearchPage
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.model.TrackedRepo
import io.candy.tick.util.UrlParser
import io.candy.tick.util.AppMatcher
import io.candy.tick.util.appDisplayName
import io.candy.tick.util.labelOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AddViewModel(
    private val repository: RepoRepository,
    context: android.content.Context,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val appContext = context.applicationContext
    private var linkEdited = false
    private val appNames = mutableMapOf<String, String>()

    // @Immutable：AnimatedContent targetState 与 PreviewCard 参数的稳定判定依赖此承诺
    @Immutable
    sealed interface PreviewState {
        data object Idle : PreviewState
        data object Loading : PreviewState

        /** linkedPackage/linkedLabel 归属预览对象本身：切换预览不串台（页面级会残留上个仓库的关联） */
        data class Loaded(
            val info: RepoInfo,
            val linkedPackage: String? = null,
            val linkedLabel: String? = null,
            val matchingApp: Boolean = false,
        ) : PreviewState

        data class Failed(val error: SourceError) : PreviewState
    }

    @Immutable
    data class DiscoverPageState(
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val error: SourceError? = null,
        val isStale: Boolean = false,
        val trending: List<RepoInfo> = emptyList(),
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
        val preview: PreviewState = PreviewState.Idle,
        val previewFromList: Boolean = false,
        val duplicate: Boolean = false,
        val searching: Boolean = false,
        val searched: Boolean = false, // 已完成过一次搜索（区分「还没搜」与「无结果」）
        val results: RepoSearchPage = RepoSearchPage(),
        val resultPackages: Map<Long, String> = emptyMap(),
        val searchError: SourceError? = null,
        val adding: Boolean = false,
        val discover: DiscoverState = DiscoverState(),
        val discoverPackages: Map<Long, String> = emptyMap(),
        val subscribedIds: Set<Long> = emptySet(),
    )

    sealed interface Event {
        data class Added(val repoId: Long) : Event
    }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    private val draft = savedState.get<String>("input").orEmpty()
    private val _state = MutableStateFlow(UiState(
        input = draft,
        parseError = UrlParser.looksLikeUrl(draft) && UrlParser.parse(draft) == null,
    ))
    val state: StateFlow<UiState> = _state.asStateFlow()

    // 同一输入区只允许一个搜索、去抖或预览请求持有结果。
    private var lookupJob: Job? = null
    private var addJob: Job? = null
    private var linkJob: Job? = null
    private var discoverJob: Job? = null
    private var activeDiscoverCategory: DiscoverCategory = DiscoverCategory.ANDROID
    private val seenRandomByCategory = mutableMapOf<DiscoverCategory, MutableSet<Long>>()
    private data class SavedLink(val packageName: String?, val label: String?, val dismissed: Boolean)
    private var previewSavedLink: SavedLink? = null

    init {
        val preview = savedState.get<String>("preview")?.let(UrlParser::parse)
        if (preview != null) {
            lookupJob = viewModelScope.launch { fetchPreview(preview.first, preview.second) }
        } else if (savedState.get<Boolean>("submitted") == true) {
            submit()
        } else {
            loadDiscover(DiscoverCategory.ANDROID)
        }
        viewModelScope.launch {
            repository.state.map { it.repos }.distinctUntilChanged().collect { repos ->
                val current = state.value
                val subscribed = repos.mapTo(HashSet()) { it.id }
                val resultPkgs = if (current.results.repositories.isNotEmpty()) {
                    current.results.repositories.linkedPackages(repos)
                } else current.resultPackages
                val allDiscoverRepos = current.discover.pages.values.flatMap { it.trending }
                val discoverPkgs = if (allDiscoverRepos.isNotEmpty()) {
                    allDiscoverRepos.linkedPackages(repos)
                } else current.discoverPackages
                val updatedPages = current.discover.pages.mapValues { (_, page) ->
                    val allSub = page.trending.isNotEmpty() && page.trending.all { it.githubId in subscribed }
                    if (allSub == page.randomAllSubscribed) page else page.copy(randomAllSubscribed = allSub)
                }
                if (subscribed != current.subscribedIds ||
                    resultPkgs != current.resultPackages ||
                    discoverPkgs != current.discoverPackages ||
                    updatedPages != current.discover.pages
                ) {
                    _state.update {
                        it.copy(
                            subscribedIds = subscribed,
                            resultPackages = resultPkgs,
                            discoverPackages = discoverPkgs,
                            discover = it.discover.copy(pages = updatedPages),
                        )
                    }
                }
                val preview = current.preview as? PreviewState.Loaded ?: return@collect
                val saved = repos.savedLink(preview.info.githubId)
                if (saved == previewSavedLink) return@collect
                // While saving, the store publishes this preview's own link before the write returns.
                if (linkEdited || current.adding) {
                    previewSavedLink = saved
                    _state.update { it.copy(duplicate = saved != null) }
                } else {
                    showPreview(preview.info, saved)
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

    private fun List<TrackedRepo>.savedLink(repoId: Long): SavedLink? =
        firstOrNull { it.id == repoId }?.let { repo ->
            SavedLink(repo.linkedPackage, repo.noteName.takeIf { repo.autoNote }, repo.autoLinkDismissed)
        }

    fun onInput(text: String) {
        lookupJob?.cancel()
        addJob?.cancel()
        linkJob?.cancel()
        linkEdited = false
        val parsed = UrlParser.parse(text)
        savedState["input"] = text
        savedState["submitted"] = false
        savedState["preview"] = parsed?.let { (owner, repo) -> "$owner/$repo" }
        savedState.remove<Long>("editedRepo")
        savedState.remove<String>("editedPackage")
        _state.update {
            it.copy(
                input = text, searchError = null, searched = false, searching = false,
                results = RepoSearchPage(), resultPackages = emptyMap(), duplicate = false, adding = false,
                parseError = parsed == null && UrlParser.looksLikeUrl(text),
                preview = PreviewState.Idle,
                previewFromList = false,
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
            fetchPreview(parsed.first, parsed.second)
        }
    }

    /** 显式提交直链时跳过去抖；已在加载或展示的同一预览不重复请求。 */
    fun submit() {
        val current = _state.value
        val text = current.input
        if (current.adding || text.isBlank() || current.parseError) return
        val parsed = UrlParser.parse(text)
        if (parsed != null) {
            savedState["preview"] = "${parsed.first}/${parsed.second}"
            if (current.preview == PreviewState.Idle || current.preview is PreviewState.Failed) {
                lookupJob?.cancel()
                lookupJob = viewModelScope.launch { fetchPreview(parsed.first, parsed.second) }
            }
            return
        }
        lookupJob?.cancel()
        linkJob?.cancel()
        savedState["submitted"] = true
        lookupJob = viewModelScope.launch {
            _state.update {
                it.copy(searching = true, searchError = null, results = RepoSearchPage(), resultPackages = emptyMap(), preview = PreviewState.Idle)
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

    /** 预览态返回搜索结果（results 保留时的退路） */
    fun dismissPreview() {
        lookupJob?.cancel()
        addJob?.cancel()
        linkJob?.cancel()
        linkEdited = false
        savedState.remove<String>("preview")
        savedState.remove<Long>("editedRepo")
        savedState.remove<String>("editedPackage")
        _state.update { it.copy(preview = PreviewState.Idle, previewFromList = false, duplicate = false, adding = false) }
        if (savedState.get<Boolean>("submitted") == true && !_state.value.searched) {
            submit()
        } else {
            val d = _state.value.discover
            val active = d.activePage
            if (_state.value.input.isEmpty() && active.trending.isEmpty() && !active.loading && active.error == null) {
                loadDiscover(d.category)
            }
        }
    }

    fun retryPreview() {
        val (owner, repo) = savedState.get<String>("preview")?.let(UrlParser::parse) ?: return
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch { fetchPreview(owner, repo) }
    }

    fun pickResult(info: RepoInfo) {
        if (_state.value.preview != PreviewState.Idle) return
        lookupJob?.cancel()
        linkEdited = false
        savedState["preview"] = "${info.owner}/${info.repo}"
        _state.update { it.copy(previewFromList = true) }
        showPreview(info)
        lookupJob = viewModelScope.launch {
            try {
                val fresh = repository.addPreview(info.owner, info.repo) as? RepoInfoResult.Fetched ?: return@launch
                if (fresh.info.githubId == info.githubId) _state.update { state ->
                    val preview = state.preview as? PreviewState.Loaded
                    if (preview?.info?.githubId == info.githubId) state.copy(preview = preview.copy(info = fresh.info))
                    else state
                }
            } catch (_: SourceException) {
                // A search result already contains the information needed to show and add this repo.
            }
        }
    }

    private fun showPreview(info: RepoInfo, saved: SavedLink? = repository.state.value.repos.savedLink(info.githubId)) {
        linkJob?.cancel()
        linkEdited = savedState.get<Long>("editedRepo") == info.githubId
        previewSavedLink = saved
        val linkedPkg = if (linkEdited) savedState.get<String>("editedPackage") else saved?.packageName
        val name = linkedPkg?.let { rememberAppName(it, if (linkEdited) null else saved?.label) }
        val shouldMatch = !linkEdited && linkedPkg == null && saved?.dismissed != true
        _state.update {
            it.copy(
                preview = PreviewState.Loaded(
                    info = info,
                    linkedPackage = linkedPkg,
                    linkedLabel = name,
                    matchingApp = shouldMatch,
                ),
                duplicate = saved != null,
            )
        }
        if (shouldMatch || (linkedPkg != null && name == null)) {
            linkJob = viewModelScope.launch { resolveLink(info, linkedPkg) }
        }
    }

    private suspend fun fetchPreview(owner: String, repo: String) {
        _state.update { it.copy(preview = PreviewState.Loading, duplicate = false) }
        try {
            when (val result = repository.addPreview(owner, repo)) {
                is RepoInfoResult.Fetched -> showPreview(result.info)
                RepoInfoResult.NotModified -> _state.update { it.copy(preview = PreviewState.Failed(SourceError.Http(304))) }
            }
        } catch (e: SourceException) {
            _state.update { it.copy(preview = PreviewState.Failed(e.error)) }
        }
    }

    private suspend fun resolveLink(info: RepoInfo, pkg: String?) {
        val link = withContext(Dispatchers.IO) {
            if (pkg != null) {
                pkg to labelOf(appContext, pkg)
            } else {
                AppMatcher.bestAutoMatch(appContext, info.owner, info.repo)?.let { candidate ->
                    candidate.packageName to (appDisplayName(candidate.packageName, candidate.label)
                        ?: labelOf(appContext, candidate.packageName))
                }
            }
        }
        val current = _state.value.preview as? PreviewState.Loaded ?: return
        if (current.info.githubId != info.githubId || (linkEdited && (pkg == null || current.linkedPackage != pkg))) return
        val name = link?.let { (pkg, label) -> rememberAppName(pkg, label) }
        _state.update { it.copy(preview = current.copy(linkedPackage = link?.first, linkedLabel = name, matchingApp = false)) }
    }

    private fun rememberAppName(packageName: String, label: String?): String? {
        appDisplayName(packageName, label)?.let { appNames[packageName] = it }
        return appNames[packageName]
    }

    fun setLinkedApp(repoId: Long, packageName: String?, label: String?) {
        val current = _state.value.preview as? PreviewState.Loaded ?: return
        if (current.info.githubId != repoId || _state.value.adding) return
        linkJob?.cancel()
        linkEdited = true
        savedState["editedRepo"] = repoId
        savedState["editedPackage"] = packageName
        val name = packageName?.let { rememberAppName(it, label) }
        _state.update { it.copy(preview = current.copy(linkedPackage = packageName, linkedLabel = name, matchingApp = false)) }
    }

    fun confirmAdd(repoId: Long) {
        val selected = _state.value.preview as? PreviewState.Loaded ?: return
        if (selected.info.githubId != repoId || _state.value.adding) return
        addJob = viewModelScope.launch {
            _state.update { it.copy(adding = true) }
            // A quick tap is still a confirmation while the optional local match is running.
            // Editing the input or dismissing the preview cancels this wait with the add job.
            val ready = state.first {
                val current = it.preview as? PreviewState.Loaded
                it.duplicate || current == null || current.info.githubId != repoId || !current.matchingApp
            }
            val preview = ready.preview as? PreviewState.Loaded ?: return@launch
            if (preview.info.githubId != repoId) return@launch
            if (ready.duplicate) {
                if (linkEdited) {
                    repository.setLinkedPackage(preview.info.githubId, preview.linkedPackage, preview.linkedLabel)
                }
                // 取消可能落在「已写库、事件未发」之间；NonCancellable 保证写入成功必有完成信号
                withContext(NonCancellable) { _events.send(Event.Added(preview.info.githubId)) }
                return@launch
            }
            when (val result = repository.addRepo(preview.info, preview.linkedPackage, preview.linkedLabel)) {
                is RepoRepository.AddResult.Added -> {
                    withContext(NonCancellable) { _events.send(Event.Added(result.repo.id)) }
                }
                is RepoRepository.AddResult.Duplicate -> {
                    _state.update { it.copy(duplicate = true, adding = false) }
                }
            }
        }
    }

    // ---- 空态发现流（热门榜单 + 随机推荐） ----

    fun selectDiscoverCategory(category: DiscoverCategory) {
        val currentPage = _state.value.discover.page(category)
        if (category == activeDiscoverCategory && currentPage.loading) return
        if (currentPage.trending.isNotEmpty() && !currentPage.isStale) {
            discoverJob?.cancel()
            activeDiscoverCategory = category
            _state.update { state ->
                val cleanedPages = state.discover.pages.mapValues { (cat, page) ->
                    if (cat != category && page.loading) page.copy(loading = false) else page
                }
                state.copy(discover = state.discover.copy(category = category, pages = cleanedPages))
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
        if (page.trending.isEmpty()) {
            if (!page.loading) loadDiscover(category)
            return
        }
        val seen = seenRandomByCategory.getOrPut(category) { mutableSetOf() }
        val currentIds = page.randomPicks.mapTo(HashSet()) { it.githubId }
        val (picks, allSubscribed) = pickRandomRepos(
            trending = page.trending,
            subscribedIds = current.subscribedIds,
            currentIds = currentIds,
            seenIds = seen,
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
        activeDiscoverCategory = category
        if (forceRefresh) {
            seenRandomByCategory[category]?.clear()
        } else {
            val fast = repository.cachedDiscoverIfFresh(category)
            if (fast != null) {
                applyDiscoverLoaded(category, DiscoverResult(fast, isStale = false))
                return
            }
        }
        discoverJob = viewModelScope.launch {
            _state.update { state ->
                val cleaned = state.discover.pages.mapValues { (cat, page) ->
                    if (cat != category && page.loading) page.copy(loading = false) else page
                }
                val prev = cleaned[category] ?: DiscoverPageState()
                val nextPage = prev.copy(
                    loading = true,
                    error = null,
                )
                state.copy(
                    discover = state.discover.copy(
                        category = category,
                        pages = cleaned + (category to nextPage),
                    ),
                )
            }
            try {
                val result = repository.loadDiscover(category, forceRefresh = forceRefresh)
                applyDiscoverLoaded(category, result)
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

    private fun applyDiscoverLoaded(category: DiscoverCategory, result: DiscoverResult) {
        if (category != activeDiscoverCategory) return
        val repos = repository.state.value.repos
        val subscribed = repos.mapTo(HashSet()) { it.id }
        val seen = seenRandomByCategory.getOrPut(category) { mutableSetOf() }
        val (picks, allSubscribed) = pickRandomRepos(
            trending = result.repositories,
            subscribedIds = subscribed,
            currentIds = emptySet(),
            seenIds = seen,
        )
        _state.update { state ->
            val cleaned = state.discover.pages.mapValues { (cat, page) ->
                if (cat != category && page.loading) page.copy(loading = false) else page
            }
            val newPage = DiscoverPageState(
                loading = false,
                loaded = true,
                error = null,
                isStale = result.isStale,
                trending = result.repositories,
                randomPicks = picks,
                randomAllSubscribed = allSubscribed,
            )
            val newPages = cleaned + (category to newPage)
            val allPackages = newPages.values.flatMap { it.trending }.linkedPackages(repos)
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
}

/**
 * 从榜单池抽取随机推荐：
 * 1. 排除所有已订阅仓库；
 * 2. 优先避开榜单前 3 名，避免与下方榜单首屏撞车；
 * 3. 优先从未在本轮展示过的候选中抽取，全部轮完一圈后再重置。
 */
internal fun pickRandomRepos(
    trending: List<RepoInfo>,
    subscribedIds: Set<Long>,
    currentIds: Set<Long>,
    seenIds: MutableSet<Long>,
    count: Int = 2,
): Pair<List<RepoInfo>, Boolean> {
    if (trending.isEmpty()) return emptyList<RepoInfo>() to false
    val unsubscribed = trending.filterNot { it.githubId in subscribedIds }
    if (unsubscribed.isEmpty()) return emptyList<RepoInfo>() to true

    val topIds = trending.take(3).mapTo(HashSet()) { it.githubId }
    val nonTopUnsubscribed = unsubscribed.filterNot { it.githubId in topIds }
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
