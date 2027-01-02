package io.candy.tick.data

import android.content.Context
import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.model.DownloadedApk
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.util.ApkPicker
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Transient transfer state. The completed file is owned by TrackedRepo.downloadedApk. */
sealed interface RepoDownloadState {
    /** releaseKey=tagName + assetName 双维匹配：防同名资产的失败/进度态跨版本误显示 */
    val releaseKey: String
    val assetName: String

    data class Active(
        override val releaseKey: String,
        override val assetName: String,
        val progress: Float?,
        val fromHeader: Boolean = false, // 头部入口下载：进度只在头部显示，卡片不重复
        val bytesRead: Long = 0L,
        val totalBytes: Long = 0L,
        val verifying: Boolean = false,
        val accelHost: String? = null,
        val showChannel: Boolean = false,
        val channelPending: Boolean = false,
    ) : RepoDownloadState

    /** 下载链路上本地环节的失败：界面按资源出文案，不透出异常原文 */
    enum class LocalFailure { INCOMPLETE, SAVE_FAILED, TARGET_MISMATCH }

    data class Failed(
        override val releaseKey: String,
        override val assetName: String,
        val error: SourceError? = null,
        val local: LocalFailure? = null,
        val fromHeader: Boolean = false,
    ) : RepoDownloadState
}

/** 下载流已结束但长度对不上（传输被截断） */
private class IncompleteDownload : IOException()

/** .part 改名为正式文件失败（目录不可写等） */
private class SaveFailed : IOException()
private class WrongTarget : IOException()

/**
 * 仓库 APK 下载宿主（App 级）：此前下载跑在 DetailViewModel.viewModelScope——离开详情页
 * VM 销毁即中断，弱网下大包静默丢失（design.md:180 承诺的下载连续性）。
 * 状态与协程收口于此：重进详情页按 repoId 重绑进度；下载完成的落库 / 自动关联 / 自动安装
 * 照常发生（与页面生命周期解耦）。
 *
 * 每个下载使用独立文件。完成后再替换记录并清理上一份，失败时保留可安装的旧记录。
 * 同一仓库同时只允许一个下载，代际标识用于丢弃取消后的进度与安装回调。
 */
class RepoDownloadHost(
    private val scope: CoroutineScope,
    private val repository: RepoRepository,
    private val githubApi: GitHubApi,
    private val installManager: InstallManager,
    private val appContext: Context,
    private val isAppVisible: () -> Boolean,
) {

    private val _states = MutableStateFlow<Map<Long, RepoDownloadState>>(emptyMap())
    val states: StateFlow<Map<Long, RepoDownloadState>> = _states.asStateFlow()

    /** 未订阅预览态临时下载记录（仅存内存，文件落在 cache/preview_apks/{repoId}/，不污染订阅库）。 */
    private val _previewDownloads = MutableStateFlow<Map<Long, DownloadedApk>>(emptyMap())
    val previewDownloads: StateFlow<Map<Long, DownloadedApk>> = _previewDownloads.asStateFlow()

    private val _autoLinked = MutableSharedFlow<Pair<Long, String>>(extraBufferCapacity = 8)
    val autoLinked: SharedFlow<Pair<Long, String>> = _autoLinked.asSharedFlow()

    private val jobs = ConcurrentHashMap<Long, Job>()
    private val jobGens = ConcurrentHashMap<Long, Long>()
    private val nextGen = AtomicLong(0)

    fun busyRepoIds(): Set<Long> = buildSet {
        for ((id, job) in jobs) {
            if (job.isActive) add(id)
        }
        for ((id, st) in _states.value) {
            if (st is RepoDownloadState.Active) add(id)
        }
    }

    init {
        // Installation can finish after navigation. One process-wide receiver handles all repos.
        scope.launch(Dispatchers.IO) {
            installManager.packageInstalled.collect { pkg ->
                io.candy.tick.util.runCatchingCancellable {
                    val repos = repository.state.value.repos
                    val matching = repos.mapNotNull { repo ->
                        val record = repo.downloadedApk ?: return@mapNotNull null
                        val matchesPkg = record.packageName == pkg ||
                            (record.packageName == null && repo.linkedPackage == pkg &&
                                ApkPicker.packageExtension(record.displayAssetName)?.let { it != "apk" } == true)
                        if (matchesPkg) repo to record else null
                    }
                    if (matching.isNotEmpty()) {
                        val pm = appContext.packageManager
                        val installed = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
                        if (installed != null) for ((repo, record) in matching) {
                            val id = repo.id
                            val file = File(appContext.filesDir, "apks/$id/${record.fileName}")
                            val archive = runCatching { pm.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
                            val isBundleArchive = ApkPicker.packageExtension(record.displayAssetName)
                                ?.let { it != "apk" } == true
                            val installedMatches = if (archive != null) {
                                archive.packageName == pkg && (
                                    archive.longVersionCode <= installed.longVersionCode ||
                                        (archive.versionName != null && archive.versionName == installed.versionName)
                                    )
                            } else if (isBundleArchive) {
                                io.candy.tick.util.VersionCompare.installedIsUpToDate(record.version, installed.versionName)
                            } else false
                            if (installedMatches) {
                                if (repo.linkedPackage == null && !repo.autoLinkDismissed) {
                                    val label = io.candy.tick.util.labelOf(appContext, pkg) ?: io.candy.tick.util.apkLabelOf(appContext, file)
                                    if (repository.setLinkedPackage(id, pkg, newLabel = label, onlyIfUnlinked = true, expectedDownload = record)) {
                                        _autoLinked.tryEmit(id to (label?.takeIf { it.isNotBlank() } ?: pkg))
                                    }
                                }
                                deleteRecord(id, record)
                            }
                        }
                    }
                    if (repository.state.value.repos.any { it.linkedPackage == pkg }) {
                        Notifications.reconcileRepoNotifications(appContext, repository.state.value)
                    }
                    // 清理已安装完成的未订阅预览临时包
                    val previewMatches = _previewDownloads.value.entries.filter { (_, rec) ->
                        rec.packageName == pkg
                    }
                    for ((id, rec) in previewMatches) {
                        val file = previewApkFile(id, rec.fileName)
                        val installed = runCatching { appContext.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
                        val archive = runCatching { appContext.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
                        val matches = installed != null && (
                            archive == null || (
                                archive.packageName == pkg && (
                                    archive.longVersionCode <= installed.longVersionCode ||
                                        (archive.versionName != null && archive.versionName == installed.versionName)
                                    )
                                )
                            )
                        if (matches) {
                            deletePreviewRecord(id, rec)
                        }
                    }
                }
            }
        }
    }

    private fun previewApkDir(repoId: Long): File =
        File(File(appContext.cacheDir, CacheManager.PREVIEW_APKS_DIR), repoId.toString())

    private fun previewApkFile(repoId: Long, fileName: String): File =
        File(previewApkDir(repoId), fileName)

    private fun deletePreviewRecord(repoId: Long, record: DownloadedApk) {
        _previewDownloads.update { cur -> if (cur[repoId] == record) cur - repoId else cur }
        previewApkFile(repoId, record.fileName).delete()
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        appContext.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        false
    } catch (_: SecurityException) {
        true
    }

    fun download(
        repoId: Long,
        release: ReleaseRecord,
        asset: ApkAsset,
        fromHeader: Boolean = false,
    ) {
        val initialSubscription = repository.state.value.repos.find { it.id == repoId }
        if (fromHeader && initialSubscription == null) return
        val extension = ApkPicker.packageExtension(asset.name) ?: return
        val trackedDir = File(appContext.filesDir, "apks/$repoId")
        val initialDir = if (initialSubscription != null) trackedDir else previewApkDir(repoId)
        val gen: Long
        // Each version/ABI owns its file, even when several releases use the same asset name.
        val fileId = java.util.UUID.randomUUID().toString()
        val dest = File(initialDir, "$fileId.$extension")
        val part = File(initialDir, "$fileId.part")
        val initialTotal = asset.size.coerceAtLeast(0L)
        val accelEnabled = githubApi.isAccelEnabled
        val active = RepoDownloadState.Active(
            releaseKey = release.tagName,
            assetName = asset.name,
            progress = if (initialTotal > 0L) 0f else null,
            fromHeader = fromHeader,
            bytesRead = 0L,
            totalBytes = initialTotal,
            showChannel = accelEnabled,
            channelPending = accelEnabled,
        )
        val job: Job
        synchronized(jobs) {
            if (jobs[repoId]?.isActive == true) return
            gen = nextGen.incrementAndGet()
            jobGens[repoId] = gen
            _states.update { it + (repoId to active) }
            job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                var publishedTrackedFile: String? = null
                var publishedPreviewFile: String? = null
                try {
                    val isPrivate = repository.state.value.snapshots[repoId]?.isPrivate == true
                    githubApi.download(
                        asset = asset,
                        dest = part,
                        isPrivate = isPrivate,
                        onChannel = { host, visible ->
                            _states.update { states ->
                                val cur = states[repoId] as? RepoDownloadState.Active
                                if (jobGens[repoId] == gen && cur != null &&
                                    (cur.accelHost != host || cur.showChannel != visible || cur.channelPending)
                                ) {
                                    states + (repoId to cur.copy(accelHost = host, showChannel = visible, channelPending = false))
                                } else states
                            }
                        },
                    ) { p ->
                        _states.update { states ->
                            val cur = states[repoId] as? RepoDownloadState.Active
                            if (jobGens[repoId] == gen && cur != null) {
                                val effectiveTotal = p.totalBytes.takeIf { it > 0L } ?: cur.totalBytes
                                states + (repoId to cur.copy(
                                    progress = p.fraction,
                                    bytesRead = p.bytesRead,
                                    totalBytes = effectiveTotal,
                                ))
                            } else states
                        }
                    }
                    if (jobGens[repoId] != gen) return@launch
                    _states.update { states ->
                        val cur = states[repoId] as? RepoDownloadState.Active
                        if (jobGens[repoId] == gen && cur != null) {
                            states + (repoId to cur.copy(verifying = true))
                        } else states
                    }
                    if (asset.size > 0 && part.length() != asset.size) throw IncompleteDownload()
                    val expectedHash = asset.sha256?.takeIf { it.isNotBlank() }?.let {
                        io.candy.tick.data.download.ExpectedHash(
                            algorithm = io.candy.tick.data.download.HashAlgorithm.SHA256,
                            hex = it,
                        )
                    }
                    if (expectedHash != null &&
                        io.candy.tick.data.download.ApkVerifier.verifyFileIntegrity(
                            file = part,
                            expectedSize = asset.size,
                            expectedHash = expectedHash,
                        ) != null
                    ) {
                        throw IncompleteDownload()
                    }
                    if (!part.renameTo(dest)) throw SaveFailed()
                    val pkg = if (extension == "apk") {
                        val info = appContext.packageManager.getPackageArchiveInfo(
                            dest.absolutePath,
                            android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES,
                        )
                        val hasSigners = info?.signingInfo?.let { si ->
                            if (si.hasMultipleSigners()) si.apkContentsSigners?.isNotEmpty() == true
                            else si.signingCertificateHistory?.isNotEmpty() == true || si.apkContentsSigners?.isNotEmpty() == true
                        } == true
                        if (!hasSigners) throw IncompleteDownload()
                        info.packageName
                            .takeIf { it.isNotBlank() }
                            ?: throw IncompleteDownload()
                    } else {
                        if (io.candy.tick.data.download.ApkVerifier.verifyPackageBundle(dest, expectedSize = asset.size) != null) {
                            throw IncompleteDownload()
                        }
                        null
                    }
                    // 检查最新订阅态：即便从预览发起下载，若中途点了「+ 订阅」也无缝转正落库不断流
                    val liveSub = repository.state.value.repos.find { it.id == repoId }
                    if (fromHeader && (pkg == null || liveSub == null || liveSub.linkedPackage != pkg)) {
                        throw WrongTarget()
                    }
                    val record = DownloadedApk(
                        fileName = dest.name,
                        version = release.tagName,
                        packageName = pkg,
                        assetName = asset.name,
                        assetUpdatedAt = asset.updatedAt,
                        assetSize = asset.size.takeIf { it > 0L },
                    )
                    if (liveSub != null) {
                        val finalFile = if (dest.parentFile == trackedDir) {
                            dest
                        } else {
                            trackedDir.mkdirs()
                            val moved = File(trackedDir, dest.name)
                            if (!dest.renameTo(moved)) {
                                dest.copyTo(moved, overwrite = true)
                                dest.delete()
                            }
                            moved
                        }
                        publishedTrackedFile = finalFile.name
                        withContext(kotlinx.coroutines.NonCancellable) {
                            val old = repository.replaceDownloadedApk(liveSub, record, requireLinkedPackage = fromHeader) { jobGens[repoId] == gen }
                            old?.let {
                                if (safeName(it.fileName)) File(trackedDir, it.fileName).delete()
                            }
                        }
                        if (jobGens[repoId] != gen) return@launch
                        if (io.candy.tick.util.ApkPicker.apkCandidates(release.apkAssets).size > 1) {
                            repository.setPreferredAssetPattern(repoId, io.candy.tick.util.ApkPicker.variantSignature(asset.name))
                        }
                        val repo = repository.state.value.repos.find { it.id == repoId } ?: return@launch
                        if (repo.downloadedApk?.fileName != finalFile.name) return@launch
                        if (!pkg.isNullOrBlank() && repo.linkedPackage == null && !repo.autoLinkDismissed && isPackageInstalled(pkg)) {
                            val label = io.candy.tick.util.labelOf(appContext, pkg) ?: io.candy.tick.util.apkLabelOf(appContext, finalFile)
                            if (jobGens[repoId] != gen) return@launch
                            if (repository.setLinkedPackage(repoId, pkg, newLabel = label, onlyIfUnlinked = true, expectedDownload = record)) {
                                _autoLinked.tryEmit(repoId to (label?.takeIf { it.isNotBlank() } ?: pkg))
                            }
                        }
                        val completedInBackground = withContext(Dispatchers.Main.immediate) {
                            if (!isAppVisible()) return@withContext true
                            val current = repository.state.value
                            if (current.settings.autoInstallDownload && jobGens[repoId] == gen &&
                                current.repos.any { it.id == repoId && it.downloadedApk == record &&
                                    (!fromHeader || it.linkedPackage == pkg) }
                            ) {
                                installManager.installApk(finalFile, repoId, asset.name)
                            }
                            false
                        }
                        if (completedInBackground && jobGens[repoId] == gen) {
                            Notifications.notifyRepoDownloadReady(appContext, repository.state, repoId, record)
                        }
                    } else {
                        // 未订阅预览态：保存在 cache/preview_apks/{repoId}/ 并记录在内存流，不污染订阅库
                        val prevPreview = _previewDownloads.value[repoId]
                        _previewDownloads.update { it + (repoId to record) }
                        publishedPreviewFile = dest.name
                        if (prevPreview != null && prevPreview.fileName != dest.name) {
                            previewApkFile(repoId, prevPreview.fileName).delete()
                        }
                        if (jobGens[repoId] != gen) return@launch
                        withContext(Dispatchers.Main.immediate) {
                            if (isAppVisible() && repository.state.value.settings.autoInstallDownload && jobGens[repoId] == gen) {
                                installManager.installApk(dest, repoId, asset.name)
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val error = (e as? SourceException)?.error
                    val local = when (e) {
                        is IncompleteDownload -> RepoDownloadState.LocalFailure.INCOMPLETE
                        is SaveFailed -> RepoDownloadState.LocalFailure.SAVE_FAILED
                        is WrongTarget -> RepoDownloadState.LocalFailure.TARGET_MISMATCH
                        else -> null
                    }
                    _states.update { states ->
                        if (jobGens[repoId] != gen) states
                        else states + (repoId to RepoDownloadState.Failed(
                            release.tagName, asset.name, error = error, local = local, fromHeader = fromHeader,
                        ))
                    }
                } finally {
                    _states.update { states ->
                        if (jobGens[repoId] == gen && states[repoId] is RepoDownloadState.Active) states - repoId else states
                    }
                    part.delete()
                    val trackedKept = publishedTrackedFile != null &&
                        repository.state.value.repos.find { it.id == repoId }?.downloadedApk?.fileName == publishedTrackedFile
                    val previewKept = publishedPreviewFile != null &&
                        _previewDownloads.value[repoId]?.fileName == publishedPreviewFile
                    if (!trackedKept && !previewKept) {
                        dest.delete()
                        File(trackedDir, dest.name).delete()
                    }
                }
            }
            jobs[repoId] = job
            job.invokeOnCompletion {
                jobGens.remove(repoId, gen)
                jobs.remove(repoId, job)
            }
        }
        job.start()
    }

    /** 仅取消正在进行的下载任务，保留此前已完成并保留的预览/已下载包。 */
    fun cancel(repoId: Long) {
        synchronized(jobs) {
            if (_states.value[repoId] is RepoDownloadState.Active) {
                jobGens.remove(repoId)
                jobs.remove(repoId)?.cancel()
                _states.update { it - repoId }
            }
        }
    }

    private fun safeName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name

    /** 返回仓库已落盘保留的待安装单个 APK 文件（IO 线程检查，兼容已订阅与未订阅预览临时包，供安装前体检使用）。 */
    suspend fun retainedApkFile(repoId: Long, record: DownloadedApk?): File? = withContext(Dispatchers.IO) {
        if (record == null || !safeName(record.fileName)) return@withContext null
        val tracked = File(appContext.filesDir, "apks/$repoId/${record.fileName}")
        if (tracked.isFile && tracked.name.endsWith(".apk", ignoreCase = true)) return@withContext tracked
        val preview = previewApkFile(repoId, record.fileName)
        preview.takeIf { it.isFile && it.name.endsWith(".apk", ignoreCase = true) }
    }

    suspend fun installRetained(repoId: Long, record: DownloadedApk, fromHeader: Boolean): Boolean {
        if (!safeName(record.fileName)) return false
        val current = repository.state.value.repos.firstOrNull { it.id == repoId }
        if (current != null && current.downloadedApk == record) {
            val file = File(appContext.filesDir, "apks/$repoId/${record.fileName}")
            val pkg = if (fromHeader) withContext(Dispatchers.IO) {
                runCatching { appContext.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.packageName }.getOrNull()
            } else null
            if (!file.isFile || fromHeader && (pkg == null || current.linkedPackage != pkg)) return false
            installManager.installApk(file, repoId, record.displayAssetName)
            return true
        }
        if (!fromHeader && _previewDownloads.value[repoId] == record) {
            val file = previewApkFile(repoId, record.fileName)
            if (!file.isFile) {
                _previewDownloads.update { cur -> if (cur[repoId] == record) cur - repoId else cur }
                return false
            }
            installManager.installApk(file, repoId, record.displayAssetName)
            return true
        }
        return false
    }

    suspend fun deleteRecord(repoId: Long, record: DownloadedApk) {
        if (!safeName(record.fileName)) return
        if (_previewDownloads.value[repoId] == record) {
            withContext(Dispatchers.IO) { deletePreviewRecord(repoId, record) }
            return
        }
        repository.clearDownloadedApkIfMatches(repoId, record)
        val file = File(appContext.filesDir, "apks/$repoId/${record.fileName}")
        withContext(Dispatchers.IO) { file.delete() }
    }

    /** 清理缓存后同步核对内存中的未订阅临时包记录，移除已从磁盘删除的条目。 */
    fun reconcilePreviewDownloads() {
        val snapshot = _previewDownloads.value
        if (snapshot.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val missing = snapshot.filter { (id, rec) ->
                !safeName(rec.fileName) || !previewApkFile(id, rec.fileName).isFile
            }
            if (missing.isNotEmpty()) {
                _previewDownloads.update { cur ->
                    cur.filterNot { (id, rec) -> missing[id] == rec }
                }
            }
        }
    }

    /** 退订 / 删除已下载 / 会话态清理：cancel 在跑的任务 + 摘表 + 清状态（DSH review：退订原路径漏接） */
    fun clear(repoId: Long) {
        synchronized(jobs) { clearLocked(repoId) }
    }

    private fun clearLocked(repoId: Long) {
        jobGens.remove(repoId)
        jobs.remove(repoId)?.cancel()
        _states.update { it - repoId }
        val preview = _previewDownloads.value[repoId]
        if (preview != null) {
            _previewDownloads.update { it - repoId }
            if (safeName(preview.fileName)) {
                scope.launch(Dispatchers.IO) { previewApkFile(repoId, preview.fileName).delete() }
            }
        }
    }
}
