package io.candy.tick.ui.inspect

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.AppDetailData
import io.candy.tick.inspect.ComponentItem
import io.candy.tick.inspect.DexLibItem
import io.candy.tick.inspect.FeatureBadge
import io.candy.tick.inspect.FeatureKind
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.LibSortMode
import io.candy.tick.inspect.MetadataItem
import io.candy.tick.inspect.NativeLibItem
import io.candy.tick.inspect.PermissionItem
import io.candy.tick.inspect.RuleType
import io.candy.tick.inspect.SignatureInfo
import io.candy.tick.inspect.StaticLibItem
import io.candy.tick.inspect.engine.androidVersionNameForApi
import io.candy.tick.inspect.engine.formatBytes
import io.candy.tick.ui.common.CandySortSheet
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.longPressCopy
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.common.SortSheetOption
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.pressable
import top.yukonga.miuix.kmp.utils.scrollEndHaptic


@Composable
internal fun NativeLibGroupedCardList(
    libs: List<NativeLibItem>,
    prefs: InspectPrefs,
    listState: LazyListState,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onItemClick: (NativeLibItem) -> Unit,
) {
    if (libs.isEmpty()) {
        EmptyDetailTabPlaceholder()
        return
    }
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motionEnabled = rememberMotionEnabled()
    val indication = LocalIndication.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val keyedLibs = remember(libs) { libs.withUniqueKeys { "${it.abiDir}_${it.sourcePath}_${it.name}" } }
    val animatePlacement = keyedLibs.size <= 24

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
            items = keyedLibs,
            key = { _, (stableKey, _) -> stableKey },
        ) { idx, (_, lib) ->
            val shape = groupedCardShape(idx, keyedLibs.lastIndex)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                        placementSpec = if (motionEnabled && animatePlacement) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                        fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                    )
                    .clip(shape)
                    .background(scheme.surfaceContainer),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            interactionSource = null,
                            indication = indication,
                            onClick = { onItemClick(lib) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                copyTextWithFeedback(context, lib.name, lib.name)
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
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
                                style = MiuixTheme.textStyles.footnote2.copy(
                                    fontFeatureSettings = "tnum",
                                ),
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
                if (idx < libs.lastIndex) {
                    SectionDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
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
    if (filtered.isEmpty()) {
        EmptyDetailTabPlaceholder(
            tabLabel = tabLabel,
            isSearching = query.isNotEmpty(),
            onClearSearch = onClearSearch,
        )
        return
    }
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val indication = LocalIndication.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val keyedFiltered = remember(filtered) { filtered.withUniqueKeys { "comp_${it.name}" } }
    val animatePlacement = keyedFiltered.size <= 24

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
            items = keyedFiltered,
            key = { _, (stableKey, _) -> stableKey },
        ) { idx, (_, item) ->
            val disabledStyle = !item.enabled
            val shape = groupedCardShape(idx, keyedFiltered.lastIndex)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                        placementSpec = if (motionEnabled && animatePlacement) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                        fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                    )
                    .clip(shape)
                    .background(scheme.surfaceContainer),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            interactionSource = null,
                            indication = indication,
                            onClick = {
                                onItemClick(
                                    LibDetailTarget(
                                        name = item.name,
                                        ruleType = ruleType,
                                        rule = item.rule,
                                    ),
                                )
                            },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                copyTextWithFeedback(context, item.name, item.name)
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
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
                if (idx < filtered.lastIndex) {
                    SectionDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
    val filtered = remember(items, query, ascending) {
        val base = items.filter { query.isEmpty() || it.name.contains(query, ignoreCase = true) }
        val sorted = base.sortedWith(
            compareByDescending<PermissionItem> { it.rule != null }.thenBy { it.name.lowercase() },
        )
        if (ascending) sorted else sorted.reversed()
    }
    if (filtered.isEmpty()) {
        EmptyDetailTabPlaceholder(
            tabLabel = tabLabel,
            isSearching = query.isNotEmpty(),
            onClearSearch = onClearSearch,
        )
        return
    }
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motionEnabled = rememberMotionEnabled()
    val indication = LocalIndication.current

    val keyedFiltered = remember(filtered) { filtered.withUniqueKeys { "perm_${it.name}" } }
    val animatePlacement = keyedFiltered.size <= 24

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
            items = keyedFiltered,
            key = { _, (stableKey, _) -> stableKey },
        ) { idx, (_, perm) ->
            val context = LocalContext.current
            val haptics = LocalHapticFeedback.current
            val shape = groupedCardShape(idx, keyedFiltered.lastIndex)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                        placementSpec = if (motionEnabled && animatePlacement) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                        fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                    )
                    .clip(shape)
                    .background(scheme.surfaceContainer),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            interactionSource = null,
                            indication = indication,
                            onClick = { onItemClick(perm) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                copyTextWithFeedback(context, perm.name, perm.name)
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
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
                if (idx < filtered.lastIndex) {
                    SectionDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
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
    if (filtered.isEmpty()) {
        EmptyDetailTabPlaceholder(
            tabLabel = tabLabel,
            isSearching = query.isNotEmpty(),
            onClearSearch = onClearSearch,
        )
        return
    }
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val indication = LocalIndication.current

    val keyedFiltered = remember(filtered) { filtered.withUniqueKeys { "meta_${it.name}" } }
    val animatePlacement = keyedFiltered.size <= 24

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
            items = keyedFiltered,
            key = { _, (stableKey, _) -> stableKey },
        ) { idx, (_, meta) ->
            val shape = groupedCardShape(idx, keyedFiltered.lastIndex)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                        placementSpec = if (motionEnabled && animatePlacement) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                        fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                    )
                    .clip(shape)
                    .background(scheme.surfaceContainer),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = null,
                            indication = indication,
                            onClick = { onItemClick(meta) },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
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
                if (idx < filtered.lastIndex) {
                    SectionDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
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
    if (filtered.isEmpty()) {
        EmptyDetailTabPlaceholder(
            tabLabel = tabLabel,
            isSearching = query.isNotEmpty(),
            onClearSearch = onClearSearch,
        )
        return
    }
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val indication = LocalIndication.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val keyedFiltered = remember(filtered) { filtered.withUniqueKeys { "dex_${it.name}" } }
    val animatePlacement = keyedFiltered.size <= 24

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
            items = keyedFiltered,
            key = { _, (stableKey, _) -> stableKey },
        ) { idx, (_, item) ->
            val shape = groupedCardShape(idx, keyedFiltered.lastIndex)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                        placementSpec = if (motionEnabled && animatePlacement) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                        fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                    )
                    .clip(shape)
                    .background(scheme.surfaceContainer),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            interactionSource = null,
                            indication = indication,
                            onClick = { onItemClick(item) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                copyTextWithFeedback(context, item.name, item.name)
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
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
                if (idx < filtered.lastIndex) {
                    SectionDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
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
    if (filtered.isEmpty()) {
        EmptyDetailTabPlaceholder(
            tabLabel = tabLabel,
            isSearching = query.isNotEmpty(),
            onClearSearch = onClearSearch,
        )
        return
    }
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val indication = LocalIndication.current

    val keyedFiltered = remember(filtered) { filtered.withUniqueKeys { "static_${it.path}_${it.name}" } }
    val animatePlacement = keyedFiltered.size <= 24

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
            items = keyedFiltered,
            key = { _, (stableKey, _) -> stableKey },
        ) { idx, (_, item) ->
            val context = LocalContext.current
            val haptics = LocalHapticFeedback.current
            val shape = groupedCardShape(idx, keyedFiltered.lastIndex)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                        placementSpec = if (motionEnabled && animatePlacement) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                        fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                    )
                    .clip(shape)
                    .background(scheme.surfaceContainer),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            interactionSource = null,
                            indication = indication,
                            onClick = { onItemClick(item) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                copyTextWithFeedback(context, item.name, item.name)
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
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
                if (idx < filtered.lastIndex) {
                    SectionDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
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
        items(keyedSigs, key = { (stableKey, _) -> stableKey }) { (_, sig) ->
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
            .navigationBarsPadding()
            .padding(bottom = 32.dp),
    )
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
