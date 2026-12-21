package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.LabelStrongStyle
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.OpticalCenterLineHeightStyle
import io.candy.tick.util.CountFormat
import top.yukonga.miuix.kmp.basic.Icon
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
    channelHost: String? = null,
    showChannel: Boolean = false,
    channelPending: Boolean = false,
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

    // 进入解析态时首帧即展示「正在获取下载地址…」，并至少停留 450ms（覆盖卡片展开动效），
    // 保证单向流转（获取地址 → 真实进度），消除先 0% 再 600ms 后反悔切回解析态的跳变与快接口闪灭
    var showResolvingHint by remember { mutableStateOf(resolving) }
    var resolvingHintShownAt by remember { mutableLongStateOf(if (resolving) SystemClock.uptimeMillis() else 0L) }
    LaunchedEffect(resolving, motion) {
        if (resolving) {
            if (!showResolvingHint) {
                showResolvingHint = true
                resolvingHintShownAt = SystemClock.uptimeMillis()
            }
        } else if (showResolvingHint) {
            if (motion) {
                val remaining = 450L - (SystemClock.uptimeMillis() - resolvingHintShownAt)
                if (remaining > 0L) kotlinx.coroutines.delay(remaining)
            }
            showResolvingHint = false
        }
    }

    val clampedProgress = progress?.coerceIn(0f, 1f)
    val resolvingHintActive = showResolvingHint && !verifying
    val determinate = !resolving && !verifying && clampedProgress != null
    val showDeterminateFrame = determinate && !resolvingHintActive
    // 保持最近一次真实定长进度：进入 verifying 淡出定长层时不倒缩回 0，解析中则保持 0f 待切入后平滑起跑
    val barTarget = when {
        showDeterminateFrame -> clampedProgress
        verifying -> clampedProgress ?: 1f
        else -> 0f
    }
    val barState = animateFloatAsState(
        targetValue = barTarget,
        animationSpec = if (motion) tween(Motion.PROGRESS, easing = LinearEasing) else snap(),
        label = "downloadProgress",
    )
    val showIndeterminate = !showDeterminateFrame && motion
    val indeterminateAlpha by animateFloatAsState(
        targetValue = if (showIndeterminate) 1f else 0f,
        animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
        label = "downloadIndeterminateAlpha",
    )
    val determinateAlpha by animateFloatAsState(
        targetValue = if (showDeterminateFrame || !motion) 1f else 0f,
        animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
        label = "downloadDeterminateAlpha",
    )
    val trackOnlyBarColors = if (resolvedTrackColor != null) {
        ProgressIndicatorDefaults.progressIndicatorColors(
            foregroundColor = Color.Transparent,
            backgroundColor = resolvedTrackColor,
        )
    } else {
        ProgressIndicatorDefaults.progressIndicatorColors(
            foregroundColor = Color.Transparent,
        )
    }
    val transparentTrackBarColors = ProgressIndicatorDefaults.progressIndicatorColors(
        backgroundColor = Color.Transparent,
    )

    // 左侧主状态位（百分比 / 获取地址 / 准备中 / 校验中）统一使用 13sp Medium + onSurfaceContainer，
    // 右侧体积保持 12sp 浅灰次级样式，切态时字号/字重/颜色/行高完全一致，消除视觉跳变
    val headerLineHeight = LabelStrongStyle.lineHeight
    val primaryStatusStyle = LabelStrongStyle.copy(
        fontFeatureSettings = "tnum",
        lineHeightStyle = OpticalCenterLineHeightStyle,
    )
    val metaStyle = MiuixTheme.textStyles.footnote2.copy(
        lineHeight = headerLineHeight,
        fontFeatureSettings = "tnum",
        lineHeightStyle = OpticalCenterLineHeightStyle,
    )

    val phaseKey = when {
        verifying -> "verifying"
        resolvingHintActive -> "resolving"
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
            verticalArrangement = Arrangement.spacedBy(if (showChannel) 4.dp else 6.dp),
        ) {
            AnimatedContent(
                targetState = phaseKey,
                contentAlignment = Alignment.CenterStart,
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
                                style = primaryStatusStyle,
                                color = scheme.onSurfaceContainer,
                                maxLines = 1,
                                softWrap = false,
                            )
                            if (bytesText != null) {
                                Text(
                                    text = bytesText,
                                    style = metaStyle,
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
                        style = primaryStatusStyle,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    "resolving" -> Text(
                        text = stringResource(R.string.store_resolving_download),
                        style = primaryStatusStyle,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    "bytesOnly" -> Text(
                        text = stringResource(R.string.download_progress_bytes_only, CountFormat.formatBytes(bytesRead)),
                        style = primaryStatusStyle,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    else -> Text(
                        text = stringResource(R.string.download_in_progress),
                        style = primaryStatusStyle,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            CandyDualModeProgressBar(
                progress = { barState.value },
                determinateAlpha = determinateAlpha,
                indeterminateAlpha = indeterminateAlpha,
                showDeterminateSemantics = showDeterminateFrame || !motion,
                showIndeterminateSemantics = showIndeterminate,
                trackOnlyBarColors = trackOnlyBarColors,
                transparentTrackBarColors = transparentTrackBarColors,
            )

            if (showChannel) {
                val channelState = when {
                    channelPending -> "pending"
                    !channelHost.isNullOrBlank() -> "accel:$channelHost"
                    else -> "direct"
                }
                AnimatedContent(
                    targetState = channelState,
                    contentAlignment = Alignment.CenterStart,
                    transitionSpec = { statusTextTransition(motion) },
                    modifier = Modifier.fillMaxWidth(),
                    label = "downloadChannelRow",
                ) { stateKey ->
                    val isPending = stateKey == "pending"
                    val isAccel = stateKey.startsWith("accel:")
                    val host = if (isAccel) stateKey.removePrefix("accel:") else null
                    val iconTint = when {
                        isPending -> scheme.onBackgroundVariant.copy(alpha = 0.72f)
                        isAccel -> scheme.primaryVariant
                        else -> scheme.onBackgroundVariant
                    }
                    val textColor = if (isPending) {
                        scheme.onBackgroundVariant.copy(alpha = 0.72f)
                    } else {
                        scheme.onBackgroundVariant
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(
                                if (isPending || isAccel) R.drawable.ic_rocket else R.drawable.ic_globe,
                            ),
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = when {
                                isPending -> stringResource(R.string.accel_download_connecting)
                                host != null -> stringResource(R.string.accel_download_via, host)
                                else -> stringResource(R.string.accel_download_direct)
                            },
                            style = MiuixTheme.textStyles.footnote2.copy(
                                fontFeatureSettings = "tnum",
                                lineHeightStyle = OpticalCenterLineHeightStyle,
                            ),
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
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
            val indication = androidx.compose.foundation.LocalIndication.current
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
                Box(
                    modifier = Modifier
                        .offset(x = 6.dp)
                        .squircleClip(io.candy.tick.ui.theme.CandyRadius.Compact)
                        .indication(cancelPressSrc, indication)
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (visuallyEnabled) scheme.primaryVariant else scheme.disabledOnSecondaryVariant,
                    )
                }
            }
        }
    }
}

/**
 * 全站共享双态线性进度条（基于 Miuix 原生 [LinearProgressIndicator]）：
 * 固定实底空轨 + 定长/不定长前景交叉淡化 + 0% 左端圆帽平滑隐藏；
 * 仅当前活跃前景层保留无障碍进度语义，供下载进度条（默认 4dp）与商店扫描条（2dp）共用。
 */
@Composable
internal fun CandyDualModeProgressBar(
    progress: () -> Float,
    determinateAlpha: Float,
    indeterminateAlpha: Float,
    showDeterminateSemantics: Boolean,
    showIndeterminateSemantics: Boolean,
    trackOnlyBarColors: top.yukonga.miuix.kmp.basic.ProgressIndicatorColors,
    transparentTrackBarColors: top.yukonga.miuix.kmp.basic.ProgressIndicatorColors,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified,
) {
    val barModifier = if (height != androidx.compose.ui.unit.Dp.Unspecified) {
        Modifier.fillMaxWidth().height(height)
    } else {
        Modifier.fillMaxWidth()
    }
    Box(modifier = modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            progress = { 0f },
            colors = trackOnlyBarColors,
            modifier = barModifier.clearAndSetSemantics {},
        )
        if (determinateAlpha > 0.001f) {
            LinearProgressIndicator(
                progress = progress,
                colors = transparentTrackBarColors,
                modifier = barModifier
                    .then(if (!showDeterminateSemantics) Modifier.clearAndSetSemantics {} else Modifier)
                    .graphicsLayer {
                        val capVisibility = (progress() / 0.005f).coerceIn(0f, 1f)
                        alpha = determinateAlpha * capVisibility
                    },
            )
        }
        if (indeterminateAlpha > 0.001f) {
            LinearProgressIndicator(
                progress = null,
                colors = transparentTrackBarColors,
                modifier = barModifier
                    .then(if (!showIndeterminateSemantics) Modifier.clearAndSetSemantics {} else Modifier)
                    .graphicsLayer { alpha = indeterminateAlpha },
            )
        }
    }
}
