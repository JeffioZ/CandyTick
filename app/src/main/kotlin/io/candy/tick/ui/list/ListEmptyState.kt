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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.CandyBrandMark
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.theme.CandyStroke
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 首页空态：插画 + 「添加第一个仓库」CTA + 弱化的导入入口（引导只在空态） */
@Composable
internal fun EmptyState(onAdd: () -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
            .background(scheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 光学居中：上 1 : 下 1.22（下方留白稍多）——整块中心落在内容区约 45%，
        // 空态设计的通用光学中心（几何居中略偏上），按比例恒定、不随屏幕长短漂移。
        // 注：上方 spacer 权重越大内容越靠下（此前几轮方向调反的教训）
        Spacer(Modifier.weight(1f))
        CadenceEchoMark(accent = scheme.primary)
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.empty_title),
            style = MiuixTheme.textStyles.title2.copy(lineBreak = LineBreak.Heading),
            color = scheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.empty_subtitle),
            style = MiuixTheme.textStyles.body2,
            color = scheme.onBackgroundVariant,
            // 居中换行：窄屏两行时避免「孤字挂左」的失衡断行
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        PrimaryButton(
            text = stringResource(R.string.empty_cta),
            leadingIcon = R.drawable.ic_add,
            onClick = onAdd,
        )
        // 弱化的次级入口（CTA 之下、同色系次级文字）：主行动仍是「添加第一个仓库」
        // LinkText 自带 48dp 热区（文字上方约 11dp），配 4dp 间隔后与主按钮净距约 15dp
        Spacer(Modifier.height(4.dp))
        io.candy.tick.ui.common.LinkText(
            text = stringResource(R.string.empty_import),
            onClick = onImport,
            alignment = Alignment.Center,
        )
        Spacer(Modifier.weight(1.22f))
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
            .size(136.dp)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(136.dp)) {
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
                        radius = (32f + 34f * easeOut).dp.toPx(),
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
            CandyBrandMark(
                size = 34.dp,
                ringColor = scheme.primary,
            )
        }
    }
}
