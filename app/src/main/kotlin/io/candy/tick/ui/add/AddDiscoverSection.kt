package io.candy.tick.ui.add

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.DiscoverCategory
import io.candy.tick.data.RepoInfo
import io.candy.tick.ui.common.CompactTextAction
import io.candy.tick.ui.common.InlineErrorRow
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.TextActionInset
import io.candy.tick.ui.common.skeletonStaticAlpha
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.rememberPagerTabJumpController
import io.candy.tick.ui.common.rememberSkeletonPulseState
import io.candy.tick.ui.common.skeletonBaseColor
import io.candy.tick.ui.common.sourceErrorText
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.detail.firstPagePlaceholderReady
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.MonoTokenStyle
import kotlinx.coroutines.launch
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.SegmentedTabTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun AddDiscoverSection(
    discover: AddViewModel.DiscoverState,
    discoverPackages: Map<Long, String>,
    subscribedIds: Set<Long>,
    pagerState: androidx.compose.foundation.pager.PagerState,
    tabJump: io.candy.tick.ui.common.PagerTabJumpController,
    onActiveListStateChange: (LazyListState) -> Unit,
    onReleaseListState: (LazyListState) -> Unit,
    iconRevision: Int,
    extraTopPadding: Dp = 0.dp,
    extraBottomPadding: Dp = 0.dp,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onShuffle: (DiscoverCategory) -> Unit,
    onRetry: (DiscoverCategory, Boolean) -> Unit,
    onOpenTokenSettings: () -> Unit = {},
    onPick: (RepoInfo) -> Unit,
) {
    val motion = rememberMotionEnabled()
    val categories = DiscoverCategory.entries
    val listStates = List(categories.size) { androidx.compose.foundation.lazy.rememberLazyListState() }

    // 停稳在某页时才按需加载，不偷跑未访问分类的网络配额
    LaunchedEffect(pagerState.settledPage) {
        onSelectCategory(categories[pagerState.settledPage])
    }
    val activeListState = listStates[pagerState.currentPage]
    io.candy.tick.ui.common.DismissKeyboardOnDrag(activeListState.interactionSource)
    DisposableEffect(activeListState) {
        onActiveListStateChange(activeListState)
        onDispose { onReleaseListState(activeListState) }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize(),
    ) { pageIndex ->
        val category = categories[pageIndex]
        val pageState = discover.page(category)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(tabJump.pageModifier(pageIndex)),
        ) {
            DiscoverCategoryPage(
                category = category,
                pageState = pageState,
                discoverPackages = discoverPackages,
                subscribedIds = subscribedIds,
                listState = listStates[pageIndex],
                iconRevision = iconRevision,
                extraTopPadding = extraTopPadding,
                extraBottomPadding = extraBottomPadding,
                motion = motion,
                isInitialPage = pageIndex == 0,
                onShuffle = { onShuffle(category) },
                onRetry = { force -> onRetry(category, force) },
                onOpenTokenSettings = onOpenTokenSettings,
                onPick = onPick,
            )
        }
    }
}

@Composable
private fun DiscoverCategoryPage(
    category: DiscoverCategory,
    pageState: AddViewModel.DiscoverPageState,
    discoverPackages: Map<Long, String>,
    subscribedIds: Set<Long>,
    listState: LazyListState,
    iconRevision: Int,
    extraTopPadding: Dp = 0.dp,
    extraBottomPadding: Dp = 0.dp,
    motion: Boolean,
    isInitialPage: Boolean,
    onShuffle: () -> Unit,
    onRetry: (Boolean) -> Unit,
    onOpenTokenSettings: () -> Unit,
    onPick: (RepoInfo) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val shuffleRotation = remember(category) { Animatable(0f) }
    var shuffleJob by remember(category) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var shuffleGeneration by remember(category) { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(motion, category) {
        if (!motion) {
            shuffleJob?.cancel()
            shuffleJob = null
            shuffleRotation.snapTo(0f)
        }
    }

    val awaitingInitialLoad = pageState.trending.isEmpty() && pageState.error == null &&
        (pageState.loading || !pageState.loaded)
    val initialGracePending = isInitialPage && !pageState.loaded && awaitingInitialLoad
    val initialSkeletonReady = firstPagePlaceholderReady(initialGracePending)
    val contentPhase = when {
        awaitingInitialLoad && isInitialPage && !pageState.loaded && !initialSkeletonReady -> "grace"
        pageState.error != null && pageState.trending.isEmpty() -> "error"
        !awaitingInitialLoad && pageState.trending.isEmpty() -> "empty"
        else -> "content"
    }
    val phaseDuration = if (motion) Motion.PHASE else 0
    val microDuration = if (motion) Motion.MICRO else 0
    val fadeOutDuration = if (motion) Motion.PRESS else 0

    AnimatedContent(
        targetState = contentPhase,
        transitionSpec = {
            val spec = when {
                !motion || targetState == "grace" -> {
                    EnterTransition.None togetherWith ExitTransition.None
                }
                initialState == "grace" -> {
                    fadeIn(tween(microDuration, easing = Motion.Decelerate)) togetherWith ExitTransition.None
                }
                else -> {
                    fadeIn(tween(phaseDuration, delayMillis = fadeOutDuration, easing = Motion.Decelerate)) togetherWith
                        fadeOut(tween(fadeOutDuration))
                }
            }
            spec.using(
                SizeTransform(clip = false) { _, _ ->
                    if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                },
            )
        },
        label = "discoverPagePhase",
        modifier = Modifier.fillMaxSize(),
    ) { phase ->
        when (phase) {
            "grace" -> Box(Modifier.fillMaxSize())
            "error" -> {
                val isRateLimited = pageState.error is io.candy.tick.data.SourceError.RateLimited
                StatusPage(
                    isError = true,
                    title = stringResource(if (isRateLimited) R.string.banner_rate_limit_title else R.string.add_discover_load_failed),
                    subtitle = if (isRateLimited) stringResource(R.string.add_rate_limit_hint) else pageState.error?.let { sourceErrorText(it) },
                    actionLabel = stringResource(if (isRateLimited) R.string.action_configure_token else R.string.retry),
                    onAction = if (isRateLimited) onOpenTokenSettings else { { onRetry(false) } },
                    secondaryActionLabel = if (isRateLimited) stringResource(R.string.retry) else null,
                    onSecondaryAction = if (isRateLimited) ({ onRetry(false) }) else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .wrapContentHeight()
                        .padding(
                            start = CandySpacing.ScreenHorizontal,
                            end = CandySpacing.ScreenHorizontal,
                            top = extraTopPadding + 16.dp,
                            bottom = 16.dp + extraBottomPadding,
                        ),
                )
            }
            "empty" -> StatusPage(
                icon = ImageVector.vectorResource(R.drawable.ic_search),
                title = stringResource(R.string.add_discover_empty),
                actionLabel = stringResource(R.string.retry),
                onAction = { onRetry(true) },
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .wrapContentHeight()
                    .padding(
                        start = CandySpacing.ScreenHorizontal,
                        end = CandySpacing.ScreenHorizontal,
                        top = extraTopPadding + 16.dp,
                        bottom = 16.dp + extraBottomPadding,
                    ),
            )
            else -> {
                val showRandomSkeleton = awaitingInitialLoad || (pageState.randomLoading && pageState.randomPicks.isEmpty())
                val skeletonPulse = if (awaitingInitialLoad || showRandomSkeleton) {
                    rememberSkeletonPulseState(motion)
                } else {
                    null
                }
                val skeletonBase = skeletonBaseColor()

                val overscrollMotion = rememberMotionEnabled()
                LazyColumn(
                    state = listState,
                    overscrollEffect = null,
                    userScrollEnabled = !awaitingInitialLoad,
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollVertical(isEnabled = { overscrollMotion })
                        .scrollEndHaptic()
                        .candyScrollBar(
                            state = listState,
                            trackPadding = PaddingValues(top = extraTopPadding + 4.dp, bottom = 32.dp + extraBottomPadding),
                        )
                        .topEdgeFeather(
                            progress = { topFeatherProgress(listState) },
                            topOffset = extraTopPadding,
                        ),
                    // 首项「随机推荐」右侧「换一批」自带 48dp 触控热区，top=0dp 避免与透明热区双重叠加造成顶部断层
                    contentPadding = PaddingValues(top = extraTopPadding, bottom = 32.dp + extraBottomPadding),
                    verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
                ) {
                    val placementSpec = Motion.reorderSpringSpec()
                    val fadeInSpec = tween<Float>(Motion.MICRO, easing = Motion.Decelerate)
                    val fadeOutSpec = tween<Float>(Motion.MICRO)
                    val skeletonFadeOutSpec = tween<Float>(fadeOutDuration)

                    if (pageState.isStale) {
                        item(key = "discover-stale") {
                            Box(
                                modifier = Modifier
                                    .then(
                                        if (motion) Modifier.animateItem(
                                            fadeInSpec = fadeInSpec,
                                            placementSpec = placementSpec,
                                            fadeOutSpec = fadeOutSpec,
                                        ) else Modifier,
                                    )
                                    .padding(
                                        start = CandySpacing.ScreenHorizontal,
                                        end = CandySpacing.ScreenHorizontal,
                                        top = 8.dp,
                                    ),
                            ) {
                                InlineErrorRow(
                                    message = stringResource(R.string.add_discover_stale_hint),
                                    onRetry = { onRetry(true) },
                                    retrying = pageState.loading,
                                    isWarning = true,
                                )
                            }
                        }
                    }

                    // 标题行与横向推荐卡合并为同一区块 item，避免 LazyColumn CardGap(10dp) 与 48dp 热区底部留白双重叠加；
                    // 骨架与真实内容复用同一标题行实例，彻底消除骨架→数据过渡时的交叉淡入闪烁
                    item(key = "discover-random-section") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (motion) Modifier.animateItem(fadeInSpec = null, placementSpec = placementSpec, fadeOutSpec = null) else Modifier),
                        ) {
                            Box(
                                modifier = Modifier.padding(
                                    start = CandySpacing.ScreenHorizontal,
                                    end = CandySpacing.ScreenHorizontal - TextActionInset,
                                ),
                            ) {
                                RandomHeaderRow(
                                    shuffleEnabled = !awaitingInitialLoad && !pageState.randomLoading && pageState.randomPicks.isNotEmpty(),
                                    rotationDegrees = { shuffleRotation.value },
                                    onShuffle = {
                                        shuffleGeneration++
                                        onShuffle()
                                        if (motion) {
                                            shuffleJob?.cancel()
                                            shuffleJob = scope.launch {
                                                // 与全应用刷新图标（850ms/圈 顺时针 + RefreshCoastOut 缓出）角速度和手感完全对齐
                                                val start = ((shuffleRotation.value % 180f) + 180f) % 180f
                                                val target = if (start > 0.5f) 360f else 180f
                                                val durationMs = if (start > 0.5f) 560 else 420
                                                shuffleRotation.snapTo(start)
                                                shuffleRotation.animateTo(
                                                    targetValue = target,
                                                    animationSpec = tween(durationMs, easing = io.candy.tick.ui.common.RefreshCoastOut),
                                                )
                                                shuffleRotation.snapTo(0f)
                                            }
                                        }
                                    },
                                )
                            }

                            AnimatedContent(
                                targetState = Triple(showRandomSkeleton, shuffleGeneration, pageState.randomPicks),
                                contentKey = { Triple(it.first, it.second, it.third.isEmpty()) },
                                contentAlignment = Alignment.CenterStart,
                                transitionSpec = {
                                    val spec = when {
                                        !motion -> EnterTransition.None togetherWith ExitTransition.None
                                        // 骨架变真实卡片：真实卡立即淡入覆盖，底层骨架快速退场，避免矮卡露底残影
                                        initialState.first && !targetState.first -> {
                                            fadeIn(tween(microDuration, easing = Motion.Decelerate)) togetherWith
                                                fadeOut(tween(fadeOutDuration))
                                        }
                                        else -> {
                                            fadeIn(tween(phaseDuration, easing = Motion.Decelerate)) togetherWith
                                                fadeOut(tween(fadeOutDuration))
                                        }
                                    }
                                    spec.using(
                                        SizeTransform(clip = false) { _, _ ->
                                            if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                                        },
                                    )
                                },
                                label = "randomPicks",
                            ) { (skeleton, _, picks) ->
                                when {
                                    skeleton -> {
                                        val loadingLabel = stringResource(R.string.loading)
                                        LazyRow(
                                            userScrollEnabled = false,
                                            modifier = Modifier.clearAndSetSemantics {
                                                contentDescription = loadingLabel
                                                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                                            },
                                            contentPadding = PaddingValues(horizontal = CandySpacing.ScreenHorizontal),
                                            horizontalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
                                        ) {
                                            items(2) {
                                                DiscoverSkeletonCard(skeletonBase, skeletonPulse, modifier = Modifier.width(232.dp))
                                            }
                                        }
                                    }
                                    pageState.randomAllSubscribed -> Box(
                                        modifier = Modifier.padding(horizontal = CandySpacing.ScreenHorizontal),
                                    ) {
                                        AllSubscribedPlaceholder()
                                    }
                                    picks.isEmpty() -> Unit
                                    else -> {
                                        // 横向滑卡（232dp 宽）：1.3× 大字号下不溢出，同时让首屏直接露出下方热门榜单 #1 #2
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = CandySpacing.ScreenHorizontal),
                                            horizontalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
                                        ) {
                                            items(picks, key = { "random-${it.githubId}" }) { info ->
                                                Box(modifier = Modifier.width(232.dp)) {
                                                    RepoResultCard(
                                                        info = info,
                                                        linkedPackage = discoverPackages[info.githubId],
                                                        iconRevision = iconRevision,
                                                        subscribed = info.githubId in subscribedIds,
                                                        fixedDescriptionLines = true,
                                                        onPick = onPick,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "discover-trending-header") {
                        Box(
                            modifier = Modifier
                                .then(if (motion) Modifier.animateItem(fadeInSpec = null, placementSpec = placementSpec, fadeOutSpec = null) else Modifier)
                                .padding(horizontal = CandySpacing.ScreenHorizontal),
                        ) {
                            TrendingHeaderRow(loading = pageState.loading && !awaitingInitialLoad)
                        }
                    }

                    if (awaitingInitialLoad) {
                        items(5, key = { "trending-skeleton-${category.name}-$it" }) {
                            Box(
                                modifier = Modifier
                                    .then(
                                        if (motion) Modifier.animateItem(
                                            fadeInSpec = fadeInSpec,
                                            placementSpec = null,
                                            fadeOutSpec = skeletonFadeOutSpec,
                                        ) else Modifier,
                                    )
                                    .padding(horizontal = CandySpacing.ScreenHorizontal),
                            ) {
                                DiscoverSkeletonCard(skeletonBase, skeletonPulse)
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = pageState.trending,
                            key = { _, info -> "trending-${category.name}-${info.githubId}" },
                        ) { index, info ->
                            Box(
                                modifier = Modifier
                                    .then(
                                        if (motion) Modifier.animateItem(
                                            fadeInSpec = fadeInSpec,
                                            placementSpec = placementSpec,
                                            fadeOutSpec = fadeOutSpec,
                                        ) else Modifier,
                                    )
                                    .padding(horizontal = CandySpacing.ScreenHorizontal),
                            ) {
                                RepoResultCard(
                                    info = info,
                                    linkedPackage = discoverPackages[info.githubId],
                                    iconRevision = iconRevision,
                                    rank = index + 1,
                                    subscribed = info.githubId in subscribedIds,
                                    onPick = onPick,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RandomHeaderRow(
    shuffleEnabled: Boolean,
    rotationDegrees: () -> Float = { 0f },
    onShuffle: () -> Unit = {},
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val disabledColor = scheme.disabledOnSecondaryVariant
    val actionColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (shuffleEnabled) scheme.primaryVariant else disabledColor,
        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
        label = "discoverShuffleColor",
    )
    // 布局高度由标题 + 上下 10dp 决定（与页签 4dp 合计 14dp 顶隙、下方 10dp 对齐「热门榜单」）；
    // 右侧「换一批」通过自定义 layout 保留 48dp 触控/无障碍尺寸且视觉严格居中，不把多余透明热区撑进标题行
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.add_discover_random_title),
            style = MiuixTheme.textStyles.subtitle,
            color = scheme.onBackground,
            modifier = Modifier.padding(top = 10.dp, bottom = 10.dp),
        )
        CompactTextAction(
            enabled = shuffleEnabled,
            alignment = Alignment.CenterEnd,
            onClick = onShuffle,
            modifier = Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0))
                layout(placeable.width, 0) {
                    placeable.placeRelative(0, -placeable.height / 2)
                }
            },
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
                contentDescription = null,
                tint = actionColor,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { rotationZ = rotationDegrees() },
            )
            Text(
                text = stringResource(R.string.add_discover_shuffle),
                style = MiuixTheme.textStyles.footnote1,
                color = actionColor,
            )
        }
    }
}

@Composable
private fun TrendingHeaderRow(loading: Boolean = false) {
    val motion = rememberMotionEnabled()
    val showLoading = io.candy.tick.ui.common.rememberMinDwellBusy(loading)
    Row(
        // 与 LazyColumn CardGap(10dp) 合计 20dp，对齐 CandySpacing.SectionGap
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.add_discover_trending_title),
            style = MiuixTheme.textStyles.subtitle,
            color = MiuixTheme.colorScheme.onBackground,
        )
        androidx.compose.animation.AnimatedVisibility(
            visible = showLoading,
            enter = if (motion) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else EnterTransition.None,
            exit = if (motion) fadeOut(tween(Motion.PRESS)) else ExitTransition.None,
        ) {
            LoadingDots()
        }
    }
}

/** 与详情页 DetailTabs / 商店页 StoreTabs 统一风格的 Miuix 原生 3 槽分段页签（TabRowWithContour） */
@Composable
internal fun DiscoverHeaderBar(
    selected: DiscoverCategory,
    onSelectCategory: (DiscoverCategory) -> Unit,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val trackColor = if (dark) scheme.surfaceContainer else scheme.surfaceContainerHigh
    val thumbColor = if (dark) scheme.surfaceContainerHighest else scheme.surface
    val tabs = DiscoverCategory.entries
    val labels = tabs.map { cat ->
        stringResource(
            when (cat) {
                DiscoverCategory.ANDROID -> R.string.add_discover_cat_android
                DiscoverCategory.NEW_APPS -> R.string.add_discover_cat_new_apps
                DiscoverCategory.TRENDING -> R.string.add_discover_cat_trending
            },
        )
    }

    SegmentedTabTheme {
        if (LocalGlassEffectEnabled.current && backdrop != null) {
            GlassSegmentedTabRow(
                tabs = labels,
                selectedIndex = selected.ordinal,
                onSelect = { idx ->
                    tabs.getOrNull(idx)?.let { target ->
                        if (target != selected) onSelectCategory(target)
                    }
                },
                backdrop = backdrop,
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = CandySpacing.ScreenHorizontal),
                surfaceAlpha = 1f,
                shadow = null,
                height = 42.dp,
                trackColor = trackColor,
                selectedContentColor = scheme.onSurface,
                contentColor = scheme.onBackgroundVariant,
            )
        } else {
            TabRowWithContour(
                tabs = labels,
                selectedTabIndex = selected.ordinal,
                onTabSelected = { idx ->
                    tabs.getOrNull(idx)?.let { target ->
                        if (target != selected) onSelectCategory(target)
                    }
                },
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = CandySpacing.ScreenHorizontal),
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

@Composable
private fun AllSubscribedPlaceholder() {
    val scheme = MiuixTheme.colorScheme
    CandyCard(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.add_discover_all_subscribed),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DiscoverSkeletonCard(
    baseColor: Color,
    pulseState: State<Float>?,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val staticAlpha = skeletonStaticAlpha()
    // 复用与 RepoResultCard 完全同源的布局与透明 Text 测量，确保在任意字体/字号缩放下尺寸与真实卡片 0 像素误差
    CandyCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {}
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .drawBehind {
                            drawRoundRect(
                                color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha),
                                cornerRadius = CornerRadius(CandyRadius.Control.toPx()),
                            )
                        },
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SkeletonLineSlot(
                        style = MiuixTheme.textStyles.title4,
                        widthFraction = 0.55f,
                        barHeightFraction = 0.64f,
                        baseColor = baseColor,
                        pulseState = pulseState,
                        staticAlpha = staticAlpha,
                    )
                    SkeletonLineSlot(
                        style = MonoTokenStyle,
                        widthFraction = 0.32f,
                        barHeightFraction = 0.64f,
                        baseColor = baseColor,
                        pulseState = pulseState,
                        staticAlpha = staticAlpha,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha)
                        val barR = CornerRadius(CandyRadius.Compact.toPx())
                        val lineH = size.height / 2f
                        val barH = lineH * 0.60f
                        val padY = (lineH - barH) / 2f
                        drawRoundRect(color, Offset(0f, padY), Size(size.width * 0.92f, barH), barR)
                        drawRoundRect(color, Offset(0f, lineH + padY), Size(size.width * 0.64f, barH), barR)
                    },
            ) {
                Text(
                    text = "",
                    style = MiuixTheme.textStyles.body2,
                    color = Color.Transparent,
                    minLines = 2,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun SkeletonLineSlot(
    style: androidx.compose.ui.text.TextStyle,
    widthFraction: Float,
    barHeightFraction: Float,
    baseColor: Color,
    pulseState: State<Float>?,
    staticAlpha: Float,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val barH = size.height * barHeightFraction
                drawRoundRect(
                    color = baseColor.copy(alpha = pulseState?.value ?: staticAlpha),
                    topLeft = Offset(0f, (size.height - barH) / 2f),
                    size = Size(size.width * widthFraction, barH),
                    cornerRadius = CornerRadius(CandyRadius.Compact.toPx()),
                )
            },
    ) {
        Text(
            text = " ",
            style = style,
            color = Color.Transparent,
            maxLines = 1,
            softWrap = false,
        )
    }
}
