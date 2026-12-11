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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.MonoCodeBlockStyle
import io.candy.tick.util.ReleaseNotes
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    showPreviewLink: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    scrollState: ScrollState = rememberScrollState(),
    showScrollBar: Boolean = false,
    fadeColor: Color = Color.Unspecified,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val notes = remember(markdown, repoSlug, scheme.primaryVariant, scheme.onBackgroundVariant) {
        ReleaseNotes.annotated(
            md = markdown,
            linkColor = scheme.primaryVariant,
            repoSlug = repoSlug,
            codeBlockStyle = MonoCodeBlockStyle,
            mutedColor = scheme.onBackgroundVariant,
        )
    }
    val inlineCodeRanges = remember(notes) {
        notes.getStringAnnotations(ReleaseNotes.INLINE_CODE_TAG, 0, notes.length)
    }
    val codePillColor = scheme.onSurface.copy(alpha = if (dark) 0.11f else 0.065f)
    var textLayout by remember(notes) { mutableStateOf<TextLayoutResult?>(null) }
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
        CompositionLocalProvider(LocalUriHandler provides uriHandler) {
            val textContent: @Composable () -> Unit = {
                BasicText(
                    text = notes,
                    style = MiuixTheme.textStyles.paragraph.copy(color = scheme.onBackground),
                    onTextLayout = { textLayout = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(effectivePadding)
                        .drawBehind {
                            val layout = textLayout ?: return@drawBehind
                            if (inlineCodeRanges.isEmpty()) return@drawBehind
                            val padX = 2.dp.toPx()
                            val corner = CornerRadius(4.dp.toPx())
                            val maxTextLen = layout.layoutInput.text.length
                            for (range in inlineCodeRanges) {
                                val start = range.start.coerceIn(0, maxTextLen)
                                val end = range.end.coerceIn(start, maxTextLen)
                                if (start >= end) continue
                                val firstLine = layout.getLineForOffset(start)
                                val lastLine = layout.getLineForOffset(end - 1)
                                for (line in firstLine..lastLine) {
                                    val segStart = if (line == firstLine) start else layout.getLineStart(line)
                                    val segEnd = if (line == lastLine) end else layout.getLineEnd(line, visibleEnd = true)
                                    if (segStart >= segEnd) continue
                                    val firstBox = layout.getBoundingBox(segStart)
                                    val lastBox = layout.getBoundingBox(segEnd - 1)
                                    val left = (minOf(firstBox.left, lastBox.left) - padX).coerceAtLeast(0f)
                                    val right = (maxOf(firstBox.right, lastBox.right) + padX).coerceAtMost(size.width)
                                    val lineTop = layout.getLineTop(line)
                                    val lineBottom = layout.getLineBottom(line)
                                    val insetY = minOf(2.5.dp.toPx(), (lineBottom - lineTop) * 0.14f)
                                    val top = lineTop + insetY
                                    val height = (lineBottom - lineTop - insetY * 2f).coerceAtLeast(0f)
                                    if (right > left && height > 0f) {
                                        drawRoundRect(
                                            color = codePillColor,
                                            topLeft = Offset(left, top),
                                            size = Size(right - left, height),
                                            cornerRadius = corner,
                                        )
                                    }
                                }
                            }
                        },
                )
            }

            if (maxHeight == null) {
                textContent()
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
                        textContent()
                    }
                }
            }
        }
        if (showSource || (showPreviewLink && ReleaseNotes.isPreview(markdown))) {
            // 图标与正文左缘对齐（墨迹块的内衬用负偏移抵消）；按下时色块起点比正文左缘靠外 6dp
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
