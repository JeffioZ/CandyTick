package io.candy.tick.inspect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

enum class PackageChangeKind {
    ADDED,
    REPLACED,
    REMOVED,
    CHANGED,
}

/**
 * 监听系统应用安装、卸载、覆盖更新与启停状态变更（借鉴 LibChecker LocalPackageChangeObserver）：
 * - 过滤升级中间态（EXTRA_REPLACING == true 的 ADDED/REMOVED）；
 * - 过滤非包级组件的 ACTION_PACKAGE_CHANGED，且不覆盖同窗口内的装卸更新事件；
 * - 120ms 窗口合批防抖，避免连续装卸触发多次刷新。
 */
class PackageChangeMonitor(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val _changes = MutableSharedFlow<Map<String, PackageChangeKind>>(extraBufferCapacity = 8)
    val changes: SharedFlow<Map<String, PackageChangeKind>> = _changes.asSharedFlow()

    private val lock = Any()
    private val pendingPackages = linkedMapOf<String, PackageChangeKind>()
    private var scope: CoroutineScope? = null
    private var dispatchJob: Job? = null
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent?) {
            val action = intent?.action ?: return
            val packageName = intent.data?.encodedSchemeSpecificPart.orEmpty()
            if (packageName.isBlank()) return

            val kind = when (action) {
                Intent.ACTION_PACKAGE_ADDED ->
                    if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) null else PackageChangeKind.ADDED
                Intent.ACTION_PACKAGE_REMOVED ->
                    if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) null else PackageChangeKind.REMOVED
                Intent.ACTION_PACKAGE_REPLACED -> PackageChangeKind.REPLACED
                Intent.ACTION_PACKAGE_CHANGED -> {
                    val components = intent.getStringArrayExtra(Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST)
                    if (components.isNullOrEmpty() || packageName in components) PackageChangeKind.CHANGED else null
                }
                else -> null
            } ?: return

            synchronized(lock) {
                val existing = pendingPackages[packageName]
                // 同一防抖窗口内，组件/启停变更不覆盖已排队的装卸更新事件
                if (kind != PackageChangeKind.CHANGED || existing == null) {
                    pendingPackages[packageName] = kind
                }
                if (dispatchJob?.isActive == true) return
                val targetScope = scope ?: return
                dispatchJob = targetScope.launch {
                    while (true) {
                        delay(PACKAGE_BATCH_WINDOW_MS)
                        val batch = synchronized(lock) {
                            if (pendingPackages.isEmpty()) {
                                if (dispatchJob === coroutineContext[kotlinx.coroutines.Job]) dispatchJob = null
                                return@launch
                            }
                            val copy = pendingPackages.toMap()
                            pendingPackages.clear()
                            copy
                        }
                        _changes.emit(batch)
                        synchronized(lock) {
                            if (pendingPackages.isEmpty()) {
                                if (dispatchJob === coroutineContext[kotlinx.coroutines.Job]) dispatchJob = null
                                return@launch
                            }
                        }
                    }
                }
            }
        }
    }

    fun start(coroutineScope: CoroutineScope) {
        synchronized(lock) {
            scope = coroutineScope
            if (registered) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
            try {
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                registered = true
            } catch (_: Exception) {
                // Ignore receiver registration failure on restricted environments
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            dispatchJob?.cancel()
            dispatchJob = null
            pendingPackages.clear()
            scope = null
            if (!registered) return
            registered = false
            try {
                appContext.unregisterReceiver(receiver)
            } catch (_: Exception) {
                // Ignore if already unregistered
            }
        }
    }

    private companion object {
        private const val PACKAGE_BATCH_WINDOW_MS = 120L
    }
}
