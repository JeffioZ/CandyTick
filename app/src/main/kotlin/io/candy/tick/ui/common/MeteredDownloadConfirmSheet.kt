package io.candy.tick.ui.common

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.MeteredDownloadPolicy
import io.candy.tick.util.CountFormat
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

fun isMeteredNetwork(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    return runCatching { cm?.isActiveNetworkMetered ?: true }.getOrDefault(true)
}

fun shouldPromptMeteredDownload(
    context: Context,
    policy: MeteredDownloadPolicy,
    sizeBytes: Long?,
): Boolean {
    if (!isMeteredNetwork(context)) return false
    return policy.requiresConfirmation(sizeBytes)
}

/**
 * 移动网络下载确认弹窗（仓库 Release APK 与本机应用批量更新共用）：
 * 采用 Miuix 原生 [OverlayDialog]（L3 实底 + 冷墨遮罩 + 原生 [TextButton] 双按钮）。
 */
@Composable
fun MeteredDownloadConfirmSheet(
    show: Boolean,
    sizeBytes: Long?,
    isBatch: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 退场动画期间保留最后一次展示的体积与批量标识，避免关闭瞬间正文闪跳
    var cachedSizeBytes by remember { mutableStateOf(sizeBytes) }
    var cachedIsBatch by remember { mutableStateOf(isBatch) }
    SideEffect {
        if (show) {
            cachedSizeBytes = sizeBytes
            cachedIsBatch = isBatch
        }
    }
    val displayBytes = if (show) sizeBytes else cachedSizeBytes
    val displayIsBatch = if (show) isBatch else cachedIsBatch
    val bytes = displayBytes ?: 0L
    val msg = when {
        bytes > 0L && displayIsBatch -> stringResource(R.string.store_metered_confirm_all, CountFormat.formatBytes(bytes))
        bytes > 0L -> stringResource(R.string.store_metered_confirm, CountFormat.formatBytes(bytes))
        else -> stringResource(R.string.store_metered_confirm_unknown)
    }

    CandyConfirmDialog(
        show = show,
        title = stringResource(R.string.store_metered_confirm_title),
        summary = msg,
        onDismissRequest = onDismiss,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CandyConfirmButton(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            CandyConfirmButton(
                text = stringResource(R.string.store_metered_continue),
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
            )
        }
    }
}
