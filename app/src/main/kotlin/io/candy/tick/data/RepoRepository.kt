package io.candy.tick.data

import io.candy.tick.util.runQuietly
import io.candy.tick.data.model.AppState
import io.candy.tick.data.model.ApkPublication
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.data.model.DiscoverCacheCodec
import io.candy.tick.data.model.DiscoverCategory
import io.candy.tick.data.model.DiscoverResult
import io.candy.tick.data.model.DownloadedApk
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.RepoActivity
import io.candy.tick.data.model.RepoReleaseCheck
import io.candy.tick.data.model.RepoSnapshot
import io.candy.tick.data.model.Settings
import io.candy.tick.data.model.SnapshotDiff
import io.candy.tick.data.model.TrackedRepo
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.time.Instant
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** 用例编排：刷新 / 增删 / 关联 / 设置。Screen 不直连 Store 与数据源（拆分红线）；
 *  例外是 Token 本身——校验与「是否可用」直接走 GitHubApi */
class RepoRepository(
    private val store: AppStateStore,
    private val providers: Map<String, SourceProvider>,
    private val filesDir: File,
    private val hasUsableToken: () -> Boolean = { false },
    private val cacheDir: File = filesDir,
) {

    val state: StateFlow<AppState> get() = store.state
    private val releaseCheckOrder = AtomicLong()
    private val discoverMemory = ConcurrentHashMap<DiscoverCategory, Pair<Long, List<RepoInfo>>>()
    private val discoverRandomMemory = ConcurrentHashMap<DiscoverCategory, Pair<Long, List<RepoInfo>>>()
    private val previewSeeds = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, RepoInfo>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RepoInfo>?): Boolean = size > 32
        },
    )
    private val readmeCache = ReadmeCache(cacheDir)

    private fun previewSeedKey(providerName: String, owner: String, repo: String): String =
        "${providerName.lowercase()}:${owner.lowercase()}/${repo.lowercase()}"

    fun putPreviewSeed(info: RepoInfo, providerName: String = PROVIDER_GITHUB) {
        previewSeeds[previewSeedKey(providerName, info.owner, info.repo)] = info
    }

    fun peekPreviewSeed(owner: String, repo: String, providerName: String = PROVIDER_GITHUB): RepoInfo? =
        previewSeeds[previewSeedKey(providerName, owner, repo)]

    internal fun beginReleaseCheck(addedAt: Instant): RepoReleaseCheck =
        RepoReleaseCheck(addedAt, releaseCheckOrder.incrementAndGet())

    private fun provider(name: String): SourceProvider =
        providers[name] ?: providers.getValue(PROVIDER_GITHUB)

    private fun trackedOrNull(id: Long): TrackedRepo? =
        store.state.value.repos.find { it.id == id }

    // ---- 设置 ----

    data class SettingsRestoreSnapshot(
        val previousSettings: Settings,
        val previousStoreState: io.candy.tick.data.model.StoreState,
        val restoredSettings: Settings,
    )

    suspend fun updateSettings(transform: (Settings) -> Settings) =
        store.update { it.copy(settings = transform(it.settings)) }

    suspend fun updateSettingsAndConfirm(transform: (Settings) -> Settings): Boolean =
        store.updateAndConfirm { it.copy(settings = transform(it.settings)) }

    /**
     * 恢复全局偏好默认设置，保留凭据、翻译配置及商店单应用规则；
     * 若商店扫描范围变化，同步失效受影响的检查游标，避免旧结果与新商店列表错位。
     */
    suspend fun restoreDefaultSettings(
        deviceOemStoreId: String? = io.candy.tick.data.store.StoreSystemAppPolicy.deviceOemStoreId(),
    ): SettingsRestoreSnapshot? {
        var snapshot: SettingsRestoreSnapshot? = null
        store.update { old ->
            val restored = old.settings.restoredToDefaults(deviceOemStoreId)
            if (restored == old.settings) return@update old
            snapshot = SettingsRestoreSnapshot(
                previousSettings = old.settings,
                previousStoreState = old.storeState,
                restoredSettings = restored,
            )
            val before = old.settings.storePrefs
            val after = restored.storePrefs
            val scopeChanged = before.enabledStores.toSet() != after.enabledStores.toSet() ||
                before.fdroidMirror != after.fdroidMirror ||
                before.includeSystemApps != after.includeSystemApps
            val nextStoreState = if (!scopeChanged) {
                old.storeState
            } else {
                val newlyEnabled = after.enabledStores.toSet() - before.enabledStores.toSet()
                old.storeState.withSeededCheckedScope(before).let { st ->
                    if (newlyEnabled.isEmpty()) st else st.copy(health = st.health - newlyEnabled)
                }
            }
            old.copy(settings = restored, storeState = nextStoreState)
        }
        return snapshot
    }

    suspend fun undoRestoreDefaultSettings(snapshot: SettingsRestoreSnapshot) {
        store.update { current ->
            val reverted = snapshot.previousSettings.copy(
                githubToken = current.settings.githubToken,
                githubUsername = current.settings.githubUsername,
                translationConfig = current.settings.translationConfig,
                storePrefs = snapshot.previousSettings.storePrefs.copy(
                    excludedPackages = current.settings.storePrefs.excludedPackages,
                    skippedVersions = current.settings.storePrefs.skippedVersions,
                    pinnedSources = current.settings.storePrefs.pinnedSources,
                ),
            )
            val nextStoreState = if (current.settings == snapshot.restoredSettings) {
                snapshot.previousStoreState
            } else current.storeState
            current.copy(settings = reverted, storeState = nextStoreState)
        }
    }

    // ---- 增删 / 关联 ----

    sealed interface AddResult {
        data object Duplicate : AddResult // 已在列表
        data class Added(val repo: TrackedRepo) : AddResult
    }

    /** 添加订阅：按 GitHub id 查重 → 落库。用户确认的预览已含完整快照，订阅与关联一次写入。 */
    suspend fun addRepo(
        info: RepoInfo,
        linkedPackage: String? = null,
        linkedLabel: String? = null,
        branch: String? = null,
    ): AddResult {
        val tracked = TrackedRepo(
            id = info.githubId, owner = info.owner, repo = info.repo, addedAt = Instant.now(),
            linkedPackage = linkedPackage,
            noteName = linkedLabel,
            autoNote = linkedLabel != null,
            branch = branch,
        )
        var outcome: AddResult = AddResult.Duplicate
        store.update { s ->
            if (s.repos.any { it.id == tracked.id }) s else {
                outcome = AddResult.Added(tracked)
                s.copy(
                    repos = s.repos + tracked,
                    snapshots = s.snapshots + (tracked.id to info.toSnapshot()),
                )
            }
        }
        return outcome
    }

    data class ExternalImportSummary(
        val added: Int,
        val skippedExisting: Int,
        val skippedNonGitHub: Int,
        val failed: Int,
        val rateLimitedRemaining: Int,
    )

    /** 过滤掉当前已订阅的仓库（按 owner/repo 忽略大小写），返回实际需要调 API 解析的新仓库列表。 */
    fun filterNewExternalRepos(candidates: List<SubscriptionImportParser.RepoSlug>): Pair<List<SubscriptionImportParser.RepoSlug>, Int> {
        val existingKeys = store.state.value.repos.mapTo(HashSet()) { "${it.owner.lowercase()}/${it.repo.lowercase()}" }
        val toFetch = mutableListOf<SubscriptionImportParser.RepoSlug>()
        var skippedExisting = 0
        for (slug in candidates) {
            if (slug.key in existingKeys) skippedExisting++ else toFetch += slug
        }
        return toFetch to skippedExisting
    }

    /**
     * 批量导入外部 GitHub 仓库（Obtainium 导出 / URL 列表）：
     * 逐条拉取仓库元数据并入库，遇 GitHub 限流立即停止并保留已成功项，重导同一文件可自动去重续传。
     */
    suspend fun importExternalGitHubRepos(
        candidates: List<SubscriptionImportParser.RepoSlug>,
        skippedNonGitHub: Int,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExternalImportSummary {
        val (toFetch, initialSkippedExisting) = filterNewExternalRepos(candidates)
        if (toFetch.isEmpty()) {
            return ExternalImportSummary(
                added = 0,
                skippedExisting = initialSkippedExisting,
                skippedNonGitHub = skippedNonGitHub,
                failed = 0,
                rateLimitedRemaining = 0,
            )
        }
        var added = 0
        var skippedExisting = initialSkippedExisting
        var failed = 0
        var rateLimitedRemaining = 0
        val source = provider(PROVIDER_GITHUB)
        for ((index, slug) in toFetch.withIndex()) {
            onProgress(index, toFetch.size)
            try {
                when (val fetched = source.repoInfo(slug.owner, slug.repo, etag = null)) {
                    is RepoInfoResult.Fetched -> {
                        when (addRepo(fetched.info)) {
                            is AddResult.Added -> added++
                            AddResult.Duplicate -> skippedExisting++
                        }
                    }
                    RepoInfoResult.NotModified -> skippedExisting++
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: SourceException) {
                if (e.error is SourceError.RateLimited) {
                    rateLimitedRemaining = toFetch.size - index
                    break
                }
                failed++
            } catch (_: Exception) {
                failed++
            }
        }
        onProgress(toFetch.size - rateLimitedRemaining, toFetch.size)
        return ExternalImportSummary(
            added = added,
            skippedExisting = skippedExisting,
            skippedNonGitHub = skippedNonGitHub,
            failed = failed,
            rateLimitedRemaining = rateLimitedRemaining,
        )
    }

    /** 乐观删除：调用方负责 Snackbar 撤销（恢复条目 + 快照） */
    suspend fun removeRepo(id: Long) = store.update { s ->
        s.copy(repos = s.repos.filterNot { it.id == id }, snapshots = s.snapshots - id)
    }

    suspend fun restoreRepo(repo: TrackedRepo, snapshot: RepoSnapshot?) =
        store.update { s ->
            if (s.repos.any { it.id == repo.id }) return@update s
            s.copy(
                repos = s.repos + repo,
                snapshots = if (snapshot != null) s.snapshots + (repo.id to snapshot) else s.snapshots,
            )
        }

    suspend fun markActivityRead(
        id: Long,
        releaseTags: Set<String> = emptySet(),
        commitShas: Set<String> = emptySet(),
        visibleReleaseHead: String? = null,
        visibleCommitHead: String? = null,
        displayedUnreadReleases: Set<String> = emptySet(),
        displayedUnreadCommits: Set<String> = emptySet(),
        expectedAddedAt: Instant? = null,
        expectedBranch: String? = null,
    ) = updateActivity(id) { tracked, snapshot ->
        if (expectedAddedAt != null && tracked.addedAt != expectedAddedAt) return@updateActivity snapshot.activity
        val sameBranch = expectedAddedAt == null || tracked.branch == expectedBranch
        val trackedReleaseTag = snapshot.trackedReleaseTag(tracked.linkedPackage != null)
        val extraReleases = if (
            displayedUnreadReleases.isNotEmpty() &&
            trackedReleaseTag != null && (trackedReleaseTag in releaseTags || trackedReleaseTag == visibleReleaseHead)
        ) displayedUnreadReleases - releaseTags else emptySet()
        val effectiveCommits = if (sameBranch) commitShas else emptySet()
        val effectiveCommitHead = if (sameBranch) visibleCommitHead else null
        val extraCommits = if (
            sameBranch && displayedUnreadCommits.isNotEmpty() &&
            effectiveCommitHead != null && snapshot.lastCommitSha == effectiveCommitHead
        ) displayedUnreadCommits - effectiveCommits else emptySet()
        val allReleases = if (extraReleases.isEmpty()) releaseTags else extraReleases + releaseTags
        val allCommits = if (extraCommits.isEmpty()) effectiveCommits else extraCommits + effectiveCommits
        snapshot.activity.markRead(allReleases, allCommits, visibleReleaseHead, effectiveCommitHead)
    }

    /** The card summarizes the batch that was on screen. A newer head can arrive before this write. */
    suspend fun markCardReleaseSeen(repo: TrackedRepo, tag: String, displayedUnread: Set<String>) =
        updateActivity(repo.id) { tracked, snapshot ->
            if (tracked.addedAt != repo.addedAt) return@updateActivity snapshot.activity
            val linked = tracked.linkedPackage != null
            val older = if (snapshot.trackedReleaseTag(linked) == tag) displayedUnread - tag else emptySet()
            snapshot.activity.markRead(older, emptySet(), visibleReleaseHead = tag, visibleCommitHead = null)
        }

    suspend fun markCardCommitSeen(repo: TrackedRepo, branch: String?, sha: String, displayedUnread: Set<String>) =
        updateActivity(repo.id) { tracked, snapshot ->
            if (tracked.addedAt != repo.addedAt || tracked.branch != repo.branch ||
                (tracked.branch ?: snapshot.defaultBranch) != branch
            ) return@updateActivity snapshot.activity
            val older = if (snapshot.lastCommitSha == sha) displayedUnread - sha else emptySet()
            snapshot.activity.markRead(emptySet(), older, visibleReleaseHead = null, visibleCommitHead = sha)
        }

    suspend fun markAllActivityRead(ids: Set<Long>): Int {
        if (ids.isEmpty()) return 0
        var cleared = 0
        store.update { s ->
            cleared = 0
            var updated: MutableMap<Long, RepoSnapshot>? = null
            for (id in ids) {
                val snapshot = s.snapshots[id] ?: continue
                val activity = snapshot.activity
                if (!activity.hasUnread) continue
                val next = activity.markRead(
                    releaseTags = activity.unreadReleaseTags,
                    commitShas = activity.unreadCommitShas,
                    visibleReleaseHead = null,
                    visibleCommitHead = null,
                )
                if (next !== activity) {
                    val map = updated ?: s.snapshots.toMutableMap().also { updated = it }
                    map[id] = snapshot.copy(activity = next)
                    cleared++
                }
            }
            if (updated == null) s else s.copy(snapshots = updated!!)
        }
        return cleared
    }

    private suspend fun updateActivity(id: Long, transform: (TrackedRepo, RepoSnapshot) -> RepoActivity) = store.update { s ->
        val tracked = s.repos.firstOrNull { it.id == id } ?: return@update s
        val snapshot = s.snapshots[id] ?: return@update s
        val activity = transform(tracked, snapshot)
        if (activity === snapshot.activity) s else s.copy(snapshots = s.snapshots + (id to snapshot.copy(activity = activity)))
    }

    /**
     * 关联本机应用。标题自动跟随应用名，层级保护：用户自定义备注 > 自动应用名 > 仓库名。
     * autoNote 标记 noteName 的来源——自定义（false）永不被自动值覆盖/清除；
     * 解除关联时自动值随之清空。应用改名由刷新流程按标记更新。
     */
    suspend fun setLinkedPackage(
        id: Long,
        packageName: String?,
        newLabel: String? = null,
        autoClear: Boolean = false, // 系统清除（关联应用已卸载）：不动 dismissed 记忆，重装后可自动重绑
        expectedPackage: String? = null,
        onlyIfUnlinked: Boolean = false,
        expectedDownload: DownloadedApk? = null,
    ): Boolean {
        var changed = false
        store.update { s ->
            val repo = s.repos.firstOrNull { it.id == id } ?: return@update s
            if (expectedDownload != null && repo.downloadedApk != expectedDownload) return@update s
            if (expectedPackage != null && repo.linkedPackage != expectedPackage) return@update s
            if (onlyIfUnlinked && (repo.linkedPackage != null || repo.autoLinkDismissed)) return@update s
            val custom = repo.noteName != null && !repo.autoNote
            val note = when {
                custom -> repo.noteName
                packageName == null -> null
                else -> newLabel ?: repo.noteName?.takeIf { packageName == repo.linkedPackage }
            }
            val next = repo.copy(
                linkedPackage = packageName,
                autoLinkDismissed = if (autoClear) repo.autoLinkDismissed else packageName == null,
                noteName = note,
                autoNote = !custom && note != null,
            )
            changed = next != repo
            if (changed) s.copy(repos = s.repos.map { if (it.id == id) next else it }) else s
        }
        return changed
    }

    /** Apply an app-label lookup only to the link and note it was requested for. */
    suspend fun refreshAppLabel(expected: TrackedRepo, label: String) = store.update { s ->
        val repo = s.repos.firstOrNull { it.id == expected.id } ?: return@update s
        if (repo.addedAt != expected.addedAt || repo.linkedPackage != expected.linkedPackage ||
            repo.noteName != expected.noteName || repo.autoNote != expected.autoNote
        ) return@update s
        s.copy(repos = s.repos.map { if (it.id == repo.id) it.copy(noteName = label, autoNote = true) else it })
    }

    /** 「下载保留」记录（安装失败不删，可直接重装） */
    suspend fun replaceDownloadedApk(
        subscription: TrackedRepo, apk: DownloadedApk, requireLinkedPackage: Boolean = false,
        stillActive: () -> Boolean,
    ): DownloadedApk? {
        var replaced: DownloadedApk? = null
        val saved = store.updateAndConfirm { s ->
            val repo = s.repos.firstOrNull { it.id == subscription.id } ?: return@updateAndConfirm s
            if (repo.addedAt != subscription.addedAt || !stillActive() ||
                requireLinkedPackage && (apk.packageName == null || repo.linkedPackage != apk.packageName)
            ) return@updateAndConfirm s
            replaced = repo.downloadedApk
            s.copy(repos = s.repos.map { if (it.id == repo.id) it.copy(downloadedApk = apk) else it })
        }
        // A failed write leaves the previous file referenced by the on-disk state.
        return replaced.takeIf { saved }
    }

    suspend fun clearDownloadedApkIfMatches(id: Long, expected: DownloadedApk) = store.update { s ->
        s.copy(repos = s.repos.map {
            if (it.id == id && it.downloadedApk == expected) it.copy(downloadedApk = null) else it
        })
    }

    suspend fun clearMissingDownloads() {
        val missing = state.value.repos.mapNotNull { repo ->
            val apk = repo.downloadedApk ?: return@mapNotNull null
            if (File(filesDir, "apks/${repo.id}/${apk.fileName}").isFile) null else repo.id to apk
        }.toMap()
        if (missing.isEmpty()) return
        store.update { current ->
            current.copy(repos = current.repos.map { repo ->
                if (repo.downloadedApk != null && missing[repo.id] == repo.downloadedApk) repo.copy(downloadedApk = null)
                else repo
            })
        }
    }

    /** syncLatestReleaseTag 的结果：Tag = 拿到（可能 null = 无带 APK 资产的 release） */
    sealed interface SyncTagOutcome {
        data class Tag(val tag: String?, val changed: Boolean) : SyncTagOutcome
        data object Unchanged : SyncTagOutcome // 304：tag 维持旧值
        data class Failed(val error: SourceError) : SyncTagOutcome
        data object Missing : SyncTagOutcome // 订阅已不存在
    }

    /** 切换单仓库「包含预发布版」设置，并清空 releasePageEtag 以便下次同步重新评估版本基线。 */
    suspend fun setIncludePrerelease(id: Long, include: Boolean) {
        store.update { s ->
            val current = s.repos.firstOrNull { it.id == id } ?: return@update s
            if (current.includePrerelease == include) return@update s
            val snap = s.snapshots[id]
            s.copy(
                repos = s.repos.map { if (it.id == id) it.copy(includePrerelease = include) else it },
                snapshots = if (snap != null) {
                    s.snapshots + (id to snap.copy(releasePageEtag = null, apkSearchNextPage = null))
                } else s.snapshots,
            )
        }
    }

    /** 记录仓库上次下载的安装包变体特征，用于同 ABI 多变体自动预选。 */
    suspend fun setPreferredAssetPattern(id: Long, pattern: String?) {
        val normalized = pattern?.trim()?.takeIf { it.isNotBlank() }
        store.update { s ->
            val current = s.repos.firstOrNull { it.id == id } ?: return@update s
            if (current.preferredAssetPattern == normalized) return@update s
            s.copy(repos = s.repos.map { if (it.id == id) it.copy(preferredAssetPattern = normalized) else it })
        }
    }

    /** 后台同步取最新 release tag：ETag 条件请求（304 无需响应正文）+ 失败保旧值。 */
    suspend fun syncLatestReleaseTag(id: Long, forNotification: Boolean = true): SyncTagOutcome {
        val tracked = trackedOrNull(id) ?: return SyncTagOutcome.Missing
        val baseline = store.state.value.snapshots[id] ?: return SyncTagOutcome.Missing
        val etag = if (baseline.anyReleaseBaselineKnown) baseline.releasePageEtag else null
        return try {
            val result = provider(tracked.provider).releasesForSync(tracked.owner, tracked.repo, etag)
            recordReleasePage(tracked, baseline, result, forNotification)
        } catch (e: SourceException) {
            SyncTagOutcome.Failed(e.error)
        }
    }

    private suspend fun recordReleasePage(
        tracked: TrackedRepo, baseline: RepoSnapshot, result: SyncReleasesResult, forNotification: Boolean,
    ): SyncTagOutcome {
        val page = result as? SyncReleasesResult.Page
        val rawReleases = page?.releases.orEmpty().filter {
            it.tagName.isNotEmpty() && (tracked.includePrerelease || !it.prerelease)
        }.promoteUpdatedRollingReleases()
        // 并行发布线（如 beta 预发布 + 稳定版热修）在 GitHub /releases 中不严格按 published_at 倒序，
        // 未关联仓库追踪「最新发布动态」必须按 publishedAt 倒序，避免后发的正式版排在 beta 后被漏判
        val allReleases = rawReleases.sortedByPublishedAtDesc()
        val latestAny = allReleases.firstOrNull()
        val allTags = allReleases.map { it.tagName }
        val releases = rawReleases.filter { it.apkAssets.isNotEmpty() }
        val latest = releases.firstOrNull()
        val tags = releases.map { it.tagName }
        val knownTag = baseline.currentReleaseTag
        // A first-page ETag says nothing about an APK release further down the history.
        val checkOlder = if (page != null) latest == null && page.releases.size == RELEASES_PER_PAGE
            else baseline.apkSearchNextPage != null
        val withdrawn = knownTag != null && checkOlder && apkWithdrawn(tracked, knownTag, page?.releases.orEmpty())
        val id = tracked.id
        var outcome: SyncTagOutcome = SyncTagOutcome.Missing
        store.update { s ->
            val currentTracked = s.repos.firstOrNull { it.id == id && it.addedAt == tracked.addedAt } ?: return@update s
            val old = s.snapshots[id] ?: return@update s
            val linked = currentTracked.linkedPackage != null
            val apkMoved = old.currentReleaseTag != baseline.currentReleaseTag || old.releasePageEtag != baseline.releasePageEtag
            // 并发翻到下一版后，迟到的响应只有明确包含该锚点且有更新条目时才能推进。
            val acceptApkPage = page != null && (!apkMoved || tags.indexOf(old.currentReleaseTag) > 0)
            // A short first page covers the entire history, including releases without an APK.
            // On a full page the previously observed APK might still be on page two.
            val completePage = acceptApkPage && page.releases.size < RELEASES_PER_PAGE
            val clearWithdrawn = withdrawn && !apkMoved
            val publication = when {
                acceptApkPage && latest != null -> latest.toPublication(
                    old.latestApk?.takeIf { it.tag == latest.tagName }?.publishedAt,
                )
                completePage || clearWithdrawn -> null
                else -> old.latestApk
            }
            val anyMoved = old.latestRelease != baseline.latestRelease || old.releasePageEtag != baseline.releasePageEtag
            val acceptAnyPage = page != null && (!anyMoved || allTags.indexOf(old.latestRelease?.tag) > 0)
            val anyCompletePage = acceptAnyPage && page.releases.size < RELEASES_PER_PAGE
            val anyPublication = if (acceptAnyPage) {
                latestAny?.let {
                    it.toPublication(old.latestRelease?.takeIf { cur -> cur.tag == it.tagName }?.publishedAt)
                }
            } else old.latestRelease
            val tag = publication?.tag ?: old.latestReleaseTag.takeUnless { completePage || clearWithdrawn }
            val known = !old.importedReleaseBaseline && (old.releaseBaselineKnown || old.latestReleaseTag != null)
            val movedBack = SnapshotDiff.releaseMovedBack(old.latestApk, publication)
            val anyMovedBack = SnapshotDiff.releaseMovedBack(old.latestRelease, anyPublication)
            val hiddenPrereleaseTags = if (!tracked.includePrerelease) {
                page?.releases.orEmpty().filter { it.prerelease }.mapTo(HashSet()) { it.tagName }
            } else emptySet()
            val baseActivity = if (hiddenPrereleaseTags.isNotEmpty() && old.activity.unreadReleaseTags.any { it in hiddenPrereleaseTags }) {
                old.activity.copy(unreadReleaseTags = old.activity.unreadReleaseTags - hiddenPrereleaseTags)
            } else old.activity
            val stillPublished = if (linked) {
                if (completePage && baseActivity.unreadReleaseTags.any { it !in tags }) {
                    baseActivity.copy(unreadReleaseTags = baseActivity.unreadReleaseTags.intersect(tags.toSet()))
                } else if (clearWithdrawn) {
                    baseActivity.copy(unreadReleaseTags = baseActivity.unreadReleaseTags - requireNotNull(knownTag))
                } else baseActivity
            } else {
                if (anyCompletePage && baseActivity.unreadReleaseTags.any { it !in allTags }) {
                    baseActivity.copy(unreadReleaseTags = baseActivity.unreadReleaseTags.intersect(allTags.toSet()))
                } else baseActivity
            }
            val activity = if (linked) {
                if (acceptApkPage && !movedBack && SnapshotDiff.releaseChanged(old, tag)) {
                    stillPublished.discoverReleases(tags.newerThan(old.currentReleaseTag))
                } else stillPublished
            } else {
                if (acceptAnyPage && !anyMovedBack && SnapshotDiff.anyReleaseChanged(old, anyPublication?.tag)) {
                    stillPublished.discoverReleases(allTags.newerThan(old.latestRelease?.tag))
                } else stillPublished
            }
            // 前台先发现新发布时保留通知游标。Worker 收到 304 也能处理它，已经看过则静默。
            val notify = forNotification && known && !movedBack && tag != null && tag != old.latestReleaseTag &&
                tag in activity.unreadReleaseTags
            val next = old.copy(
                latestApk = publication,
                latestRelease = anyPublication,
                // 已发布较早的版本重新成为首项时同步通知游标，随后 304 也不会把它当成新发布。
                latestReleaseTag = if (forNotification || !known || movedBack || tag == null) tag else old.latestReleaseTag,
                releasePageEtag = if (acceptApkPage && acceptAnyPage) page.etag else old.releasePageEtag,
                apkSearchNextPage = when {
                    clearWithdrawn -> 2
                    !acceptApkPage -> old.apkSearchNextPage
                    latest != null || completePage || page.etag == null -> null
                    page.etag == old.releasePageEtag -> old.apkSearchNextPage ?: 2
                    else -> 2
                },
                releaseBaselineKnown = true,
                anyReleaseBaselineKnown = old.anyReleaseBaselineKnown || acceptAnyPage,
                importedReleaseBaseline = false,
                activity = activity,
            )
            outcome = if (!acceptApkPage && !acceptAnyPage && !notify && !clearWithdrawn) SyncTagOutcome.Unchanged else SyncTagOutcome.Tag(tag, notify)
            if (next == old) s else s.copy(snapshots = s.snapshots + (id to next))
        }
        return outcome
    }

    private suspend fun apkWithdrawn(tracked: TrackedRepo, tag: String, rows: List<ReleaseRecord>): Boolean {
        rows.firstOrNull { it.tagName == tag }?.let { return it.apkAssets.isEmpty() }
        // A release missing from this page may simply have moved. Only a definitive tag response can clear it.
        return try {
            val release = provider(tracked.provider).releaseByTag(tracked.owner, tracked.repo, tag)
            release?.tagName == tag && release.apkAssets.isEmpty()
        } catch (e: SourceException) {
            e.error == SourceError.NotFound
        }
    }

    /** 添加页搜索辅助 */
    suspend fun search(query: String): RepoSearchPage =
        provider(PROVIDER_GITHUB).search(query)

    /** 清空进程内榜单、README 与预览种子内存缓存（配合设置页「清理缓存」一并清理干净） */
    fun clearMemoryCaches() {
        discoverMemory.clear()
        discoverRandomMemory.clear()
        previewSeeds.clear()
        readmeCache.clearMemory()
    }

    /** 内存级 README 快取（无 IO），用于详情页首帧防闪烁 */
    fun peekCachedReadme(repoId: Long, branch: String?, path: String? = null): ReadmeDocument? =
        readmeCache.peek(repoId, branch, path)

    /** 读取本地磁盘或内存中的 README 缓存 */
    suspend fun readCachedReadme(repoId: Long, branch: String?, path: String? = null): ReadmeDocument? =
        readmeCache.read(repoId, branch, path)

    /**
     * 拉取仓库默认 README 或指定同仓库 `.md` 文件（ETag 条件缓存；断网有缓存时优雅降级）。
     * 返回 [ReadmeLoadResult] 区分成功/空态/带缓存降级错误。
     */
    suspend fun loadReadme(
        repoId: Long,
        path: String? = null,
        refOverride: String? = null,
        forceRefresh: Boolean = false,
    ): ReadmeLoadResult {
        val current = store.state.value
        val tracked = current.repos.find { it.id == repoId } ?: return ReadmeLoadResult.NotFound
        val effectiveBranch = refOverride?.takeIf { it.isNotBlank() }
            ?: tracked.branch
            ?: current.snapshots[repoId]?.defaultBranch
        return loadReadmeInternal(
            providerName = tracked.provider,
            owner = tracked.owner,
            repo = tracked.repo,
            effectiveBranch = effectiveBranch,
            path = path,
            cacheRepoId = repoId,
            forceRefresh = forceRefresh,
        )
    }

    /** 预览态只读拉取 README（不要求已入库；有正数 cacheRepoId 时复用磁盘/内存缓存）。 */
    suspend fun previewReadme(
        owner: String,
        repo: String,
        providerName: String = PROVIDER_GITHUB,
        branch: String? = null,
        path: String? = null,
        cacheRepoId: Long? = null,
        forceRefresh: Boolean = false,
    ): ReadmeLoadResult = loadReadmeInternal(
        providerName = providerName,
        owner = owner,
        repo = repo,
        effectiveBranch = branch?.takeIf { it.isNotBlank() },
        path = path,
        cacheRepoId = cacheRepoId?.takeIf { it > 0L },
        forceRefresh = forceRefresh,
    )

    private suspend fun loadReadmeInternal(
        providerName: String,
        owner: String,
        repo: String,
        effectiveBranch: String?,
        path: String?,
        cacheRepoId: Long?,
        forceRefresh: Boolean,
    ): ReadmeLoadResult {
        val normalizedPath = path?.trim('/')?.takeIf { it.isNotEmpty() }
        val cached = cacheRepoId?.let { readmeCache.read(it, effectiveBranch, normalizedPath) }
        val etag = if (forceRefresh) null else cached?.etag
        val p = provider(providerName)
        return try {
            val res = if (normalizedPath == null) {
                p.readme(owner, repo, effectiveBranch, etag)
            } else {
                p.markdownFile(owner, repo, normalizedPath, effectiveBranch, etag)
            }
            when (res) {
                is ReadmeResult.Fetched -> {
                    val doc = if (res.document.branch == "HEAD" && !effectiveBranch.isNullOrBlank()) {
                        res.document.copy(branch = effectiveBranch)
                    } else res.document
                    cacheRepoId?.let { readmeCache.write(it, effectiveBranch, normalizedPath, doc) }
                    ReadmeLoadResult.Loaded(doc, isStale = false)
                }
                ReadmeResult.NotModified -> {
                    if (cached != null) ReadmeLoadResult.Loaded(cached, isStale = false)
                    else {
                        // 极少数缓存丢失但带了 etag 的兜底重拉
                        val retry = if (normalizedPath == null) {
                            p.readme(owner, repo, effectiveBranch, etag = null)
                        } else {
                            p.markdownFile(owner, repo, normalizedPath, effectiveBranch, etag = null)
                        }
                        when (retry) {
                            is ReadmeResult.Fetched -> {
                                val doc = if (retry.document.branch == "HEAD" && !effectiveBranch.isNullOrBlank()) {
                                    retry.document.copy(branch = effectiveBranch)
                                } else retry.document
                                cacheRepoId?.let { readmeCache.write(it, effectiveBranch, normalizedPath, doc) }
                                ReadmeLoadResult.Loaded(doc, isStale = false)
                            }
                            else -> {
                                cacheRepoId?.let { readmeCache.evict(it, effectiveBranch, normalizedPath) }
                                ReadmeLoadResult.NotFound
                            }
                        }
                    }
                }
                ReadmeResult.NotFound -> {
                    cacheRepoId?.let { readmeCache.evict(it, effectiveBranch, normalizedPath) }
                    ReadmeLoadResult.NotFound
                }
            }
        } catch (e: SourceException) {
            if (cached != null) {
                ReadmeLoadResult.Loaded(cached, isStale = true, error = e.error)
            } else {
                ReadmeLoadResult.Failed(e.error)
            }
        }
    }

    data class CachedDiscoverSnapshot(
        val repositories: List<RepoInfo>,
        val isFresh: Boolean,
    )

    /** 进程内新鲜内存缓存快速读取（无 IO），避免切换已加载分类时闪烁加载态 */
    fun cachedDiscoverIfFresh(
        category: DiscoverCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): List<RepoInfo>? {
        val cached = discoverMemory[category] ?: return null
        return cached.second.take(DISCOVER_PAGE_SIZE).takeIf { nowEpochMs - cached.first < DISCOVER_CACHE_TTL_MS }
    }

    /** 独立 1 年维护随机池：新鲜内存缓存快速读取 */
    fun cachedDiscoverRandomPoolIfFresh(
        category: DiscoverCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): List<RepoInfo>? {
        val cached = discoverRandomMemory[category] ?: return null
        return cached.second.takeIf { nowEpochMs - cached.first < DISCOVER_CACHE_TTL_MS }
    }

    /** 读取本地榜单缓存（内存优先、否则读磁盘，不发网络请求），供 SWR 首帧秒开使用 */
    suspend fun readCachedDiscover(
        category: DiscoverCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): CachedDiscoverSnapshot? {
        val cached = readDiscoverCache(category, randomPool = false) ?: return null
        val items = cached.second.take(DISCOVER_PAGE_SIZE)
        if (items.isEmpty()) return null
        return CachedDiscoverSnapshot(
            repositories = items,
            isFresh = nowEpochMs - cached.first < DISCOVER_CACHE_TTL_MS,
        )
    }

    /** 读取本地独立随机池缓存（内存优先、否则读磁盘，不发网络请求），供 SWR 首帧秒开使用 */
    suspend fun readCachedDiscoverRandomPool(
        category: DiscoverCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): CachedDiscoverSnapshot? {
        val cached = readDiscoverCache(category, randomPool = true) ?: return null
        if (cached.second.isEmpty()) return null
        return CachedDiscoverSnapshot(
            repositories = cached.second,
            isFresh = nowEpochMs - cached.first < DISCOVER_CACHE_TTL_MS,
        )
    }

    /** 独立 1 年维护随机池：内存 + 磁盘 TTL 缓存（4 小时），限流/断网有旧缓存时优雅降级 */
    suspend fun loadDiscoverRandomPool(
        category: DiscoverCategory,
        forceRefresh: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): DiscoverResult {
        val cached = readDiscoverCache(category, randomPool = true)
        if (!forceRefresh && cached != null && nowEpochMs - cached.first < DISCOVER_CACHE_TTL_MS) {
            return DiscoverResult(cached.second, isStale = false)
        }
        return try {
            val page = provider(PROVIDER_GITHUB).search(
                query = category.buildRandomPoolQuery(),
                sort = category.randomSort,
                order = category.randomOrder,
                perPage = DISCOVER_RANDOM_POOL_SIZE,
            )
            writeDiscoverCache(category, nowEpochMs, page.repositories, randomPool = true)
            DiscoverResult(page.repositories, isStale = false)
        } catch (e: SourceException) {
            if (cached != null && cached.second.isNotEmpty()) {
                DiscoverResult(cached.second, isStale = true)
            } else {
                throw e
            }
        }
    }

    /** 添加页空态榜单：内存 + 磁盘 TTL 缓存（4 小时），网络失败且有旧缓存时优雅降级 */
    suspend fun loadDiscover(
        category: DiscoverCategory,
        forceRefresh: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): DiscoverResult {
        val cached = readDiscoverCache(category, randomPool = false)
        if (!forceRefresh && cached != null && nowEpochMs - cached.first < DISCOVER_CACHE_TTL_MS) {
            return DiscoverResult(cached.second.take(DISCOVER_PAGE_SIZE), isStale = false)
        }
        return try {
            val page = provider(PROVIDER_GITHUB).search(
                query = category.buildQuery(),
                sort = category.sort,
                order = category.order,
                perPage = DISCOVER_PAGE_SIZE,
            )
            val topItems = page.repositories.take(DISCOVER_PAGE_SIZE)
            writeDiscoverCache(category, nowEpochMs, topItems, randomPool = false)
            DiscoverResult(topItems, isStale = false)
        } catch (e: SourceException) {
            if (cached != null && cached.second.isNotEmpty()) {
                DiscoverResult(cached.second.take(DISCOVER_PAGE_SIZE), isStale = true)
            } else {
                throw e
            }
        }
    }

    private suspend fun readDiscoverCache(
        category: DiscoverCategory,
        randomPool: Boolean = false,
    ): Pair<Long, List<RepoInfo>>? {
        val memory = if (randomPool) discoverRandomMemory else discoverMemory
        memory[category]?.let { return it }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val file = discoverCacheFile(category, randomPool)
            if (!file.isFile) return@withContext null
            val parsed = runCatching { DiscoverCacheCodec.decode(file.readText()) }.getOrNull()
            if (parsed == null) {
                runQuietly { file.delete() }
                null
            } else {
                memory[category] = parsed
                parsed
            }
        }
    }

    private suspend fun writeDiscoverCache(
        category: DiscoverCategory,
        fetchedAtEpochMs: Long,
        items: List<RepoInfo>,
        randomPool: Boolean = false,
    ) {
        val memory = if (randomPool) discoverRandomMemory else discoverMemory
        memory[category] = fetchedAtEpochMs to items
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            var tmp: File? = null
            runQuietly {
                val file = discoverCacheFile(category, randomPool)
                file.parentFile?.mkdirs()
                tmp = File(file.parentFile, "${file.name}.${System.nanoTime()}.tmp")
                tmp.writeText(DiscoverCacheCodec.encode(fetchedAtEpochMs, items))
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText())
                }
            }
            tmp?.let { if (it.exists()) runQuietly { it.delete() } }
        }
    }

    private fun discoverCacheFile(category: DiscoverCategory, randomPool: Boolean = false): File {
        val prefix = if (randomPool) "random_" else ""
        return File(File(cacheDir, "discover"), "$prefix${category.name.lowercase()}.json")
    }

    companion object {
        internal const val DISCOVER_CACHE_TTL_MS = 4 * 60 * 60 * 1000L
        internal const val DISCOVER_PAGE_SIZE = 20
        internal const val DISCOVER_RANDOM_POOL_SIZE = 30
    }

    /** 添加页信息预览（不落库） */
    suspend fun addPreview(owner: String, repo: String, providerName: String = PROVIDER_GITHUB): RepoInfoResult =
        provider(providerName).repoInfo(owner, repo)

    // ---- 预览态只读查询（不读写 AppStateStore、活动未读或通知游标） ----

    suspend fun previewCommits(
        owner: String,
        repo: String,
        page: Int,
        branch: String? = null,
        providerName: String = PROVIDER_GITHUB,
    ): List<CommitRecord> = provider(providerName).commits(owner, repo, page, branch)

    suspend fun previewReleases(
        owner: String,
        repo: String,
        page: Int,
        providerName: String = PROVIDER_GITHUB,
    ): List<ReleaseRecord> = provider(providerName).releases(owner, repo, page, perPage = RELEASES_PER_PAGE)
        .let { if (page == 1) it.promoteUpdatedRollingReleases() else it }

    suspend fun previewReleaseByTag(
        owner: String,
        repo: String,
        tag: String,
        providerName: String = PROVIDER_GITHUB,
    ): ReleaseRecord? = provider(providerName).releaseByTag(owner, repo, tag)

    suspend fun previewBranchPage(
        owner: String,
        repo: String,
        page: Int,
        providerName: String = PROVIDER_GITHUB,
    ): BranchPage? = try {
        provider(providerName).branches(owner, repo, page)
    } catch (_: SourceException) {
        null
    }

    suspend fun previewBranchDates(
        owner: String,
        repo: String,
        names: List<String>,
        providerName: String = PROVIDER_GITHUB,
        startRequest: (String) -> Boolean = { true },
        onDate: (String, Instant?) -> Unit,
    ) {
        val source = provider(providerName)
        coroutineScope {
            val gate = Semaphore(6)
            names.distinct().map { name ->
                async {
                    val date = gate.withPermit {
                        if (!startRequest(name)) return@async
                        try {
                            source.branchTipDate(owner, repo, name)
                        } catch (_: SourceException) {
                            null
                        }
                    }
                    onDate(name, date)
                }
            }.awaitAll()
        }
    }

    /** 备份：导出 / 合并导入（按 id 去重）。null = 数据未就绪，调用方中止导出 */
    fun exportState(): String? = store.exportJson()

    suspend fun importState(text: String): Int = store.importJson(text)

    suspend fun importState(input: InputStream): Int = store.importJson(input)

    // ---- 刷新（旧数据永不丢；单仓库失败不拖垮列表） ----

    /** 刷新单仓库快照；返回 null = 成功（含 304），非空 = 该仓库的错误 */
    suspend fun refreshRepo(id: Long): SourceError? {
        val tracked = trackedOrNull(id) ?: return null
        val old = store.state.value.snapshots[id]
        val etag = old?.etag
        return try {
            // tip 检查时机：基线缺失（首次/切分支/导入）必须立基线；date 缺失（lastCommitDate
            // 是后补字段，旧版本基线只有 sha）也要拉一次补时间；repoInfo 200 = pushed_at
            // 前进（任意分支的推送都可能）→ 复查浏览分支 tip；304 → 内容未变，tip 也未变
            var tipNeeded = old?.lastCommitSha == null ||
                (old.lastCommitSha.isNotEmpty() && old.lastCommitDate == null) || old.pendingTipSync
            // defaultBranch 缺失（旧版本快照补齐）→ 不带 ETag 强拉一次：一次性 1 配额，
            // 之后 etag 更新恢复 条件请求。304 响应体不含字段，无法从 304 补齐
            val needRepoBody = old?.defaultBranch == null
            when (val result = provider(tracked.provider).repoInfo(tracked.owner, tracked.repo, if (needRepoBody) null else etag)) {
                RepoInfoResult.NotModified -> {
                    store.update { s ->
                        val cur = s.snapshots[id] ?: return@update s
                        if (cur.etag != etag || s.repos.none { it.id == id && it.addedAt == tracked.addedAt }) return@update s
                        s.copy(snapshots = s.snapshots + (id to cur.copy(lastSyncAt = Instant.now())))
                    }
                }
                is RepoInfoResult.Fetched -> {
                    tipNeeded = true
                    val info = result.info
                    if (info.githubId != id) return SourceError.NotFound
                    val renamed = tracked.owner != info.owner || tracked.repo != info.repo
                    // latestReleaseTag / lastCommitSha 是跨刷新的累积状态（并发同步路径维护），
                    // 替换快照时必须保留；读取必须在 update 的 transform 内——否则与
                    // 并发写入会互相用旧值覆盖新值（重复通知竞态的根因）
                    store.update { s ->
                        if (s.repos.none { it.id == id && it.addedAt == tracked.addedAt }) return@update s
                        val cur = s.snapshots[id]
                        if (cur?.etag != etag) return@update s
                        s.copy(
                            repos = if (renamed) {
                                s.repos.map { if (it.id == id) it.copy(owner = info.owner, repo = info.repo) else it }
                            } else {
                                s.repos
                            },
                            snapshots = s.snapshots + (id to info.toSnapshot().copy(
                                latestReleaseTag = cur?.latestReleaseTag,
                                latestApk = cur?.latestApk,
                                latestRelease = cur?.latestRelease,
                                lastCommitSha = cur?.lastCommitSha,
                                commitsEtag = cur?.commitsEtag,
                                lastCommitDate = cur?.lastCommitDate,
                                releasePageEtag = cur?.releasePageEtag,
                                apkSearchNextPage = cur?.apkSearchNextPage,
                                pendingTipSync = true,
                                importedCommitBaseline = cur?.importedCommitBaseline ?: false,
                                importedReleaseBaseline = cur?.importedReleaseBaseline ?: false,
                                releaseBaselineKnown = cur?.releaseBaselineKnown ?: false,
                                anyReleaseBaselineKnown = cur?.anyReleaseBaselineKnown ?: false,
                                activity = cur?.activity ?: RepoActivity(),
                                commitVersionOrder = cur?.commitVersionOrder,
                                // defaultBranch 取新 info（上游可能改默认分支）
                            )),
                        )
                    }
                }
            }
            if (tipNeeded) {
                // 浏览分支 tip 条件请求：304（浏览分支没动，dev 推进不在此列）→ 沿用缓存
                // 不亮灯；200 → sha 变化经 SnapshotDiff 点亮。失败静默：基线保留下轮重试，
                // 不拖垮 repoInfo 的成功
                val tipBranch = tracked.branch // 发请求时的浏览分支
                // date 缺失 = 旧版本基线补时间：必须无条件拉——带旧 etag 只会 304 空体，
                // 补不到 date；一次 1 配额，date 落库后恢复 条件请求
                val tipEtag = if (old?.lastCommitDate == null) null else old.commitsEtag
                try {
                    val latestRepo = store.state.value.repos.firstOrNull { it.id == id } ?: tracked
                    val tip = provider(latestRepo.provider).commitTipForSync(latestRepo.owner, latestRepo.repo, tipBranch, tipEtag)
                    store.update { s ->
                        val cur = s.snapshots[id] ?: return@update s
                        val currentRepo = s.repos.firstOrNull { it.id == id } ?: return@update s
                        if (currentRepo.branch != tipBranch || currentRepo.addedAt != tracked.addedAt) return@update s
                        if (cur.lastCommitSha != old?.lastCommitSha || cur.commitsEtag != old?.commitsEtag) return@update s
                        val next = when (tip) {
                            is SyncCommitTipResult.Tip -> cur.copy(
                                lastCommitSha = tip.sha,
                                commitsEtag = tip.etag,
                                lastCommitDate = tip.date,
                                pendingTipSync = false,
                                importedCommitBaseline = false,
                                activity = if (SnapshotDiff.commitChanged(cur, tip.sha)) {
                                    cur.activity.discoverCommits(listOf(tip.sha))
                                } else cur.activity,
                            )
                            else -> cur.copy(pendingTipSync = false, importedCommitBaseline = false)
                        }
                        s.copy(snapshots = s.snapshots + (id to next))
                    }
                } catch (e: SourceException) {
                    if (tipBranch != null && (e.error == SourceError.NotFound || e.error == SourceError.BranchUnavailable)) {
                        return SourceError.BranchUnavailable
                    }
                    // 仓库信息已同步，分支 tip 保留旧基线。
                }
            }
            null
        } catch (e: SourceException) {
            e.error // 快照不动 = 旧数据保留
        }
    }

    /**
     * 导入后按额度安全预热尚未同步的仓库（不打爆匿名 60 次/小时限额）：
     * - 已配 Token 或待同步数 <= 12：全部预热；
     * - 匿名且 > 12 个：仅预热前 10 个（留足安全余量），其余保持待同步占位等待下拉或进详情补齐。
     */
    suspend fun warmupUnsyncedAfterImport() {
        val snapshot = store.state.value
        val unsynced = snapshot.repos.filter { it.id !in snapshot.snapshots }
        if (unsynced.isEmpty()) return
        val limited = unsynced.size > 12
        val targets = if (hasUsableToken() || !limited) unsynced else unsynced.take(10)
        val started = AtomicInteger()
        targets.forEachSyncRepo { tracked ->
            if (started.incrementAndGet() > 10 && limited && !hasUsableToken()) return@forEachSyncRepo
            val err = refreshRepo(tracked.id)
            if (err == null || err == SourceError.BranchUnavailable) {
                syncLatestReleaseTag(tracked.id, forNotification = false)
            }
        }
    }

    /** 并发刷新全部订阅；返回 id → 首个错误（全成功为空 Map） */
    suspend fun refreshAll(onRepoRefreshed: (id: Long, releaseCheck: RepoReleaseCheck?) -> Unit): Map<Long, SourceError> {
        val errors = ConcurrentHashMap<Long, SourceError>()
        store.state.value.repos.forEachSyncRepo { tracked ->
            val infoError = refreshRepo(tracked.id)
            val releaseCheck = if (infoError == null || infoError == SourceError.BranchUnavailable) beginReleaseCheck(tracked.addedAt) else null
            val release = if (releaseCheck != null) {
                syncLatestReleaseTag(tracked.id, forNotification = false)
            } else null
            val error = infoError ?: (release as? SyncTagOutcome.Failed)?.error
            if (error != null) errors[tracked.id] = error
            val releaseSucceeded = release is SyncTagOutcome.Tag || release == SyncTagOutcome.Unchanged
            onRepoRefreshed(tracked.id, releaseCheck.takeIf { releaseSucceeded })
        }
        return errors
    }

    suspend fun branchPage(repoId: Long, page: Int): BranchPage? {
        val tracked = trackedOrNull(repoId) ?: return null
        return try {
            provider(tracked.provider).branches(tracked.owner, tracked.repo, page)
        } catch (_: SourceException) {
            null
        }
    }

    /** Fetch optional dates separately so branch selection never waits for commit requests.
     *  每个结果到达即回调（progressive）；null = 该分支查不到。 */
    suspend fun branchDates(
        repoId: Long,
        names: List<String>,
        startRequest: (String) -> Boolean = { true },
        onDate: (String, Instant?) -> Unit,
    ) {
        val tracked = trackedOrNull(repoId) ?: return
        val source = provider(tracked.provider)
        coroutineScope {
            val gate = Semaphore(6)
            names.distinct().map { name ->
                async {
                    val date = gate.withPermit {
                        if (!startRequest(name)) return@async
                        try {
                            source.branchTipDate(tracked.owner, tracked.repo, name)
                        } catch (_: SourceException) {
                            null
                        }
                    }
                    // 逐条回调而非 awaitAll 后批量返回：副标题随到达逐个出现，
                    // 不再「等最慢的一个、然后 20 条同帧齐刷刷弹出」（真机反馈突兀）
                    onDate(name, date)
                }
            }.awaitAll()
        }
    }

    /** 浏览分支（null = 仓库默认分支；仅影响提交视图，状态/版本仍按仓库级） */
    suspend fun setBranch(id: Long, branch: String?) = store.update { s ->
        val tracked = s.repos.firstOrNull { it.id == id } ?: return@update s
        if (tracked.branch == branch) return@update s
        val old = s.snapshots[id]
        s.copy(
            repos = s.repos.map { if (it.id == id) it.copy(branch = branch) else it },
            // 切分支 = 换了 tip 观测对象：旧分支的指纹不再有意义，清基线让下轮
            // sync 重新立（首次记录不亮灯）。窗口内并发的 sync 读到旧基线 → tip
            // 相同不亮，无副作用
            snapshots = if (old != null) {
                s.snapshots + (id to old.copy(
                    lastCommitSha = null, commitsEtag = null, lastCommitDate = null,
                    activity = old.activity.copy(unreadCommitShas = emptySet(), recentlyViewedCommits = emptyList()),
                ))
            } else {
                s.snapshots
            },
        )
    }

    /** 置顶 / 取消置顶（null = 取消；时间戳保证置顶组内顺序稳定） */
    suspend fun togglePinned(id: Long) = store.update { s ->
        s.copy(repos = s.repos.map { repo ->
            if (repo.id != id) repo else repo.copy(pinnedAt = if (repo.pinnedAt == null) Instant.now() else null)
        })
    }

    // ---- 详情页数据（利用已取到的第一页登记活动，SourceException 由调用方接） ----

    /** 展开卡按已同步的 SHA 读取预览，避免迟到的响应覆盖新分支头。 */
    suspend fun previewCommitsAt(repoId: Long, head: String): List<CommitRecord> {
        if (head.isEmpty()) return emptyList()
        val tracked = trackedOrNull(repoId) ?: return emptyList()
        return provider(tracked.provider).commits(tracked.owner, tracked.repo, page = 1, sha = head)
    }

    /** 提交列表自动跟随该仓库已选分支 */
    suspend fun commits(repoId: Long, page: Int): List<CommitRecord> {
        val t = trackedOrNull(repoId) ?: return emptyList()
        val baseline = store.state.value.snapshots[repoId]
        val commits = provider(t.provider).commits(t.owner, t.repo, page, t.branch)
        val head = commits.firstOrNull()?.sha
        if (page == 1 && baseline != null && head != null) {
            val shas = commits.map { it.sha }.newerThan(baseline.lastCommitSha)
            store.update { s ->
                val cur = s.snapshots[repoId] ?: return@update s
                val tracked = s.repos.firstOrNull { it.id == repoId } ?: return@update s
                if (tracked.addedAt != t.addedAt || tracked.branch != t.branch ||
                    (cur.lastCommitSha != baseline.lastCommitSha && cur.lastCommitSha != head)
                ) return@update s
                val activity = if (SnapshotDiff.commitChanged(baseline, head)) cur.activity.discoverCommits(shas) else cur.activity
                val next = cur.copy(
                    lastCommitSha = head,
                    lastCommitDate = commits.first().date ?: cur.lastCommitDate.takeIf { cur.lastCommitSha == head },
                    commitsEtag = cur.commitsEtag.takeIf { cur.lastCommitSha == head },
                    importedCommitBaseline = false, pendingTipSync = false,
                    activity = activity,
                )
                if (next == cur) s else s.copy(snapshots = s.snapshots + (repoId to next))
            }
        }
        return commits
    }

    suspend fun releases(repoId: Long, page: Int): List<ReleaseRecord> {
        val t = trackedOrNull(repoId) ?: return emptyList()
        val source = provider(t.provider)
        val baseline = store.state.value.snapshots[repoId]
        if (page != 1) {
            val rows = source.releases(t.owner, t.repo, page, perPage = RELEASES_PER_PAGE)
            val searchPage = baseline?.apkSearchNextPage ?: return rows
            if (page <= searchPage && baseline.releasePageEtag != null) {
                val known = baseline.currentReleaseTag
                val onPage = rows.any { it.tagName == known }
                val apk = rows.firstOrNull {
                    it.apkAssets.isNotEmpty() && it.tagName.isNotEmpty() && (t.includePrerelease || !it.prerelease)
                }
                val newer = apk?.publishedAt != null && baseline.latestApk?.publishedAt != null &&
                    apk.publishedAt > baseline.latestApk.publishedAt
                // An author may add an APK to an earlier page after it was searched.
                if (page < searchPage && (apk == null || (known != null && !onPage && !newer))) return rows
                val withdrawn = known != null && (page == searchPage || onPage) && apkWithdrawn(t, known, rows)
                store.update { state ->
                    val currentTracked = state.repos.firstOrNull { it.id == repoId && it.addedAt == t.addedAt } ?: return@update state
                    val old = state.snapshots[repoId] ?: return@update state
                    if (old.currentReleaseTag != known || old.latestApk != baseline.latestApk ||
                        old.releasePageEtag != baseline.releasePageEtag || old.apkSearchNextPage != searchPage
                    ) return@update state
                    val usePage = known == null || onPage || withdrawn || newer
                    val publication = if (usePage) apk?.toPublication() else old.latestApk
                    val movedBack = SnapshotDiff.releaseMovedBack(old.latestApk, publication)
                    val linked = currentTracked.linkedPackage != null
                    val activity = when {
                        !linked -> old.activity
                        withdrawn -> old.activity.copy(unreadReleaseTags = old.activity.unreadReleaseTags - requireNotNull(known))
                        !movedBack && known != null && publication != null && publication.tag != known ->
                            old.activity.discoverReleases(listOf(publication.tag))
                        else -> old.activity
                    }
                    val next = old.copy(
                        latestApk = publication,
                        latestReleaseTag = if (known == null || withdrawn || movedBack) publication?.tag else old.latestReleaseTag,
                        apkSearchNextPage = when {
                            usePage && apk != null -> page
                            rows.size == RELEASES_PER_PAGE -> page + 1
                            !usePage -> 2
                            else -> null
                        },
                        activity = activity,
                        releaseBaselineKnown = true, importedReleaseBaseline = false,
                    )
                    if (next == old) state else state.copy(snapshots = state.snapshots + (repoId to next))
                }
            }
            return rows
        }
        // 同一个第一页响应既给界面列表，也给后续条件请求提供 ETag。
        val result = source.releasesForSync(t.owner, t.repo, etag = null)
        if (result is SyncReleasesResult.Page) {
            if (baseline != null) recordReleasePage(t, baseline, result, forNotification = false)
            return result.releases.promoteUpdatedRollingReleases()
        }
        return source.releases(t.owner, t.repo, page, perPage = RELEASES_PER_PAGE).promoteUpdatedRollingReleases()
    }

    suspend fun releaseByTag(repoId: Long, tag: String): ReleaseRecord? {
        val t = trackedOrNull(repoId) ?: return null
        return provider(t.provider).releaseByTag(t.owner, t.repo, tag)
    }

    private val commitCompareInFlight =
        java.util.concurrent.ConcurrentHashMap<Triple<Long, String, String>, kotlinx.coroutines.CompletableDeferred<Int?>>()

    /**
     * 对「同基线不同 Git 哈希」的版本对按需调用上游 Compare API 裁决并写入快照缓存。
     * 常规可比版本直接返回 null；同一 `(repoId, remote, local)` 命中缓存或并发去重后最多发 1 次请求。
     */
    suspend fun resolveCommitVersionOrder(repoId: Long, remote: String, local: String): Int? {
        val hashes = io.candy.tick.util.VersionCompare.comparableCommitHashes(remote, local) ?: return null
        val snapshot = store.state.value.snapshots[repoId] ?: return null
        val cached = snapshot.commitVersionOrder
        if (cached != null && cached.remote == remote && cached.local == local) return cached.order
        val t = trackedOrNull(repoId) ?: return null
        val key = Triple(repoId, remote, local)
        val created = kotlinx.coroutines.CompletableDeferred<Int?>()
        val existing = commitCompareInFlight.putIfAbsent(key, created)
        if (existing != null) return existing.await()
        return try {
            val result = provider(t.provider).compareCommits(
                owner = t.owner,
                repo = t.repo,
                baseSha = hashes.second,
                headSha = hashes.first,
            )
            val order: Int? = when (result) {
                is CommitCompareResult.Ordered -> result.order
                CommitCompareResult.Incomparable -> null
                CommitCompareResult.Failed -> return null
            }
            store.update { s ->
                val cur = s.snapshots[repoId] ?: return@update s
                if (s.repos.none { it.id == repoId && it.addedAt == t.addedAt }) return@update s
                val entry = io.candy.tick.data.model.CommitVersionOrder(remote, local, order)
                if (cur.commitVersionOrder == entry) s
                else s.copy(snapshots = s.snapshots + (repoId to cur.copy(commitVersionOrder = entry)))
            }
            order
        } finally {
            created.complete(store.state.value.snapshots[repoId]?.commitVersionOrder?.takeIf {
                it.remote == remote && it.local == local
            }?.order)
            commitCompareInFlight.remove(key, created)
        }
    }

}

/**
 * 按有效发布时间倒序重排（同时间或缺失时间保持原列表相对顺序）：
 * GitHub `/releases` 在并行维护 beta / stable 多分支时，新发布的稳定版可能排在旧 beta 之后；
 * 滚动覆盖型 tag（如 beta / nightly）采用其资产真实更新时间。
 */
internal fun List<ReleaseRecord>.sortedByPublishedAtDesc(): List<ReleaseRecord> =
    if (size <= 1 || none { it.effectiveTime != null }) this
    else withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<ReleaseRecord>> { it.value.effectiveTime ?: Instant.MIN }
                .thenBy { it.index },
        )
        .map { it.value }

/**
 * 仅对滚动覆盖型 tag 且资产显著更新的条目按真实更新时间插入到合适位置；
 * 普通正式版保持原始相对顺序，避免旧正式版补传附件被误顶到首位。
 */
internal fun List<ReleaseRecord>.promoteUpdatedRollingReleases(): List<ReleaseRecord> {
    if (size <= 1 || none { it.isRollingTag && it.hasUpdatedAssets }) return this
    val (rolling, regular) = partition { it.isRollingTag && it.hasUpdatedAssets }
    val sortedRolling = rolling.sortedByDescending { it.effectiveTime ?: Instant.MIN }
    val result = regular.toMutableList()
    for (item in sortedRolling) {
        val t = item.effectiveTime ?: continue
        val insertIdx = result.indexOfFirst { r -> t > (r.effectiveTime ?: Instant.MIN) }
        if (insertIdx >= 0) result.add(insertIdx, item) else result.add(item)
    }
    return result
}

/** 空仓库后的第一页全部为新增；找不到上次的锚点时，仅能确定最新一项发生了变化。 */
private fun List<String>.newerThan(previous: String?): List<String> {
    if (previous.isNullOrEmpty()) return this
    val index = indexOf(previous)
    return if (index >= 0) take(index) else take(1)
}

/** Bound concurrent repository requests without making fast requests wait for an entire batch. */
internal suspend fun List<TrackedRepo>.forEachSyncRepo(action: suspend (TrackedRepo) -> Unit) = coroutineScope {
    val next = AtomicInteger()
    repeat(minOf(size, 5)) {
        launch {
            while (true) {
                val repo = getOrNull(next.getAndIncrement()) ?: break
                action(repo)
            }
        }
    }
}
