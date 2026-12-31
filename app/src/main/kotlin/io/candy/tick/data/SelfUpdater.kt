package io.candy.tick.data

import android.content.Context
import android.os.Build
import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.model.DownloadedApk
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.Settings
import io.candy.tick.util.ApkPicker
import io.candy.tick.util.VersionCompare
import io.candy.tick.util.installedVersionName
import io.candy.tick.util.forAppLanguage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 自身更新编排（仅指 CandyTick 自身；监控仓库一律手动安装）。
 * 更新源 = 本仓库 Releases；本地版本走 PackageManager versionName（不用 BuildConfig）。
 */
class SelfUpdater(
    private val context: Context,
    private val githubApi: GitHubApi,
    private val installManager: InstallManager,
    private val store: AppStateStore,
    private val scope: CoroutineScope,
    private val isAppVisible: () -> Boolean,
) {

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class NewVersion(
            val tag: String,
            val notes: String?,
            val asset: ApkAsset?,
            val incomparable: Boolean = false, // 无法比较版本：不宣称「有更新」
            val publishedAt: java.time.Instant? = null,
            val isPrerelease: Boolean = false,
        ) : State

        data class Downloading(
            val tag: String,
            val progress: Float?,
            val bytesRead: Long = 0L,
            val totalBytes: Long = 0L,
            val verifying: Boolean = false,
            val accelHost: String? = null,
            val showChannel: Boolean = false,
            val channelPending: Boolean = false,
        ) : State
        data class Downloaded(val tag: String, val file: File) : State
        data class Failed(
            val reason: Reason,
            val tag: String? = null, // DOWNLOAD/INSTALL 失败时携带，供重试与状态复原
            val downloaded: Downloaded? = null, // 上一次完整下载的包，版本可能与本次下载失败的 tag 不同
        ) : State
    }

    /** 供更新浮层在下载中/已下载/失败阶段持续展示的 Release 元数据（不参与 State 等值比较） */
    data class ReleaseMeta(
        val tag: String,
        val notes: String?,
        val sizeBytes: Long?,
        val publishedAt: java.time.Instant?,
        val isPrerelease: Boolean = false,
    )

    /** 本机当前已装版本的更新日志状态（与自身更新检查共用近期 Release 响应，进程内缓存） */
    sealed interface LocalChangelog {
        data object Idle : LocalChangelog
        data object Loading : LocalChangelog
        data class Loaded(
            val tag: String,
            val notes: String,
            val publishedAt: java.time.Instant?,
        ) : LocalChangelog
        data class Empty(val tag: String?) : LocalChangelog
        data class Failed(val error: SourceError) : LocalChangelog
    }

    enum class Reason { NETWORK, RATE_LIMITED, DOWNLOAD, INSTALL }

    private val updateDir = File(context.filesDir, "updates")
    private val operations = Mutex()
    @Volatile private var activeDownloadJob: Job? = null
    /** 本进程内静默安装失败过的 tag：worker 不再对其反复补装（每次失败都会发一次「点击安装」通知） */
    @Volatile private var installFailedTag: String? = null
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _releaseMeta = MutableStateFlow<ReleaseMeta?>(null)
    val releaseMeta: StateFlow<ReleaseMeta?> = _releaseMeta.asStateFlow()
    private val _localChangelog = MutableStateFlow<LocalChangelog>(LocalChangelog.Idle)
    val localChangelog: StateFlow<LocalChangelog> = _localChangelog.asStateFlow()
    private var lastNewVersion: State.NewVersion? = null
    /** 近期发布列表的 ETag 与原始列表缓存：304 时仍按当次 includePrerelease 重新筛选，防止正式版/测试版口径污染 */
    private var releasesEtag: String? = null
    private var cachedReleases: List<ReleaseRecord>? = null
    private var lastCheckedAtMs: Long = 0L

    private fun savedDownload(): State.Downloaded? {
        val saved = store.state.value.downloadedSelfUpdate ?: return null
        if (File(saved.fileName).name != saved.fileName) return null
        val file = File(updateDir, saved.fileName)
        return if (file.isFile) State.Downloaded(saved.version, file) else null
    }

    private suspend fun discardInstalledDownload() {
        val saved = savedDownload() ?: return
        val installed = localVersionName() ?: return
        // Keep the offline installer until the installed version is confirmed to have caught up.
        val comparison = VersionCompare.compare(saved.tag, installed) ?: return
        if (comparison > 0) return
        saved.file.delete()
        store.update { it.copy(downloadedSelfUpdate = null) }
        Notifications.cancelSelfUpdateReady(context)
        _releaseMeta.value = null
        _state.value = State.Idle
    }

    /** true 表示有新版本需要下载，已留存的同版安装包可直接安装。默认仅检测正式版，手动检查传 [includePrerelease]=true。 */
    suspend fun check(
        includePrerelease: Boolean = false,
        allowed: (Settings) -> Boolean = { true },
    ): Boolean {
        val available = checkRelease(includePrerelease = includePrerelease, allowed = allowed) as? State.NewVersion ?: return false
        if (!includePrerelease && available.isPrerelease) return false
        return !available.incomparable && available.asset != null
    }

    /** Report the outcome to the open sheet even when a failed check restores the offline installer. */
    suspend fun recheckDownloaded(
        downloaded: State.Downloaded,
        includePrerelease: Boolean = true,
    ): State? = checkRelease(expected = downloaded, includePrerelease = includePrerelease)

    /**
     * 手动打开「检查更新」浮层时按需加载：
     * - 已有可操作新版/下载中/已下载/下载安装失败态时不打断；
     * - 已有本机日志缓存且处于 UpToDate 时零网络秒开；
     * - 其余场景（首次打开或上次拉取失败）发起一次合并检查并填充本机更新日志。
     */
    suspend fun ensureLoadedForManualOpen(): State? =
        checkRelease(
            includePrerelease = true,
            loadLocalChangelog = true,
            skipIfFreshManualOpen = true,
        )

    /** 手动检查更新（含测试版）：已有本机日志缓存时不清空，未命中前 10 条 Release 时按需补拉本机 tag 日志。 */
    suspend fun manualCheck(): State {
        val result = checkRelease(includePrerelease = true, loadLocalChangelog = true)
        return result ?: _state.value
    }

    private suspend fun checkRelease(
        expected: State.Downloaded? = null,
        includePrerelease: Boolean = false,
        loadLocalChangelog: Boolean = false,
        skipIfFreshManualOpen: Boolean = false,
        allowed: (Settings) -> Boolean = { true },
    ): State? = operations.withLock {
        if (expected != null && _state.value != expected) return@withLock null
        if (skipIfFreshManualOpen) {
            val curState = _state.value
            val curLog = _localChangelog.value
            if (curState is State.NewVersion ||
                curState is State.Downloading ||
                curState is State.Downloaded ||
                (curState is State.Failed && (curState.reason == Reason.DOWNLOAD || curState.reason == Reason.INSTALL))
            ) {
                return@withLock null
            }
            if (curState is State.UpToDate && (curLog is LocalChangelog.Loaded || curLog is LocalChangelog.Empty)) {
                return@withLock curState
            }
        }
        discardInstalledDownload()
        if (!allowed(store.state.value.settings)) return@withLock null
        val previous = _state.value
        val silentBackground = !includePrerelease && expected == null && !loadLocalChangelog
        // 刚在 60 秒内完成过一次有效检查且当前已是最新时，后台静默检查直接复用，避免冷启动打开浮层后重复拉取
        if (silentBackground && previous is State.UpToDate &&
            lastCheckedAtMs > 0L && (System.currentTimeMillis() - lastCheckedAtMs) in 0L until 60_000L
        ) {
            return@withLock previous
        }
        // 后台静默检查不打断正在展示的更新/已下载/已是最新态，避免已打开的浮层按钮突然自动跳成「正在检查…」
        val preserveActive = silentBackground &&
            (previous is State.NewVersion || previous is State.Downloaded || previous is State.UpToDate)
        if (!preserveActive) {
            _state.value = State.Checking
        }
        val shouldMarkLogLoading = loadLocalChangelog &&
            _localChangelog.value !is LocalChangelog.Loaded &&
            _localChangelog.value !is LocalChangelog.Empty
        if (shouldMarkLogLoading) {
            _localChangelog.value = LocalChangelog.Loading
        }
        try {
            var fallbackRateLimit: SourceError? = null
            val etag = if (cachedReleases != null) releasesEtag else null
            val releases = try {
                when (val page = githubApi.selfReleases(APP_OWNER, APP_REPO, etag = etag)) {
                    GitHubApi.SelfReleasesResult.NotModified -> cachedReleases.orEmpty()
                    is GitHubApi.SelfReleasesResult.Page -> {
                        releasesEtag = page.etag
                        cachedReleases = page.releases
                        page.releases
                    }
                }
            } catch (e: SourceException) {
                if (e.error !is SourceError.RateLimited) throw e
                // 限流时走零 Token 的 releases.atom / releases/latest 兜底，不覆盖 API 的 ETag 与列表缓存
                try {
                    githubApi.selfReleasesFromAtom(APP_OWNER, APP_REPO, includePrerelease = includePrerelease)
                        .also { fallbackRateLimit = e.error }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    throw e
                }
            }
            val installed = localVersionName()
            val candidates = if (includePrerelease) releases else releases.filter { !it.prerelease }
            val latest = GitHubApi.pickLatestRelease(candidates)
            val comparison = if (latest != null && installed != null) VersionCompare.compare(latest.tagName, installed) else null
            val localFromReleases = resolveLocalChangelogFromReleases(releases, installed)
            if (latest == null || (comparison != null && comparison <= 0)) {
                val finalLocal = localFromReleases ?: if (
                    loadLocalChangelog &&
                    _localChangelog.value !is LocalChangelog.Loaded &&
                    _localChangelog.value !is LocalChangelog.Empty
                ) {
                    fallbackRateLimit?.let { LocalChangelog.Failed(it) }
                        ?: fetchLocalChangelogByTag(installed)
                } else null
                // 后台只查正式版：未发现更新的正式版时，保留已查到的手动测试版或已下载安装包不覆写
                if (silentBackground && (previous is State.Downloaded || (previous is State.NewVersion && previous.isPrerelease))) {
                    if (finalLocal != null) _localChangelog.value = finalLocal
                    return@withLock State.UpToDate
                }
                lastNewVersion = null
                _releaseMeta.value = null
                // 同步落定本机日志与 UpToDate 状态，消除版本卡右侧「空 → 时间 → 已是最新 · 时间」二次跳变
                if (finalLocal != null) _localChangelog.value = finalLocal
                lastCheckedAtMs = System.currentTimeMillis()
                _state.value = State.UpToDate
                return@withLock State.UpToDate
            }
            if (localFromReleases != null) {
                _localChangelog.value = localFromReleases
            } else if (_localChangelog.value is LocalChangelog.Loading) {
                // 已有新版本可展示：跳过本机旧 tag 回退请求，复位 Loading 避免悬挂
                _localChangelog.value = LocalChangelog.Idle
            }
            val notes = formatReleaseNotes(latest)
            val asset = pickSelfAsset(latest)
            _releaseMeta.value = ReleaseMeta(
                tag = latest.tagName,
                notes = notes,
                sizeBytes = asset?.size?.takeIf { it > 0L },
                publishedAt = latest.publishedAt,
                isPrerelease = latest.prerelease,
            )
            val downloaded = savedDownload()
            if (downloaded?.tag == latest.tagName) {
                _state.value = downloaded
                return@withLock downloaded
            }
            val available = State.NewVersion(
                tag = latest.tagName,
                notes = notes,
                asset = asset,
                incomparable = comparison == null,
                publishedAt = latest.publishedAt,
                isPrerelease = latest.prerelease,
            )
            lastNewVersion = available
            lastCheckedAtMs = System.currentTimeMillis()
            _state.value = available
            available
        } catch (cancelled: CancellationException) {
            _state.value = previous
            if (_localChangelog.value is LocalChangelog.Loading) {
                _localChangelog.value = LocalChangelog.Idle
            }
            throw cancelled
        } catch (e: SourceException) {
            // 限流折成「网络失败」会诱导立刻重试（再吃一次 403），单列出来
            val failure = State.Failed(
                if (e.error is SourceError.RateLimited) Reason.RATE_LIMITED else Reason.NETWORK
            )
            if (!preserveActive) {
                _state.value = savedDownload() ?: failure
            }
            if (_localChangelog.value is LocalChangelog.Loading) {
                _localChangelog.value = LocalChangelog.Failed(e.error)
            }
            failure
        }
    }

    private fun resolveLocalChangelogFromReleases(releases: List<ReleaseRecord>, installed: String?): LocalChangelog? {
        if (installed.isNullOrBlank()) {
            return if (_localChangelog.value !is LocalChangelog.Loaded) LocalChangelog.Empty(null) else null
        }
        val expectedTag = localReleaseTag(installed)
        val matched = releases.firstOrNull { r ->
            VersionCompare.compare(r.tagName, installed) == 0 ||
                (expectedTag != null && r.tagName.equals(expectedTag, ignoreCase = true))
        } ?: return null
        val resolvedTag = matched.tagName.ifBlank { expectedTag ?: installed }
        val notes = formatReleaseNotes(matched, resolvedTag)
        return if (notes.isNullOrEmpty()) {
            LocalChangelog.Empty(resolvedTag)
        } else {
            LocalChangelog.Loaded(resolvedTag, notes, matched.publishedAt)
        }
    }

    private suspend fun fetchLocalChangelogByTag(installed: String?): LocalChangelog {
        val tag = localReleaseTag(installed) ?: return LocalChangelog.Empty(null)
        return try {
            val release = githubApi.releaseByTag(APP_OWNER, APP_REPO, tag)
            val resolvedTag = release.tagName.ifBlank { tag }
            val notes = formatReleaseNotes(release, resolvedTag)
            if (notes.isNullOrEmpty()) {
                LocalChangelog.Empty(resolvedTag)
            } else {
                LocalChangelog.Loaded(resolvedTag, notes, release.publishedAt)
            }
        } catch (e: SourceException) {
            if (e.error is SourceError.NotFound) {
                LocalChangelog.Empty(tag)
            } else {
                LocalChangelog.Failed(e.error)
            }
        }
    }

    private fun localReleaseTag(installed: String?): String? = installed
        ?.substringBefore('+')
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { "v${VersionCompare.displayVersion(it)}" }

    private fun formatReleaseNotes(release: ReleaseRecord, resolvedTag: String = release.tagName): String? {
        val body = release.body.takeIf { it.isNotBlank() }?.let { markdown ->
            val lines = markdown.trimStart().lineSequence()
            if (lines.first().trimStart('#', ' ') == resolvedTag) lines.drop(1).joinToString("\n") else markdown
        }
        return (body?.takeIf { it.isNotBlank() } ?: release.name)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun pickSelfAsset(release: ReleaseRecord): ApkAsset? =
        ApkPicker.pick(release.apkAssets.filter { it.name.endsWith(".apk", true) }, Build.SUPPORTED_ABIS.toList()).first

    /** 只发布完整 APK，取消或失败时保留上一次成功的文件和记录。测试版绝不自动下载。 */
    suspend fun downloadAutomatically(available: State.NewVersion): State.Downloaded? = withContext(Dispatchers.IO) {
        operations.withLock {
            if (!store.state.value.settings.canAutoDownloadUpdate || available.incomparable ||
                available.isPrerelease || _state.value != available
            ) return@withLock null
            downloadLocked(available)
        }
    }

    private suspend fun downloadLocked(available: State.NewVersion): State.Downloaded? {
        val asset = available.asset ?: return null
        val previous = _state.value
        if (previous !is State.NewVersion && !(previous is State.Failed && previous.reason == Reason.DOWNLOAD)) {
            return null
        }
        var part: File? = null
        val job = currentCoroutineContext()[Job]
        activeDownloadJob = job
        return try {
            val initialTotal = asset.size.coerceAtLeast(0L)
            val accelEnabled = githubApi.isAccelEnabled
            _state.value = State.Downloading(
                tag = available.tag,
                progress = if (initialTotal > 0L) 0f else null,
                bytesRead = 0L,
                totalBytes = initialTotal,
                showChannel = accelEnabled,
                channelPending = accelEnabled,
            )
            updateDir.mkdirs()
            val temp = File.createTempFile("update-", ".part", updateDir)
            part = temp
            githubApi.download(
                asset = asset,
                dest = temp,
                onChannel = { host, visible ->
                    val cur = _state.value as? State.Downloading
                    if (cur != null && (cur.accelHost != host || cur.showChannel != visible || cur.channelPending)) {
                        _state.value = cur.copy(accelHost = host, showChannel = visible, channelPending = false)
                    }
                },
            ) { p ->
                val cur = _state.value as? State.Downloading
                val effectiveTotal = p.totalBytes.takeIf { it > 0L } ?: cur?.totalBytes ?: initialTotal
                _state.value = State.Downloading(
                    tag = available.tag,
                    progress = p.fraction,
                    bytesRead = p.bytesRead,
                    totalBytes = effectiveTotal,
                    accelHost = cur?.accelHost,
                    showChannel = cur?.showChannel == true,
                    channelPending = cur?.channelPending == true,
                )
            }
            val doneBytes = temp.length()
            val curState = _state.value as? State.Downloading
            val curTotal = curState?.totalBytes?.takeIf { it > 0L } ?: initialTotal
            _state.value = State.Downloading(
                tag = available.tag,
                progress = if (curTotal > 0L) 1f else null,
                bytesRead = doneBytes,
                totalBytes = curTotal,
                verifying = true,
                accelHost = curState?.accelHost,
                showChannel = curState?.showChannel == true,
            )
            if (asset.size > 0 && temp.length() != asset.size) throw java.io.IOException("Incomplete update")
            // Android 11+ getPackageArchiveInfo 强制要求 .apk 后缀；先落 staging.apk 再校验，通过后原子发布
            val staging = File(updateDir, temp.nameWithoutExtension + ".staging.apk")
            if (!temp.renameTo(staging)) throw java.io.IOException("Unable to stage update")
            part = staging
            val expectedHash = asset.sha256?.takeIf { it.isNotBlank() }?.let {
                io.candy.tick.data.download.ExpectedHash(
                    algorithm = io.candy.tick.data.download.HashAlgorithm.SHA256,
                    hex = it,
                )
            }
            // 自更新必须通过完整包名、哈希、版本升级与签名一致性校验，校验通过后再发布为正式文件
            val verification = io.candy.tick.data.download.ApkVerifier.verifyApk(
                context = context,
                file = staging,
                expectedPackage = context.packageName,
                expectedSize = asset.size,
                expectedHash = expectedHash,
                requireSignatureMatch = true,
                requireInstalled = true,
            )
            if (verification is io.candy.tick.data.download.VerificationResult.Failed) {
                throw java.io.IOException("Invalid update APK: ${verification.reason}")
            }
            val dest = File(updateDir, temp.nameWithoutExtension + ".apk")
            if (!staging.renameTo(dest)) throw java.io.IOException("Unable to publish update")
            part = dest
            val saved = DownloadedApk(dest.name, available.tag, context.packageName, asset.name)
            val downloaded = State.Downloaded(available.tag, dest)
            withContext(NonCancellable) {
                store.update { it.copy(downloadedSelfUpdate = saved) }
                part = null
                _state.value = downloaded
                if (store.saveStatus.value == AppStateStore.SaveStatus.SAVED) {
                    updateDir.listFiles()?.filter { it != dest }?.forEach { it.delete() }
                }
            }
            downloaded
        } catch (cancelled: CancellationException) {
            _state.value = savedDownload() ?: available
            throw cancelled
        } catch (_: Exception) {
            _state.value = State.Failed(Reason.DOWNLOAD, available.tag, savedDownload())
            null
        } finally {
            if (activeDownloadJob === job) activeDownloadJob = null
            part?.delete()
        }
    }

    /** 取消正在进行的自更新安装包下载；协程取消后自动清理临时文件并退回新版可下载态。 */
    fun cancelDownload() {
        activeDownloadJob?.cancel()
    }

    /** A user-initiated transfer survives Activity recreation. Present the installer only while the app is visible. */
    fun requestManualDownload(expected: State) {
        scope.launch(Dispatchers.IO) {
            val downloaded = operations.withLock {
                if (_state.value != expected) return@launch
                val available = lastNewVersion ?: return@launch
                downloadLocked(available) ?: return@launch
            }
            val notifySettings = withContext(Dispatchers.Main.immediate) {
                if (_state.value != downloaded) return@withContext null
                val settings = store.state.value.settings
                if (isAppVisible()) {
                    if (settings.autoInstallDownload) installManager.installApk(downloaded.file)
                    null
                } else if (settings.notificationsEnabled) {
                    settings
                } else {
                    null
                }
            }
            if (notifySettings != null) {
                Notifications.notifySelfUpdateReady(context.forAppLanguage(notifySettings.language), downloaded.tag)
            }
        }
    }

    suspend fun installDownloaded(expected: State) = operations.withLock {
        if (_state.value != expected) return@withLock
        val shown = when (expected) {
            is State.Downloaded -> expected
            is State.Failed -> expected.downloaded
            else -> null
        } ?: return@withLock
        val saved = savedDownload()
        if (saved == shown) {
            installManager.installApk(shown.file)
        } else {
            reconcileDownloadLocked(saved)
        }
    }

    fun observeInstallResults() {
        // Installing this app normally replaces its process. Clear the restored download
        // even when the next launch has automatic update checks disabled.
        scope.launch(Dispatchers.IO) {
            store.awaitLoaded()
            io.candy.tick.util.runCatchingCancellable {
                operations.withLock {
                    discardInstalledDownload()
                    if (_state.value is State.Idle) {
                        savedDownload()?.let { _state.value = it }
                    }
                }
            }
        }
        scope.launch {
            store.awaitLoaded()
            installManager.resultsFor(null).collect { result ->
                io.candy.tick.util.runCatchingCancellable {
                    operations.withLock {
                        when (result) {
                            InstallManager.InstallResult.Success -> {
                                installFailedTag = null
                                discardInstalledDownload()
                            }
                            is InstallManager.InstallResult.Failed -> savedDownload()?.let { saved ->
                                installFailedTag = saved.tag
                                _state.value = State.Failed(Reason.INSTALL, saved.tag, saved)
                                val settings = store.state.value.settings
                                if (settings.notificationsEnabled && !isAppVisible()) {
                                    Notifications.notifySelfUpdateReady(context.forAppLanguage(settings.language), saved.tag)
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    suspend fun clearMissingDownload() = operations.withLock {
        if (savedDownload() == null) reconcileDownloadLocked(null)
    }

    private suspend fun reconcileDownloadLocked(saved: State.Downloaded?) {
        if (saved == null && store.state.value.downloadedSelfUpdate != null) {
            store.update { it.copy(downloadedSelfUpdate = null) }
            Notifications.cancelSelfUpdateReady(context)
        }
        val current = _state.value
        _state.value = when {
            current is State.Failed && current.reason == Reason.DOWNLOAD -> current.copy(downloaded = saved)
            current is State.Downloaded || current is State.Failed && current.reason == Reason.INSTALL ->
                saved ?: lastNewVersion ?: State.Idle
            else -> current
        }
    }

    /** Both enqueue and submission require a known upgrade. Manual downloads may have incomparable tags. */
    fun canAutoInstall(downloaded: State.Downloaded): Boolean {
        val settings = store.state.value.settings
        if (!settings.canAutoDownloadUpdate || !settings.autoInstallDownload || _state.value != downloaded ||
            installFailedTag == downloaded.tag || !downloaded.file.isFile ||
            VersionCompare.isPrerelease(downloaded.tag)
        ) return false
        val installed = localVersionName() ?: return false
        val comparison = VersionCompare.compare(downloaded.tag, installed) ?: return false
        return comparison > 0 && canInstallSilently()
    }

    suspend fun installAutomatically(downloaded: State.Downloaded): Boolean = withContext(Dispatchers.IO) {
        operations.withLock {
            if (!canAutoInstall(downloaded)) return@withLock false
            installManager.submitSelfUpdate(downloaded.file)
        }
    }

    private fun canInstallSilently(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !installManager.canRequestInstalls()) return false
        return runCatching {
            context.packageManager.getInstallSourceInfo(context.packageName)
                .installingPackageName == context.packageName
        }.getOrDefault(false)
    }

    fun localVersionName(): String? = installedVersionName(context, context.packageName)

    companion object {
        // 本仓库 Releases 即更新源（remote 接好后如有出入改这两行）
        const val APP_OWNER = "JeffioZ"
        const val APP_REPO = "candytick"
    }
}
