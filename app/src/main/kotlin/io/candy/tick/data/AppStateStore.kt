package io.candy.tick.data

import io.candy.tick.util.runQuietly
import android.content.Context
import android.util.Log
import io.candy.tick.data.model.AppState
import io.candy.tick.data.model.RepoActivity
import io.candy.tick.data.model.RepoSnapshot
import io.candy.tick.data.model.TrackedRepo
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.Serializable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.decodeFromString
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val stateJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * 状态中枢：内存全量持有（StateFlow）+ 单 JSON 文件原子写。
 * 订阅与设置同文件（design.md 持久化定案）。
 */
@OptIn(ExperimentalSerializationApi::class)
class AppStateStore internal constructor(
    filesDir: File,
    noBackupDir: File,
    private val requireTokenEncryption: Boolean = false,
    private val deferStartupPersist: Boolean = false,
    sharedSecretVault: io.candy.tick.core.data.SecretVault? = null,
) {
    constructor(
        context: Context,
        sharedSecretVault: io.candy.tick.core.data.SecretVault? = null,
    ) : this(
        filesDir = context.filesDir,
        noBackupDir = context.noBackupFilesDir,
        requireTokenEncryption = true,
        deferStartupPersist = true,
        sharedSecretVault = sharedSecretVault,
    )

    internal enum class SaveStatus { SAVED, FAILED, RETRYING, RETRY_FAILED }
    internal enum class LoadStatus { READY, FAILED, RETRYING }

    // Keep the historical filename for Android backup / transfer, while retaining all
    // device-specific state in the canonical file outside both backup transports.
    private val file = File(filesDir, STATE_FILE)
    private val localFile = File(noBackupDir, DEVICE_STATE_FILE)
    private val restoredBySystem = File(noBackupDir, RESTORE_MARKER)
    private var pendingRestoreId: String? = null
    private val tokenFile = File(noBackupDir, "github_token")
    private val secretVault = if (requireTokenEncryption) {
        sharedSecretVault ?: io.candy.tick.core.data.SecretVault(noBackupDir)
    } else null
    private val recoveryMarker = File(noBackupDir, RECOVERY_MARKER)
    private val legacyCorrupt = File(filesDir, "$STATE_FILE.corrupt")
    private var savedToken: String? = null
    private var tokenReadTransientError = false
    private var needsMigration = false
    private var needsTokenEncryption = false
    private var savedProjection: AppState? = null
    @Volatile private var pendingStartupPersist = false
    @Volatile private var pendingStartupFinishRecovery = false
    private val _saveStatus = MutableStateFlow(SaveStatus.SAVED)
    internal val saveStatus = _saveStatus.asStateFlow()
    private val _loadStatus = MutableStateFlow(LoadStatus.READY)
    internal val loadStatus = _loadStatus.asStateFlow()

    // 必须先于 _state 声明：构造期 readState() 的损坏分支就要 tryEmit，后置声明会初始化顺序 NPE
    /** 订阅恢复前，启动清理保留损坏时已有的文件。 */
    @Volatile internal var corruptReset = false
        private set
    private val _corruptResetNotices = MutableSharedFlow<Unit>(replay = 1)
    /** 损坏重置通知；replay=1 因为构造期读盘即可能触发，晚到的收集器也要收到一次 */
    internal val corruptResetNotices = _corruptResetNotices.asSharedFlow()

    private fun defaultInitialState(): AppState = AppState(
        settings = io.candy.tick.data.model.defaultSettings(),
    )

    private val _state = MutableStateFlow(readState() ?: defaultInitialState())
    val state: StateFlow<AppState> = _state.asStateFlow()
    private val stateLock = Any()
    private val writer = Mutex()
    private var saved = _state.value

    internal suspend fun awaitLoaded() {
        if (_loadStatus.value != LoadStatus.READY) {
            // FAILED 先自愈一次：瞬时 IO 故障可当场恢复；持续失败维持挂起语义（由调用方限时兜底）
            if (_loadStatus.value == LoadStatus.FAILED) ensureLoaded()
            loadStatus.first { it == LoadStatus.READY }
        }
    }

    internal suspend fun ensureLoaded(): Boolean {
        if (_loadStatus.value == LoadStatus.READY) return true
        return withContext(Dispatchers.IO) {
            writer.withLock {
                if (_loadStatus.value == LoadStatus.READY) return@withLock true
                _loadStatus.value = LoadStatus.RETRYING
                val restored = readState() ?: return@withLock false
                _state.value = restored
                saved = _state.value
                _loadStatus.value = LoadStatus.READY
                true
            }
        }
    }

    /** 内存变更按序发布，单个写入者合并等待期间的更新。返回时此次变更已尝试落盘。 */
    suspend fun update(transform: (AppState) -> AppState) {
        updateAndConfirm(transform)
    }

    suspend fun updateAndConfirm(transform: (AppState) -> AppState): Boolean {
        awaitLoaded()
        synchronized(stateLock) {
            _state.value = transform(_state.value)
        }
        return saveLatest()
    }

    internal suspend fun retrySave(): Boolean {
        val previous = _saveStatus.value
        if (previous != SaveStatus.FAILED && previous != SaveStatus.RETRY_FAILED) return false
        if (!_saveStatus.compareAndSet(previous, SaveStatus.RETRYING)) return false
        saveLatest(manualRetry = true)
        return _saveStatus.value == SaveStatus.SAVED
    }

    private suspend fun saveLatest(manualRetry: Boolean = false): Boolean =
        withContext(NonCancellable + Dispatchers.IO) {
            writer.withLock {
                val latest = _state.value
                if (latest === saved && _saveStatus.value == SaveStatus.SAVED) return@withLock true
                if (!persist(latest, finishRecovery = latest.repos.size != saved.repos.size)) {
                    if (manualRetry) _saveStatus.value = SaveStatus.RETRY_FAILED
                    else _saveStatus.compareAndSet(SaveStatus.SAVED, SaveStatus.FAILED)
                    return@withLock false
                }
                saved = latest
                synchronized(stateLock) {
                    // A newer edit has its own write pending. Only dismiss when disk has caught up.
                    if (_state.value === latest) _saveStatus.value = SaveStatus.SAVED
                    else if (manualRetry) _saveStatus.compareAndSet(SaveStatus.RETRYING, SaveStatus.FAILED)
                }
                true
            }
        }

    @Serializable
    private data class SubscriptionBackup(val repos: List<TrackedRepo>, val snapshots: Map<Long, RepoSnapshot> = emptyMap())

    /** null = 数据未就绪（读盘失败 / 损坏重置后仍是空列表）：调用方应中止导出而不是分享空备份 */
    fun exportJson(): String? {
        if (_loadStatus.value != LoadStatus.READY) return null
        val current = _state.value
        if (current.repos.isEmpty() && recoveryMarker.isFile) return null
        // 只导仓库基础信息（含关联包名/备注/置顶；不含已下载包记录）。快照是同步机器的
        // 内脏（ETag/基线/上次已知状态），跨设备无意义且 schema 一变旧备份就解析失败；
        // 裸导入 = 全新添加语义：首刷静默立基线不误亮未读，无网时卡片为现成的无徽章骨架态。
        // snapshots 字段保留于数据类（默认空）——旧版完整备份仍照常导入（带基线压制）
        val sanitized = SubscriptionBackup(
            repos = current.repos.map { it.copy(downloadedApk = null) },
        )
        return stateJson.encodeToString(sanitized)
    }

    /**
     * 从备份 JSON 合并导入（按仓库 id 去重，不覆盖现有数据与设置）。
     * @return 新增订阅数；-1 = 文件解析失败
     */
    suspend fun importJson(text: String): Int {
        val imported = try {
            stateJson.decodeFromString<SubscriptionBackup>(text)
        } catch (_: IllegalArgumentException) { return -1 }
        return mergeBackup(imported)
    }

    suspend fun importJson(input: InputStream): Int {
        val imported = try {
            stateJson.decodeFromStream<SubscriptionBackup>(input)
        } catch (_: IllegalArgumentException) {
            return -1
        } catch (_: IOException) {
            return -1
        }
        return mergeBackup(imported)
    }

    private suspend fun mergeBackup(imported: SubscriptionBackup): Int {
        var added = 0
        update { s ->
            val existing = s.repos.mapTo(HashSet()) { it.id }
            val newRepos = imported.repos.filter { existing.add(it.id) }.map { it.copy(downloadedApk = null) }
            added = newRepos.size
            if (newRepos.isEmpty()) {
                s
            } else {
                val newIds = newRepos.mapTo(HashSet()) { it.id }
                s.copy(
                    repos = s.repos + newRepos,
                    snapshots = s.snapshots + imported.snapshots.filterKeys { it in newIds }.mapValues { (_, snapshot) ->
                        snapshot.copy(importedCommitBaseline = true, importedReleaseBaseline = true, pendingTipSync = true,
                            activity = RepoActivity())
                    },
                )
            }
        }
        return added
    }

    private fun loadOrReset(source: File, recordCorruptReset: Boolean = true): AppState = try {
        readStateFile(source)
    } catch (_: NoSuchFileException) {
        defaultInitialState()
    } catch (e: kotlinx.serialization.SerializationException) {
        runQuietly { Log.w(TAG, "state file corrupt, keeping a copy", e) }
        if (recordCorruptReset) {
            // Record detection time before moving the only copy. Renaming a file retains its mtime.
            markRecovery()
        }
        archiveCorrupt(source)
        if (recordCorruptReset) {
            // 留下检测时间和原始字节，供后续恢复。
            corruptReset = true
            _corruptResetNotices.tryEmit(Unit)
        }
        defaultInitialState()
    }

    private fun readState(): AppState? = try {
        loadStateAndToken()
    } catch (e: Exception) {
        if (e !is IOException && e !is SecurityException) throw e
        Log.w(TAG, "state unavailable, waiting for retry", e)
        _loadStatus.value = LoadStatus.FAILED
        null
    }

    private fun loadStateAndToken(): AppState {
        if (legacyCorrupt.isFile) {
            // Legacy renames preserved the source's old mtime. Date this recovery once on upgrade.
            if (!recoveryMarker.isFile) markRecovery()
            archiveCorrupt(legacyCorrupt)
        }
        val restoreId = if (restoredBySystem.isFile) restoredBySystem.readText() else null
        pendingRestoreId = restoreId
        val restoredInput = restoreId?.let { File(localFile.parentFile, "state-$it.restore") }
        val localSource = if (localFile.isFile) localFile else file
        val hadSource = localSource.isFile || restoredInput?.isFile == true
        // 当 device_state.json 存在且另有 app_state.json 兜底时，先静默尝试读取本机文件；
        // 若本机文件损坏但 app_state.json 完好恢复，则不误报 E-STATE 也不残留 recoveryMarker。
        val hasPortableFallback = localSource == localFile && file.isFile
        var state = loadOrReset(localSource, recordCorruptReset = !hasPortableFallback)
        // Old local preferences could only be set for installed apps. Staged and applied system
        // restores may contain apps that have never been present here.
        val tracked = state.settings.storePrefs.trackedPackages
        val migrateLocalPrefs = localSource.isFile && restoreId == null && state.appliedRestoreId == null &&
            state.storeState.observedPreferencePackages != tracked
        if (migrateLocalPrefs) state = state.copy(storeState = state.storeState.copy(observedPreferencePackages = tracked))
        if (localSource == localFile && !localFile.isFile && file.isFile) state = loadOrReset(file).portable()
        val fromRestore = restoredInput?.isFile == true && state.appliedRestoreId != restoreId
        if (fromRestore) {
            val input = requireNotNull(restoredInput)
            val incoming = loadOrReset(input)
            if (input.isFile) state = state.mergeSystemRestore(incoming, requireNotNull(restoreId))
        }
        val migrateSeenVersions = !state.storeState.seenUpdateVersionsMigrated
        if (migrateSeenVersions) state = state.copy(storeState = state.storeState.migrateSeenUpdateVersions())
        val migrateBuiltInAccel = state.settings.githubAccel.needsBuiltInMigration()
        if (migrateBuiltInAccel) {
            state = state.copy(
                settings = state.settings.copy(
                    githubAccel = state.settings.githubAccel.withMigratedBuiltInNodes(),
                ),
            )
        }
        val legacy = state.settings.githubToken
        val tokenRead = readTokenFile()
        savedToken = tokenRead.token
        tokenReadTransientError = tokenRead.transientError
        needsTokenEncryption = tokenRead.needsRewrite
        // 空文件表示用户明确清除了 token，进程中断时也不会重新启用旧 JSON 的值。
        val token = (savedToken ?: legacy)?.takeIf { it.isNotBlank() }
        val restored = state.copy(settings = state.settings.copy(githubToken = token), backupFileStamp = null)
        needsMigration = legacy != null
        val published = !fromRestore && localFile.isFile && file.isFile && state.backupFileStamp == file.stamp() &&
            !temporaryFile(file).exists()
        savedProjection = if (published) restored.portable().stableProjection() else null
        if (hadSource && (!published || needsMigration || needsTokenEncryption || migrateLocalPrefs || migrateSeenVersions || migrateBuiltInAccel || corruptReset || restoreId != null)) {
            val recovered = fromRestore && restored.appliedRestoreId == restoreId && restored.repos.isNotEmpty()
            if (deferStartupPersist) {
                pendingStartupPersist = true
                pendingStartupFinishRecovery = recovered
            } else if (!persist(restored, finishRecovery = recovered)) {
                _saveStatus.value = SaveStatus.FAILED
            }
        }
        return restored
    }

    /** 将启动期延后的迁移/恢复落盘放到后台 IO 线程执行，避免构造期主线程 fsync。 */
    internal suspend fun flushStartupPersist() {
        if (!pendingStartupPersist) return
        withContext(Dispatchers.IO + NonCancellable) {
            writer.withLock {
                if (!pendingStartupPersist) return@withLock
                val finishRecovery = pendingStartupFinishRecovery
                val snapshot = _state.value
                if (persist(snapshot, finishRecovery = finishRecovery)) {
                    synchronized(stateLock) {
                        saved = snapshot
                        pendingStartupPersist = false
                        pendingStartupFinishRecovery = false
                        if (_state.value === snapshot && _saveStatus.value != SaveStatus.SAVED) {
                            _saveStatus.value = SaveStatus.SAVED
                        }
                    }
                } else {
                    synchronized(stateLock) {
                        if (_state.value === snapshot) _saveStatus.value = SaveStatus.FAILED
                    }
                }
            }
        }
    }

    private fun markRecovery() = atomicWrite(recoveryMarker) { it.write(System.currentTimeMillis().toString().toByteArray()) }

    private fun archiveCorrupt(source: File) {
        io.candy.tick.core.data.AtomicFiles.archiveCorrupt(source, keepCount = 3, archiveDir = localFile.parentFile)
    }

    private fun persist(state: AppState, finishRecovery: Boolean): Boolean =
        try {
            val token = state.settings.githubToken.orEmpty()
            val shouldWriteToken = token != savedToken.orEmpty() ||
                (needsMigration && savedToken == null && !tokenReadTransientError) ||
                needsTokenEncryption
            if (shouldWriteToken && !(token.isEmpty() && tokenReadTransientError)) {
                val vault = secretVault
                if (vault != null) {
                    val ok = if (token.isEmpty()) {
                        vault.clear(io.candy.tick.core.data.SecretVault.KEY_GITHUB_TOKEN)
                    } else {
                        vault.write(io.candy.tick.core.data.SecretVault.KEY_GITHUB_TOKEN, token)
                    }
                    if (!ok) throw IOException("SecretVault token persistence unavailable")
                    if (tokenFile.isFile) {
                        runQuietly { tokenFile.delete() }
                        deleteTokenKeyAlias()
                    }
                } else {
                    val encoded = encodeTokenBytes(token)
                    atomicWrite(tokenFile) { it.write(encoded) }
                }
                savedToken = token
                tokenReadTransientError = false
                needsTokenEncryption = false
            }
            val projected = state.portable()
            val projectionKey = projected.stableProjection()
            val staged = if (savedProjection != projectionKey || !file.isFile || temporaryFile(file).exists()) {
                writeTemporary(file) { output -> stateJson.encodeToStream(projected, output) }
            } else null
            // The old backup stays intact until the authoritative device file commits. An
            // interrupted publication leaves the temporary copy for startup to detect.
            atomicWrite(localFile) { output ->
                stateJson.encodeToStream(state.copy(settings = state.settings.copy(githubToken = null),
                    backupFileStamp = (staged ?: file).stamp()), output)
            }
            if (staged != null) {
                publish(staged, file)
                savedProjection = projectionKey
            }
            pendingRestoreId?.let { id ->
                if (restoredBySystem.isFile && restoredBySystem.readText() == id) {
                    Files.deleteIfExists(restoredBySystem.toPath())
                    File(localFile.parentFile, "state-$id.restore").delete()
                }
                pendingRestoreId = null
            }
            if (finishRecovery && recoveryMarker.isFile) {
                Files.delete(recoveryMarker.toPath())
                corruptReset = false
            }
            if (!pendingStartupFinishRecovery || finishRecovery) {
                pendingStartupPersist = false
                pendingStartupFinishRecovery = false
            }
            needsMigration = false
            true
        } catch (e: Exception) {
            if (e !is IOException && e !is SecurityException) throw e
            Log.w(TAG, "persist failed", e)
            false
        }

    private data class TokenRead(
        val token: String?,
        val needsRewrite: Boolean = false,
        val transientError: Boolean = false,
    )

    private fun readTokenFromVault(vault: io.candy.tick.core.data.SecretVault): TokenRead =
        when (val res = vault.readResult(io.candy.tick.core.data.SecretVault.KEY_GITHUB_TOKEN)) {
            is io.candy.tick.core.data.SecretVault.ReadResult.Found -> TokenRead(res.value)
            io.candy.tick.core.data.SecretVault.ReadResult.Absent,
            io.candy.tick.core.data.SecretVault.ReadResult.Corrupted -> TokenRead(null)
            io.candy.tick.core.data.SecretVault.ReadResult.TransientError -> TokenRead(null, transientError = true)
        }

    private fun readTokenFile(): TokenRead {
        val vault = secretVault
        if (vault != null && !tokenFile.isFile) {
            return readTokenFromVault(vault)
        }
        val raw = try {
            Files.readAllBytes(tokenFile.toPath())
        } catch (_: NoSuchFileException) {
            return if (vault != null) readTokenFromVault(vault) else TokenRead(null)
        }
        if (raw.isEmpty()) return TokenRead("", needsRewrite = vault != null)
        val hasMagic = raw.size > TOKEN_MAGIC.size + TOKEN_IV_LENGTH &&
            TOKEN_MAGIC.indices.all { raw[it] == TOKEN_MAGIC[it] }
        if (!hasMagic) {
            // 历史明文 Token：读出后标记平滑升级为 SecretVault AES-GCM 密文
            val plain = String(raw, Charsets.UTF_8)
            val canEncrypt = plain.isNotBlank() && isAndroidKeyStoreAvailable()
            return TokenRead(plain, needsRewrite = canEncrypt)
        }
        val ivStart = TOKEN_MAGIC.size
        val cipherStart = ivStart + TOKEN_IV_LENGTH
        return try {
            val key = getOrCreateTokenKey() ?: return TokenRead("", transientError = true)
            val iv = raw.copyOfRange(ivStart, cipherStart)
            val cipherText = raw.copyOfRange(cipherStart, raw.size)
            val cipher = javax.crypto.Cipher.getInstance(TOKEN_TRANSFORMATION)
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(TOKEN_TAG_BITS, iv))
            TokenRead(String(cipher.doFinal(cipherText), Charsets.UTF_8), needsRewrite = vault != null)
        } catch (e: Exception) {
            val permanentCorruption = e is javax.crypto.AEADBadTagException ||
                e is android.security.keystore.KeyPermanentlyInvalidatedException ||
                e is java.security.InvalidKeyException ||
                e is javax.crypto.BadPaddingException ||
                e is javax.crypto.IllegalBlockSizeException
            TokenRead("", needsRewrite = permanentCorruption, transientError = !permanentCorruption)
        }
    }

    private fun encodeTokenBytes(token: String): ByteArray {
        if (token.isEmpty()) return ByteArray(0)
        val encrypted = encryptTokenOrNull(token) ?: run {
            deleteTokenKeyAlias()
            encryptTokenOrNull(token)
        }
        if (encrypted != null) return encrypted
        if (requireTokenEncryption) {
            // Android 生产环境绝不静默降级为明文落盘，抛出 IOException 触发持久化失败与延后重试
            throw IOException("AndroidKeyStore token encryption unavailable")
        }
        return token.toByteArray(Charsets.UTF_8)
    }

    private fun encryptTokenOrNull(token: String): ByteArray? = try {
        val key = getOrCreateTokenKey() ?: return null
        val cipher = javax.crypto.Cipher.getInstance(TOKEN_TRANSFORMATION)
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        if (iv == null || iv.size != TOKEN_IV_LENGTH) return null
        val cipherText = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        ByteArray(TOKEN_MAGIC.size + iv.size + cipherText.size).also { out ->
            System.arraycopy(TOKEN_MAGIC, 0, out, 0, TOKEN_MAGIC.size)
            System.arraycopy(iv, 0, out, TOKEN_MAGIC.size, iv.size)
            System.arraycopy(cipherText, 0, out, TOKEN_MAGIC.size + iv.size, cipherText.size)
        }
    } catch (_: Exception) {
        null
    }

    private fun isAndroidKeyStoreAvailable(): Boolean = runCatching {
        java.security.KeyStore.getInstance(ANDROID_KEYSTORE).load(null)
        true
    }.getOrDefault(false)

    private fun getOrCreateTokenKey(): javax.crypto.SecretKey? = try {
        val ks = java.security.KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(TOKEN_KEY_ALIAS, null) as? java.security.KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey
        val generator = javax.crypto.KeyGenerator.getInstance(
            android.security.keystore.KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        val spec = android.security.keystore.KeyGenParameterSpec.Builder(
            TOKEN_KEY_ALIAS,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        generator.generateKey()
    } catch (_: Exception) {
        null
    }

    private fun deleteTokenKeyAlias() {
        runQuietly {
            val ks = java.security.KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(TOKEN_KEY_ALIAS)) ks.deleteEntry(TOKEN_KEY_ALIAS)
        }
    }

    private fun temporaryFile(destination: File) = File(destination.parentFile, destination.name + ".tmp")

    private fun writeTemporary(destination: File, write: (OutputStream) -> Unit): File {
        val tmp = temporaryFile(destination)
        tmp.outputStream().use {
            write(it)
            it.fd.sync()
        }
        return tmp
    }

    private fun atomicWrite(destination: File, write: (OutputStream) -> Unit) =
        publish(writeTemporary(destination, write), destination)

    private fun publish(tmp: File, destination: File) =
        io.candy.tick.core.data.AtomicFiles.moveReplacing(tmp, destination)

    internal companion object {
        const val TAG = "AppStateStore"
        const val STATE_FILE = "app_state.json"
        const val DEVICE_STATE_FILE = "device_state.json"
        const val RECOVERY_MARKER = "state_recovery_pending"
        const val RESTORE_MARKER = "system_restore_pending"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TOKEN_KEY_ALIAS = "candytick_github_token_v1"
        private const val TOKEN_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TOKEN_IV_LENGTH = 12
        private const val TOKEN_TAG_BITS = 128
        private val TOKEN_MAGIC = byteArrayOf('C'.code.toByte(), 'T'.code.toByte(), 'K'.code.toByte(), '1'.code.toByte())
    }
}

private fun File.stamp() = "${length()}:${lastModified()}"

@OptIn(ExperimentalSerializationApi::class)
private fun readStateFile(source: File): AppState = Files.newInputStream(source.toPath()).use { input ->
    val loaded = stateJson.decodeFromStream<AppState>(input)
    // 旧版本允许在备份内重复订阅，并带回其他设备的本地文件名。
    val repos = loaded.repos.distinctBy { it.id }.map { repo ->
        val name = repo.downloadedApk?.fileName
        if (name != null && !io.candy.tick.util.SafeFilename.isValid(name)) {
            repo.copy(downloadedApk = null)
        } else repo
    }
    val ids = repos.mapTo(HashSet()) { it.id }
    val snapshots = loaded.snapshots.filterKeys { it in ids }.mapValues { (_, snapshot) ->
        if (loaded.lastImportAt != null && snapshot.lastSyncAt.isBefore(loaded.lastImportAt)) {
            snapshot.copy(importedCommitBaseline = true, importedReleaseBaseline = true, pendingTipSync = true)
        } else snapshot
    }
    loaded.copy(repos = repos, snapshots = snapshots, lastImportAt = null)
}

private fun AppState.mergeSystemRestore(restored: AppState, restoreId: String): AppState {
    val incoming = restored.portable()
    val localRepos = repos.associateBy { it.id }
    val compatibleIds = incoming.repos.filter { repo ->
        val existing = localRepos[repo.id]
        existing == null || existing.branch == repo.branch
    }.mapTo(HashSet()) { it.id }
    return copy(
        repos = repos + incoming.repos.filter { it.id !in localRepos },
        snapshots = incoming.snapshots.filterKeys { it in compatibleIds } + snapshots,
        settings = incoming.settings.copy(
            githubToken = settings.githubToken,
            githubUsername = settings.githubUsername,
            translationConfig = settings.translationConfig,
        ),
        appliedRestoreId = restoreId,
    )
}

private fun sanitizeSubscriptionUrlForBackup(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val parsed = trimmed.toHttpUrlOrNull() ?: return ""
    return parsed.newBuilder()
        .username("")
        .password("")
        .query(null)
        .fragment(null)
        .build()
        .toString()
}

private fun AppState.portable() = AppState(
    repos = repos.map { if (it.downloadedApk == null) it else it.copy(downloadedApk = null) },
    snapshots = snapshots,
    settings = settings.copy(
        githubToken = null,
        githubUsername = null,
        translationConfig = io.candy.tick.data.model.TranslationConfig(),
        githubAccel = settings.githubAccel.copy(
            subscriptionUrl = sanitizeSubscriptionUrlForBackup(settings.githubAccel.subscriptionUrl),
        ),
    ),
)

/** Strips volatile `lastSyncAt` timestamps so HTTP 304 no-op refreshes skip rewriting & fsyncing `app_state.json`. */
private fun AppState.stableProjection(): AppState =
    if (snapshots.isEmpty()) this
    else copy(snapshots = snapshots.mapValues { (_, snap) -> snap.copy(lastSyncAt = java.time.Instant.EPOCH) })

/** Full-backup restores (including historical full-state files) apply device-independent data only. */
class StateBackupAgent : android.app.backup.BackupAgentHelper() {
    private val transferFile get() = File(filesDir, "portable_state.json")

    @OptIn(ExperimentalSerializationApi::class)
    override fun onFullBackup(data: android.app.backup.FullBackupDataOutput) {
        val published = File(filesDir, AppStateStore.STATE_FILE)
        val local = File(noBackupFilesDir, AppStateStore.DEVICE_STATE_FILE).takeIf { it.isFile } ?: published
        val marker = File(noBackupFilesDir, AppStateStore.RESTORE_MARKER)
        val restoreId = marker.takeIf { it.isFile }?.readText()
        val staged = restoreId?.let { File(noBackupFilesDir, "state-$it.restore") }
        val copy = transferFile
        try {
            var state = if (local.isFile) readStateFile(local) else AppState()
            if (staged != null && staged.isFile && state.appliedRestoreId != restoreId) {
                state = state.mergeSystemRestore(readStateFile(staged), requireNotNull(restoreId))
            }
            if (state.repos.isEmpty() && File(noBackupFilesDir, AppStateStore.RECOVERY_MARKER).isFile) {
                throw IOException("Subscriptions are awaiting recovery")
            }
            if (!local.isFile && staged?.isFile != true) return
            if (restoreId == null && local != published && published.isFile &&
                state.backupFileStamp == published.stamp() && !File(filesDir, "${published.name}.tmp").exists()
            ) {
                fullBackupFile(published, data)
                return
            }
            copy.outputStream().use { stateJson.encodeToStream(state.portable(), it) }
            fullBackupFile(copy, data)
        } catch (e: kotlinx.serialization.SerializationException) {
            throw IOException("Cannot read application state for backup", e)
        } finally {
            copy.delete()
        }
    }

    override fun onRestoreFile(
        data: android.os.ParcelFileDescriptor, size: Long, destination: File, type: Int,
        mode: Long, mtime: Long,
    ) {
        val target = destination.canonicalFile
        if (type != TYPE_FILE || (target != File(filesDir, AppStateStore.STATE_FILE).canonicalFile && target != transferFile.canonicalFile)) {
            super.onRestoreFile(data, size, destination, type, mode, mtime)
            return
        }
        // Stage a complete incoming backup without overwriting same-device data.
        val id = java.util.UUID.randomUUID().toString()
        val staged = File(noBackupFilesDir, "state-$id.restore")
        if (size < 0) throw IOException("Invalid restored state size")
        try {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(android.os.ParcelFileDescriptor.dup(data.fileDescriptor)).use { input ->
                staged.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var remaining = size
                    while (remaining > 0) {
                        val count = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                        if (count <= 0) throw java.io.EOFException("Incomplete restored application state")
                        output.write(buffer, 0, count)
                        remaining -= count
                    }
                    output.fd.sync()
                }
            }
        } catch (e: Throwable) {
            staged.delete()
            throw e
        }
        val markerTarget = File(noBackupFilesDir, AppStateStore.RESTORE_MARKER)
        val markerTmp = File(noBackupFilesDir, "${AppStateStore.RESTORE_MARKER}.${System.nanoTime()}.tmp")
        try {
            markerTmp.outputStream().use { out ->
                out.write(id.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            try {
                Files.move(markerTmp.toPath(), markerTarget.toPath(), REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(markerTmp.toPath(), markerTarget.toPath(), REPLACE_EXISTING)
            }
        } catch (e: IOException) {
            markerTmp.delete()
            staged.delete()
            throw e
        }
    }
}

private val REPLACE_EXISTING = StandardCopyOption.REPLACE_EXISTING
private val ATOMIC_MOVE = StandardCopyOption.ATOMIC_MOVE
