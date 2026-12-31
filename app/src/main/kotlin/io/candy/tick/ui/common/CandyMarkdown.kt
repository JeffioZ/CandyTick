package io.candy.tick.ui.common

import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import android.graphics.Rect as AndroidRect
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.size.Dimension
import coil3.size.Precision
import coil3.size.Scale
import coil3.svg.SvgDecoder
import com.mikepenz.markdown.coil3.Coil3ImageTransformerImpl
import com.mikepenz.markdown.compose.Markdown
import com.mikepenz.markdown.compose.MarkdownElement
import com.mikepenz.markdown.compose.MarkdownSuccess
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownHeader
import com.mikepenz.markdown.compose.elements.MarkdownTableBasicText
import com.mikepenz.markdown.compose.extendedspans.ExtendedSpans
import com.mikepenz.markdown.compose.extendedspans.RoundedCornerSpanPainter
import com.mikepenz.markdown.model.DefaultMarkdownColors
import com.mikepenz.markdown.model.DefaultMarkdownTypography
import com.mikepenz.markdown.model.ImageData
import com.mikepenz.markdown.model.ImageTransformer
import com.mikepenz.markdown.model.ImageWidth
import com.mikepenz.markdown.model.PlaceholderConfig
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.markdownAlertColors
import com.mikepenz.markdown.model.markdownAnimations
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownDimens
import com.mikepenz.markdown.model.markdownExtendedSpans
import com.mikepenz.markdown.model.markdownPadding
import com.mikepenz.markdown.model.parseMarkdown
import io.candy.tick.R
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.MonoCodeBlockStyle
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.util.GitHubMarkdownNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import okio.Path.Companion.toOkioPath
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val NoOpAnimateTextSize: Modifier.() -> Modifier = { this }

private data class ParsedDocKey(
    val markdown: String,
    val isDark: Boolean,
    val cacheScope: String,
    val alreadyNormalized: Boolean = false,
)

/** 进程级已解析 Markdown State 缓存：跨 Tab 切回或再次进入同一仓库 0ms 复用 */
private val parsedStateCache = LruCache<ParsedDocKey, State>(24)

/** 按屏幕物理 DPI 光栅化 SVG：配合各分支的 density 像素尺寸解码，既保持 3x 高分屏锐利清晰，又避免 Picture 直绘与 Compose Alignment 坐标系错位 */
private val DensitySvgDecoderFactory = SvgDecoder.Factory(
    useViewBoundsAsIntrinsicSize = true,
    renderToBitmap = true,
    scaleToDensity = true,
)

private val embeddedSvgImageTagRegex = Regex(
    """<image\b([^>]*?)(?:xlink:)?href\s*=\s*["']data:image/svg\+xml;base64,([^"']+)["']([^>]*?)/?>""",
    RegexOption.IGNORE_CASE,
)
private val svgOpenTagRegex = Regex("""<svg\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val svgGeomAttrRegex = Regex("""\b(x|y|width|height)\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
private val xmlDeclRegex = Regex("""<\?xml[^>]*\?>""", RegexOption.IGNORE_CASE)

/**
 * AndroidSVG 不支持 `<image href="data:image/svg+xml;base64,..."/>`（Shields.io 的 `?logo=` 图标写法），
 * 会把左侧图标留成一块空白。将其解码并内联为标准嵌套 `<svg x y width height ...>`，即可原生清晰渲染。
 */
internal fun inlineEmbeddedSvgImages(svgText: String): String {
    if ("data:image/svg+xml;base64," !in svgText) return svgText
    return embeddedSvgImageTagRegex.replace(svgText) { m ->
        val outerAttrs = "${m.groupValues[1]} ${m.groupValues[3]}"
        val b64 = m.groupValues[2].trim()
        val decoded = runCatching {
            android.util.Base64.decode(b64, android.util.Base64.DEFAULT).toString(Charsets.UTF_8)
        }.getOrNull() ?: return@replace m.value
        val innerMatch = svgOpenTagRegex.find(decoded) ?: return@replace m.value
        val geom = LinkedHashMap<String, String>()
        for (am in svgGeomAttrRegex.findAll(outerAttrs)) {
            geom[am.groupValues[1].lowercase()] = am.groupValues[2]
        }
        val cleanedInnerAttrs = svgGeomAttrRegex.replace(innerMatch.groupValues[1], "").trim()
        val geomStr = geom.entries.joinToString(" ") { (k, v) -> """$k="$v"""" }
        val mergedOpen = buildString {
            append("<svg")
            if (geomStr.isNotEmpty()) append(' ').append(geomStr)
            if (cleanedInnerAttrs.isNotEmpty()) append(' ').append(cleanedInnerAttrs)
            append('>')
        }
        decoded.replaceRange(innerMatch.range, mergedOpen)
            .replace(xmlDeclRegex, "")
            .trim()
    }
}

private val InlineSvgLogoDecoderFactory = Decoder.Factory { result, options, imageLoader ->
    DensitySvgDecoderFactory.create(result, options, imageLoader) ?: return@Factory null
    Decoder {
        val rawBytes = result.source.source().use { it.readByteArray() }
        val text = rawBytes.toString(Charsets.UTF_8)
        val finalBytes = if ("data:image/svg+xml;base64," in text) {
            inlineEmbeddedSvgImages(text).toByteArray(Charsets.UTF_8)
        } else {
            rawBytes
        }
        val memSource = ImageSource(
            source = okio.Buffer().write(finalBytes),
            fileSystem = options.fileSystem,
        )
        SvgDecoder(
            source = memSource,
            options = options,
            useViewBoundsAsIntrinsicSize = true,
            renderToBitmap = true,
            scaleToDensity = true,
        ).decode()
    }
}

internal fun clearMarkdownParsedStateCache() {
    parsedStateCache.evictAll()
}

@Volatile
private var markdownImageLoader: ImageLoader? = null

internal fun trimMarkdownImageMemoryCache(level: Int = android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
    val mem = markdownImageLoader?.memoryCache ?: return
    if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
        mem.clear()
    } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
        mem.trimToSize(mem.maxSize / 2)
    }
}

/**
 * 若 Coil ImageLoader 已在进程内初始化，则走官方 API 安全清空内存与磁盘缓存（避免直接删文件破坏存活中的 DiskLruCache journal），
 * 并返回清理前磁盘缓存体积；若尚未初始化则返回 null，交由 CacheManager 直接清理目录。
 */
internal fun clearLiveMarkdownImageCache(): Long? {
    val loader = markdownImageLoader ?: return null
    loader.memoryCache?.clear()
    val disk = loader.diskCache ?: return 0L
    val before = runCatching { disk.size }.getOrDefault(0L)
    return if (runCatching { disk.clear() }.isSuccess) before else 0L
}

internal fun getMarkdownImageLoader(
    context: android.content.Context,
    sharedHttp: okhttp3.OkHttpClient? = null,
): ImageLoader =
    markdownImageLoader ?: synchronized(CandyImageTransformer) {
        val appContext = context.applicationContext
        val resolvedHttp = sharedHttp
            ?: (appContext as? io.candy.tick.CandyTickApp)?.container?.imageHttpClient
        markdownImageLoader ?: ImageLoader.Builder(appContext)
            .components {
                if (resolvedHttp != null) {
                    add(OkHttpNetworkFetcherFactory(callFactory = { resolvedHttp }))
                }
                add(InlineSvgLogoDecoderFactory)
                // minSdk = 29，Android 原生 ImageDecoder 同时支持 GIF 与动态 WebP 播放
                add(AnimatedImageDecoder.Factory())
            }
            .memoryCache {
                coil3.memory.MemoryCache.Builder()
                    .maxSizePercent(appContext, 0.18)
                    .build()
            }
            .diskCache {
                // 显式对齐 CacheManager 管理的 cache/image_cache 目录，并设定 80 MiB 磁盘上限
                DiskCache.Builder()
                    .directory(appContext.cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizeBytes(80L * 1024L * 1024L)
                    .build()
            }
            .build()
            .also { markdownImageLoader = it }
    }

internal fun isLikelyBadgeSvgUrl(url: String): Boolean {
    val lower = url.lowercase()
    val path = lower.substringBefore('?').substringBefore('#')
    return "img.shields.io" in lower ||
        "badgen.net" in lower ||
        "badges.crowdin.net" in lower ||
        "badge.fury.io" in lower ||
        "trendshift.io/api/badge" in lower ||
        "upstar.dev/badge" in lower ||
        path.endsWith("/badge.svg") ||
        (path.endsWith(".svg") && ("/actions/workflows/" in path || "/badges/" in path))
}

internal fun isFullWidthSvgChartUrl(url: String): Boolean {
    val lower = url.lowercase()
    return "star-history.com/" in lower || "hosted.weblate.org/widget" in lower
}

internal fun isLikelySvgUrl(url: String): Boolean {
    val lower = url.lowercase()
    val path = lower.substringBefore('?').substringBefore('#')
    return path.endsWith(".svg") ||
        isLikelyBadgeSvgUrl(lower) ||
        isFullWidthSvgChartUrl(lower)
}

private val widthHintRegex = Regex("""[#&]ct-w=(\d+)""")
private val heightHintRegex = Regex("""[#&]ct-h=(\d+)""")
private val widthPctHintRegex = Regex("""[#&]ct-wp=(\d+)""")

internal fun parseWidthHintDp(url: String): Float? =
    widthHintRegex.find(url)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.takeIf { it in 8f..1200f }

internal fun parseHeightHintDp(url: String): Float? =
    heightHintRegex.find(url)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.takeIf { it in 8f..1200f }

internal fun parseWidthPctHint(url: String): Float? =
    widthPctHintRegex.find(url)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.takeIf { it in 10f..94f }

internal fun isAllowedImageUrl(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) ||
        url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("data:image/", ignoreCase = true)

private data class MarkdownImageTapHandler(
    val nonImageLinkedUrls: Set<String>,
    val onImageClick: (url: String, alt: String) -> Unit,
)

private val LocalMarkdownImageTap = androidx.compose.runtime.compositionLocalOf<MarkdownImageTapHandler?> { null }

private val linkedImageRegex = Regex(
    """\[!\[([^\]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)]\(([^)\s]+)(?:\s+"[^"]*")?\)""",
)

private fun collectNonImageLinkedUrls(markdown: String): Set<String> {
    if ("[![" !in markdown) return emptySet()
    val set = HashSet<String>()
    for (m in linkedImageRegex.findAll(markdown)) {
        val imgUrl = m.groupValues[2].trim()
        val href = m.groupValues[3].trim()
        if (imgUrl.isNotEmpty() && !isDirectImageLinkUrl(href)) {
            set += imgUrl
            set += stripCandyImageHints(imgUrl)
        }
    }
    return set
}

private object CandyImageTransformer : ImageTransformer {
    @Composable
    override fun transform(link: String): ImageData {
        val context = LocalPlatformContext.current
        val sharedHttp = io.candy.tick.core.ui.LocalImageHttpClient.current
        val imageLoader = remember(context, sharedHttp) { getMarkdownImageLoader(context, sharedHttp) }
        val widthHintDp = remember(link) { parseWidthHintDp(link) }
        val heightHintDp = remember(link) { parseHeightHintDp(link) }
        val widthPctHint = remember(link) { parseWidthPctHint(link) }
        val isBadgeSvg = remember(link) { isLikelyBadgeSvgUrl(link) }
        val isChartSvg = remember(link) { isFullWidthSvgChartUrl(link) }
        val isSvg = remember(link) { isLikelySvgUrl(link) }
        val request = remember(context, link, widthHintDp, heightHintDp, isBadgeSvg, isChartSvg, isSvg) {
            val dm = context.resources.displayMetrics
            val maxWidthPx = dm.widthPixels.coerceIn(720, 1440)
            val safeLink = link.trim().takeIf(::isAllowedImageUrl)
            val builder = ImageRequest.Builder(context).data(safeLink)
            when {
                widthHintDp != null -> {
                    // 显式 <img width="96">：按 96dp * density 精确解码（3x 屏 288px），避免 1x 96px 缩成 32dp
                    val targetPx = (widthHintDp * dm.density).toInt().coerceIn(24, maxWidthPx)
                    builder
                        .size(coil3.size.Size(Dimension.Pixels(targetPx), Dimension.Undefined))
                        .scale(Scale.FIT)
                }
                heightHintDp != null -> {
                    // 显式 <img height="32">（如 Argus 语言切换 SVG、知乎++ 18px 表情）：按 height * density 精确解码
                    val targetPx = (heightHintDp * dm.density).toInt().coerceIn(24, maxWidthPx)
                    builder
                        .size(coil3.size.Size(Dimension.Undefined, Dimension.Pixels(targetPx)))
                        .scale(Scale.FIT)
                }
                isBadgeSvg -> {
                    // Shields.io / Badgen / GitHub Actions 徽章标准高度 20dp（for-the-badge 为 28dp），按 height * density 精确解码
                    val badgeHeightDp = if ("for-the-badge" in link.lowercase()) 28f else 20f
                    val badgeHeightPx = (badgeHeightDp * dm.density).toInt().coerceIn(36, 128)
                    builder
                        .size(coil3.size.Size(Dimension.Undefined, Dimension.Pixels(badgeHeightPx)))
                        .scale(Scale.FIT)
                }
                isChartSvg -> {
                    // Star History / Weblate 等整宽图表 SVG：按屏幕宽度精确解码，避免 Size.ORIGINAL 在缺省尺寸下缩得很小
                    builder
                        .size(coil3.size.Size(Dimension.Pixels(maxWidthPx), Dimension.Undefined))
                        .scale(Scale.FIT)
                }
                isSvg -> {
                    // 普通窄 SVG（如 Argus 官网按钮）：按 viewBox 原始比例解码，保留真实宽度并正确居中
                    builder.size(coil3.size.Size.ORIGINAL)
                }
                else -> {
                    // 位图（PNG/JPG/WebP/GIF）：限制最大宽度为屏幕宽度，避免 4K 截图解码 20MB 位图卡死渲染线程
                    builder
                        .size(coil3.size.Size(Dimension.Pixels(maxWidthPx), Dimension.Undefined))
                        .scale(Scale.FIT)
                        .precision(Precision.INEXACT)
                }
            }
            builder.build()
        }
        val painter = rememberAsyncImagePainter(model = request, imageLoader = imageLoader)
        val dm = context.resources.displayMetrics
        val cardInnerWidthDp = ((dm.widthPixels / dm.density) - 64f).coerceAtLeast(240f)
        val tapHandler = LocalMarkdownImageTap.current
        val clickMod = if (tapHandler != null &&
            isPreviewableMarkdownImage(link) &&
            link.trim() !in tapHandler.nonImageLinkedUrls &&
            stripCandyImageHints(link).trim() !in tapHandler.nonImageLinkedUrls
        ) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Image,
            ) {
                tapHandler.onImageClick(link, "")
            }
        } else {
            Modifier
        }
        return when {
            widthHintDp != null -> ImageData(
                painter = painter,
                modifier = Modifier.width(minOf(widthHintDp, cardInnerWidthDp).dp).then(clickMod),
                alignment = Alignment.Center,
                contentScale = ContentScale.FillWidth,
            )
            heightHintDp != null -> ImageData(
                painter = painter,
                modifier = Modifier.height(heightHintDp.dp).then(clickMod),
                alignment = Alignment.Center,
                contentScale = ContentScale.FillHeight,
            )
            widthPctHint != null -> {
                // 按卡片内宽一次性算出固定 dp 宽度：无论走 MarkdownImage（独立块）还是 InlineTextContent（行内），
                // 都精确等于 widthPctHint%，既不会二次相乘缩成 16%，也不会被 fillMaxSize 撑满 100%
                val targetW = (cardInnerWidthDp * (widthPctHint / 100f)).coerceAtLeast(24f)
                ImageData(
                    painter = painter,
                    modifier = Modifier.width(targetW.dp).then(clickMod),
                    alignment = Alignment.Center,
                    contentScale = ContentScale.FillWidth,
                )
            }
            isBadgeSvg -> ImageData(
                painter = painter,
                modifier = Modifier.fillMaxSize().padding(vertical = 2.dp),
                contentScale = ContentScale.Fit,
            )
            isChartSvg -> ImageData(
                painter = painter,
                modifier = Modifier.fillMaxWidth().then(clickMod),
                alignment = Alignment.Center,
                contentScale = ContentScale.FillWidth,
            )
            isSvg -> ImageData(
                painter = painter,
                modifier = Modifier.fillMaxSize().then(clickMod),
                alignment = Alignment.Center,
                contentScale = ContentScale.Fit,
            )
            else -> ImageData(
                painter = painter,
                modifier = Modifier.fillMaxWidth().then(clickMod),
                alignment = Alignment.Center,
                contentScale = ContentScale.Fit,
            )
        }
    }

    @Composable
    override fun intrinsicSize(painter: Painter): Size = Coil3ImageTransformerImpl.intrinsicSize(painter)

    override fun placeholderConfig(
        link: String,
        density: Density,
        containerSize: Size,
        imageWidth: ImageWidth,
        imageSize: Size,
        imageSizeChanged: ((String, Size) -> Unit)?,
    ): PlaceholderConfig {
        val containerWidthDp = if (containerSize.isSpecified && containerSize.width > 0f) {
            with(density) { containerSize.width.toDp().value }
        } else 320f
        val widthHintDp = parseWidthHintDp(link)
        val heightHintDp = parseHeightHintDp(link)
        val widthPctHint = parseWidthPctHint(link)
        val isSvg = isLikelySvgUrl(link)

        // 1) 未加载完成时：用贴近真实尺寸的占位，避免 200x200 方块把整行撑爆
        if (!imageSize.isSpecified || imageSize.width <= 0f || imageSize.height <= 0f) {
            if (widthHintDp != null) {
                val w = minOf(widthHintDp, containerWidthDp)
                return PlaceholderConfig(Size(w, w), PlaceholderVerticalAlign.Center)
            }
            if (heightHintDp != null) {
                return PlaceholderConfig(Size(minOf(heightHintDp * 2.5f, containerWidthDp), heightHintDp), PlaceholderVerticalAlign.Center)
            }
            if (widthPctHint != null) {
                val w = containerWidthDp * (widthPctHint / 100f)
                return PlaceholderConfig(Size(w, w), PlaceholderVerticalAlign.Center)
            }
            if (isSvg) {
                return PlaceholderConfig(Size(minOf(88f, containerWidthDp), 20f), PlaceholderVerticalAlign.Center)
            }
            return Coil3ImageTransformerImpl.placeholderConfig(
                link, density, containerSize, imageWidth, imageSize, imageSizeChanged,
            )
        }

        val aspect = imageSize.height / imageSize.width
        // 2) HTML <img width="96"> / <img width="42%"> / <img height="32"> 显式尺寸约束
        if (widthHintDp != null) {
            val w = minOf(widthHintDp, containerWidthDp)
            return PlaceholderConfig(Size(w, (w * aspect).coerceAtLeast(12f)), PlaceholderVerticalAlign.Center)
        }
        if (heightHintDp != null) {
            val rawW = (heightHintDp / aspect).coerceAtLeast(12f)
            val w = minOf(rawW, containerWidthDp)
            val h = if (rawW > containerWidthDp) w * aspect else heightHintDp
            return PlaceholderConfig(Size(w, h), PlaceholderVerticalAlign.Center)
        }
        if (widthPctHint != null) {
            val w = containerWidthDp * (widthPctHint / 100f)
            return PlaceholderConfig(Size(w, (w * aspect).coerceAtLeast(12f)), PlaceholderVerticalAlign.Center)
        }

        // 3) SVG 徽章（shields.io / badgen / GitHub Actions 等）与普通 SVG
        if (isSvg) {
            val isBadge = isLikelyBadgeSvgUrl(link)
            val rawW = with(density) { imageSize.width.toDp().value }
            val rawH = with(density) { imageSize.height.toDp().value }
            val (targetW, targetH) = if (rawH < 18f && imageSize.height >= 16f) {
                imageSize.width to imageSize.height
            } else {
                rawW to rawH
            }
            val w = minOf(targetW, containerWidthDp)
            val h = (if (targetW > containerWidthDp) w * aspect else targetH) + if (isBadge) 4f else 0f
            return PlaceholderConfig(Size(w, h), PlaceholderVerticalAlign.Center)
        }

        return Coil3ImageTransformerImpl.placeholderConfig(
            link, density, containerSize, imageWidth, imageSize, imageSizeChanged,
        )
    }
}

/**
 * 全应用统一 Markdown 渲染入口（封装 `mikepenz/multiplatform-markdown-renderer` + Coil 3 + OkHttp + SVG）：
 * - 在后台线程（`Dispatchers.Default`）异步完成图片路径改写、GitHub HTML 归一化与 AST 解析并缓存；
 * - 对齐 Miuix 亮/暗主题色、GitHub Alert 告警色与正文/代码排印；
 * - 行内代码使用库内置 `RoundedCornerSpanPainter` 绘制圆角胶囊，换行不粘连；
 * - 表格外框描边 + 多行单元格不截断；SVG 徽章按屏幕 DPI 清晰光栅化。
 */
@Composable
internal fun CandyMarkdown(
    markdown: String,
    modifier: Modifier = Modifier,
    onLinkClick: (String) -> Unit = {},
    preprocess: ((String) -> String)? = null,
    cacheScope: String = "",
    alreadyNormalized: Boolean = false,
    preParsedState: State? = null,
    centered: Boolean = false,
    enableSelection: Boolean = true,
    compact: Boolean = false,
    galleryImages: List<MarkdownGalleryImage>? = null,
    onImageClick: ((String, String) -> Unit)? = null,
    loadingPlaceholder: (@Composable () -> Unit)? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val isDark = LocalDarkTheme.current
    val paragraphStyle = MiuixTheme.textStyles.paragraph
    val currentOnLinkClick by rememberUpdatedState(onLinkClick)
    val imageViewer = LocalMarkdownImageViewer.current
    val focusManager = LocalFocusManager.current
    val resolvedGallery = galleryImages ?: remember(markdown) { extractMarkdownGalleryImages(markdown) }
    val nonImageLinkedUrls = remember(markdown) { collectNonImageLinkedUrls(markdown) }
    val currentGallery by rememberUpdatedState(resolvedGallery)
    val currentOnImageClick by rememberUpdatedState(onImageClick)

    val triggerImagePreview: (String, String) -> Unit = remember(imageViewer, focusManager) {
        { url, alt ->
            focusManager.clearFocus(force = true)
            val custom = currentOnImageClick
            if (custom != null) {
                custom(url, alt)
            } else {
                imageViewer?.open(url = url, alt = alt, gallery = currentGallery)
            }
        }
    }

    val activeState: State? = if (preParsedState != null) {
        preParsedState
    } else {
        val cacheKey = remember(markdown, isDark, cacheScope, alreadyNormalized) {
            ParsedDocKey(markdown, isDark, cacheScope, alreadyNormalized)
        }
        val cached = remember(cacheKey) { parsedStateCache.get(cacheKey) }
        var parsedState by remember(cacheScope) { mutableStateOf(cached) }
        if (cached != null && parsedState !== cached) {
            parsedState = cached
        }

        LaunchedEffect(cacheKey, preprocess, alreadyNormalized) {
            if (cached != null) return@LaunchedEffect
            val parsed = withContext(Dispatchers.Default) {
                val pre = if (preprocess != null) preprocess(markdown) else markdown
                val normalized = if (alreadyNormalized) pre else GitHubMarkdownNormalizer.normalize(pre, isDark = isDark)
                parseMarkdown(normalized)
            }
            parsedStateCache.put(cacheKey, parsed)
            parsedState = parsed
        }
        parsedState
    }

    if (activeState == null) {
        loadingPlaceholder?.invoke()
        return
    }

    val colors = remember(scheme, isDark, compact) {
        DefaultMarkdownColors(
            text = if (compact) scheme.onSurface.copy(alpha = if (isDark) 0.84f else 0.82f) else scheme.onSurface,
            codeBackground = scheme.surfaceContainerHigh,
            inlineCodeBackground = scheme.onSurface.copy(alpha = if (isDark) 0.12f else 0.07f),
            dividerColor = scheme.dividerLine,
            tableBackground = scheme.surfaceContainerHigh.copy(alpha = 0.45f),
            alert = markdownAlertColors(isDark),
            highlightText = scheme.onSurface,
            highlightBackground = scheme.primaryContainer,
        )
    }

    val typography = remember(paragraphStyle, scheme, compact, centered) {
        val align = if (centered) TextAlign.Center else TextAlign.Unspecified
        // 留空 color 与 fontWeight：让 LocalContentColor 透传给 GitHub Alert 标题色，且不干扰 **加粗** SpanStyle
        val body = if (compact) {
            paragraphStyle.copy(
                fontSize = 14.5.sp,
                lineHeight = 23.sp,
                color = Color.Unspecified,
                fontWeight = null,
                textAlign = align,
            )
        } else {
            paragraphStyle.copy(
                color = Color.Unspecified,
                fontWeight = null,
                textAlign = align,
            )
        }
        val inlineCode = body.copy(
            fontFamily = FontFamily.Monospace,
            fontSize = if (compact) 13.sp else 13.5.sp,
            fontFeatureSettings = "tnum",
        )
        val codeBlock = MonoCodeBlockStyle.copy(color = scheme.onSurface)
        val quote = body.copy(color = scheme.onSurfaceVariantSummary, fontStyle = FontStyle.Italic)
        val linkStyles = TextLinkStyles(
            style = SpanStyle(
                color = scheme.primaryVariant,
                textDecoration = TextDecoration.Underline,
            ),
            pressedStyle = SpanStyle(
                color = scheme.primaryVariant,
                background = scheme.primaryVariant.copy(alpha = 0.14f),
            ),
        )
        DefaultMarkdownTypography(
            h1 = if (compact) body.copy(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            else body.copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
            h2 = if (compact) body.copy(fontSize = 17.5.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            else body.copy(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold),
            h3 = if (compact) body.copy(fontSize = 16.5.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            else body.copy(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
            h4 = if (compact) body.copy(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            else body.copy(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
            h5 = body.copy(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
            h6 = body.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = scheme.onSurfaceVariantSummary),
            text = body,
            code = codeBlock,
            inlineCode = inlineCode,
            quote = quote,
            paragraph = body,
            ordered = body,
            bullet = body,
            list = body,
            textLink = linkStyles,
            table = body.copy(fontSize = 13.5.sp, lineHeight = 20.sp, textAlign = TextAlign.Unspecified),
            alertTitle = body.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Unspecified),
        )
    }

    val padding = markdownPadding(
        block = if (compact) 4.dp else 6.dp,
        list = 2.dp,
        listItemTop = 2.dp,
        listItemBottom = 2.dp,
    )

    val dimens = markdownDimens(
        dividerThickness = CandyStroke.Hairline,
        codeBackgroundCornerSize = CandyRadius.Compact,
        tableCornerSize = CandyRadius.Compact,
    )

    val hasInlineCode = remember(markdown) { '`' in markdown }
    val extendedSpans = if (hasInlineCode) {
        markdownExtendedSpans {
            remember(compact) {
                ExtendedSpans(
                    RoundedCornerSpanPainter(
                        cornerRadius = 4.sp,
                        // 配合自定义 CODE_SPAN annotator 去掉首尾可换行空格，左右 2.5.sp 紧凑圆角、不留行尾空色块
                        padding = RoundedCornerSpanPainter.TextPaddingValues(horizontal = 2.5.sp, vertical = 0.sp),
                        topMargin = if (compact) 4.5.sp else 4.sp,
                        bottomMargin = 1.sp,
                    ),
                )
            }
        }
    } else {
        markdownExtendedSpans()
    }

    val inlineCodeSpanStyle = remember(typography, colors) {
        typography.inlineCode.toSpanStyle().copy(background = colors.inlineCodeBackground)
    }
    val strongSpanStyle = remember(scheme, compact) {
        if (compact) SpanStyle(fontWeight = FontWeight.Bold, color = scheme.onSurface) else null
    }
    val annotator = remember(inlineCodeSpanStyle, strongSpanStyle) {
        markdownAnnotator { content, child ->
            when {
                child.type == MarkdownElementTypes.CODE_SPAN -> {
                    val raw = child.getTextInNode(content).toString()
                    val trimmed = raw.trim('`').trim()
                    if (trimmed.isNotEmpty()) {
                        val prevChar = content.getOrNull(child.startOffset - 1)
                        val nextChar = content.getOrNull(child.endOffset)
                        // 紧邻非空白可见字符（如 `)`、`）`、`、`、中文）时在胶囊外侧补窄不换行空格，
                        // 为绘制层水平外扩留出真实排版边距，避免圆角底色撞到相邻标点
                        if (prevChar != null && !prevChar.isWhitespace() && prevChar !in "*_~[") {
                            append('\u202F')
                        }
                        withStyle(inlineCodeSpanStyle) {
                            append(trimmed)
                        }
                        if (nextChar != null && !nextChar.isWhitespace() && nextChar !in "*_~]") {
                            append('\u202F')
                        }
                    }
                    true
                }
                strongSpanStyle != null &&
                    child.type == MarkdownElementTypes.STRONG &&
                    child.children.none { it.children.isNotEmpty() } -> {
                    val raw = child.getTextInNode(content).toString()
                    if ('\\' in raw || '&' in raw) return@markdownAnnotator false
                    val inner = when {
                        raw.startsWith("**") && raw.endsWith("**") && raw.length >= 4 -> raw.substring(2, raw.length - 2)
                        raw.startsWith("__") && raw.endsWith("__") && raw.length >= 4 -> raw.substring(2, raw.length - 2)
                        else -> raw
                    }
                    if (inner.isNotEmpty()) {
                        withStyle(strongSpanStyle) {
                            append(inner)
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    val tableBorderColor = scheme.dividerLine
    val tableZebraBg = scheme.surfaceContainerHigh.copy(alpha = 0.45f)
    val tableTextColor = scheme.onSurface
    val tableSubColor = scheme.onSurfaceVariantSummary
    val tableLinkStyles = typography.textLink
    val codeBgColor = colors.codeBackground
    val codeAccentColor = scheme.primaryVariant
    val components = remember(
        tableBorderColor,
        tableZebraBg,
        tableTextColor,
        tableSubColor,
        tableLinkStyles,
        codeBgColor,
        codeAccentColor,
        compact,
        centered,
        triggerImagePreview,
    ) {
        val headerAlign = if (centered) Alignment.CenterHorizontally else Alignment.Start
        markdownComponents(
            heading1 = { model ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = headerAlign,
                ) {
                    MarkdownHeader(model.content, model.node, model.typography.h1)
                    if (!compact) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .fillMaxWidth()
                                .height(CandyStroke.Hairline)
                                .background(tableBorderColor),
                        )
                    }
                }
            },
            heading2 = { model ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (compact) Modifier.padding(top = 4.dp) else Modifier),
                    horizontalAlignment = headerAlign,
                ) {
                    MarkdownHeader(model.content, model.node, model.typography.h2)
                    if (!compact) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .fillMaxWidth()
                                .height(CandyStroke.Hairline)
                                .background(tableBorderColor),
                        )
                    }
                }
            },
            heading3 = { model ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (compact) Modifier.padding(top = 4.dp) else Modifier),
                    horizontalAlignment = headerAlign,
                ) {
                    MarkdownHeader(model.content, model.node, model.typography.h3)
                }
            },
            codeFence = { model ->
                val parsed = remember(model.node, model.content) {
                    extractFencedCodeBlock(model.content, model.node)
                }
                CandyCodeBlock(
                    code = parsed.code,
                    language = parsed.language,
                    textStyle = model.typography.code,
                    backgroundColor = codeBgColor,
                    borderColor = tableBorderColor,
                    subTextColor = tableSubColor,
                    accentColor = codeAccentColor,
                )
            },
            codeBlock = { model ->
                val code = remember(model.node, model.content) {
                    extractIndentedCodeBlock(model.content, model.node)
                }
                CandyCodeBlock(
                    code = code,
                    language = null,
                    textStyle = model.typography.code,
                    backgroundColor = codeBgColor,
                    borderColor = tableBorderColor,
                    subTextColor = tableSubColor,
                    accentColor = codeAccentColor,
                )
            },
            table = { model ->
                CandyMarkdownTable(
                    content = model.content,
                    tableNode = model.node,
                    textStyle = model.typography.table,
                    borderColor = tableBorderColor,
                    zebraBackground = tableZebraBg,
                    textColor = tableTextColor,
                    subTextColor = tableSubColor,
                    linkStyles = tableLinkStyles,
                    onImageClick = triggerImagePreview,
                    onLinkClick = { url -> currentOnLinkClick(url) },
                )
            },
        )
    }

    val uriHandler = remember(triggerImagePreview) {
        object : UriHandler {
            override fun openUri(uri: String) {
                val trimmed = uri.trim()
                if (isDirectImageLinkUrl(trimmed) && !isLikelyBadgeSvgUrl(trimmed)) {
                    triggerImagePreview(trimmed, "")
                } else {
                    currentOnLinkClick(uri)
                }
            }
        }
    }

    val imageTapHandler = remember(nonImageLinkedUrls, triggerImagePreview) {
        MarkdownImageTapHandler(
            nonImageLinkedUrls = nonImageLinkedUrls,
            onImageClick = triggerImagePreview,
        )
    }

    val animations = markdownAnimations(animateTextSize = NoOpAnimateTextSize)

    val render: @Composable () -> Unit = {
        CompositionLocalProvider(
            LocalUriHandler provides uriHandler,
            LocalMarkdownImageTap provides imageTapHandler,
        ) {
            Markdown(
                state = activeState,
                colors = colors,
                typography = typography,
                padding = padding,
                dimens = dimens,
                imageTransformer = CandyImageTransformer,
                annotator = annotator,
                extendedSpans = extendedSpans,
                components = components,
                animations = animations,
                modifier = modifier,
                success = { successState, comps, mod ->
                    if (centered) {
                        Column(
                            modifier = mod.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            successState.node.children.forEach { childNode ->
                                MarkdownElement(childNode, comps, successState.content)
                            }
                        }
                    } else {
                        MarkdownSuccess(successState, comps, mod)
                    }
                },
            )
        }
    }

    if (enableSelection) {
        val view = LocalView.current
        val containerCoordsRef = remember { CoordinatesRef() }
        val contextMenuToolbarProvider = remember(view, containerCoordsRef) {
            ReadOnlyTextContextMenuToolbarProvider(
                view = view,
                coordinatesProvider = { containerCoordsRef.value },
            )
        }
        CompositionLocalProvider(
            LocalTextContextMenuToolbarProvider provides contextMenuToolbarProvider,
        ) {
            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    containerCoordsRef.value = coords
                },
            ) {
                SelectionContainer { render() }
            }
        }
    } else {
        render()
    }
}

private class CoordinatesRef(var value: LayoutCoordinates? = null)

/**
 * Compose 1.10+ `SelectionContainer` 专用原生悬浮工具条提供者：
 * 根治点击空白处取消选区瞬间，Compose `snapshotFlow` 先一步感知 `selection == null`
 * 并将「仅剩孤立全选 + 退化 (0,0) 边界」推给 `ActionMode.invalidate()`，导致屏幕边角闪现一下「全选」的问题。
 * 一旦菜单项不再包含 `CopyKey`，立即 `finish()` 关闭原生 `ActionMode`，绝不刷新孤立「全选」浮条。
 */
private class ReadOnlyTextContextMenuToolbarProvider(
    private val view: View,
    private val coordinatesProvider: () -> LayoutCoordinates?,
) : TextContextMenuProvider {

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        val initialItems = dataProvider.data().components.filterIsInstance<TextContextMenuItem>()
        if (initialItems.none { it.key == TextContextMenuKeys.CopyKey }) return

        withContext(Dispatchers.Main.immediate) {
            val closed = Channel<Unit>(Channel.CONFLATED)
            var currentItems: List<TextContextMenuItem> = initialItems
            var currentBounds: AndroidRect = resolveBounds(dataProvider) ?: return@withContext
            var actionMode: ActionMode? = null

            val session = object : TextContextMenuSession {
                override fun close() {
                    closed.trySend(Unit)
                }
            }

            val callback = object : ActionMode.Callback2() {
                override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                    populateMenu(menu, currentItems)
                    return true
                }

                override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                    populateMenu(menu, currentItems)
                    return true
                }

                override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                    val target = currentItems.getOrNull(item.itemId) ?: return false
                    target.onClick(session)
                    return true
                }

                override fun onDestroyActionMode(mode: ActionMode) {
                    if (actionMode === mode) actionMode = null
                    closed.trySend(Unit)
                }

                override fun onGetContentRect(mode: ActionMode, view: View, outRect: AndroidRect) {
                    outRect.set(currentBounds)
                }

                private fun populateMenu(menu: Menu, items: List<TextContextMenuItem>) {
                    menu.clear()
                    items.forEachIndexed { idx, item ->
                        menu.add(Menu.NONE, idx, idx, item.label).apply {
                            setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                        }
                    }
                }
            }

            actionMode = view.startActionMode(callback, ActionMode.TYPE_FLOATING) ?: return@withContext
            try {
                coroutineScope {
                    val watchJob = launch {
                        snapshotFlow {
                            val items = dataProvider.data().components.filterIsInstance<TextContextMenuItem>()
                            val hasCopy = items.any { it.key == TextContextMenuKeys.CopyKey }
                            val bounds = if (hasCopy) resolveBounds(dataProvider) else null
                            Triple(hasCopy, items, bounds)
                        }
                            .distinctUntilChanged()
                            .collect { (hasCopy, items, bounds) ->
                                if (!hasCopy) {
                                    // 选区已清空：直接关闭工具条，绝不向系统刷新孤立「全选」菜单或 (0,0) 边界
                                    closed.trySend(Unit)
                                    return@collect
                                }
                                val mode = actionMode ?: return@collect
                                val labelsChanged = items.size != currentItems.size ||
                                    items.indices.any { items[it].label != currentItems[it].label || items[it].key != currentItems[it].key }
                                currentItems = items
                                if (labelsChanged) {
                                    mode.invalidate()
                                }
                                if (bounds != null && bounds != currentBounds) {
                                    currentBounds = bounds
                                    mode.invalidateContentRect()
                                }
                            }
                    }
                    try {
                        closed.receive()
                    } finally {
                        watchJob.cancel()
                    }
                }
            } finally {
                val mode = actionMode
                actionMode = null
                mode?.finish()
            }
        }
    }

    private fun resolveBounds(dataProvider: TextContextMenuDataProvider): AndroidRect? {
        val coords = coordinatesProvider()?.takeIf { it.isAttached } ?: return null
        val localRect = runCatching { dataProvider.contentBounds(coords) }.getOrNull() ?: return null
        if (localRect.width <= 0f && localRect.height <= 0f) return null
        val rootOffset = coords.positionInRoot()
        return AndroidRect(
            (localRect.left + rootOffset.x).roundToInt(),
            (localRect.top + rootOffset.y).roundToInt(),
            (localRect.right + rootOffset.x).roundToInt(),
            (localRect.bottom + rootOffset.y).roundToInt(),
        )
    }
}

private data class ParsedCodeBlock(
    val language: String?,
    val code: String,
)

private fun extractFencedCodeBlock(content: String, node: ASTNode): ParsedCodeBlock {
    val lang = node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)
        ?.getTextInNode(content)
        ?.toString()
        ?.trim()
        ?.substringBefore(' ')
        ?.takeIf { it.isNotEmpty() }
    val raw = node.getTextInNode(content).toString()
    val lines = raw.lines()
    val startIdx = if (lines.isNotEmpty() && (lines.first().trimStart().startsWith("```") || lines.first().trimStart().startsWith("~~~"))) 1 else 0
    val endIdx = if (lines.size > startIdx && (lines.last().trimStart().startsWith("```") || lines.last().trimStart().startsWith("~~~"))) {
        lines.lastIndex
    } else {
        lines.size
    }
    val code = lines.subList(startIdx, endIdx).joinToString("\n").trimEnd('\n', '\r')
    return ParsedCodeBlock(language = lang, code = code)
}

private fun extractIndentedCodeBlock(content: String, node: ASTNode): String =
    node.getTextInNode(content)
        .toString()
        .lines()
        .joinToString("\n") { line ->
            when {
                line.startsWith("    ") -> line.drop(4)
                line.startsWith("\t") -> line.drop(1)
                else -> line
            }
        }
        .trimEnd('\n', '\r')

/**
 * 统一代码块容器：
 * - 带语言标识时顶部显示轻量等宽语言名 + 48dp 热区一键复制按钮；
 * - 无语言标识时右上角悬浮轻量复制按钮，避免多占一整行空白头栏；
 * - 操作栏与图标均包入 `DisableSelection`，不干扰代码正文局部自由选中与横向滚动。
 */
@Composable
private fun CandyCodeBlock(
    code: String,
    language: String?,
    textStyle: TextStyle,
    backgroundColor: Color,
    borderColor: Color,
    subTextColor: Color,
    accentColor: Color,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val codeLabel = stringResource(R.string.copy_label_code)
    val copyDesc = stringResource(R.string.markdown_copy_code)
    var copiedRecently by remember(code) { mutableStateOf(false) }
    var copyResetJob by remember(code) { mutableStateOf<Job?>(null) }

    val onCopy: () -> Unit = {
        copyTextWithFeedback(context, codeLabel, code)
        copiedRecently = true
        copyResetJob?.cancel()
        copyResetJob = scope.launch {
            delay(1600L)
            copiedRecently = false
        }
    }

    if (!language.isNullOrBlank()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .squircleSurface(color = backgroundColor, cornerRadius = CandyRadius.Compact)
                .squircleBorder(width = CandyStroke.Hairline, color = borderColor, cornerRadius = CandyRadius.Compact),
        ) {
            DisableSelection {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = language,
                        style = MonoTokenStyle,
                        color = subTextColor,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    CodeCopyIconButton(
                        copied = copiedRecently,
                        contentDescription = copyDesc,
                        tint = if (copiedRecently) accentColor else subTextColor,
                        onClick = onCopy,
                    )
                }
                HorizontalDivider(
                    thickness = CandyStroke.Hairline,
                    color = borderColor,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(text = code, style = textStyle)
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .squircleSurface(color = backgroundColor, cornerRadius = CandyRadius.Compact)
                .squircleBorder(width = CandyStroke.Hairline, color = borderColor, cornerRadius = CandyRadius.Compact),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 44.dp),
            ) {
                Text(text = code, style = textStyle)
            }
            DisableSelection {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 2.dp),
                ) {
                    CodeCopyIconButton(
                        copied = copiedRecently,
                        contentDescription = copyDesc,
                        tint = if (copiedRecently) accentColor else subTextColor,
                        floatingBackdrop = backgroundColor.copy(alpha = 0.94f),
                        floatingBorder = borderColor,
                        onClick = onCopy,
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeCopyIconButton(
    copied: Boolean,
    contentDescription: String,
    tint: Color,
    floatingBackdrop: Color? = null,
    floatingBorder: Color? = null,
    onClick: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
        label = "codeCopyTint",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = if (floatingBackdrop != null) {
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(floatingBackdrop)
                    .then(
                        if (floatingBorder != null) {
                            Modifier.border(CandyStroke.Hairline, floatingBorder, CircleShape)
                        } else {
                            Modifier
                        },
                    )
            } else {
                Modifier
            },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = copied,
                transitionSpec = {
                    if (motion) {
                        (fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                            scaleIn(initialScale = 0.85f, animationSpec = tween(Motion.MICRO, easing = Motion.Decelerate))) togetherWith
                            fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                    } else {
                        androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    }
                },
                label = "codeCopyIcon",
            ) { isCopied ->
                Icon(
                    imageVector = ImageVector.vectorResource(
                        if (isCopied) R.drawable.ic_check_circle else R.drawable.ic_clipboard,
                    ),
                    contentDescription = null,
                    tint = animatedTint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * GitHub 风格全边框表格：
 * - 外框 + 行间横线 + 列间竖线，彻底解决默认表格无竖线、底色发灰、3 列右侧截断问题；
 * - ≤3 列自适应撑满卡片宽度不裁切，≥4 列横向顺滑滚动；
 * - 单元格使用 `MarkdownTableBasicText` 保留加粗、链接、行内代码等行内富文本。
 */
@Composable
private fun CandyMarkdownTable(
    content: String,
    tableNode: ASTNode,
    textStyle: TextStyle,
    borderColor: Color,
    zebraBackground: Color,
    textColor: Color,
    subTextColor: Color,
    linkStyles: TextLinkStyles,
    onImageClick: (url: String, alt: String) -> Unit,
    onLinkClick: (String) -> Unit,
) {
    val headerNode = remember(tableNode) {
        tableNode.children.firstOrNull { it.type == GFMElementTypes.HEADER }
    }
    val separatorNode = remember(tableNode) {
        tableNode.children.firstOrNull { it.type == GFMTokenTypes.TABLE_SEPARATOR }
    }
    val rowNodes = remember(tableNode) {
        tableNode.children.filter { it.type == GFMElementTypes.ROW }
    }
    val headerCells = remember(headerNode) {
        headerNode?.children?.filter { it.type == GFMTokenTypes.CELL }.orEmpty()
    }
    val hasNonEmptyHeader = remember(headerCells, content) {
        headerCells.any { it.getTextInNode(content).isNotBlank() }
    }
    val bodyRows = remember(rowNodes) {
        rowNodes.map { row -> row.children.filter { it.type == GFMTokenTypes.CELL } }
    }
    val colCount = remember(headerCells, bodyRows) {
        maxOf(headerCells.size, bodyRows.maxOfOrNull { it.size } ?: 0)
    }
    if (colCount == 0) return

    val colAligns = remember(separatorNode, content, colCount) {
        val raw = separatorNode?.getTextInNode(content)?.toString().orEmpty()
        val parts = raw.trim().trim('|').split('|')
        List(colCount) { idx ->
            val seg = parts.getOrNull(idx)?.trim().orEmpty()
            val left = seg.startsWith(":")
            val right = seg.endsWith(":")
            when {
                left && right -> TextAlign.Center
                right -> TextAlign.End
                else -> TextAlign.Start
            }
        }
    }

    val hasImageCell = remember(headerCells, bodyRows, content) {
        headerCells.any { "![" in it.getTextInNode(content) } ||
            bodyRows.any { row -> row.any { "![" in it.getTextInNode(content) } }
    }

    val headerStyle = remember(textStyle) { textStyle.copy(fontWeight = FontWeight.Bold) }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val minColDp = if (hasImageCell && colCount >= 3) 160.dp else 116.dp
        val scrollNeeded = (colCount >= 4 || (hasImageCell && colCount >= 3)) && maxWidth < (minColDp * colCount)
        val tableWidth: Dp = if (scrollNeeded) minColDp * colCount else maxWidth
        val outerMod = if (scrollNeeded) {
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxWidth()
        }

        Box(modifier = outerMod) {
            Column(
                modifier = Modifier
                    .width(tableWidth)
                    .squircleClip(CandyRadius.Compact)
                    .squircleBorder(width = CandyStroke.Hairline, color = borderColor, cornerRadius = CandyRadius.Compact),
            ) {
                if (hasNonEmptyHeader) {
                    // 对齐 GitHub 表格样式：表头透明底加粗，正文从第 2 行起隔行斑马纹（tr:nth-child(2n)）
                    CandyTableRow(
                        content = content,
                        cells = headerCells,
                        colCount = colCount,
                        colAligns = colAligns,
                        style = headerStyle,
                        borderColor = borderColor,
                        rowBackground = Color.Transparent,
                        textColor = textColor,
                        subTextColor = subTextColor,
                        linkStyles = linkStyles,
                        onImageClick = onImageClick,
                        onLinkClick = onLinkClick,
                    )
                }
                bodyRows.forEachIndexed { rowIdx, cells ->
                    if (hasNonEmptyHeader || rowIdx > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(CandyStroke.Hairline)
                                .background(borderColor),
                        )
                    }
                    CandyTableRow(
                        content = content,
                        cells = cells,
                        colCount = colCount,
                        colAligns = colAligns,
                        style = textStyle,
                        borderColor = borderColor,
                        rowBackground = if (rowIdx % 2 == 1) zebraBackground else Color.Transparent,
                        textColor = textColor,
                        subTextColor = subTextColor,
                        linkStyles = linkStyles,
                        onImageClick = onImageClick,
                        onLinkClick = onLinkClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun CandyTableRow(
    content: String,
    cells: List<ASTNode>,
    colCount: Int,
    colAligns: List<TextAlign>,
    style: TextStyle,
    borderColor: Color,
    rowBackground: Color,
    textColor: Color,
    subTextColor: Color,
    linkStyles: TextLinkStyles,
    onImageClick: (url: String, alt: String) -> Unit,
    onLinkClick: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(rowBackground),
    ) {
        for (colIdx in 0 until colCount) {
            if (colIdx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(CandyStroke.Hairline)
                        .background(borderColor),
                )
            }
            val textAlign = colAligns.getOrElse(colIdx) { TextAlign.Start }
            val cellNode = cells.getOrNull(colIdx)
            val hasImg = cellNode != null && "![" in cellNode.getTextInNode(content)
            val boxAlignment = when {
                hasImg -> when (textAlign) {
                    TextAlign.Center -> Alignment.TopCenter
                    TextAlign.End -> Alignment.TopEnd
                    else -> Alignment.TopStart
                }
                textAlign == TextAlign.Center -> Alignment.Center
                textAlign == TextAlign.End -> Alignment.CenterEnd
                else -> Alignment.CenterStart
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = boxAlignment,
            ) {
                if (cellNode != null) {
                    val rawText = cellNode.getTextInNode(content).toString()
                    val cellStyle = if (textAlign != TextAlign.Start) style.copy(textAlign = textAlign) else style
                    when {
                        "![" in rawText -> {
                            // 含图片的单元格（如 Arke Features / Performance 双列截图与动图表格）：
                            // 在带边框格子内原样渲染整宽图片 + 标题/说明，还原 GitHub 网格效果
                            CandyImageTableCell(
                                rawText = rawText,
                                style = cellStyle,
                                textColor = textColor,
                                subTextColor = subTextColor,
                                linkStyles = linkStyles,
                                onImageClick = onImageClick,
                                onLinkClick = onLinkClick,
                            )
                        }
                        '\u0002' in rawText -> {
                            // 原 HTML 单元格含 <h1>..<h3> / <sub> / <small> / <br>：严格按原始数据语义还原字号、换行与行内链接/加粗
                            val annotated = remember(rawText, textColor, subTextColor, linkStyles) {
                                buildRichTableCellText(rawText, textColor, subTextColor, linkStyles)
                            }
                            Text(
                                text = annotated,
                                style = cellStyle.copy(color = textColor),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        else -> {
                            MarkdownTableBasicText(
                                content = content,
                                cell = cellNode,
                                style = cellStyle,
                                maxLines = Int.MAX_VALUE,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendCellInlineTokens(
    segment: String,
    textColor: Color,
    linkStyles: TextLinkStyles,
) {
    var cursor = 0
    for (m in cellInlineTokenRegex.findAll(segment)) {
        if (m.range.first > cursor) append(segment.substring(cursor, m.range.first))
        val boldText = m.groupValues[1]
        if (boldText.isNotEmpty()) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = textColor)) {
                append(boldText)
            }
        } else {
            val label = m.groupValues[2]
            val url = m.groupValues[3]
            withLink(LinkAnnotation.Url(url = url, styles = linkStyles)) {
                append(label)
            }
        }
        cursor = m.range.last + 1
    }
    if (cursor < segment.length) append(segment.substring(cursor))
}

private fun buildRichTableCellText(
    raw: String,
    textColor: Color,
    subTextColor: Color,
    linkStyles: TextLinkStyles,
) = buildAnnotatedString {
    val headingStyle = SpanStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = textColor)
    val subStyle = SpanStyle(fontSize = 11.5.sp, color = subTextColor)
    val text = raw.trim().replace(GitHubMarkdownNormalizer.CELL_BR, "\n")
    var idx = 0
    while (idx < text.length) {
        when {
            text.startsWith(GitHubMarkdownNormalizer.CELL_HEADING_START, idx) -> {
                val start = idx + GitHubMarkdownNormalizer.CELL_HEADING_START.length
                val end = text.indexOf(GitHubMarkdownNormalizer.CELL_HEADING_END, start)
                if (end >= 0) {
                    withStyle(headingStyle) { appendCellInlineTokens(text.substring(start, end), textColor, linkStyles) }
                    idx = end + GitHubMarkdownNormalizer.CELL_HEADING_END.length
                } else {
                    idx = start
                }
            }
            text.startsWith(GitHubMarkdownNormalizer.CELL_SUB_START, idx) -> {
                val start = idx + GitHubMarkdownNormalizer.CELL_SUB_START.length
                val end = text.indexOf(GitHubMarkdownNormalizer.CELL_SUB_END, start)
                if (end >= 0) {
                    withStyle(subStyle) { appendCellInlineTokens(text.substring(start, end), subTextColor, linkStyles) }
                    idx = end + GitHubMarkdownNormalizer.CELL_SUB_END.length
                } else {
                    idx = start
                }
            }
            else -> {
                val nextH = text.indexOf(GitHubMarkdownNormalizer.CELL_HEADING_START, idx).let { if (it < 0) text.length else it }
                val nextS = text.indexOf(GitHubMarkdownNormalizer.CELL_SUB_START, idx).let { if (it < 0) text.length else it }
                val next = minOf(nextH, nextS)
                appendCellInlineTokens(text.substring(idx, next), textColor, linkStyles)
                idx = next
            }
        }
    }
}

private val cellImageRegex = Regex("""\[?!\[([^\]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)(?:\]\(([^)\s]+)(?:\s+"[^"]*")?\))?""")
private val cellInlineTokenRegex = Regex("""\*\*(.+?)\*\*|\[([^\]]+)]\(([^)\s]+)\)""")

private data class CellImageSpec(
    val alt: String,
    val url: String,
    val href: String?,
)

@Composable
private fun CandyImageTableCell(
    rawText: String,
    style: TextStyle,
    textColor: Color,
    subTextColor: Color,
    linkStyles: TextLinkStyles,
    onImageClick: (url: String, alt: String) -> Unit,
    onLinkClick: (String) -> Unit,
) {
    val images = remember(rawText) {
        cellImageRegex.findAll(rawText).map { m ->
            CellImageSpec(
                alt = m.groupValues[1],
                url = m.groupValues[2],
                href = m.groupValues[3].takeIf { it.isNotBlank() },
            )
        }.toList()
    }
    val captionRaw = remember(rawText) {
        cellImageRegex.replace(rawText, "")
            .replace(GitHubMarkdownNormalizer.CELL_BR, "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        images.forEach { spec ->
            val imgData = CandyImageTransformer.transform(spec.url)
            val previewable = isPreviewableMarkdownImage(spec.url, spec.href)
            val clickMod = when {
                previewable -> {
                    val targetUrl = spec.href?.takeIf(::isDirectImageLinkUrl) ?: spec.url
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Image,
                    ) {
                        onImageClick(targetUrl, spec.alt)
                    }
                }
                !spec.href.isNullOrBlank() -> {
                    Modifier.clickable(role = Role.Button) { onLinkClick(spec.href) }
                }
                else -> Modifier
            }
            DisableSelection {
                Image(
                    painter = imgData.painter,
                    contentDescription = spec.alt.takeIf { it.isNotBlank() },
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleClip(4.dp)
                        .then(clickMod),
                )
            }
        }
        if (captionRaw.isNotEmpty()) {
            val annotated = remember(captionRaw, textColor, subTextColor, linkStyles) {
                buildRichTableCellText(captionRaw, textColor, subTextColor, linkStyles)
            }
            Text(
                text = annotated,
                style = style.copy(color = textColor),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
