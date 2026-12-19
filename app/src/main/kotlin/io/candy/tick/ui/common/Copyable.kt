package io.candy.tick.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import io.candy.tick.R
import io.candy.tick.core.ui.FeedbackController
import io.candy.tick.core.ui.LocalFeedbackController
import io.candy.tick.core.ui.showMessage

/**
 * 统一剪贴板复制：顶栏胶囊提示（「已复制XXX」），按需附带触觉反馈（仅长按触发场景使用），
 * 避免依赖 Android 13+ 系统剪贴板浮层导致部分 ROM 无任何视觉确认。
 */
fun copyTextWithFeedback(
    context: Context,
    label: String,
    value: String,
    haptic: HapticFeedback? = null,
    hapticType: HapticFeedbackType? = null,
    feedback: FeedbackController? = null,
) {
    if (value.isBlank()) return
    if (haptic != null && hapticType != null) haptic.performHapticFeedback(hapticType)
    val copied = runCatching {
        val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    }.isSuccess
    if (copied) {
        val msg = context.getString(R.string.toast_copied_item, label)
        if (feedback != null) feedback.showMessage(msg) else Feedback.show(msg)
    } else {
        val msg = context.getString(R.string.copy_failed)
        if (feedback != null) feedback.showMessage(msg, isError = true, errorCode = "E-CLIP")
        else Feedback.show(msg, isError = true, errorCode = "E-CLIP")
    }
}

/**
 * 为纯展示文本附加长按复制能力（无额外点击波纹，不干扰外层纵向滚动）。
 */
fun Modifier.longPressCopy(
    label: String,
    value: String,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled || value.isBlank()) return@composed this
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val feedback = LocalFeedbackController.current
    val actionLabel = stringResource(R.string.action_copy_item, label)
    this
        .pointerInput(label, value) {
            detectTapGestures(
                onLongPress = { copyTextWithFeedback(context, label, value, haptic, HapticFeedbackType.LongPress, feedback) },
            )
        }
        .semantics {
            onLongClick(label = actionLabel) {
                copyTextWithFeedback(context, label, value, haptic, HapticFeedbackType.LongPress, feedback)
                true
            }
        }
}
