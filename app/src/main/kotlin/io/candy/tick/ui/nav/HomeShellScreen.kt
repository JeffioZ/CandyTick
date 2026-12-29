package io.candy.tick.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.ui.common.AdaptiveLayout
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.inspect.InspectScreen
import io.candy.tick.ui.list.ListScreen
import io.candy.tick.ui.settings.SettingsScreen
import io.candy.tick.ui.store.StoreUpdatesScreen
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.OpticalCenterLineHeightStyle
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import io.candy.tick.util.VersionCompare
import io.candy.tick.util.installedVersionName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class HomeNavTab { REPOS, STORE, INSPECT, SETTINGS }

private val BottomNavHeight = NavigationBarDefaults.ItemHeight

private fun HomeNavTab.wideContentMaxWidth(): Dp = when (this) {
    HomeNavTab.REPOS, HomeNavTab.STORE, HomeNavTab.INSPECT -> AdaptiveLayout.MaxOperateContentWidth
    HomeNavTab.SETTINGS -> AdaptiveLayout.MaxReadContentWidth
}

/**
 * 首页三栏工作台壳层（订阅 / 商店 / 设置；商店总开关关闭时自动收敛为两栏）：
 * - 手机紧凑宽度（<600dp）使用 Miuix 原生 [NavigationBar]，平板/折叠屏宽屏（≥600dp）自动切换原生 [NavigationRail]；
 * - 两者统一采用「无底块形状、主色高亮、钴蓝原生 Badge、无矩形按压色块」风格；
 * - 使用 [rememberSaveableStateHolder] 按需挂载选中页签，再次点击当前已选页签平滑滚回该页顶部。
 */
@Composable
internal fun HomeShellScreen(
    isTopRoute: Boolean,
    onOpenAdd: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onOpenStoreSettings: () -> Unit,
    onOpenInspectSettings: () -> Unit = {},
    onOpenGitHubAccelSettings: () -> Unit = {},
    onOpenDownloadSettings: () -> Unit = {},
    onOpenDiagnosticsSettings: () -> Unit = {},
    onOpenTabOrderSettings: () -> Unit = {},
    onOpenLicenses: () -> Unit,
    onOpenAppDetail: (String) -> Unit = {},
    onOpenSnapshotDiff: (Long, String) -> Unit = { _, _ -> },
    onOpenTokenSettings: () -> Unit = {},
    onOpenImport: () -> Unit = {},
    pendingStorePackage: Pair<Int, String>? = null,
    onConsumePendingStorePackage: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as CandyTickApp
    val initialSettings = remember(app) { app.container.appStateStore.state.value.settings }
    val initialNavOrder = remember(initialSettings) {
        io.candy.tick.data.model.TabOrderPreferences.resolveOrder(initialSettings.tabOrder.bottomNav, HomeNavTab.entries)
    }
    val initialHomeTab = remember(initialNavOrder, initialSettings.storePrefs.enabled) {
        initialNavOrder.firstOrNull { initialSettings.storePrefs.enabled || it != HomeNavTab.STORE } ?: HomeNavTab.REPOS
    }
    var selectedTab by rememberSaveable { mutableStateOf(initialHomeTab) }
    var reposReselect by rememberSaveable { mutableIntStateOf(0) }
    var storeReselect by rememberSaveable { mutableIntStateOf(0) }
    var storeJumpUpdatable by rememberSaveable { mutableIntStateOf(0) }
    var activeStoreOpenPkg by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var inspectReselect by rememberSaveable { mutableIntStateOf(0) }
    var settingsReselect by rememberSaveable { mutableIntStateOf(0) }
    val stateHolder = rememberSaveableStateHolder()

    val bottomNavOrderNames by remember(app) {
        app.container.appStateStore.state
            .map { it.settings.tabOrder.bottomNav }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialSettings.tabOrder.bottomNav)
    val orderedNavTabs = remember(bottomNavOrderNames) {
        io.candy.tick.data.model.TabOrderPreferences.resolveOrder(bottomNavOrderNames, HomeNavTab.entries)
    }

    // 轻量计算商店可更新角标数（与 HomeStoreCard 同源口径）
    val storeSlice by remember(app) {
        app.container.appStateStore.state
            .map { it.settings.storePrefs to it.storeState }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = remember(app) {
            app.container.appStateStore.state.value.let { it.settings.storePrefs to it.storeState }
        },
    )
    val storeEnabled = storeSlice.first.enabled
    val homeTab = remember(orderedNavTabs, storeEnabled) {
        orderedNavTabs.firstOrNull { storeEnabled || it != HomeNavTab.STORE } ?: HomeNavTab.REPOS
    }

    // 前台主界面就绪后延迟 350ms 静默预热分析页应用缓存与快照增量 Diff（不碰首帧），切进分析页首帧即出列表与快照
    val snapshotContentChangedLabel = stringResource(io.candy.tick.R.string.inspect_snap_content_changed)
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(350L)
        withContext(Dispatchers.IO) {
            io.candy.tick.util.runQuietly { app.container.appInspector.loadCachedApps() }
            if (!io.candy.tick.data.store.needsInstalledAppsPermission(context)) {
                io.candy.tick.util.runQuietly {
                    val useIec = app.container.inspectPrefsStore.current.snapshotUseIecUnit
                    app.container.snapshotDiffLoader.prewarm(
                        useIec = useIec,
                        contentChangedLabel = snapshotContentChangedLabel,
                    )
                }
            }
        }
    }

    // 前台主界面就绪后延迟 1.5s 静默预热加速测速（仅在总开关开启且为自动选择模式时触发；不碰首帧，后台同步任务不触发）
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1_500L)
        val accelPrefs = app.container.appStateStore.state.value.settings.githubAccel
        if (accelPrefs.enabled && accelPrefs.routingMode == io.candy.tick.data.model.AccelRoutingMode.AUTO_FASTEST) {
            app.container.githubAccelEngine.triggerAutoTestIfStale(onlyIfAutoMode = true)
        }
    }

    BackHandler(enabled = isTopRoute && selectedTab != homeTab) {
        selectedTab = homeTab
    }

    LaunchedEffect(storeEnabled, homeTab) {
        if (!storeEnabled && selectedTab == HomeNavTab.STORE) {
            selectedTab = homeTab
        }
    }
    LaunchedEffect(pendingStorePackage, storeEnabled) {
        val req = pendingStorePackage ?: return@LaunchedEffect
        if (storeEnabled) {
            selectedTab = HomeNavTab.STORE
            activeStoreOpenPkg = req
        }
        onConsumePendingStorePackage()
    }
    val installedScan by app.container.installedAppCache.scan.collectAsStateWithLifecycle()
    val storeBadgeCount = remember(storeSlice, installedScan) {
        val (prefs, storeState) = storeSlice
        if (!prefs.isActive) return@remember 0
        val byPkg = installedScan?.apps.orEmpty().associateBy { it.packageName }
        val scanComplete = installedScan?.complete
        var confirmed = 0
        for (entry in storeState.updates.values) {
            val local = byPkg[entry.packageName]
            if (local == null && scanComplete == true) continue
            if (StoreCatalog.confirmedCandidate(entry, prefs, storeState, local) != null) {
                confirmed++
            }
        }
        confirmed
    }

    // 轻量计算订阅页「未读且可更新」角标数（策略 2：进入详情阅读该版本或安装新版后即消失）
    val reposSlice by remember(app) {
        app.container.appStateStore.state
            .map { it.repos to it.snapshots }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = remember(app) {
            app.container.appStateStore.state.value.let { it.repos to it.snapshots }
        },
    )
    val linkedPackages = remember(reposSlice.first) {
        reposSlice.first.mapNotNull { it.linkedPackage }.toSet()
    }
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val linkedInstalledVersions by produceState<Map<String, String?>>(
        initialValue = emptyMap(),
        key1 = linkedPackages,
        key2 = resumeTick,
    ) {
        value = if (linkedPackages.isEmpty()) {
            emptyMap()
        } else {
            withContext(Dispatchers.IO) {
                linkedPackages.associateWith { pkg -> installedVersionName(context, pkg) }
            }
        }
    }
    val repoBadgeCount = remember(reposSlice, linkedInstalledVersions) {
        if (linkedInstalledVersions.isEmpty()) return@remember 0
        val (repos, snapshots) = reposSlice
        var count = 0
        for (repo in repos) {
            val pkg = repo.linkedPackage ?: continue
            val localVersion = linkedInstalledVersions[pkg] ?: continue
            val snapshot = snapshots[repo.id] ?: continue
            val latestTag = snapshot.currentReleaseTag ?: continue
            if (latestTag !in snapshot.activity.unreadReleaseTags) continue
            val comparableVersion = snapshot.currentComparableVersion ?: latestTag
            val installedName = VersionCompare.installedName(localVersion, repo)
            if (snapshot.compareWithInstalled(comparableVersion, installedName)?.let { it > 0 } == true) {
                count++
            }
        }
        count
    }

    val density = LocalDensity.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var measuredBarHeight by remember { mutableStateOf(BottomNavHeight) }

    fun onTabSelected(tab: HomeNavTab) {
        if (tab == selectedTab) {
            when (tab) {
                HomeNavTab.REPOS -> reposReselect++
                HomeNavTab.STORE -> storeReselect++
                HomeNavTab.INSPECT -> inspectReselect++
                HomeNavTab.SETTINGS -> settingsReselect++
            }
        } else {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            selectedTab = tab
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().testTag("home_shell_root")) {
        val useRail = AdaptiveLayout.shouldUseNavigationRail(maxWidth)

        DisposableEffect(isTopRoute, useRail) {
            Feedback.setExtraBottomClearance(if (isTopRoute && !useRail) 32.dp else 0.dp)
            onDispose {
                Feedback.setExtraBottomClearance(0.dp)
            }
        }

        val effectiveBottomPadding: Dp = if (useRail) 0.dp else measuredBarHeight
        val currentOnOpenAdd by rememberUpdatedState(onOpenAdd)
        val currentOnOpenDetail by rememberUpdatedState(onOpenDetail)
        val currentOnOpenStoreSettings by rememberUpdatedState(onOpenStoreSettings)
        val currentOnOpenInspectSettings by rememberUpdatedState(onOpenInspectSettings)
        val currentOnOpenGitHubAccelSettings by rememberUpdatedState(onOpenGitHubAccelSettings)
        val currentOnOpenDownloadSettings by rememberUpdatedState(onOpenDownloadSettings)
        val currentOnOpenDiagnosticsSettings by rememberUpdatedState(onOpenDiagnosticsSettings)
        val currentOnOpenTabOrderSettings by rememberUpdatedState(onOpenTabOrderSettings)
        val currentOnOpenLicenses by rememberUpdatedState(onOpenLicenses)
        val currentOnOpenAppDetail by rememberUpdatedState(onOpenAppDetail)
        val currentOnOpenSnapshotDiff by rememberUpdatedState(onOpenSnapshotDiff)
        val currentOnOpenTokenSettings by rememberUpdatedState(onOpenTokenSettings)
        val currentOnOpenImport by rememberUpdatedState(onOpenImport)

        val currentMotionEnabled by rememberUpdatedState(rememberMotionEnabled())

        // 使用 movableContentOf 跨越 600dp 断点与宽屏玻璃切换分支，保持当前 Tab 组合树与内部状态不被销毁重建；
        // 宽屏列宽上限（Operate 720dp / Read 640dp）下沉至 AnimatedContent 各页签内部，避免跨模式切页淡出瞬间宽度硬跳。
        val movableTabContent = remember {
            movableContentOf<Modifier, Dp, Boolean, Boolean> { mod, bottomPadding, topRoute, constrainWideContent ->
                // 必须在 captureGlassBackdrop 内部铺底实色 background，且不做整页 scaleIn 缩边：
                // 避免淡出/淡入交界帧把离屏玻璃层录成透明空洞，彻底消除底栏液态玻璃附近闪烁。
                Box(modifier = mod.background(MiuixTheme.colorScheme.background)) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            if (currentMotionEnabled) {
                                (fadeIn(
                                    tween(Motion.MICRO, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate),
                                ) togetherWith fadeOut(
                                    tween(Motion.PRESS, easing = Motion.Decelerate),
                                )).using(null)
                            } else {
                                (EnterTransition.None togetherWith ExitTransition.None).using(null)
                            }
                        },
                        label = "homeNavTab",
                        modifier = Modifier.fillMaxSize(),
                    ) { tab ->
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = (if (constrainWideContent) {
                                    Modifier.widthIn(max = tab.wideContentMaxWidth())
                                } else {
                                    Modifier
                                })
                                    .fillMaxSize()
                                    .testTag("home_content_container"),
                            ) {
                                stateHolder.SaveableStateProvider(key = tab) {
                                    when (tab) {
                                        HomeNavTab.REPOS -> ListScreen(
                                            onAdd = currentOnOpenAdd,
                                            onOpenDetail = currentOnOpenDetail,
                                            onOpenSettings = { selectedTab = HomeNavTab.SETTINGS },
                                            onOpenImport = currentOnOpenImport,
                                            onOpenTokenSettings = currentOnOpenTokenSettings,
                                            onOpenStoreUpdates = {
                                                storeJumpUpdatable++
                                                selectedTab = HomeNavTab.STORE
                                            },
                                            onOpenStoreSettings = currentOnOpenStoreSettings,
                                            embeddedInBottomNav = true,
                                            isTopRoute = topRoute,
                                            reselectSignal = reposReselect,
                                            extraBottomPadding = bottomPadding,
                                        )
                                        HomeNavTab.STORE -> StoreUpdatesScreen(
                                            onBack = null,
                                            onOpenStoreSettings = currentOnOpenStoreSettings,
                                            onOpenAppDetail = currentOnOpenAppDetail,
                                            isTopRoute = topRoute,
                                            reselectSignal = storeReselect,
                                            jumpToUpdatableSignal = storeJumpUpdatable,
                                            pendingOpenPackage = activeStoreOpenPkg,
                                            onPendingOpenPackageHandled = { activeStoreOpenPkg = null },
                                            extraBottomPadding = bottomPadding,
                                        )
                                        HomeNavTab.INSPECT -> InspectScreen(
                                            contentBottomPadding = bottomPadding,
                                            reselectSignal = inspectReselect,
                                            onOpenAppDetail = currentOnOpenAppDetail,
                                            onOpenSnapshotDiff = currentOnOpenSnapshotDiff,
                                        )
                                        HomeNavTab.SETTINGS -> SettingsScreen(
                                            onBack = null,
                                            reselectSignal = settingsReselect,
                                            onOpenStoreSettings = currentOnOpenStoreSettings,
                                            onOpenInspectSettings = currentOnOpenInspectSettings,
                                            onOpenGitHubAccelSettings = currentOnOpenGitHubAccelSettings,
                                            onOpenDownloadSettings = currentOnOpenDownloadSettings,
                                            onOpenDiagnosticsSettings = currentOnOpenDiagnosticsSettings,
                                            onOpenTabOrderSettings = currentOnOpenTabOrderSettings,
                                            onOpenLicenses = currentOnOpenLicenses,
                                            isTopRoute = topRoute,
                                            extraBottomPadding = bottomPadding,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (useRail) {
            val glassEnabled = LocalGlassEffectEnabled.current
            val railBackdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
            if (glassEnabled && railBackdrop != null) {
                val scheme = MiuixTheme.colorScheme
                val destinations = rememberNavDestinations(orderedNavTabs, storeEnabled, repoBadgeCount, storeBadgeCount)
                val selectedIndex = destinations.indexOfFirst { it.tab == selectedTab }.coerceAtLeast(0)
                val items = destinations.map { dest ->
                    val isSelected = selectedTab == dest.tab
                    GlassNavigationItem(
                        icon = ImageVector.vectorResource(if (isSelected) dest.selectedIconRes else dest.iconRes),
                        label = dest.label,
                        contentDescription = dest.label,
                        badge = if (dest.badgeCount > 0) {
                            {
                                NavBadge(
                                    count = dest.badgeCount,
                                    selected = isSelected,
                                    a11yDescription = dest.badgeA11y,
                                )
                            }
                        } else null,
                    )
                }
                val railState = rememberGlassNavigationRailState(initialExpanded = true)
                LaunchedEffect(railState.expanded) {
                    if (!railState.expanded) railState.expanded = true
                }
                val expandedWidth = AdaptiveLayout.glassRailExpandedWidth(
                    maxWidth = maxWidth,
                    maxHeight = maxHeight,
                    defaultExpandedWidth = GlassNavigationRailDefaults.ExpandedWidth,
                )
                val railFootprint = GlassNavigationRailDefaults.Margin + expandedWidth
                Box(modifier = Modifier.fillMaxSize()) {
                    // GlassNavigationRail 是内部自带 fillMaxSize() 的全屏覆盖层，绝不能用 onSizeChanged 测其宽度
                    // 给内容加 padding（否则会把内容挤压为 0dp 导致大屏/折叠屏内屏空白）。
                    // 按 Miuix 官方契约保持外层背景全宽供玻璃采样，并在布局阶段按 railState.progress 让出侧栏空间。
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .captureGlassBackdrop(railBackdrop)
                            .background(scheme.background),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .layout { measurable, constraints ->
                                    val inset = computeGlassRailContentInsetPx(
                                        railFootprintPx = railFootprint.toPx(),
                                        progress = railState.progress,
                                        maxWidthPx = constraints.maxWidth,
                                    )
                                    val placeable = measurable.measure(constraints.offset(horizontal = -inset))
                                    layout(constraints.maxWidth, placeable.height) {
                                        placeable.placeRelative(inset, 0)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            movableTabContent(
                                Modifier.fillMaxSize(),
                                effectiveBottomPadding,
                                isTopRoute,
                                true,
                            )
                        }
                    }
                    GlassNavigationRail(
                        items = items,
                        selectedIndex = selectedIndex,
                        onSelect = { idx ->
                            destinations.getOrNull(idx)?.let { onTabSelected(it.tab) }
                        },
                        backdrop = railBackdrop,
                        state = railState,
                        // 禁用折叠按钮：折叠态胶囊位于左上角会与页面 TopAppBar 标题重叠，且去掉顶部按钮行后
                        // 矮横屏（360–411dp）也能一屏完整展示全部 4 个主导航项。
                        showToggle = false,
                        expandedWidth = expandedWidth,
                        selectedColor = scheme.primaryVariant,
                        unselectedColor = scheme.onSurfaceContainer,
                        modifier = Modifier.fillMaxSize().testTag("home_nav_rail"),
                    )
                }
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    NativeNavigationRail(
                        orderedTabs = orderedNavTabs,
                        selected = selectedTab,
                        showStoreTab = storeEnabled,
                        repoBadgeCount = repoBadgeCount,
                        storeBadgeCount = storeBadgeCount,
                        onSelect = ::onTabSelected,
                        modifier = Modifier.testTag("home_nav_rail"),
                    )
                    Box(
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        movableTabContent(
                            Modifier.fillMaxSize(),
                            effectiveBottomPadding,
                            isTopRoute,
                            true,
                        )
                    }
                }
            }
        } else {
            val glassEnabled = LocalGlassEffectEnabled.current
            val navBackdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
            Box(modifier = Modifier.fillMaxSize()) {
                movableTabContent(
                    Modifier
                        .fillMaxSize()
                        .captureGlassBackdrop(navBackdrop),
                    effectiveBottomPadding,
                    isTopRoute,
                    false,
                )
                if (glassEnabled && navBackdrop != null) {
                    GlassBottomNavigationBar(
                        orderedTabs = orderedNavTabs,
                        selected = selectedTab,
                        showStoreTab = storeEnabled,
                        repoBadgeCount = repoBadgeCount,
                        storeBadgeCount = storeBadgeCount,
                        backdrop = navBackdrop,
                        onSelect = ::onTabSelected,
                        onContentHeightChanged = { px ->
                            val dp = with(density) { px.toDp() }
                            if (dp > 0.dp) measuredBarHeight = dp
                        },
                        modifier = Modifier.align(Alignment.BottomCenter).testTag("home_nav_bottom"),
                    )
                } else {
                    NativeBottomNavigationBar(
                        orderedTabs = orderedNavTabs,
                        selected = selectedTab,
                        showStoreTab = storeEnabled,
                        repoBadgeCount = repoBadgeCount,
                        storeBadgeCount = storeBadgeCount,
                        onSelect = ::onTabSelected,
                        onContentHeightChanged = { px ->
                            val dp = with(density) { px.toDp() }
                            if (dp > 0.dp) measuredBarHeight = dp
                        },
                        modifier = Modifier.align(Alignment.BottomCenter).testTag("home_nav_bottom"),
                    )
                }
            }
        }
    }
}

private data class NavDestination(
    val tab: HomeNavTab,
    val label: String,
    val iconRes: Int,
    val selectedIconRes: Int,
    val badgeCount: Int = 0,
    val badgeA11y: String = "",
)

@Composable
private fun rememberNavDestinations(
    orderedTabs: List<HomeNavTab>,
    showStoreTab: Boolean,
    repoBadgeCount: Int,
    storeBadgeCount: Int,
): List<NavDestination> {
    val reposLabel = stringResource(R.string.nav_tab_repos)
    val storeLabel = stringResource(R.string.nav_tab_store)
    val inspectLabel = stringResource(R.string.nav_inspect)
    val settingsLabel = stringResource(R.string.settings_title)
    val reposBadgeA11y = if (repoBadgeCount > 0) pluralStringResource(R.plurals.repos_home_updatable, repoBadgeCount, repoBadgeCount) else ""
    val storeBadgeA11y = if (storeBadgeCount > 0) pluralStringResource(R.plurals.store_home_updatable, storeBadgeCount, storeBadgeCount) else ""
    return remember(orderedTabs, showStoreTab, repoBadgeCount, storeBadgeCount, reposLabel, storeLabel, inspectLabel, settingsLabel, reposBadgeA11y, storeBadgeA11y) {
        buildList {
            for (tab in orderedTabs) {
                when (tab) {
                    HomeNavTab.REPOS -> add(NavDestination(HomeNavTab.REPOS, reposLabel, R.drawable.ic_book_open, R.drawable.ic_book_open_fill, repoBadgeCount, reposBadgeA11y))
                    HomeNavTab.STORE -> if (showStoreTab) {
                        add(NavDestination(HomeNavTab.STORE, storeLabel, R.drawable.ic_store, R.drawable.ic_store_fill, storeBadgeCount, storeBadgeA11y))
                    }
                    HomeNavTab.INSPECT -> add(NavDestination(HomeNavTab.INSPECT, inspectLabel, R.drawable.ic_inspect, R.drawable.ic_inspect_fill))
                    HomeNavTab.SETTINGS -> add(NavDestination(HomeNavTab.SETTINGS, settingsLabel, R.drawable.ic_settings, R.drawable.ic_settings_fill))
                }
            }
        }
    }
}

/**
 * 导航栏精致数字角标（全场景通用 · 方案 B：未选实心提醒 → 选中柔和退让）：
 * - 紧凑 15dp 胶囊 + 轻微内收偏移，确保在液态玻璃选中胶囊与实底底栏/侧栏中均严丝合缝不溢出；
 * - 未选中态：实心主色（primary / onPrimary）无描边，轻盈醒目；
 * - 选中态：退让为柔和浅钴蓝（primaryContainer / onPrimaryContainer）+ 0.5dp 极细主色描边，
 *   与实心蓝图标拉开清晰明度反差，避免厚重外环。
 */
@Composable
private fun NavBadge(
    count: Int,
    selected: Boolean,
    a11yDescription: String,
) {
    if (count <= 0) return
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val colorSpec = if (motion) tween<Color>(Motion.MICRO, easing = Motion.Decelerate) else snap()
    val bg by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else scheme.primary,
        animationSpec = colorSpec,
        label = "navBadgeBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onPrimary,
        animationSpec = colorSpec,
        label = "navBadgeFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) scheme.primary.copy(alpha = 0.28f) else Color.Transparent,
        animationSpec = colorSpec,
        label = "navBadgeBorder",
    )
    val label = if (count > 99) "99+" else count.toString()
    Box(
        modifier = Modifier
            .offset(x = 0.5.dp, y = (-1).dp)
            .semantics(mergeDescendants = true) {
                if (a11yDescription.isNotEmpty()) contentDescription = a11yDescription
            }
            .heightIn(min = 15.dp)
            .widthIn(min = 15.dp)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .border(CandyStroke.Hairline, borderColor, CircleShape)
            .padding(horizontal = if (label.length > 1) 4.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                lineHeightStyle = OpticalCenterLineHeightStyle,
            ),
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun GlassBottomNavigationBar(
    orderedTabs: List<HomeNavTab>,
    selected: HomeNavTab,
    showStoreTab: Boolean,
    repoBadgeCount: Int,
    storeBadgeCount: Int,
    backdrop: Backdrop,
    onSelect: (HomeNavTab) -> Unit,
    onContentHeightChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val destinations = rememberNavDestinations(orderedTabs, showStoreTab, repoBadgeCount, storeBadgeCount)
    val selectedIndex = destinations.indexOfFirst { it.tab == selected }.coerceAtLeast(0)
    val items = destinations.map { dest ->
        val isSelected = selected == dest.tab
        GlassNavigationItem(
            icon = ImageVector.vectorResource(if (isSelected) dest.selectedIconRes else dest.iconRes),
            label = dest.label,
            contentDescription = dest.label,
            badge = if (dest.badgeCount > 0) {
                {
                    NavBadge(
                        count = dest.badgeCount,
                        selected = isSelected,
                        a11yDescription = dest.badgeA11y,
                    )
                }
            } else null,
        )
    }
    // 使用 Miuix 0.9.5-rc07 原生按屏幕圆角自适应底距（defaultWindowInsetsPadding = true）；
    // 上报高度时扣除 navigationBars.Bottom，避免各 Tab 页 Scaffold 底部安全区与 extraBottomPadding 双重叠加。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .reportBottomBarContentHeight(onContentHeightChanged)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassNavigationBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = { idx ->
                destinations.getOrNull(idx)?.let { onSelect(it.tab) }
            },
            backdrop = backdrop,
            defaultWindowInsetsPadding = true,
            visible = true,
            selectedColor = scheme.primaryVariant,
            unselectedColor = scheme.onSurfaceContainer,
        )
    }
}

@Composable
private fun NativeBottomNavigationBar(
    orderedTabs: List<HomeNavTab>,
    selected: HomeNavTab,
    showStoreTab: Boolean,
    repoBadgeCount: Int,
    storeBadgeCount: Int,
    onSelect: (HomeNavTab) -> Unit,
    onContentHeightChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val destinations = rememberNavDestinations(orderedTabs, showStoreTab, repoBadgeCount, storeBadgeCount)
    val itemColors = NavigationBarDefaults.navigationBarItemColors(
        unselectedContentColor = scheme.onSurfaceContainer,
        selectedContentColor = scheme.primaryVariant,
    )
    // 使用 Miuix 0.9.5-rc07 原生按屏幕圆角留白、防标签贴底与三键栏紧凑适配（defaultWindowInsetsPadding = true）；
    // 上报高度时扣除 navigationBars.Bottom，与各 Tab 页 Scaffold 底部安全区严格对齐不双算。
    NavigationBar(
        modifier = modifier.reportBottomBarContentHeight(onContentHeightChanged),
        color = scheme.surfaceContainer,
        showDivider = true,
        defaultWindowInsetsPadding = true,
    ) {
        destinations.forEach { dest ->
            val isSelected = selected == dest.tab
            NavigationBarItem(
                selected = isSelected,
                onClick = { onSelect(dest.tab) },
                icon = ImageVector.vectorResource(if (isSelected) dest.selectedIconRes else dest.iconRes),
                label = dest.label,
                colors = itemColors,
                badge = if (dest.badgeCount > 0) {
                    {
                        NavBadge(
                            count = dest.badgeCount,
                            selected = isSelected,
                            a11yDescription = dest.badgeA11y,
                        )
                    }
                } else null,
            )
        }
    }
}

/**
 * 测量底栏含原生安全区后的总高度，并实时扣除 `navigationBars.Bottom` 后上报，
 * 既避免首帧延迟，也在手势导航与三键栏动态切换时保持与各 Tab 页 Scaffold 底距严格对齐。
 */
@Composable
private fun Modifier.reportBottomBarContentHeight(
    onContentHeightChanged: (Int) -> Unit,
): Modifier {
    val density = LocalDensity.current
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
    val latestNavBarBottomPx by rememberUpdatedState(navBarBottomPx)
    val latestOnContentHeightChanged by rememberUpdatedState(onContentHeightChanged)
    var totalBarHeightPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(navBarBottomPx) {
        if (totalBarHeightPx > 0) {
            latestOnContentHeightChanged((totalBarHeightPx - navBarBottomPx).coerceAtLeast(0))
        }
    }
    return this.onSizeChanged {
        totalBarHeightPx = it.height
        latestOnContentHeightChanged((it.height - latestNavBarBottomPx).coerceAtLeast(0))
    }
}

@Composable
private fun NativeNavigationRail(
    orderedTabs: List<HomeNavTab>,
    selected: HomeNavTab,
    showStoreTab: Boolean,
    repoBadgeCount: Int,
    storeBadgeCount: Int,
    onSelect: (HomeNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val destinations = rememberNavDestinations(orderedTabs, showStoreTab, repoBadgeCount, storeBadgeCount)
    val selectedColors = remember(scheme) {
        scheme.copy(
            surfaceContainerHigh = Color.Transparent,
            onSurfaceContainer = scheme.primaryVariant,
        )
    }
    val unselectedColors = remember(scheme) {
        scheme.copy(
            surfaceContainerHigh = Color.Transparent,
            onSurfaceContainer = scheme.onSurfaceContainerVariant,
        )
    }
    val textStyles = MiuixTheme.textStyles
    NavigationRail(
        modifier = modifier,
        color = scheme.surfaceContainer,
        showDivider = true,
    ) {
        destinations.forEach { dest ->
            val isSelected = selected == dest.tab
            MiuixTheme(
                colors = if (isSelected) selectedColors else unselectedColors,
                textStyles = textStyles,
            ) {
                CompositionLocalProvider(LocalIndication provides NoRailIndication) {
                    NavigationRailItem(
                        selected = isSelected,
                        onClick = { onSelect(dest.tab) },
                        icon = ImageVector.vectorResource(if (isSelected) dest.selectedIconRes else dest.iconRes),
                        label = dest.label,
                        badge = if (dest.badgeCount > 0) {
                            {
                                NavBadge(
                                    count = dest.badgeCount,
                                    selected = isSelected,
                                    a11yDescription = dest.badgeA11y,
                                )
                            }
                        } else null,
                    )
                }
            }
        }
    }
}

/** 零绘制 Indication：消除 NavigationRailItem 默认矩形按压色块，与底栏按压体验一致 */
private object NoRailIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun hashCode(): Int = 0
    override fun equals(other: Any?): Boolean = other === this
}

internal fun computeGlassRailContentInsetPx(
    railFootprintPx: Float,
    progress: Float,
    maxWidthPx: Int,
): Int = AdaptiveLayout.computeGlassRailContentInsetPx(railFootprintPx, progress, maxWidthPx)

