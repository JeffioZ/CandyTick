package io.candy.tick.ui.add

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.DiscoverCategory
import io.candy.tick.data.RepoInfo
import io.candy.tick.ui.common.CompactTextAction
import io.candy.tick.ui.common.InlineErrorRow
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.rememberSkeletonPulseState
import io.candy.tick.ui.common.skeletonBaseColor
import io.candy.tick.ui.common.sourceErrorText
import io.candy.tick.ui.detail.firstPagePlaceholderReady
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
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
    onSelectCategory: (DiscoverCategory) -> Unit,
    onShuffle: () -> Unit,
    onRetry: (forceRefresh: Boolean) -> Unit,
    onPick: (RepoInfo, ResultIcon?) -> Unit,
) {
    val motion = rememberMotionEnabled()
    val scope = rememberCoroutineScope()
    val shuffleRotation = remember { Animatable(0f) }
    var shuffleGeneration by remember { mutableIntStateOf(0) }
    var hasLoadedOnce by remember { androidx.compose.runtime.mutableStateOf(false) }
    if (discover.trending.isNotEmpty()) {
        hasLoadedOnce = true
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 分类标签始终可点：即使当前分类加载失败，也可随时切换到其他有缓存的分类
        DiscoverHeaderBar(
            selected = discover.category,
            onSelectCategory = onSelectCategory,
            motionEnabled = motion,
        )

        Spacer(Modifier.height(8.dp))

        val initialGracePending = !hasLoadedOnce && discover.loading && discover.trending.isEmpty()
        val initialSkeletonReady = firstPagePlaceholderReady(initialGracePending)
        val contentPhase = when {
            discover.loading && discover.trending.isEmpty() -> {
                if (!hasLoadedOnce && !initialSkeletonReady) "grace" else "skeleton"
            }
            discover.error != null && discover.trending.isEmpty() -> "error"
            discover.trending.isEmpty() -> "empty"
            else -> "loaded-${discover.category.name}"
        }
        val phaseDuration = if (motion) Motion.PHASE else 0
        val fadeOutDuration = if (motion) 70 else 0

        AnimatedContent(
            targetState = contentPhase,
            transitionSpec = {
                val spec = if (!motion || targetState == "grace") {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (initialState == "grace") {
                    fadeIn(tween(phaseDuration)) togetherWith ExitTransition.None
                } else {
                    fadeIn(tween(phaseDuration, delayMillis = fadeOutDuration)) togetherWith
                        fadeOut(tween(fadeOutDuration))
                }
                spec.using(SizeTransform(clip = false))
            },
            label = "discoverPhase",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { phase ->
            when {
                phase == "grace" -> Box(Modifier.fillMaxSize())
                phase == "skeleton" -> DiscoverSkeletonList(motionEnabled = motion)
                phase == "error" -> StatusPage(
                    isError = true,
                    title = stringResource(R.string.add_discover_load_failed),
                    subtitle = discover.error?.let { sourceErrorText(it) },
                    actionLabel = stringResource(R.string.retry),
                    onAction = { onRetry(false) },
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .wrapContentHeight()
                        .padding(vertical = 16.dp),
                )
                phase == "empty" -> StatusPage(
                    icon = ImageVector.vectorResource(R.drawable.ic_search),
                    compact = true,
                    title = stringResource(R.string.add_discover_empty),
                    actionLabel = stringResource(R.string.retry),
                    onAction = { onRetry(true) },
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .wrapContentHeight()
                        .padding(vertical = 16.dp),
                )
                else -> {
                    val categoryListState = remember(phase) { LazyListState() }
                    DisposableEffect(categoryListState) {
                        onActiveListStateChange(categoryListState)
                        onDispose { onReleaseListState(categoryListState) }
                    }
                    LazyColumn(
                        state = categoryListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (discover.isStale) {
                            item(key = "discover-stale") {
                                InlineErrorRow(
                                    message = stringResource(R.string.add_discover_stale_hint),
                                    onRetry = { onRetry(true) },
                                    showRetryLabel = true,
                                )
                            }
                        }

                        item(key = "discover-random-header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.add_discover_random_title),
                                    style = MiuixTheme.textStyles.subtitle,
                                    color = MiuixTheme.colorScheme.onBackground,
                                )
                                CompactTextAction(
                                    alignment = Alignment.CenterEnd,
                                    onClick = {
                                        shuffleGeneration++
                                        onShuffle()
                                        if (motion) {
                                            scope.launch {
                                                shuffleRotation.snapTo(0f)
                                                shuffleRotation.animateTo(360f, tween(Motion.PANEL))
                                            }
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.primaryVariant,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .graphicsLayer { rotationZ = shuffleRotation.value },
                                    )
                                    Text(
                                        text = stringResource(R.string.add_discover_shuffle),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.primaryVariant,
                                    )
                                }
                            }
                        }

                        item(key = "discover-random-cards") {
                            AnimatedContent(
                                targetState = shuffleGeneration to discover.randomPicks,
                                transitionSpec = {
                                    if (!motion) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        (fadeIn(tween(phaseDuration, delayMillis = fadeOutDuration)) togetherWith
                                            fadeOut(tween(fadeOutDuration)))
                                            .using(SizeTransform(clip = false))
                                    }
                                },
                                label = "randomPicks",
                            ) { (_, picks) ->
                                when {
                                    discover.randomAllSubscribed -> {
                                        AllSubscribedPlaceholder()
                                    }
                                    picks.isEmpty() -> Unit
                                    else -> {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            for (info in picks) {
                                                RepoResultCard(
                                                    info = info,
                                                    linkedPackage = discoverPackages[info.githubId],
                                                    iconRevision = iconRevision,
                                                    subscribed = info.githubId in subscribedIds,
                                                    onPick = onPick,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "discover-trending-header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.add_discover_trending_title),
                                    style = MiuixTheme.textStyles.subtitle,
                                    color = MiuixTheme.colorScheme.onBackground,
                                )
                                if (discover.loading) {
                                    LoadingDots(dotSize = 4.dp)
                                }
                            }
                        }

                        itemsIndexed(
                            items = discover.trending,
                            key = { _, info -> "trending-${discover.category.name}-${info.githubId}" },
                        ) { index, info ->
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
private fun DiscoverHeaderBar(
    selected: DiscoverCategory,
    onSelectCategory: (DiscoverCategory) -> Unit,
    motionEnabled: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (cat in DiscoverCategory.entries) {
            val isSelected = cat == selected
            val duration = if (motionEnabled) Motion.MICRO else 0
            val bg by animateColorAsState(
                targetValue = if (isSelected) scheme.primaryVariant else scheme.surface,
                animationSpec = tween(duration),
                label = "chipBg",
            )
            val fg by animateColorAsState(
                targetValue = if (isSelected) scheme.onPrimary else scheme.onBackgroundVariant,
                animationSpec = tween(duration),
                label = "chipFg",
            )
            val labelRes = when (cat) {
                DiscoverCategory.ANDROID -> R.string.add_discover_cat_android
                DiscoverCategory.TRENDING -> R.string.add_discover_cat_trending
                DiscoverCategory.RISING -> R.string.add_discover_cat_rising
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelectCategory(cat) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(bg)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = fg,
                    )
                }
            }
        }
    }
}

@Composable
private fun AllSubscribedPlaceholder() {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, scheme.dividerLine, RoundedCornerShape(14.dp))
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
private fun DiscoverSkeletonList(motionEnabled: Boolean) {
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
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 与真实「随机推荐」行（CompactTextAction minHeight = 48.dp）保持同高同位，消除加载完后的位置跳跃
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp)
                .height(48.dp),
        ) {
            val c = baseColor.copy(alpha = baseColor.alpha * (pulseState?.value ?: 0.85f))
            val r = CornerRadius(5.dp.toPx())
            val titleH = 18.dp.toPx()
            val actionH = 16.dp.toPx()
            val rightW = 52.dp.toPx()
            drawRoundRect(c, Offset(0f, (size.height - titleH) / 2f), Size(72.dp.toPx(), titleH), r)
            drawRoundRect(c, Offset(size.width - rightW, (size.height - actionH) / 2f), Size(rightW, actionH), r)
        }
        repeat(2) {
            DiscoverSkeletonCard(baseColor, pulseState, withRank = false)
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(20.dp),
        ) {
            val c = baseColor.copy(alpha = baseColor.alpha * (pulseState?.value ?: 0.85f))
            drawRoundRect(c, Offset.Zero, Size(72.dp.toPx(), 18.dp.toPx()), CornerRadius(5.dp.toPx()))
        }
        repeat(5) {
            DiscoverSkeletonCard(baseColor, pulseState, withRank = true)
        }
    }
}

@Composable
private fun DiscoverSkeletonCard(
    baseColor: Color,
    pulseState: State<Float>?,
    withRank: Boolean,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .height(94.dp),
        ) {
            val color = baseColor.copy(alpha = baseColor.alpha * (pulseState?.value ?: 0.85f))
            val smallR = CornerRadius(4.dp.toPx())
            val iconR = CornerRadius(12.dp.toPx())
            var x = 0f
            if (withRank) {
                drawRoundRect(color, Offset(3.dp.toPx(), 18.dp.toPx()), Size(16.dp.toPx(), 12.dp.toPx()), smallR)
                x += 28.dp.toPx()
            }
            val avatarSize = 48.dp.toPx()
            drawRoundRect(color, Offset(x, 0f), Size(avatarSize, avatarSize), iconR)
            val textX = x + avatarSize + 12.dp.toPx()
            val textMaxW = (size.width - textX).coerceAtLeast(0f)
            drawRoundRect(color, Offset(textX, 6.dp.toPx()), Size(textMaxW * 0.55f, 14.dp.toPx()), smallR)
            drawRoundRect(color, Offset(textX, 26.dp.toPx()), Size(textMaxW * 0.32f, 12.dp.toPx()), smallR)

            val bodyTop = avatarSize + 6.dp.toPx()
            drawRoundRect(color, Offset(0f, bodyTop + 2.dp.toPx()), Size(size.width * 0.92f, 12.dp.toPx()), smallR)
            drawRoundRect(color, Offset(0f, bodyTop + 22.dp.toPx()), Size(size.width * 0.64f, 12.dp.toPx()), smallR)
        }
    }
}
