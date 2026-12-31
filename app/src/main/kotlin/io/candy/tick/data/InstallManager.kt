package io.candy.tick.data

import io.candy.tick.util.runQuietly
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.ContextCompat
import io.candy.tick.R
import io.candy.tick.data.download.DownloadKey
import io.candy.tick.data.download.PackageBundleExtractor
import io.candy.tick.util.ApkPicker
import io.candy.tick.util.forAppLanguage
import io.candy.tick.util.openAppSettings
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * PackageInstaller 封装：仓库手动安装 + 自身更新共用。
 * 安装结果经广播回传，以 SharedFlow 暴露给 UI / Worker。
 */
class InstallManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isAppVisible: () -> Boolean = { true },
    private val languageProvider: () -> String = { "" },
) {
    private fun localizedString(@androidx.annotation.StringRes resId: Int): String =
        context.forAppLanguage(languageProvider()).getString(resId)

    sealed interface InstallResult {
        data object Success : InstallResult
        data object PendingUserAction : InstallResult // 系统确认界面已拉起
        data object Cancelled : InstallResult // 用户在系统确认页取消（不是失败，不出错误胶囊）
        data object NeedsInstallPermission : InstallResult // 未授予「安装未知应用」，已带去系统设置
        data class Failed(
            val message: String?,
            val signatureMismatch: Boolean,
            val statusCode: Int? = null,
            val missingBundleInstaller: Boolean = false,
        ) : InstallResult
    }

    private data class Event(val key: DownloadKey, val result: InstallResult)
    private val results = MutableSharedFlow<Event>(extraBufferCapacity = 16)
    private val storeSessions = ConcurrentHashMap<Int, CompletableDeferred<InstallResult>>()
    private val pendingConfirmations = ConcurrentHashMap<Int, Intent>()

    fun resultsFor(key: DownloadKey): Flow<InstallResult> =
        results.mapNotNull { event -> event.result.takeIf { event.key == key } }

    fun resultsFor(repoId: Long?): Flow<InstallResult> =
        resultsFor(DownloadKey.fromRepoId(repoId))

    /** 系统装包事件（PACKAGE_REPLACED/ADDED 的包名）：装后清理的唯一事实源 */
    private val _packageInstalled = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)
    val packageInstalled: kotlinx.coroutines.flow.SharedFlow<String> = _packageInstalled
    private val _packageRemoved = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val packageRemoved: SharedFlow<String> = _packageRemoved

    init {
        // 动态注册无需权限：系统装完任何包都会播（含三方安装器走 ACTION_VIEW 的路径）——
        // 装完瞬间即事件，不依赖回前台轮询或版本比较推断
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_PACKAGE_REPLACED)
            addAction(android.content.Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            // package: scheme 广播不带 MIME type——addDataType 会全部漏收（经典坑）
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val pkg = intent.data?.schemeSpecificPart ?: return
                    if (intent.action == Intent.ACTION_PACKAGE_REMOVED) {
                        if (Build.VERSION.SDK_INT >= 35 && intent.getBooleanExtra(Intent.EXTRA_ARCHIVAL, false)) return
                        if (!intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) _packageRemoved.tryEmit(pkg)
                    } else _packageInstalled.tryEmit(pkg)
                }
            },
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    internal fun handleInstallResult(ctx: Context, intent: Intent) {
        val key = readDownloadKey(intent)
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val result = when (status) {
            PackageInstaller.STATUS_SUCCESS -> InstallResult.Success
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (intent.getBooleanExtra(EXTRA_SILENT_SELF, false)) {
                    if (sessionId >= 0) runQuietly { ctx.packageManager.packageInstaller.abandonSession(sessionId) }
                    results.tryEmit(Event(DownloadKey.SelfUpdate, InstallResult.Failed(null, false)))
                    return
                }
                // API 33+ 用类型安全版，29-32 用 deprecated 版（不加会 NoSuchMethodError）
                val confirm = if (android.os.Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (!isAppVisible()) {
                    val abandoned = sessionId >= 0 && runCatching {
                        ctx.packageManager.packageInstaller.abandonSession(sessionId)
                    }.isSuccess
                    if (key is DownloadKey.Store && !abandoned && confirm != null && sessionId >= 0) {
                        pendingConfirmations[sessionId] = confirm
                        InstallResult.PendingUserAction
                    } else InstallResult.Cancelled
                } else if (confirm != null && runCatching {
                        ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.isSuccess
                ) {
                    InstallResult.PendingUserAction
                } else {
                    if (sessionId >= 0) runQuietly { ctx.packageManager.packageInstaller.abandonSession(sessionId) }
                    InstallResult.Failed(null, false)
                }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallResult.Cancelled
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                DiagnosticLog.record("Install", "PackageInstaller failed (status=$status): ${message.orEmpty()}", "INST-$status")
                // INSTALL_FAILED_UPDATE_INCOMPATIBLE（签名不匹配：常见于 F-Droid 与 GitHub 渠道混装）
                InstallResult.Failed(
                    message = message,
                    signatureMismatch = message?.contains("UPDATE_INCOMPATIBLE") == true,
                    statusCode = status,
                )
            }
        }
        if (key is DownloadKey.Store && sessionId >= 0 && result != InstallResult.PendingUserAction) {
            pendingConfirmations.remove(sessionId)
            storeSessions.computeIfAbsent(sessionId) { CompletableDeferred() }.complete(result)
            if (storeSessions.size > 16) {
                storeSessions.entries.removeIf { it.key != sessionId && it.value.isCompleted }
            }
        } else results.tryEmit(Event(key, result))
    }

    private val activeSessionIds = ConcurrentHashMap.newKeySet<Int>()

    private val initSweepJob = scope.launch(Dispatchers.IO) {
        runQuietly {
            val installer = context.packageManager.packageInstaller
            for (info in installer.mySessions) {
                if (!info.isCommitted && info.sessionId >= 0 && info.sessionId !in activeSessionIds) {
                    runQuietly { installer.abandonSession(info.sessionId) }
                }
            }
        }
    }

    /** 是否已授予「安装未知应用」 */
    fun canRequestInstalls(): Boolean = runCatching {
        context.packageManager.canRequestPackageInstalls()
    }.getOrDefault(false)

    /** 打开本应用的「安装未知应用」系统授权页 */
    fun openInstallPermissionSettings(): Boolean = context.openAppSettings(
        Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            android.net.Uri.fromParts("package", context.packageName, null),
        ),
    )

    /**
     * 仓库 APK 安装入口：标准 APK 走 ACTION_VIEW + content URI 以便第三方安装器接管，
     * 失败时回退系统 PackageInstaller；分包归档（.apks/.xapk/.apkm）直接本地安全解包走原生多 APK 会话。
     */
    fun installApk(file: File, repoId: Long? = null, displayName: String = file.name) =
        installApk(file, DownloadKey.fromRepoId(repoId), displayName)

    private val activeManualInstalls = ConcurrentHashMap.newKeySet<DownloadKey>()

    fun installApk(file: File, key: DownloadKey, displayName: String = file.name) {
        // Older downloads may have a generated .apk filename even for a split archive.
        val extension = ApkPicker.packageExtension(displayName) ?: file.extension.lowercase()
        val isApk = extension == "apk"
        if (isApk) {
            if (launchActionView(file, displayName, isApk = true)) {
                // 安装流程已交外部接管（第三方或系统安装器 UI），结果不再回调本应用
                results.tryEmit(Event(key, InstallResult.PendingUserAction))
                return
            }
            if (!activeManualInstalls.add(key)) return
            scope.launch(Dispatchers.IO) {
                try {
                    submitFiles(listOf(file), key, false, beforeCommit = { true }) { results.tryEmit(Event(key, it)) }
                } finally {
                    activeManualInstalls.remove(key)
                }
            }
        } else {
            if (!activeManualInstalls.add(key)) return
            // 分包归档（.apks/.xapk/.apkm）直接本地安全解包并复用 PackageInstaller 多 APK 会话原生安装
            scope.launch(Dispatchers.IO) {
                try {
                    installBundleNatively(file, key, beforeCommit = { true }) { results.tryEmit(Event(key, it)) }
                } finally {
                    activeManualInstalls.remove(key)
                }
            }
        }
    }

    private suspend fun installBundleNatively(
        file: File,
        key: DownloadKey,
        beforeCommit: suspend (Int) -> Boolean,
        onFailure: (InstallResult) -> Unit,
    ): Int? {
        val tempDir = File(context.cacheDir, "bundle-install-${java.util.UUID.randomUUID()}")
        val job = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
        return try {
            val extracted = PackageBundleExtractor.extract(
                bundleFile = file,
                outputDir = tempDir,
                supportedAbis = Build.SUPPORTED_ABIS.toList(),
                isCancelled = { job?.isActive == false },
            )
            kotlin.coroutines.coroutineContext.ensureActive()
            if (extracted.isNullOrEmpty()) {
                DiagnosticLog.record("Install", "Bundle unpack failed for ${file.name}", "E-BUNDLE")
                onFailure(
                    InstallResult.Failed(
                        message = localizedString(R.string.bundle_installer_required),
                        signatureMismatch = false,
                        missingBundleInstaller = true,
                    ),
                )
                null
            } else {
                if (key is DownloadKey.Store) {
                    val baseVerify = io.candy.tick.data.download.ApkVerifier.verifyApk(
                        context = context,
                        file = extracted.first(),
                        expectedPackage = key.packageName,
                        requireSignatureMatch = true,
                        requireInstalled = true,
                        allowSameVersion = true,
                    )
                    if (baseVerify is io.candy.tick.data.download.VerificationResult.Failed) {
                        val sigMismatch = baseVerify.reason == io.candy.tick.data.download.VerificationFailure.SIGNATURE_MISMATCH
                        onFailure(InstallResult.Failed(message = null, signatureMismatch = sigMismatch))
                        return null
                    }
                    for (split in extracted.drop(1)) {
                        val splitVerify = io.candy.tick.data.download.ApkVerifier.verifyApk(
                            context = context,
                            file = split,
                            expectedPackage = key.packageName,
                            requireSignatureMatch = true,
                            requireInstalled = true,
                            allowSameVersion = true,
                            allowZeroVersionCode = true,
                        )
                        if (splitVerify is io.candy.tick.data.download.VerificationResult.Failed) {
                            val sigMismatch = splitVerify.reason == io.candy.tick.data.download.VerificationFailure.SIGNATURE_MISMATCH
                            onFailure(InstallResult.Failed(message = null, signatureMismatch = sigMismatch))
                            return null
                        }
                    }
                }
                submitFiles(extracted, key, false, beforeCommit, onFailure)
            }
        } finally {
            runQuietly { tempDir.deleteRecursively() }
        }
    }

    private fun launchActionView(file: File, displayName: String, isApk: Boolean): Boolean {
        val safeDisplayName = displayName.replace('/', '_').replace('\\', '_')
            .let { File(it).name }
            .ifBlank { file.name }
        val uri = runCatching {
            androidx.core.content.FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file, safeDisplayName,
            )
        }.getOrNull() ?: return false
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, if (isApk) "application/vnd.android.package-archive" else "application/octet-stream")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(view) }.isSuccess
    }

    /** Keeps the worker alive until PackageInstaller accepts (or rejects) the commit. */
    suspend fun submitSelfUpdate(file: File): Boolean =
        submitFiles(listOf(file), DownloadKey.SelfUpdate, true, beforeCommit = { true }) {
            results.tryEmit(Event(DownloadKey.SelfUpdate, it))
        } != null

    suspend fun installStoreFiles(
        files: List<File>,
        key: DownloadKey.Store,
        displayName: String = files.firstOrNull()?.name.orEmpty(),
        beforeCommit: suspend (Int) -> Boolean,
    ): InstallResult {
        if (files.size == 1) {
            val file = files.first()
            val name = displayName.ifBlank { file.name }
            val extension = ApkPicker.packageExtension(name) ?: file.extension.lowercase()
            val isApk = extension == "apk"
            if (isApk) {
                val singleResult = withContext(Dispatchers.Main.immediate) {
                    if (!isAppVisible()) return@withContext InstallResult.Cancelled
                    if (launchActionView(file, name, isApk = true)) {
                        InstallResult.PendingUserAction
                    } else null
                }
                if (singleResult != null) return singleResult
            } else {
                var immediate: InstallResult = InstallResult.Failed(null, false)
                val id = installBundleNatively(file, key, beforeCommit) { immediate = it } ?: return immediate
                return awaitStoreSession(id, recovering = false)
            }
        }
        var immediate: InstallResult = InstallResult.Failed(null, false)
        val id = submitFiles(files, key, false, beforeCommit) { immediate = it } ?: return immediate
        return awaitStoreSession(id, recovering = false)
    }

    fun resumeStoreConfirmation() {
        val pending = pendingConfirmations.entries.firstOrNull() ?: return
        if (pendingConfirmations.remove(pending.key, pending.value)) {
            runCatching { context.startActivity(pending.value.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure {
                    pendingConfirmations[pending.key] = pending.value
                }
        }
    }

    suspend fun awaitStoreSession(id: Int, recovering: Boolean = true): InstallResult {
        val waiter = storeSessions.computeIfAbsent(id) { CompletableDeferred() }
        val installer = context.packageManager.packageInstaller
        try {
            while (true) {
                if (waiter.isCompleted) return waiter.await()
                val info = installer.getSessionInfo(id)
                if (info == null) {
                    // PackageInstaller 先销毁 session 再异步派发广播；短暂宽限等待结果，避免误把真实失败判成 Cancelled
                    return withTimeoutOrNull(1_000L) { waiter.await() } ?: InstallResult.Cancelled
                }
                // A process can die between persisting the session ID and submitting its commit.
                if (recovering && !info.isCommitted) {
                    runQuietly { installer.abandonSession(id) }
                    return InstallResult.Cancelled
                }
                withTimeoutOrNull(10_000L) { waiter.await() }?.let { return it }
            }
        } finally {
            storeSessions.remove(id, waiter)
            pendingConfirmations.remove(id)
        }
    }

    private suspend fun submitFiles(
        files: List<File>, key: DownloadKey, silentSelfUpdate: Boolean,
        beforeCommit: suspend (Int) -> Boolean, onFailure: (InstallResult) -> Unit,
    ): Int? {
        if (files.isEmpty()) {
            onFailure(InstallResult.Failed(null, false))
            return null
        }
        if (!canRequestInstalls()) {
            // 未授权直接提交会 SecurityException：带去授权页 + 提示回来重试
            if (silentSelfUpdate) {
                onFailure(InstallResult.Failed(null, false))
            } else {
                val result = if (key is DownloadKey.Store || key is DownloadKey.Repo || openInstallPermissionSettings()) {
                    InstallResult.NeedsInstallPermission
                } else {
                    InstallResult.Failed(localizedString(R.string.system_settings_unavailable), false)
                }
                onFailure(result)
            }
            return null
        }
        val installer = context.packageManager.packageInstaller
        var uncommittedId: Int? = null
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val totalBytes = files.sumOf { it.length() }
            if (totalBytes > 0L) params.setSize(totalBytes)
            if (silentSelfUpdate && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.setAppPackageName(context.packageName)
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            } else if (key is DownloadKey.Store && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // 声明目标包名后，若上次也是由 CandyTick 安装，Android 12+ 可免弹窗静默更新
                params.setAppPackageName(key.packageName)
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            initSweepJob.join()
            val sessionId = installer.createSession(params)
            activeSessionIds.add(sessionId)
            uncommittedId = sessionId
            val copyCtx = kotlin.coroutines.coroutineContext
            installer.openSession(sessionId).use { session ->
                val buf = ByteArray(64 * 1024)
                files.forEachIndexed { index, file ->
                    val entryName = if (index == 0) "candytick-base.apk" else "candytick-split-$index.apk"
                    session.openWrite(entryName, 0, file.length()).use { output ->
                        file.inputStream().use { input ->
                            while (true) {
                                copyCtx.ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                            }
                        }
                        session.fsync(output)
                    }
                }
                // 统一路由至清单声明的显式 Receiver，确保跨进程重建后仍能可靠送达所有安装结果
                val intent = Intent(ACTION_INSTALL_RESULT)
                    .setClass(context, StoreInstallReceiver::class.java)
                if (silentSelfUpdate) intent.putExtra(EXTRA_SILENT_SELF, true)
                putDownloadKey(intent, key)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                val sender = PendingIntent.getBroadcast(context, sessionId, intent, flags).intentSender
                if (!beforeCommit(sessionId)) {
                    onFailure(InstallResult.Cancelled)
                    return null
                }
                session.commit(sender)
                uncommittedId = null
                activeSessionIds.remove(sessionId)
                return sessionId
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // 会话异常（磁盘满/安全异常等）此前裸抛到点击回调直接崩
            onFailure(InstallResult.Failed(message = e.message, signatureMismatch = false))
            return null
        } finally {
            uncommittedId?.let { id ->
                activeSessionIds.remove(id)
                runQuietly { installer.abandonSession(id) }
            }
        }
    }

    private fun putDownloadKey(intent: Intent, key: DownloadKey) {
        when (key) {
            DownloadKey.SelfUpdate -> Unit
            is DownloadKey.Repo -> intent.putExtra(EXTRA_REPO_ID, key.id)
            is DownloadKey.Store -> intent.putExtra(EXTRA_STORE_PKG, key.packageName)
        }
    }

    private fun readDownloadKey(intent: Intent): DownloadKey = when {
        intent.hasExtra(EXTRA_STORE_PKG) -> DownloadKey.Store(intent.getStringExtra(EXTRA_STORE_PKG).orEmpty())
        intent.hasExtra(EXTRA_REPO_ID) -> DownloadKey.Repo(intent.getLongExtra(EXTRA_REPO_ID, 0))
        else -> DownloadKey.SelfUpdate
    }

    companion object {
        private const val EXTRA_SILENT_SELF = "silent_self_update"
        private const val EXTRA_REPO_ID = "repo_id"
        private const val EXTRA_STORE_PKG = "store_package"
        const val ACTION_INSTALL_RESULT = "io.candy.tick.INSTALL_RESULT"
    }
}

/** Explicit PackageInstaller callback, including when the process has been recreated. */
class StoreInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as io.candy.tick.CandyTickApp
        app.container.installManager.handleInstallResult(context, intent)
    }
}
