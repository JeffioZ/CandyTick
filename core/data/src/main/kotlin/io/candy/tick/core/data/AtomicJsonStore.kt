package io.candy.tick.core.data

import io.candy.tick.core.common.runSafely
import io.candy.tick.data.AppJson
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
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
 * 若初始读盘遇瞬时 IO 错误，支持在后续 `retrySave()` / `update()` 自动重试加载，不再永久锁死。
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
        if (loadFailed) {
            if (!tryRecoverInitialLoad()) return false
        }
        synchronized(stateLock) {
            _state.value = transform(_state.value)
        }
        return persistLatest()
    }

    suspend fun retrySave(): Boolean {
        if (loadFailed && !tryRecoverInitialLoad()) return false
        return persistLatest(markRetrying = true)
    }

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
                val mainRemoved = !file.exists() || file.delete()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                if (tmp.exists()) tmp.delete()
                mainRemoved
            } ?: false
        }
    }

    private suspend fun tryRecoverInitialLoad(): Boolean = withContext(NonCancellable + ioDispatcher) {
        writeMutex.withLock {
            if (!loadFailed) return@withLock true
            val recovered = readInitialLocked()
            if (!loadFailed) {
                synchronized(stateLock) { _state.value = recovered }
                lastPersisted = recovered
                _saveStatus.value = SaveStatus.SAVED
                true
            } else {
                _saveStatus.value = SaveStatus.FAILED
                false
            }
        }
    }

    private suspend fun persistLatest(markRetrying: Boolean = false): Boolean =
        withContext(NonCancellable + ioDispatcher) {
            writeMutex.withLock {
                if (loadFailed) {
                    _saveStatus.value = SaveStatus.FAILED
                    return@withLock false
                }
                val latest = _state.value
                if (latest === lastPersisted && _saveStatus.value == SaveStatus.SAVED) {
                    return@withLock true
                }
                if (markRetrying) {
                    _saveStatus.value = SaveStatus.RETRYING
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

    private fun readInitial(): T = readInitialLocked()

    private fun readInitialLocked(): T {
        if (!file.isFile) {
            loadFailed = false
            return defaultValue()
        }
        return try {
            val decoded = Files.newInputStream(file.toPath()).buffered().use { input ->
                json.decodeFromStream(serializer, input)
            }
            loadFailed = false
            decoded
        } catch (_: NoSuchFileException) {
            loadFailed = false
            defaultValue()
        } catch (_: SerializationException) {
            try {
                AtomicFiles.archiveCorrupt(file)
                loadFailed = false
            } catch (_: IOException) {
                loadFailed = true
            }
            defaultValue()
        } catch (_: IOException) {
            loadFailed = true
            defaultValue()
        }
    }

    private fun writeAtomically(value: T): Boolean = try {
        AtomicFiles.writeAtomically(file, sync = true) { out ->
            val buffered = out.buffered()
            json.encodeToStream(serializer, value, buffered)
            buffered.flush()
        }
        true
    } catch (_: IOException) {
        false
    }

    companion object {
        val DefaultJson: Json = AppJson.EncodeDefaults
    }
}
