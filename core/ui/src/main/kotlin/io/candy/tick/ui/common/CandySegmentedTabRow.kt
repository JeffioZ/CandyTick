package io.candy.tick.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.SegmentedTabTheme
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全应用统一分段页签（商店 / 分析 / 发现共用）：
 * - 开启液态玻璃且提供 [backdrop] 时渲染 Miuix 原生 [GlassSegmentedTabRow]（42dp 高、无额外投影）；
 * - 否则回退 Miuix 原生 [TabRowWithContour]（48dp 触控高、L2 轨道 + L1/L3 滑块）。
 */
@Composable
fun CandySegmentedTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val trackColor = if (dark) scheme.surfaceContainer else scheme.surfaceContainerHigh
    val thumbColor = if (dark) scheme.surfaceContainerHighest else scheme.surface
    SegmentedTabTheme {
        if (LocalGlassEffectEnabled.current && backdrop != null) {
            GlassSegmentedTabRow(
                tabs = tabs,
                selectedIndex = selectedIndex,
                onSelect = onSelect,
                backdrop = backdrop,
                modifier = modifier.fillMaxWidth(),
                surfaceAlpha = 1f,
                shadow = null,
                height = 42.dp,
                trackColor = trackColor,
                selectedContentColor = scheme.onSurface,
                contentColor = scheme.onBackgroundVariant,
            )
        } else {
            TabRowWithContour(
                tabs = tabs,
                selectedTabIndex = selectedIndex,
                onTabSelected = onSelect,
                modifier = modifier,
                height = 48.dp,
                cornerRadius = CandyRadius.Compact,
                colors = TabRowDefaults.tabRowColors(
                    backgroundColor = trackColor,
                    contentColor = scheme.onBackgroundVariant,
                    selectedBackgroundColor = thumbColor,
                    selectedContentColor = scheme.onSurface,
                ),
            )
        }
    }
}
