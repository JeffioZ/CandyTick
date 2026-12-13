package io.candy.tick.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip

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
