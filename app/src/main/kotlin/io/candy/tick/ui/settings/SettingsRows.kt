package io.candy.tick.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.SyncFrequency
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.LocalRootBackdrop
import io.candy.tick.ui.theme.MonoTokenStyle
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlaySpinnerPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val RowSideInset = 16.dp
private val RowIconSize = 20.dp

/** 设置项前置图标语义色：默认 onSurfaceContainer，主入口用 primaryVariant，警示类用 warning。 */
internal enum class SettingIconTone { NEUTRAL, ACCENT, WARNING }

/** 设置项下拉选择行：开启液态玻璃时弹出 [GlassDropdownPreference]，关闭时回退 [OverlaySpinnerPreference]。 */
@Composable
internal fun CandyDropdownRow(
    title: String,
    items: List<DropdownItem>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    summary: String? = null,
    icon: ImageVector? = null,
    insideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
) {
    val startSlot: (@Composable () -> Unit)? = icon?.let {
        { PrefLeadingIcon(icon = it) }
    }
    val rootBackdrop = LocalRootBackdrop.current
    if (LocalGlassEffectEnabled.current && rootBackdrop != null) {
        val currentOnSelectedIndexChange by rememberUpdatedState(onSelectedIndexChange)
        val entry = remember(items, selectedIndex) {
            DropdownEntry(
                items = items.mapIndexed { index, item ->
                    item.copy(
                        selected = index == selectedIndex,
                        onClick = { currentOnSelectedIndexChange(index) },
                    )
                },
            )
        }
        GlassDropdownPreference(
            entry = entry,
            title = title,
            summary = summary,
            backdrop = rootBackdrop,
            startAction = startSlot,
            insideMargin = insideMargin,
        )
    } else {
        OverlaySpinnerPreference(
            title = title,
            summary = summary,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            startAction = startSlot,
            insideMargin = insideMargin,
        )
    }
}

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
            modifier = Modifier.semantics { heading() },
            insideMargin = PaddingValues(start = 12.dp, top = topPadding, bottom = 6.dp),
        )
        CandyCard(modifier = Modifier.fillMaxWidth(), content = content)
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
    enabled: Boolean = true,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val baseTint = when (tone) {
        SettingIconTone.NEUTRAL -> scheme.onSurfaceContainer
        SettingIconTone.ACCENT -> scheme.primaryVariant
        SettingIconTone.WARNING -> semantic.warning
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (enabled) baseTint else baseTint.copy(alpha = 0.38f),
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
    showArrow: Boolean? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val insideMargin = PaddingValues(horizontal = RowSideInset, vertical = 12.dp)
    val useArrow = showArrow ?: (onClick != null && trailing == null)
    val motionEnabled = rememberMotionEnabled()

    val valueContent: @Composable () -> Unit = {
        AnimatedContent(
            targetState = value.orEmpty(),
            contentAlignment = androidx.compose.ui.Alignment.CenterEnd,
            transitionSpec = { statusTextTransition(motionEnabled) },
            label = "settingRowValue",
        ) { shown ->
            if (shown.isNotEmpty()) {
                Text(
                    text = shown,
                    style = if (valueMonospace) MonoTokenStyle else MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (onClick != null && useArrow) {
        ArrowPreference(
            modifier = modifier.fillMaxWidth(),
            title = title,
            summary = summary,
            startAction = { PrefLeadingIcon(icon = icon, tone = iconTone) },
            endActions = {
                if (trailing != null) trailing() else valueContent()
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
            if (trailing != null || value != null) Spacer(Modifier.width(12.dp))
            if (trailing != null) trailing() else valueContent()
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
        modifier = Modifier.fillMaxWidth(),
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        startAction = { PrefLeadingIcon(icon = icon, tone = iconTone, enabled = enabled) },
        insideMargin = PaddingValues(horizontal = RowSideInset, vertical = 12.dp),
    )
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
