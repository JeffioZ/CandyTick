package io.candy.tick.ui.theme

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全局间距网格（4dp 基准，对齐 DESIGN.md §6.4）。
 */
object CandySpacing {
    val Xxs: Dp = 4.dp
    val Xs: Dp = 6.dp
    val Sm: Dp = 8.dp
    val Md: Dp = 12.dp
    val Lg: Dp = 16.dp
    val Xl: Dp = 20.dp
    val Xxl: Dp = 24.dp

    val ScreenHorizontal: Dp = 16.dp
    val CardGap: Dp = 10.dp
    val CardPadding: Dp = 16.dp
    val SectionGap: Dp = 20.dp
}

/**
 * 全局圆角阶梯（实底几何秩序，对齐 DESIGN.md §6.4）。
 */
object CandyRadius {
    val Sheet: Dp = 20.dp
    val Card: Dp = 16.dp
    val Control: Dp = 12.dp
    val Inner: Dp = 10.dp
    val Compact: Dp = 8.dp
    val Badge: Dp = 6.dp
    val Pill: Dp = 999.dp
}

/**
 * 全局描边宽度（极细描边替代厚重投影，对齐 DESIGN.md §1.2 & §2.3）。
 */
object CandyStroke {
    val Hairline: Dp = 0.5.dp
    val Focus: Dp = 1.5.dp
}

/**
 * 四大固定语义色（Success / Warning / Error / Info）：
 * 即使开启 Android 12+ 动态取色（Monet），语义色仍保持高辨识度不随壁纸漂移（DESIGN.md §2.4）。
 */
@Immutable
data class CandySemanticColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val info: Color,
    val infoContainer: Color,
)

val LightCandySemanticColors = CandySemanticColors(
    success = LightSuccess,
    successContainer = LightSuccessContainer,
    warning = LightWarning,
    warningContainer = LightWarningContainer,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    info = LightInfo,
    infoContainer = LightInfoContainer,
)

val DarkCandySemanticColors = CandySemanticColors(
    success = DarkSuccess,
    successContainer = DarkSuccessContainer,
    warning = DarkWarning,
    warningContainer = DarkWarningContainer,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    info = DarkInfo,
    infoContainer = DarkInfoContainer,
)

val LocalCandySemanticColors = staticCompositionLocalOf { LightCandySemanticColors }

/**
 * 统一 L1 实底卡片容器：L1 `surfaceContainer` 实底 + `0.5dp` `outline` 极细描边 + `16dp` 圆角。
 * 不修改 miuix-ui 内部源码，在应用层统一收口实底层级质感（DESIGN.md §6.5）。
 */
@Composable
fun CandyCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CandyRadius.Card,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    containerColor: Color = MiuixTheme.colorScheme.surfaceContainer,
    contentColor: Color = MiuixTheme.colorScheme.onSurfaceContainer,
    borderColor: Color = MiuixTheme.colorScheme.outline,
    content: @Composable ColumnScope.() -> Unit,
) {
    val squircle = isSquircleEnabled()
    Card(
        modifier = modifier.drawWithCache {
            val widthPx = CandyStroke.Hairline.toPx()
            val innerWidth = size.width - widthPx
            val innerHeight = size.height - widthPx
            val path = if (widthPx > 0f && innerWidth > 0f && innerHeight > 0f) {
                Path().apply {
                    addSquircleRect(
                        width = innerWidth,
                        height = innerHeight,
                        cornerRadius = (cornerRadius.toPx() - widthPx / 2f).coerceAtLeast(0f),
                        squircleEnabled = squircle,
                    )
                }
            } else {
                null
            }
            onDrawWithContent {
                drawContent()
                if (path != null) {
                    translate(widthPx / 2f, widthPx / 2f) {
                        drawPath(path, borderColor, style = Stroke(widthPx))
                    }
                }
            }
        },
        cornerRadius = cornerRadius,
        insideMargin = insideMargin,
        colors = CardDefaults.defaultColors(
            color = containerColor,
            contentColor = contentColor,
        ),
        content = content,
    )
}
