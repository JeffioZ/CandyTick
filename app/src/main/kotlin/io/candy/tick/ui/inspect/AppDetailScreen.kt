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

private enum class DetailTab(val titleRes: Int, val ruleType: Int?) {
    NATIVE(R.string.inspect_tab_native, RuleType.NATIVE),
    SERVICES(R.string.inspect_tab_services, RuleType.SERVICE),
    ACTIVITIES(R.string.inspect_tab_activities, RuleType.ACTIVITY),
    RECEIVERS(R.string.inspect_tab_receivers, RuleType.RECEIVER),
    PROVIDERS(R.string.inspect_tab_providers, RuleType.PROVIDER),
    PERMISSIONS(R.string.inspect_tab_permissions, RuleType.PERMISSION),
    METADATA(R.string.inspect_tab_metadata, RuleType.METADATA),
    STATIC(R.string.inspect_tab_static, RuleType.STATIC),
    SIGNATURES(R.string.inspect_tab_signatures, null),
    DEX(R.string.inspect_tab_dex, RuleType.DEX),
}

@Composable
internal fun AppDetailScreen(
    packageName: String,
    apkUri: String?,
    onBack: () -> Unit,
    onOpenAppDetail: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val container = (context.applicationContext as CandyTickApp).container
    val prefs by container.inspectPrefsStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()

    var loading by remember(packageName, apkUri) { mutableStateOf(true) }
    var detail by remember(packageName, apkUri) { mutableStateOf<AppDetailData?>(null) }
    var hasLoadedOnce by remember(packageName, apkUri) { mutableStateOf(false) }
    var lastLoadedStamp by remember(packageName, apkUri) {
        mutableStateOf<io.candy.tick.inspect.engine.InstalledPackageStamp?>(null)
    }
    var resumeEpoch by remember(packageName, apkUri) { mutableIntStateOf(0) }

    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = searchOpen) {
        searchOpen = false
        searchQuery = ""
    }

    var showFurtherActions by remember { mutableStateOf(false) }
    var showLaunchAlternatives by remember { mutableStateOf(false) }
    var showAppInfo by remember { mutableStateOf(false) }
    var activeFeature by remember { mutableStateOf<FeatureBadge?>(null) }
    var activeLibDetail by remember { mutableStateOf<LibDetailTarget?>(null) }
    var activePermission by remember { mutableStateOf<PermissionItem?>(null) }

    val rulesRevision by container.rulesDatabase.revision.collectAsStateWithLifecycle()

    LaunchedEffect(packageName, apkUri, rulesRevision, prefs.snapshotUseIecUnit, resumeEpoch) {
        if (detail == null) loading = true
        detail = if (!apkUri.isNullOrBlank()) {
            container.appInspector.inspectExternalApk(apkUri, useIec = prefs.snapshotUseIecUnit)
        } else {
            lastLoadedStamp = container.appInspector.loadPackageStamp(packageName)
            container.appInspector.inspectInstalledApp(packageName, useIec = prefs.snapshotUseIecUnit)
        }
        hasLoadedOnce = true
        loading = false
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!hasLoadedOnce || !apkUri.isNullOrBlank()) return@LifecycleEventEffect
        scope.launch {
            val nowStamp = container.appInspector.loadPackageStamp(packageName)
            if (nowStamp != lastLoadedStamp) {
                resumeEpoch++
            }
        }
    }

    val glassEnabled = LocalGlassEffectEnabled.current
    val backdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
    val scheme = MiuixTheme.colorScheme
    val topBarTitle = detail?.label ?: packageName.ifBlank { stringResource(R.string.inspect_detail_title) }
    val showDetailLoading = io.candy.tick.ui.common.rememberMinDwellBusy(busy = loading)
    val pagerState = rememberPagerState(pageCount = { DetailTab.entries.size })
    val pagerJump = io.candy.tick.ui.common.rememberPagerTabJumpController(pagerState, DetailTab.entries.size)
    val tabListStates = remember(packageName, apkUri) {
        androidx.compose.runtime.mutableStateListOf(*Array(DetailTab.entries.size) { LazyListState() })
    }
    val activeTabScrolled by remember(tabListStates, pagerState) {
        androidx.compose.runtime.derivedStateOf {
            tabListStates.getOrNull(pagerState.currentPage)?.let {
                it.firstVisibleItemIndex > 0 || it.firstVisibleItemScrollOffset > 0
            } ?: false
        }
    }

    Scaffold(
        topBar = {
            SecondaryScrollToTopBar(
                title = topBarTitle,
                onBack = onBack,
                onTitleClick = {
                    scope.launch {
                        tabListStates.getOrNull(pagerState.currentPage)?.let { st ->
                            if (motionEnabled) st.animateScrollToItem(0) else st.scrollToItem(0)
                        }
                    }
                },
                isContentScrolled = activeTabScrolled,
                backdrop = backdrop,
                endActions = {
                    InspectBarIconButton(
                        iconRes = if (searchOpen) R.drawable.ic_back else R.drawable.ic_search,
                        contentDescription = stringResource(if (searchOpen) R.string.close_search else R.string.action_search),
                        highlighted = searchOpen,
                        onClick = {
                            if (searchOpen) {
                                searchOpen = false
                                searchQuery = ""
                            } else {
                                searchOpen = true
                            }
                        },
                    )
                },
            )
        },
    ) { innerPadding ->
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(backdrop)
                .background(scheme.background)
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            when {
                showDetailLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingDots()
                    }
                }
                detail == null -> {
                    StatusPage(
                        icon = ImageVector.vectorResource(R.drawable.ic_package),
                        title = stringResource(R.string.inspect_detail_load_failed),
                        subtitle = packageName.ifBlank { apkUri.orEmpty() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    val data = detail!!
                    val tabRowState = rememberLazyListState()
                    val currentTab = DetailTab.entries[pagerJump.selectedPage]
                    val settledTab = DetailTab.entries[pagerState.settledPage]
                    val nativeDirs = remember(data.nativeLibsByDir) {
                        data.nativeLibsByDir.keys.toList()
                    }
                    var selectedNativeDir by remember(data.packageName, nativeDirs) {
                        mutableStateOf(nativeDirs.firstOrNull().orEmpty())
                    }
                    val nativeSortAscending = prefs.effectiveLibSortAscending
                    var nameSortAscending by remember(data.packageName) {
                        mutableStateOf(true)
                    }
                    var showNativeSortSheet by remember { mutableStateOf(false) }
                    var dexLibs by remember(data.packageName, apkUri) { mutableStateOf(data.preloadedDexLibs) }
                    var dexLoading by remember(data.packageName, apkUri) { mutableStateOf(false) }
                    var lastDexRulesRevision by remember(data.packageName, apkUri) { mutableStateOf(rulesRevision) }

                    LaunchedEffect(pagerJump.selectedPage) {
                        tabRowState.animateScrollToItem(pagerJump.selectedPage)
                    }

                    LaunchedEffect(settledTab, data.packageName, data.sourceDir, data.isExternalApk, rulesRevision) {
                        if (settledTab == DetailTab.DEX) {
                            val needsScan = dexLibs == null || lastDexRulesRevision != rulesRevision
                            if (needsScan) {
                                if (data.isExternalApk) {
                                    val base = dexLibs ?: data.preloadedDexLibs.orEmpty()
                                    dexLibs = if (lastDexRulesRevision == rulesRevision) {
                                        base
                                    } else {
                                        container.appInspector.rematchDexRules(base)
                                    }
                                    lastDexRulesRevision = rulesRevision
                                } else if (data.preloadedDexLibs != null && lastDexRulesRevision == rulesRevision) {
                                    dexLibs = data.preloadedDexLibs
                                } else {
                                    if (dexLibs == null) dexLoading = true
                                    dexLibs = container.appInspector.inspectDexPackages(
                                        sourceDir = data.sourceDir,
                                        splitSourceDirs = data.splitSourceDirs,
                                        ownPackageName = data.packageName,
                                    )
                                    lastDexRulesRevision = rulesRevision
                                    dexLoading = false
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Floating search bar (aligned with ListScreen / StoreUpdatesScreen)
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
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = CandySpacing.ScreenHorizontal)
                                    .padding(top = 0.dp, bottom = 10.dp),
                            ) {
                                InspectSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                    placeholder = stringResource(R.string.inspect_detail_search_hint),
                                    backdrop = backdrop,
                                )
                            }
                        }

                        // Clean Identity Header Card + Feature Pills
                        AppDetailIdentityCard(
                            data = data,
                            prefs = prefs,
                            motionEnabled = motionEnabled,
                            onIconClick = { showFurtherActions = true },
                            onFeatureClick = { badge ->
                                if (badge.kind == FeatureKind.APP_INFO) {
                                    showAppInfo = true
                                } else {
                                    activeFeature = badge
                                }
                            },
                        )

                        // 10 solid soft-capsule main tabs
                        LazyRow(
                            state = tabRowState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 6.dp),
                            contentPadding = PaddingValues(horizontal = CandySpacing.ScreenHorizontal),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(DetailTab.entries) { idx, tab ->
                                SoftCapsuleChip(
                                    text = stringResource(tab.titleRes),
                                    selected = pagerJump.selectedPage == idx,
                                    onClick = { pagerJump.selectPage(idx, animated = motionEnabled) },
                                )
                            }
                        }

                        // Compact single-row sub-toolbar: reflects filtered count when searching; hidden when 0 items or DEX is loading
                        val trimmedQuery = searchQuery.trim()
                        val currentTabCount = when (currentTab) {
                            DetailTab.NATIVE -> (data.nativeLibsByDir[selectedNativeDir]
                                ?: data.nativeLibsByDir.values.firstOrNull().orEmpty()).count {
                                trimmedQuery.isEmpty() ||
                                    it.name.contains(trimmedQuery, ignoreCase = true) ||
                                    it.rule?.displayLabel(prefs.ruleLanguage)?.contains(trimmedQuery, ignoreCase = true) == true
                            }
                            DetailTab.SERVICES -> data.services.count {
                                trimmedQuery.isEmpty() ||
                                    it.name.contains(trimmedQuery, ignoreCase = true) ||
                                    it.processName.contains(trimmedQuery, ignoreCase = true) ||
                                    it.rule?.displayLabel(prefs.ruleLanguage)?.contains(trimmedQuery, ignoreCase = true) == true
                            }
                            DetailTab.ACTIVITIES -> data.activities.count {
                                trimmedQuery.isEmpty() ||
                                    it.name.contains(trimmedQuery, ignoreCase = true) ||
                                    it.processName.contains(trimmedQuery, ignoreCase = true) ||
                                    it.rule?.displayLabel(prefs.ruleLanguage)?.contains(trimmedQuery, ignoreCase = true) == true
                            }
                            DetailTab.RECEIVERS -> data.receivers.count {
                                trimmedQuery.isEmpty() ||
                                    it.name.contains(trimmedQuery, ignoreCase = true) ||
                                    it.processName.contains(trimmedQuery, ignoreCase = true) ||
                                    it.rule?.displayLabel(prefs.ruleLanguage)?.contains(trimmedQuery, ignoreCase = true) == true
                            }
                            DetailTab.PROVIDERS -> data.providers.count {
                                trimmedQuery.isEmpty() ||
                                    it.name.contains(trimmedQuery, ignoreCase = true) ||
                                    it.processName.contains(trimmedQuery, ignoreCase = true) ||
                                    it.rule?.displayLabel(prefs.ruleLanguage)?.contains(trimmedQuery, ignoreCase = true) == true
                            }
                            DetailTab.DEX -> dexLibs?.count {
                                trimmedQuery.isEmpty() ||
                                    it.name.contains(trimmedQuery, ignoreCase = true) ||
                                    it.rule?.displayLabel(prefs.ruleLanguage)?.contains(trimmedQuery, ignoreCase = true) == true
                            } ?: 0
                            DetailTab.PERMISSIONS -> data.permissions.count {
                                trimmedQuery.isEmpty() || it.name.contains(trimmedQuery, ignoreCase = true)
                            }
                            DetailTab.METADATA -> data.metadata.count {
                                trimmedQuery.isEmpty() ||
                                    it.name.contains(trimmedQuery, ignoreCase = true) ||
                                    it.value.contains(trimmedQuery, ignoreCase = true)
                            }
                            DetailTab.STATIC -> data.staticLibs.count {
                                trimmedQuery.isEmpty() ||
                                    it.name.contains(trimmedQuery, ignoreCase = true) ||
                                    it.path.contains(trimmedQuery, ignoreCase = true)
                            }
                            DetailTab.SIGNATURES -> data.signatures.size
                        }
                        val showDexLoading = io.candy.tick.ui.common.rememberMinDwellBusy(
                            busy = currentTab == DetailTab.DEX && (dexLoading || dexLibs == null),
                        )
                        val showSubToolbar = currentTab != DetailTab.SIGNATURES &&
                            !(currentTab == DetailTab.DEX && (showDexLoading || dexLibs == null)) &&
                            (currentTabCount > 0 || (currentTab == DetailTab.NATIVE && nativeDirs.size > 1))
                        val isNativeTab = currentTab == DetailTab.NATIVE
                        val currentSortAscending = if (isNativeTab) nativeSortAscending else nameSortAscending
                        AnimatedVisibility(
                            visible = showSubToolbar,
                            enter = if (motionEnabled) {
                                expandVertically(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
                            } else EnterTransition.None,
                            exit = if (motionEnabled) {
                                shrinkVertically(tween(Motion.PRESS, easing = Motion.Decelerate)) +
                                    fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                            } else ExitTransition.None,
                        ) {
                            DetailSubToolbar(
                                currentTab = currentTab,
                                nativeDirs = nativeDirs,
                                selectedNativeDir = selectedNativeDir,
                                nativeLibsByDir = data.nativeLibsByDir,
                                itemCount = currentTabCount,
                                libSortMode = prefs.libSortMode,
                                sortAscending = currentSortAscending,
                                motionEnabled = motionEnabled,
                                onSelectNativeDir = { selectedNativeDir = it },
                                onSortClick = {
                                    if (isNativeTab) {
                                        showNativeSortSheet = true
                                    } else {
                                        nameSortAscending = !nameSortAscending
                                    }
                                },
                            )
                        }

                        // HorizontalPager for 10 tabs
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f),
                        ) { page ->
                            val tab = DetailTab.entries[page]
                            val tabTitle = stringResource(tab.titleRes)
                            val q = searchQuery.trim()
                            val isSearching = q.isNotEmpty()
                            val clearSearchAction: () -> Unit = { searchQuery = "" }
                            val tabListState = tabListStates[page]
                            Box(modifier = Modifier.fillMaxSize().then(pagerJump.pageModifier(page))) {
                            when (tab) {
                                DetailTab.NATIVE -> {
                                    AnimatedContent(
                                        targetState = selectedNativeDir,
                                        modifier = Modifier.fillMaxSize(),
                                        transitionSpec = {
                                            if (!motionEnabled) {
                                                EnterTransition.None togetherWith ExitTransition.None
                                            } else {
                                                val fromIdx = nativeDirs.indexOf(initialState)
                                                val toIdx = nativeDirs.indexOf(targetState)
                                                val direction = if (fromIdx >= 0 && toIdx >= 0 && toIdx < fromIdx) -1 else 1
                                                val enter = fadeIn(
                                                    tween(Motion.PHASE, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate),
                                                ) + slideInHorizontally(
                                                    tween(Motion.PHASE, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate),
                                                    initialOffsetX = { fullWidth -> direction * (fullWidth / 12) },
                                                )
                                                val exit = fadeOut(
                                                    tween(Motion.PRESS, easing = Motion.Decelerate),
                                                ) + slideOutHorizontally(
                                                    tween(Motion.PRESS, easing = Motion.Decelerate),
                                                    targetOffsetX = { fullWidth -> -direction * (fullWidth / 16) },
                                                )
                                                enter togetherWith exit
                                            }
                                        },
                                        label = "nativeDirContent",
                                    ) { dir ->
                                        val libs = (data.nativeLibsByDir[dir]
                                            ?: data.nativeLibsByDir.values.firstOrNull().orEmpty())
                                            .filter {
                                                q.isEmpty() ||
                                                    it.name.contains(q, ignoreCase = true) ||
                                                    it.rule?.displayLabel(prefs.ruleLanguage)?.contains(q, ignoreCase = true) == true
                                            }
                                            .let { list ->
                                                val sorted = if (prefs.libSortMode == LibSortMode.SIZE) {
                                                    list.sortedWith(
                                                        if (nativeSortAscending) {
                                                            compareBy<io.candy.tick.inspect.NativeLibItem> { it.sizeBytes }
                                                                .thenBy { it.name.lowercase() }
                                                        } else {
                                                            compareByDescending<io.candy.tick.inspect.NativeLibItem> { it.sizeBytes }
                                                                .thenBy { it.name.lowercase() }
                                                        },
                                                    )
                                                } else {
                                                    val base = list.sortedBy { it.name.lowercase() }
                                                    if (nativeSortAscending) base else base.reversed()
                                                }
                                                sorted
                                            }
                                        if (libs.isEmpty()) {
                                            EmptyDetailTabPlaceholder(
                                                tabLabel = tabTitle,
                                                isSearching = isSearching,
                                                onClearSearch = clearSearchAction,
                                            )
                                        } else {
                                            // 每个 ABI 目录持有独立 LazyListState，防止切换 ABI 滑入滑出期间两份列表争抢同一状态
                                            val dirListState = remember(dir) { LazyListState() }
                                            SortTransitionListHost(
                                                sortKey = prefs.libSortMode to nativeSortAscending,
                                                itemCount = libs.size,
                                                motionEnabled = motionEnabled,
                                                defaultListState = dirListState,
                                                onActiveListStateChanged = { tabListStates[page] = it },
                                            ) { (activeMode, activeAsc), activeState ->
                                                val sortedForState = remember(data.nativeLibsByDir, dir, q, activeMode, activeAsc, prefs.ruleLanguage) {
                                                    (data.nativeLibsByDir[dir]
                                                        ?: data.nativeLibsByDir.values.firstOrNull().orEmpty())
                                                        .filter {
                                                            q.isEmpty() ||
                                                                it.name.contains(q, ignoreCase = true) ||
                                                                it.rule?.displayLabel(prefs.ruleLanguage)?.contains(q, ignoreCase = true) == true
                                                        }
                                                        .let { list ->
                                                            val s = if (activeMode == LibSortMode.SIZE) {
                                                                list.sortedWith(
                                                                    if (activeAsc) {
                                                                        compareBy<io.candy.tick.inspect.NativeLibItem> { it.sizeBytes }
                                                                            .thenBy { it.name.lowercase() }
                                                                    } else {
                                                                        compareByDescending<io.candy.tick.inspect.NativeLibItem> { it.sizeBytes }
                                                                            .thenBy { it.name.lowercase() }
                                                                    },
                                                                )
                                                            } else {
                                                                val base = list.sortedBy { it.name.lowercase() }
                                                                if (activeAsc) base else base.reversed()
                                                            }
                                                            s
                                                        }
                                                }
                                                NativeLibGroupedCardList(
                                                    libs = sortedForState,
                                                    prefs = prefs,
                                                    listState = activeState,
                                                    navBarBottom = navBarBottom,
                                                    onItemClick = { lib ->
                                                        activeLibDetail = LibDetailTarget(
                                                            name = lib.name,
                                                            ruleType = RuleType.NATIVE,
                                                            rule = lib.rule,
                                                            elfInfo = lib.elfInfo,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                DetailTab.SERVICES -> SortTransitionListHost(
                                    sortKey = nameSortAscending,
                                    itemCount = data.services.size,
                                    motionEnabled = motionEnabled,
                                    defaultListState = tabListState,
                                    onActiveListStateChanged = { tabListStates[page] = it },
                                ) { activeAsc, activeState ->
                                    ComponentGroupedCardList(
                                        items = data.services,
                                        query = q,
                                        ascending = activeAsc,
                                        tabLabel = tabTitle,
                                        onClearSearch = clearSearchAction,
                                        prefs = prefs,
                                        ruleType = RuleType.SERVICE,
                                        listState = activeState,
                                        navBarBottom = navBarBottom,
                                        onItemClick = { activeLibDetail = it },
                                    )
                                }
                                DetailTab.ACTIVITIES -> SortTransitionListHost(
                                    sortKey = nameSortAscending,
                                    itemCount = data.activities.size,
                                    motionEnabled = motionEnabled,
                                    defaultListState = tabListState,
                                    onActiveListStateChanged = { tabListStates[page] = it },
                                ) { activeAsc, activeState ->
                                    ComponentGroupedCardList(
                                        items = data.activities,
                                        query = q,
                                        ascending = activeAsc,
                                        tabLabel = tabTitle,
                                        onClearSearch = clearSearchAction,
                                        prefs = prefs,
                                        ruleType = RuleType.ACTIVITY,
                                        listState = activeState,
                                        navBarBottom = navBarBottom,
                                        onItemClick = { activeLibDetail = it },
                                    )
                                }
                                DetailTab.RECEIVERS -> SortTransitionListHost(
                                    sortKey = nameSortAscending,
                                    itemCount = data.receivers.size,
                                    motionEnabled = motionEnabled,
                                    defaultListState = tabListState,
                                    onActiveListStateChanged = { tabListStates[page] = it },
                                ) { activeAsc, activeState ->
                                    ComponentGroupedCardList(
                                        items = data.receivers,
                                        query = q,
                                        ascending = activeAsc,
                                        tabLabel = tabTitle,
                                        onClearSearch = clearSearchAction,
                                        prefs = prefs,
                                        ruleType = RuleType.RECEIVER,
                                        listState = activeState,
                                        navBarBottom = navBarBottom,
                                        onItemClick = { activeLibDetail = it },
                                    )
                                }
                                DetailTab.PROVIDERS -> SortTransitionListHost(
                                    sortKey = nameSortAscending,
                                    itemCount = data.providers.size,
                                    motionEnabled = motionEnabled,
                                    defaultListState = tabListState,
                                    onActiveListStateChanged = { tabListStates[page] = it },
                                ) { activeAsc, activeState ->
                                    ComponentGroupedCardList(
                                        items = data.providers,
                                        query = q,
                                        ascending = activeAsc,
                                        tabLabel = tabTitle,
                                        onClearSearch = clearSearchAction,
                                        prefs = prefs,
                                        ruleType = RuleType.PROVIDER,
                                        listState = activeState,
                                        navBarBottom = navBarBottom,
                                        onItemClick = { activeLibDetail = it },
                                    )
                                }
                                DetailTab.DEX -> {
                                    val loadedDex = dexLibs
                                    AnimatedContent(
                                        targetState = (showDexLoading || loadedDex == null) to loadedDex,
                                        contentKey = { it.first },
                                        transitionSpec = {
                                            if (motionEnabled) {
                                                fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                                                    fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                                            } else {
                                                EnterTransition.None togetherWith ExitTransition.None
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                        label = "dexTabContent",
                                    ) { (isLoading, dexItems) ->
                                        if (isLoading || dexItems == null) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .navigationBarsPadding()
                                                    .padding(bottom = 32.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                LoadingDots()
                                            }
                                        } else {
                                            SortTransitionListHost(
                                                sortKey = nameSortAscending,
                                                itemCount = dexItems.size,
                                                motionEnabled = motionEnabled,
                                                defaultListState = tabListState,
                                                onActiveListStateChanged = { tabListStates[page] = it },
                                            ) { activeAsc, activeState ->
                                                DexGroupedCardList(
                                                    items = dexItems,
                                                query = q,
                                                ascending = activeAsc,
                                                tabLabel = tabTitle,
                                                onClearSearch = clearSearchAction,
                                                prefs = prefs,
                                                listState = activeState,
                                                navBarBottom = navBarBottom,
                                                    onItemClick = { item ->
                                                        activeLibDetail = LibDetailTarget(
                                                            name = item.name,
                                                            ruleType = RuleType.DEX,
                                                            rule = item.rule,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                DetailTab.PERMISSIONS -> SortTransitionListHost(
                                    sortKey = nameSortAscending,
                                    itemCount = data.permissions.size,
                                    motionEnabled = motionEnabled,
                                    defaultListState = tabListState,
                                    onActiveListStateChanged = { tabListStates[page] = it },
                                ) { activeAsc, activeState ->
                                    PermissionGroupedCardList(
                                        items = data.permissions,
                                        query = q,
                                        ascending = activeAsc,
                                        tabLabel = tabTitle,
                                        onClearSearch = clearSearchAction,
                                        listState = activeState,
                                        navBarBottom = navBarBottom,
                                        onItemClick = { activePermission = it },
                                    )
                                }
                                DetailTab.METADATA -> SortTransitionListHost(
                                    sortKey = nameSortAscending,
                                    itemCount = data.metadata.size,
                                    motionEnabled = motionEnabled,
                                    defaultListState = tabListState,
                                    onActiveListStateChanged = { tabListStates[page] = it },
                                ) { activeAsc, activeState ->
                                    MetadataGroupedCardList(
                                        items = data.metadata,
                                        query = q,
                                        ascending = activeAsc,
                                        tabLabel = tabTitle,
                                        onClearSearch = clearSearchAction,
                                        prefs = prefs,
                                        listState = activeState,
                                        navBarBottom = navBarBottom,
                                        onItemClick = { item ->
                                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                                            clipboard?.setPrimaryClip(
                                                ClipData.newPlainText(item.name, "${item.name}=${item.value}"),
                                            )
                                            Feedback.show(resources.getString(R.string.inspect_copied_toast))
                                        },
                                    )
                                }
                                DetailTab.STATIC -> SortTransitionListHost(
                                    sortKey = nameSortAscending,
                                    itemCount = data.staticLibs.size,
                                    motionEnabled = motionEnabled,
                                    defaultListState = tabListState,
                                    onActiveListStateChanged = { tabListStates[page] = it },
                                ) { activeAsc, activeState ->
                                    StaticLibGroupedCardList(
                                        items = data.staticLibs,
                                        query = q,
                                        ascending = activeAsc,
                                        tabLabel = tabTitle,
                                        onClearSearch = clearSearchAction,
                                        prefs = prefs,
                                        listState = activeState,
                                        navBarBottom = navBarBottom,
                                        onItemClick = { item ->
                                            activeLibDetail = LibDetailTarget(
                                                name = item.name,
                                                ruleType = RuleType.STATIC,
                                                rule = item.rule,
                                            )
                                        },
                                    )
                                }
                                DetailTab.SIGNATURES -> SignatureList(
                                    items = data.signatures,
                                    tabLabel = tabTitle,
                                    listState = tabListState,
                                    navBarBottom = navBarBottom,
                                )
                            }
                            }
                        }
                    }

                    // All sheets
                    FurtherActionsSheet(
                        show = showFurtherActions,
                        detail = data,
                        onLaunchClick = {
                            val entries = data.launchActivities
                            when {
                                entries.isEmpty() -> Feedback.show(resources.getString(R.string.inspect_no_launch_entry))
                                entries.size == 1 -> launchSpecificActivity(context, entries.first())
                                else -> showLaunchAlternatives = true
                            }
                        },
                        onDismiss = { showFurtherActions = false },
                    )
                    LaunchAlternativesSheet(
                        show = showLaunchAlternatives,
                        activities = data.launchActivities,
                        onDismiss = { showLaunchAlternatives = false },
                    )
                    AppInfoSheet(
                        show = showAppInfo,
                        properties = data.appProperties,
                        locales = data.localeResources,
                        onDismiss = { showAppInfo = false },
                    )
                    FeatureDetailSheet(
                        badge = activeFeature,
                        onOpenAppDetail = onOpenAppDetail,
                        onDismiss = { activeFeature = null },
                    )
                    LibDetailSheet(
                        target = activeLibDetail,
                        rulesUpdater = container.rulesUpdater,
                        repo = prefs.rulesRepo,
                        preferredLang = prefs.ruleLanguage,
                        onLanguageChange = { lang ->
                            container.inspectPrefsStore.update { it.copy(ruleLanguage = lang) }
                        },
                        onDismiss = { activeLibDetail = null },
                    )
                    PermissionDetailSheet(
                        permission = activePermission,
                        onDismiss = { activePermission = null },
                    )
                    CandySortSheet(
                        show = showNativeSortSheet,
                        title = stringResource(R.string.sort_title),
                        options = listOf(
                            SortSheetOption(
                                value = LibSortMode.SIZE,
                                title = stringResource(R.string.inspect_sort_by_size),
                                summary = stringResource(
                                    if (if (prefs.libSortMode == LibSortMode.SIZE) nativeSortAscending else LibSortMode.SIZE.defaultAscending) {
                                        R.string.inspect_lib_sort_size_smallest
                                    } else {
                                        R.string.inspect_lib_sort_size_largest
                                    },
                                ),
                                ascending = if (prefs.libSortMode == LibSortMode.SIZE) nativeSortAscending else LibSortMode.SIZE.defaultAscending,
                            ),
                            SortSheetOption(
                                value = LibSortMode.NAME,
                                title = stringResource(R.string.inspect_sort_by_name),
                                summary = stringResource(
                                    if (if (prefs.libSortMode == LibSortMode.NAME) nativeSortAscending else LibSortMode.NAME.defaultAscending) {
                                        R.string.inspect_lib_sort_name_az
                                    } else {
                                        R.string.inspect_lib_sort_name_za
                                    },
                                ),
                                ascending = if (prefs.libSortMode == LibSortMode.NAME) nativeSortAscending else LibSortMode.NAME.defaultAscending,
                            ),
                        ),
                        selectedValue = prefs.libSortMode,
                        directionHint = stringResource(R.string.sort_direction_hint),
                        onSelect = { picked ->
                            container.inspectPrefsStore.update { cur ->
                                if (cur.libSortMode == picked) {
                                    cur.copy(libSortAscending = !cur.effectiveLibSortAscending)
                                } else {
                                    cur.copy(
                                        libSortModeKey = picked.key,
                                        libSortAscending = picked.defaultAscending,
                                    )
                                }
                            }
                        },
                        onDismiss = { showNativeSortSheet = false },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppDetailIdentityCard(
    data: AppDetailData,
    prefs: InspectPrefs,
    motionEnabled: Boolean,
    onIconClick: () -> Unit,
    onFeatureClick: (FeatureBadge) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val iconInteraction = remember { MutableInteractionSource() }

    CandyCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CandySpacing.ScreenHorizontal)
            .padding(top = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Unified 48dp/12dp Squircle app icon (matches IconDecodeCeiling = 48dp, zero upscaling)
                Box(
                    modifier = Modifier
                        .then(if (motionEnabled) Modifier.pressable(iconInteraction, SinkFeedback()) else Modifier)
                        .squircleClip(io.candy.tick.ui.common.AppIconSpec.CardCorner)
                        .clickable(
                            interactionSource = iconInteraction,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.store_more_actions),
                            onClick = onIconClick,
                        ),
                ) {
                    PackageIconView(
                        packageName = data.packageName,
                        size = io.candy.tick.ui.common.AppIconSpec.CardSize,
                        corner = io.candy.tick.ui.common.AppIconSpec.CardCorner,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = data.label,
                            style = MiuixTheme.textStyles.title4,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .longPressCopy(
                                    label = stringResource(R.string.copy_label_app_name),
                                    value = data.label,
                                ),
                        )
                        val has32BitLibs = data.nativeLibsByDir.keys.any {
                            it in setOf("armeabi-v7a", "armeabi", "x86", "mips", "riscv32")
                        }
                        val has64BitLibs = data.nativeLibsByDir.keys.any {
                            it in setOf("arm64-v8a", "x86_64", "mips64", "riscv64")
                        }
                        val inactiveAbi = when {
                            AbiCode.is64Bit(data.abi) && has32BitLibs -> AbiCode.ARMV7
                            AbiCode.is32Bit(data.abi) && has64BitLibs -> AbiCode.ARMV8
                            else -> null
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AbiBadgeChip(abi = data.abi, tinted = prefs.tintAbiLabel)
                            if (inactiveAbi != null) {
                                AbiBadgeChip(
                                    abi = inactiveAbi,
                                    tinted = false,
                                    muted = true,
                                )
                            }
                        }
                    }
                    Text(
                        text = data.packageName,
                        style = io.candy.tick.ui.theme.MonoTokenStyle,
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.longPressCopy(
                            label = stringResource(R.string.copy_label_package_name),
                            value = data.packageName,
                        ),
                    )
                    val versionText = "${data.versionName} (${data.versionCode})"
                    Text(
                        text = versionText,
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.longPressCopy(
                            label = stringResource(R.string.copy_label_version),
                            value = versionText,
                        ),
                    )
                    val targetText = if (prefs.showAndroidVersion) {
                        "Target ${androidVersionNameForApi(data.targetSdk)}"
                    } else {
                        "Target ${data.targetSdk}"
                    }
                    val sizeText = data.packageSizeBytes.takeIf { it > 0L }
                        ?.let { formatBytes(it, prefs.snapshotUseIecUnit) }
                    val metaCopyText = if (sizeText != null) "$targetText · $sizeText" else targetText
                    FlowRow(
                        itemVerticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                        modifier = Modifier.longPressCopy(
                            label = stringResource(R.string.copy_label_version),
                            value = metaCopyText,
                        ),
                    ) {
                        Text(
                            text = targetText,
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (sizeText != null) {
                            Text(
                                text = sizeText,
                                style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                color = scheme.onSurfaceContainerVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            if (data.features.isNotEmpty()) {
                SectionDivider()
                val featureScrollState = rememberScrollState()
                val hasFeatureOverflow by remember {
                    androidx.compose.runtime.derivedStateOf {
                        featureScrollState.maxValue in 1 until Int.MAX_VALUE
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            compositingStrategy = if (hasFeatureOverflow) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                        }
                        .drawWithContent {
                            drawContent()
                            val max = featureScrollState.maxValue
                            if (max !in 1 until Int.MAX_VALUE) return@drawWithContent
                            val featherPx = 18.dp.toPx().coerceAtMost(size.width * 0.2f)
                            if (featherPx <= 0f) return@drawWithContent
                            val leftStrength = (featureScrollState.value / featherPx).coerceIn(0f, 1f)
                            val rightStrength = ((max - featureScrollState.value) / featherPx).coerceIn(0f, 1f)
                            if (leftStrength > 0.001f) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Black.copy(alpha = 1f - leftStrength), Color.Black),
                                        startX = 0f,
                                        endX = featherPx,
                                    ),
                                    topLeft = Offset.Zero,
                                    size = Size(featherPx, size.height),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            if (rightStrength > 0.001f) {
                                val startX = size.width - featherPx
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Black, Color.Black.copy(alpha = 1f - rightStrength)),
                                        startX = startX,
                                        endX = size.width,
                                    ),
                                    topLeft = Offset(startX, 0f),
                                    size = Size(featherPx, size.height),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        .horizontalScroll(featureScrollState),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    data.features.forEach { badge ->
                        FeaturePillChip(
                            badge = badge,
                            motionEnabled = motionEnabled,
                            onClick = { onFeatureClick(badge) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturePillChip(
    badge: FeatureBadge,
    motionEnabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val (iconRes, label, bg, fg) = when (badge.kind) {
        FeatureKind.APP_INFO -> Quad(
            R.drawable.ic_info,
            stringResource(R.string.inspect_app_info_title),
            scheme.surfaceContainerHigh,
            scheme.onSurface,
        )
        FeatureKind.INSTALL_SOURCE -> Quad(
            R.drawable.ic_download,
            stringResource(R.string.inspect_tab_install_source_short),
            scheme.surfaceContainerHigh,
            scheme.onSurface,
        )
        FeatureKind.PAGE_SIZE_16KB -> {
            val aligned = badge.isPositive != false
            Quad(
                R.drawable.ic_check_circle,
                "16 KB",
                if (aligned) semantic.successContainer else semantic.warningContainer,
                if (aligned) semantic.success else semantic.warning,
            )
        }
        FeatureKind.KOTLIN -> Quad(R.drawable.ic_tag, "Kotlin", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.COMPOSE -> Quad(R.drawable.ic_star, "Compose", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.AGP -> Quad(R.drawable.ic_package, "AGP", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.SPLIT_APKS -> Quad(R.drawable.ic_inspect, "Split", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.XPOSED -> Quad(R.drawable.ic_shield, "Xposed", semantic.warningContainer, semantic.warning)
        FeatureKind.PLAY_SIGNING -> Quad(R.drawable.ic_lock, "Play", scheme.surfaceContainerHigh, scheme.onSurface)
        FeatureKind.PWA -> Quad(R.drawable.ic_globe, "PWA", scheme.surfaceContainerHigh, scheme.onSurface)
    }

    Row(
        modifier = Modifier
            .then(if (motionEnabled) Modifier.pressable(interactionSource, SinkFeedback()) else Modifier)
            .squircleSurface(color = bg, cornerRadius = CandyRadius.Inner)
            .squircleClip(CandyRadius.Inner)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(iconRes),
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun DetailSubToolbar(
    currentTab: DetailTab,
    nativeDirs: List<String>,
    selectedNativeDir: String,
    nativeLibsByDir: Map<String, List<NativeLibItem>>,
    itemCount: Int,
    libSortMode: LibSortMode,
    sortAscending: Boolean,
    motionEnabled: Boolean,
    onSelectNativeDir: (String) -> Unit,
    onSortClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val sortInteraction = remember { MutableInteractionSource() }
    val showNativeSegmented = currentTab == DetailTab.NATIVE && nativeDirs.size > 1
    val abiScrollState = rememberScrollState()
    // ScrollState.maxValue 首次测量前默认为 Int.MAX_VALUE，排除哨兵值避免首帧闪烁；
    // 羽化与离屏层条件保持同源，不绑 showNativeSegmented，确保切走标签淡出期间不断层发黑也不硬裁切
    val hasHorizontalOverflow = abiScrollState.maxValue in 1 until Int.MAX_VALUE

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CandySpacing.ScreenHorizontal, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左侧统一显示「共 X 项」（原生库下对应当前选中 ABI 目录项数）
        Text(
            text = stringResource(R.string.inspect_detail_item_count, itemCount),
            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
            color = scheme.onSurfaceContainerVariant,
            maxLines = 1,
            softWrap = false,
        )

        // 中间弹性区：多 ABI 时右对齐紧贴排序钮；放得下时零修饰，溢出时启用动态双侧透明羽化 + 同歩淡出的微分割线
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd,
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showNativeSegmented,
                enter = if (motionEnabled) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else EnterTransition.None,
                exit = if (motionEnabled) fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) else ExitTransition.None,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .graphicsLayer {
                                compositingStrategy = if (hasHorizontalOverflow) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                            }
                            .drawWithContent {
                                drawContent()
                                val max = abiScrollState.maxValue
                                if (max !in 1 until Int.MAX_VALUE) return@drawWithContent
                                val featherPx = 16.dp.toPx().coerceAtMost(size.width * 0.25f)
                                if (featherPx <= 0f) return@drawWithContent
                                val leftStrength = (abiScrollState.value / featherPx).coerceIn(0f, 1f)
                                val rightStrength = ((max - abiScrollState.value) / featherPx).coerceIn(0f, 1f)
                                if (leftStrength > 0.001f) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Black.copy(alpha = 1f - leftStrength),
                                                Color.Black,
                                            ),
                                            startX = 0f,
                                            endX = featherPx,
                                        ),
                                        topLeft = Offset.Zero,
                                        size = Size(featherPx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                                if (rightStrength > 0.001f) {
                                    val startX = size.width - featherPx
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Black,
                                                Color.Black.copy(alpha = 1f - rightStrength),
                                            ),
                                            startX = startX,
                                            endX = size.width,
                                        ),
                                        topLeft = Offset(startX, 0f),
                                        size = Size(featherPx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                            .horizontalScroll(abiScrollState),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        nativeDirs.forEach { dir ->
                            SoftCapsuleChip(
                                text = dir,
                                selected = selectedNativeDir == dir,
                                onClick = { onSelectNativeDir(dir) },
                            )
                        }
                    }
                    if (hasHorizontalOverflow) {
                        val isDark = io.candy.tick.ui.theme.LocalDarkTheme.current
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(16.dp)
                                .background(
                                    scheme.onSurface.copy(alpha = if (isDark) 0.22f else 0.18f),
                                    androidx.compose.foundation.shape.RoundedCornerShape(0.5.dp),
                                ),
                        )
                    }
                }
            }
        }

        // 右侧排序胶囊：始终占位防切换 ABI 时横向跳动；仅 ≤1 项时置灰禁用
        val canSort = itemCount > 1
        val sortAlpha by animateFloatAsState(
            targetValue = if (canSort) 1f else 0.42f,
            animationSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
            label = "detailSortAlpha",
        )
        val sortLabel = stringResource(
            if (libSortMode == LibSortMode.SIZE && currentTab == DetailTab.NATIVE) {
                R.string.inspect_sort_short_size
            } else {
                R.string.inspect_sort_short_name
            },
        )
        val sortDirLabel = stringResource(if (sortAscending) R.string.sort_ascending else R.string.sort_descending)
        val sortA11y = "${stringResource(R.string.sort_title)}: $sortLabel, $sortDirLabel"
        Box(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .graphicsLayer { alpha = sortAlpha }
                .semantics(mergeDescendants = true) { contentDescription = sortA11y }
                .then(if (motionEnabled && canSort) Modifier.pressable(sortInteraction, SinkFeedback()) else Modifier)
                .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Pill)
                .squircleClip(CandyRadius.Pill)
                .clickable(
                    enabled = canSort,
                    interactionSource = sortInteraction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onSortClick,
                )
                .padding(horizontal = 11.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_sort),
                    contentDescription = null,
                    tint = scheme.onSurfaceContainerVariant,
                    modifier = Modifier
                        .size(13.dp)
                        .graphicsLayer { rotationX = if (sortAscending) 180f else 0f },
                )
                Text(
                    text = sortLabel,
                    style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun <K> SortTransitionListHost(
    sortKey: K,
    itemCount: Int,
    motionEnabled: Boolean,
    defaultListState: LazyListState,
    onActiveListStateChanged: (LazyListState) -> Unit,
    content: @Composable (K, LazyListState) -> Unit,
) {
    if (itemCount <= 24 || !motionEnabled) {
        LaunchedEffect(defaultListState) { onActiveListStateChanged(defaultListState) }
        var initialized by remember { mutableStateOf(false) }
        LaunchedEffect(sortKey) {
            if (!initialized) {
                initialized = true
            } else if (
                defaultListState.firstVisibleItemIndex > 0 ||
                defaultListState.firstVisibleItemScrollOffset > 0
            ) {
                // 避免在已在顶部时调用 scrollToItem(0) 触发 LazyLayoutItemAnimator.reset() 杀掉 animateItem 滑移动效
                if (motionEnabled) {
                    defaultListState.animateScrollToItem(0)
                } else {
                    defaultListState.scrollToItem(0)
                }
            }
        }
        content(sortKey, defaultListState)
    } else {
        AnimatedContent(
            targetState = sortKey,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                    fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate))
            },
            label = "longListSortCrossfade",
        ) { activeKey ->
            val state = remember { LazyListState() }
            LaunchedEffect(state) { onActiveListStateChanged(state) }
            content(activeKey, state)
        }
    }
}

private fun <T> List<T>.withUniqueKeys(baseKey: (T) -> String): List<Pair<String, T>> {
    val counts = HashMap<String, Int>(size)
    return map { item ->
        val raw = baseKey(item)
        val seen = counts[raw] ?: 0
        counts[raw] = seen + 1
        val unique = if (seen == 0) raw else "$raw#$seen"
        unique to item
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun RuleBadgeWithShield(label: String) {
    val scheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .widthIn(max = 148.dp)
            .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Pill)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_shield),
            contentDescription = null,
            tint = scheme.primaryVariant,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NativeLibGroupedCardList(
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
                    if (lib.rule != null) {
                        RuleBadgeWithShield(lib.rule.displayLabel(prefs.ruleLanguage))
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
private fun ComponentGroupedCardList(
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
                            if (item.rule != null) {
                                RuleBadgeWithShield(item.rule.displayLabel(prefs.ruleLanguage))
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
private fun PermissionGroupedCardList(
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
private fun MetadataGroupedCardList(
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
                    if (meta.rule != null) {
                        RuleBadgeWithShield(meta.rule.displayLabel(prefs.ruleLanguage))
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
private fun DexGroupedCardList(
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
                    if (item.rule != null) {
                        RuleBadgeWithShield(item.rule.displayLabel(prefs.ruleLanguage))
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
private fun StaticLibGroupedCardList(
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
                    if (item.rule != null) {
                        RuleBadgeWithShield(item.rule.displayLabel(prefs.ruleLanguage))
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
private fun SignatureList(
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
private fun SigLine(label: String, value: String, mono: Boolean = false) {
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
private fun EmptyDetailTabPlaceholder(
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

private fun tabItemCount(data: AppDetailData, tab: DetailTab): Int = when (tab) {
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
