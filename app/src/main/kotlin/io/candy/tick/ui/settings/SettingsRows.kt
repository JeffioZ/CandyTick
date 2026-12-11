package io.candy.tick.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.SyncFrequency
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.MonoTokenStyle
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val RowSideInset = 16.dp
private val RowIconSize = 20.dp

/** 设置项前置图标语义色：默认 onSurfaceContainer，主入口用 primaryVariant，警示类用 warning。 */
internal enum class SettingIconTone { NEUTRAL, ACCENT, WARNING }

@Composable
internal fun SettingsGroup(
    title: String,
    modifier: Modifier = Modifier,
    topPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SmallTitle(
            text = title,
            insideMargin = PaddingValues(start = 12.dp, top = topPadding, bottom = 8.dp),
        )
        val motionEnabled = rememberMotionEnabled()
        CandyCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = if (motionEnabled) {
                    Modifier.animateContentSize(tween(Motion.PHASE, easing = Motion.Decelerate))
                } else Modifier,
                content = content,
            )
        }
    }
}

/** 分隔线从行标题起笔（16dp 边距 + 20dp 图标 + 12dp 图文距 = 48dp），使用 Miuix 原生 [HorizontalDivider]。 */
@Composable
internal fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = RowSideInset + RowIconSize + 12.dp, end = RowSideInset),
        thickness = CandyStroke.Hairline,
    )
}

/** 原生 miuix-preference 前置线框图标（零自绘外框；end=4dp 配合 BasicComponent 默认 8dp 凑齐 12dp 图文距）。 */
@Composable
internal fun PrefLeadingIcon(
    icon: ImageVector,
    tone: SettingIconTone = SettingIconTone.NEUTRAL,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val tint = when (tone) {
        SettingIconTone.NEUTRAL -> scheme.onSurfaceContainer
        SettingIconTone.ACCENT -> scheme.primaryVariant
        SettingIconTone.WARNING -> semantic.warning
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .padding(end = 4.dp)
            .size(RowIconSize),
    )
}

/** 设置行：常规跳转项委托原生 [ArrowPreference]（自带右箭头），带自定义尾部或纯展示项委托 [BasicComponent]。 */
@Composable
internal fun SettingRow(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    iconTone: SettingIconTone = SettingIconTone.NEUTRAL,
    summary: String? = null,
    value: String? = null,
    valueMonospace: Boolean = false,
    animateEnd: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val motionEnabled = rememberMotionEnabled()
    val insideMargin = PaddingValues(horizontal = RowSideInset, vertical = 12.dp)

    if (onClick != null && trailing == null) {
        ArrowPreference(
            modifier = modifier.fillMaxWidth(),
            title = title,
            summary = summary,
            startAction = { PrefLeadingIcon(icon = icon, tone = iconTone) },
            endActions = {
                if (value != null) {
                    if (!animateEnd) {
                        Text(
                            text = value,
                            style = if (valueMonospace) MonoTokenStyle else MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        AnimatedContent(
                            targetState = value,
                            contentAlignment = Alignment.CenterEnd,
                            transitionSpec = {
                                statusTextTransition(
                                    motion = motionEnabled,
                                    sizeTransform = SizeTransform(clip = false) { _, _ ->
                                        if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                                    },
                                )
                            },
                            label = "settingRowArrowValue",
                        ) { shown ->
                            Text(
                                text = shown,
                                style = if (valueMonospace) MonoTokenStyle else MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onBackgroundVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            onClick = onClick,
            insideMargin = insideMargin,
        )
        return
    }

    BasicComponent(
        modifier = modifier.fillMaxWidth(),
        title = title,
        summary = summary,
        startAction = { PrefLeadingIcon(icon = icon, tone = iconTone) },
        endActions = {
            if (!animateEnd) {
                if (trailing != null || value != null) Spacer(Modifier.width(12.dp))
                when {
                    trailing != null -> trailing()
                    value != null -> Text(
                        text = value,
                        style = if (valueMonospace) MonoTokenStyle else MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                val lastTrailing = remember { arrayOfNulls<(@Composable () -> Unit)>(1) }
                if (trailing != null) lastTrailing[0] = trailing
                val endKey = when {
                    trailing != null -> "trailing"
                    value != null -> "value:$value"
                    else -> "empty"
                }
                AnimatedContent(
                    targetState = endKey,
                    contentAlignment = Alignment.CenterEnd,
                    transitionSpec = {
                        statusTextTransition(
                            motion = motionEnabled,
                            sizeTransform = SizeTransform(clip = false) { _, _ ->
                                if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                            },
                        )
                    },
                    label = "settingRowEnd",
                ) { key ->
                    when {
                        key == "empty" -> Unit
                        key == "trailing" -> lastTrailing[0]?.let { slot ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(12.dp))
                                slot()
                            }
                        }
                        key.startsWith("value:") -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = key.removePrefix("value:"),
                                style = if (valueMonospace) MonoTokenStyle else MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onBackgroundVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        onClick = onClick,
        insideMargin = insideMargin,
    )
}

@Composable
internal fun SwitchRow(
    title: String,
    icon: ImageVector,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    iconTone: SettingIconTone = SettingIconTone.NEUTRAL,
    summary: String? = null,
    enabled: Boolean = true,
) {
    SwitchPreference(
        modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.6f),
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        startAction = { PrefLeadingIcon(icon = icon, tone = iconTone) },
        insideMargin = PaddingValues(horizontal = RowSideInset, vertical = 12.dp),
    )
}

/** 读屏聚焦整行，同时保留开关本身的拖动手势。 */
internal fun Modifier.switchSemantics(checked: Boolean, enabled: Boolean = true): Modifier =
    semantics(mergeDescendants = true) {
        role = Role.Switch
        toggleableState = ToggleableState(checked)
        if (!enabled) disabled()
    }

@Composable
internal fun frequencyLabel(frequency: SyncFrequency): String = stringResource(
    when (frequency) {
        SyncFrequency.ON_OPEN -> R.string.frequency_on_open
        SyncFrequency.EVERY_6_HOURS -> R.string.frequency_6h
        SyncFrequency.EVERY_12_HOURS -> R.string.frequency_12h
        SyncFrequency.DAILY -> R.string.frequency_daily
    },
)
