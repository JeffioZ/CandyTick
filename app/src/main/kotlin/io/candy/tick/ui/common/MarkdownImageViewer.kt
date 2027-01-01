package io.candy.tick.ui.common

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.size.Dimension
import coil3.size.Scale
import coil3.toBitmap
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.OpticalCenterLineHeightStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.abs

/**
 * 全屏画廊中的单张 Markdown 图片条目。
 *
 * @property url 全屏展示与保存使用的规范化原图地址（已剥离内部尺寸提示 fragment）
 * @property alt 图片替代文字（用于底部说明与无障碍朗读）
 */
internal data class MarkdownGalleryImage(
    val url: String,
    val alt: String = "",
)

@androidx.compose.runtime.Immutable
internal data class MarkdownViewerRequest(
    val id: Long,
    val images: List<MarkdownGalleryImage>,
    val initialIndex: Int,
)

@Stable
internal class MarkdownImageViewerController {
    private var nextId = 0L

    var activeRequest by mutableStateOf<MarkdownViewerRequest?>(null)
        private set

    fun open(url: String, alt: String = "", gallery: List<MarkdownGalleryImage> = emptyList()) {
        val cleanUrl = stripCandyImageHints(url).trim()
        if (!isAllowedImageUrl(cleanUrl)) return
        val items = if (gallery.isNotEmpty()) {
            gallery
        } else {
            listOf(MarkdownGalleryImage(url = cleanUrl, alt = alt.trim()))
        }
        val idx = items.indexOfFirst { it.url == cleanUrl }
            .takeIf { it >= 0 }
            ?: run {
                val merged = items + MarkdownGalleryImage(url = cleanUrl, alt = alt.trim())
                activeRequest = MarkdownViewerRequest(id = ++nextId, images = merged, initialIndex = merged.lastIndex)
                return
            }
        activeRequest = MarkdownViewerRequest(id = ++nextId, images = items, initialIndex = idx)
    }

    fun dismiss() {
        activeRequest = null
    }
}

internal val LocalMarkdownImageViewer = compositionLocalOf<MarkdownImageViewerController?> { null }

/** 剥离 CandyTick 内部追加的 `#ct-w=` / `&ct-h=` / `#ct-wp=` 尺寸提示，还原干净 URL。 */
private val candyHintFragmentRegex = Regex("""[#&]ct-(?:w|h|wp)=\d+""")

internal fun stripCandyImageHints(url: String): String {
    val stripped = candyHintFragmentRegex.replace(url, "")
    return stripped.trimEnd('#', '&')
}

private val directImageExtRegex = Regex(
    """\.(?:png|jpe?g|webp|gif|bmp|avif|svg)(?:$|[?#])""",
    RegexOption.IGNORE_CASE,
)

/** 判断外链目标本身是否指向一张图片（如 `[![thumb](small.png)](full.png)` 缩略图直链原图写法）。 */
internal fun isDirectImageLinkUrl(url: String): Boolean {
    val trimmed = stripCandyImageHints(url).trim()
    if (!isAllowedImageUrl(trimmed)) return false
    if (trimmed.startsWith("data:image/", ignoreCase = true)) return true
    val lower = trimmed.lowercase()
    return directImageExtRegex.containsMatchIn(lower) ||
        "user-images.githubusercontent.com/" in lower ||
        "github.com/user-attachments/assets/" in lower ||
        "private-user-images.githubusercontent.com/" in lower
}

/**
 * 判断 Markdown 图片是否适合点击放大预览：
 * - 排除徽章 SVG（Shields.io / Badgen / Actions Badge）；
 * - 排除明确标定极小尺寸的行内图标/表情（`height <= 36dp` 或 `width <= 48dp`）；
 * - 排除被普通网页链接包裹的按钮图（保留其原有跳转语义），若链接本身指向原图则允许预览。
 */
internal fun isPreviewableMarkdownImage(url: String, linkTarget: String? = null): Boolean {
    val trimmed = url.trim()
    if (!isAllowedImageUrl(trimmed)) return false
    if (isLikelyBadgeSvgUrl(trimmed)) return false
    val heightHint = parseHeightHintDp(trimmed)
    if (heightHint != null && heightHint <= 36f) return false
    val widthHint = parseWidthHintDp(trimmed)
    if (widthHint != null && widthHint <= 48f) return false
    if (!linkTarget.isNullOrBlank() && !isDirectImageLinkUrl(linkTarget)) {
        return false
    }
    return true
}

/**
 * 匹配 Markdown 文本中的带链接图片 `[![alt](img)](href)` 或普通图片 `![alt](img)`，
 * 用于在文档层按出现顺序提取整篇文档的可预览画廊列表。
 */
private val galleryImageRegex = Regex(
    """\[!\[([^\]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)]\(([^)\s]+)(?:\s+"[^"]*")?\)|!\[([^\]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)""",
)

internal fun extractMarkdownGalleryImages(markdown: String): List<MarkdownGalleryImage> {
    if ("![" !in markdown) return emptyList()
    val seen = LinkedHashSet<String>()
    val result = ArrayList<MarkdownGalleryImage>()
    for (m in galleryImageRegex.findAll(markdown)) {
        val linkedImg = m.groupValues[2]
        if (linkedImg.isNotEmpty()) {
            val alt = m.groupValues[1].trim()
            val href = m.groupValues[3].trim()
            if (!isPreviewableMarkdownImage(linkedImg, linkTarget = href)) continue
            val targetUrl = stripCandyImageHints(href).trim()
            if (isAllowedImageUrl(targetUrl) && seen.add(targetUrl)) {
                result += MarkdownGalleryImage(url = targetUrl, alt = alt)
            }
        } else {
            val alt = m.groupValues[4].trim()
            val rawUrl = m.groupValues[5].trim()
            if (!isPreviewableMarkdownImage(rawUrl)) continue
            val cleanUrl = stripCandyImageHints(rawUrl).trim()
            if (isAllowedImageUrl(cleanUrl) && seen.add(cleanUrl)) {
                result += MarkdownGalleryImage(url = cleanUrl, alt = alt)
            }
        }
    }
    return result
}

/**
 * 全应用统一挂载的 Markdown 图片全屏查看器覆盖层（挂于根 `Scaffold` 之上、`FeedbackHost` 之下）：
 * - 既能覆盖详情页与 `UpdateSheet` 等底部弹层，又不遮挡 `FeedbackHost` 提示胶囊；
 * - 1x 态支持左右画廊翻页与纵向拖拽关闭，双指捏合（1x–4x）与双击（2.5x）缩放，放大态平滑平移；
 * - 支持一键暗/亮背景切换（查看透明底黑字架构图/SVG）、原文件保存到相册（保留动图）、分享、复制链接与浏览器打开。
 */
@Composable
internal fun MarkdownImageViewerOverlay(
    controller: MarkdownImageViewerController,
) {
    val active = controller.activeRequest
    var lastRequest by remember { mutableStateOf(active) }
    if (active != null) lastRequest = active

    val motion = rememberMotionEnabled()
    val isAppDark = LocalDarkTheme.current
    var lightCanvas by remember(active?.id) { mutableStateOf(false) }

    // 仅在查看器打开时按请求 id 动态挂载 BackHandler：根 Scaffold 为 SubcomposeLayout，
    // 其内部的 NavDisplay / DetailScreen / UpdateSheet 会在主组合之后注册返回拦截器；
    // 动态挂载保证图片查看器始终注册在分发栈最顶层，并在关闭瞬间立即注销。
    if (active != null) {
        key(active.id) {
            BackHandler {
                controller.dismiss()
            }
        }
    }

    // 查看器打开期间按当前画布明暗同步状态栏/导航栏图标对比度，关闭时精准还原应用主题
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(active != null, lightCanvas, isAppDark) {
        val window = context.findActivity()?.window
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, view)
            if (active != null) {
                insetsController.isAppearanceLightStatusBars = lightCanvas
                insetsController.isAppearanceLightNavigationBars = lightCanvas
            } else {
                insetsController.isAppearanceLightStatusBars = !isAppDark
                insetsController.isAppearanceLightNavigationBars = !isAppDark
            }
        }
        onDispose {
            val w = context.findActivity()?.window
            if (w != null) {
                val ic = WindowCompat.getInsetsController(w, view)
                ic.isAppearanceLightStatusBars = !isAppDark
                ic.isAppearanceLightNavigationBars = !isAppDark
            }
        }
    }

    val enter = if (motion) {
        fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate))
    } else androidx.compose.animation.EnterTransition.None
    val exit = if (motion) {
        fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate)) +
            scaleOut(targetScale = 0.96f, animationSpec = tween(Motion.MICRO, easing = Motion.Decelerate))
    } else androidx.compose.animation.ExitTransition.None

    AnimatedVisibility(
        visible = active != null,
        enter = enter,
        exit = exit,
        modifier = Modifier.fillMaxSize(),
    ) {
        val request = lastRequest ?: return@AnimatedVisibility
        key(request.id) {
            MarkdownImageViewerContent(
                request = request,
                lightCanvas = lightCanvas,
                onToggleCanvas = { lightCanvas = !lightCanvas },
                onDismiss = { controller.dismiss() },
            )
        }
    }
}

private val ViewerDarkCanvas = Color(0xFF0B0D11)
private val ViewerLightCanvas = Color(0xFFF2F4F8)

@Composable
private fun MarkdownImageViewerContent(
    request: MarkdownViewerRequest,
    lightCanvas: Boolean,
    onToggleCanvas: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val scope = rememberCoroutineScope()
    val uriHandler = rememberExternalUriHandler()
    val motion = rememberMotionEnabled()

    val images = request.images
    val initialPage = request.initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { images.size })

    var chromeVisible by remember { mutableStateOf(true) }
    var currentPageScale by remember { mutableFloatStateOf(1f) }
    var dismissProgress by remember { mutableFloatStateOf(0f) }
    var resetZoomNonce by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }

    // 切页时重置缩放与拖拽进度，避免前一页缩放状态锁死 Pager
    LaunchedEffect(pagerState.currentPage) {
        currentPageScale = 1f
        dismissProgress = 0f
    }

    val colorSpec = if (motion) tween<Color>(Motion.PHASE, easing = Motion.Decelerate) else snap()
    val baseCanvasColor by animateColorAsState(
        targetValue = if (lightCanvas) ViewerLightCanvas else ViewerDarkCanvas,
        animationSpec = colorSpec,
        label = "viewerCanvasColor",
    )
    val chromeBgColor by animateColorAsState(
        targetValue = if (lightCanvas) Color(0xEBFFFFFF) else Color(0xCC171A20),
        animationSpec = colorSpec,
        label = "viewerChromeBg",
    )
    val chromeFgColor by animateColorAsState(
        targetValue = if (lightCanvas) Color(0xFF111622) else Color(0xFFEEF1F6),
        animationSpec = colorSpec,
        label = "viewerChromeFg",
    )
    val chromeStrokeColor by animateColorAsState(
        targetValue = if (lightCanvas) Color(0x1F111622) else Color.White.copy(alpha = 0.14f),
        animationSpec = colorSpec,
        label = "viewerChromeStroke",
    )
    val pagerScrollEnabled by remember {
        androidx.compose.runtime.derivedStateOf { currentPageScale <= 1.01f && dismissProgress <= 0.001f }
    }
    val showZoomBadge by remember {
        androidx.compose.runtime.derivedStateOf { currentPageScale > 1.05f }
    }
    val zoomLabel by remember {
        androidx.compose.runtime.derivedStateOf {
            val tenths = kotlin.math.round(currentPageScale * 10f).toInt().coerceAtLeast(10)
            "${tenths / 10}.${tenths % 10}×"
        }
    }

    val currentImage = images.getOrNull(pagerState.currentPage) ?: images.first()
    val imageLinkLabel = stringResource(R.string.copy_label_image_link)
    val savedMsg = stringResource(R.string.image_viewer_saved)
    val saveFailedMsg = stringResource(R.string.image_viewer_save_failed)
    val shareFailedMsg = stringResource(R.string.image_viewer_share_failed)

    // 拦截底层点击穿透
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val bgAlpha = (1f - dismissProgress * 0.72f).coerceIn(0.18f, 1f)
                drawRect(baseCanvasColor.copy(alpha = bgAlpha))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = pagerScrollEnabled,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = images[page]
            ZoomableImagePage(
                image = item,
                isCurrentPage = pagerState.currentPage == page,
                resetZoomNonce = resetZoomNonce,
                lightCanvas = lightCanvas,
                onScaleChange = { scale ->
                    if (pagerState.currentPage == page) currentPageScale = scale
                },
                onDismissProgressChange = { progress ->
                    if (pagerState.currentPage == page) dismissProgress = progress
                },
                onSingleTap = { chromeVisible = !chromeVisible },
                onDismiss = onDismiss,
            )
        }

        // ── 顶部悬浮栏：关闭 + 序号计数 + 暗/亮底切换 ──
        AnimatedVisibility(
            visible = chromeVisible,
            enter = if (motion) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else androidx.compose.animation.EnterTransition.None,
            exit = if (motion) fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate)) else androidx.compose.animation.ExitTransition.None,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .graphicsLayer { alpha = (1f - dismissProgress * 2.4f).coerceIn(0f, 1f) },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ViewerCircleAction(
                    iconRes = R.drawable.ic_close,
                    contentDescription = stringResource(R.string.image_viewer_close),
                    bgColor = chromeBgColor,
                    fgColor = chromeFgColor,
                    strokeColor = chromeStrokeColor,
                    onClick = onDismiss,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (images.size > 1) {
                        ViewerPillBadge(
                            text = "${pagerState.currentPage + 1} / ${images.size}",
                            bgColor = chromeBgColor,
                            fgColor = chromeFgColor,
                            strokeColor = chromeStrokeColor,
                        )
                    }
                    var lastZoomLabel by remember { mutableStateOf("2.5×") }
                    if (showZoomBadge && lastZoomLabel != zoomLabel) {
                        lastZoomLabel = zoomLabel
                    }
                    AnimatedVisibility(
                        visible = showZoomBadge,
                        enter = if (motion) {
                            fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                                scaleIn(initialScale = 0.9f, animationSpec = tween(Motion.MICRO, easing = Motion.Decelerate))
                        } else androidx.compose.animation.EnterTransition.None,
                        exit = if (motion) {
                            fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) +
                                scaleOut(targetScale = 0.9f, animationSpec = tween(Motion.PRESS, easing = Motion.Decelerate))
                        } else androidx.compose.animation.ExitTransition.None,
                    ) {
                        ViewerPillBadge(
                            text = lastZoomLabel,
                            bgColor = chromeBgColor,
                            fgColor = chromeFgColor,
                            strokeColor = chromeStrokeColor,
                            contentDescription = stringResource(R.string.image_viewer_reset_zoom),
                            onClick = { resetZoomNonce++ },
                        )
                    }
                }

                ViewerCircleAction(
                    iconRes = R.drawable.ic_theme,
                    contentDescription = stringResource(
                        if (lightCanvas) R.string.image_viewer_toggle_bg_dark
                        else R.string.image_viewer_toggle_bg_light,
                    ),
                    bgColor = chromeBgColor,
                    fgColor = chromeFgColor,
                    strokeColor = chromeStrokeColor,
                    onClick = onToggleCanvas,
                )
            }
        }

        // ── 底部悬浮栏：可选 Alt 说明 + 操作胶囊（保存 / 分享 / 复制链接 / 浏览器打开） ──
        AnimatedVisibility(
            visible = chromeVisible,
            enter = if (motion) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else androidx.compose.animation.EnterTransition.None,
            exit = if (motion) fadeOut(tween(Motion.MICRO, easing = Motion.Decelerate)) else androidx.compose.animation.ExitTransition.None,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer { alpha = (1f - dismissProgress * 2.4f).coerceIn(0f, 1f) },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedContent(
                    targetState = currentImage.alt.trim(),
                    transitionSpec = {
                        val spec = if (motion) {
                            fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                                fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                        } else {
                            androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                        }
                        spec.using(
                            SizeTransform(clip = false) { _, _ ->
                                if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                            },
                        )
                    },
                    label = "viewerAltCaption",
                ) { altText ->
                    if (altText.isNotEmpty()) {
                        Text(
                            text = altText,
                            style = MiuixTheme.textStyles.footnote1,
                            color = chromeFgColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .squircleSurface(color = chromeBgColor, cornerRadius = CandyRadius.Compact)
                                .squircleBorder(width = CandyStroke.Hairline, color = chromeStrokeColor, cornerRadius = CandyRadius.Compact)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                val barShape = RoundedCornerShape(28.dp)
                Row(
                    modifier = Modifier
                        .clip(barShape)
                        .background(chromeBgColor)
                        .border(CandyStroke.Hairline, chromeStrokeColor, barShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ViewerToolbarAction(
                        iconRes = R.drawable.ic_save,
                        label = stringResource(R.string.image_viewer_action_save),
                        contentDescription = stringResource(R.string.image_viewer_save),
                        fgColor = chromeFgColor,
                        busy = saving,
                        onClick = {
                            if (saving) return@ViewerToolbarAction
                            saving = true
                            scope.launch {
                                val ok = saveMarkdownImageToGallery(context, currentImage.url)
                                saving = false
                                if (ok) {
                                    feedback.showMessage(savedMsg)
                                } else {
                                    feedback.showMessage(saveFailedMsg, isError = true)
                                }
                            }
                        },
                    )
                    ViewerToolbarAction(
                        iconRes = R.drawable.ic_share,
                        label = stringResource(R.string.image_viewer_action_share),
                        contentDescription = stringResource(R.string.image_viewer_share),
                        fgColor = chromeFgColor,
                        busy = sharing,
                        onClick = {
                            if (sharing) return@ViewerToolbarAction
                            sharing = true
                            scope.launch {
                                val ok = shareMarkdownImage(context, currentImage.url)
                                sharing = false
                                if (!ok) {
                                    feedback.showMessage(shareFailedMsg, isError = true)
                                }
                            }
                        },
                    )
                    ViewerToolbarAction(
                        iconRes = R.drawable.ic_link,
                        label = stringResource(R.string.image_viewer_action_copy),
                        contentDescription = stringResource(R.string.image_viewer_copy_link),
                        fgColor = chromeFgColor,
                        onClick = {
                            copyTextWithFeedback(context, imageLinkLabel, currentImage.url)
                        },
                    )
                    ViewerToolbarAction(
                        iconRes = R.drawable.ic_external_link,
                        label = stringResource(R.string.image_viewer_action_open),
                        contentDescription = stringResource(R.string.image_viewer_open_browser),
                        fgColor = chromeFgColor,
                        onClick = {
                            uriHandler.openUri(currentImage.url)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomableImagePage(
    image: MarkdownGalleryImage,
    isCurrentPage: Boolean,
    resetZoomNonce: Int,
    lightCanvas: Boolean,
    onScaleChange: (Float) -> Unit,
    onDismissProgressChange: (Float) -> Unit,
    onSingleTap: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val motion = rememberMotionEnabled()
    val sharedHttp = io.candy.tick.core.ui.LocalImageHttpClient.current
    val imageLoader = remember(context, sharedHttp) { getMarkdownImageLoader(context, sharedHttp) }

    var retryNonce by remember(image.url) { mutableIntStateOf(0) }
    val request = remember(context, resources, image.url, retryNonce, motion) {
        val dm = resources.displayMetrics
        val hiResMaxPx = maxOf(dm.widthPixels * 2, 2048).coerceAtMost(3840)
        val isSvg = isLikelySvgUrl(image.url)
        ImageRequest.Builder(context)
            .data(image.url)
            .crossfade(if (motion) Motion.MICRO else 0)
            .apply {
                if (retryNonce > 0) {
                    memoryCacheKey("${image.url}#retry=$retryNonce")
                    diskCachePolicy(CachePolicy.WRITE_ONLY)
                }
                if (isSvg) {
                    size(coil3.size.Size(Dimension.Pixels(hiResMaxPx), Dimension.Undefined))
                } else {
                    size(coil3.size.Size(Dimension.Pixels(hiResMaxPx), Dimension.Pixels(hiResMaxPx)))
                }
                scale(Scale.FIT)
            }
            .build()
    }
    val painter = rememberAsyncImagePainter(model = request, imageLoader = imageLoader)
    val painterState by painter.state.collectAsState()

    var showLoading by remember(image.url, retryNonce) { mutableStateOf(false) }
    LaunchedEffect(painterState) {
        if (painterState is AsyncImagePainter.State.Loading) {
            delay(100L)
            showLoading = true
        } else {
            showLoading = false
        }
    }

    // 逐帧手势同步读写，消除高频 launch(snapTo) 的协程竞态；双击与松手回弹走单通道 animJob
    var scale by remember(image.url) { mutableFloatStateOf(1f) }
    var offsetX by remember(image.url) { mutableFloatStateOf(0f) }
    var offsetY by remember(image.url) { mutableFloatStateOf(0f) }
    var dismissY by remember(image.url) { mutableFloatStateOf(0f) }
    var animJob by remember(image.url) { mutableStateOf<Job?>(null) }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            animJob?.cancel()
            scale = 1f
            offsetX = 0f
            offsetY = 0f
            dismissY = 0f
        }
    }

    // 响应顶栏倍率胶囊一键复位至 1×
    LaunchedEffect(resetZoomNonce) {
        if (resetZoomNonce > 0 && isCurrentPage && scale > 1.01f) {
            animJob?.cancel()
            val startScale = scale
            val startX = offsetX
            val startY = offsetY
            onScaleChange(1f)
            if (motion) {
                animJob = scope.launch {
                    animate(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                    ) { t, _ ->
                        scale = startScale + (1f - startScale) * t
                        offsetX = startX * (1f - t)
                        offsetY = startY * (1f - t)
                    }
                }
            } else {
                scale = 1f
                offsetX = 0f
                offsetY = 0f
            }
        }
    }

    val dismissThresholdPx = with(density) { 112.dp.toPx() }
    val maxScale = 4f
    val doubleTapScale = 2.5f

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val viewportW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewportH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        fun clampOffsets(targetScale: Float, rawX: Float, rawY: Float): Offset {
            if (targetScale <= 1f) return Offset.Zero
            val intrinsic = painter.intrinsicSize
            val (baseW, baseH) = if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
                val fitScale = minOf(viewportW / intrinsic.width, viewportH / intrinsic.height)
                intrinsic.width * fitScale to intrinsic.height * fitScale
            } else {
                viewportW to viewportH
            }
            val maxX = ((baseW * targetScale - viewportW) / 2f).coerceAtLeast(0f)
            val maxY = ((baseH * targetScale - viewportH) / 2f).coerceAtLeast(0f)
            return Offset(
                x = rawX.coerceIn(-maxX, maxX),
                y = rawY.coerceIn(-maxY, maxY),
            )
        }

        val gestureModifier = Modifier
            .pointerInput(image.url, viewportW, viewportH, motion) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = { tapOffset ->
                        animJob?.cancel()
                        val startScale = scale
                        val startX = offsetX
                        val startY = offsetY
                        val targetScale = if (startScale > 1.05f) 1f else doubleTapScale
                        val targetOffset = if (targetScale <= 1f) {
                            Offset.Zero
                        } else {
                            val dxFromCenter = tapOffset.x - viewportW / 2f
                            val dyFromCenter = tapOffset.y - viewportH / 2f
                            val factor = targetScale / startScale
                            clampOffsets(
                                targetScale,
                                (startX - dxFromCenter) * factor + dxFromCenter,
                                (startY - dyFromCenter) * factor + dyFromCenter,
                            )
                        }
                        onScaleChange(targetScale)
                        if (motion) {
                            animJob = scope.launch {
                                animate(
                                    initialValue = 0f,
                                    targetValue = 1f,
                                    animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                                ) { t, _ ->
                                    scale = startScale + (targetScale - startScale) * t
                                    offsetX = startX + (targetOffset.x - startX) * t
                                    offsetY = startY + (targetOffset.y - startY) * t
                                }
                            }
                        } else {
                            scale = targetScale
                            offsetX = targetOffset.x
                            offsetY = targetOffset.y
                        }
                    },
                )
            }
            .pointerInput(image.url, viewportW, viewportH, motion) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    animJob?.cancel()
                    var gestureMode = 0 // 0=undecided, 1=transform, 2=dismissDrag
                    var accumPanX = 0f
                    var accumPanY = 0f

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pressedCount >= 2) {
                            gestureMode = 1
                        } else if (gestureMode == 0 && (panChange.x != 0f || panChange.y != 0f)) {
                            accumPanX += panChange.x
                            accumPanY += panChange.y
                            val totalDist = kotlin.math.hypot(accumPanX.toDouble(), accumPanY.toDouble()).toFloat()
                            if (totalDist > viewConfiguration.touchSlop * 0.5f) {
                                if (scale > 1.01f) {
                                    gestureMode = 1
                                } else if (accumPanY > 0f && abs(accumPanY) > abs(accumPanX) * 1.25f) {
                                    gestureMode = 2
                                }
                            }
                        }

                        when (gestureMode) {
                            1 -> {
                                val oldScale = scale
                                val newScale = (oldScale * zoomChange).coerceIn(0.85f, maxScale)
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val cx = if (centroid.isSpecified) centroid.x - viewportW / 2f else 0f
                                val cy = if (centroid.isSpecified) centroid.y - viewportH / 2f else 0f
                                val scaleRatio = if (oldScale > 0f) newScale / oldScale else 1f
                                val rawX = (offsetX - cx) * scaleRatio + cx + panChange.x
                                val rawY = (offsetY - cy) * scaleRatio + cy + panChange.y
                                val clamped = clampOffsets(newScale.coerceAtLeast(1f), rawX, rawY)

                                scale = newScale
                                offsetX = clamped.x
                                offsetY = clamped.y
                                onScaleChange(newScale)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }

                            2 -> {
                                val newDismissY = (dismissY + panChange.y).coerceAtLeast(0f)
                                dismissY = newDismissY
                                onDismissProgressChange((newDismissY / (dismissThresholdPx * 1.8f)).coerceIn(0f, 1f))
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    // 手指全部抬起后的收尾处理
                    if (gestureMode == 2) {
                        if (dismissY >= dismissThresholdPx) {
                            onDismiss()
                        } else {
                            val startDismiss = dismissY
                            if (motion) {
                                animJob = scope.launch {
                                    animate(
                                        initialValue = startDismiss,
                                        targetValue = 0f,
                                        animationSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                                    ) { v, _ ->
                                        dismissY = v
                                        onDismissProgressChange((v / (dismissThresholdPx * 1.8f)).coerceIn(0f, 1f))
                                    }
                                }
                            } else {
                                dismissY = 0f
                                onDismissProgressChange(0f)
                            }
                        }
                    } else if (scale < 1f) {
                        val startScale = scale
                        val startX = offsetX
                        val startY = offsetY
                        onScaleChange(1f)
                        if (motion) {
                            animJob = scope.launch {
                                animate(
                                    initialValue = 0f,
                                    targetValue = 1f,
                                    animationSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                                ) { t, _ ->
                                    scale = startScale + (1f - startScale) * t
                                    offsetX = startX * (1f - t)
                                    offsetY = startY * (1f - t)
                                }
                            }
                        } else {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
            }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(gestureModifier),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painter,
                contentDescription = image.alt.takeIf { it.isNotBlank() },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val dismissScale = (1f - (dismissY / (dismissThresholdPx * 5f)).coerceIn(0f, 0.16f))
                        val effectiveScale = scale * dismissScale
                        scaleX = effectiveScale
                        scaleY = effectiveScale
                        translationX = offsetX
                        translationY = offsetY + dismissY
                    },
            )

            AnimatedVisibility(
                visible = showLoading && painterState is AsyncImagePainter.State.Loading,
                enter = if (motion) fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) else androidx.compose.animation.EnterTransition.None,
                exit = if (motion) fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) else androidx.compose.animation.ExitTransition.None,
            ) {
                LoadingDots(
                    size = 22.dp,
                    color = MiuixTheme.colorScheme.primary,
                    contentDescription = null,
                )
            }

            if (painterState is AsyncImagePainter.State.Error) {
                val fg = if (lightCanvas) Color(0xFF111622) else Color(0xFFEEF1F6)
                val pillBg = if (lightCanvas) Color(0xFFEAEFF5) else Color(0xFF252A34)
                val pillStroke = if (lightCanvas) Color(0x1F111622) else Color.White.copy(alpha = 0.14f)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(
                        text = stringResource(R.string.image_viewer_load_failed),
                        style = MiuixTheme.textStyles.body2,
                        color = fg.copy(alpha = 0.78f),
                    )
                    val retrySrc = remember { MutableInteractionSource() }
                    val retryIndication = LocalIndication.current
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(
                                interactionSource = retrySrc,
                                indication = null,
                                role = Role.Button,
                            ) { retryNonce++ },
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .then(if (motion) Modifier.pressable(retrySrc, SinkFeedback()) else Modifier)
                                .clip(CircleShape)
                                .background(pillBg)
                                .border(CandyStroke.Hairline, pillStroke, CircleShape)
                                .indication(retrySrc, retryIndication)
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.retry),
                                style = MiuixTheme.textStyles.body2,
                                color = fg,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerCircleAction(
    iconRes: Int,
    contentDescription: String,
    bgColor: Color,
    fgColor: Color,
    strokeColor: Color,
    onClick: () -> Unit,
) {
    val pressSrc = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    val motion = rememberMotionEnabled()
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .clickable(
                interactionSource = pressSrc,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .then(if (motion) Modifier.pressable(pressSrc, SinkFeedback()) else Modifier)
                .clip(CircleShape)
                .background(bgColor)
                .border(CandyStroke.Hairline, strokeColor, CircleShape)
                .indication(pressSrc, indication),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ViewerToolbarAction(
    iconRes: Int,
    label: String,
    contentDescription: String,
    fgColor: Color,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val pressSrc = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    val motion = rememberMotionEnabled()
    val activeBusy = rememberMinDwellBusy(busy)
    val enabled = !busy
    val itemShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 60.dp)
            .heightIn(min = 48.dp)
            .then(if (motion && enabled) Modifier.pressable(pressSrc, SinkFeedback()) else Modifier)
            .clip(itemShape)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .clickable(
                enabled = enabled,
                interactionSource = pressSrc,
                indication = indication,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier.size(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = activeBusy,
                transitionSpec = {
                    if (motion) {
                        fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                            fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate))
                    } else {
                        androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    }
                },
                label = "viewerActionBusy",
            ) { isBusy ->
                if (isBusy) {
                    LoadingDots(size = 14.dp, color = fgColor, contentDescription = null)
                } else {
                    Icon(
                        imageVector = ImageVector.vectorResource(iconRes),
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                lineHeightStyle = OpticalCenterLineHeightStyle,
            ),
            color = fgColor.copy(alpha = if (activeBusy) 0.65f else 0.90f),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ViewerPillBadge(
    text: String,
    bgColor: Color,
    fgColor: Color,
    strokeColor: Color,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val motion = rememberMotionEnabled()
    if (onClick == null) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(bgColor)
                .border(CandyStroke.Hairline, strokeColor, CircleShape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                color = fgColor,
                maxLines = 1,
            )
        }
    } else {
        val pressSrc = remember { MutableInteractionSource() }
        val indication = LocalIndication.current
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics {
                    if (contentDescription != null) this.contentDescription = contentDescription
                    this.role = Role.Button
                }
                .clickable(
                    interactionSource = pressSrc,
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .then(if (motion) Modifier.pressable(pressSrc, SinkFeedback()) else Modifier)
                    .clip(CircleShape)
                    .background(bgColor)
                    .border(CandyStroke.Hairline, strokeColor, CircleShape)
                    .indication(pressSrc, indication)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = fgColor,
                    maxLines = 1,
                )
            }
        }
    }
}

private data class ResolvedImagePayload(
    val bytes: ByteArray,
    val mimeType: String,
    val extension: String,
)

private suspend fun resolveImagePayload(context: Context, rawUrl: String): ResolvedImagePayload? =
    withContext(Dispatchers.IO) {
        val url = stripCandyImageHints(rawUrl).trim()
        if (!isAllowedImageUrl(url)) return@withContext null

        // SVG 图表（如 Star History）光栅化为高清 PNG，保证系统相册与聊天应用可正常预览
        if (isLikelySvgUrl(url)) {
            return@withContext renderToPngPayload(context, url)
        }

        val rawBytes: ByteArray = when {
            url.startsWith("data:image/", ignoreCase = true) -> {
                val comma = url.indexOf(',')
                if (comma < 0) return@withContext null
                val header = url.substring(0, comma).lowercase()
                val payload = url.substring(comma + 1)
                if (";base64" in header) {
                    runCatching { Base64.decode(payload, Base64.DEFAULT) }.getOrNull() ?: return@withContext null
                } else {
                    payload.toByteArray(Charsets.UTF_8)
                }
            }
            else -> {
                // 优先命中 Coil 磁盘缓存，免去二次网络下载，同时保留 GIF / WebP 原始动图字节
                val cachedBytes = runCatching {
                    val loader = getMarkdownImageLoader(context)
                    loader.diskCache?.openSnapshot(url)?.use { snapshot ->
                        snapshot.data.toFile().readBytes()
                    }
                }.getOrNull()
                cachedBytes ?: fetchImageBytes(context, url) ?: return@withContext null
            }
        }

        if (rawBytes.isEmpty()) return@withContext null
        val (mime, ext) = detectImageFormat(rawBytes, url)
        if (mime == "image/svg+xml") {
            return@withContext renderToPngPayload(context, url)
        }
        ResolvedImagePayload(bytes = rawBytes, mimeType = mime, extension = ext)
    }

private suspend fun renderToPngPayload(context: Context, url: String): ResolvedImagePayload? {
    val loader = getMarkdownImageLoader(context)
    val req = ImageRequest.Builder(context)
        .data(url)
        .size(coil3.size.Size(Dimension.Pixels(2048), Dimension.Undefined))
        .scale(Scale.FIT)
        .build()
    val result = runCatching { loader.execute(req) }.getOrNull() as? SuccessResult ?: return null
    val bitmap = runCatching { result.image.toBitmap() }.getOrNull() ?: return null
    val out = java.io.ByteArrayOutputStream()
    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
    return ResolvedImagePayload(bytes = out.toByteArray(), mimeType = "image/png", extension = "png")
}

private fun fetchImageBytes(context: Context, url: String): ByteArray? {
    val client = (context.applicationContext as? CandyTickApp)?.container?.httpClient ?: return null
    return runCatching {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body.bytes()
        }
    }.getOrNull()
}

private fun detectImageFormat(bytes: ByteArray, url: String): Pair<String, String> {
    if (bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
    ) {
        return "image/png" to "png"
    }
    if (bytes.size >= 3 &&
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
    ) {
        return "image/jpeg" to "jpg"
    }
    if (bytes.size >= 6) {
        val header6 = String(bytes, 0, 6, Charsets.US_ASCII)
        if (header6 == "GIF87a" || header6 == "GIF89a") {
            return "image/gif" to "gif"
        }
    }
    if (bytes.size >= 12) {
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val webp = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff == "RIFF" && webp == "WEBP") {
            return "image/webp" to "webp"
        }
    }
    val headText = String(bytes, 0, minOf(bytes.size, 256), Charsets.UTF_8).trimStart()
    if (headText.startsWith("<svg", ignoreCase = true) || "<svg" in headText.lowercase()) {
        return "image/svg+xml" to "svg"
    }
    val lower = url.substringBefore('?').substringBefore('#').lowercase()
    return when {
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg" to "jpg"
        lower.endsWith(".webp") -> "image/webp" to "webp"
        lower.endsWith(".gif") -> "image/gif" to "gif"
        else -> "image/png" to "png"
    }
}

private suspend fun saveMarkdownImageToGallery(context: Context, url: String): Boolean {
    val payload = resolveImagePayload(context, url) ?: return false
    return withContext(Dispatchers.IO) {
        val fileName = "CandyTick_${System.currentTimeMillis()}.${payload.extension}"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, payload.mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CandyTick")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(payload.bytes)
                out.flush()
            } ?: throw IOException("Unable to open MediaStore output stream")
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            true
        } catch (_: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Throwable) {
            }
            false
        }
    }
}

private suspend fun shareMarkdownImage(context: Context, url: String): Boolean {
    val payload = resolveImagePayload(context, url) ?: return false
    val sharedFile = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shares").apply { mkdirs() }
            // 清理较早遗留的分享图片临时文件，控制缓存占用
            val cutoff = System.currentTimeMillis() - 10 * 60 * 1000L
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith("img_") && f.lastModified() < cutoff) f.delete()
            }
            File(dir, "img_${System.currentTimeMillis()}.${payload.extension}").apply {
                writeBytes(payload.bytes)
            }
        }.getOrNull()
    } ?: return false

    return withContext(Dispatchers.Main) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", sharedFile)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = payload.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, context.getString(R.string.image_viewer_share)).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
