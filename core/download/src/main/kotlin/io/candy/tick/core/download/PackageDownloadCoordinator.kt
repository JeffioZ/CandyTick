package io.candy.tick.core.download

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 统一下载/校验/安装状态机相变模型：
 * 供 GitHub 仓库 APK、13 家应用商店多包、应用自更新共用，消除三套平行状态机的重复与漂移。
 */
sealed interface PackageTaskPhase {
    data object Idle : PackageTaskPhase
    data object Resolving : PackageTaskPhase
    data class Downloading(
        val bytesRead: Long,
        val totalBytes: Long,
        val fraction: Float?,
    ) : PackageTaskPhase

    data object Verifying : PackageTaskPhase
    data object Installing : PackageTaskPhase
    data class Ready(val versionLabel: String) : PackageTaskPhase
    data class Failed(val message: String, val retryable: Boolean = true) : PackageTaskPhase

    val isActive: Boolean
        get() = this is Resolving || this is Downloading || this is Verifying || this is Installing
}

/**
 * 泛型下载任务协调器：统一处理防重入、协程取消、状态流发布与活跃任务判定。
 */
class PackageDownloadCoordinator<K : Any>(
    private val scope: CoroutineScope,
) {
    private val jobs = ConcurrentHashMap<K, Job>()
    private val _phases = MutableStateFlow<Map<K, PackageTaskPhase>>(emptyMap())
    val phases: StateFlow<Map<K, PackageTaskPhase>> = _phases.asStateFlow()

    fun phaseOf(key: K): PackageTaskPhase = _phases.value[key] ?: PackageTaskPhase.Idle

    fun hasActiveTasks(): Boolean = _phases.value.values.any { it.isActive }

    fun activeKeys(): Set<K> = _phases.value.filterValues { it.isActive }.keys

    fun launch(
        key: K,
        replaceExisting: Boolean = false,
        block: suspend (emit: (PackageTaskPhase) -> Unit) -> Unit,
    ): Boolean {
        val currentJob = jobs[key]
        if (currentJob != null && currentJob.isActive) {
            if (!replaceExisting) return false
            currentJob.cancel()
        }
        lateinit var launched: Job
        launched = scope.launch {
            try {
                block { phase -> setPhase(key, phase) }
            } catch (ce: CancellationException) {
                if (_phases.value[key]?.isActive == true) {
                    clearPhase(key)
                }
                throw ce
            } finally {
                jobs.remove(key, launched)
            }
        }
        jobs[key] = launched
        return true
    }

    fun cancel(key: K) {
        jobs.remove(key)?.cancel()
        clearPhase(key)
    }

    fun setPhase(key: K, phase: PackageTaskPhase) {
        if (phase is PackageTaskPhase.Idle) {
            clearPhase(key)
        } else {
            _phases.update { it + (key to phase) }
        }
    }

    fun clearPhase(key: K) {
        _phases.update { if (key in it) it - key else it }
    }
}
