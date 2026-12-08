package io.candy.tick.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.SyncFrequency
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberInsetRowIndication
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.MonoTokenStyle
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val RowSideInset = 16.dp
private val IconChipSize = 32.dp

/** 设置项前置图标容器语义：默认低饱和 L2 中性底，少量主入口用主色轻底，警示/清理类用语义浅底。 */
internal enum class SettingIconTone { NEUTRAL, ACCENT, WARNING }

@Composable
internal fun SettingsGroup(
    title: String,
    modifier: Modifier = Modifier,
    topPadding: androidx.compose.ui.unit.Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.subtitle,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
            modifier = Modifier.padding(start = 12.dp, top = topPadding, bottom = 8.dp),
        )
        val motionEnabled = io.candy.tick.ui.common.rememberMotionEnabled()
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

/** 分隔线从行标题起笔，末端与右侧值或开关对齐。 */
@Composable
internal fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = RowSideInset + IconChipSize + 12.dp, end = RowSideInset)
            .height(CandyStroke.Hairline)
            .background(MiuixTheme.colorScheme.dividerLine),
    )
}

/** 低饱和实底图标容器：L2 中性底 / 语义轻底 + 0.5dp 极细描边 + 18dp 线性 Phosphor 图标 */
@Composable
private fun IconChip(icon: ImageVector, tone: SettingIconTone) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val (bg, fg, border) = when (tone) {
        SettingIconTone.NEUTRAL -> Triple(scheme.surfaceContainerHigh, scheme.onSurfaceContainer, scheme.outline)
        SettingIconTone.ACCENT -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary.copy(alpha = 0.18f))
        SettingIconTone.WARNING -> Triple(semantic.warningContainer, semantic.warning, semantic.warning.copy(alpha = 0.22f))
    }
    val shape = RoundedCornerShape(CandyRadius.Inner)
    Box(
        modifier = Modifier
            .padding(end = 4.dp)
            .size(IconChipSize)
            .clip(shape)
            .background(bg, shape)
            .border(CandyStroke.Hairline, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** 设置行：BasicComponent + 低饱和实底图标容器 + 等宽 value 支持 */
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
    inGroup: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val motionEnabled = io.candy.tick.ui.common.rememberMotionEnabled()
    val defaultIndication = LocalIndication.current
    val rowIndication = if (inGroup) rememberInsetRowIndication(cornerRadius = CandyRadius.Control) else defaultIndication
    CompositionLocalProvider(LocalIndication provides rowIndication) {
        BasicComponent(
            modifier = modifier.fillMaxWidth(),
            title = title,
            summary = summary,
            startAction = {
                CompositionLocalProvider(LocalIndication provides defaultIndication) {
                    IconChip(icon = icon, tone = iconTone)
                }
            },
            endActions = {
                CompositionLocalProvider(LocalIndication provides defaultIndication) {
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
                }
            },
            onClick = onClick,
            insideMargin = PaddingValues(
                start = RowSideInset, end = RowSideInset, top = 12.dp, bottom = 12.dp,
            ),
        )
    }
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
    inGroup: Boolean = true,
) {
    SettingRow(
        modifier = Modifier.switchSemantics(checked, enabled).alpha(if (enabled) 1f else 0.6f),
        title = title,
        summary = summary,
        icon = icon,
        iconTone = iconTone,
        animateEnd = false,
        inGroup = inGroup,
        onClick = if (enabled) { { onChange(!checked) } } else null,
        trailing = {
            Switch(
                checked = checked, onCheckedChange = onChange,
                enabled = enabled,
                modifier = Modifier.clearAndSetSemantics { },
            )
        },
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
