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
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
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
import io.candy.tick.ui.common.collectPressTint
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
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.MonoTokenStyle
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AddDiscoverSection(
    discover: AddViewModel.DiscoverState,
    discoverPackages: Map<Long, String>,
    subscribedIds: Set<Long>,
    onActiveListStateChange: (LazyListState) -> Unit,
    onReleaseListState: (LazyListState) -> Unit,
    iconRevision: Int,
    extraBottomPadding: Dp = 0.dp,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onShuffle: (DiscoverCategory) -> Unit,
    onRetry: (DiscoverCategory, Boolean) -> Unit,
    onPick: (RepoInfo) -> Unit,
) {
    val motion = rememberMotionEnabled()
    val categories = DiscoverCategory.entries
    val pagerState = rememberPagerState(
        initialPage = categories.indexOf(discover.category).coerceAtLeast(0),
        pageCount = { categories.size },
    )
    val listStates = remember { List(categories.size) { LazyListState() } }

    // 停稳在某页时才按需加载，不偷跑未访问分类的网络配额
    LaunchedEffect(pagerState.settledPage) {
        onSelectCategory(categories[pagerState.settledPage])
    }
    val activeListState = listStates[pagerState.currentPage]
    DisposableEffect(activeListState) {
        onActiveListStateChange(activeListState)
        onDispose { onReleaseListState(activeListState) }
    }

    val tabJump = rememberPagerTabJumpController(pagerState, categories.size)
    val currentTab = categories[tabJump.selectedPage]

    Column(modifier = Modifier.fillMaxSize()) {
        DiscoverHeaderBar(
            selected = currentTab,
            position = tabJump.tabPosition,
            onSelectCategory = { cat ->
                val idx = categories.indexOf(cat)
                if (idx >= 0) tabJump.selectPage(idx, motion)
            },
            motionEnabled = motion,
        )

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.weight(1f).fillMaxWidth(),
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
                    extraBottomPadding = extraBottomPadding,
                    motion = motion,
                    isInitialPage = pageIndex == 0,
                    onShuffle = { onShuffle(category) },
                    onRetry = { force -> onRetry(category, force) },
                    onPick = onPick,
                )
            }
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
    extraBottomPadding: Dp = 0.dp,
    motion: Boolean,
    isInitialPage: Boolean,
    onShuffle: () -> Unit,
    onRetry: (Boolean) -> Unit,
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
        awaitingInitialLoad -> if (isInitialPage && !pageState.loaded && !initialSkeletonReady) "grace" else "skeleton"
        pageState.error != null && pageState.trending.isEmpty() -> "error"
        pageState.trending.isEmpty() -> "empty"
        else -> "loaded"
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
                // 骨架变真实数据：真实内容立即柔和淡入覆盖，底层骨架快速退场，避免矮卡露底残影
                initialState == "skeleton" && targetState == "loaded" -> {
                    fadeIn(tween(microDuration, easing = Motion.Decelerate)) togetherWith
                        fadeOut(tween(fadeOutDuration))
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
            "skeleton" -> DiscoverSkeletonList(
                motionEnabled = motion,
                extraBottomPadding = extraBottomPadding,
            )
            "error" -> StatusPage(
                isError = true,
                title = stringResource(R.string.add_discover_load_failed),
                subtitle = pageState.error?.let { sourceErrorText(it) },
                actionLabel = stringResource(R.string.retry),
                onAction = { onRetry(false) },
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .wrapContentHeight()
                    .padding(
                        start = CandySpacing.ScreenHorizontal,
                        end = CandySpacing.ScreenHorizontal,
                        top = 16.dp,
                        bottom = 16.dp + extraBottomPadding,
                    ),
            )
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
                        top = 16.dp,
                        bottom = 16.dp + extraBottomPadding,
                    ),
            )
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .candyScrollBar(
                            state = listState,
                            trackPadding = PaddingValues(top = 4.dp, bottom = 32.dp + extraBottomPadding),
                        )
                        .topEdgeFeather(progress = { topFeatherProgress(listState) }),
                    // 首项「随机推荐」右侧「换一批」自带 48dp 触控热区，top=0dp 避免与透明热区双重叠加造成顶部断层
                    contentPadding = PaddingValues(top = 0.dp, bottom = 32.dp + extraBottomPadding),
                    verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
                ) {
                    val placementSpec = tween<androidx.compose.ui.unit.IntOffset>(Motion.PHASE, easing = Motion.Decelerate)
                    val fadeInSpec = tween<Float>(Motion.MICRO, easing = Motion.Decelerate)
                    val fadeOutSpec = tween<Float>(Motion.MICRO)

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
                                    showRetryLabel = true,
                                    isWarning = true,
                                )
                            }
                        }
                    }

                    // 标题行与横向推荐卡合并为同一区块 item，避免 LazyColumn CardGap(10dp) 与 48dp 热区底部留白双重叠加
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
                                    shuffleEnabled = !pageState.randomLoading,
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

                            val showRandomSkeleton = pageState.randomLoading && pageState.randomPicks.isEmpty()
                            AnimatedContent(
                                targetState = Triple(showRandomSkeleton, shuffleGeneration, pageState.randomPicks),
                                transitionSpec = {
                                    val spec = when {
                                        !motion -> EnterTransition.None togetherWith ExitTransition.None
                                        // 骨架变真实卡片：真实卡立即淡入覆盖，底层骨架快速退场，避免矮卡露底残影
                                        initialState.first && !targetState.first -> {
                                            fadeIn(tween(microDuration, easing = Motion.Decelerate)) togetherWith
                                                fadeOut(tween(fadeOutDuration))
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
                                label = "randomPicks",
                            ) { (skeleton, _, picks) ->
                                when {
                                    skeleton -> {
                                        val pulseState = rememberSkeletonPulseState(motion)
                                        val baseColor = skeletonBaseColor()
                                        val loadingLabel = stringResource(R.string.loading)
                                        LazyRow(
                                            modifier = Modifier.clearAndSetSemantics {
                                                contentDescription = loadingLabel
                                                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                                            },
                                            contentPadding = PaddingValues(horizontal = CandySpacing.ScreenHorizontal),
                                            horizontalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
                                        ) {
                                            items(2) {
                                                DiscoverSkeletonCard(baseColor, pulseState, modifier = Modifier.width(232.dp))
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
                            TrendingHeaderRow(loading = pageState.loading)
                        }
                    }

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

@Composable
private fun RandomHeaderRow(
    shuffleEnabled: Boolean,
    rotationDegrees: () -> Float = { 0f },
    onShuffle: () -> Unit = {},
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    // 禁用色预合成到页面底色成为不透明实色，避免 skeleton→loaded 交叉淡入淡出时双层半透明叠加变深再变浅产生「呼吸感」
    val disabledColor = scheme.onBackgroundVariant.copy(alpha = 0.45f).compositeOver(scheme.background)
    val actionColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (shuffleEnabled) scheme.primaryVariant else disabledColor,
        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
        label = "discoverShuffleColor",
    )
    // 在 48dp 触控热区内让可视文字略偏下（下净距 12dp、上净距 18dp），保证标题紧贴下方推荐卡且大字号不碰撞
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.add_discover_random_title),
            style = MiuixTheme.textStyles.subtitle,
            color = scheme.onBackground,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        CompactTextAction(
            enabled = shuffleEnabled,
            hitAreaPadding = PaddingValues(bottom = 7.dp),
            alignment = Alignment.BottomEnd,
            onClick = onShuffle,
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
            visible = loading,
            enter = if (motion) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else EnterTransition.None,
            exit = if (motion) fadeOut(tween(Motion.PRESS)) else ExitTransition.None,
        ) {
            LoadingDots(dotSize = 4.dp)
        }
    }
}

private val DiscoverTabInset = 3.dp
private val DiscoverTabTrackRadius = CandyRadius.Control
private val DiscoverTabTrackShape = RoundedCornerShape(DiscoverTabTrackRadius)
private val DiscoverTabThumbRadius = DiscoverTabTrackRadius - DiscoverTabInset
private val DiscoverTabThumbShape = RoundedCornerShape(DiscoverTabThumbRadius)

/** 与详情页 DetailTabs / 商店页 StoreTabs 统一风格的带图标 3 槽滑动页签（L2 轨道 + L1 滑块 + 0.5dp 描边） */
@Composable
private fun DiscoverHeaderBar(
    selected: DiscoverCategory,
    position: State<Float>,
    onSelectCategory: (DiscoverCategory) -> Unit,
    motionEnabled: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val trackColor = if (dark) scheme.surfaceContainer else scheme.surfaceContainerHigh
    val thumbColor = if (dark) scheme.surfaceContainerHighest else scheme.surface
    val borderColor = scheme.outline
    val tabs = DiscoverCategory.entries

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CandySpacing.ScreenHorizontal)
            .background(trackColor, DiscoverTabTrackShape)
            .border(CandyStroke.Hairline, borderColor, DiscoverTabTrackShape)
            .padding(horizontal = DiscoverTabInset),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val count = tabs.size
                    if (count <= 0) return@drawBehind
                    val tabWidth = size.width / count
                    val start = tabWidth * position.value
                    val left = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start - tabWidth
                    val inset = DiscoverTabInset.toPx()
                    val thumbTopLeft = Offset(left, inset)
                    val thumbSize = Size(tabWidth, size.height - 2 * inset)
                    val corner = CornerRadius(DiscoverTabThumbRadius.toPx())
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = thumbTopLeft,
                        size = thumbSize,
                        cornerRadius = corner,
                    )
                    val strokePx = CandyStroke.Hairline.toPx()
                    val halfStroke = strokePx / 2f
                    val strokeCorner = CornerRadius((corner.x - halfStroke).coerceAtLeast(0f))
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(thumbTopLeft.x + halfStroke, thumbTopLeft.y + halfStroke),
                        size = Size((thumbSize.width - strokePx).coerceAtLeast(0f), (thumbSize.height - strokePx).coerceAtLeast(0f)),
                        cornerRadius = strokeCorner,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
                    )
                }
                .selectableGroup(),
        ) {
            for (cat in tabs) {
                val isSelected = cat == selected
                val source = remember { MutableInteractionSource() }
                val press = remember { Animatable(0f) }
                var focused by remember { mutableStateOf(false) }
                LaunchedEffect(source, motionEnabled) { collectPressTint(source, press, animated = motionEnabled) { focused = it } }
                val (labelRes, iconRes) = when (cat) {
                    DiscoverCategory.ANDROID -> R.string.add_discover_cat_android to R.drawable.ic_package
                    DiscoverCategory.NEW_APPS -> R.string.add_discover_cat_new_apps to R.drawable.ic_star
                    DiscoverCategory.TRENDING -> R.string.add_discover_cat_trending to R.drawable.ic_globe
                }
                val foreground by androidx.compose.animation.animateColorAsState(
                    targetValue = if (isSelected) scheme.onSurface else scheme.onBackgroundVariant,
                    animationSpec = if (motionEnabled) tween(Motion.MICRO) else androidx.compose.animation.core.snap(),
                    label = "discoverTabFg",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = isSelected,
                            interactionSource = source,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            if (!isSelected) {
                                onSelectCategory(cat)
                            }
                        }
                        .padding(vertical = DiscoverTabInset)
                        .then(
                            if (focused && androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Keyboard) {
                                Modifier.border(CandyStroke.Focus, scheme.primaryVariant, DiscoverTabThumbShape)
                            } else Modifier,
                        )
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.graphicsLayer {
                            val amount = press.value
                            scaleX = if (motionEnabled) 1f - 0.035f * amount else 1f
                            scaleY = scaleX
                            alpha = if (motionEnabled) 1f else 1f - 0.12f * amount
                        },
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(iconRes),
                            contentDescription = null,
                            tint = foreground,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MiuixTheme.textStyles.body2.copy(
                                fontWeight = FontWeight.Medium,
                            ),
                            color = foreground,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AllSubscribedPlaceholder() {
    val scheme = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(CandyRadius.Card)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceContainer, shape)
            .border(CandyStroke.Hairline, scheme.outline, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.add_discover_all_subscribed),
            style = MiuixTheme.textStyles.footnote1,
            color = scheme.onBackgroundVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DiscoverSkeletonList(
    motionEnabled: Boolean,
    extraBottomPadding: Dp = 0.dp,
) {
    val pulseState = rememberSkeletonPulseState(motionEnabled)
    val baseColor = skeletonBaseColor()
    val loadingLabel = stringResource(R.string.loading)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clearAndSetSemantics {
                contentDescription = loadingLabel
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            }
            .verticalScroll(rememberScrollState())
            .padding(top = 0.dp, bottom = 32.dp + extraBottomPadding),
        verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
    ) {
        // 复用真实标题行与区块结构，确保加载前后 0 像素纵向跳变
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier.padding(
                    start = CandySpacing.ScreenHorizontal,
                    end = CandySpacing.ScreenHorizontal - TextActionInset,
                ),
            ) {
                RandomHeaderRow(shuffleEnabled = false)
            }
            LazyRow(
                userScrollEnabled = false,
                contentPadding = PaddingValues(horizontal = CandySpacing.ScreenHorizontal),
                horizontalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
            ) {
                items(2) {
                    DiscoverSkeletonCard(baseColor, pulseState, modifier = Modifier.width(232.dp))
                }
            }
        }
        Box(modifier = Modifier.padding(horizontal = CandySpacing.ScreenHorizontal)) {
            TrendingHeaderRow(loading = false)
        }
        repeat(5) {
            Box(modifier = Modifier.padding(horizontal = CandySpacing.ScreenHorizontal)) {
                DiscoverSkeletonCard(baseColor, pulseState)
            }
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
