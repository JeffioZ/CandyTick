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

@Composable
private fun AppsTabContent(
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
private fun InspectFilterSortBar(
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
private fun InspectAppRowCard(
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SnapshotTabContent(
    state: SnapshotUiState,
    diffs: List<SnapshotDiffItem>,
    searchQuery: String,
    searchOpen: Boolean,
    prefs: InspectPrefs,
    listState: LazyListState,
    motionEnabled: Boolean,
    topPadding: Dp,
    bottomPadding: Dp,
    onClearSearch: () -> Unit,
    onTakeInitialSnapshot: () -> Unit,
    onOpenHistory: () -> Unit,
    onDiffClick: (SnapshotDiffItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val palette = rememberInspectDiffPalette()
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val isSearching = searchQuery.isNotBlank()
    val initialLoadPhase = io.candy.tick.ui.common.rememberPassiveLoadingPhase(
        loading = !state.hasLoadedOnce && state.snapshots.isEmpty() && !state.capturing,
    )
    val surfacePhase = when {
        state.snapshots.isEmpty() && state.capturing -> 0
        initialLoadPhase == io.candy.tick.ui.common.PassiveLoadPhase.GRACE -> 1
        initialLoadPhase == io.candy.tick.ui.common.PassiveLoadPhase.LOADING -> 2
        state.snapshots.isEmpty() -> 3
        else -> 4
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
        label = "snapshotSurfacePhase",
    ) { phase ->
        when (phase) {
            0 -> SnapshotCapturingView(
                progress = state.captureProgress,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding, bottom = bottomPadding),
            )
            1 -> Box(Modifier.fillMaxSize())
            2 -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding, bottom = bottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                LoadingDots(size = 18.dp)
            }
            3 -> StatusPage(
                icon = ImageVector.vectorResource(R.drawable.ic_save),
                title = stringResource(R.string.inspect_snap_empty_title),
                subtitle = stringResource(R.string.inspect_snap_empty_summary),
                actionLabel = stringResource(R.string.inspect_snap_take_initial),
                onAction = onTakeInitialSnapshot,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding, bottom = bottomPadding),
            )
            else -> {
                val activeMeta = state.snapshots.firstOrNull { it.timestamp == state.activeTimestamp }
                    ?: state.snapshots.firstOrNull()
                    ?: return@AnimatedContent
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
                    top = topPadding + if (searchOpen) 8.dp else 0.dp,
                    bottom = bottomPadding + 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
            ) {
                    // 2A: Stacked Snapshot Dashboard Card (baseline timestamp + baseline/current count on top, dual-coded 4-state legend below)
                    item(key = "snapshot_dashboard") {
                        CandyCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val tsInteraction = remember { MutableInteractionSource() }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .offset(x = (-8).dp)
                                            .heightIn(min = 48.dp)
                                            .then(if (motionEnabled) Modifier.pressable(tsInteraction, SinkFeedback()) else Modifier)
                                            .squircleClip(CandyRadius.Compact)
                                            .clickable(
                                                interactionSource = tsInteraction,
                                                indication = LocalIndication.current,
                                                role = Role.Button,
                                                onClick = onOpenHistory,
                                            )
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.inspect_snap_baseline_label),
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = scheme.onSurfaceContainerVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = fmt.format(Date(activeMeta.timestamp)),
                                                style = MiuixTheme.textStyles.body2.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                color = scheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Icon(
                                                imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                                                contentDescription = null,
                                                tint = scheme.onSurfaceContainerVariant,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.inspect_snap_count_short),
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = scheme.onSurfaceContainerVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Text(
                                            text = "${activeMeta.appCount} / ${state.currentAppCount}",
                                            style = MiuixTheme.textStyles.body2.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }

                                SectionDivider()

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LegendRow(stringResource(R.string.inspect_diff_add), "+", palette.add)
                                    LegendRow(stringResource(R.string.inspect_diff_remove), "−", palette.remove)
                                    LegendRow(stringResource(R.string.inspect_diff_change), "~", palette.change)
                                    LegendRow(stringResource(R.string.inspect_diff_move), "⇄", palette.move)
                                }
                            }
                        }
                    }

                    val listStatusSlot = when {
                        state.capturing -> 0
                        initialLoadPhase == io.candy.tick.ui.common.PassiveLoadPhase.LOADING -> 1
                        diffs.isEmpty() && isSearching -> 2
                        diffs.isEmpty() -> 3
                        else -> -1
                    }
                    if (listStatusSlot >= 0) {
                        item(key = "snap_status_slot") {
                            androidx.compose.animation.AnimatedContent(
                                targetState = listStatusSlot,
                                transitionSpec = {
                                    if (motionEnabled) {
                                        fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                                            fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                                    } else {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillParentMaxHeight(0.58f),
                                label = "snapshotListStatusSlot",
                            ) { slot ->
                                when (slot) {
                                    0 -> SnapshotCapturingView(
                                        progress = state.captureProgress,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    1 -> Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LoadingDots()
                                    }
                                    2 -> StatusPage(
                                        icon = ImageVector.vectorResource(R.drawable.ic_search),
                                        title = stringResource(R.string.inspect_search_empty_title),
                                        subtitle = stringResource(R.string.inspect_search_empty_summary),
                                        actionLabel = stringResource(R.string.inspect_search_clear_action),
                                        onAction = onClearSearch,
                                        compact = true,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    else -> StatusPage(
                                        icon = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                        title = stringResource(R.string.inspect_snap_no_changes),
                                        compact = true,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    } else {
                        items(diffs, key = { it.packageName }) { diff ->
                            SnapshotDiffRowCard(
                                diff = diff,
                                prefs = prefs,
                                onClick = { onDiffClick(diff) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else null,
                                    placementSpec = if (motionEnabled && !isSearching) Motion.reorderSpringSpec() else null,
                                    fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                                ),
                            )
                        }
                    }
            }
        }
        }
    }
}

@Composable
private fun LegendRow(label: String, symbol: String, color: Color) {
    val scheme = MiuixTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(3.5.dp))
                .background(color),
        )
        Text(
            text = symbol,
            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = scheme.onSurfaceContainerVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SnapshotDiffRowCard(
    diff: SnapshotDiffItem,
    prefs: InspectPrefs,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PressableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        SnapshotDiffCardBody(
            diff = diff,
            prefs = prefs,
            iconContent = {
                PackageIconView(
                    packageName = diff.packageName,
                    size = 48.dp,
                    corner = 12.dp,
                )
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SnapshotDiffCardBody(
    diff: SnapshotDiffItem,
    prefs: InspectPrefs,
    iconContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val palette = rememberInspectDiffPalette()
    val isNewOrDeleted = diff.isNewInstalled || diff.isDeleted
    val isLabelChanged = !isNewOrDeleted &&
        diff.oldLabel != null && diff.newLabel != null && diff.oldLabel != diff.newLabel
    val isVersionChanged = !isNewOrDeleted &&
        (diff.oldVersionCode != diff.newVersionCode || diff.oldVersionName != diff.newVersionName)
    val isSizeChanged = !isNewOrDeleted &&
        diff.oldPackageSize != null && diff.newPackageSize != null &&
        diff.oldPackageSize != diff.newPackageSize
    val isAbiChanged = !isNewOrDeleted &&
        diff.oldAbi != null && diff.newAbi != null && diff.oldAbi != diff.newAbi

    val diffHighlightColor = palette.change
    val diffEmphasisWeight = if (prefs.snapshotDiffEmphasis) FontWeight.SemiBold else FontWeight.Normal
    val mutedTextColor = scheme.onSurfaceContainerVariant

    // Right 4-color indicator bar: shown only for updated apps (hidden for new/deleted, aligned with LibChecker)
    val activeColors = if (isNewOrDeleted) {
        emptyList()
    } else {
        buildList {
            if (diff.hasAdded) add(palette.add)
            if (diff.hasRemoved) add(palette.remove)
            if (diff.hasChanged) add(palette.change)
            if (diff.hasMoved) add(palette.move)
        }
    }

    // 用外层 Box + matchParentSize 替代 Row.height(IntrinsicSize.Min)：
    // 避免 Row 固有高度按未扣减图标/色条宽度的错误宽度估算 FlowRow 行数，导致多行版本号时底部 ABI 行被裁掉。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (diff.isDeleted) 0.7f else 1f }
            .padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = if (activeColors.isNotEmpty()) 16.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            iconContent()

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
            val titleText = if (isLabelChanged) {
                "${diff.oldLabel} → ${diff.newLabel}"
            } else {
                diff.displayLabel
            }
            val titleColor = when {
                !prefs.snapshotDiffHighlight -> scheme.onSurface
                diff.isNewInstalled -> palette.add
                diff.isDeleted -> palette.remove
                isLabelChanged -> diffHighlightColor
                else -> scheme.onSurface
            }

            // 1. App name + optional NEW / DELETED badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = titleText,
                    style = MiuixTheme.textStyles.title4.copy(
                        fontWeight = if (prefs.snapshotDiffEmphasis && (isLabelChanged || isNewOrDeleted)) {
                            FontWeight.Bold
                        } else {
                            FontWeight.SemiBold
                        },
                    ),
                    color = titleColor,
                    maxLines = if (isLabelChanged) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when {
                    diff.isNewInstalled -> SemanticPillBadge(
                        text = stringResource(R.string.inspect_snap_badge_new),
                        containerColor = palette.addContainer,
                        contentColor = palette.add,
                    )
                    diff.isDeleted -> SemanticPillBadge(
                        text = stringResource(R.string.inspect_snap_badge_deleted),
                        containerColor = palette.removeContainer,
                        contentColor = palette.remove,
                    )
                }
            }

            // 2. Package name (single line ellipsis, monospace)
            Text(
                text = diff.packageName,
                style = io.candy.tick.ui.theme.MonoTokenStyle,
                color = scheme.onSurfaceContainerVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // 3. Version (never truncated; smart wrap before "→" when long)
            val verColor = if (prefs.snapshotDiffHighlight && isVersionChanged) {
                diffHighlightColor
            } else {
                scheme.onSurfaceContainerVariant
            }
            val verWeight = if (isVersionChanged) diffEmphasisWeight else FontWeight.Normal
            if (isVersionChanged) {
                val oldVer = "${diff.oldVersionName?.takeIf { it.isNotBlank() } ?: "—"} (${diff.oldVersionCode ?: 0})"
                val newVer = "${diff.newVersionName?.takeIf { it.isNotBlank() } ?: "—"} (${diff.newVersionCode ?: 0})"
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = oldVer,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = verWeight,
                            fontFeatureSettings = "tnum",
                        ),
                        color = verColor,
                    )
                    Text(
                        text = "→ $newVer",
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = verWeight,
                            fontFeatureSettings = "tnum",
                        ),
                        color = verColor,
                    )
                }
            } else {
                val verText = if (diff.isDeleted) {
                    "${diff.oldVersionName?.takeIf { it.isNotBlank() } ?: "—"} (${diff.oldVersionCode ?: 0})"
                } else {
                    val vName = (diff.newVersionName ?: diff.oldVersionName)?.takeIf { it.isNotBlank() } ?: "—"
                    "$vName (${diff.newVersionCode ?: diff.oldVersionCode ?: 0})"
                }
                Text(
                    text = verText,
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                )
            }

            // 4. Package size + percentage delta (smart wrap before delta block)
            val sizeColor = if (prefs.snapshotDiffHighlight && isSizeChanged) diffHighlightColor else mutedTextColor
            val sizeWeight = if (isSizeChanged) diffEmphasisWeight else FontWeight.Normal
            if (isSizeChanged) {
                val oldSz = diff.oldPackageSize
                val newSz = diff.newPackageSize
                val delta = newSz - oldSz
                val sign = if (delta >= 0) "+" else "-"
                val pctStr = if (oldSz > 0L) {
                    String.format(Locale.US, ", %s%.1f%%", sign, kotlin.math.abs(delta).toDouble() / oldSz * 100.0)
                } else {
                    ""
                }
                val mainPart = "${formatBytes(oldSz, prefs.snapshotUseIecUnit)} → ${formatBytes(newSz, prefs.snapshotUseIecUnit)}"
                val deltaPart = "$sign${formatBytes(kotlin.math.abs(delta), prefs.snapshotUseIecUnit)}$pctStr"
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = mainPart,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = sizeWeight,
                            fontFeatureSettings = "tnum",
                        ),
                        color = sizeColor,
                    )
                    Text(
                        text = deltaPart,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = sizeWeight,
                            fontFeatureSettings = "tnum",
                        ),
                        color = sizeColor,
                    )
                }
            } else {
                val singleSize = if (diff.isDeleted) diff.oldPackageSize else (diff.newPackageSize ?: diff.oldPackageSize)
                if (singleSize != null && singleSize > 0L) {
                    Text(
                        text = formatBytes(singleSize, prefs.snapshotUseIecUnit),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = mutedTextColor,
                    )
                }
            }

            // 5. SDK / API row (default visible, per-item diff highlight, aligned with LibChecker)
            val sdkEntries = listOf(
                Triple("Target", diff.oldTargetSdk, diff.newTargetSdk),
                Triple("Min", diff.oldMinSdk, diff.newMinSdk),
                Triple("Compile", diff.oldCompileSdk, diff.newCompileSdk),
            ).filter { (_, oldV, newV) ->
                val shown = if (diff.isDeleted) oldV else (newV ?: oldV)
                (shown ?: 0) > 0
            }
            if (sdkEntries.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    sdkEntries.forEach { (label, oldSdk, newSdk) ->
                        val changed = !isNewOrDeleted &&
                            oldSdk != null && newSdk != null &&
                            oldSdk > 0 && newSdk > 0 && oldSdk != newSdk
                        val text = if (changed) {
                            "$label $oldSdk → $newSdk"
                        } else {
                            val v = if (diff.isDeleted) oldSdk else (newSdk ?: oldSdk)
                            "$label $v"
                        }
                        Text(
                            text = text,
                            style = MiuixTheme.textStyles.footnote2.copy(
                                fontWeight = if (changed) diffEmphasisWeight else FontWeight.Normal,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (prefs.snapshotDiffHighlight && changed) diffHighlightColor else mutedTextColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            // 6. ABI row (default visible, reuses AbiBadgeChip + arch label, shows old → new on change)
            val displayAbi = if (diff.isDeleted) diff.oldAbi else (diff.newAbi ?: diff.oldAbi)
            if (isAbiChanged) {
                val oldAbi = diff.oldAbi
                val newAbi = diff.newAbi
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AbiBadgeChip(abi = oldAbi, tinted = prefs.tintAbiLabel)
                        Text(
                            text = AbiCode.label(oldAbi),
                            style = MiuixTheme.textStyles.footnote2,
                            color = mutedTextColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "→",
                            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = diffEmphasisWeight),
                            color = if (prefs.snapshotDiffHighlight) diffHighlightColor else mutedTextColor,
                        )
                        AbiBadgeChip(abi = newAbi, tinted = prefs.tintAbiLabel)
                        Text(
                            text = AbiCode.label(newAbi),
                            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = diffEmphasisWeight),
                            color = if (prefs.snapshotDiffHighlight) diffHighlightColor else mutedTextColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            } else if (displayAbi != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(top = 1.dp),
                ) {
                    AbiBadgeChip(abi = displayAbi, tinted = prefs.tintAbiLabel)
                    Text(
                        text = AbiCode.label(displayAbi),
                        style = MiuixTheme.textStyles.footnote2,
                        color = mutedTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 7. Update time (optional, today shows HH:mm:ss else yyyy-MM-dd HH:mm:ss)
            if (prefs.snapshotShowUpdateTime && diff.updateTime > 0L) {
                val formattedTime = remember(diff.updateTime) {
                    val calNow = java.util.Calendar.getInstance()
                    val calTarget = java.util.Calendar.getInstance().apply { timeInMillis = diff.updateTime }
                    val isToday = calNow.get(java.util.Calendar.YEAR) == calTarget.get(java.util.Calendar.YEAR) &&
                        calNow.get(java.util.Calendar.DAY_OF_YEAR) == calTarget.get(java.util.Calendar.DAY_OF_YEAR)
                    val pattern = if (isToday) "HH:mm:ss" else "yyyy-MM-dd HH:mm:ss"
                    SimpleDateFormat(pattern, Locale.getDefault()).format(Date(diff.updateTime))
                }
                Text(
                    text = formattedTime,
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                )
            }
        }
        }

        if (activeColors.isNotEmpty()) {
            Box(modifier = Modifier.matchParentSize()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(4.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(2.dp)),
                ) {
                    activeColors.forEach { c ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(c),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SnapshotCapturingView(
    progress: Pair<Int, Int>?,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    // 快返增量保存（<300ms）全程只稳稳展示主文案，绝不跳字；慢扫（>300ms）下方柔和淡入等宽计数并单向演进至满值
    var allowProgressCount by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(300L)
        allowProgressCount = true
    }
    var hasShownCount by remember { mutableStateOf(false) }
    val validCount = progress != null && progress.second > 0 && progress.first > 0
    val showCount = validCount && (hasShownCount || (allowProgressCount && progress.first < progress.second))
    if (showCount) hasShownCount = true

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LoadingDots()
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.inspect_snap_capturing),
            style = MiuixTheme.textStyles.body2,
            color = scheme.onSurfaceContainerVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        androidx.compose.animation.AnimatedVisibility(
            visible = showCount,
            enter = if (motion) {
                expandVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) +
                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
            } else EnterTransition.None,
            exit = ExitTransition.None,
        ) {
            val done = progress?.first ?: 0
            val total = progress?.second ?: 0
            Text(
                text = "$done / $total",
                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                color = scheme.onBackgroundVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
