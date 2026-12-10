package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.LabelStrongStyle
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.util.CountFormat
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 统一下载进度行（方案 C · 头卡更新 / 版本卡片 / App 自更新 / 商店卡片 / 商店弹层共用）：
 * - 左侧双行（上行左百分比 + 右紧凑体积 / 阶段文案，下行满宽 4dp 轨道），右侧独立 48×48dp 垂直居中取消列；
 * - 1.0x 字号下与 48dp「下载」主按钮严格等高零跳动，1.3x–1.5x 大字号自然撑高且绝不挤压进度条或热区；
 * - 无取消列（如商店卡片主行已有取消胶囊）时，左侧双行自动撑满 100% 宽度；
 * - 全阶段轨道常驻（准备中 / 未知大小 / 校验中切不定长条，下载中走 Lambda 平滑插值），消除结构跳变。
 */
@Composable
internal fun DownloadProgress(
    progress: Float?,
    bytesRead: Long = 0L,
    totalBytes: Long = 0L,
    resolving: Boolean = false,
    verifying: Boolean = false,
    onCancel: (() -> Unit)? = null,
    cancelEnabled: Boolean = true,
    onSheet: Boolean = false,
    trackColor: Color? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val resolvedTrackColor = trackColor ?: if (onSheet) {
        if (LocalDarkTheme.current) scheme.surfaceContainer else scheme.surfaceContainerHigh
    } else null
    val barColors = if (resolvedTrackColor != null) {
        ProgressIndicatorDefaults.progressIndicatorColors(backgroundColor = resolvedTrackColor)
    } else {
        ProgressIndicatorDefaults.progressIndicatorColors()
    }

    var showResolvingHint by remember { mutableStateOf(false) }
    LaunchedEffect(resolving) {
        if (resolving) {
            kotlinx.coroutines.delay(600L)
            showResolvingHint = true
        } else {
            showResolvingHint = false
        }
    }

    val clampedProgress = progress?.coerceIn(0f, 1f)
    val determinate = !resolving && !verifying && clampedProgress != null
    // 解析初期（< 600ms）若已知包总大小，上下同态以 0% + 0 B / totalBytes + 0f 定长空轨起手，
    // 消除「正在下载…」文案一闪而过以及不定长蓝块硬切回空轨的跳变
    val showDeterminateFrame = determinate || (resolving && !showResolvingHint && !verifying && totalBytes > 0L)
    val barState = animateFloatAsState(
        targetValue = if (determinate) clampedProgress else 0f,
        animationSpec = if (motion) tween(Motion.PROGRESS, easing = LinearEasing) else snap(),
        label = "downloadProgress",
    )

    val phaseKey = when {
        verifying -> "verifying"
        resolving && showResolvingHint -> "resolving"
        showDeterminateFrame -> "determinate"
        bytesRead > 0L -> "bytesOnly"
        else -> "starting"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onCancel != null) Modifier.heightIn(min = 48.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AnimatedContent(
                targetState = phaseKey,
                transitionSpec = { statusTextTransition(motion) },
                modifier = Modifier.fillMaxWidth(),
                label = "downloadProgressHeader",
            ) { mode ->
                when (mode) {
                    "determinate" -> {
                        val frac = if (determinate) clampedProgress else 0f
                        val percentText = stringResource(R.string.download_progress_percent, (frac * 100).toInt())
                        val effectiveBytesRead = when {
                            !determinate -> 0L
                            bytesRead > 0L -> bytesRead
                            else -> (totalBytes * frac.toDouble()).toLong()
                        }
                        val bytesText = if (totalBytes > 0L) {
                            CountFormat.formatByteProgress(effectiveBytesRead, totalBytes)
                        } else null
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = percentText,
                                style = LabelStrongStyle.copy(fontFeatureSettings = "tnum"),
                                color = scheme.onSurfaceContainer,
                                maxLines = 1,
                                softWrap = false,
                            )
                            if (bytesText != null) {
                                Text(
                                    text = bytesText,
                                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.onBackgroundVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    "verifying" -> Text(
                        text = stringResource(R.string.download_verifying),
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    "resolving" -> Text(
                        text = stringResource(R.string.store_resolving_download),
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    "bytesOnly" -> Text(
                        text = stringResource(R.string.download_progress_bytes_only, CountFormat.formatBytes(bytesRead)),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    else -> Text(
                        text = stringResource(R.string.download_in_progress),
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (showDeterminateFrame) {
                LinearProgressIndicator(
                    progress = { barState.value },
                    colors = barColors,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(
                    progress = null,
                    colors = barColors,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (onCancel != null) {
            Spacer(Modifier.width(12.dp))
            // 防切态误触：刚从主按钮切入下载态的 250ms 内忽略连点，避免把刚发起的下载瞬间取消
            var cancelArmed by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(250L)
                cancelArmed = true
            }
            val visuallyEnabled = cancelEnabled && !verifying
            val cancelPressSrc = remember { MutableInteractionSource() }
            val cancelPressed by cancelPressSrc.collectIsPressedAsState()
            val pressAlpha = animateFloatAsState(
                targetValue = if (cancelPressed) 0.50f else 1f,
                animationSpec = if (motion) tween(Motion.PRESS) else snap(),
                label = "cancelPressAlpha",
            )
            val pressScale = animateFloatAsState(
                targetValue = if (cancelPressed && motion) 0.94f else 1f,
                animationSpec = if (motion) tween(Motion.PRESS) else snap(),
                label = "cancelPressScale",
            )
            // 纯文字轻按压反馈（仅降透明+微缩，不弹灰底方块），避免松手整行淡出瞬间出现灰块闪烁
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(
                        enabled = visuallyEnabled && cancelArmed,
                        interactionSource = cancelPressSrc,
                        indication = null,
                        role = Role.Button,
                        onClick = onCancel,
                    ),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    text = stringResource(R.string.cancel),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.primaryVariant,
                    modifier = Modifier.graphicsLayer {
                        alpha = if (!visuallyEnabled) 0.38f else pressAlpha.value
                        scaleX = pressScale.value
                        scaleY = pressScale.value
                    },
                )
            }
        }
    }
}
