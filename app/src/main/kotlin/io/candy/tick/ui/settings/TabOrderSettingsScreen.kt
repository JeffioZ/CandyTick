package io.candy.tick.ui.settings

import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.model.TabOrderPreferences
import io.candy.tick.ui.common.CompactTextAction
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.ReorderableRowItem
import io.candy.tick.ui.common.ReorderableRowList
import io.candy.tick.ui.common.TextActionInset
import io.candy.tick.ui.common.compactTouchHeight
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LabelStrongStyle
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置 › 页签顺序：统一调整底部导航与 3 处高频分段页签的展示顺序。
 * - 按默认底栏顺序列出 4 组卡片（底部导航 / 仓库详情 / 商店更新 / 应用分析），顺序固定不随底栏拖动跳动；
 * - 每组第一个可见项自动挂「默认」轻胶囊；商店总开关关闭时底栏「商店」标灰「已关闭」并顺延默认标记。
 */
@Composable
fun TabOrderSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as CandyTickApp
    val scope = rememberCoroutineScope()
    val scheme = MiuixTheme.colorScheme

    val appState by app.container.appStateStore.state.collectAsStateWithLifecycle()
    val tabOrder = appState.settings.tabOrder
    val storeEnabled = appState.settings.storePrefs.enabled

    var activeDragGroup by remember { mutableStateOf<String?>(null) }

    fun updateTabOrder(transform: (TabOrderPreferences) -> TabOrderPreferences) {
        scope.launch {
            app.container.repoRepository.updateSettings { s ->
                s.copy(tabOrder = transform(s.tabOrder))
            }
        }
    }

    val feedback = rememberFeedbackController()
    val resetToast = stringResource(R.string.tab_order_reset_toast)
    val defaultPillLabel = stringResource(R.string.tab_order_default_badge)
    val offPillLabel = stringResource(R.string.tab_order_off_badge)

    val bottomNavLabels = mapOf(
        "REPOS" to stringResource(R.string.nav_tab_repos),
        "STORE" to stringResource(R.string.nav_tab_store),
        "INSPECT" to stringResource(R.string.nav_inspect),
        "SETTINGS" to stringResource(R.string.settings_title),
    )
    val detailLabels = mapOf(
        "README" to stringResource(R.string.detail_readme),
        "RELEASES" to stringResource(R.string.detail_releases),
        "COMMITS" to stringResource(R.string.detail_commits),
    )
    val storeLabels = mapOf(
        "UPDATABLE" to stringResource(R.string.store_tab_updatable_name),
        "ALL_INSTALLED" to stringResource(R.string.store_tab_all_name),
        "SKIPPED" to stringResource(R.string.store_tab_skipped_name),
    )
    val inspectLabels = mapOf(
        "APPS" to stringResource(R.string.inspect_subtab_apps),
        "SNAPSHOT" to stringResource(R.string.inspect_subtab_snapshot),
    )

    val bottomNavOrder = remember(tabOrder.bottomNav) { tabOrder.normalizedBottomNav() }
    val detailOrder = remember(tabOrder.detail) { tabOrder.normalizedDetail() }
    val storeOrder = remember(tabOrder.store) { tabOrder.normalizedStore() }
    val inspectOrder = remember(tabOrder.inspect) { tabOrder.normalizedInspect() }

    val bottomNavItems = remember(bottomNavOrder, bottomNavLabels, storeEnabled) {
        bottomNavOrder.map { id ->
            ReorderableRowItem(
                id = id,
                label = bottomNavLabels[id] ?: id,
                muted = id == "STORE" && !storeEnabled,
            )
        }
    }
    val detailItems = remember(detailOrder, detailLabels) {
        detailOrder.map { id -> ReorderableRowItem(id = id, label = detailLabels[id] ?: id) }
    }
    val storeItems = remember(storeOrder, storeLabels) {
        storeOrder.map { id -> ReorderableRowItem(id = id, label = storeLabels[id] ?: id) }
    }
    val inspectItems = remember(inspectOrder, inspectLabels) {
        inspectOrder.map { id -> ReorderableRowItem(id = id, label = inspectLabels[id] ?: id) }
    }

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_tab_order),
        onBack = onBack,
        userScrollEnabled = activeDragGroup == null,
    ) {
        item(key = "intro") {
            Text(
                text = stringResource(R.string.tab_order_intro),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 0.dp),
            )
        }

        // 1. 底部导航
        item(key = "group_bottom_nav") {
            val defaultIdx = remember(bottomNavItems) {
                bottomNavItems.indexOfFirst { !it.muted }.coerceAtLeast(0)
            }
            TabOrderGroupCard(
                title = stringResource(R.string.tab_order_group_bottom_nav),
                topPadding = 14.dp,
                canReset = tabOrder.isBottomNavCustomized,
                onReset = {
                    updateTabOrder { it.copy(bottomNav = emptyList()) }
                    feedback.showMessage(resetToast)
                },
                items = bottomNavItems,
                defaultBadgeIndex = defaultIdx,
                defaultPillLabel = defaultPillLabel,
                offPillLabel = offPillLabel,
                onCommitOrder = { next ->
                    updateTabOrder { it.copy(bottomNav = TabOrderPreferences.compact(next, TabOrderPreferences.DEFAULT_BOTTOM_NAV)) }
                },
                onDraggingChange = { dragging ->
                    activeDragGroup = if (dragging) "bottom_nav" else activeDragGroup?.takeUnless { it == "bottom_nav" }
                },
            )
        }

        // 2. 仓库详情（对应默认底栏第 1 位：订阅）
        item(key = "group_detail") {
            TabOrderGroupCard(
                title = stringResource(R.string.tab_order_group_detail),
                canReset = tabOrder.isDetailCustomized,
                onReset = {
                    updateTabOrder { it.copy(detail = emptyList()) }
                    feedback.showMessage(resetToast)
                },
                items = detailItems,
                defaultBadgeIndex = 0,
                defaultPillLabel = defaultPillLabel,
                offPillLabel = offPillLabel,
                onCommitOrder = { next ->
                    updateTabOrder { it.copy(detail = TabOrderPreferences.compact(next, TabOrderPreferences.DEFAULT_DETAIL)) }
                },
                onDraggingChange = { dragging ->
                    activeDragGroup = if (dragging) "detail" else activeDragGroup?.takeUnless { it == "detail" }
                },
            )
        }

        // 3. 商店更新（对应默认底栏第 2 位：商店）
        item(key = "group_store") {
            TabOrderGroupCard(
                title = stringResource(R.string.tab_order_group_store),
                statusBadge = if (!storeEnabled) offPillLabel else null,
                canReset = tabOrder.isStoreCustomized,
                onReset = {
                    updateTabOrder { it.copy(store = emptyList()) }
                    feedback.showMessage(resetToast)
                },
                items = storeItems,
                defaultBadgeIndex = 0,
                defaultPillLabel = defaultPillLabel,
                offPillLabel = offPillLabel,
                onCommitOrder = { next ->
                    updateTabOrder { it.copy(store = TabOrderPreferences.compact(next, TabOrderPreferences.DEFAULT_STORE)) }
                },
                onDraggingChange = { dragging ->
                    activeDragGroup = if (dragging) "store" else activeDragGroup?.takeUnless { it == "store" }
                },
            )
        }

        // 4. 应用分析（对应默认底栏第 3 位：分析）
        item(key = "group_inspect") {
            TabOrderGroupCard(
                title = stringResource(R.string.tab_order_group_inspect),
                canReset = tabOrder.isInspectCustomized,
                onReset = {
                    updateTabOrder { it.copy(inspect = emptyList()) }
                    feedback.showMessage(resetToast)
                },
                items = inspectItems,
                defaultBadgeIndex = 0,
                defaultPillLabel = defaultPillLabel,
                offPillLabel = offPillLabel,
                onCommitOrder = { next ->
                    updateTabOrder { it.copy(inspect = TabOrderPreferences.compact(next, TabOrderPreferences.DEFAULT_INSPECT)) }
                },
                onDraggingChange = { dragging ->
                    activeDragGroup = if (dragging) "inspect" else activeDragGroup?.takeUnless { it == "inspect" }
                },
            )
        }
    }
}

@Composable
private fun TabOrderGroupCard(
    title: String,
    canReset: Boolean,
    onReset: () -> Unit,
    items: List<ReorderableRowItem>,
    defaultBadgeIndex: Int,
    defaultPillLabel: String,
    offPillLabel: String,
    onCommitOrder: (List<String>) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    topPadding: Dp = 18.dp,
    statusBadge: String? = null,
) {
    val scheme = MiuixTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(topPadding))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 0.dp, bottom = 4.dp)
                .heightIn(min = 24.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.subtitle,
                    color = scheme.onBackgroundVariant,
                    maxLines = 1,
                    modifier = Modifier.semantics { heading() },
                )
                if (statusBadge != null) {
                    TabOrderMicroPill(
                        text = statusBadge,
                        containerColor = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurfaceContainerVariant,
                    )
                }
            }
            val resetMotion = rememberMotionEnabled()
            androidx.compose.animation.AnimatedVisibility(
                visible = canReset,
                enter = if (resetMotion) {
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(Motion.MICRO))
                } else {
                    androidx.compose.animation.EnterTransition.None
                },
                exit = if (resetMotion) {
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(Motion.PRESS))
                } else {
                    androidx.compose.animation.ExitTransition.None
                },
            ) {
                CompactTextAction(
                    onClick = onReset,
                    alignment = Alignment.CenterEnd,
                    spacing = 4.dp,
                    modifier = Modifier
                        .compactTouchHeight(24.dp)
                        .offset(x = TextActionInset),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_reset),
                        contentDescription = null,
                        tint = scheme.primaryVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.tab_order_reset_group),
                        style = LabelStrongStyle,
                        color = scheme.primaryVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        CandyCard(modifier = Modifier.fillMaxWidth()) {
            ReorderableRowList(
                items = items,
                onCommitOrder = onCommitOrder,
                neutralRestingBadge = true,
                useSheetDivider = false,
                onDraggingChange = onDraggingChange,
                rowTrailingTags = { item, idx ->
                    if (idx == defaultBadgeIndex) {
                        TabOrderMicroPill(
                            text = defaultPillLabel,
                            containerColor = scheme.primaryContainer,
                            contentColor = scheme.onPrimaryContainer,
                        )
                    }
                    if (item.muted) {
                        TabOrderMicroPill(
                            text = offPillLabel,
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurfaceContainerVariant,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun TabOrderMicroPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(CandyRadius.Pill))
            .background(containerColor)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}
