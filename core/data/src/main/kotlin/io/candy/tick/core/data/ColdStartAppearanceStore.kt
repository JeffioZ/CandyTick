package io.candy.tick.core.data

import android.content.Context
import androidx.core.content.edit

/**
 * L1 首帧极速外观配置（仅 4 个字段，< 1KB）：
 * 供 MainActivity.onCreate() 同步读取以确定开屏底色、系统栏样式与首帧语系，
 * 彻底消除冷启动主线程全量 JSON 解析与 AndroidKeyStore IPC 阻塞。
 */
data class ColdStartAppearance(
    val themeModeName: String = "SYSTEM",
    val dynamicColor: Boolean = false,
    val glassEffect: Boolean = true,
    val language: String = "",
)

class ColdStartAppearanceStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): ColdStartAppearance = ColdStartAppearance(
        themeModeName = prefs.getString(KEY_THEME_MODE, "SYSTEM") ?: "SYSTEM",
        dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
        glassEffect = prefs.getBoolean(KEY_GLASS_EFFECT, true),
        language = prefs.getString(KEY_LANGUAGE, "") ?: "",
    )

    fun write(appearance: ColdStartAppearance) {
        prefs.edit {
            putString(KEY_THEME_MODE, appearance.themeModeName)
            putBoolean(KEY_DYNAMIC_COLOR, appearance.dynamicColor)
            putBoolean(KEY_GLASS_EFFECT, appearance.glassEffect)
            putString(KEY_LANGUAGE, appearance.language)
        }
    }

    companion object {
        private const val PREFS_NAME = "candytick_cold_start_v2"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_GLASS_EFFECT = "glass_effect"
        private const val KEY_LANGUAGE = "language"
    }
}
