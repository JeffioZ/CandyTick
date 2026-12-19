package io.candy.tick.ui.inspect

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.animation.togetherWith
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.store.needsInstalledAppsPermission
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.AppSortMode
import io.candy.tick.inspect.InspectAppItem
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.SnapshotDiffItem
import io.candy.tick.inspect.SnapshotKeepMode
import io.candy.tick.inspect.engine.androidVersionNameForApi
import io.candy.tick.inspect.engine.formatBytes
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.ScrollToTopTitle
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.TopBarActionRow
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.SegmentedTabTheme
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.pressable
import top.yukonga.miuix.kmp.utils.scrollEndHaptic


@Composable
internal fun AppsTabContent(
    apps: List<InspectAppItem>,
    loading: Boolean,
    searchQuery: String,
    prefs: InspectPrefs,
    listState: LazyListState,
    motionEnabled: Boolean,
    topPadding: Dp,
    bottomPadding: Dp,
    onClearSearch: () -> Unit,
    onResetFilters: () -> Unit,
    onOpenFilterMenu: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onAppClick: (InspectAppItem) -> Unit,
) {
    val isSearching = searchQuery.isNotBlank()
    val loadPhase = io.candy.tick.ui.common.rememberPassiveLoadingPhase(
        loading = loading && apps.isEmpty() && !isSearching,
    )
    val surfacePhase = when {
        loadPhase == io.candy.tick.ui.common.PassiveLoadPhase.GRACE -> 0
        loadPhase == io.candy.tick.ui.common.PassiveLoadPhase.LOADING -> 1
        apps.isEmpty() -> 2
        else -> 3
    }
    androidx.compose.animation.AnimatedContent(
        targetState = surfacePhase,
        transitionSpec = {
            if (motionEnabled) {
                fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                    fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
            } else {
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "appsSurfacePhase",
    ) { phase ->
        when (phase) {
            0 -> Box(Modifier.fillMaxSize())
            1 -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = topPadding, bottom = bottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                LoadingDots(size = 18.dp)
            }
            2 -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topPadding, bottom = bottomPadding),
                ) {
                    if (prefs.isFilterCustomized || isSearching) {
                        InspectFilterSortBar(
                            prefs = prefs,
                            count = 0,
                            motionEnabled = motionEnabled,
                            showSort = false,
                            onFilterClick = onOpenFilterMenu,
                            onSortClick = onOpenSortMenu,
                        )
                    }
                    StatusPage(
                        icon = ImageVector.vectorResource(if (isSearching) R.drawable.ic_search else R.drawable.ic_package),
                        title = stringResource(if (isSearching) R.string.inspect_search_empty_title else R.string.inspect_apps_empty),
                        subtitle = if (isSearching) stringResource(R.string.inspect_search_empty_summary) else null,
                        actionLabel = when {
                            isSearching -> stringResource(R.string.inspect_search_clear_action)
                            prefs.isFilterCustomized -> stringResource(R.string.inspect_reset_filters)
                            else -> null
                        },
                        onAction = when {
                            isSearching -> onClearSearch
                            prefs.isFilterCustomized -> onResetFilters
                            else -> null
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }
            else -> {
            var sortInitialized by remember { mutableStateOf(false) }
            LaunchedEffect(prefs.sortModeKey, prefs.sortAscending) {
                if (!sortInitialized) {
                    sortInitialized = true
                } else if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    if (motionEnabled) listState.animateScrollToItem(0) else listState.scrollToItem(0)
                }
            }
            val filterSignature = remember(
                prefs.showSystemApps,
                prefs.showSystemFrameworkApps,
                prefs.showOverlays,
                prefs.show64BitApps,
                prefs.show32BitApps,
            ) {
                listOf(
                    prefs.showSystemApps,
                    prefs.showSystemFrameworkApps,
                    prefs.showOverlays,
                    prefs.show64BitApps,
                    prefs.show32BitApps,
                )
            }
            val prevFilterSig = remember { object { var value = filterSignature } }
            val filterJustChanged = prevFilterSig.value != filterSignature
            var filterSettling by remember { mutableStateOf(false) }
            LaunchedEffect(filterSignature) {
                if (prevFilterSig.value != filterSignature) {
                    filterSettling = true
                    prevFilterSig.value = filterSignature
                    kotlinx.coroutines.delay(Motion.MICRO.toLong())
                    filterSettling = false
                }
            }
            val suppressFilterPlacement = filterJustChanged || filterSettling
            LazyColumn(
                state = listState,
                overscrollEffect = null,
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical(isEnabled = { motionEnabled })
                    .scrollEndHaptic()
                    .candyScrollBar(
                        state = listState,
                        trackPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
                    )
                    .topEdgeFeather(
                        progress = { topFeatherProgress(listState) },
                        topOffset = topPadding,
                    ),
                contentPadding = PaddingValues(
                    start = CandySpacing.ScreenHorizontal,
                    end = CandySpacing.ScreenHorizontal,
                    top = topPadding + 2.dp,
                    bottom = bottomPadding + 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
            ) {
                item(key = "apps_filter_bar") {
                    InspectFilterSortBar(
                        prefs = prefs,
                        count = apps.size,
                        motionEnabled = motionEnabled,
                        onFilterClick = onOpenFilterMenu,
                        onSortClick = onOpenSortMenu,
                        horizontalPadding = 0.dp,
                    )
                }
                items(apps, key = { it.packageName }) { app ->
                    val batchReplace = isSearching || suppressFilterPlacement
                    InspectAppRowCard(
                        app = app,
                        prefs = prefs,
                        motionEnabled = motionEnabled,
                        onClick = { onAppClick(app) },
                        modifier = Modifier.animateItem(
                            fadeInSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                            placementSpec = if (motionEnabled && !batchReplace) Motion.reorderSpringSpec() else null,
                            fadeOutSpec = if (motionEnabled && !batchReplace) tween(Motion.PRESS) else null,
                        ),
                    )
                }
                item(key = "apps_footer") {
                    Text(
                        text = stringResource(R.string.inspect_snap_app_count, apps.size),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                    )
                }
            }
        }
        }
    }
}

@Composable
internal fun InspectFilterSortBar(
    prefs: InspectPrefs,
    count: Int,
    motionEnabled: Boolean,
    showSort: Boolean = true,
    onFilterClick: () -> Unit,
    onSortClick: () -> Unit,
    horizontalPadding: Dp = CandySpacing.ScreenHorizontal,
) {
    val scheme = MiuixTheme.colorScheme
    val indication = LocalIndication.current
    val onlyUserApps = !prefs.showSystemApps && !prefs.showSystemFrameworkApps && !prefs.showOverlays
    val allSystemTypes = prefs.showSystemApps && prefs.showSystemFrameworkApps && prefs.showOverlays
    val bothBits = prefs.show64BitApps && prefs.show32BitApps
    val filterLabel = when {
        !prefs.isFilterCustomized -> stringResource(R.string.store_filter_all)
        onlyUserApps && bothBits -> stringResource(R.string.inspect_filter_short_user)
        allSystemTypes && prefs.show64BitApps && !prefs.show32BitApps -> stringResource(R.string.inspect_filter_short_64)
        allSystemTypes && !prefs.show64BitApps && prefs.show32BitApps -> stringResource(R.string.inspect_filter_short_32)
        else -> stringResource(R.string.inspect_filter_short_custom)
    }
    val filterA11y = buildString {
        append(stringResource(R.string.store_filter_title))
        append(": ")
        append(filterLabel)
        append(", ")
        append(count)
    }
    val sortLabel = when (prefs.sortMode) {
        AppSortMode.NAME -> stringResource(R.string.inspect_sort_short_name)
        AppSortMode.UPDATE_TIME -> stringResource(R.string.inspect_sort_short_update)
        AppSortMode.INSTALL_TIME -> stringResource(R.string.inspect_sort_short_install)
        AppSortMode.SIZE -> stringResource(R.string.inspect_sort_short_size)
        AppSortMode.TARGET_API -> stringResource(R.string.inspect_sort_short_target)
    }
    val sortFullLabel = when (prefs.sortMode) {
        AppSortMode.NAME -> stringResource(R.string.inspect_sort_name_title)
        AppSortMode.UPDATE_TIME -> stringResource(R.string.inspect_sort_update_title)
        AppSortMode.INSTALL_TIME -> stringResource(R.string.inspect_sort_install_title)
        AppSortMode.SIZE -> stringResource(R.string.inspect_sort_size_title)
        AppSortMode.TARGET_API -> stringResource(R.string.inspect_sort_target_title)
    }
    val sortDirLabel = stringResource(if (prefs.sortAscending) R.string.sort_ascending else R.string.sort_descending)
    val sortA11y = "${stringResource(R.string.sort_title)}: $sortFullLabel, $sortDirLabel"

    val filterInteraction = remember { MutableInteractionSource() }
    val sortInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(io.candy.tick.ui.common.compactTouchHeightModifier(36.dp))
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val filterBg = if (prefs.isFilterCustomized) scheme.primaryContainer else scheme.surfaceContainerHigh
        val filterFg = if (prefs.isFilterCustomized) scheme.onPrimaryContainer else scheme.onBackgroundVariant
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = filterA11y
                }
                .clickable(
                    interactionSource = filterInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onFilterClick,
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier
                    .then(if (motionEnabled) Modifier.pressable(filterInteraction, SinkFeedback()) else Modifier)
                    .squircleSurface(color = filterBg, cornerRadius = CandyRadius.Control)
                    .indication(filterInteraction, indication)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = filterLabel,
                    style = io.candy.tick.ui.theme.LabelStrongStyle,
                    color = filterFg,
                    maxLines = 1,
                )
                Text(
                    text = count.toString(),
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = filterFg.copy(alpha = 0.78f),
                    maxLines = 1,
                )
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = filterFg.copy(alpha = 0.72f),
                    modifier = Modifier.size(13.dp),
                )
            }
        }

        if (showSort) {
            val sortBg = if (prefs.isSortCustomized) scheme.primaryContainer else scheme.surfaceContainerHigh
            val sortFg = if (prefs.isSortCustomized) scheme.onPrimaryContainer else scheme.onBackgroundVariant
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = sortA11y
                    }
                    .clickable(
                        interactionSource = sortInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onSortClick,
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    modifier = Modifier
                        .then(if (motionEnabled) Modifier.pressable(sortInteraction, SinkFeedback()) else Modifier)
                        .squircleSurface(color = sortBg, cornerRadius = CandyRadius.Control)
                        .indication(sortInteraction, indication)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_sort),
                        contentDescription = null,
                        tint = sortFg,
                        modifier = Modifier
                            .size(14.dp)
                            .graphicsLayer { rotationX = if (prefs.sortAscending) 180f else 0f },
                    )
                    Text(
                        text = sortLabel,
                        style = io.candy.tick.ui.theme.LabelStrongStyle,
                        color = sortFg,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
internal fun InspectAppRowCard(
    app: InspectAppItem,
    prefs: InspectPrefs,
    motionEnabled: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val sortMode = prefs.sortMode
    val sortBadgeText: String? = when (sortMode) {
        AppSortMode.UPDATE_TIME -> app.lastUpdateTime.takeIf { it > 0L }?.let { ms ->
            stringResource(
                R.string.store_sort_meta_updated,
                io.candy.tick.ui.common.relTimeString(java.time.Instant.ofEpochMilli(ms)),
            )
        }
        AppSortMode.INSTALL_TIME -> app.firstInstallTime.takeIf { it > 0L }?.let { ms ->
            stringResource(
                R.string.store_sort_meta_installed,
                io.candy.tick.ui.common.relTimeString(java.time.Instant.ofEpochMilli(ms)),
            )
        }
        AppSortMode.SIZE -> app.packageSizeBytes.takeIf { it > 0L }?.let(io.candy.tick.util.CountFormat::formatBytes)
        AppSortMode.NAME, AppSortMode.TARGET_API -> null
    }
    PressableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (motionEnabled) {
                        Modifier.animateContentSize(
                            animationSpec = tween(Motion.MICRO, easing = Motion.Decelerate),
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PackageIconView(
                packageName = app.packageName,
                size = io.candy.tick.ui.common.AppIconSpec.CardSize,
                corner = io.candy.tick.ui.common.AppIconSpec.CardCorner,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = app.label,
                        style = MiuixTheme.textStyles.title4,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    AbiBadgeChip(abi = app.abi, tinted = prefs.tintAbiLabel)
                }
                Text(
                    text = app.packageName,
                    style = io.candy.tick.ui.theme.MonoTokenStyle,
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val highlightTarget = sortMode == AppSortMode.TARGET_API
                val showTargetPart = prefs.showTargetApi || highlightTarget
                val targetText = if (prefs.showAndroidVersion) {
                    "Target ${androidVersionNameForApi(app.targetSdk)}"
                } else {
                    "Target ${app.targetSdk}"
                }
                val metaAnnotated = androidx.compose.ui.text.buildAnnotatedString {
                    append("${app.versionName} (${app.versionCode})")
                    if (showTargetPart) {
                        append(" · ")
                        if (highlightTarget) {
                            pushStyle(
                                androidx.compose.ui.text.SpanStyle(
                                    color = scheme.primaryVariant,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                            append(targetText)
                            pop()
                        } else {
                            append(targetText)
                        }
                    }
                    if (prefs.showMinApi) append(" · Min ${app.minSdk}")
                    if (prefs.showCompileApi && app.compileSdk > 0) append(" · Compile ${app.compileSdk}")
                    append(" · ${AbiCode.label(app.abi)}")
                }
                Text(
                    text = metaAnnotated,
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!sortBadgeText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .squircleSurface(
                                color = scheme.surfaceContainerHigh,
                                cornerRadius = CandyRadius.Badge,
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = sortBadgeText,
                            style = MiuixTheme.textStyles.footnote2.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = scheme.primaryVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

