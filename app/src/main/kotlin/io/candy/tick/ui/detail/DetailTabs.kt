package io.candy.tick.ui.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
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

@Composable
internal fun DetailTabs(
    selected: DetailViewModel.DetailTab,
    position: State<Float>,
    onSelect: (DetailViewModel.DetailTab) -> Unit,
    modifier: Modifier = Modifier,
    unreadRelease: Boolean = false,
    unreadCommit: Boolean = false,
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
                unreadColor = scheme.onSurfaceSecondary,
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
    // 仅在 draw 阶段读动画值（零重组），不占文字排版宽度，未读消退时图标与标签零位移
    val dotProgress = animateFloatAsState(
        targetValue = if (unread) 1f else 0f,
        animationSpec = if (motion) {
            tween(io.candy.tick.ui.common.Motion.MICRO, easing = io.candy.tick.ui.common.Motion.Decelerate)
        } else {
            snap()
        },
        label = "detailTabUnread",
    )
    Box(
        modifier
            .selectable(selected = isSelected, interactionSource = source, indication = null, role = Role.Tab) {
                if (!isSelected) {
                    onClick()
                }
            }
            .semantics {
                // 不覆写 stateDescription，保留 .selectable 原生「已选中/未选中」播报
                if (unread && unreadStateLabel != null) contentDescription = "$label, $unreadStateLabel"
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
                .offset(x = contentOffsetX)
                .graphicsLayer {
                    val amount = press.value
                    scaleX = if (motion) 1f - 0.035f * amount else 1f
                    scaleY = scaleX
                    alpha = if (motion) 1f else 1f - 0.12f * amount
                }
                .drawWithContent {
                    drawContent()
                    val p = dotProgress.value
                    if (p > 0.001f) {
                        val radius = 2.25.dp.toPx() * (0.4f + 0.6f * p)
                        val gap = 1.dp.toPx()
                        val cx = if (layoutDirection == LayoutDirection.Ltr) {
                            size.width + gap + radius
                        } else {
                            -gap - radius
                        }
                        val cy = 1.dp.toPx() + radius
                        drawCircle(
                            color = unreadColor.copy(alpha = unreadColor.alpha * p),
                            radius = radius,
                            center = Offset(cx, cy),
                        )
                    }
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
            )
        }
    }
}
