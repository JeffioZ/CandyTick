package io.candy.tick.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import io.candy.tick.data.model.AppIconMode

/**
 * 动态切换桌面图标（跟随系统 / 固定浅色 / 固定深色）。
 * 通过 3 个 activity-alias 切换；先校验唯一生效态避免重复调用或双启用残留，
 * API 33+ 使用原子批量 setComponentEnabledSettings 单次提交，低版本先启用目标再禁用其余。
 */
object AppIconManager {

    private const val TAG = "AppIconManager"
    private const val ALIAS_SYSTEM = "io.candy.tick.LauncherSystem"
    private const val ALIAS_LIGHT = "io.candy.tick.LauncherLight"
    private const val ALIAS_DARK = "io.candy.tick.LauncherDark"

    private val modeToAlias = mapOf(
        AppIconMode.SYSTEM to ALIAS_SYSTEM,
        AppIconMode.LIGHT to ALIAS_LIGHT,
        AppIconMode.DARK to ALIAS_DARK,
    )

    /** 点选图标后立即记录待生效目标，消除退后台读取与异步落盘之间的竞态 */
    @Volatile
    private var pendingMode: AppIconMode? = null

    fun schedule(mode: AppIconMode) {
        pendingMode = mode
    }

    fun peekPending(): AppIconMode? = pendingMode

    private fun isAliasEnabled(pm: PackageManager, context: Context, mode: AppIconMode): Boolean {
        val alias = modeToAlias.getValue(mode)
        val defaultEnabled = mode == AppIconMode.SYSTEM
        return when (pm.getComponentEnabledSetting(ComponentName(context, alias))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> defaultEnabled
        }
    }

    /** 仅当目标 alias 唯一启用且其余 alias 均已禁用时返回 true，防止残留双启用态被误跳过 */
    private fun isExactMode(context: Context, mode: AppIconMode): Boolean {
        val pm = context.packageManager
        return modeToAlias.keys.all { m ->
            isAliasEnabled(pm, context, m) == (m == mode)
        }
    }

    /** 仅当目标模式与当前唯一生效态不一致时执行切换，避免无谓触发桌面刷新 */
    fun applyIfNeeded(context: Context, mode: AppIconMode): Boolean {
        if (isExactMode(context, mode)) {
            if (pendingMode == mode) pendingMode = null
            return true
        }
        val ok = apply(context, mode)
        if (ok && pendingMode == mode) {
            pendingMode = null
        }
        return ok
    }

    fun apply(context: Context, mode: AppIconMode): Boolean = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // API 33+ 单次原子批量提交（且保持先启目标再禁其余的顺序，兼容 OEM 内部顺序遍历）
            val target = modeToAlias[mode] ?: ALIAS_SYSTEM
            val settings = buildList(modeToAlias.size) {
                add(
                    PackageManager.ComponentEnabledSetting(
                        ComponentName(context, target),
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP,
                    ),
                )
                for ((m, alias) in modeToAlias) {
                    if (m == mode) continue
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
            val target = modeToAlias[mode] ?: ALIAS_SYSTEM
            // 先启用目标 alias，再停用其他 alias，避免极端情况下出现短暂无 LAUNCHER 入口
            if (!isAliasEnabled(pm, context, mode)) {
                pm.setComponentEnabledSetting(
                    ComponentName(context, target),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            for ((m, alias) in modeToAlias) {
                if (m == mode) continue
                if (isAliasEnabled(pm, context, m)) {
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
        Log.w(TAG, "Failed to switch launcher icon to $mode", e)
    }.getOrDefault(false)
}
