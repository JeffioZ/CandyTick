package io.candy.tick.ui.detail

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import top.yukonga.miuix.kmp.anim.AccelerateEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.SegmentedTabTheme
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val UnreadExitDurationMs = 110
private val UnreadExitEasing = AccelerateEasing()

/**
 * 详情页页签未读显隐进度：入场 220ms Decelerate（0→1），已读退场 110ms 干脆收至 0；
 * 提升到 DetailScreen 同级持有，避免吸顶切换双实例时动效断层。
 */
@Composable
internal fun rememberUnreadIndicatorProgress(unread: Boolean, motion: Boolean): State<Float> {
    val progress = remember { Animatable(if (unread) 1f else 0f) }
    LaunchedEffect(unread, motion) {
        val target = if (unread) 1f else 0f
        when {
            !motion -> progress.snapTo(target)
            unread -> progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
            )
            else -> progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(UnreadExitDurationMs, easing = UnreadExitEasing),
            )
        }
    }
    return progress.asState()
}

/**
 * 详情页 3 槽分段页签（100% Miuix 原生 [TabRowWithContour] + 贴字右上肩原生 [Badge]）：
 * 零自绘滑块/轨道，L2 轨道 + L1/L3 滑块对齐 Mineral Cobalt 实底体系。
 */
@Composable
internal fun DetailTabs(
    selected: DetailViewModel.DetailTab,
    onSelect: (DetailViewModel.DetailTab) -> Unit,
    modifier: Modifier = Modifier,
    orderedTabs: List<DetailViewModel.DetailTab> = DetailViewModel.DetailTab.entries,
    backdrop: Backdrop? = null,
    isContentScrolled: Boolean = false,
    unreadRelease: Boolean = false,
    unreadCommit: Boolean = false,
    unreadReleaseProgress: State<Float>? = null,
    unreadCommitProgress: State<Float>? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val motion = rememberMotionEnabled()
    val trackColor = if (dark) scheme.surfaceContainer else scheme.surfaceContainerHigh
    val thumbColor = if (dark) scheme.surfaceContainerHighest else scheme.surface
    val readmeLabel = stringResource(R.string.detail_readme)
    val releaseLabel = stringResource(R.string.detail_releases)
    val commitLabel = stringResource(R.string.detail_commits)
    val tabs = remember(orderedTabs, readmeLabel, releaseLabel, commitLabel) {
        orderedTabs.map { tab ->
            when (tab) {
                DetailViewModel.DetailTab.README -> readmeLabel
                DetailViewModel.DetailTab.RELEASES -> releaseLabel
                DetailViewModel.DetailTab.COMMITS -> commitLabel
            }
        }
    }
    val selectedIndex = orderedTabs.indexOf(selected).coerceAtLeast(0)
    val relProgress = unreadReleaseProgress ?: rememberUnreadIndicatorProgress(unreadRelease, motion)
    val comProgress = unreadCommitProgress ?: rememberUnreadIndicatorProgress(unreadCommit, motion)
    val releaseUnreadA11y = stringResource(R.string.card_unread_release)
    val commitUnreadA11y = stringResource(R.string.card_unread_commit)

    val glassEnabled = LocalGlassEffectEnabled.current
    val tabHeight = if (glassEnabled) 42.dp else 48.dp
    Box(modifier = modifier.fillMaxWidth()) {
        SegmentedTabTheme {
            if (glassEnabled) {
                // 未吸顶时（backdrop == null）使用同款 GlassSegmentedTabRow（surfaceAlpha = 0f 静态实底），
                // 确保吸顶切换前后组件、内衬（3dp）、滑块、字号与圆角 100% 一致，零尺寸跳变
                val effectiveBackdrop = backdrop ?: rememberLayerBackdrop()
                val surfaceAlpha by animateFloatAsState(
                    targetValue = if (backdrop != null && isContentScrolled) 1f else 0f,
                    animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
                    label = "detailTabsGlassAlpha",
                )
                GlassSegmentedTabRow(
                    tabs = tabs,
                    selectedIndex = selectedIndex,
                    onSelect = { idx ->
                        orderedTabs.getOrNull(idx)?.let { target ->
                            if (target != selected) onSelect(target)
                        }
                    },
                    backdrop = effectiveBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                    surfaceAlpha = surfaceAlpha,
                    shadow = null,
                    height = tabHeight,
                    trackColor = GlassSegmentedTabRowDefaults.restingTrackColor(),
                    selectedContentColor = scheme.onSurface,
                    contentColor = scheme.onBackgroundVariant,
                )
            } else {
                TabRowWithContour(
                    tabs = tabs,
                    selectedTabIndex = selectedIndex,
                    onTabSelected = { idx ->
                        orderedTabs.getOrNull(idx)?.let { target ->
                            if (target != selected) onSelect(target)
                        }
                    },
                    height = tabHeight,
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
        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 4.dp),
        ) {
            orderedTabs.forEach { tab ->
                when (tab) {
                    DetailViewModel.DetailTab.README -> Box(Modifier.weight(1f).fillMaxHeight())
                    DetailViewModel.DetailTab.RELEASES -> DetailTabBadgeSlot(
                        label = releaseLabel,
                        dotColor = scheme.primaryVariant,
                        progress = relProgress,
                        a11yLabel = if (unreadRelease) releaseUnreadA11y else null,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    DetailViewModel.DetailTab.COMMITS -> DetailTabBadgeSlot(
                        label = commitLabel,
                        dotColor = scheme.onBackgroundVariant,
                        progress = comProgress,
                        a11yLabel = if (unreadCommit) commitUnreadA11y else null,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailTabBadgeSlot(
    label: String,
    dotColor: Color,
    progress: State<Float>,
    a11yLabel: String?,
    modifier: Modifier = Modifier,
) {
    val scale = progress.value
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box {
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                color = Color.Transparent,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics {},
            )
            if (scale > 0.01f) {
                Badge(
                    containerColor = dotColor,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 7.dp, y = (-2).dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = scale
                        }
                        .semantics {
                            if (a11yLabel != null) contentDescription = a11yLabel
                        },
                )
            }
        }
    }
}
