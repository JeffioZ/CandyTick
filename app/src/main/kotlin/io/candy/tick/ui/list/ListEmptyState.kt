package io.candy.tick.ui.list

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.CandyBrandMark
import io.candy.tick.ui.common.CompactTextAction
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.OpticalCenterLineHeightStyle
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页空态：节拍环徽章 + 「添加第一个仓库」主 CTA + 无下划线轻图标「导入已有订阅」次级入口。
 *
 * 光学居中（上 1 : 下 1.22，内容中心落在约 45%）：由外层传入 `heightIn(min = ...)`，
 * 在 `verticalScroll` 无限高度约束下仍能精确按比例分配剩余留白；横屏或大字体溢出时自动回退
 * 为 16dp 最小上下留白并允许完整滚动，避免裁切。
 */
@Composable
internal fun EmptyState(onAdd: () -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CadenceEchoMark(accent = scheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.empty_title),
                    style = MiuixTheme.textStyles.title2.copy(lineBreak = LineBreak.Heading),
                    color = scheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.empty_subtitle),
                    style = MiuixTheme.textStyles.body2.copy(lineBreak = LineBreak.Heading),
                    color = scheme.onBackgroundVariant,
                    // 居中换行：窄屏两行时避免「孤字挂左」的失衡断行
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(22.dp))
                PrimaryButton(
                    text = stringResource(R.string.empty_cta),
                    leadingIcon = R.drawable.ic_add,
                    onClick = onAdd,
                )
                // 次级应用内入口（去网页下划线、配 16dp 导入图标）：48dp 热区与主按钮保留 10dp 明确净距
                Spacer(Modifier.height(10.dp))
                CompactTextAction(
                    onClick = onImport,
                    alignment = Alignment.Center,
                    spacing = 6.dp,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_import),
                        contentDescription = null,
                        tint = scheme.primaryVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.empty_import),
                        style = MiuixTheme.textStyles.headline2.copy(
                            lineHeightStyle = OpticalCenterLineHeightStyle,
                        ),
                        color = scheme.primaryVariant,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val minVerticalPad = 16.dp.roundToPx()
        val placeable = measurables.first().measure(constraints.copy(minHeight = 0))
        val minRequiredHeight = placeable.height + minVerticalPad * 2
        val totalHeight = maxOf(constraints.minHeight, minRequiredHeight)
        val topY = if (totalHeight > minRequiredHeight) {
            ((totalHeight - placeable.height) * (1f / 2.22f)).roundToInt().coerceAtLeast(minVerticalPad)
        } else {
            minVerticalPad
        }
        val layoutWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
        layout(layoutWidth, totalHeight) {
            placeable.placeRelative(x = (layoutWidth - placeable.width) / 2, y = topY)
        }
    }
}

/** 极简节拍环空态图形：L1 实底圆徽 + 0.5dp 描边 + CandyBrandMark + 两圈克制扩散脉冲环（遵循低动效偏好） */
@Composable
private fun CadenceEchoMark(accent: Color) {
    val scheme = MiuixTheme.colorScheme
    val animationsOn = rememberMotionEnabled()
    val phase = if (animationsOn) {
        rememberInfiniteTransition(label = "echoPing").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 2600, easing = LinearEasing)),
            label = "echoPingProgress",
        )
    } else null
    Box(
        modifier = Modifier
            .size(108.dp)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(108.dp)) {
            val center = this.center
            val progress = phase?.value
            repeat(2) { ring ->
                val p = if (progress != null) {
                    (progress + ring * 0.5f) % 1f
                } else {
                    if (ring == 0) 0.28f else 0.66f
                }
                val easeOut = 1f - (1f - p) * (1f - p)
                val fadeIn = (p / 0.15f).coerceIn(0f, 1f)
                val fadeOut = (1f - ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)).let { it * it }
                val alpha = fadeIn * fadeOut * 0.24f
                if (alpha > 0.002f) {
                    drawCircle(
                        color = accent.copy(alpha = alpha),
                        radius = (32f + 21f * easeOut).dp.toPx(),
                        center = center,
                        style = Stroke(width = (1.1f - 0.35f * easeOut).dp.toPx()),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainer, CircleShape)
                .border(CandyStroke.Hairline, scheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // 品牌弧线缺口位于物理右上（-45°），轻微正向绝对偏移抵消正圆参照框内的视觉偏左下（不随 RTL 翻转）
            CandyBrandMark(
                size = 34.dp,
                ringColor = scheme.primary,
                modifier = Modifier.absoluteOffset(x = 0.7.dp, y = (-0.5).dp),
            )
        }
    }
}

/** 非六大 OEM 新装默认隐藏「商店」Tab 时，首页空态底部安静呈现的 L1 发现卡，避免把次级链接挤进主轴。 */
@Composable
internal fun StoreDiscoveryCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    io.candy.tick.ui.common.PressableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .squircleBackground(
                        color = scheme.surfaceContainerHigh,
                        cornerRadius = io.candy.tick.ui.theme.CandyRadius.Inner,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_package),
                    contentDescription = null,
                    tint = scheme.primaryVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.store_settings_title),
                    style = MiuixTheme.textStyles.headline2,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.empty_store_card_desc),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = scheme.onSurfaceContainerVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
