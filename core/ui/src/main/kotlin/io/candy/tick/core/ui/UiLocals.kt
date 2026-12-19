package io.candy.tick.core.ui

import androidx.compose.runtime.staticCompositionLocalOf
import okhttp3.OkHttpClient

/**
 * 可注入的瞬时提示反馈控制器：
 * 让 `:core:ui` 与各 `:feature:*` 模块摆脱对全局静态单例与 `CandyTickApp` 的直接依赖。
 */
fun interface FeedbackController {
    fun show(
        message: String,
        isError: Boolean,
        durationMs: Long?,
        errorCode: String?,
        actionLabel: String?,
        onAction: (() -> Unit)?,
        retainOnConfigurationChange: Boolean,
    )
}

fun FeedbackController.showMessage(
    text: String,
    isError: Boolean = false,
    durationMs: Long? = null,
    errorCode: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    retainOnConfigurationChange: Boolean = false,
) = show(text, isError, durationMs, errorCode, actionLabel, onAction, retainOnConfigurationChange)

val LocalFeedbackController = staticCompositionLocalOf<FeedbackController?> { null }

/** 只读注入共享的加速图片 OkHttpClient，禁止 UI 组件直接强转 Application 获取依赖。 */
val LocalImageHttpClient = staticCompositionLocalOf<OkHttpClient?> { null }
