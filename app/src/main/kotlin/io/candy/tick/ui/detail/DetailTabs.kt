package io.candy.tick.ui.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.collectPressTint
import io.candy.tick.ui.common.rememberMotionEnabled
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TabInset = 3.dp
private val TabHorizontalPadding = 6.dp
private val TabVerticalPadding = 4.dp
private val TabIconWidth = 14.dp
private val TabIconGap = 5.dp
private val TabTrackRadius = io.candy.tick.ui.theme.CandyRadius.Control
private val TabTrackShape = RoundedCornerShape(TabTrackRadius)
private val TabThumbRadius = TabTrackRadius - TabInset
private val TabThumbShape = RoundedCornerShape(TabThumbRadius)
private val UnreadPipRadius = 3.dp // 6dp 整数直径，全密度正圆并与首页 RepoCard 6dp 对齐
private val UnreadPipStroke = 1.5.dp // 6dp 空心环配 1.5dp 描边，3dp 内孔清透不糊
private val UnreadPipGap = 2.5.dp // 紧贴标签右上肩，412dp/宽屏下不漂移进邻格空隙
private val UnreadPipShoulderOffset = 2.dp // 对齐字形光学顶肩（位于行盒上沿略偏下）
private val UnreadPipMinTopCenter = 10.dp // 1.3× 大字体下顶缘安全钳制（距 3dp 滑块顶缘 ≥4dp）
private val UnreadPipMinEndCenter = 8.dp // 窄屏/大字体下右缘安全钳制（距滑块右缘 ≥5dp，绝不越界）
private const val UnreadExitDurationMs = 110
private const val UnreadHaloDurationMs = 520

/**
 * 详情页页签未读显隐进度：入场 220ms Decelerate（0→1），已读退场 110ms 干脆收至 0；
 * 提升到 DetailScreen 与 tabPosition 同级持有，避免吸顶切换双实例时动效断层。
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
                animationSpec = tween(io.candy.tick.ui.common.Motion.PANEL, easing = io.candy.tick.ui.common.Motion.Decelerate),
            )
            else -> progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(UnreadExitDurationMs, easing = FastOutLinearInEasing),
            )
        }
    }
    return progress.asState()
}

/**
 * 版本未读在屏新到达（false → true）时的单次非循环微光环（520ms）；
 * 首屏初始已有未读不触发，关闭系统动效时静默跳过。
 */
@Composable
internal fun rememberUnreadArrivalHalo(unread: Boolean, motion: Boolean): State<Float> {
    var wasUnread by remember { mutableStateOf(unread) }
    val halo = remember { Animatable(0f) }
    LaunchedEffect(unread, motion) {
        val arrived = unread && !wasUnread
        wasUnread = unread
        if (arrived && motion) {
            halo.snapTo(0f)
            halo.animateTo(
                targetValue = 1f,
                animationSpec = tween(UnreadHaloDurationMs, easing = io.candy.tick.ui.common.Motion.Decelerate),
            )
            halo.snapTo(0f)
        } else if (!unread || !motion) {
            halo.snapTo(0f)
        }
    }
    return halo.asState()
}

@Composable
internal fun DetailTabs(
    selected: DetailViewModel.DetailTab,
    position: State<Float>,
    onSelect: (DetailViewModel.DetailTab) -> Unit,
    modifier: Modifier = Modifier,
    unreadRelease: Boolean = false,
    unreadCommit: Boolean = false,
    unreadReleaseProgress: State<Float>? = null,
    unreadCommitProgress: State<Float>? = null,
    unreadReleaseHalo: State<Float>? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val trackColor = if (dark) scheme.surfaceContainer else scheme.surfaceContainerHigh
    val thumbColor = if (dark) scheme.surfaceContainerHighest else scheme.surface
    val borderColor = scheme.outline
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .background(trackColor, TabTrackShape)
            .border(io.candy.tick.ui.theme.CandyStroke.Hairline, borderColor, TabTrackShape)
            .padding(horizontal = TabInset),
    ) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val style = MiuixTheme.textStyles.body2.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
        val tabCount = DetailViewModel.DetailTab.entries.size
        val readme = stringResource(R.string.detail_readme)
        val releases = stringResource(R.string.detail_releases)
        val commits = stringResource(R.string.detail_commits)
        val releasesShort = stringResource(R.string.detail_releases_short)
        val commitsShort = stringResource(R.string.detail_commits_short)
        val layoutMetrics = androidx.compose.runtime.remember(
            constraints.maxWidth,
            style,
            readme,
            releases,
            commits,
            releasesShort,
            commitsShort,
            density,
        ) {
            val textSpace = with(density) {
                (constraints.maxWidth / tabCount - 2 * TabHorizontalPadding.roundToPx()).coerceAtLeast(1)
            }
            val iconSpace = with(density) { TabIconWidth.roundToPx() + TabIconGap.roundToPx() }
            fun fitsWithIcons(vararg labels: String): Boolean =
                labels.maxOf { measurer.measure(it, style, softWrap = false).size.width } + iconSpace <= textSpace

            val useFull = fitsWithIcons(readme, releases, commits)
            val rLabel = if (useFull) releases else releasesShort
            val cLabel = if (useFull) commits else commitsShort
            val icons = useFull || fitsWithIcons(readme, rLabel, cLabel)
            val textBounds = Constraints(maxWidth = (if (icons) textSpace - iconSpace else textSpace).coerceAtLeast(1))
            val textHeight = maxOf(
                measurer.measure(readme, style, maxLines = 1, constraints = textBounds).size.height,
                measurer.measure(rLabel, style, maxLines = 1, constraints = textBounds).size.height,
                measurer.measure(cLabel, style, maxLines = 1, constraints = textBounds).size.height,
            )
            val computedHeight = with(density) {
                maxOf(48.dp, (textHeight + 2 * (TabInset.roundToPx() + TabVerticalPadding.roundToPx())).toDp())
            }
            Triple(Triple(readme, rLabel, cLabel), icons, computedHeight)
        }
        val (labelsTriple, showIcons, tabHeight) = layoutMetrics
        val (readmeLabel, releaseLabel, commitLabel) = labelsTriple
        Row(
            Modifier.fillMaxWidth()
                .drawBehind {
                    val width = size.width / tabCount
                    val start = width * position.value
                    val left = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start - width
                    val inset = TabInset.toPx()
                    val thumbTopLeft = Offset(left, inset)
                    val thumbSize = Size(width, size.height - 2 * inset)
                    val corner = CornerRadius(TabThumbRadius.toPx())
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = thumbTopLeft,
                        size = thumbSize,
                        cornerRadius = corner,
                    )
                    val strokePx = io.candy.tick.ui.theme.CandyStroke.Hairline.toPx()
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
            DetailTab(
                isSelected = selected == DetailViewModel.DetailTab.README,
                icon = if (showIcons) R.drawable.ic_book_open else null,
                label = readmeLabel,
                onClick = { onSelect(DetailViewModel.DetailTab.README) },
                modifier = Modifier.weight(1f).heightIn(min = tabHeight),
            )
            DetailTab(
                isSelected = selected == DetailViewModel.DetailTab.RELEASES,
                icon = if (showIcons) R.drawable.ic_tag else null,
                label = releaseLabel,
                unread = unreadRelease,
                unreadProgress = unreadReleaseProgress,
                unreadHalo = unreadReleaseHalo,
                unreadHollow = false,
                unreadColor = scheme.primaryVariant,
                unreadStateLabel = stringResource(R.string.card_unread_release),
                onClick = { onSelect(DetailViewModel.DetailTab.RELEASES) },
                modifier = Modifier.weight(1f).heightIn(min = tabHeight),
            )
            DetailTab(
                isSelected = selected == DetailViewModel.DetailTab.COMMITS,
                icon = if (showIcons) R.drawable.ic_git_commit else null,
                label = commitLabel,
                // The thin commit line carries less visual weight than its label.
                contentOffsetX = if (showIcons) (-3).dp else 0.dp,
                unread = unreadCommit,
                unreadProgress = unreadCommitProgress,
                unreadHollow = true,
                unreadColor = scheme.onBackgroundVariant,
                unreadStateLabel = stringResource(R.string.card_unread_commit),
                onClick = { onSelect(DetailViewModel.DetailTab.COMMITS) },
                modifier = Modifier.weight(1f).heightIn(min = tabHeight),
            )
        }
    }
}

@Composable
private fun DetailTab(
    isSelected: Boolean,
    icon: Int?,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    contentOffsetX: Dp = 0.dp,
    unread: Boolean = false,
    unreadProgress: State<Float>? = null,
    unreadHalo: State<Float>? = null,
    unreadHollow: Boolean = false,
    unreadColor: Color = MiuixTheme.colorScheme.primaryVariant,
    unreadStateLabel: String? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val press = remember { Animatable(0f) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(source) {
        collectPressTint(source, press) { focused = it }
    }
    val motion = rememberMotionEnabled()
    val foreground by animateColorAsState(
        targetValue = if (isSelected) scheme.onSurface else scheme.onBackgroundVariant,
        animationSpec = if (motion) tween(io.candy.tick.ui.common.Motion.MICRO) else snap(),
        label = "detailTabFg",
    )
    // 仅在 draw 阶段读动画值（零重组）；优先复用 DetailScreen 提升的共享时钟，吸顶切换不断层
    val dotProgress = unreadProgress ?: rememberUnreadIndicatorProgress(unread, motion)
    val hasUnreadLabel = unread && unreadStateLabel != null
    // 记录居中内容行实际尺寸（仅在 draw 阶段读取，零重组；语言热切换或字号变化时自动触发重绘）
    val contentSize = remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier
            .selectable(selected = isSelected, interactionSource = source, indication = null, role = Role.Tab) {
                if (!isSelected) {
                    onClick()
                }
            }
            .semantics {
                // 不覆写 stateDescription，保留 .selectable 原生「已选中/未选中」播报；
                // 配合子 Text 去重，避免 TalkBack 重复读出两遍页签名称
                if (hasUnreadLabel) contentDescription = "$label, $unreadStateLabel"
            }
            .drawWithContent {
                drawContent()
                val p = dotProgress.value
                val h = unreadHalo?.value ?: 0f
                if (p > 0.001f || (h > 0.001f && h < 0.999f)) {
                    val baseRadius = UnreadPipRadius.toPx()
                    val minEndCenter = UnreadPipMinEndCenter.toPx()
                    val minTopCenter = UnreadPipMinTopCenter.toPx()
                    val measured = contentSize.value
                    val contentW = measured.width.toFloat()
                    val contentH = measured.height.toFloat()
                    val offsetPx = contentOffsetX.toPx()
                    val rowCenterX = if (layoutDirection == LayoutDirection.Ltr) {
                        size.width / 2f + offsetPx
                    } else {
                        size.width / 2f - offsetPx
                    }
                    val rowCenterY = size.height / 2f
                    val baseCx = if (contentW > 0f) {
                        val gap = UnreadPipGap.toPx()
                        if (layoutDirection == LayoutDirection.Ltr) {
                            (rowCenterX + contentW / 2f + gap + baseRadius).coerceAtMost(size.width - minEndCenter)
                        } else {
                            (rowCenterX - contentW / 2f - gap - baseRadius).coerceAtLeast(minEndCenter)
                        }
                    } else {
                        if (layoutDirection == LayoutDirection.Ltr) size.width - minEndCenter else minEndCenter
                    }
                    val baseCy = if (contentH > 0f) {
                        val rowTop = (size.height - contentH) / 2f
                        (rowTop + UnreadPipShoulderOffset.toPx()).coerceAtLeast(minTopCenter)
                    } else {
                        minTopCenter
                    }
                    val pressAmount = press.value
                    val pressScale = if (motion) 1f - 0.035f * pressAmount else 1f
                    val pressAlpha = if (motion) 1f else 1f - 0.12f * pressAmount
                    val center = Offset(
                        x = rowCenterX + (baseCx - rowCenterX) * pressScale,
                        y = rowCenterY + (baseCy - rowCenterY) * pressScale,
                    )
                    if (h > 0.001f && h < 0.999f) {
                        val haloRadius = baseRadius * (0.9f + 1.7f * h) * pressScale
                        val haloAlpha = unreadColor.alpha * 0.65f * (1f - h) * pressAlpha
                        drawCircle(
                            color = unreadColor.copy(alpha = haloAlpha),
                            radius = haloRadius,
                            center = center,
                            style = Stroke(width = UnreadPipStroke.toPx() * pressScale),
                        )
                    }
                    if (p > 0.001f) {
                        val radius = baseRadius * p * pressScale
                        val tint = unreadColor.copy(alpha = unreadColor.alpha * p * pressAlpha)
                        if (unreadHollow) {
                            val strokePx = UnreadPipStroke.toPx() * p * pressScale
                            val strokeRadius = (radius - strokePx / 2f).coerceAtLeast(0f)
                            if (strokeRadius > 0f) {
                                drawCircle(
                                    color = tint,
                                    radius = strokeRadius,
                                    center = center,
                                    style = Stroke(width = strokePx),
                                )
                            }
                        } else {
                            drawCircle(
                                color = tint,
                                radius = radius,
                                center = center,
                            )
                        }
                    }
                }
            }
            .padding(vertical = TabInset)
            .then(
                if (focused && androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Keyboard) {
                    Modifier.border(io.candy.tick.ui.theme.CandyStroke.Focus, scheme.primaryVariant, TabThumbShape)
                } else Modifier,
            )
            .padding(horizontal = TabHorizontalPadding, vertical = TabVerticalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .onSizeChanged { contentSize.value = it }
                .offset(x = contentOffsetX)
                .graphicsLayer {
                    val amount = press.value
                    scaleX = if (motion) 1f - 0.035f * amount else 1f
                    scaleY = scaleX
                    alpha = if (motion) 1f else 1f - 0.12f * amount
                },
            horizontalArrangement = Arrangement.spacedBy(TabIconGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Exclude the vectors' transparent side bearings from the centered icon/label group.
            if (icon != null) Box(Modifier.size(width = TabIconWidth, height = 16.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = ImageVector.vectorResource(icon),
                    contentDescription = null,
                    modifier = Modifier.requiredSize(16.dp),
                    tint = foreground,
                )
            }
            Text(
                text = label,
                color = foreground,
                style = MiuixTheme.textStyles.body2.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = if (hasUnreadLabel) Modifier.clearAndSetSemantics {} else Modifier,
            )
        }
    }
}
