package io.candy.tick.ui.inspect

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding

import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.inspect.AppDetailData
import io.candy.tick.inspect.ComponentItem
import io.candy.tick.inspect.DexLibItem
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.MetadataItem
import io.candy.tick.inspect.NativeLibItem
import io.candy.tick.inspect.PermissionItem
import io.candy.tick.inspect.RuleType
import io.candy.tick.inspect.SignatureInfo
import io.candy.tick.inspect.StaticLibItem
import io.candy.tick.inspect.engine.formatBytes
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalCandySemanticColors
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic


/**
 * 通用分组卡片列表容器：统一 6 个组件/库/权限/元数据标签页的 LazyColumn 装饰、
 * 稳定键、contentType 复用、微动效、分组圆角表面、长按复制与底部分隔线。
 */
@Composable
private fun <T> InspectGroupedCardList(
    items: List<T>,
    keyPrefix: (T) -> String,
    contentType: String,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
    tabLabel: String = "",
    isSearching: Boolean = false,
    onClearSearch: (() -> Unit)? = null,
    onClick: (T) -> Unit,
    longClickCopyText: ((T) -> String)? = null,
    rowContent: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyDetailTabPlaceholder(
            tabLabel = tabLabel,
            isSearching = isSearching,
            onClearSearch = onClearSearch,
        )
        return
    }
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val indication = LocalIndication.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val keyed = remember(items, contentType) { items.withUniqueKeys(keyPrefix) }
    val animatePlacement = keyed.size <= 24

    LazyColumn(
        state = listState,
        overscrollEffect = null,
        modifier = Modifier
            .fillMaxSize()
            .overScrollVertical(isEnabled = { motionEnabled })
            .scrollEndHaptic()
            .candyScrollBar(
                state = listState,
                trackPadding = PaddingValues(bottom = navBarBottom),
            )
            .topEdgeFeather(progress = { topFeatherProgress(listState) }),
        contentPadding = PaddingValues(
            start = CandySpacing.ScreenHorizontal,
            end = CandySpacing.ScreenHorizontal,
            top = 6.dp,
            bottom = navBarBottom + 24.dp,
        ),
    ) {
        itemsIndexed(
            items = keyed,
            key = { _, (stableKey, _) -> stableKey },
            contentType = { _, _ -> contentType },
        ) { idx, (_, item) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                        placementSpec = if (motionEnabled && animatePlacement) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                        fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                    )
                    .groupedCardSurface(idx, keyed.lastIndex, scheme.surfaceContainer),
            ) {
                val clickMod = if (longClickCopyText != null) {
                    Modifier.combinedClickable(
                        interactionSource = null,
                        indication = indication,
                        onClick = { onClick(item) },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val copy = longClickCopyText(item)
                            copyTextWithFeedback(context, copy, copy)
                        },
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = null,
                        indication = indication,
                        onClick = { onClick(item) },
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(clickMod)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    rowContent(item)
                }
                if (idx < keyed.lastIndex) {
                    SectionDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
internal fun NativeLibGroupedCardList(
    libs: List<NativeLibItem>,
    prefs: InspectPrefs,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onItemClick: (NativeLibItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    InspectGroupedCardList(
        items = libs,
        keyPrefix = { "${it.abiDir}_${it.sourcePath}_${it.name}" },
        contentType = "native_lib",
        listState = listState,
        navBarBottom = navBarBottom,
        onClick = onItemClick,
        longClickCopyText = { it.name },
    ) { lib ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = lib.name,
                    style = MiuixTheme.textStyles.body2.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatBytes(lib.sizeBytes, useIec = prefs.snapshotUseIecUnit),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceContainerVariant,
                    )
                    if (lib.elfInfo.isElf && lib.elfInfo.is64Bit) {
                        val badgeLabel = if (lib.elfInfo.isElf16KbAligned && !lib.elfInfo.isZip16KbAligned) {
                            "ZIP ${lib.elfInfo.zipAlignmentLabel}"
                        } else {
                            lib.elfInfo.pageSizeLabel
                        }
                        SemanticPillBadge(
                            text = badgeLabel,
                            containerColor = if (lib.elfInfo.is16KbAligned) scheme.primaryContainer else semantic.warningContainer,
                            contentColor = if (lib.elfInfo.is16KbAligned) scheme.onPrimaryContainer else semantic.warning,
                        )
                    }
                }
            }
            lib.rule?.let { rule ->
                RuleBadgeWithShield(rule.displayLabel(prefs.ruleLanguage))
            }
        }
    }
}

@Composable
internal fun ComponentGroupedCardList(
    items: List<ComponentItem>,
    query: String,
    ascending: Boolean,
    tabLabel: String,
    onClearSearch: () -> Unit,
    prefs: InspectPrefs,
    ruleType: Int,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onItemClick: (LibDetailTarget) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val filtered = remember(items, query, ascending, prefs.ruleLanguage) {
        val base = items.filter {
            query.isEmpty() ||
                it.name.contains(query, ignoreCase = true) ||
                it.processName.contains(query, ignoreCase = true) ||
                it.rule?.displayLabel(prefs.ruleLanguage)?.contains(query, ignoreCase = true) == true
        }
        val sorted = base.sortedWith(
            compareByDescending<ComponentItem> { it.rule != null }.thenBy { it.name.lowercase() },
        )
        if (ascending) sorted else sorted.reversed()
    }
    InspectGroupedCardList(
        items = filtered,
        keyPrefix = { "comp_${it.name}" },
        contentType = "component",
        listState = listState,
        navBarBottom = navBarBottom,
        tabLabel = tabLabel,
        isSearching = query.isNotEmpty(),
        onClearSearch = onClearSearch,
        onClick = { item ->
            onItemClick(LibDetailTarget(name = item.name, ruleType = ruleType, rule = item.rule))
        },
        longClickCopyText = { it.name },
    ) { item ->
        val disabledStyle = !item.enabled
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = item.name,
                style = MiuixTheme.textStyles.body2.copy(
                    fontFamily = FontFamily.Monospace,
                    textDecoration = if (disabledStyle) TextDecoration.LineThrough else TextDecoration.None,
                ),
                color = if (disabledStyle) scheme.onSurfaceContainerVariant else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (disabledStyle || item.rule != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (disabledStyle) {
                        SemanticPillBadge(
                            stringResource(R.string.inspect_component_disabled),
                            scheme.surfaceContainerHigh,
                            scheme.onSurfaceContainerVariant,
                        )
                    }
                    item.rule?.let { rule ->
                        RuleBadgeWithShield(rule.displayLabel(prefs.ruleLanguage))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PermissionGroupedCardList(
    items: List<PermissionItem>,
    query: String,
    ascending: Boolean,
    tabLabel: String,
    onClearSearch: () -> Unit,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onItemClick: (PermissionItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val filtered = remember(items, query, ascending) {
        val base = items.filter { query.isEmpty() || it.name.contains(query, ignoreCase = true) }
        val sorted = base.sortedWith(
            compareByDescending<PermissionItem> { it.rule != null }.thenBy { it.name.lowercase() },
        )
        if (ascending) sorted else sorted.reversed()
    }
    InspectGroupedCardList(
        items = filtered,
        keyPrefix = { "perm_${it.name}" },
        contentType = "permission",
        listState = listState,
        navBarBottom = navBarBottom,
        tabLabel = tabLabel,
        isSearching = query.isNotEmpty(),
        onClearSearch = onClearSearch,
        onClick = onItemClick,
        longClickCopyText = { it.name },
    ) { perm ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = perm.name,
                style = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace),
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            SemanticPillBadge(
                text = if (perm.granted) stringResource(R.string.inspect_perm_granted) else permissionLevelLabel(perm.protectionLevel),
                containerColor = if (perm.granted) semantic.successContainer else scheme.surfaceContainerHigh,
                contentColor = if (perm.granted) semantic.success else scheme.onSurfaceContainerVariant,
            )
        }
    }
}

@Composable
internal fun MetadataGroupedCardList(
    items: List<MetadataItem>,
    query: String,
    ascending: Boolean,
    tabLabel: String,
    onClearSearch: () -> Unit,
    prefs: InspectPrefs,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onItemClick: (MetadataItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val filtered = remember(items, query, ascending) {
        val base = items.filter {
            query.isEmpty() ||
                it.name.contains(query, ignoreCase = true) ||
                it.value.contains(query, ignoreCase = true)
        }
        val sorted = base.sortedWith(
            compareByDescending<MetadataItem> { it.rule != null }.thenBy { it.name.lowercase() },
        )
        if (ascending) sorted else sorted.reversed()
    }
    InspectGroupedCardList(
        items = filtered,
        keyPrefix = { "meta_${it.name}" },
        contentType = "metadata",
        listState = listState,
        navBarBottom = navBarBottom,
        tabLabel = tabLabel,
        isSearching = query.isNotEmpty(),
        onClearSearch = onClearSearch,
        onClick = onItemClick,
    ) { meta ->
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = meta.name,
                style = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace),
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta.value.ifBlank { "—" },
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            meta.rule?.let { rule ->
                RuleBadgeWithShield(rule.displayLabel(prefs.ruleLanguage))
            }
        }
    }
}

@Composable
internal fun DexGroupedCardList(
    items: List<DexLibItem>,
    query: String,
    ascending: Boolean,
    tabLabel: String,
    onClearSearch: () -> Unit,
    prefs: InspectPrefs,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onItemClick: (DexLibItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val filtered = remember(items, query, ascending, prefs.ruleLanguage) {
        val base = items.filter {
            query.isEmpty() ||
                it.name.contains(query, ignoreCase = true) ||
                it.rule?.displayLabel(prefs.ruleLanguage)?.contains(query, ignoreCase = true) == true
        }
        val sorted = base.sortedWith(
            compareByDescending<DexLibItem> { it.rule != null }.thenBy { it.name.lowercase() },
        )
        if (ascending) sorted else sorted.reversed()
    }
    InspectGroupedCardList(
        items = filtered,
        keyPrefix = { "dex_${it.name}" },
        contentType = "dex_lib",
        listState = listState,
        navBarBottom = navBarBottom,
        tabLabel = tabLabel,
        isSearching = query.isNotEmpty(),
        onClearSearch = onClearSearch,
        onClick = onItemClick,
        longClickCopyText = { it.name },
    ) { item ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = item.name,
                style = MiuixTheme.textStyles.body2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                ),
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            item.rule?.let { rule ->
                RuleBadgeWithShield(rule.displayLabel(prefs.ruleLanguage))
            }
        }
    }
}

@Composable
internal fun StaticLibGroupedCardList(
    items: List<StaticLibItem>,
    query: String,
    ascending: Boolean,
    tabLabel: String,
    onClearSearch: () -> Unit,
    prefs: InspectPrefs,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onItemClick: (StaticLibItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val filtered = remember(items, query, ascending) {
        val base = items.filter {
            query.isEmpty() ||
                it.name.contains(query, ignoreCase = true) ||
                it.path.contains(query, ignoreCase = true)
        }
        val sorted = base.sortedWith(
            compareByDescending<StaticLibItem> { it.rule != null }.thenBy { it.name.lowercase() },
        )
        if (ascending) sorted else sorted.reversed()
    }
    InspectGroupedCardList(
        items = filtered,
        keyPrefix = { "static_${it.path}_${it.name}" },
        contentType = "static_lib",
        listState = listState,
        navBarBottom = navBarBottom,
        tabLabel = tabLabel,
        isSearching = query.isNotEmpty(),
        onClearSearch = onClearSearch,
        onClick = onItemClick,
        longClickCopyText = { it.name },
    ) { item ->
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.name,
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
            )
            Text(
                text = item.path,
                style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                color = scheme.onSurfaceContainerVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            item.rule?.let { rule ->
                RuleBadgeWithShield(rule.displayLabel(prefs.ruleLanguage))
            }
        }
    }
}

@Composable
internal fun SignatureList(
    items: List<SignatureInfo>,
    tabLabel: String,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
) {
    if (items.isEmpty()) {
        EmptyDetailTabPlaceholder(tabLabel = tabLabel)
        return
    }
    val motionEnabled = rememberMotionEnabled()
    val keyedSigs = remember(items) { items.withUniqueKeys { "sig_${it.sha256}" } }
    LazyColumn(
        state = listState,
        overscrollEffect = null,
        modifier = Modifier
            .fillMaxSize()
            .overScrollVertical(isEnabled = { motionEnabled })
            .scrollEndHaptic()
            .candyScrollBar(
                state = listState,
                trackPadding = PaddingValues(bottom = navBarBottom),
            )
            .topEdgeFeather(progress = { topFeatherProgress(listState) }),
        contentPadding = PaddingValues(
            start = CandySpacing.ScreenHorizontal,
            end = CandySpacing.ScreenHorizontal,
            top = 6.dp,
            bottom = navBarBottom + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(keyedSigs, key = { (stableKey, _) -> stableKey }, contentType = { "signature" }) { (_, sig) ->
            CandyCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(CandySpacing.CardPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SigLine(stringResource(R.string.inspect_sig_subject), sig.subject)
                    SigLine(stringResource(R.string.inspect_sig_issuer), sig.issuer)
                    SigLine(stringResource(R.string.inspect_sig_valid), "${sig.validFrom} → ${sig.validUntil}")
                    SigLine(stringResource(R.string.inspect_sig_algorithm), sig.algorithm)
                    SectionDivider()
                    SigLine("SHA-256", sig.sha256, mono = true)
                    SigLine("SHA-1", sig.sha1, mono = true)
                    SigLine("MD5", sig.md5, mono = true)
                }
            }
        }
    }
}

@Composable
internal fun SigLine(label: String, value: String, mono: Boolean = false) {
    val scheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = { copyTextWithFeedback(context, label, value) },
                onLongClickLabel = stringResource(R.string.action_copy),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    copyTextWithFeedback(context, label, value)
                },
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = scheme.onSurfaceContainerVariant,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                fontFeatureSettings = "tnum",
            ),
            color = scheme.onSurface,
        )
    }
}

@Composable
internal fun EmptyDetailTabPlaceholder(
    tabLabel: String = "",
    isSearching: Boolean = false,
    onClearSearch: (() -> Unit)? = null,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
        val opticalBottom = if (maxHeight >= 320.dp) {
            (maxHeight * 0.14f).coerceIn(48.dp, 88.dp)
        } else {
            16.dp
        }
        StatusPage(
            icon = ImageVector.vectorResource(if (isSearching) R.drawable.ic_search else R.drawable.ic_package),
            title = when {
                isSearching -> stringResource(R.string.inspect_search_empty_title)
                tabLabel.isNotBlank() -> stringResource(R.string.inspect_detail_empty_tab_named, tabLabel)
                else -> stringResource(R.string.inspect_detail_empty_tab)
            },
            actionLabel = if (isSearching && onClearSearch != null) stringResource(R.string.inspect_search_clear_action) else null,
            onAction = if (isSearching) onClearSearch else null,
            compact = true,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = opticalBottom),
        )
    }
}

internal fun tabItemCount(data: AppDetailData, tab: DetailTab): Int = when (tab) {
    DetailTab.NATIVE -> data.nativeLibsByDir.values.sumOf { it.size }
    DetailTab.SERVICES -> data.services.size
    DetailTab.ACTIVITIES -> data.activities.size
    DetailTab.RECEIVERS -> data.receivers.size
    DetailTab.PROVIDERS -> data.providers.size
    DetailTab.DEX -> data.preloadedDexLibs?.size ?: 0
    DetailTab.PERMISSIONS -> data.permissions.size
    DetailTab.METADATA -> data.metadata.size
    DetailTab.STATIC -> data.staticLibs.size
    DetailTab.SIGNATURES -> data.signatures.size
}
