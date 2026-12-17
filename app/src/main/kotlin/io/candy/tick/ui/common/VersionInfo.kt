package io.candy.tick.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.util.VersionCompare
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页展开卡版本摘要：
 * - 未关联 / 已是最新 / 可更新保持紧凑单行（可更新在超长版本号时自动拆两行）；
 * - 版本较新 / 无法比较复用详情页同款两行对齐结构与状态轻胶囊，保持全应用视觉与术语统一。
 */
@Composable
fun VersionStatusLine(remoteTag: String, installed: String?, comparison: Int?, modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    val release = VersionCompare.displayVersion(remoteTag)
    val local = installed?.let(VersionCompare::displayVersion)
    val highlight = comparison != null && comparison > 0
    val useTwoLineCompare = local != null && (comparison == null || comparison < 0)

    if (useTwoLineCompare) {
        val releaseLabel = stringResource(R.string.version_release_label)
        val installedLabel = stringResource(R.string.version_installed_label)
        val statusLabel = stringResource(
            if (comparison == null) R.string.version_order_unknown else R.string.version_local_newer,
        )
        val labelStyle = MiuixTheme.textStyles.footnote1
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val labelWidth = rememberVersionLabelWidth(measurer, releaseLabel, installedLabel, labelStyle)
        val firstLineHeight = remember(measurer, density, releaseLabel, labelStyle) {
            measurer.measure(releaseLabel, labelStyle, maxLines = 1, softWrap = false).size.height
        }
        val iconTopPad = with(density) {
            ((firstLineHeight - 12.dp.roundToPx()) / 2f).coerceAtLeast(0f).toDp()
        }
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_tag),
                contentDescription = null,
                tint = scheme.onSurfaceContainerVariant,
                modifier = Modifier.padding(top = iconTopPad).size(12.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VersionRow(releaseLabel, remoteTag, labelWidth, onSecondarySurface = true)
                VersionRow(
                    installedLabel,
                    installed,
                    labelWidth,
                    status = statusLabel,
                    statusTone = if (comparison == null) VersionStatusTone.NEUTRAL else VersionStatusTone.LOCAL_NEWER,
                    onSecondarySurface = true,
                )
            }
        }
        return
    }

    val singleLine = when {
        local == null -> stringResource(R.string.version_latest_only, release)
        // 头部已常驻「可更新」胶囊，展开面板直接给版本跃迁，避免重复表述且信息量更高
        highlight -> "$local → $release"
        else -> stringResource(R.string.version_line, release)
    }
    val stackedLines: Pair<String, String>? = if (highlight && local != null) local to "→ $release" else null
    val textStyle = if (highlight) {
        io.candy.tick.ui.theme.LabelStrongStyle.copy(fontFeatureSettings = "tnum")
    } else {
        MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum")
    }
    val textColor = if (highlight) scheme.primaryVariant else scheme.onBackgroundVariant
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val singleLineSize = remember(measurer, density, singleLine, textStyle) {
        measurer.measure(singleLine, style = textStyle, maxLines = 1, softWrap = false).size
    }
    val iconTopPad = with(density) {
        ((singleLineSize.height - 12.dp.roundToPx()) / 2f).coerceAtLeast(0f).toDp()
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_tag),
            contentDescription = null,
            tint = if (highlight) scheme.primaryVariant else scheme.onSurfaceContainerVariant,
            modifier = Modifier.padding(top = iconTopPad).size(12.dp),
        )
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val useStacked = stackedLines != null && singleLineSize.width > constraints.maxWidth
            if (useStacked) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stackedLines.first,
                        style = textStyle,
                        color = textColor,
                    )
                    Text(
                        text = stackedLines.second,
                        style = textStyle,
                        color = textColor,
                    )
                }
            } else {
                Text(
                    text = singleLine,
                    style = textStyle,
                    color = textColor,
                )
            }
        }
    }
}

/** Both values share a column even when a long version wraps or the system font size changes. */
@Composable
internal fun LinkedVersionSummary(remoteTag: String, local: String?, comparison: Int?) {
    val releaseLabel = stringResource(R.string.version_release_label)
    val installedLabel = stringResource(R.string.version_installed_label)
    val copyLabel = stringResource(R.string.copy_label_version)
    val copyText = remember(releaseLabel, installedLabel, remoteTag, local) {
        buildString {
            append(releaseLabel).append(' ').append(VersionCompare.displayVersion(remoteTag))
            if (local != null) {
                append('\n')
                append(installedLabel).append(' ').append(VersionCompare.displayVersion(local))
            }
        }
    }
    val labelStyle = MiuixTheme.textStyles.footnote1
    val measurer = rememberTextMeasurer()
    val labelWidth = rememberVersionLabelWidth(measurer, releaseLabel, installedLabel, labelStyle)
    val motion = rememberMotionEnabled()
    Column(
        Modifier
            .fillMaxWidth()
            .longPressCopy(copyLabel, copyText)
            .then(if (motion) Modifier.animateContentSize(tween(Motion.PHASE, easing = Motion.Decelerate)) else Modifier),
    ) {
        VersionRow(releaseLabel, remoteTag, labelWidth)
        AnimatedContent(
            targetState = local to comparison,
            contentAlignment = Alignment.CenterStart,
            transitionSpec = {
                statusTextTransition(
                    motion = motion,
                    sizeTransform = androidx.compose.animation.SizeTransform(clip = false) { _, _ ->
                        if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                    },
                )
            },
            label = "linkedVersion",
        ) { (version, order) ->
            if (version != null) {
                val status = when {
                    order == null -> stringResource(R.string.version_order_unknown)
                    order > 0 -> stringResource(R.string.version_local_updatable)
                    order < 0 -> stringResource(R.string.version_local_newer)
                    else -> stringResource(R.string.version_local_current)
                }
                val statusTone = when {
                    order == null -> VersionStatusTone.NEUTRAL
                    order > 0 -> VersionStatusTone.UPDATABLE
                    order < 0 -> VersionStatusTone.LOCAL_NEWER
                    else -> VersionStatusTone.CURRENT
                }
                VersionRow(
                    installedLabel,
                    version,
                    labelWidth,
                    modifier = Modifier.padding(top = 6.dp),
                    status = status,
                    statusTone = statusTone,
                )
            }
        }
    }
}

@Composable
private fun rememberVersionLabelWidth(
    measurer: androidx.compose.ui.text.TextMeasurer,
    releaseLabel: String,
    installedLabel: String,
    labelStyle: androidx.compose.ui.text.TextStyle,
): Dp {
    val density = LocalDensity.current
    return remember(measurer, density, releaseLabel, installedLabel, labelStyle) {
        with(density) {
            maxOf(
                measurer.measure(releaseLabel, labelStyle).size.width,
                measurer.measure(installedLabel, labelStyle).size.width,
            ).toDp()
        }
    }
}

private enum class VersionStatusTone { UPDATABLE, CURRENT, LOCAL_NEWER, NEUTRAL }

@Composable
private fun VersionRow(
    label: String,
    version: String,
    labelWidth: Dp,
    modifier: Modifier = Modifier,
    status: String? = null,
    statusTone: VersionStatusTone = VersionStatusTone.NEUTRAL,
    onSecondarySurface: Boolean = false,
) {
    val scheme = MiuixTheme.colorScheme
    val versionStyle = io.candy.tick.ui.theme.LabelStrongStyle.copy(fontFeatureSettings = "tnum")
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (status == null) {
            Text(
                label,
                modifier = Modifier.width(labelWidth),
                softWrap = false,
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onBackgroundVariant,
            )
            Text(
                text = VersionCompare.displayVersion(version),
                modifier = Modifier.weight(1f),
                style = versionStyle,
                color = scheme.onBackground,
            )
        } else {
            Box(
                modifier = Modifier
                    .width(labelWidth)
                    .heightIn(min = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    label,
                    softWrap = false,
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onBackgroundVariant,
                )
            }
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = VersionCompare.displayVersion(version),
                    style = versionStyle,
                    color = scheme.onBackground,
                )
                VersionStatusPill(
                    text = status,
                    tone = statusTone,
                    onSecondarySurface = onSecondarySurface,
                )
            }
        }
    }
}

@Composable
private fun VersionStatusPill(
    text: String,
    tone: VersionStatusTone,
    onSecondarySurface: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = io.candy.tick.ui.theme.LocalCandySemanticColors.current
    val (bgColor, fgColor) = when (tone) {
        VersionStatusTone.UPDATABLE -> scheme.primaryContainer to scheme.onPrimaryContainer
        VersionStatusTone.CURRENT -> semantic.successContainer to semantic.success
        VersionStatusTone.LOCAL_NEWER -> semantic.warningContainer to semantic.warning
        VersionStatusTone.NEUTRAL -> (if (onSecondarySurface) scheme.surface else scheme.surfaceContainerHigh) to scheme.onBackgroundVariant
    }
    Box(
        modifier = Modifier
            .background(bgColor, CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2,
            color = fgColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}
