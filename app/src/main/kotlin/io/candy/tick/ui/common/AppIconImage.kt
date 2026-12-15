package io.candy.tick.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 全站 App 图标 3 档几何规范（严格 1:4 Squircle 比例，L 档对齐 IconDecodeCeiling = 48dp 零拉伸）。 */
object AppIconSpec {
    val CardSize = 48.dp
    val CardCorner = 12.dp
    val CompactSize = 36.dp
    val CompactCorner = 9.dp
    val InlineSize = 22.dp
    val InlineCorner = 6.dp
}

/**
 * 本机应用图标统一渲染：miuix 平滑圆角（Squircle）+ 顶层 0.5dp 极轻透明中性描边（浅色 Black 8%、深色 White 10%），
 * 描边置于独立前景层确保始终盖在位图之上，让同底白/黑图标有克制轮廓，同时彩色图标几乎无感且不泛白，Monet 模式下也零串色。
 */
@Composable
fun AppIconImage(
    bitmap: ImageBitmap,
    size: Dp,
    corner: Dp,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (LocalDarkTheme.current) {
        Color.White.copy(alpha = 0.10f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    Box(
        modifier = modifier
            .size(size)
            .squircleClip(corner),
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .squircleBorder(
                    width = io.candy.tick.ui.theme.CandyStroke.Hairline,
                    color = borderColor,
                    cornerRadius = corner,
                ),
        )
    }
}

/**
 * 全站统一的本机应用图标槽位：
 * - 异步解码中（result == null）：静默保持 surfaceContainerHigh 占位，绝不闪现兜底图标；
 * - 热缓存命中：0ms 直显；异步到达：150ms Decelerate 轻淡入（尊重系统减弱动效）；
 * - 确认已卸载/无图标（result.bitmap == null）：按需展示 ic_package 兜底图标。
 */
@Composable
fun AppIconSlot(
    packageName: String?,
    size: Dp = AppIconSpec.CardSize,
    corner: Dp = AppIconSpec.CardCorner,
    refreshKey: Any? = null,
    showFallbackGlyph: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val result = rememberAppIconResult(packageName, refreshKey = refreshKey)
    val initialResolved = remember(packageName, refreshKey) { result?.bitmap != null }
    val iconAlpha = remember(packageName, refreshKey) { Animatable(if (initialResolved) 1f else 0f) }
    val bitmap = result?.bitmap
    LaunchedEffect(iconAlpha, bitmap, motion) {
        if (bitmap != null) {
            if (iconAlpha.value < 1f) {
                if (motion) {
                    iconAlpha.animateTo(1f, tween(Motion.MICRO, easing = Motion.Decelerate))
                } else {
                    iconAlpha.snapTo(1f)
                }
            }
        } else {
            iconAlpha.snapTo(0f)
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = corner),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null -> AppIconImage(
                bitmap = bitmap,
                size = size,
                corner = corner,
                modifier = Modifier.graphicsLayer { alpha = iconAlpha.value },
            )
            result != null && showFallbackGlyph -> Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_package),
                contentDescription = null,
                tint = scheme.onSurfaceContainerVariant,
                modifier = Modifier.size(size * 0.46f),
            )
        }
    }
}
