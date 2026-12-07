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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import io.candy.tick.ui.store.StoreUpdatesScreen
import io.candy.tick.ui.theme.CandyStroke
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class HomeNavTab { REPOS, STORE, DISCOVER }

private val BottomNavHeight = 64.dp

/**
 * 首页三栏工作台壳层（订阅 / 商店 / 发现）：
 * - 使用 [rememberSaveableStateHolder] 按需挂载选中页签，避免未访问页签偷跑商店检查或 GitHub 发现配额；
 * - 统一采用 L1 实底 + 顶部 `0.5dp` 分割线，严格遵循 DESIGN.md §1.2 实底阶梯；
 * - 在商店/发现页按系统返回键时先切回「订阅」再退出 App，并自动为 [FeedbackHost] 叠加底栏避让。
 */
@Composable
internal fun HomeShellScreen(
    isTopRoute: Boolean,
    onOpenDetail: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenStoreSettings: () -> Unit,
    onOpenRepoFromDiscover: (RepoInfo, Boolean) -> Unit,
    onOpenDirectPreview: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as CandyTickApp
    var selectedTab by rememberSaveable { mutableStateOf(HomeNavTab.REPOS) }
    val stateHolder = rememberSaveableStateHolder()

    BackHandler(enabled = selectedTab != HomeNavTab.REPOS) {
        selectedTab = HomeNavTab.REPOS
    }

    DisposableEffect(isTopRoute) {
        // FeedbackHost 基础偏移已含 64dp，叠加 18dp 即可精准悬停在 64dp 底栏上方 18dp 处
        Feedback.setExtraBottomClearance(if (isTopRoute) 18.dp else 0.dp)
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
                        fadeOut(tween(Motion.PRESS))).using(SizeTransform(clip = false))
                } else {
                    EnterTransition.None togetherWith ExitTransition.None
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
                        onOpenSettings = onOpenSettings,
                        onOpenImport = onOpenImport,
                        onOpenStoreUpdates = { selectedTab = HomeNavTab.STORE },
                        embeddedInBottomNav = true,
                        extraBottomPadding = effectiveBottomPadding,
                    )
                    HomeNavTab.STORE -> StoreUpdatesScreen(
                        onBack = null,
                        onOpenStoreSettings = onOpenStoreSettings,
                        extraBottomPadding = effectiveBottomPadding,
                    )
                    HomeNavTab.DISCOVER -> AddScreen(
                        onClose = null,
                        onOpenSettings = onOpenSettings,
                        onOpenRepo = onOpenRepoFromDiscover,
                        onOpenDirectPreview = onOpenDirectPreview,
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
                onSelect = { selectedTab = it },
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
    val haptic = LocalHapticFeedback.current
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
                onClick = {
                    if (selected != HomeNavTab.REPOS) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(HomeNavTab.REPOS)
                    }
                },
                modifier = Modifier.weight(1f),
            )
            if (showStoreTab) {
                BottomNavTabItem(
                    label = stringResource(R.string.nav_tab_store),
                    iconRes = R.drawable.ic_package,
                    selected = selected == HomeNavTab.STORE,
                    badgeCount = storeBadgeCount,
                    onClick = {
                        if (selected != HomeNavTab.STORE) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(HomeNavTab.STORE)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            BottomNavTabItem(
                label = stringResource(R.string.nav_tab_discover),
                iconRes = R.drawable.ic_globe,
                selected = selected == HomeNavTab.DISCOVER,
                badgeCount = 0,
                onClick = {
                    if (selected != HomeNavTab.DISCOVER) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(HomeNavTab.DISCOVER)
                    }
                },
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
    val motion = rememberMotionEnabled()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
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
    // 纯 alpha 驱动选中胶囊，避免 Color.Transparent(#00000000) 插值中途发灰闪烁；
    // 按压仅做 0.92f 微缩放，不叠灰色按压底色，彻底消除松手时「灰→蓝」闪烁
    val pillAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
        label = "bottomNavPillAlpha",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && motion) 0.92f else 1f,
        animationSpec = if (motion) tween(Motion.PRESS) else snap(),
        label = "bottomNavPressScale",
    )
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
            modifier = Modifier.graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        ) {
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 28.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer.copy(alpha = pillAlpha)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(iconRes),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (badgeCount > 0) {
                val badgeA11y = pluralStringResource(R.plurals.store_home_updatable, badgeCount, badgeCount)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 2.dp)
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
