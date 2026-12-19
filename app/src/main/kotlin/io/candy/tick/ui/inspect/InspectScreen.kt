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

private enum class InspectSubTab {
    APPS,
    SNAPSHOT,
}

@Composable
internal fun InspectScreen(
    contentBottomPadding: Dp = 0.dp,
    reselectSignal: Int = 0,
    onOpenAppDetail: (packageName: String) -> Unit,
    onOpenSnapshotDiff: (timestamp: Long, packageName: String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val container = (context.applicationContext as CandyTickApp).container
    val vm: InspectViewModel = viewModel(factory = InspectViewModel.factory(container))

    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val apps by vm.filteredApps.collectAsStateWithLifecycle()
    val appsLoading by vm.appsLoading.collectAsStateWithLifecycle()
    val appsQuery by vm.appsSearchQuery.collectAsStateWithLifecycle()

    val snapState by vm.snapshotState.collectAsStateWithLifecycle()
    val snapPatching by vm.snapshotPatching.collectAsStateWithLifecycle()
    val diffs by vm.filteredDiffs.collectAsStateWithLifecycle()
    val snapQuery by vm.snapshotSearchQuery.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    var needsPermission by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        needsPermission = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            needsInstalledAppsPermission(context)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            val stillNeeds = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                needsInstalledAppsPermission(context)
            }
            val permissionJustGranted = needsPermission && !stillNeeds
            needsPermission = stillNeeds
            if (permissionJustGranted) {
                vm.refreshApps()
                vm.loadSnapshotDiff(forceRescan = true)
            } else if (!stillNeeds) {
                vm.syncOnResume()
            }
        }
    }

    val initialInspectTabs = remember(container) {
        io.candy.tick.data.model.TabOrderPreferences.resolveOrder(
            container.appStateStore.state.value.settings.tabOrder.inspect,
            InspectSubTab.entries,
        )
    }
    val initialInspectTabOrderNames = remember(container) {
        container.appStateStore.state.value.settings.tabOrder.inspect
    }
    val inspectTabOrderNames by remember(container) {
        container.appStateStore.state
            .map { it.settings.tabOrder.inspect }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialInspectTabOrderNames)
    val orderedSubTabs = remember(inspectTabOrderNames) {
        io.candy.tick.data.model.TabOrderPreferences.resolveOrder(inspectTabOrderNames, InspectSubTab.entries)
    }
    var savedSubTab by rememberSaveable { mutableStateOf(initialInspectTabs.first()) }
    val pagerState = rememberPagerState(
        initialPage = orderedSubTabs.indexOf(savedSubTab).coerceAtLeast(0),
        pageCount = { orderedSubTabs.size },
    )
    LaunchedEffect(orderedSubTabs) {
        val targetIdx = orderedSubTabs.indexOf(savedSubTab).coerceAtLeast(0)
        if (pagerState.currentPage != targetIdx) {
            pagerState.scrollToPage(targetIdx)
        }
    }
    LaunchedEffect(pagerState.settledPage, orderedSubTabs) {
        orderedSubTabs.getOrNull(pagerState.settledPage)?.let { savedSubTab = it }
    }
    val activeSubTab = orderedSubTabs.getOrElse(pagerState.currentPage) { InspectSubTab.APPS }
    val motionEnabled = rememberMotionEnabled()
    val appsListState = rememberLazyListState()
    val snapListState = rememberLazyListState()

    var searchOpen by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = searchOpen) {
        searchOpen = false
        vm.setAppsSearchQuery("")
        vm.setSnapshotSearchQuery("")
    }

    LaunchedEffect(pagerState.currentPage) {
        if (searchOpen) {
            searchOpen = false
            vm.setAppsSearchQuery("")
            vm.setSnapshotSearchQuery("")
        }
    }

    val scrollOrRefreshAction: () -> Unit = {
        scope.launch {
            val isApps = activeSubTab == InspectSubTab.APPS
            val targetState = if (isApps) appsListState else snapListState
            if (targetState.isScrolledPastTop) {
                targetState.scrollToTop(motionEnabled)
            } else if (isApps) {
                vm.refreshApps()
            } else if (snapState.snapshots.isNotEmpty()) {
                vm.loadSnapshotDiff(forceRescan = true)
            }
        }
    }

    LaunchedEffect(reselectSignal) {
        if (reselectSignal > 0) {
            scrollOrRefreshAction()
        }
    }

    var showAppsAdvancedMenu by remember { mutableStateOf(false) }
    var showAppsSortSheet by remember { mutableStateOf(false) }
    var showSnapAdvancedMenu by remember { mutableStateOf(false) }
    var showSnapHistorySheet by remember { mutableStateOf(false) }
    var showSnapSaveAskSheet by remember { mutableStateOf(false) }

    val glassEnabled = LocalGlassEffectEnabled.current
    val backdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current

    val snapSaveFailedMsg = stringResource(R.string.inspect_snap_save_failed)
    val runCaptureSnapshot: (Boolean) -> Unit = { keepPrevious ->
        vm.captureAndSaveSnapshot(
            keepPrevious = keepPrevious,
            onDone = { count ->
                Feedback.show(resources.getString(R.string.inspect_snap_saved_toast, count))
            },
            onError = {
                Feedback.show(snapSaveFailedMsg, isError = true)
            },
        )
    }

    val onSaveSnapshotClick: () -> Unit = {
        when {
            snapState.snapshots.isEmpty() -> runCaptureSnapshot(true)
            prefs.snapshotKeepMode == SnapshotKeepMode.KEEP -> runCaptureSnapshot(true)
            prefs.snapshotKeepMode == SnapshotKeepMode.DISCARD -> runCaptureSnapshot(false)
            else -> showSnapSaveAskSheet = true
        }
    }

    val currentListScrolled by androidx.compose.runtime.remember(orderedSubTabs) {
        androidx.compose.runtime.derivedStateOf {
            val tab = orderedSubTabs.getOrElse(pagerState.currentPage) { InspectSubTab.APPS }
            if (tab == InspectSubTab.APPS) appsListState.isScrolledPastTop else snapListState.isScrolledPastTop
        }
    }

    val isSubTabRefreshing = when (activeSubTab) {
        InspectSubTab.APPS -> appsLoading && apps.isNotEmpty()
        InspectSubTab.SNAPSHOT -> (snapState.loading || snapPatching) && !snapState.capturing && snapState.hasLoadedOnce && snapState.snapshots.isNotEmpty()
    }
    val showTopBarLoading = io.candy.tick.ui.common.rememberMinDwellBusy(busy = isSubTabRefreshing)

    val endActionsContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (glassEnabled) 8.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = activeSubTab == InspectSubTab.SNAPSHOT,
                enter = if (motionEnabled) {
                    expandHorizontally(tween(Motion.PRESS), expandFrom = Alignment.End, clip = false) +
                        fadeIn(tween(Motion.MICRO, delayMillis = Motion.PRESS / 2))
                } else EnterTransition.None,
                exit = if (motionEnabled) {
                    fadeOut(tween(Motion.PRESS)) +
                        shrinkHorizontally(tween(Motion.PRESS), shrinkTowards = Alignment.End, clip = false)
                } else ExitTransition.None,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(if (glassEnabled) 8.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InspectBarIconButton(
                        iconRes = R.drawable.ic_save,
                        contentDescription = stringResource(R.string.inspect_snap_save_title),
                        busy = snapState.capturing,
                        onClick = onSaveSnapshotClick,
                    )
                    InspectBarIconButton(
                        iconRes = R.drawable.ic_sliders_horizontal,
                        contentDescription = stringResource(R.string.inspect_advanced_menu_title),
                        highlighted = prefs.isSnapshotOptionsCustomized,
                        onClick = { showSnapAdvancedMenu = true },
                    )
                }
            }
            InspectBarIconButton(
                iconRes = if (searchOpen) R.drawable.ic_back else R.drawable.ic_search,
                contentDescription = stringResource(if (searchOpen) R.string.close_search else R.string.action_search),
                highlighted = searchOpen,
                onClick = {
                    if (searchOpen) {
                        searchOpen = false
                        vm.setAppsSearchQuery("")
                        vm.setSnapshotSearchQuery("")
                    } else {
                        searchOpen = true
                    }
                },
            )
        }
    }

    val headerOverlay: (@Composable () -> Unit)? = if (!needsPermission) {
        {
            val trackColor = if (dark) scheme.surfaceContainer else scheme.surfaceContainerHigh
            val thumbColor = if (dark) scheme.surfaceContainerHighest else scheme.surface
            val appsTabLabel = stringResource(R.string.inspect_subtab_apps)
            val snapshotTabLabel = stringResource(R.string.inspect_subtab_snapshot)
            val tabLabels = remember(orderedSubTabs, appsTabLabel, snapshotTabLabel) {
                orderedSubTabs.map { tab ->
                    when (tab) {
                        InspectSubTab.APPS -> appsTabLabel
                        InspectSubTab.SNAPSHOT -> snapshotTabLabel
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!(glassEnabled && backdrop != null)) Modifier.background(scheme.background) else Modifier,
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CandySpacing.ScreenHorizontal)
                        .padding(
                            top = 0.dp,
                            bottom = 10.dp,
                        ),
                ) {
                    SegmentedTabTheme {
                        if (glassEnabled && backdrop != null) {
                            GlassSegmentedTabRow(
                                tabs = tabLabels,
                                selectedIndex = pagerState.currentPage,
                                onSelect = { idx ->
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                },
                                backdrop = backdrop,
                                modifier = Modifier.fillMaxWidth(),
                                surfaceAlpha = 1f,
                                shadow = null,
                                height = 42.dp,
                                trackColor = trackColor,
                                selectedContentColor = scheme.onSurface,
                                contentColor = scheme.onBackgroundVariant,
                            )
                        } else {
                            TabRowWithContour(
                                tabs = tabLabels,
                                selectedTabIndex = pagerState.currentPage,
                                onTabSelected = { idx ->
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                },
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

                AnimatedVisibility(
                    visible = searchOpen,
                    enter = if (motionEnabled) {
                        expandVertically(
                            tween(Motion.PANEL, easing = Motion.Decelerate),
                            expandFrom = Alignment.Top,
                        ) + fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate))
                    } else EnterTransition.None,
                    exit = if (motionEnabled) {
                        shrinkVertically(
                            tween(Motion.PHASE, easing = Motion.Decelerate),
                            shrinkTowards = Alignment.Top,
                        ) + fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate))
                    } else ExitTransition.None,
                ) {
                    val isApps = activeSubTab == InspectSubTab.APPS
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CandySpacing.ScreenHorizontal)
                            .padding(top = 0.dp, bottom = 2.dp),
                    ) {
                        InspectSearchBar(
                            query = if (isApps) appsQuery else snapQuery,
                            onQueryChange = { q ->
                                if (isApps) vm.setAppsSearchQuery(q) else vm.setSnapshotSearchQuery(q)
                            },
                            placeholder = stringResource(
                                if (isApps) R.string.inspect_search_apps_hint else R.string.inspect_search_snap_hint,
                            ),
                            backdrop = backdrop,
                        )
                    }
                }
            }
        }
    } else null

    Scaffold(
        topBar = {
            val useUnifiedHeaderBlur = glassEnabled && backdrop != null && headerOverlay != null
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (useUnifiedHeaderBlur) {
                            Modifier
                                .progressiveTextureBlur(
                                    backdrop = backdrop,
                                    shape = RectangleShape,
                                    blurRadius = 20f,
                                    gradient = ProgressiveBlur.Top.copy(startFraction = 0.45f, endFraction = 0.92f),
                                )
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to scheme.background.copy(alpha = 0.72f),
                                        0.45f to scheme.background.copy(alpha = 0.22f),
                                        0.92f to Color.Transparent,
                                    ),
                                )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (glassEnabled && backdrop != null) {
                    GlassTopAppBar(
                        title = "",
                        isContentScrolled = currentListScrolled,
                        expandable = false,
                        progressiveBlur = !useUnifiedHeaderBlur,
                        backdrop = backdrop,
                        bandBrush = if (useUnifiedHeaderBlur) {
                            SolidColor(Color.Transparent)
                        } else {
                            GlassTopAppBarDefaults.bandBrush(scheme.background)
                        },
                        navigationIcon = {
                            Row(
                                modifier = Modifier.padding(start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ScrollToTopTitle(
                                    text = stringResource(R.string.nav_inspect),
                                    onClick = scrollOrRefreshAction,
                                    trailing = {
                                        Box(
                                            modifier = Modifier.size(18.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = showTopBarLoading,
                                                enter = if (motionEnabled) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else EnterTransition.None,
                                                exit = if (motionEnabled) fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate)) else ExitTransition.None,
                                            ) {
                                                LoadingDots(size = 13.dp, contentDescription = null)
                                            }
                                        }
                                    },
                                )
                            }
                        },
                        actions = endActionsContent,
                    )
                } else {
                    SmallTopAppBar(
                        title = "",
                        color = scheme.background,
                        actions = {
                            TopBarActionRow(minimum = 48.dp * 3) {
                                ScrollToTopTitle(
                                    text = stringResource(R.string.nav_inspect),
                                    modifier = Modifier.weight(1f),
                                    onClick = scrollOrRefreshAction,
                                    trailing = {
                                        Box(
                                            modifier = Modifier.size(18.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = showTopBarLoading,
                                                enter = if (motionEnabled) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else EnterTransition.None,
                                                exit = if (motionEnabled) fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate)) else ExitTransition.None,
                                            ) {
                                                LoadingDots(size = 13.dp, contentDescription = null)
                                            }
                                        }
                                    },
                                )
                                endActionsContent()
                            }
                        },
                    )
                }
                headerOverlay?.invoke()
            }
        },
    ) { innerPadding ->
        val contentTopPad = innerPadding.calculateTopPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(backdrop)
                .background(scheme.background),
        ) {
            if (needsPermission) {
                StatusPage(
                    icon = ImageVector.vectorResource(R.drawable.ic_shield),
                    title = stringResource(R.string.inspect_permission_title),
                    subtitle = stringResource(R.string.inspect_permission_summary),
                    actionLabel = stringResource(R.string.inspect_permission_action),
                    onAction = {
                        io.candy.tick.util.runQuietly {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = contentTopPad, bottom = contentBottomPadding),
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (orderedSubTabs[page]) {
                        InspectSubTab.APPS -> AppsTabContent(
                            apps = apps,
                            loading = appsLoading,
                            searchQuery = appsQuery,
                            prefs = prefs,
                            listState = appsListState,
                            motionEnabled = motionEnabled,
                            topPadding = contentTopPad,
                            bottomPadding = contentBottomPadding,
                            onClearSearch = { vm.setAppsSearchQuery("") },
                            onResetFilters = {
                                vm.updatePrefs {
                                    it.copy(
                                        showSystemApps = true,
                                        showSystemFrameworkApps = true,
                                        showOverlays = true,
                                        show64BitApps = true,
                                        show32BitApps = true,
                                    )
                                }
                            },
                            onOpenFilterMenu = { showAppsAdvancedMenu = true },
                            onOpenSortMenu = { showAppsSortSheet = true },
                            onAppClick = { onOpenAppDetail(it.packageName) },
                        )
                        InspectSubTab.SNAPSHOT -> SnapshotTabContent(
                            state = snapState,
                            diffs = diffs,
                            searchQuery = snapQuery,
                            searchOpen = searchOpen,
                            prefs = prefs,
                            listState = snapListState,
                            motionEnabled = motionEnabled,
                            topPadding = contentTopPad,
                            bottomPadding = contentBottomPadding,
                            onClearSearch = { vm.setSnapshotSearchQuery("") },
                            onTakeInitialSnapshot = onSaveSnapshotClick,
                            onOpenHistory = { showSnapHistorySheet = true },
                            onDiffClick = { diff ->
                                val ts = snapState.activeTimestamp ?: 0L
                                onOpenSnapshotDiff(ts, diff.packageName)
                            },
                        )
                    }
                }
            }
        }
    }

    // Sheets
    AppsAdvancedMenuSheet(
        show = showAppsAdvancedMenu,
        prefs = prefs,
        onUpdate = vm::updatePrefs,
        onDismiss = { showAppsAdvancedMenu = false },
    )
    AppsSortSheet(
        show = showAppsSortSheet,
        prefs = prefs,
        onSelect = vm::selectSortMode,
        onDismiss = { showAppsSortSheet = false },
    )
    SnapshotAdvancedMenuSheet(
        show = showSnapAdvancedMenu,
        prefs = prefs,
        onUpdate = vm::updatePrefs,
        onDismiss = { showSnapAdvancedMenu = false },
    )
    SnapshotHistorySheet(
        show = showSnapHistorySheet,
        snapshots = snapState.snapshots,
        activeTimestamp = snapState.activeTimestamp,
        autoRemoveThreshold = prefs.snapshotAutoRemoveThreshold,
        onSelectBaseline = { ts -> vm.loadSnapshotDiff(baselineTimestamp = ts, forceRescan = false) },
        onDeleteSnapshot = vm::deleteSnapshot,
        onThresholdChange = { limit -> vm.updatePrefs { it.copy(snapshotAutoRemoveThreshold = limit) } },
        onDismiss = { showSnapHistorySheet = false },
    )
    SaveSnapshotAskSheet(
        show = showSnapSaveAskSheet,
        onKeepPrevious = { runCaptureSnapshot(true) },
        onDiscardPrevious = { runCaptureSnapshot(false) },
        onDismiss = { showSnapSaveAskSheet = false },
    )
}

