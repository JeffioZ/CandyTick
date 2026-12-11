package io.candy.tick.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.RepoInfo
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.ui.add.AddScreen
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.list.ListScreen
import io.candy.tick.ui.settings.SettingsScreen
import io.candy.tick.ui.store.StoreUpdatesScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class HomeNavTab { REPOS, STORE, DISCOVER, SETTINGS }

private val BottomNavHeight = NavigationBarDefaults.ItemHeight
private val RailBreakpoint = 600.dp

/**
 * 首页四栏工作台壳层（订阅 / 商店 / 发现 / 设置；商店总开关关闭时自动收敛为三栏）：
 * - 手机紧凑宽度（<600dp）使用 Miuix 原生 [NavigationBar]，平板/折叠屏宽屏（≥600dp）自动切换原生 [NavigationRail]；
 * - 两者统一采用「无底块形状、主色高亮、钴蓝原生 Badge、无矩形按压色块」风格；
 * - 使用 [rememberSaveableStateHolder] 按需挂载选中页签，再次点击当前已选页签平滑滚回该页顶部。
 */
@Composable
internal fun HomeShellScreen(
    isTopRoute: Boolean,
    onOpenDetail: (Long) -> Unit,
    onOpenStoreSettings: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenTokenSettings: () -> Unit = {},
    onOpenImport: () -> Unit = {},
    onOpenRepoFromDiscover: (RepoInfo, Boolean) -> Unit,
    onOpenDirectPreview: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as CandyTickApp
    var selectedTab by rememberSaveable { mutableStateOf(HomeNavTab.REPOS) }
    var reposReselect by rememberSaveable { mutableIntStateOf(0) }
    var storeReselect by rememberSaveable { mutableIntStateOf(0) }
    var discoverReselect by rememberSaveable { mutableIntStateOf(0) }
    var settingsReselect by rememberSaveable { mutableIntStateOf(0) }
    val stateHolder = rememberSaveableStateHolder()

    BackHandler(enabled = selectedTab != HomeNavTab.REPOS) {
        selectedTab = HomeNavTab.REPOS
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
    LaunchedEffect(storeEnabled) {
        if (!storeEnabled && selectedTab == HomeNavTab.STORE) {
            selectedTab = HomeNavTab.REPOS
        }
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

    val motion = rememberMotionEnabled()
    val density = LocalDensity.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var measuredBarHeight by remember { mutableStateOf(BottomNavHeight) }
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    fun onTabSelected(tab: HomeNavTab) {
        if (tab == selectedTab) {
            when (tab) {
                HomeNavTab.REPOS -> reposReselect++
                HomeNavTab.STORE -> storeReselect++
                HomeNavTab.DISCOVER -> discoverReselect++
                HomeNavTab.SETTINGS -> settingsReselect++
            }
        } else {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            selectedTab = tab
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= RailBreakpoint

        DisposableEffect(isTopRoute, useRail) {
            Feedback.setExtraBottomClearance(if (isTopRoute && !useRail) 20.dp else 0.dp)
            onDispose {
                Feedback.setExtraBottomClearance(0.dp)
            }
        }

        val overlayActive = io.candy.tick.ui.common.CandySheetTracker.activeCount > 0
        var showBottomBar by remember { mutableStateOf(!imeVisible) }
        LaunchedEffect(imeVisible, overlayActive) {
            if (!overlayActive) {
                showBottomBar = !imeVisible
            }
        }
        val effectiveBottomPadding: Dp = if (useRail || !showBottomBar) 0.dp else measuredBarHeight

        @Composable
        fun TabContent(modifier: Modifier = Modifier) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    if (motion) {
                        (fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                            fadeOut(tween(Motion.PRESS))).using(null)
                    } else {
                        (EnterTransition.None togetherWith ExitTransition.None).using(null)
                    }
                },
                label = "homeNavTab",
                modifier = modifier,
            ) { tab ->
                stateHolder.SaveableStateProvider(key = tab) {
                    when (tab) {
                        HomeNavTab.REPOS -> ListScreen(
                            onAdd = { selectedTab = HomeNavTab.DISCOVER },
                            onOpenDetail = onOpenDetail,
                            onOpenSettings = { selectedTab = HomeNavTab.SETTINGS },
                            onOpenImport = onOpenImport,
                            onOpenTokenSettings = onOpenTokenSettings,
                            onOpenStoreUpdates = { selectedTab = HomeNavTab.STORE },
                            embeddedInBottomNav = true,
                            reselectSignal = reposReselect,
                            extraBottomPadding = effectiveBottomPadding,
                        )
                        HomeNavTab.STORE -> StoreUpdatesScreen(
                            onBack = null,
                            onOpenStoreSettings = onOpenStoreSettings,
                            reselectSignal = storeReselect,
                            extraBottomPadding = effectiveBottomPadding,
                        )
                        HomeNavTab.DISCOVER -> AddScreen(
                            onClose = null,
                            onOpenSettings = null,
                            reselectSignal = discoverReselect,
                            onOpenRepo = onOpenRepoFromDiscover,
                            onOpenDirectPreview = onOpenDirectPreview,
                            extraBottomPadding = effectiveBottomPadding,
                        )
                        HomeNavTab.SETTINGS -> SettingsScreen(
                            onBack = null,
                            reselectSignal = settingsReselect,
                            onOpenStoreSettings = onOpenStoreSettings,
                            onOpenLicenses = onOpenLicenses,
                            extraBottomPadding = effectiveBottomPadding,
                        )
                    }
                }
            }
        }

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NativeNavigationRail(
                    selected = selectedTab,
                    showStoreTab = storeEnabled,
                    storeBadgeCount = storeBadgeCount,
                    onSelect = ::onTabSelected,
                )
                TabContent(modifier = Modifier.weight(1f).fillMaxSize())
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                TabContent(modifier = Modifier.fillMaxSize())
                AnimatedVisibility(
                    visible = showBottomBar,
                    enter = if (motion) {
                        slideInVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) { it } +
                            fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate))
                    } else {
                        EnterTransition.None
                    },
                    exit = if (motion) {
                        slideOutVertically(tween(Motion.MICRO)) { it } +
                            fadeOut(tween(Motion.PRESS))
                    } else {
                        ExitTransition.None
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    NativeBottomNavigationBar(
                        selected = selectedTab,
                        showStoreTab = storeEnabled,
                        storeBadgeCount = storeBadgeCount,
                        onSelect = ::onTabSelected,
                        onContentHeightChanged = { px ->
                            val dp = with(density) { px.toDp() }
                            if (dp > 0.dp) measuredBarHeight = dp
                        },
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
    val badgeCount: Int = 0,
)

@Composable
private fun rememberNavDestinations(
    showStoreTab: Boolean,
    storeBadgeCount: Int,
): List<NavDestination> {
    val reposLabel = stringResource(R.string.nav_tab_repos)
    val storeLabel = stringResource(R.string.nav_tab_store)
    val discoverLabel = stringResource(R.string.nav_tab_discover)
    val settingsLabel = stringResource(R.string.settings_title)
    return buildList {
        add(NavDestination(HomeNavTab.REPOS, reposLabel, R.drawable.ic_book_open))
        if (showStoreTab) {
            add(NavDestination(HomeNavTab.STORE, storeLabel, R.drawable.ic_package, storeBadgeCount))
        }
        add(NavDestination(HomeNavTab.DISCOVER, discoverLabel, R.drawable.ic_globe))
        add(NavDestination(HomeNavTab.SETTINGS, settingsLabel, R.drawable.ic_settings))
    }
}

@Composable
private fun NavBadge(count: Int) {
    if (count <= 0) return
    val scheme = MiuixTheme.colorScheme
    val badgeA11y = pluralStringResource(R.plurals.store_home_updatable, count, count)
    Badge(
        containerColor = scheme.primary,
        contentColor = scheme.onPrimary,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = badgeA11y },
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun NativeBottomNavigationBar(
    selected: HomeNavTab,
    showStoreTab: Boolean,
    storeBadgeCount: Int,
    onSelect: (HomeNavTab) -> Unit,
    onContentHeightChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val destinations = rememberNavDestinations(showStoreTab, storeBadgeCount)
    val itemColors = NavigationBarDefaults.navigationBarItemColors(
        unselectedContentColor = scheme.onSurfaceContainer,
        selectedContentColor = scheme.primaryVariant,
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainer)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
    ) {
        NavigationBar(
            modifier = Modifier.onSizeChanged { onContentHeightChanged(it.height) },
            color = scheme.surfaceContainer,
            showDivider = true,
            defaultWindowInsetsPadding = false,
        ) {
            destinations.forEach { dest ->
                NavigationBarItem(
                    selected = selected == dest.tab,
                    onClick = { onSelect(dest.tab) },
                    icon = ImageVector.vectorResource(dest.iconRes),
                    label = dest.label,
                    colors = itemColors,
                    badge = if (dest.badgeCount > 0) {
                        { NavBadge(dest.badgeCount) }
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun NativeNavigationRail(
    selected: HomeNavTab,
    showStoreTab: Boolean,
    storeBadgeCount: Int,
    onSelect: (HomeNavTab) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val destinations = rememberNavDestinations(showStoreTab, storeBadgeCount)
    val selectedColors = remember(scheme) {
        scheme.copy(
            surfaceContainerHigh = Color.Transparent,
            onSurfaceContainer = scheme.primaryVariant,
        )
    }
    val unselectedColors = remember(scheme) {
        scheme.copy(
            surfaceContainerHigh = Color.Transparent,
            onSurfaceContainer = scheme.onSurfaceContainer.copy(alpha = 0.4f),
        )
    }
    val textStyles = MiuixTheme.textStyles
    NavigationRail(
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
                        icon = ImageVector.vectorResource(dest.iconRes),
                        label = dest.label,
                        badge = if (dest.badgeCount > 0) {
                            { NavBadge(dest.badgeCount) }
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
