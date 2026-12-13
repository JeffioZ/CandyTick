package io.candy.tick.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.util.Log
import io.candy.tick.data.model.AppIconMode

/**
 * 动态切换桌面图标（默认固定浅色 / 固定深色 / 跟随系统）。
 * 融合策略：
 * - Manifest 默认启用 `LauncherLight` 且 `application` 图标指向 `@mipmap/ic_launcher_light`，保障新装及系统应用信息页默认呈现稳定浅色图标；
 * - 保留 `LauncherSystem` + `mipmap-night-anydpi-v26` 兼容历史别名，运行期「跟随系统」按当前系统深浅自动解析到 `LauncherLight` / `LauncherDark`，通过原子别名切换强制 OEM 桌面（如 HyperOS）刷新图标缓存；
 * - 校验全部 3 个 alias 唯一生效态避免重复调用或双图标残留，API 33+ 使用原子批量 `setComponentEnabledSettings` 单次提交。
 */
object AppIconManager {

    private const val TAG = "AppIconManager"
    private const val ALIAS_SYSTEM = "io.candy.tick.LauncherSystem"
    private const val ALIAS_LIGHT = "io.candy.tick.LauncherLight"
    private const val ALIAS_DARK = "io.candy.tick.LauncherDark"

    private val allAliases = listOf(ALIAS_SYSTEM, ALIAS_LIGHT, ALIAS_DARK)

    /** 点选图标后立即记录待生效目标，消除退后台读取与异步落盘之间的竞态 */
    @Volatile
    private var pendingMode: AppIconMode? = null

    fun schedule(mode: AppIconMode) {
        pendingMode = mode
    }

    fun peekPending(): AppIconMode? = pendingMode

    fun isSystemNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun resolveTargetAlias(mode: AppIconMode, systemNight: Boolean): String = when (mode) {
        AppIconMode.LIGHT -> ALIAS_LIGHT
        AppIconMode.DARK -> ALIAS_DARK
        AppIconMode.SYSTEM -> if (systemNight) ALIAS_DARK else ALIAS_LIGHT
    }

    private fun isAliasEnabled(pm: PackageManager, context: Context, alias: String): Boolean {
        val defaultEnabled = alias == ALIAS_LIGHT
        return when (pm.getComponentEnabledSetting(ComponentName(context, alias))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> defaultEnabled
        }
    }

    /** 仅当目标 alias 唯一启用且其余 alias 均已禁用时返回 true，防止残留双启用态被误跳过 */
    private fun isExactAlias(context: Context, targetAlias: String): Boolean {
        val pm = context.packageManager
        return allAliases.all { alias ->
            isAliasEnabled(pm, context, alias) == (alias == targetAlias)
        }
    }

    /** 仅当目标别名与当前唯一生效态不一致时执行切换，避免无谓触发桌面刷新 */
    @Synchronized
    fun applyIfNeeded(
        context: Context,
        mode: AppIconMode,
        systemNight: Boolean = isSystemNight(context),
    ): Boolean {
        val targetAlias = resolveTargetAlias(mode, systemNight)
        if (isExactAlias(context, targetAlias)) {
            if (pendingMode == mode) pendingMode = null
            return true
        }
        val ok = applyAlias(context, targetAlias)
        if (ok && pendingMode == mode) {
            pendingMode = null
        }
        return ok
    }

    private fun applyAlias(context: Context, targetAlias: String): Boolean = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // API 33+ 单次原子批量提交（且保持先启目标再禁其余的顺序，兼容 OEM 内部顺序遍历）
            val settings = buildList(allAliases.size) {
                add(
                    PackageManager.ComponentEnabledSetting(
                        ComponentName(context, targetAlias),
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP,
                    ),
                )
                for (alias in allAliases) {
                    if (alias == targetAlias) continue
                    add(
                        PackageManager.ComponentEnabledSetting(
                            ComponentName(context, alias),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP,
                        ),
                    )
                }
            }
            pm.setComponentEnabledSettings(settings)
        } else {
            // 先启用目标 alias，再停用其他 alias，避免极端情况下出现短暂无 LAUNCHER 入口
            if (!isAliasEnabled(pm, context, targetAlias)) {
                pm.setComponentEnabledSetting(
                    ComponentName(context, targetAlias),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            for (alias in allAliases) {
                if (alias == targetAlias) continue
                if (isAliasEnabled(pm, context, alias)) {
                    pm.setComponentEnabledSetting(
                        ComponentName(context, alias),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        }
        true
    }.onFailure { e ->
        Log.w(TAG, "Failed to switch launcher icon alias to $targetAlias", e)
    }.getOrDefault(false)
}
