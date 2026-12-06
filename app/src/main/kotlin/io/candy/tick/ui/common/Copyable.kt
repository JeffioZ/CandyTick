package io.candy.tick.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import io.candy.tick.R

/**
 * 统一剪贴板复制：震动反馈 + 顶栏胶囊提示（「已复制XXX」），
 * 避免依赖 Android 13+ 系统剪贴板浮层导致部分 ROM 无任何视觉确认。
 */
fun copyTextWithFeedback(
    context: Context,
    haptic: HapticFeedback,
    label: String,
    value: String,
) {
    if (value.isBlank()) return
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    val copied = runCatching {
        val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    }.isSuccess
    if (copied) {
        Feedback.show(context.getString(R.string.toast_copied_item, label))
    } else {
        Feedback.show(context.getString(R.string.copy_failed), isError = true, errorCode = "E-CLIP")
    }
}

/**
 * 为纯展示文本附加长按复制能力（无额外点击波纹，不干扰外层纵向滚动）。
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.longPressCopy(
    label: String,
    value: String,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled || value.isBlank()) return@composed this
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    this.combinedClickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = {},
        onLongClickLabel = stringResource(R.string.action_copy_item, label),
        onLongClick = { copyTextWithFeedback(context, haptic, label, value) },
    )
}
