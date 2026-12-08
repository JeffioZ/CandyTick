package io.candy.tick.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalDarkTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class HomeNavTab { REPOS, STORE, DISCOVER, SETTINGS }

private val BottomNavHeight = 64.dp
private val BottomNavPillWidth = 56.dp
private val BottomNavPillHeight = 28.dp

/**
 * 首页四栏工作台壳层（订阅 / 商店 / 发现 / 设置；商店总开关关闭时自动收敛为三栏）：
 * - 使用 [rememberSaveableStateHolder] 按需挂载选中页签，避免未访问页签偷跑商店检查或 GitHub 发现配额；
 * - 统一采用 L1 实底 + 顶部 `0.5dp` 分割线，严格遵循 DESIGN.md §1.2 实底阶梯；
 * - 再次点击当前已选页签平滑滚回该页顶部；在非「订阅」页按系统返回键时先切回「订阅」再退出 App。
 */
@Composable
internal fun HomeShellScreen(
    isTopRoute: Boolean,
    onOpenDetail: (Long) -> Unit,
    onOpenStoreSettings: () -> Unit,
    onOpenLicenses: () -> Unit,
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
    var settingsImportNonce by rememberSaveable { mutableIntStateOf(0) }
    var settingsTokenNonce by rememberSaveable { mutableIntStateOf(0) }
    val stateHolder = rememberSaveableStateHolder()

    BackHandler(enabled = selectedTab != HomeNavTab.REPOS) {
        selectedTab = HomeNavTab.REPOS
    }

    DisposableEffect(isTopRoute) {
        // FeedbackHost 基础偏移已含 64dp，叠加 20dp 即可精准悬停在 64dp 底栏上方 20dp 处
        Feedback.setExtraBottomClearance(if (isTopRoute) 20.dp else 0.dp)
        onDispose {
            Feedback.setExtraBottomClearance(0.dp)
        }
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
    androidx.compose.runtime.LaunchedEffect(storeEnabled) {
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
    val density = androidx.compose.ui.platform.LocalDensity.current
    var measuredBarHeight by remember { mutableStateOf(BottomNavHeight) }
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val effectiveBottomPadding = if (imeVisible) 0.dp else measuredBarHeight
    Box(modifier = Modifier.fillMaxSize()) {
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
            modifier = Modifier.fillMaxSize(),
        ) { tab ->
            stateHolder.SaveableStateProvider(key = tab) {
                when (tab) {
                    HomeNavTab.REPOS -> ListScreen(
                        onAdd = { selectedTab = HomeNavTab.DISCOVER },
                        onOpenDetail = onOpenDetail,
                        onOpenSettings = { selectedTab = HomeNavTab.SETTINGS },
                        onOpenImport = {
                            settingsImportNonce++
                            selectedTab = HomeNavTab.SETTINGS
                        },
                        onOpenTokenSettings = {
                            settingsTokenNonce++
                            selectedTab = HomeNavTab.SETTINGS
                        },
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
                        importTriggerNonce = settingsImportNonce,
                        tokenTriggerNonce = settingsTokenNonce,
                        reselectSignal = settingsReselect,
                        onOpenStoreSettings = onOpenStoreSettings,
                        onOpenLicenses = onOpenLicenses,
                        extraBottomPadding = effectiveBottomPadding,
                    )
                }
            }
        }

        if (!imeVisible) {
            CandyBottomNavigationBar(
                selected = selectedTab,
                showStoreTab = storeEnabled,
                storeBadgeCount = storeBadgeCount,
                onSelect = { tab ->
                    if (tab == selectedTab) {
                        when (tab) {
                            HomeNavTab.REPOS -> reposReselect++
                            HomeNavTab.STORE -> storeReselect++
                            HomeNavTab.DISCOVER -> discoverReselect++
                            HomeNavTab.SETTINGS -> settingsReselect++
                        }
                    } else {
                        selectedTab = tab
                    }
                },
                onContentHeightChanged = { px ->
                    val dp = with(density) { px.toDp() }
                    if (dp > 0.dp) measuredBarHeight = dp
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun CandyBottomNavigationBar(
    selected: HomeNavTab,
    showStoreTab: Boolean,
    storeBadgeCount: Int,
    onSelect: (HomeNavTab) -> Unit,
    onContentHeightChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainer)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CandyStroke.Hairline)
                .background(scheme.dividerLine),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = BottomNavHeight)
                .onSizeChanged { onContentHeightChanged(it.height) }
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomNavTabItem(
                label = stringResource(R.string.nav_tab_repos),
                iconRes = R.drawable.ic_book_open,
                selected = selected == HomeNavTab.REPOS,
                badgeCount = 0,
                onClick = { onSelect(HomeNavTab.REPOS) },
                modifier = Modifier.weight(1f),
            )
            if (showStoreTab) {
                BottomNavTabItem(
                    label = stringResource(R.string.nav_tab_store),
                    iconRes = R.drawable.ic_package,
                    selected = selected == HomeNavTab.STORE,
                    badgeCount = storeBadgeCount,
                    onClick = { onSelect(HomeNavTab.STORE) },
                    modifier = Modifier.weight(1f),
                )
            }
            BottomNavTabItem(
                label = stringResource(R.string.nav_tab_discover),
                iconRes = R.drawable.ic_globe,
                selected = selected == HomeNavTab.DISCOVER,
                badgeCount = 0,
                onClick = { onSelect(HomeNavTab.DISCOVER) },
                modifier = Modifier.weight(1f),
            )
            BottomNavTabItem(
                label = stringResource(R.string.settings_title),
                iconRes = R.drawable.ic_settings,
                selected = selected == HomeNavTab.SETTINGS,
                badgeCount = 0,
                onClick = { onSelect(HomeNavTab.SETTINGS) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BottomNavTabItem(
    label: String,
    iconRes: Int,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val motion = rememberMotionEnabled()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val iconTint by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceContainerVariant,
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "bottomNavIconTint",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) scheme.primaryVariant else scheme.onSurfaceContainerVariant,
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "bottomNavLabelColor",
    )
    // 选中胶囊独立层：中心横向微扩 (0.72→1.0) + alpha 淡入，无回弹且不挤压内部图标
    val pillAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
        label = "bottomNavPillAlpha",
    )
    val pillScaleX by animateFloatAsState(
        targetValue = if (selected) 1f else 0.72f,
        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
        label = "bottomNavPillScaleX",
    )
    // 常规触摸按压仅作用于图标（微缩放 + 轻度压暗），避免「灰底按压胶囊 → 瞬间消失 → 蓝胶囊从 0 淡入」的断层闪烁；
    // 键盘聚焦与低动效模式（snap 瞬切无淡入空档）保留胶囊区轻底色反馈
    val iconScale by animateFloatAsState(
        targetValue = if (pressed && motion) (if (selected) 0.95f else 0.92f) else 1f,
        animationSpec = if (motion) tween(Motion.PRESS) else snap(),
        label = "bottomNavIconScale",
    )
    val iconAlpha by animateFloatAsState(
        targetValue = if (pressed && motion) (if (selected) 0.78f else 0.72f) else 1f,
        animationSpec = if (motion) tween(Motion.PRESS) else snap(),
        label = "bottomNavIconAlpha",
    )
    val capsuleFeedbackAlpha = if (focused || (pressed && !motion)) {
        if (selected) {
            if (dark) 0.10f else 0.06f
        } else {
            if (dark) 0.09f else 0.06f
        }
    } else {
        0f
    }
    Column(
        modifier = modifier
            .heightIn(min = 52.dp)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(width = BottomNavPillWidth, height = BottomNavPillHeight),
        ) {
            if (capsuleFeedbackAlpha > 0f && !selected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(scheme.onSurfaceContainer.copy(alpha = capsuleFeedbackAlpha)),
                )
            }
            if (pillAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = pillScaleX
                            alpha = pillAlpha
                        }
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                )
            }
            if (capsuleFeedbackAlpha > 0f && selected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(scheme.onPrimaryContainer.copy(alpha = capsuleFeedbackAlpha)),
                )
            }
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                        alpha = iconAlpha
                    },
            )
            if (badgeCount > 0) {
                val badgeA11y = pluralStringResource(R.plurals.store_home_updatable, badgeCount, badgeCount)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-3).dp)
                        .clip(CircleShape)
                        .background(scheme.primary)
                        .semantics(mergeDescendants = true) { contentDescription = badgeA11y }
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = scheme.onPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
