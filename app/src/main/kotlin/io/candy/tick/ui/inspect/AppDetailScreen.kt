package io.candy.tick.ui.inspect

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

import androidx.compose.foundation.layout.ime

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.inspect.FeatureBadge
import io.candy.tick.inspect.FeatureKind
import io.candy.tick.inspect.LibSortMode
import io.candy.tick.inspect.NativeLibItem
import io.candy.tick.inspect.PermissionItem
import io.candy.tick.inspect.RuleType
import io.candy.tick.ui.common.CandySortSheet
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.SortSheetOption
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

internal enum class DetailTab(val titleRes: Int, val ruleType: Int?) {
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
    onOpenStoreForPackage: ((String) -> Unit)? = null,
    onOpenRepoDetail: ((Long) -> Unit)? = null,
) {
    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val resources = LocalResources.current
    val container = (context.applicationContext as CandyTickApp).container
    val vmKey = remember(packageName, apkUri) { "app_detail:$packageName:${apkUri.orEmpty()}" }
    val vm: AppDetailViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        key = vmKey,
        factory = remember(packageName, apkUri, container) {
            AppDetailViewModel.factory(
                packageName = packageName,
                apkUri = apkUri,
                appInspector = container.appInspector,
                rulesDatabase = container.rulesDatabase,
                prefsStore = container.inspectPrefsStore,
            )
        },
    )
    val uiState by vm.state.collectAsStateWithLifecycle()
    val crossLinks by remember(container, packageName, apkUri) {
        container.appStateStore.state
            .map { st ->
                val enabled = st.settings.storePrefs.enabled
                val repo = if (apkUri != null) {
                    null
                } else {
                    st.repos.firstOrNull { it.linkedPackage == packageName }?.let { it.id to "${it.owner}/${it.repo}" }
                }
                enabled to repo
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = remember(container, packageName, apkUri) {
            val st = container.appStateStore.state.value
            val repo = if (apkUri != null) {
                null
            } else {
                st.repos.firstOrNull { it.linkedPackage == packageName }?.let { it.id to "${it.owner}/${it.repo}" }
            }
            st.settings.storePrefs.enabled to repo
        },
    )
    val storeEnabled = crossLinks.first
    val linkedRepo = crossLinks.second
    val prefs = uiState.prefs
    val loading = uiState.loading
    val detail = uiState.detail
    val rulesRevision = uiState.rulesRevision
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()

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

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.onResumeCheckPackageChange()
    }

    val glassEnabled = LocalGlassEffectEnabled.current
    val backdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
    val scheme = MiuixTheme.colorScheme
    val cachedLabel = remember(context, container, packageName, apkUri) {
        if (!apkUri.isNullOrBlank() || packageName.isBlank()) {
            null
        } else {
            container.installedAppCache.scan.value?.apps
                ?.firstOrNull { it.packageName == packageName }
                ?.displayName
                ?: io.candy.tick.util.labelOf(context, packageName)
        }
    }
    val topBarTitle = detail?.label ?: cachedLabel ?: packageName.ifBlank { stringResource(R.string.inspect_detail_title) }
    val loadPhase = io.candy.tick.ui.common.rememberPassiveLoadingPhase(loading = loading)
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
        val navBarBottom = maxOf(
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            WindowInsets.ime.asPaddingValues().calculateBottomPadding(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(backdrop)
                .background(scheme.background)
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            when {
                loadPhase == io.candy.tick.ui.common.PassiveLoadPhase.GRACE -> {
                    Box(Modifier.fillMaxSize())
                }
                loadPhase == io.candy.tick.ui.common.PassiveLoadPhase.LOADING -> {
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
                    val data = detail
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
                            overscrollEffect = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .overScrollHorizontal(isEnabled = { motionEnabled })
                                .scrollEndHaptic()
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
                        var frozenSubTab by remember(data.packageName, apkUri) { mutableStateOf(currentTab) }
                        var frozenSubCount by remember(data.packageName, apkUri) {
                            androidx.compose.runtime.mutableIntStateOf(currentTabCount)
                        }
                        var frozenSubDir by remember(data.packageName, apkUri) { mutableStateOf(selectedNativeDir) }
                        var frozenSubSortAsc by remember(data.packageName, apkUri) { mutableStateOf(currentSortAscending) }
                        if (showSubToolbar) {
                            frozenSubTab = currentTab
                            frozenSubCount = currentTabCount
                            frozenSubDir = selectedNativeDir
                            frozenSubSortAsc = currentSortAscending
                        }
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
                                currentTab = frozenSubTab,
                                nativeDirs = nativeDirs,
                                selectedNativeDir = frozenSubDir,
                                nativeLibsByDir = data.nativeLibsByDir,
                                itemCount = frozenSubCount,
                                libSortMode = prefs.libSortMode,
                                sortAscending = frozenSubSortAsc,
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
                                            feedback.showMessage(resources.getString(R.string.inspect_copied_toast))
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
                                entries.isEmpty() -> feedback.showMessage(resources.getString(R.string.inspect_no_launch_entry))
                                entries.size == 1 -> launchSpecificActivity(context, entries.first())
                                else -> showLaunchAlternatives = true
                            }
                        },
                        onCheckStoreUpdate = if (!data.isExternalApk && storeEnabled && onOpenStoreForPackage != null) {
                            { onOpenStoreForPackage(data.packageName) }
                        } else null,
                        linkedRepoLabel = if (data.isExternalApk) null else linkedRepo?.second,
                        onOpenLinkedRepo = if (!data.isExternalApk && linkedRepo != null && onOpenRepoDetail != null) {
                            { onOpenRepoDetail(linkedRepo.first) }
                        } else null,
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
