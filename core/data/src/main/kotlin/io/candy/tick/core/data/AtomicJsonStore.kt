package io.candy.tick.core.data

import io.candy.tick.core.common.runSafely
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/**
 * 通用原子 JSON 存储底座（供 L2 统一偏好等低频类型安全配置使用）：
 * 写入走 `.tmp` + `fd.sync()` + `ATOMIC_MOVE`；反序列化损坏时保留 `.corrupt` 现场并安全回退默认值。
 */
@OptIn(ExperimentalSerializationApi::class)
class AtomicJsonStore<T : Any>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val defaultValue: () -> T,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val json: Json = DefaultJson,
) {
    enum class SaveStatus { SAVED, FAILED, RETRYING }

    private val stateLock = Any()
    private val writeMutex = Mutex()
    @Volatile
    private var loadFailed: Boolean = false
    private val _state = MutableStateFlow(readInitial())
    val state: StateFlow<T> = _state.asStateFlow()

    private val _saveStatus = MutableStateFlow(if (loadFailed) SaveStatus.FAILED else SaveStatus.SAVED)
    val saveStatus: StateFlow<SaveStatus> = _saveStatus.asStateFlow()

    @Volatile
    private var lastPersisted: T = _state.value

    val current: T get() = _state.value

    suspend fun update(transform: (T) -> T): Boolean {
        synchronized(stateLock) {
            _state.value = transform(_state.value)
        }
        return persistLatest()
    }

    suspend fun retrySave(): Boolean = persistLatest(markRetrying = true)

    suspend fun clearAndDelete(): Boolean = withContext(NonCancellable + ioDispatcher) {
        writeMutex.withLock {
            val fresh = defaultValue()
            synchronized(stateLock) {
                _state.value = fresh
            }
            lastPersisted = fresh
            loadFailed = false
            _saveStatus.value = SaveStatus.SAVED
            runSafely {
                if (file.exists()) file.delete()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                if (tmp.exists()) tmp.delete()
                true
            } ?: false
        }
    }

    private suspend fun persistLatest(markRetrying: Boolean = false): Boolean =
        withContext(NonCancellable + ioDispatcher) {
            writeMutex.withLock {
                if (loadFailed) {
                    _saveStatus.value = SaveStatus.FAILED
                    return@withLock false
                }
                if (markRetrying) {
                    _saveStatus.value = SaveStatus.RETRYING
                }
                val latest = _state.value
                if (latest === lastPersisted && _saveStatus.value == SaveStatus.SAVED) {
                    return@withLock true
                }
                val ok = writeAtomically(latest)
                if (ok) {
                    lastPersisted = latest
                    synchronized(stateLock) {
                        if (_state.value === latest) {
                            _saveStatus.value = SaveStatus.SAVED
                        }
                    }
                } else {
                    _saveStatus.value = SaveStatus.FAILED
                }
                ok
            }
        }

    private fun readInitial(): T {
        if (!file.isFile) return defaultValue()
        return try {
            Files.newInputStream(file.toPath()).use { input ->
                json.decodeFromStream(serializer, input)
            }
        } catch (_: NoSuchFileException) {
            defaultValue()
        } catch (_: SerializationException) {
            archiveCorrupt()
            defaultValue()
        } catch (_: IOException) {
            loadFailed = true
            defaultValue()
        }
    }

    private fun archiveCorrupt() {
        runSafely {
            val parent = file.parentFile ?: return
            val archive = File(parent, "${file.name}.${UUID.randomUUID()}.corrupt")
            Files.move(file.toPath(), archive.toPath(), StandardCopyOption.REPLACE_EXISTING)
            val prefix = "${file.name}."
            val corrupts = parent.listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.name.endsWith(".corrupt") }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            corrupts.drop(3).forEach { runSafely { it.delete() } }
        }
    }

    private fun writeAtomically(value: T): Boolean {
        val parent = file.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmp = File(parent, "${file.name}.tmp")
        return try {
            tmp.outputStream().use { out ->
                json.encodeToStream(serializer, value, out)
                out.fd.sync()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (_: IOException) {
            runSafely { tmp.delete() }
            false
        }
    }

    companion object {
        val DefaultJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
