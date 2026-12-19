package io.candy.tick.ui.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.ReorderableRowItem
import io.candy.tick.ui.common.ReorderableRowList
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SheetCard

/**
 * 轻量「渠道优先级」拖动排序浮层：
 * - 仅展示当前已开启渠道，不破坏设置主列表的固定顺序；
 * - 复用共享 [ReorderableRowList]，按住右侧把手上下拖动实时换位，松手回写 [StorePreferences.enabledStores]。
 */
@Composable
internal fun StorePrioritySheet(
    show: Boolean,
    enabledStores: List<String>,
    isCustomized: Boolean,
    onDismiss: () -> Unit,
    onCommitOrder: (List<String>) -> Unit,
    onResetDefault: (List<String>) -> Unit,
) {
    val feedback = rememberFeedbackController()
    val resetToast = stringResource(R.string.store_priority_reset_toast)
    val defaultOrder = remember(enabledStores) { StoreCatalog.sortByDefaultPriority(enabledStores) }
    val canReset = isCustomized || (enabledStores.isNotEmpty() && enabledStores != defaultOrder)
    var isDragging by remember { mutableStateOf(false) }

    val rowItems = enabledStores.map { storeId ->
        val desc = StoreCatalog.descriptorOf(storeId)
        val label = desc?.let { stringResource(it.nameRes) } ?: storeId
        ReorderableRowItem(id = storeId, label = label)
    }

    CandyDialog(
        show = show,
        title = stringResource(R.string.store_priority_title),
        summary = stringResource(R.string.store_priority_desc),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val scrollState = rememberScrollState()
            var viewportHeightPx by remember { mutableIntStateOf(0) }

            SheetCard(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .onSizeChanged { viewportHeightPx = it.height },
            ) {
                ReorderableRowList(
                    items = rowItems,
                    onCommitOrder = onCommitOrder,
                    neutralRestingBadge = false,
                    useSheetDivider = true,
                    scrollState = scrollState,
                    viewportHeightPx = viewportHeightPx,
                    onDraggingChange = { isDragging = it },
                    modifier = Modifier.verticalScroll(scrollState, enabled = !isDragging),
                )
            }
            SecondaryButton(
                text = stringResource(R.string.store_priority_reset_default),
                enabled = canReset && !isDragging,
                onClick = {
                    onResetDefault(defaultOrder)
                    feedback.showMessage(resetToast)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
