package io.candy.tick.data.store

import android.content.Context
import android.os.Build
import android.net.ConnectivityManager
import io.candy.tick.data.AppStateStore
import io.candy.tick.data.InstallManager
import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.errorCode
import io.candy.tick.data.download.ApkDownloader
import io.candy.tick.data.download.ApkVerifier
import io.candy.tick.data.download.DownloadKey
import io.candy.tick.data.download.HashAlgorithm
import io.candy.tick.data.download.SignatureVerdict
import io.candy.tick.data.download.VerificationFailure
import io.candy.tick.data.download.VerificationResult
import io.candy.tick.data.model.DownloadedApk
import io.candy.tick.data.model.StoreApkDetails
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.model.StoreSignatureRecord
import io.candy.tick.util.ApkPicker
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class StoreDownloadFailure {
    NETWORK,
    STORE_RESTRICTED,
    METERED_CONFIRMATION,
    VERIFY_HASH,
    VERIFY_ARCHIVE,
    SIGNATURE_MISMATCH,
    INSTALL_FAILED,
    BUNDLE_INSTALLER_REQUIRED,
}

sealed interface StoreTaskState {
    val storeId: String
    val versionName: String? get() = null

    data class Downloading(
        override val storeId: String,
        override val versionName: String,
        val bytesRead: Long,
        val totalBytes: Long,
        val fraction: Float?,
        val resolving: Boolean = false,
    ) : StoreTaskState

    data class Verifying(override val storeId: String, override val versionName: String) : StoreTaskState

    @androidx.compose.runtime.Immutable
    data class ReadyToInstall(
        override val storeId: String,
        override val versionName: String,
        val fileName: String,
        val is32BitWarning: Boolean = false,
        val extraFileNames: List<String> = emptyList(),
        val localCertSha256: String = "",
        val signatureVerified: Boolean = false,
        val versionCode: Long = 0L,
        val checksum: String = "",
    ) : StoreTaskState {
        fun matches(release: StoreReleaseInfo?): Boolean =
            release != null && storeId == release.storeId && versionCode == release.versionCode && release.matchesArtifactChecksum(checksum)
    }

    data class Installing(override val storeId: String, override val versionName: String) : StoreTaskState

    data class Failed(
        override val storeId: String,
        val versionCode: Long,
        val reason: StoreDownloadFailure,
        val error: SourceError? = null,
        val errorCode: String? = null,
    ) : StoreTaskState
}

sealed interface ManualLookupResult {
    data class Found(val release: StoreReleaseInfo) : ManualLookupResult
    data object NotFound : ManualLookupResult
    data class Failed(val errorCode: String? = null) : ManualLookupResult
}

@androidx.compose.runtime.Immutable
sealed interface ManualDownloadState {
    val packageName: String? get() = null
    val storeId: String? get() = null

    data object Idle : ManualDownloadState
    data class Downloading(
        override val packageName: String,
        override val storeId: String,
        val bytesRead: Long,
        val totalBytes: Long,
        val fraction: Float?,
        val resolving: Boolean = false,
    ) : ManualDownloadState
    data class Verifying(
        override val packageName: String,
        override val storeId: String,
    ) : ManualDownloadState
    data class Ready(
        override val packageName: String,
        override val storeId: String,
        val versionName: String,
        val versionCode: Long,
        val displayName: String,
        val files: List<File>,
        val is32BitWarning: Boolean = false,
    ) : ManualDownloadState
    data class Installing(
        override val packageName: String,
        override val storeId: String,
    ) : ManualDownloadState
    data class Identical(
        override val packageName: String,
        override val storeId: String,
    ) : ManualDownloadState
    data class Failed(
        override val packageName: String,
        override val storeId: String,
        val reason: StoreDownloadFailure,
        val errorCode: String? = null,
    ) : ManualDownloadState
}

@androidx.compose.runtime.Immutable
data class ManualBatchState(
    val running: Boolean = false,
    val completed: Int = 0,
    val skipped: Int = 0,
    val total: Int = 0,
    val currentAppName: String = "",
    val currentFraction: Float? = null,
    val currentPhase: String = "", // "resolving" / "downloading" / "verifying" / "installing"
    val results: Map<String, String> = emptyMap(), // packageName -> "done" / "skipped_sig" / "skipped_err" / "skipped_same" / "skipped_cancel"
)

/**
 * 商店 APK 下载与安装宿主（App 级）：
 * - 复用 [ApkDownloader] 与 [ApkVerifier]；
 * - 签名不匹配时自动删包并记录本机证书摘要，后续重装换签名自动失效；
 * - 「全部更新」最多 2 个并发下载，安装严格串行排队并防连点重复入队。
 */
class StoreDownloadHost(
    private val scope: CoroutineScope,
    private val appContext: Context,
    private val stateStore: AppStateStore,
    private val downloader: ApkDownloader,
    private val installManager: InstallManager,
    private val checker: StoreUpdateChecker,
    private val sources: Map<String, StoreSource>,
    private val isAppVisible: () -> Boolean = { true },
    private val isAppResumed: StateFlow<Boolean> = MutableStateFlow(true),
    private val networkMonitor: io.candy.tick.core.network.NetworkMonitor =
        io.candy.tick.core.network.AndroidNetworkMonitor(appContext),
) {
    private val _states = MutableStateFlow<Map<String, StoreTaskState>>(emptyMap())
    val states: StateFlow<Map<String, StoreTaskState>> = _states.asStateFlow()

    private val _manualState = MutableStateFlow<ManualDownloadState>(ManualDownloadState.Idle)
    val manualState: StateFlow<ManualDownloadState> = _manualState.asStateFlow()
    private val _manualBatchState = MutableStateFlow(ManualBatchState())
    val manualBatchState: StateFlow<ManualBatchState> = _manualBatchState.asStateFlow()
    private var manualBatchJob: Job? = null
    private val manualBatchGenSeq = AtomicLong(0L)
    @Volatile
    private var manualBatchActiveGen = 0L
    @Volatile
    private var manualBatchCurrentPkg: String? = null
    private var manualJob: Job? = null
    private val manualGenSeq = AtomicLong(0L)
    @Volatile
    private var manualActiveGen = 0L

    private val jobs = ConcurrentHashMap<String, Job>()
    private val jobGens = ConcurrentHashMap<String, Long>()
    private val genSeq = AtomicLong(0L)
    private val downloadSemaphore = Semaphore(2)
    private val installQueue = Channel<InstallQueueItem>(Channel.UNLIMITED)
    private val queuedInstalls = ConcurrentHashMap.newKeySet<String>()
    private val awaitingPermission = java.util.concurrent.atomic.AtomicReference<Pair<String, StoreTaskState.ReadyToInstall>?>(null)

    private enum class InstallTarget { RECOMMENDED, SELECTED, SELECTED_WHILE_SKIPPED }

    private data class InstallQueueItem(
        val pkg: String,
        val record: DownloadedApk,
        val allowUnknownSignature: Boolean,
        val target: InstallTarget,
    )

    init {
        scope.launch(Dispatchers.IO) {
            stateStore.awaitLoaded()
            reconcileFiles()
        }
        scope.launch(Dispatchers.IO) {
            installManager.packageInstalled.collect { pkg ->
                checker.reconcilePackage(pkg)
                val installed = installedCode(pkg)
                if (installed != null) {
                    _states.update { states ->
                        val failed = states[pkg] as? StoreTaskState.Failed
                        if (failed != null && failed.versionCode <= installed) states - pkg else states
                    }
                }
                reconcileFiles(pkg)
            }
        }
        scope.launch(Dispatchers.IO) {
            for (item in installQueue) {
                try {
                    processInstall(item)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("StoreDownload", "Could not finish installation", e)
                    val details = requireNotNull(item.record.store)
                    showFailure(item.pkg, details.sourceId, details.versionCode, StoreDownloadFailure.INSTALL_FAILED)
                } finally {
                    queuedInstalls.remove(item.pkg)
                    // 兜底：若 processInstall 因并发卸载/记录变更提前退出且状态仍滞留 Installing，同步收敛避免界面卡死
                    _states.update { cur ->
                        if (cur[item.pkg] is StoreTaskState.Installing) {
                            val live = stateStore.state.value.storeState.downloaded[item.pkg]
                            if (live?.store != null) cur + (item.pkg to ready(live)) else cur - item.pkg
                        } else cur
                    }
                }
            }
        }
    }

    fun busyPackages(): Set<String> {
        val out = LinkedHashSet<String>(jobs.keys.size + queuedInstalls.size + 2)
        out.addAll(jobs.keys)
        out.addAll(queuedInstalls)
        val manual = _manualState.value
        if (manual !is ManualDownloadState.Idle &&
            manual !is ManualDownloadState.Failed &&
            manual !is ManualDownloadState.Identical
        ) {
            manual.packageName?.let { out.add(it) }
        }
        manualBatchCurrentPkg?.let { out.add(it) }
        return out
    }

    fun hasActiveManualWork(): Boolean {
        val manual = _manualState.value
        val singleActive = manual is ManualDownloadState.Downloading ||
            manual is ManualDownloadState.Verifying ||
            manual is ManualDownloadState.Installing
        return singleActive || _manualBatchState.value.running
    }

    suspend fun onPackageUninstalled(pkg: String) {
        // 先在锁外做 PackageManager 校验，避免后台卸载广播持有对象锁阻塞主线程点击
        if (!checker.isConfirmedUninstalled(pkg)) return
        val record = synchronized(this) {
            cancel(pkg)
            if (_manualState.value.matchesPackage(pkg)) cancelManualDownload()
            _states.update { it - pkg }
            stateStore.state.value.storeState.downloaded[pkg]
        }
        if (record != null) discard(pkg, record, previousState = null)
    }

    private fun ManualDownloadState.matchesPackage(pkg: String): Boolean = when (this) {
        is ManualDownloadState.Downloading -> packageName == pkg
        is ManualDownloadState.Verifying -> packageName == pkg
        is ManualDownloadState.Ready -> packageName == pkg
        is ManualDownloadState.Installing -> packageName == pkg
        is ManualDownloadState.Failed -> packageName == pkg
        is ManualDownloadState.Identical -> packageName == pkg
        ManualDownloadState.Idle -> false
    }

    private fun installedCode(pkg: String): Long? = runCatching {
        appContext.packageManager.getPackageInfo(pkg, 0).longVersionCode
    }.getOrNull()

    /** 返回指定应用已落盘校验的待安装 APK 文件列表（含 Split APKs，在 IO 线程校验完整性供安装前体检使用）。 */
    suspend fun readyApkFiles(packageName: String, expected: StoreTaskState.ReadyToInstall): List<File> =
        withContext(Dispatchers.IO) {
            val record = stateStore.state.value.storeState.downloaded[packageName] ?: return@withContext emptyList()
            if (record.fileName != expected.fileName) return@withContext emptyList()
            val files = filesFor(packageName, record)
            if (files.isEmpty() || files.any { !it.isFile || !it.name.endsWith(".apk", ignoreCase = true) }) {
                return@withContext emptyList()
            }
            val details = record.store
            if (details != null && !filesIntact(files, details)) return@withContext emptyList()
            files
        }

    private fun filesFor(pkg: String, record: DownloadedApk): List<File> {
        if (record.packageName != pkg || !safeName(pkg) || !safeName(record.fileName)) return emptyList()
        val dir = storeApkDir(pkg)
        val details = record.store
        if (details == null) {
            // Legacy downloads named every split after the base APK's unique file ID.
            val stem = record.fileName.removeSuffix(".apk")
            val splitName = Regex("${Regex.escape(stem)}_split_[0-9]+\\.apk")
            return listOf(File(dir, record.fileName)) + dir.listFiles().orEmpty().filter { it.name.matches(splitName) }
        }
        val names = listOf(record.fileName) + details.splits
        if (names.any { !safeName(it) } || names.size != names.toSet().size) return emptyList()
        return names.map { File(dir, it) }
    }

    private fun safeName(name: String) = name.isNotBlank() && name != "." && name != ".." &&
        '/' !in name && '\\' !in name

    private fun filesIntact(files: List<File>, details: StoreApkDetails): Boolean =
        files.isNotEmpty() && files.size == details.verifiedLengths.size && files.indices.all {
            files[it].isFile && files[it].length() == details.verifiedLengths[it]
        }

    private fun obsoleteLegacyDownload(pkg: String, record: DownloadedApk, installed: Long?): Boolean {
        val base = filesFor(pkg, record).firstOrNull() ?: return true
        if (Files.notExists(base.toPath())) return true
        if (installed == null) return false
        val archive = runCatching { appContext.packageManager.getPackageArchiveInfo(base.absolutePath, 0) }.getOrNull()
        return archive != null && archive.packageName == pkg && archive.longVersionCode <= installed
    }

    private fun ready(record: DownloadedApk): StoreTaskState.ReadyToInstall {
        val details = requireNotNull(record.store)
        return StoreTaskState.ReadyToInstall(details.sourceId, record.version, record.fileName,
            details.warn32Bit, details.splits, details.localCertificate, details.signatureVerified, details.versionCode, details.checksum)
    }

    private fun showFailure(
        pkg: String,
        sourceId: String,
        versionCode: Long,
        reason: StoreDownloadFailure,
        error: SourceError? = null,
        errorCode: String? = null,
    ) {
        _states.update { it + (pkg to StoreTaskState.Failed(sourceId, versionCode, reason, error, errorCode)) }
    }

    suspend fun reconcileFiles(onlyPackage: String? = null) {
        for ((pkg, record) in stateStore.state.value.storeState.downloaded) {
            val previousState = _states.value[pkg]
            if (onlyPackage != null && pkg != onlyPackage || pkg in busyPackages()) continue
            val details = record.store
            val local = installedCode(pkg)
            if (record != stateStore.state.value.storeState.downloaded[pkg] || pkg in busyPackages()) continue
            when {
                details?.sessionId != null -> enqueue(pkg, record)
                local == null && checker.isConfirmedUninstalled(pkg) -> discard(pkg, record, previousState)
                details == null -> if (obsoleteLegacyDownload(pkg, record, local)) discard(pkg, record, previousState)
                !filesIntact(filesFor(pkg, record), details) || local != null && local >= details.versionCode -> discard(pkg, record, previousState)
                local != null -> {
                    // Old index downloads can be identified once from the APK already on disk.
                    val identified = if (details.checksum.isEmpty() && details.sourceId.isIndexStore()) {
                        val hash = try {
                            ApkVerifier.computeFileHash(filesFor(pkg, record).first(), HashAlgorithm.SHA256)
                        } catch (_: java.io.IOException) {
                            continue
                        }
                        record.copy(store = details.copy(checksum = hash)).also { replaceRecord(pkg, record, it) }
                    } else record
                    _states.update { states ->
                        if (states[pkg] is StoreTaskState.Failed || pkg in busyPackages() ||
                            stateStore.state.value.storeState.downloaded[pkg] != identified) states
                        else states + (pkg to ready(identified))
                    }
                }
            }
        }
    }

    private suspend fun processInstall(item: InstallQueueItem) {
        val (pkg, original, allowUnknownSignature, target) = item
        val details = requireNotNull(original.store)
        if (stateStore.state.value.storeState.downloaded[pkg] != original) return
        val files = filesFor(pkg, original)
        val key = DownloadKey.Store(pkg)
        var current = original
        val existingSession = details.sessionId
        _states.update { it + (pkg to StoreTaskState.Installing(details.sourceId, original.version)) }
        val result = if (existingSession != null) {
            installManager.awaitStoreSession(existingSession)
        } else {
            fun canSubmit() = (if (allowUnknownSignature) isAppVisible() else canAutoInstall(details)) &&
                currentTarget(pkg, details.sourceId, details.versionCode, details.checksum, target)
            val local = installedCode(pkg)
            if (!filesIntact(files, details) || local != null && local >= details.versionCode) {
                discard(pkg, original)
                checker.reconcilePackage(pkg)
                return
            }
            if (!canSubmit()) {
                _states.update { it + (pkg to ready(original)) }
                return
            }
            if (local == null) {
                showFailure(pkg, details.sourceId, details.versionCode, StoreDownloadFailure.VERIFY_ARCHIVE)
                return
            }
            val isBundleArchive = files.size == 1 && ApkPicker.packageExtension(original.displayAssetName).let { it != null && it != "apk" }
            if (isBundleArchive) {
                if (ApkVerifier.verifyPackageBundle(files.first()) != null) {
                    showFailure(pkg, details.sourceId, details.versionCode, StoreDownloadFailure.VERIFY_ARCHIVE)
                    return
                }
                if (!allowUnknownSignature) {
                    _states.update { it + (pkg to ready(original)) }
                    return
                }
            } else {
                val verify = ApkVerifier.verifyApk(appContext, files.first(), expectedPackage = pkg,
                    expectedVersionCode = details.versionCode, requireInstalled = true)
                if (verify is VerificationResult.Failed) {
                    val reason = if (verify.reason == VerificationFailure.SIGNATURE_MISMATCH) StoreDownloadFailure.SIGNATURE_MISMATCH
                        else StoreDownloadFailure.VERIFY_ARCHIVE
                    showFailure(pkg, details.sourceId, details.versionCode, reason)
                    return
                }
                if (!allowUnknownSignature && (verify as VerificationResult.Passed).signature != SignatureVerdict.MATCH) {
                    _states.update { it + (pkg to ready(original)) }
                    return
                }
            }
            installManager.installStoreFiles(files, key, displayName = original.displayAssetName) { id ->
                val code = installedCode(pkg)
                val pending = original.copy(store = details.copy(sessionId = id))
                if (code == null || code >= details.versionCode || !canSubmit()) false else {
                    val saved = replaceRecord(pkg, original, pending).saved
                    if (stateStore.state.value.storeState.downloaded[pkg] == pending) current = pending
                    saved && canSubmit()
                }
            }
        }
        if (result == InstallManager.InstallResult.PendingUserAction &&
            installedCode(pkg)?.let { it >= details.versionCode } != true
        ) {
            // 第三方安装器可能由用户装完后直接点「打开」或回桌面而不切回本应用：
            // 并行监听系统 PACKAGE_REPLACED 广播与前台恢复，任意满足即立刻结束等待并删包
            val done = kotlinx.coroutines.CompletableDeferred<Unit>()
            kotlinx.coroutines.coroutineScope {
                val pkgWatch = launch {
                    installManager.packageInstalled.first { it == pkg }
                    done.complete(Unit)
                }
                val resumeWatch = launch {
                    val leftApp = withTimeoutOrNull(4_000L) { isAppResumed.first { !it } } != null
                    if (leftApp) {
                        isAppResumed.first { it }
                    }
                    delay(350L)
                    done.complete(Unit)
                }
                if (installedCode(pkg)?.let { it >= details.versionCode } == true) {
                    done.complete(Unit)
                }
                done.await()
                pkgWatch.cancel()
                resumeWatch.cancel()
            }
        }
        if (stateStore.state.value.storeState.downloaded[pkg] != current) return
        if (result == InstallManager.InstallResult.Success || installedCode(pkg)?.let { it >= details.versionCode } == true) {
            discard(pkg, current)
            checker.reconcilePackage(pkg)
            return
        }
        if (current.store?.sessionId != null && !replaceRecord(pkg, current, original.copy(store = details.copy(sessionId = null))).saved) {
            showFailure(pkg, details.sourceId, details.versionCode, StoreDownloadFailure.INSTALL_FAILED)
            return
        }
        if (result is InstallManager.InstallResult.Failed && result.signatureMismatch) {
            recordSignature(pkg, details.sourceId, "DIFFERENT", details.localCertificate, details.versionCode, details.checksum)
            discard(pkg, stateStore.state.value.storeState.downloaded[pkg] ?: return)
            showFailure(pkg, details.sourceId, details.versionCode, StoreDownloadFailure.SIGNATURE_MISMATCH)
        } else if (result is InstallManager.InstallResult.Failed) {
            val failure = if (result.missingBundleInstaller) StoreDownloadFailure.BUNDLE_INSTALLER_REQUIRED
                else StoreDownloadFailure.INSTALL_FAILED
            showFailure(pkg, details.sourceId, details.versionCode, failure)
        } else if (result == InstallManager.InstallResult.NeedsInstallPermission) {
            val readyState = ready(original)
            _states.update { it + (pkg to readyState) }
            if (allowUnknownSignature && isAppVisible()) {
                val pending = pkg to readyState
                if (awaitingPermission.compareAndSet(null, pending) && !installManager.openInstallPermissionSettings()) {
                    awaitingPermission.compareAndSet(pending, null)
                    showFailure(pkg, details.sourceId, details.versionCode, StoreDownloadFailure.INSTALL_FAILED)
                }
            }
        } else {
            _states.update { it + (pkg to ready(original)) }
        }
    }

    private data class ReplaceOutcome(val applied: Boolean, val saved: Boolean)

    private suspend fun replaceRecord(
        pkg: String,
        expected: DownloadedApk?,
        replacement: DownloadedApk?,
        expectedGen: Long? = null,
    ): ReplaceOutcome {
        var applies = false
        val saved = stateStore.updateAndConfirm { state ->
            val records = state.storeState.downloaded
            if (records[pkg] != expected || (expectedGen != null && !isCurrentGen(pkg, expectedGen))) state else {
                applies = true
                val next = if (replacement == null) records - pkg else records + (pkg to replacement)
                state.copy(storeState = state.storeState.copy(downloaded = next))
            }
        }
        return ReplaceOutcome(applies, applies && saved)
    }

    private suspend fun discard(pkg: String, record: DownloadedApk, previousState: StoreTaskState? = _states.value[pkg]): Long {
        var deletedBytes = 0L
        val outcome = replaceRecord(pkg, record, null)
        if (outcome.applied) {
            filesFor(pkg, record).forEach { file ->
                val size = if (file.isFile) file.length() else 0L
                if (file.delete()) deletedBytes += size
            }
        }
        // Clearing the in-memory task does not depend on a successful disk write.
        if (stateStore.state.value.storeState.downloaded[pkg] != null) return deletedBytes
        val matches = when (previousState) {
            is StoreTaskState.ReadyToInstall -> previousState.fileName == record.fileName
            is StoreTaskState.Failed -> {
                val store = record.store
                store != null &&
                    previousState.storeId == store.sourceId &&
                    previousState.versionCode == store.versionCode
            }
            is StoreTaskState.Installing -> true
            else -> false
        }
        if (matches) _states.update { if (it[pkg] == previousState) it - pkg else it }
        return deletedBytes
    }

    private fun enqueue(
        pkg: String,
        record: DownloadedApk,
        target: InstallTarget = InstallTarget.RECOMMENDED,
        allowUnknownSignature: Boolean = false,
    ): Boolean {
        if (!queuedInstalls.add(pkg)) return false
        if (installQueue.trySend(InstallQueueItem(pkg, record, allowUnknownSignature, target)).isSuccess) return true
        queuedInstalls.remove(pkg)
        return false
    }

    private fun installTarget(pkg: String, version: Long, recommendedOnly: Boolean): InstallTarget = when {
        recommendedOnly -> InstallTarget.RECOMMENDED
        version <= (stateStore.state.value.settings.storePrefs.skippedVersions[pkg] ?: 0L) -> InstallTarget.SELECTED_WHILE_SKIPPED
        else -> InstallTarget.SELECTED
    }

    private fun currentTarget(pkg: String, sourceId: String, version: Long, checksum: String, target: InstallTarget, local: LocalInstalledApp? = null): Boolean {
        val state = stateStore.state.value
        val store = state.storeState
        val prefs = state.settings.storePrefs
        val update = store.updates[pkg] ?: return false
        if (target == InstallTarget.SELECTED && version <= (prefs.skippedVersions[pkg] ?: 0L)) return false
        val current = if (target == InstallTarget.RECOMMENDED) {
            StoreCatalog.confirmedCandidate(update, prefs, store, local)
                ?: StoreCatalog.actionableCandidate(update, prefs, store.signatures, local)
        } else {
            StoreCatalog.eligibleCandidates(update, prefs, local).find { it.storeId == sourceId }
        } ?: return false
        if (current.storeId != sourceId || current.versionCode != version || !current.matchesArtifactChecksum(checksum)) return false
        if (target == InstallTarget.RECOMMENDED) return true
        val record = store.signatures[store.signatureKey(pkg, sourceId)]
        return StoreUpdateChecker.validSignatureVerdict(record, local?.signatureSha256 ?: update.installedCertSha256, current) != SignatureVerdict.DIFFERENT
    }

    @Synchronized
    fun startUpdate(app: LocalInstalledApp, release: StoreReleaseInfo, meteredConfirmed: Boolean = false, recommendedOnly: Boolean = false): Boolean {
        val pkg = app.packageName
        if (!safeName(pkg) || pkg in busyPackages()) return false
        val target = installTarget(pkg, release.versionCode, recommendedOnly)
        if (!currentTarget(pkg, release.storeId, release.versionCode, release.checksum, target, app)) return false
        val retained = stateStore.state.value.storeState.downloaded[pkg]
        if (retained?.store?.let { it.sourceId == release.storeId && it.versionCode == release.versionCode && release.matchesArtifactChecksum(it.checksum) } == true &&
            filesIntact(filesFor(pkg, retained), requireNotNull(retained.store))) {
            val details = requireNotNull(retained.store)
            if (details.sessionId != null) return enqueue(pkg, retained)
            _states.update { it + (pkg to ready(retained)) }
            return canAutoInstall(details) && enqueue(pkg, retained, target)
        }
        if (StoreCatalog.checksFor(stateStore.state.value.storeState, app)[release.storeId]?.confirms(release) != true) return false
        val source = sources[release.storeId] ?: return false
        val gen = genSeq.incrementAndGet()
        jobGens[pkg] = gen
        _states.update { it + (pkg to StoreTaskState.Downloading(release.storeId, release.versionName, 0L, release.sizeBytes, null, resolving = true)) }
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            downloadSemaphore.withPermit { runSingle(app, release, source, gen, meteredConfirmed, target) }
        }
        jobs[pkg] = job
        job.invokeOnCompletion {
            jobs.remove(pkg, job)
            jobGens.remove(pkg, gen)
        }
        return job.start()
    }

    @Synchronized
    fun updateAll(targets: List<Pair<LocalInstalledApp, StoreReleaseInfo>>, meteredConfirmed: Boolean = false): Int {
        if (targets.isEmpty()) return 0
        val batchStates = LinkedHashMap<String, StoreTaskState>(targets.size)
        val jobsToStart = ArrayList<Job>(targets.size)
        var started = 0
        for ((app, release) in targets) {
            val pkg = app.packageName
            if (!safeName(pkg) || pkg in busyPackages() || pkg in batchStates) continue
            val target = installTarget(pkg, release.versionCode, recommendedOnly = true)
            if (!currentTarget(pkg, release.storeId, release.versionCode, release.checksum, target, app)) continue
            val retained = stateStore.state.value.storeState.downloaded[pkg]
            if (retained?.store?.let { it.sourceId == release.storeId && it.versionCode == release.versionCode && release.matchesArtifactChecksum(it.checksum) } == true &&
                filesIntact(filesFor(pkg, retained), requireNotNull(retained.store))) {
                val details = requireNotNull(retained.store)
                if (details.sessionId != null) {
                    if (enqueue(pkg, retained)) started++
                    continue
                }
                if (canAutoInstall(details) && enqueue(pkg, retained, target)) {
                    started++
                } else {
                    batchStates[pkg] = ready(retained)
                }
                continue
            }
            if (StoreCatalog.checksFor(stateStore.state.value.storeState, app)[release.storeId]?.confirms(release) != true) continue
            val source = sources[release.storeId] ?: continue
            val gen = genSeq.incrementAndGet()
            jobGens[pkg] = gen
            batchStates[pkg] = StoreTaskState.Downloading(release.storeId, release.versionName, 0L, release.sizeBytes, null, resolving = true)
            val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                downloadSemaphore.withPermit { runSingle(app, release, source, gen, meteredConfirmed, target) }
            }
            jobs[pkg] = job
            job.invokeOnCompletion {
                jobs.remove(pkg, job)
                jobGens.remove(pkg, gen)
            }
            jobsToStart += job
        }
        // 单次原子提交全部状态，保证多张卡片在同一帧齐步展开，消除逐个发射导致的起跑参差
        if (batchStates.isNotEmpty()) {
            _states.update { it + batchStates }
        }
        for (job in jobsToStart) {
            if (job.start()) started++
        }
        return started
    }

    @Synchronized
    fun installReady(packageName: String, expected: StoreTaskState.ReadyToInstall, requestPermission: Boolean = true): Boolean {
        val record = stateStore.state.value.storeState.downloaded[packageName] ?: return false
        val details = record.store ?: return false
        if (_states.value[packageName] != expected || ready(record) != expected || packageName in busyPackages()) return false
        val target = installTarget(packageName, expected.versionCode, recommendedOnly = !requestPermission)
        if (!currentTarget(packageName, expected.storeId, expected.versionCode, expected.checksum, target)) return false
        if (!filesIntact(filesFor(packageName, record), details)) {
            scope.launch(Dispatchers.IO) { reconcileFiles(packageName) }
            return false
        }
        if (details.splits.isEmpty() || installManager.canRequestInstalls()) {
            if (requestPermission || canAutoInstall(details)) {
                return enqueue(packageName, record, target, allowUnknownSignature = requestPermission)
            }
        } else if (requestPermission && isAppVisible()) {
            val pending = packageName to expected
            if (awaitingPermission.compareAndSet(null, pending) && !installManager.openInstallPermissionSettings()) {
                awaitingPermission.compareAndSet(pending, null)
                showFailure(packageName, details.sourceId, details.versionCode, StoreDownloadFailure.INSTALL_FAILED)
            }
        }
        return false
    }

    fun onResume() {
        installManager.resumeStoreConfirmation()
        val (pkg, expected) = awaitingPermission.getAndSet(null) ?: return
        if (installManager.canRequestInstalls()) installReady(pkg, expected)
    }

    private fun canAutoInstall(details: StoreApkDetails) = !details.warn32Bit && details.signatureVerified &&
        isAppVisible() && stateStore.state.value.settings.autoInstallDownload &&
        (details.splits.isEmpty() || installManager.canRequestInstalls())

    @Synchronized
    fun cancel(packageName: String): Boolean {
        val job = jobs.remove(packageName) ?: return false
        jobGens.remove(packageName)
        job.cancel()
        _states.update { it - packageName }
        return true
    }

    @Synchronized
    fun cancelAll(packages: List<String>): Int {
        if (packages.isEmpty()) return 0
        val cancelled = ArrayList<String>(packages.size)
        for (pkg in packages) {
            val job = jobs.remove(pkg) ?: continue
            jobGens.remove(pkg)
            job.cancel()
            cancelled += pkg
        }
        if (cancelled.isNotEmpty()) {
            _states.update { it - cancelled.toSet() }
        }
        return cancelled.size
    }

    fun clearFailure(packageName: String) {
        if (_states.value[packageName] is StoreTaskState.Failed) {
            _states.update { it - packageName }
        }
    }

    /** 手动删除单个应用的已下载安装包（含 split APK），返回实际释放的字节数。 */
    suspend fun deleteDownloaded(packageName: String): Long = withContext(Dispatchers.IO) {
        if (packageName in busyPackages()) return@withContext 0L
        val record = stateStore.state.value.storeState.downloaded[packageName] ?: return@withContext 0L
        discard(packageName, record)
    }

    /** 清理本机应用更新全部非忙态的已下载安装包（单次原子落盘，避免 N 次全量 fsync），返回总释放字节数。 */
    suspend fun clearAllDownloaded(): Long = withContext(Dispatchers.IO) {
        val removed = LinkedHashMap<String, DownloadedApk>()
        stateStore.updateAndConfirm { st ->
            removed.clear()
            val busy = busyPackages()
            val remaining = LinkedHashMap<String, DownloadedApk>(st.storeState.downloaded.size)
            for ((pkg, rec) in st.storeState.downloaded) {
                if (pkg in busy || rec.store?.sessionId != null) {
                    remaining[pkg] = rec
                } else {
                    removed[pkg] = rec
                }
            }
            if (removed.isEmpty()) st
            else st.copy(storeState = st.storeState.copy(downloaded = remaining))
        }
        if (removed.isEmpty()) return@withContext 0L
        var total = 0L
        for ((pkg, record) in removed) {
            for (file in filesFor(pkg, record)) {
                val len = if (file.isFile) file.length() else 0L
                if (file.delete()) total += len
            }
            io.candy.tick.util.runQuietly { storeApkDir(pkg).delete() }
        }
        _states.update { cur ->
            var updated = cur
            for ((pkg, record) in removed) {
                val st = updated[pkg]
                val matches = when (st) {
                    is StoreTaskState.ReadyToInstall -> st.fileName == record.fileName
                    is StoreTaskState.Failed -> {
                        val store = record.store
                        store != null &&
                            st.storeId == store.sourceId &&
                            st.versionCode == store.versionCode
                    }
                    else -> false
                }
                if (matches) {
                    updated = updated - pkg
                }
            }
            updated
        }
        total
    }

    private fun isCurrentGen(pkg: String, gen: Long): Boolean = jobGens[pkg] == gen

    private fun setStateIfCurrent(pkg: String, gen: Long, state: StoreTaskState): Boolean = synchronized(this) {
        if (!isCurrentGen(pkg, gen)) return false
        _states.update { it + (pkg to state) }
        true
    }

    private fun updateDownloadingIfCurrent(pkg: String, gen: Long, next: StoreTaskState.Downloading) {
        synchronized(this) {
            if (!isCurrentGen(pkg, gen)) return
            _states.update { cur ->
                if (cur[pkg] is StoreTaskState.Downloading) cur + (pkg to next) else cur
            }
        }
    }

    private fun showFailureIfCurrent(
        pkg: String,
        gen: Long,
        sourceId: String,
        versionCode: Long,
        reason: StoreDownloadFailure,
        error: SourceError? = null,
        errorCode: String? = null,
    ) {
        synchronized(this) {
            if (!isCurrentGen(pkg, gen)) return
            showFailure(pkg, sourceId, versionCode, reason, error, errorCode)
        }
    }

    private suspend fun runSingle(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
        source: StoreSource,
        gen: Long,
        meteredConfirmed: Boolean,
        target: InstallTarget,
    ) {
        val pkg = app.packageName
        val dir = storeApkDir(pkg, create = true)
        val fileId = UUID.randomUUID().toString()
        val createdFiles = mutableListOf<File>()
        var dest = File(dir, "$fileId.apk")
        val startedNs = System.nanoTime()
        if (!setStateIfCurrent(pkg, gen, StoreTaskState.Downloading(release.storeId, release.versionName, 0L, release.sizeBytes, null, resolving = true))) {
            return
        }
        var stage = "RESOLVE"
        try {
            val spec = source.resolveDownload(app, release)
            val urlExt = ApkPicker.packageExtension(spec.url.substringBefore('?').substringBefore('#').substringAfterLast('/'))
            val isBundleArchive = spec.extraParts.isEmpty() && urlExt != null && urlExt != "apk"
            val fileExt = if (isBundleArchive) urlExt else "apk"
            dest = File(dir, "$fileId.$fileExt")
            val allTotalBytes = (spec.sizeBytes.coerceAtLeast(0L) + spec.extraParts.sumOf { it.sizeBytes.coerceAtLeast(0L) })
                .takeIf { it > 0L && spec.sizeBytes > 0L && spec.extraParts.all { p -> p.sizeBytes > 0L } }
                ?: if (spec.extraParts.isEmpty()) spec.sizeBytes else 0L
            if (allTotalBytes > 0L) ApkDownloader.checkDiskSpace(dest, allTotalBytes)
            val knownSizes = listOf(spec.exactSizeBytes) + spec.extraParts.map { it.exactSizeBytes }
            val exactTotal = if (knownSizes.all { it != null && it > 0L }) knownSizes.filterNotNull().sum() else null
            val policy = stateStore.state.value.settings.storePrefs.meteredDownloadPolicy
            val metered = !networkMonitor.isUnmetered()
            if (!meteredConfirmed && metered && policy.requiresConfirmation(exactTotal)) {
                showFailureIfCurrent(pkg, gen, release.storeId, release.versionCode, StoreDownloadFailure.METERED_CONFIRMATION)
                return
            }
            var completedBytes = 0L

            suspend fun downloadOne(url: String, target: File, expectedSize: Long) {
                val part = File(dir, "${target.name}.part")
                createdFiles += part
                createdFiles += target
                downloader.download(
                    url = url,
                    dest = part,
                    expectedSize = expectedSize,
                    headers = spec.headers,
                    onProgress = { p ->
                        val read = completedBytes + p.bytesRead
                        val total = if (allTotalBytes > 0L) allTotalBytes else if (spec.extraParts.isEmpty()) p.totalBytes else 0L
                        val frac = if (total > 0L) (read.toFloat() / total).coerceIn(0f, 1f) else null
                        updateDownloadingIfCurrent(
                            pkg,
                            gen,
                            StoreTaskState.Downloading(release.storeId, release.versionName, read, total, frac),
                        )
                    },
                )
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                completedBytes += target.length()
            }

            stage = "DL"
            updateDownloadingIfCurrent(
                pkg,
                gen,
                StoreTaskState.Downloading(
                    release.storeId,
                    release.versionName,
                    0L,
                    allTotalBytes,
                    if (allTotalBytes > 0L) 0f else null,
                    resolving = false,
                ),
            )
            downloadOne(spec.url, dest, spec.exactSizeBytes ?: 0L)
            val extraFiles = mutableListOf<File>()
            stage = "SPLIT"
            spec.extraParts.forEachIndexed { index, extra ->
                val splitDest = File(dir, "${fileId}_split_${index + 1}.apk")
                downloadOne(extra.url, splitDest, extra.exactSizeBytes ?: 0L)
                extraFiles += splitDest
            }

            kotlin.coroutines.coroutineContext.ensureActive()
            if (!setStateIfCurrent(pkg, gen, StoreTaskState.Verifying(release.storeId, release.versionName))) {
                createdFiles.forEach { it.delete() }
                return
            }
            val record = if (isBundleArchive) {
                val bundleFailure = ApkVerifier.verifyPackageBundle(
                    file = dest,
                    expectedSize = spec.exactSizeBytes ?: 0L,
                    expectedHash = spec.expectedHash,
                )
                kotlin.coroutines.coroutineContext.ensureActive()
                if (!isCurrentGen(pkg, gen)) {
                    createdFiles.forEach { it.delete() }
                    return
                }
                if (bundleFailure != null) {
                    createdFiles.forEach { it.delete() }
                    val reason = when (bundleFailure) {
                        VerificationFailure.SIZE_MISMATCH,
                        VerificationFailure.HASH_MISMATCH -> StoreDownloadFailure.VERIFY_HASH
                        else -> StoreDownloadFailure.VERIFY_ARCHIVE
                    }
                    showFailureIfCurrent(pkg, gen, release.storeId, release.versionCode, reason)
                    return
                }
                DownloadedApk(
                    fileName = dest.name,
                    version = release.versionName,
                    packageName = pkg,
                    assetName = "${app.displayName}-${release.versionName}.$fileExt",
                    store = StoreApkDetails(
                        sourceId = release.storeId,
                        versionCode = release.versionCode,
                        splits = emptyList(),
                        localCertificate = app.signatureSha256,
                        warn32Bit = false,
                        verifiedLengths = listOf(dest.length()),
                        signatureVerified = false,
                        checksum = release.checksum,
                    ),
                )
            } else {
                val verify = ApkVerifier.verifyApk(
                    context = appContext,
                    file = dest,
                    expectedPackage = pkg,
                    expectedVersionCode = release.versionCode,
                    requireInstalled = true,
                    expectedSize = spec.exactSizeBytes ?: 0L,
                    expectedHash = spec.expectedHash,
                    requireSignatureMatch = true,
                )
                kotlin.coroutines.coroutineContext.ensureActive()
                if (!isCurrentGen(pkg, gen)) {
                    createdFiles.forEach { it.delete() }
                    return
                }
                if (verify is VerificationResult.Failed) {
                    createdFiles.forEach { it.delete() }
                    val reason = when (verify.reason) {
                        VerificationFailure.SIGNATURE_MISMATCH -> {
                            recordSignature(pkg, release.storeId, "DIFFERENT", app.signatureSha256, release.versionCode, release.checksum)
                            StoreDownloadFailure.SIGNATURE_MISMATCH
                        }
                        VerificationFailure.SIZE_MISMATCH,
                        VerificationFailure.HASH_MISMATCH -> StoreDownloadFailure.VERIFY_HASH
                        else -> StoreDownloadFailure.VERIFY_ARCHIVE
                    }
                    showFailureIfCurrent(pkg, gen, release.storeId, release.versionCode, reason)
                    return
                }
                val passed = verify as VerificationResult.Passed
                val combinedAbis = LinkedHashSet<String>(passed.nativeAbis)
                for (i in extraFiles.indices) {
                    val extra = spec.extraParts[i]
                    val splitVerify = ApkVerifier.verifyApk(
                        context = appContext,
                        file = extraFiles[i],
                        expectedPackage = pkg,
                        expectedSize = extra.exactSizeBytes ?: 0L,
                        expectedHash = extra.expectedHash,
                        requireSignatureMatch = true,
                        requireInstalled = true,
                        allowSameVersion = true,
                        allowZeroVersionCode = true,
                    )
                    if (splitVerify is VerificationResult.Failed) {
                        createdFiles.forEach { it.delete() }
                        val reason = when (splitVerify.reason) {
                            VerificationFailure.SIGNATURE_MISMATCH -> {
                                recordSignature(pkg, release.storeId, "DIFFERENT", app.signatureSha256, release.versionCode, release.checksum)
                                StoreDownloadFailure.SIGNATURE_MISMATCH
                            }
                            VerificationFailure.SIZE_MISMATCH,
                            VerificationFailure.HASH_MISMATCH -> StoreDownloadFailure.VERIFY_HASH
                            else -> StoreDownloadFailure.VERIFY_ARCHIVE
                        }
                        showFailureIfCurrent(pkg, gen, release.storeId, release.versionCode, reason)
                        return
                    }
                    combinedAbis.addAll((splitVerify as VerificationResult.Passed).nativeAbis)
                }

                // 直接复用已验证的 ABI 集合，避免重复打开并扫描主包与全部分包 ZIP
                val is32BitWarning = ApkVerifier.is32BitOnlyOn64Bit(combinedAbis, Build.SUPPORTED_ABIS.toList())

                if (passed.signature == SignatureVerdict.MATCH) {
                    recordSignature(pkg, release.storeId, "MATCH", app.signatureSha256, release.versionCode, release.checksum)
                }
                if (!isCurrentGen(pkg, gen)) {
                    createdFiles.forEach { it.delete() }
                    return
                }
                DownloadedApk(dest.name, release.versionName, pkg, "${app.displayName}-${release.versionName}.apk",
                    store = StoreApkDetails(release.storeId, passed.versionCode, extraFiles.map { it.name }, app.signatureSha256, is32BitWarning,
                        verifiedLengths = (listOf(dest) + extraFiles).map { it.length() },
                        signatureVerified = passed.signature == SignatureVerdict.MATCH, checksum = release.checksum))
            }
            val shouldEnqueue = withContext(kotlinx.coroutines.NonCancellable) {
                val previous = stateStore.state.value.storeState.downloaded[pkg]
                val outcome = replaceRecord(pkg, previous, record, expectedGen = gen)
                if (outcome.applied && previous != null) filesFor(pkg, previous).forEach { it.delete() }
                if (!isCurrentGen(pkg, gen)) {
                    if (outcome.applied) discard(pkg, record)
                    else createdFiles.forEach { it.delete() }
                    return@withContext false
                }
                if (stateStore.state.value.storeState.downloaded[pkg] != record) {
                    if (!outcome.applied) createdFiles.forEach { it.delete() }
                    return@withContext false
                }
                if (!setStateIfCurrent(pkg, gen, ready(record))) {
                    if (outcome.applied) discard(pkg, record)
                    return@withContext false
                }
                outcome.saved && canAutoInstall(requireNotNull(record.store))
            }
            if (shouldEnqueue) {
                enqueue(pkg, record, target)
            }
        } catch (e: CancellationException) {
            if (stateStore.state.value.storeState.downloaded[pkg]?.fileName != dest.name) createdFiles.forEach { it.delete() }
            throw e
        } catch (e: Exception) {
            if (stateStore.state.value.storeState.downloaded[pkg]?.fileName != dest.name) createdFiles.forEach { it.delete() }
            if (isCurrentGen(pkg, gen)) {
                val sourceEx = e as? SourceException
                val err = sourceEx?.error
                val detail = sourceEx?.detailCode?.takeIf { it.isNotBlank() }
                val code = when {
                    detail != null -> "$stage:$detail"
                    err != null -> "$stage:${err.errorCode}"
                    e is StoreResponseException -> "$stage:API ${e.code}"
                    else -> "$stage:${e::class.simpleName ?: "ERR"}"
                }
                val failure = if (detail?.startsWith("MI:CTL(") == true) StoreDownloadFailure.STORE_RESTRICTED else StoreDownloadFailure.NETWORK
                android.util.Log.w("StoreDownloadHost", "Download failed [$pkg/${release.storeId}@${release.versionCode}] $code", e)
                val remainMs = 260L - (System.nanoTime() - startedNs) / 1_000_000L
                if (remainMs > 0L) delay(remainMs)
                showFailureIfCurrent(pkg, gen, release.storeId, release.versionCode, failure, err, code)
            }
        }
    }

    private suspend fun recordSignature(
        packageName: String,
        storeId: String,
        verdict: String,
        localCertSha256: String,
        versionCode: Long,
        checksum: String,
    ) {
        stateStore.update { st ->
            val current = st.storeState.updates[packageName]?.candidates?.find { it.storeId == storeId }
            if (current?.versionCode != versionCode || !current.matchesArtifactChecksum(checksum)) return@update st
            val key = st.storeState.signatureKey(packageName, storeId)
            st.copy(
                storeState = st.storeState.copy(
                    signatures = st.storeState.signatures + (key to StoreSignatureRecord(verdict, localCertSha256, versionCode, checksum)),
                ),
            )
        }
    }

    private fun storeApkDir(packageName: String, create: Boolean = false): File =
        File(appContext.filesDir, "apks/store/$packageName").apply { if (create) mkdirs() }

    private fun manualApkDir(packageName: String, create: Boolean = false): File =
        File(appContext.filesDir, "apks/manual/$packageName").apply { if (create) mkdirs() }

    private fun clearManualDir(packageName: String?) {
        if (packageName.isNullOrBlank() || !safeName(packageName)) return
        try {
            manualApkDir(packageName).deleteRecursively()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun setManualStateIfCurrent(gen: Long, state: ManualDownloadState): Boolean {
        if (manualActiveGen != gen) return false
        _manualState.value = state
        return true
    }

    @Synchronized
    private fun updateManualBatchIfCurrent(
        gen: Long,
        transform: (ManualBatchState) -> ManualBatchState,
    ): Boolean {
        if (manualBatchActiveGen != gen) return false
        _manualBatchState.update(transform)
        return true
    }

    @Synchronized
    fun cancelManualBatch() {
        val prev = _manualBatchState.value
        manualBatchActiveGen = 0L
        manualBatchCurrentPkg = null
        manualBatchJob?.cancel()
        manualBatchJob = null
        _manualBatchState.value = prev.copy(running = false, currentAppName = "", currentFraction = null, currentPhase = "")
    }

    @Synchronized
    fun clearManualBatchResults() {
        if (!_manualBatchState.value.running) {
            _manualBatchState.value = ManualBatchState()
        }
    }

    /** 串行批量下载、校验并调起安装（不写入常规更新状态，校验失败或签名不一致自动跳过）。 */
    @Synchronized
    fun startManualBatch(
        targets: List<Pair<LocalInstalledApp, StoreReleaseInfo>>,
        meteredConfirmed: Boolean = false,
    ) {
        val valid = targets.filter { (app, rel) -> safeName(app.packageName) && rel.versionCode >= app.versionCode }
        if (valid.isEmpty()) return
        cancelManualBatch()
        cancelManualDownload()
        val gen = manualBatchGenSeq.incrementAndGet()
        manualBatchActiveGen = gen
        _manualBatchState.value = ManualBatchState(running = true, total = valid.size)
        manualBatchJob = scope.launch(Dispatchers.IO) {
            val results = mutableMapOf<String, String>()
            var completed = 0
            var skipped = 0
            try {
                for ((app, release) in valid) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    if (manualBatchActiveGen != gen) break
                    val pkg = app.packageName
                    val source = sources[release.storeId]
                    if (source == null) {
                        skipped++
                        results[pkg] = "skipped_err"
                        if (!updateManualBatchIfCurrent(gen) { it.copy(skipped = skipped, results = results.toMap()) }) break
                        continue
                    }
                    manualBatchCurrentPkg = pkg
                    if (!updateManualBatchIfCurrent(gen) {
                            it.copy(
                                completed = completed,
                                skipped = skipped,
                                currentAppName = app.displayName,
                                currentFraction = null,
                                currentPhase = "resolving",
                                results = results.toMap(),
                            )
                        }
                    ) {
                        break
                    }
                    val outcome = runManualBatchItem(app, release, source, gen, meteredConfirmed)
                    if (manualBatchActiveGen != gen) break
                    if (outcome == "done") completed++ else skipped++
                    results[pkg] = outcome
                    if (!updateManualBatchIfCurrent(gen) {
                            it.copy(
                                completed = completed,
                                skipped = skipped,
                                currentFraction = null,
                                results = results.toMap(),
                            )
                        }
                    ) {
                        break
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                synchronized(this@StoreDownloadHost) {
                    if (manualBatchActiveGen == gen) {
                        manualBatchActiveGen = 0L
                        manualBatchCurrentPkg = null
                        manualBatchJob = null
                        _manualBatchState.update {
                            it.copy(running = false, currentAppName = "", currentFraction = null, currentPhase = "")
                        }
                    }
                }
            }
        }
    }

    private fun readInstalledStamp(pkg: String): Pair<Long, Long>? = runCatching {
        val info = appContext.packageManager.getPackageInfo(pkg, 0)
        info.longVersionCode to info.lastUpdateTime
    }.getOrNull()

    /**
     * 等待外部安装器结束；返回 true 表示明确收到了系统 PACKAGE_REPLACED 广播，
     * 返回 false 表示仅切回前台（需结合 versionCode / lastUpdateTime 判断是否真正完成安装）。
     */
    private suspend fun awaitPendingUserInstall(packageName: String): Boolean {
        val installed = kotlinx.coroutines.CompletableDeferred<Boolean>()
        return kotlinx.coroutines.coroutineScope {
            val pkgWatch = launch {
                installManager.packageInstalled.first { it == packageName }
                installed.complete(true)
            }
            val resumeWatch = launch {
                val leftApp = withTimeoutOrNull(3_000L) { isAppResumed.first { !it } } != null
                if (leftApp) isAppResumed.first { it }
                // 安装器刚退回前台时，PACKAGE_REPLACED 广播可能晚到数百毫秒，短宽限接住再判定
                delay(350L)
                installed.complete(false)
            }
            val byBroadcast = installed.await()
            pkgWatch.cancel()
            resumeWatch.cancel()
            byBroadcast
        }
    }

    private suspend fun runManualBatchItem(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
        source: StoreSource,
        gen: Long,
        meteredConfirmed: Boolean,
    ): String {
        val pkg = app.packageName
        val dir = manualApkDir(pkg, create = true)
        val fileId = UUID.randomUUID().toString()
        val createdFiles = mutableListOf<File>()
        try {
            val spec = source.resolveDownload(app, release)
            val knownSizes = listOf(spec.exactSizeBytes) + spec.extraParts.map { it.exactSizeBytes }
            val exactTotal = if (knownSizes.all { it != null && it > 0L }) knownSizes.filterNotNull().sum() else null
            val policy = stateStore.state.value.settings.storePrefs.meteredDownloadPolicy
            if (!meteredConfirmed && !networkMonitor.isUnmetered() && policy.requiresConfirmation(exactTotal)) {
                return "skipped_err"
            }
            val urlExt = ApkPicker.packageExtension(spec.url.substringBefore('?').substringBefore('#').substringAfterLast('/'))
            val isBundleArchive = spec.extraParts.isEmpty() && urlExt != null && urlExt != "apk"
            val fileExt = if (isBundleArchive) urlExt else "apk"
            val dest = File(dir, "$fileId.$fileExt")
            val allTotalBytes = (spec.sizeBytes.coerceAtLeast(0L) + spec.extraParts.sumOf { it.sizeBytes.coerceAtLeast(0L) })
                .takeIf { it > 0L && spec.sizeBytes > 0L && spec.extraParts.all { p -> p.sizeBytes > 0L } }
                ?: if (spec.extraParts.isEmpty()) spec.sizeBytes else 0L
            if (allTotalBytes > 0L) ApkDownloader.checkDiskSpace(dest, allTotalBytes)
            var completedBytes = 0L

            suspend fun downloadOne(url: String, target: File, expectedSize: Long) {
                val part = File(dir, "${target.name}.part")
                createdFiles += part
                createdFiles += target
                downloader.download(
                    url = url,
                    dest = part,
                    expectedSize = expectedSize,
                    headers = spec.headers,
                    onProgress = { p ->
                        val read = completedBytes + p.bytesRead
                        val total = if (allTotalBytes > 0L) allTotalBytes else if (spec.extraParts.isEmpty()) p.totalBytes else 0L
                        val frac = if (total > 0L) (read.toFloat() / total).coerceIn(0f, 1f) else null
                        updateManualBatchIfCurrent(gen) { it.copy(currentFraction = frac, currentPhase = "downloading") }
                    },
                )
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                completedBytes += target.length()
            }

            if (!updateManualBatchIfCurrent(gen) { it.copy(currentPhase = "downloading", currentFraction = 0f) }) {
                return "skipped_cancel"
            }
            downloadOne(spec.url, dest, spec.exactSizeBytes ?: 0L)
            val extraFiles = mutableListOf<File>()
            spec.extraParts.forEachIndexed { idx, extra ->
                val splitDest = File(dir, "${fileId}_split_${idx + 1}.apk")
                downloadOne(extra.url, splitDest, extra.exactSizeBytes ?: 0L)
                extraFiles += splitDest
            }
            kotlin.coroutines.coroutineContext.ensureActive()
            if (!updateManualBatchIfCurrent(gen) { it.copy(currentPhase = "verifying", currentFraction = null) }) {
                return "skipped_cancel"
            }

            if (isBundleArchive) {
                if (ApkVerifier.verifyPackageBundle(dest, spec.exactSizeBytes ?: 0L, spec.expectedHash) != null) {
                    return "skipped_err"
                }
            } else {
                val verify = ApkVerifier.verifyApk(
                    context = appContext,
                    file = dest,
                    expectedPackage = pkg,
                    expectedVersionCode = release.versionCode,
                    requireInstalled = true,
                    expectedSize = spec.exactSizeBytes ?: 0L,
                    expectedHash = spec.expectedHash,
                    requireSignatureMatch = true,
                    allowSameVersion = true,
                )
                if (verify is VerificationResult.Failed) {
                    return if (verify.reason == VerificationFailure.SIGNATURE_MISMATCH) "skipped_sig" else "skipped_err"
                }
                val passed = verify as VerificationResult.Passed
                for (i in extraFiles.indices) {
                    val extra = spec.extraParts[i]
                    val splitVerify = ApkVerifier.verifyApk(
                        context = appContext,
                        file = extraFiles[i],
                        expectedPackage = pkg,
                        expectedSize = extra.exactSizeBytes ?: 0L,
                        expectedHash = extra.expectedHash,
                        requireSignatureMatch = true,
                        requireInstalled = true,
                        allowSameVersion = true,
                        allowZeroVersionCode = true,
                    )
                    if (splitVerify is VerificationResult.Failed) {
                        return if (splitVerify.reason == VerificationFailure.SIGNATURE_MISMATCH) "skipped_sig" else "skipped_err"
                    }
                }
                if (extraFiles.isEmpty() &&
                    ApkVerifier.isIdenticalToInstalled(appContext, dest, pkg, passed.versionCode, passed.versionName)
                ) {
                    return "skipped_same"
                }
            }

            if (!isAppVisible()) {
                return "skipped_err"
            }
            if (!updateManualBatchIfCurrent(gen) { it.copy(currentPhase = "installing", currentFraction = null) }) {
                return "skipped_cancel"
            }
            val beforeStamp = readInstalledStamp(pkg)
            var skippedByBackground = false
            val result = installManager.installStoreFiles(
                files = listOf(dest) + extraFiles,
                key = DownloadKey.Store(pkg),
                displayName = "${app.displayName}-${release.versionName}.$fileExt",
                beforeCommit = {
                    if (manualBatchActiveGen != gen) {
                        false
                    } else if (!isAppVisible()) {
                        skippedByBackground = true
                        false
                    } else {
                        true
                    }
                },
            )
            if (result == InstallManager.InstallResult.PendingUserAction) {
                val byBroadcast = awaitPendingUserInstall(pkg)
                val afterStamp = readInstalledStamp(pkg)
                val confirmedInstalled = byBroadcast || (
                    beforeStamp != null && afterStamp != null &&
                        (afterStamp.first > beforeStamp.first || afterStamp.second > beforeStamp.second)
                    )
                if (confirmedInstalled) {
                    checker.reconcilePackage(pkg)
                    return "done"
                }
                return "skipped_cancel"
            }
            return when (result) {
                InstallManager.InstallResult.Success -> {
                    checker.reconcilePackage(pkg)
                    "done"
                }
                InstallManager.InstallResult.Cancelled -> if (skippedByBackground) "skipped_err" else "skipped_cancel"
                is InstallManager.InstallResult.Failed -> {
                    if (result.signatureMismatch) "skipped_sig" else "skipped_err"
                }
                else -> "skipped_err"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return "skipped_err"
        } finally {
            // 只删除本次任务创建的唯一 UUID 文件并尝试回收空目录，绝不跨代误删新批次同包文件
            createdFiles.forEach { it.delete() }
            dir.delete()
        }
    }

    /**
     * 针对单个商店执行一次全量覆盖查询（只读、不写入 updates / health / 红点）。
     * 直接复用 queryWithCoverage 的分批、并发限流与限流断点能力。
     */
    suspend fun scanStoreCoverage(
        storeId: String,
        apps: List<LocalInstalledApp>,
        startPackage: String? = null,
        confirmedVersions: Map<String, Long> = emptyMap(),
        timeoutMs: Long = 90_000L,
    ): StoreQueryResult = withContext(Dispatchers.IO) {
        val source = sources[storeId]
            ?: return@withContext StoreQueryResult(emptyMap(), apps.mapTo(mutableSetOf()) { it.packageName }, error = "NO_SOURCE")
        val probes = apps.map { it.copy(versionCode = 1L) }
        val probeConfirmed = confirmedVersions.mapValues { 1L }
        source.queryWithCoverage(probes, timeoutMs, startPackage, probeConfirmed)
    }

    /** 查询指定商店的最新安装包（不写入更新列表、不要求高于本机当前版本）。 */
    suspend fun lookupLatest(app: LocalInstalledApp, storeId: String): ManualLookupResult = withContext(Dispatchers.IO) {
        val source = sources[storeId] ?: return@withContext ManualLookupResult.Failed("NO_SOURCE")
        try {
            val result = withContext(StoreRequestBucket(StoreHttp.CooldownBucket.SCAN)) {
                withTimeoutOrNull(35_000L) { source.fetchLatest(app) }
            } ?: return@withContext ManualLookupResult.Failed(SourceError.Timeout.errorCode)
            val release = result.updates[app.packageName]
            when {
                release != null -> ManualLookupResult.Found(release)
                app.packageName in result.unconfirmed -> ManualLookupResult.Failed(result.error)
                else -> ManualLookupResult.NotFound
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val code = when (e) {
                is SourceException -> e.error.errorCode
                is StoreResponseException -> "API ${e.code}"
                is kotlinx.serialization.SerializationException -> "E-DATA"
                else -> e.javaClass.simpleName
            }
            ManualLookupResult.Failed(code)
        }
    }

    @Synchronized
    fun startManualDownload(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
        meteredConfirmed: Boolean,
    ): Boolean {
        val pkg = app.packageName
        if (!safeName(pkg) || release.versionCode < app.versionCode) return false
        val source = sources[release.storeId] ?: return false
        if (_manualBatchState.value.running) cancelManualBatch()
        cancelManualDownload()
        val gen = manualGenSeq.incrementAndGet()
        manualActiveGen = gen
        _manualState.value = ManualDownloadState.Downloading(pkg, release.storeId, 0L, release.sizeBytes, null, resolving = true)
        manualJob = scope.launch(Dispatchers.IO) {
            runManualSingle(app, release, source, gen, meteredConfirmed)
        }
        return true
    }

    @Synchronized
    fun cancelManualDownload() {
        val prevState = _manualState.value
        manualActiveGen = 0L
        manualJob?.cancel()
        manualJob = null
        _manualState.value = ManualDownloadState.Idle
        if (prevState is ManualDownloadState.Ready) {
            val filesToDelete = prevState.files
            val pkgToClean = prevState.packageName
            scope.launch(Dispatchers.IO) {
                filesToDelete.forEach { io.candy.tick.util.runQuietly { it.delete() } }
                io.candy.tick.util.runQuietly { manualApkDir(pkgToClean).delete() }
            }
        }
    }

    @Synchronized
    fun clearManualFailure() {
        val cur = _manualState.value
        if (cur is ManualDownloadState.Failed || cur is ManualDownloadState.Identical) {
            _manualState.value = ManualDownloadState.Idle
        }
    }

    @Synchronized
    fun installManualReady(packageName: String) {
        val ready = _manualState.value as? ManualDownloadState.Ready ?: return
        if (ready.packageName != packageName) return
        val gen = manualGenSeq.incrementAndGet()
        manualActiveGen = gen
        _manualState.value = ManualDownloadState.Installing(ready.packageName, ready.storeId)
        manualJob = scope.launch(Dispatchers.IO) {
            try {
                val beforeStamp = readInstalledStamp(ready.packageName)
                val result = try {
                    installManager.installStoreFiles(
                        files = ready.files,
                        key = DownloadKey.Store(ready.packageName),
                        displayName = ready.displayName,
                        beforeCommit = { manualActiveGen == gen && isAppVisible() },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    InstallManager.InstallResult.Failed(null, false)
                }
                if (manualActiveGen != gen) return@launch
                when (result) {
                    InstallManager.InstallResult.Success -> {
                        ready.files.forEach { it.delete() }
                        clearManualDir(ready.packageName)
                        setManualStateIfCurrent(gen, ManualDownloadState.Idle)
                        checker.reconcilePackage(ready.packageName)
                    }
                    InstallManager.InstallResult.PendingUserAction -> {
                        val byBroadcast = awaitPendingUserInstall(ready.packageName)
                        if (manualActiveGen != gen) return@launch
                        val afterStamp = readInstalledStamp(ready.packageName)
                        val confirmedInstalled = byBroadcast || (
                            beforeStamp != null && afterStamp != null &&
                                (afterStamp.first > beforeStamp.first || afterStamp.second > beforeStamp.second)
                            )
                        if (confirmedInstalled) {
                            ready.files.forEach { it.delete() }
                            clearManualDir(ready.packageName)
                            setManualStateIfCurrent(gen, ManualDownloadState.Idle)
                            checker.reconcilePackage(ready.packageName)
                        } else {
                            // 用户从系统安装器取消返回时保留已下载 APK 与 Ready 状态，方便直接重装
                            setManualStateIfCurrent(gen, ready)
                        }
                    }
                    is InstallManager.InstallResult.Failed -> {
                        val reason = when {
                            result.signatureMismatch -> StoreDownloadFailure.SIGNATURE_MISMATCH
                            result.missingBundleInstaller -> StoreDownloadFailure.BUNDLE_INSTALLER_REQUIRED
                            else -> StoreDownloadFailure.INSTALL_FAILED
                        }
                        if (result.signatureMismatch) {
                            ready.files.forEach { it.delete() }
                            clearManualDir(ready.packageName)
                        }
                        setManualStateIfCurrent(gen, ManualDownloadState.Failed(ready.packageName, ready.storeId, reason))
                    }
                    InstallManager.InstallResult.NeedsInstallPermission -> {
                        setManualStateIfCurrent(gen, ready)
                        if (isAppVisible()) installManager.openInstallPermissionSettings()
                    }
                    else -> setManualStateIfCurrent(gen, ready)
                }
            } catch (e: CancellationException) {
                ready.files.forEach { io.candy.tick.util.runQuietly { it.delete() } }
                io.candy.tick.util.runQuietly { manualApkDir(ready.packageName).delete() }
                throw e
            }
        }
    }

    private suspend fun runManualSingle(
        app: LocalInstalledApp,
        release: StoreReleaseInfo,
        source: StoreSource,
        gen: Long,
        meteredConfirmed: Boolean,
    ) {
        val pkg = app.packageName
        if (manualActiveGen != gen) return
        val dir = manualApkDir(pkg, create = true)
        val fileId = UUID.randomUUID().toString()
        val createdFiles = mutableListOf<File>()
        val startedNs = System.nanoTime()
        var stage = "RESOLVE"
        try {
            val spec = source.resolveDownload(app, release)
            val urlExt = ApkPicker.packageExtension(spec.url.substringBefore('?').substringBefore('#').substringAfterLast('/'))
            val isBundleArchive = spec.extraParts.isEmpty() && urlExt != null && urlExt != "apk"
            val fileExt = if (isBundleArchive) urlExt else "apk"
            val dest = File(dir, "$fileId.$fileExt")
            val allTotalBytes = (spec.sizeBytes.coerceAtLeast(0L) + spec.extraParts.sumOf { it.sizeBytes.coerceAtLeast(0L) })
                .takeIf { it > 0L && spec.sizeBytes > 0L && spec.extraParts.all { p -> p.sizeBytes > 0L } }
                ?: if (spec.extraParts.isEmpty()) spec.sizeBytes else 0L
            if (allTotalBytes > 0L) ApkDownloader.checkDiskSpace(dest, allTotalBytes)
            val knownSizes = listOf(spec.exactSizeBytes) + spec.extraParts.map { it.exactSizeBytes }
            val exactTotal = if (knownSizes.all { it != null && it > 0L }) knownSizes.filterNotNull().sum() else null
            val policy = stateStore.state.value.settings.storePrefs.meteredDownloadPolicy
            if (!meteredConfirmed && !networkMonitor.isUnmetered() && policy.requiresConfirmation(exactTotal)) {
                setManualStateIfCurrent(gen, ManualDownloadState.Failed(pkg, release.storeId, StoreDownloadFailure.METERED_CONFIRMATION))
                return
            }
            var completedBytes = 0L
            suspend fun downloadOne(url: String, target: File, expectedSize: Long) {
                val part = File(dir, "${target.name}.part")
                createdFiles += part
                createdFiles += target
                downloader.download(
                    url = url,
                    dest = part,
                    expectedSize = expectedSize,
                    headers = spec.headers,
                    onProgress = { p ->
                        val read = completedBytes + p.bytesRead
                        val total = if (allTotalBytes > 0L) allTotalBytes else if (spec.extraParts.isEmpty()) p.totalBytes else 0L
                        val frac = if (total > 0L) (read.toFloat() / total).coerceIn(0f, 1f) else null
                        setManualStateIfCurrent(gen, ManualDownloadState.Downloading(pkg, release.storeId, read, total, frac))
                    },
                )
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                completedBytes += target.length()
            }

            stage = "DL"
            if (!setManualStateIfCurrent(gen, ManualDownloadState.Downloading(pkg, release.storeId, 0L, allTotalBytes, if (allTotalBytes > 0L) 0f else null))) {
                return
            }
            downloadOne(spec.url, dest, spec.exactSizeBytes ?: 0L)
            val extraFiles = mutableListOf<File>()
            stage = "SPLIT"
            spec.extraParts.forEachIndexed { index, extra ->
                val splitDest = File(dir, "${fileId}_split_${index + 1}.apk")
                downloadOne(extra.url, splitDest, extra.exactSizeBytes ?: 0L)
                extraFiles += splitDest
            }
            kotlin.coroutines.coroutineContext.ensureActive()
            if (!setManualStateIfCurrent(gen, ManualDownloadState.Verifying(pkg, release.storeId))) {
                createdFiles.forEach { it.delete() }
                dir.delete()
                return
            }

            var is32BitWarning = false
            if (isBundleArchive) {
                val bundleFailure = ApkVerifier.verifyPackageBundle(dest, spec.exactSizeBytes ?: 0L, spec.expectedHash)
                if (bundleFailure != null) {
                    createdFiles.forEach { it.delete() }
                    dir.delete()
                    val reason = when (bundleFailure) {
                        VerificationFailure.SIZE_MISMATCH,
                        VerificationFailure.HASH_MISMATCH -> StoreDownloadFailure.VERIFY_HASH
                        else -> StoreDownloadFailure.VERIFY_ARCHIVE
                    }
                    setManualStateIfCurrent(gen, ManualDownloadState.Failed(pkg, release.storeId, reason))
                    return
                }
            } else {
                val verify = ApkVerifier.verifyApk(
                    context = appContext,
                    file = dest,
                    expectedPackage = pkg,
                    expectedVersionCode = release.versionCode,
                    requireInstalled = true,
                    expectedSize = spec.exactSizeBytes ?: 0L,
                    expectedHash = spec.expectedHash,
                    requireSignatureMatch = true,
                    allowSameVersion = true,
                )
                if (verify is VerificationResult.Failed) {
                    android.util.Log.w("StoreDownloadHost", "Manual verify failed [$pkg/${release.storeId}@${release.versionCode}]: ${verify.reason}")
                    createdFiles.forEach { it.delete() }
                    dir.delete()
                    val reason = when (verify.reason) {
                        VerificationFailure.SIGNATURE_MISMATCH -> StoreDownloadFailure.SIGNATURE_MISMATCH
                        VerificationFailure.SIZE_MISMATCH,
                        VerificationFailure.HASH_MISMATCH -> StoreDownloadFailure.VERIFY_HASH
                        else -> StoreDownloadFailure.VERIFY_ARCHIVE
                    }
                    setManualStateIfCurrent(gen, ManualDownloadState.Failed(pkg, release.storeId, reason))
                    return
                }
                val passed = verify as VerificationResult.Passed
                val combinedAbis = LinkedHashSet<String>(passed.nativeAbis)
                for (i in extraFiles.indices) {
                    val extra = spec.extraParts[i]
                    val splitVerify = ApkVerifier.verifyApk(
                        context = appContext,
                        file = extraFiles[i],
                        expectedPackage = pkg,
                        expectedSize = extra.exactSizeBytes ?: 0L,
                        expectedHash = extra.expectedHash,
                        requireSignatureMatch = true,
                        requireInstalled = true,
                        allowSameVersion = true,
                        allowZeroVersionCode = true,
                    )
                    if (splitVerify is VerificationResult.Failed) {
                        createdFiles.forEach { it.delete() }
                        dir.delete()
                        val reason = when (splitVerify.reason) {
                            VerificationFailure.SIGNATURE_MISMATCH -> StoreDownloadFailure.SIGNATURE_MISMATCH
                            VerificationFailure.SIZE_MISMATCH,
                            VerificationFailure.HASH_MISMATCH -> StoreDownloadFailure.VERIFY_HASH
                            else -> StoreDownloadFailure.VERIFY_ARCHIVE
                        }
                        setManualStateIfCurrent(gen, ManualDownloadState.Failed(pkg, release.storeId, reason))
                        return
                    }
                    combinedAbis.addAll((splitVerify as VerificationResult.Passed).nativeAbis)
                }
                if (extraFiles.isEmpty() &&
                    ApkVerifier.isIdenticalToInstalled(appContext, dest, pkg, passed.versionCode, passed.versionName)
                ) {
                    createdFiles.forEach { it.delete() }
                    dir.delete()
                    setManualStateIfCurrent(gen, ManualDownloadState.Identical(pkg, release.storeId))
                    return
                }
                is32BitWarning = ApkVerifier.is32BitOnlyOn64Bit(combinedAbis, Build.SUPPORTED_ABIS.toList())
            }
            val readyFiles = listOf(dest) + extraFiles
            val ready = ManualDownloadState.Ready(
                packageName = pkg,
                storeId = release.storeId,
                versionName = release.versionName,
                versionCode = release.versionCode,
                displayName = "${app.displayName}-${release.versionName}.$fileExt",
                files = readyFiles,
                is32BitWarning = is32BitWarning,
            )
            if (!setManualStateIfCurrent(gen, ready)) {
                createdFiles.forEach { it.delete() }
                dir.delete()
                return
            }
            // 清理同目录遗留的旧版本临时文件（不影响本次 Ready 文件）
            val keepNames = readyFiles.mapTo(hashSetOf()) { it.name }
            dir.listFiles()?.forEach { old -> if (old.isFile && old.name !in keepNames) old.delete() }
        } catch (e: CancellationException) {
            createdFiles.forEach { it.delete() }
            dir.delete()
            throw e
        } catch (e: Exception) {
            createdFiles.forEach { it.delete() }
            dir.delete()
            if (manualActiveGen == gen) {
                val sourceEx = e as? SourceException
                val detail = sourceEx?.detailCode?.takeIf { it.isNotBlank() }
                val code = when {
                    detail != null -> "$stage:$detail"
                    sourceEx?.error != null -> "$stage:${sourceEx.error.errorCode}"
                    e is StoreResponseException -> "$stage:API ${e.code}"
                    else -> "$stage:${e::class.simpleName ?: "ERR"}"
                }
                val failure = if (detail?.startsWith("MI:CTL(") == true) StoreDownloadFailure.STORE_RESTRICTED else StoreDownloadFailure.NETWORK
                val remainMs = 260L - (System.nanoTime() - startedNs) / 1_000_000L
                if (remainMs > 0L) delay(remainMs)
                setManualStateIfCurrent(gen, ManualDownloadState.Failed(pkg, release.storeId, failure, code))
            }
        }
    }
}
