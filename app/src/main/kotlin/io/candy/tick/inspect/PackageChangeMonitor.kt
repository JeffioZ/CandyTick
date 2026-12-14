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

/**
 * 监听系统应用安装、卸载、覆盖更新与启停状态变更（对齐 LibChecker LocalPackageChangeObserver）：
 * - 过滤升级中间态（EXTRA_REPLACING == true 的 ADDED/REMOVED）；
 * - 过滤非包级组件的 ACTION_PACKAGE_CHANGED；
 * - 120ms 窗口合批防抖，避免连续装卸触发多次全量刷新。
 */
class PackageChangeMonitor(
    private val context: Context,
) {
    private val _changes = MutableSharedFlow<Set<String>>(extraBufferCapacity = 8)
    val changes: SharedFlow<Set<String>> = _changes.asSharedFlow()

    private val lock = Any()
    private val pendingPackages = linkedSetOf<String>()
    private var scope: CoroutineScope? = null
    private var dispatchJob: Job? = null
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent?) {
            val action = intent?.action ?: return
            val packageName = intent.data?.encodedSchemeSpecificPart.orEmpty()
            if (packageName.isBlank()) return

            val accepted = when (action) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REMOVED,
                -> !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                Intent.ACTION_PACKAGE_REPLACED -> true
                Intent.ACTION_PACKAGE_CHANGED -> {
                    val components = intent.getStringArrayExtra(Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST)
                    components.isNullOrEmpty() || packageName in components
                }
                else -> false
            }
            if (!accepted) return

            synchronized(lock) {
                pendingPackages.add(packageName)
                if (dispatchJob?.isActive == true) return
                val targetScope = scope ?: return
                dispatchJob = targetScope.launch {
                    while (true) {
                        delay(PACKAGE_BATCH_WINDOW_MS)
                        val batch = synchronized(lock) {
                            if (pendingPackages.isEmpty()) {
                                dispatchJob = null
                                return@launch
                            }
                            val copy = pendingPackages.toSet()
                            pendingPackages.clear()
                            copy
                        }
                        _changes.tryEmit(batch)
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
            runCatching {
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                registered = true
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
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    private companion object {
        private const val PACKAGE_BATCH_WINDOW_MS = 120L
    }
}
