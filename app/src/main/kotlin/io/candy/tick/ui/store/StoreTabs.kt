package io.candy.tick.ui.store

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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

internal data class StoreTabItem(
    val label: String,
    val count: Int,
)

/**
 * 商店页 3 槽分段页签（100% Miuix 原生 [TabRowWithContour]）：
 * 与详情页、发现页统一轨道/滑块配色与 48dp 触控热区，计数直接拼入纯文字文案。
 */
@Composable
internal fun StoreTabs(
    selected: StoreFilterTab,
    items: List<StoreTabItem>,
    onSelect: (StoreFilterTab) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val trackColor = if (dark) scheme.surfaceContainer else scheme.surfaceContainerHigh
    val thumbColor = if (dark) scheme.surfaceContainerHighest else scheme.surface
    val tabs = StoreFilterTab.entries
    val labels = remember(items, tabs) {
        tabs.indices.map { idx ->
            val item = items.getOrNull(idx)
            val base = item?.label.orEmpty()
            val count = item?.count ?: 0
            if (count > 0) "$base $count" else base
        }
    }

    SegmentedTabTheme {
        if (LocalGlassEffectEnabled.current && backdrop != null) {
            GlassSegmentedTabRow(
                tabs = labels,
                selectedIndex = selected.ordinal,
                onSelect = { idx ->
                    tabs.getOrNull(idx)?.let { target ->
                        if (target != selected) onSelect(target)
                    }
                },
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
                tabs = labels,
                selectedTabIndex = selected.ordinal,
                onTabSelected = { idx ->
                    tabs.getOrNull(idx)?.let { target ->
                        if (target != selected) onSelect(target)
                    }
                },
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
