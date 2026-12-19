package io.candy.tick.ui.store

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.candy.tick.ui.common.CandySegmentedTabRow
import top.yukonga.miuix.kmp.blur.Backdrop

internal data class StoreTabItem(
    val label: String,
    val count: Int,
)

/**
 * 商店页 3 槽分段页签（委托 [CandySegmentedTabRow]）：
 * 与详情页、发现页统一轨道/滑块配色与 48dp 触控热区，计数直接拼入纯文字文案。
 */
@Composable
internal fun StoreTabs(
    selected: StoreFilterTab,
    items: Map<StoreFilterTab, StoreTabItem>,
    onSelect: (StoreFilterTab) -> Unit,
    modifier: Modifier = Modifier,
    orderedTabs: List<StoreFilterTab> = StoreFilterTab.entries,
    backdrop: Backdrop? = null,
) {
    val labels = remember(items, orderedTabs) {
        orderedTabs.map { tab ->
            val item = items[tab]
            val base = item?.label.orEmpty()
            val count = item?.count ?: 0
            if (count > 0) "$base $count" else base
        }
    }
    val selectedIndex = orderedTabs.indexOf(selected).coerceAtLeast(0)

    CandySegmentedTabRow(
        tabs = labels,
        selectedIndex = selectedIndex,
        onSelect = { idx ->
            orderedTabs.getOrNull(idx)?.let { target ->
                if (target != selected) onSelect(target)
            }
        },
        modifier = modifier,
        backdrop = backdrop,
    )
}
