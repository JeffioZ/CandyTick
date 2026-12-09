package io.candy.tick.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.theme.LocalDarkTheme

/**
 * 本机应用图标统一渲染：加 0.5dp 极轻透明中性描边（浅色 Black 6%、深色 White 7%），
 * 让同底白/黑图标有克制轮廓，同时彩色图标几乎无感且不泛白，Monet 模式下也零串色。
 */
@Composable
fun AppIconImage(
    bitmap: ImageBitmap,
    size: Dp,
    corner: Dp,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (LocalDarkTheme.current) {
        Color.White.copy(alpha = 0.07f)
    } else {
        Color.Black.copy(alpha = 0.06f)
    }
    Image(
        bitmap = bitmap,
        contentDescription = null,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .border(
                io.candy.tick.ui.theme.CandyStroke.Hairline,
                borderColor,
                RoundedCornerShape(corner),
            ),
    )
}
