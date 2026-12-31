package io.candy.tick.data.store

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * App 级本机已装应用快照缓存：
 * - 在后台提前预热（App 启动 / 开启渠道 / 装包完成），进「商店更新」页首帧即有数据，
 *   消除「先空后跳出数字」的突兀感与进场转场掉帧；
 * - 下拉刷新或切换「检查系统应用」时走 [refresh] 强制重扫。
 */
class InstalledAppCache(private val appContext: Context) {

    private val _scan = MutableStateFlow<InstalledAppScan?>(null)
    val scan: StateFlow<InstalledAppScan?> = _scan.asStateFlow()

    private val mutex = Mutex()
    @Volatile
    private var loadedForSystemFlag: Boolean? = null
    @Volatile
    private var lastScanElapsedMs: Long = 0L

    suspend fun ensureLoaded(includeSystemApps: Boolean) {
        if (loadedForSystemFlag == includeSystemApps) return
        mutex.withLock {
            if (loadedForSystemFlag == includeSystemApps) return
            refreshLocked(includeSystemApps)
        }
    }

    suspend fun refresh(includeSystemApps: Boolean): InstalledAppScan = mutex.withLock {
        refreshLocked(includeSystemApps)
    }

    /** 短时间内（如冷启动双触发）同参数已刚扫过时直接复用最新快照，避免重复全量扫描 PackageManager。 */
    suspend fun refreshIfStale(includeSystemApps: Boolean, minIntervalMs: Long = 2_000L): InstalledAppScan = mutex.withLock {
        val current = _scan.value
        val now = android.os.SystemClock.elapsedRealtime()
        if (current != null &&
            loadedForSystemFlag == includeSystemApps &&
            lastScanElapsedMs > 0L &&
            now - lastScanElapsedMs < minIntervalMs
        ) {
            return@withLock current
        }
        refreshLocked(includeSystemApps)
    }

    private suspend fun refreshLocked(includeSystemApps: Boolean): InstalledAppScan {
        val scanned = withContext(Dispatchers.IO) {
            InstalledAppScanner.scan(appContext, includeSystemApps = includeSystemApps)
        }
        loadedForSystemFlag = includeSystemApps.takeIf { scanned.complete }
        if (scanned.complete) {
            lastScanElapsedMs = android.os.SystemClock.elapsedRealtime()
        }
        _scan.value = scanned
        return scanned
    }
}

const val PERM_GET_INSTALLED_APPS = "com.android.permission.GET_INSTALLED_APPS"

@Volatile
private var cachedInstalledAppsPermSupported: Boolean? = null

fun needsInstalledAppsPermission(context: Context): Boolean {
    val supported = cachedInstalledAppsPermSupported ?: try {
        context.packageManager.getPermissionInfo(PERM_GET_INSTALLED_APPS, 0)
        true.also { cachedInstalledAppsPermSupported = true }
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        false.also { cachedInstalledAppsPermSupported = false }
    } catch (_: RuntimeException) {
        return false
    }
    return supported && androidx.core.content.ContextCompat.checkSelfPermission(context, PERM_GET_INSTALLED_APPS) !=
        android.content.pm.PackageManager.PERMISSION_GRANTED
}
