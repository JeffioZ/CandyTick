package io.candy.tick.ui.common

import android.content.Context
import android.net.ConnectivityManager
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.MeteredDownloadPolicy
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
 * 移动网络下载确认浮层（仓库 Release APK 与本机应用批量更新共用）。
 */
@Composable
fun MeteredDownloadConfirmSheet(
    show: Boolean,
    sizeBytes: Long?,
    isBatch: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MiuixTheme.colorScheme
    // 退场动画期间保留最后一次展示的体积与批量标识，避免关闭瞬间正文闪跳
    var cachedSizeBytes by remember { mutableStateOf(sizeBytes) }
    var cachedIsBatch by remember { mutableStateOf(isBatch) }
    androidx.compose.runtime.SideEffect {
        if (show) {
            cachedSizeBytes = sizeBytes
            cachedIsBatch = isBatch
        }
    }
    val displayBytes = if (show) sizeBytes else cachedSizeBytes
    val displayIsBatch = if (show) isBatch else cachedIsBatch
    CandySheet(
        show = show,
        title = stringResource(R.string.store_metered_confirm_title),
        onDismissRequest = onDismiss,
    ) {
        val bytes = displayBytes ?: 0L
        val msg = when {
            bytes > 0L && displayIsBatch -> stringResource(R.string.store_metered_confirm_all, Formatter.formatShortFileSize(context, bytes))
            bytes > 0L -> stringResource(R.string.store_metered_confirm, Formatter.formatShortFileSize(context, bytes))
            else -> stringResource(R.string.store_metered_confirm_unknown)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = msg,
                style = MiuixTheme.textStyles.body2,
                color = scheme.onSurfaceContainerVariant,
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrimaryButton(
                    text = stringResource(R.string.store_metered_continue),
                    onClick = onConfirm,
                    modifier = Modifier.fillMaxWidth(),
                )
                SecondaryButton(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
