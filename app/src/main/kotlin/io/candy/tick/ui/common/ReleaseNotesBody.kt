package io.candy.tick.ui.common

import android.net.Uri
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R

/** 展开的发行记录与自身更新弹窗共用正文排版、链接语义及完整日志入口。 */
@Composable
internal fun ReleaseNotesBody(
    markdown: String,
    repoSlug: String?,
    repoUrl: String,
    tag: String,
    maxHeight: Dp?,
    spaceAfter: Dp,
    showSource: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    scrollState: ScrollState = rememberScrollState(),
    showScrollBar: Boolean = false,
    fadeColor: Color = Color.Unspecified,
) {
    val uriHandler = rememberExternalUriHandler()
    val layoutDirection = LocalLayoutDirection.current
    val effectivePadding = if (maxHeight != null && showScrollBar) {
        PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            top = contentPadding.calculateTopPadding(),
            end = maxOf(contentPadding.calculateEndPadding(layoutDirection), 18.dp),
            bottom = contentPadding.calculateBottomPadding(),
        )
    } else {
        contentPadding
    }
    Column {
        val markdownContent: @Composable () -> Unit = {
            CandyMarkdown(
                markdown = markdown,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(effectivePadding),
                enableSelection = true,
                compact = true,
                onLinkClick = { url ->
                    val trimmed = url.trim()
                    if (trimmed.startsWith("https://", ignoreCase = true) ||
                        trimmed.startsWith("http://", ignoreCase = true) ||
                        trimmed.startsWith("mailto:", ignoreCase = true)
                    ) {
                        uriHandler.openUri(trimmed)
                    } else if (trimmed.startsWith("/") && repoSlug != null) {
                        uriHandler.openUri("https://github.com$trimmed")
                    }
                },
            )
        }

        if (maxHeight == null) {
            markdownContent()
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .then(
                        if (showScrollBar) {
                            Modifier.candyScrollBar(
                                state = scrollState,
                                trackPadding = PaddingValues(vertical = 8.dp),
                            )
                        } else Modifier,
                    )
                    .then(
                        if (fadeColor != Color.Unspecified) {
                            Modifier.drawWithContent {
                                drawContent()
                                val maxVal = scrollState.maxValue
                                if (maxVal == Int.MAX_VALUE || maxVal <= 0) return@drawWithContent
                                val remaining = (maxVal - scrollState.value).toFloat()
                                val strength = (remaining / 24.dp.toPx()).coerceIn(0f, 1f)
                                if (strength > 0.001f) {
                                    val featherPx = 20.dp.toPx().coerceAtMost(size.height)
                                    val startY = size.height - featherPx
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, fadeColor.copy(alpha = strength)),
                                            startY = startY,
                                            endY = size.height,
                                        ),
                                        topLeft = Offset(0f, startY),
                                        size = Size(size.width, featherPx),
                                    )
                                }
                            }
                        } else Modifier,
                    ),
            ) {
                Box(modifier = Modifier.fillMaxWidth().verticalScroll(scrollState)) {
                    markdownContent()
                }
            }
        }
        if (showSource) {
            LinkText(
                text = stringResource(R.string.release_view_on_github),
                modifier = Modifier.padding(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                ),
                showIcon = true,
                alignInk = true,
                spaceAfter = spaceAfter,
                onClick = { uriHandler.openUri("$repoUrl/releases/tag/${Uri.encode(tag)}") },
            )
        }
    }
}
