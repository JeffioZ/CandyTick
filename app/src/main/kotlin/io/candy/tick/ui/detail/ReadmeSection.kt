package io.candy.tick.ui.detail

import io.candy.tick.util.runQuietly
import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.candy.tick.R
import io.candy.tick.data.GitHubApi
import io.candy.tick.data.ReadmeDocument
import io.candy.tick.data.SourceError
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.SKELETON_STATIC_ALPHA
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sourceErrorText
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.util.ReadmeHtmlBuilder
import io.candy.tick.util.ReadmeLinkAction
import io.candy.tick.util.ReadmeLinkResolver
import io.candy.tick.util.ReadmeThemeColors
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val README_CONTENT_KEY = "readme:content"

/** 进程级 README 最终高度缓存（key 含屏幕宽度），二次进入同一文档首帧即按最终高度分配，避免图片加载撑大 WebView 触发硬件层重建闪烁 */
private val readmeHeightCache = android.util.LruCache<String, Int>(64)

internal fun clearReadmeHeightCache() {
    readmeHeightCache.evictAll()
}

/**
 * 页面级 WebView 持有者：跨 Tab 切换（README ↔ 发布 ↔ 提交）复用同一个已渲染好的 WebView 实例与高度，
 * 切回 README 时 0ms 瞬时展示、不重刷 HTML、不闪骨架图；仅在离开详情页时才真正销毁。
 */
internal class ReadmeWebViewHolder {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: ReadmeWebView? = null
    private var lastSurfaceArgb: Int? = null
    @Volatile
    private var disposed = false
    @Volatile
    private var loadGen = 0
    private var pendingFinishRunnable: Runnable? = null
    private var pendingSafetyRunnable: Runnable? = null
    private var currentHeightCacheKey: String? = null
    private var preseededHeightDp: Int = 0
    private var pageFinishedForGen: Boolean = false

    var lastLoadKey: String? by mutableStateOf(null)
    var lastDocPath: String? = null
    var lastHeightDp: Int by mutableIntStateOf(0)
    var pageReady: Boolean by mutableStateOf(false)
    var domReadyGen: Int by mutableIntStateOf(0)
    var recoveryEpoch: Int by mutableIntStateOf(0)

    fun currentLoadGen(): Int = loadGen
    var appliedLang: String? = null
    var hasAppliedDomTranslations: Boolean = false

    var onScrollCallback: ((Int) -> Unit)? = null
    var onLinkClickCallback: ((String) -> Unit)? = null
    @Volatile
    var interceptRequestCallback: ((String) -> WebResourceResponse?)? = null

    fun loadIfNeeded(
        wv: ReadmeWebView,
        docPath: String,
        loadKey: String,
        heightCacheKey: String,
        baseUrl: String,
        wrappedHtml: String,
    ) {
        if (lastLoadKey == loadKey) return
        // 同路径静默刷新（如缓存命中后后台拉到新版）直接原地替换，不回退骨架避免闪烁
        val isSilentSameDocUpdate = pageReady && lastDocPath == docPath
        lastLoadKey = loadKey
        lastDocPath = docPath
        currentHeightCacheKey = heightCacheKey
        pageFinishedForGen = false
        val cachedHeight = readmeHeightCache.get(heightCacheKey) ?: 0
        preseededHeightDp = cachedHeight
        if (cachedHeight > 0 && !isSilentSameDocUpdate) {
            lastHeightDp = cachedHeight
        }
        if (!isSilentSameDocUpdate) {
            pageReady = false
        }
        appliedLang = null
        hasAppliedDomTranslations = false
        loadGen++
        val expectedGen = loadGen
        pendingFinishRunnable?.let(mainHandler::removeCallbacks)
        pendingFinishRunnable = null
        pendingSafetyRunnable?.let(mainHandler::removeCallbacks)
        // 硬超时兜底：即便外部慢图阻塞 onPageFinished 也保证不会永久卡在骨架图
        val safety = Runnable {
            if (!disposed && expectedGen == loadGen) {
                if (!pageReady) pageReady = true
                if (domReadyGen != expectedGen) domReadyGen = expectedGen
            }
        }
        pendingSafetyRunnable = safety
        mainHandler.postDelayed(safety, 1500L)
        wv.loadDataWithBaseURL(baseUrl, wrappedHtml, "text/html", "UTF-8", null)
    }

    fun syncSurfaceBackground(wv: ReadmeWebView, surfaceArgb: Int) {
        if (lastSurfaceArgb == surfaceArgb) return
        lastSurfaceArgb = surfaceArgb
        wv.setBackgroundColor(surfaceArgb)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun acquire(context: Context, surfaceArgb: Int): ReadmeWebView {
        val existing = webView
        if (existing != null && !disposed) {
            (existing.parent as? ViewGroup)?.removeView(existing)
            syncSurfaceBackground(existing, surfaceArgb)
            existing.onResume()
            // 复挂瞬间先归零滚动，并在挂树完成当前帧布局后校准 JS 滚动与高度，防止顶部裁切或慢图高度滞后
            existing.scrollTo(0, 0)
            existing.post {
                if (!disposed) {
                    existing.scrollTo(0, 0)
                    existing.evaluateJavascript(
                        "window.scrollTo(0,0);window.__candyReportHeight && window.__candyReportHeight();",
                        null,
                    )
                }
            }
            existing.requestLayout()
            return existing
        }
        lastSurfaceArgb = surfaceArgb
        val created = ReadmeWebView(context).apply {
            setBackgroundColor(surfaceArgb)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                loadsImagesAutomatically = true
                blockNetworkImage = false
                builtInZoomControls = false
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            addJavascriptInterface(
                ReadmeJsBridge(
                    onHeight = { h ->
                        if (h <= 0) return@ReadmeJsBridge
                        val expectedGen = loadGen
                        mainHandler.post {
                            if (disposed || expectedGen != loadGen) return@post
                            val nextH = h + 8
                            // 预填高度期间（页面与图片尚未全部完成前）禁止先缩回纯文字高度再撑大，避免二次 resize 闪烁
                            if (!pageFinishedForGen && preseededHeightDp > 0 && nextH < preseededHeightDp) {
                                if (!pageReady) pageReady = true
                                if (domReadyGen != expectedGen) domReadyGen = expectedGen
                                return@post
                            }
                            lastHeightDp = nextH
                            currentHeightCacheKey?.let { readmeHeightCache.put(it, nextH) }
                            if (!pageReady) pageReady = true
                            if (domReadyGen != expectedGen) domReadyGen = expectedGen
                        }
                    },
                    onScroll = { y ->
                        mainHandler.post {
                            if (!disposed) onScrollCallback?.invoke(y)
                        }
                    },
                ),
                ReadmeHtmlBuilder.JS_BRIDGE_NAME,
            )
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val url = request?.url?.toString() ?: return false
                    onLinkClickCallback?.invoke(url)
                    return true
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    if (disposed) return null
                    val url = request?.url?.toString() ?: return null
                    return interceptRequestCallback?.invoke(url)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val expectedGen = loadGen
                    pendingFinishRunnable?.let(mainHandler::removeCallbacks)
                    val runnable = Runnable {
                        if (!disposed && expectedGen == loadGen) {
                            pageFinishedForGen = true
                            if (preseededHeightDp > 0) {
                                view?.evaluateJavascript(
                                    "window.__candyReportHeight && window.__candyReportHeight();",
                                    null,
                                )
                            }
                            if (!pageReady) pageReady = true
                            if (domReadyGen != expectedGen) domReadyGen = expectedGen
                        }
                    }
                    pendingFinishRunnable = runnable
                    mainHandler.postDelayed(runnable, 160L)
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    // 长时间后台后系统回收了 Chromium 渲染进程：销毁僵尸 WebView 并触发 Compose 自动重建加载
                    mainHandler.post {
                        if (disposed) return@post
                        val dead = webView
                        webView = null
                        lastSurfaceArgb = null
                        lastLoadKey = null
                        pageReady = false
                        domReadyGen = 0
                        appliedLang = null
                        hasAppliedDomTranslations = false
                        if (dead != null) {
                            (dead.parent as? ViewGroup)?.removeView(dead)
                            dead.removeJavascriptInterface(ReadmeHtmlBuilder.JS_BRIDGE_NAME)
                            runQuietly { dead.destroy() }
                        }
                        recoveryEpoch++
                    }
                    return true
                }
            }
        }
        webView = created
        return created
    }

    fun current(): ReadmeWebView? = webView?.takeUnless { disposed }

    fun pause() {
        webView?.onPause()
        // 若文档尚未完成首帧渲染就被切走/退场，清空 loadKey 确保下次返回时重新加载而不留白
        if (!pageReady) lastLoadKey = null
    }

    fun resume() {
        webView?.onResume()
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        pendingFinishRunnable?.let(mainHandler::removeCallbacks)
        pendingFinishRunnable = null
        pendingSafetyRunnable?.let(mainHandler::removeCallbacks)
        pendingSafetyRunnable = null
        onScrollCallback = null
        onLinkClickCallback = null
        interceptRequestCallback = null
        val wv = webView
        webView = null
        lastSurfaceArgb = null
        if (wv != null) {
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.removeJavascriptInterface(ReadmeHtmlBuilder.JS_BRIDGE_NAME)
            wv.stopLoading()
            wv.onPause()
            mainHandler.post { runQuietly { wv.destroy() } }
        }
    }
}

/**
 * 仓库详情页 README Tab 内容区：
 * - 多语言/子文档面包屑（支持一步返回或回到主 README、在 GitHub 打开）
 * - 无 README 空态 / 无缓存错误重试态 / 缓存降级弱提示
 * - 系统 WebView（零第三方依赖）+ Miuix 亮暗色主题 CSS 注入 + 跨 Tab 复用防闪 + 锚点定位 + DOM 无损翻译桥
 */
internal fun LazyListScope.readmeSection(
    state: DetailViewModel.UiState,
    owner: String,
    repo: String,
    githubApi: GitHubApi,
    webViewHolder: ReadmeWebViewHolder,
    contentModifier: Modifier,
    allowWebView: Boolean,
    isExiting: Boolean,
    showLoadingPlaceholder: Boolean,
    translateEnabled: Boolean,
    targetLang: String,
    onRequestTranslateBlocks: suspend (List<Pair<Int, String>>, suspend (Map<Int, String>) -> Unit) -> Boolean,
    onStopTranslate: () -> Unit,
    onTranslatingChange: (Boolean) -> Unit,
    onLinkClick: (ReadmeLinkAction) -> Unit,
    onScrollToWebOffsetPx: (Int) -> Unit,
    onAnchorConsumed: () -> Unit,
    onNavigateBack: () -> Unit,
    onResetToMain: () -> Unit,
    onRetry: () -> Unit,
    onOpenOnGitHub: (String) -> Unit,
) {
    val inSubDoc = state.readmeStack.isNotEmpty() || state.readmeTargetPath != null
    val doc = state.readme
    when {
        // 无缓存且明确无 README（404 / 空仓库）
        doc == null && state.readmeNotFound && !state.readmeLoading -> {
            item(key = "readme:empty", contentType = DetailViewModel.DetailTab.README) {
                StatusPage(
                    compact = true,
                    isError = false,
                    title = stringResource(R.string.readme_empty_title),
                    subtitle = stringResource(R.string.readme_empty_subtitle),
                    actionLabel = if (inSubDoc) stringResource(R.string.readme_back_to_main) else null,
                    onAction = if (inSubDoc) onResetToMain else null,
                    modifier = contentModifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        }

        // 无缓存且加载失败
        doc == null && state.readmeError != null && !state.readmeLoading -> {
            val err: SourceError = state.readmeError
            item(key = "readme:error", contentType = DetailViewModel.DetailTab.README) {
                val title = state.readmeTargetPath?.let {
                    stringResource(R.string.readme_subdoc_load_failed, it)
                } ?: stringResource(R.string.readme_load_failed)
                Column(
                    modifier = contentModifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StatusPage(
                        compact = true,
                        isError = true,
                        title = title,
                        subtitle = sourceErrorText(err),
                        actionLabel = stringResource(R.string.retry),
                        onAction = onRetry,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (inSubDoc) {
                        Spacer(Modifier.height(4.dp))
                        io.candy.tick.ui.common.CompactTextAction(
                            onClick = onResetToMain,
                            alignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.readme_back_to_main),
                                color = MiuixTheme.colorScheme.primaryVariant,
                                style = MiuixTheme.textStyles.body2,
                            )
                        }
                    }
                }
            }
        }

        // 已有文档或无缓存首屏骨架已过宽限期：统一挂载同一张 Card（同一 key），
        // 避免 doc == null → doc != null 时销毁旧骨架卡、重建内容卡导致外框闪烁或骨架断档
        doc != null || (state.readmeLoading && showLoadingPlaceholder) -> {
            item(key = README_CONTENT_KEY, contentType = DetailViewModel.DetailTab.README) {
                ReadmeDocumentCard(
                    document = doc,
                    owner = owner,
                    repo = repo,
                    githubApi = githubApi,
                    webViewHolder = webViewHolder,
                    allowWebView = allowWebView,
                    isExiting = isExiting,
                    showLoadingPlaceholder = showLoadingPlaceholder,
                    isStale = state.readmeStale,
                    inSubDoc = inSubDoc,
                    hasDeepStack = state.readmeStack.size > 1,
                    pendingAnchor = state.pendingReadmeAnchor,
                    translateEnabled = translateEnabled,
                    targetLang = targetLang,
                    onRequestTranslateBlocks = onRequestTranslateBlocks,
                    onStopTranslate = onStopTranslate,
                    onTranslatingChange = onTranslatingChange,
                    onLinkClick = onLinkClick,
                    onScrollToWebOffsetPx = onScrollToWebOffsetPx,
                    onAnchorConsumed = onAnchorConsumed,
                    onNavigateBack = onNavigateBack,
                    onOpenOnGitHub = onOpenOnGitHub,
                    onRetry = onRetry,
                    modifier = contentModifier,
                )
            }
        }
    }
}

@Composable
private fun ReadmeSubDocHeader(
    currentPath: String,
    hasDeepStack: Boolean,
    githubUrl: String?,
    onBack: () -> Unit,
    onOpenOnGitHub: (String) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 左侧主色实底胶囊按钮：外层补足 ≥48dp 触控热区，内层胶囊自绘按压染色防直角灰条泄漏
            val (backPressSrc, backPressBg) = io.candy.tick.ui.common.rememberRowPressTint(
                surface = scheme.primaryContainer,
            )
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(
                        interactionSource = backPressSrc,
                        indication = null,
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClick = onBack,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(CandyRadius.Pill))
                        .background(backPressBg)
                        .padding(start = 8.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_back),
                        contentDescription = stringResource(R.string.readme_back_step),
                        tint = scheme.primaryVariant,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(if (hasDeepStack) R.string.readme_back_step else R.string.readme_back_to_main),
                        color = scheme.primaryVariant,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
            // 中间等宽文件名：纯标题展示，与左侧胶囊和右侧图标形成清晰层级区分
            Text(
                text = currentPath,
                color = scheme.onSurface,
                style = io.candy.tick.ui.theme.MonoTokenStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            // 右侧次级外链图标按钮（48dp 触控热区）
            if (githubUrl != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onOpenOnGitHub(githubUrl) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_external_link),
                        contentDescription = stringResource(R.string.readme_open_on_github),
                        tint = scheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CandyStroke.Hairline)
                .background(scheme.dividerLine),
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReadmeDocumentCard(
    document: ReadmeDocument?,
    owner: String,
    repo: String,
    githubApi: GitHubApi,
    webViewHolder: ReadmeWebViewHolder,
    allowWebView: Boolean,
    isExiting: Boolean,
    showLoadingPlaceholder: Boolean,
    isStale: Boolean,
    inSubDoc: Boolean,
    hasDeepStack: Boolean,
    pendingAnchor: String?,
    translateEnabled: Boolean,
    targetLang: String,
    onRequestTranslateBlocks: suspend (List<Pair<Int, String>>, suspend (Map<Int, String>) -> Unit) -> Boolean,
    onStopTranslate: () -> Unit,
    onTranslatingChange: (Boolean) -> Unit,
    onLinkClick: (ReadmeLinkAction) -> Unit,
    onScrollToWebOffsetPx: (Int) -> Unit,
    onAnchorConsumed: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenOnGitHub: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val density = LocalDensity.current
    val isDark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val cardColor = scheme.surfaceContainer
    val themeColors = remember(scheme, semantic, isDark) {
        ReadmeThemeColors(
            isDark = isDark,
            textHex = scheme.onSurface.toCssHex(),
            mutedTextHex = scheme.onSurfaceVariantSummary.toCssHex(),
            linkHex = scheme.primaryVariant.toCssHex(),
            surfaceHex = cardColor.toCssHex(),
            subtleSurfaceHex = scheme.surfaceContainerHigh.toCssHex(),
            borderHex = scheme.dividerLine.toCssRgba(),
            accentHex = scheme.primary.toCssHex(),
            noteHex = semantic.info.toCssHex(),
            tipHex = semantic.success.toCssHex(),
            importantHex = scheme.primaryVariant.toCssHex(),
            warningHex = semantic.warning.toCssHex(),
            cautionHex = semantic.error.toCssHex(),
        )
    }

    val wrappedHtml = remember(document?.html, themeColors) {
        document?.let { ReadmeHtmlBuilder.wrap(it.html, themeColors) }
    }
    val baseUrl = remember(owner, repo, document?.branch, document?.path) {
        document?.let { ReadmeLinkResolver.baseUrlFor(owner, repo, it.branch, it.path) }
    }
    // 确定性 loadKey（绝不对含随机 CSP nonce 的 wrappedHtml 求哈希），保证跨 Tab 切换 0ms 复用且保留已翻译状态
    val loadKey = remember(baseUrl, document?.html, themeColors) {
        if (baseUrl != null && document != null) {
            "$baseUrl|${document.html.hashCode()}|${document.html.length}|${themeColors.hashCode()}"
        } else null
    }
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val heightCacheKey = remember(loadKey, screenWidthDp) { loadKey?.let { "$it|w$screenWidthDp" } }

    val pageReady = document != null && webViewHolder.pageReady &&
        (webViewHolder.lastLoadKey == loadKey || webViewHolder.lastDocPath == document.path)
    // 同路径静默刷新时骨架保持隐藏（pageReady=true），但翻译与锚点必须等当前 loadGen 的新 DOM 就绪后再触发
    val domReady = loadKey != null && webViewHolder.lastLoadKey == loadKey &&
        webViewHolder.domReadyGen > 0 &&
        webViewHolder.domReadyGen == webViewHolder.currentLoadGen()
    val contentHeightDp = if (document != null) webViewHolder.lastHeightDp else 0
    var translateProgress by remember(loadKey, targetLang) { mutableStateOf<Pair<Int, Int>?>(null) }
    var webContainerTopPx by remember { mutableIntStateOf(0) }
    val webBoxTopPaddingPx = with(density) { 14.dp.roundToPx() }

    val currentLinkClick by rememberUpdatedState(onLinkClick)
    val currentScrollToY by rememberUpdatedState(onScrollToWebOffsetPx)
    val currentOwner by rememberUpdatedState(owner)
    val currentRepo by rememberUpdatedState(repo)
    val currentDoc by rememberUpdatedState(document)

    // 在 SideEffect 中同步最新回调到页面级 holder，避免组合期产生副作用并防止跨 Tab 复用后闭包陈旧
    SideEffect {
        webViewHolder.onScrollCallback = { yCssPx ->
            val px = with(density) { yCssPx.dp.roundToPx() } + webContainerTopPx + webBoxTopPaddingPx
            currentScrollToY(px)
        }
        webViewHolder.onLinkClickCallback = { url ->
            currentDoc?.let { activeDoc ->
                val action = ReadmeLinkResolver.resolve(
                    rawUrl = url,
                    owner = currentOwner,
                    repo = currentRepo,
                    branch = activeDoc.branch,
                    currentPath = activeDoc.path,
                )
                currentLinkClick(action)
            }
        }
        webViewHolder.interceptRequestCallback = { url ->
            val raw = githubApi.fetchAuthenticatedRawResource(url)
            raw?.let {
                runCatching {
                    WebResourceResponse(
                        it.mimeType,
                        it.encoding,
                        it.statusCode,
                        it.reasonPhrase,
                        emptyMap(),
                        it.stream,
                    )
                }.onFailure { _ ->
                    runQuietly { it.stream.close() }
                }.getOrNull()
            }
        }
    }

    // 用上方同底色遮罩淡出替代在 WebView 本体套 graphicsLayer，避免硬件层与离屏合成层冲突导致闪烁/错位
    val coverAlpha by animateFloatAsState(
        targetValue = if (pageReady) 0f else 1f,
        animationSpec = tween(if (motion) Motion.MICRO else 0, easing = Motion.Decelerate),
        label = "readmeCoverAlpha",
    )
    // 无缓存路径已在外层走过 100ms 宽限期，跨 doc == null → doc != null 持续保持骨架不断档；
    // 有缓存路径（showLoadingPlaceholder = false）仍保留 100ms 宽限期，快渲染时不闪骨架
    var hadOuterPlaceholder by remember { mutableStateOf(showLoadingPlaceholder) }
    if (showLoadingPlaceholder) hadOuterPlaceholder = true
    if (pageReady) hadOuterPlaceholder = false
    val cardPlaceholderReady = firstPagePlaceholderReady(document != null && (!allowWebView || !pageReady))
    val showSkeleton = document == null || (hadOuterPlaceholder && !pageReady) || cardPlaceholderReady

    // 锚点跳转：文档就绪后驱动 JS 查找目标标题并回调滚动
    LaunchedEffect(domReady, pendingAnchor) {
        val anchor = pendingAnchor ?: return@LaunchedEffect
        if (!domReady) return@LaunchedEffect
        val wv = webViewHolder.current() ?: return@LaunchedEffect
        val quoted = Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(anchor))
        wv.evaluateJavascript("window.__candyScrollToAnchor && window.__candyScrollToAnchor($quoted);", null)
        onAnchorConsumed()
    }

    // 一键翻译开关联动：单协程直接采集 DOM 块并逐段流式翻译回填，关闭时瞬间恢复原文（含中途点停止后的部分译文）
    LaunchedEffect(domReady, translateEnabled, targetLang, loadKey) {
        val wv = webViewHolder.current() ?: return@LaunchedEffect
        if (!domReady) return@LaunchedEffect
        if (!translateEnabled) {
            translateProgress = null
            if (webViewHolder.appliedLang != null || webViewHolder.hasAppliedDomTranslations) {
                webViewHolder.appliedLang = null
                webViewHolder.hasAppliedDomTranslations = false
                wv.evaluateJavascript("window.__candyRestoreOriginal && window.__candyRestoreOriginal();", null)
            }
            onTranslatingChange(false)
            return@LaunchedEffect
        }
        if (webViewHolder.appliedLang == targetLang) {
            onTranslatingChange(false)
            return@LaunchedEffect
        }
        onTranslatingChange(true)
        try {
            val blocks = collectTranslatableBlocks(wv)
            if (blocks.isEmpty()) return@LaunchedEffect
            var doneCount = 0
            translateProgress = 0 to blocks.size
            val ok = onRequestTranslateBlocks(blocks) { chunkMap ->
                if (chunkMap.isEmpty()) return@onRequestTranslateBlocks
                doneCount = (doneCount + chunkMap.size).coerceAtMost(blocks.size)
                translateProgress = doneCount to blocks.size
                val jsonObj = JsonObject(chunkMap.entries.associate { (k, v) -> k.toString() to JsonPrimitive(v) })
                val serialized = Json.encodeToString(JsonObject.serializer(), jsonObj)
                webViewHolder.hasAppliedDomTranslations = true
                webViewHolder.current()?.evaluateJavascript(
                    "window.__candyApplyTranslations && window.__candyApplyTranslations($serialized);",
                    null,
                )
            }
            if (ok) {
                webViewHolder.appliedLang = targetLang
            }
        } finally {
            translateProgress = null
            onTranslatingChange(false)
        }
    }

    // 退场动画开始时立刻暂停 WebView；若预测性返回取消则恢复
    LaunchedEffect(isExiting) {
        if (isExiting) webViewHolder.pause() else webViewHolder.resume()
    }

    // 切离 README Tab 时只暂停而不销毁（真正销毁由 DetailScreen 的 DisposableEffect 负责）
    DisposableEffect(Unit) {
        onDispose {
            onTranslatingChange(false)
            webViewHolder.pause()
        }
    }

    CandyCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = cardColor,
        contentColor = scheme.onSurfaceContainer,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = inSubDoc && document != null,
                enter = if (motion) expandVertically() + fadeIn() else androidx.compose.animation.EnterTransition.None,
                exit = if (motion) shrinkVertically() + fadeOut() else androidx.compose.animation.ExitTransition.None,
            ) {
                document?.let { activeDoc ->
                    ReadmeSubDocHeader(
                        currentPath = activeDoc.path,
                        hasDeepStack = hasDeepStack,
                        githubUrl = activeDoc.htmlUrl,
                        onBack = onNavigateBack,
                        onOpenOnGitHub = onOpenOnGitHub,
                    )
                }
            }
            AnimatedVisibility(
                visible = translateProgress != null,
                enter = if (motion) expandVertically() + fadeIn() else androidx.compose.animation.EnterTransition.None,
                exit = if (motion) shrinkVertically() + fadeOut() else androidx.compose.animation.ExitTransition.None,
            ) {
                var lastProg by remember { mutableStateOf(translateProgress) }
                if (translateProgress != null) lastProg = translateProgress
                lastProg?.let { (done, total) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.surfaceContainerHigh),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(start = 16.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.readme_translating_progress, done, total),
                                color = scheme.onBackgroundVariant,
                                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                modifier = Modifier.weight(1f),
                            )
                            io.candy.tick.ui.common.CompactTextAction(
                                onClick = onStopTranslate,
                                surface = scheme.surfaceContainerHigh,
                                alignment = Alignment.CenterEnd,
                            ) {
                                Text(
                                    text = stringResource(R.string.readme_translating_stop),
                                    color = scheme.primaryVariant,
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f },
                            colors = top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults.progressIndicatorColors(
                                backgroundColor = scheme.outline,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 8.dp),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(CandyStroke.Hairline)
                                .background(scheme.dividerLine),
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = isStale,
                enter = if (motion) expandVertically() + fadeIn() else androidx.compose.animation.EnterTransition.None,
                exit = if (motion) shrinkVertically() + fadeOut() else androidx.compose.animation.ExitTransition.None,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(semantic.warningContainer),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(start = 16.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.readme_stale_hint),
                            color = semantic.warning,
                            style = MiuixTheme.textStyles.footnote1,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        io.candy.tick.ui.common.CompactTextAction(
                            onClick = onRetry,
                            surface = semantic.warningContainer,
                            alignment = Alignment.CenterEnd,
                        ) {
                            Text(
                                text = stringResource(R.string.retry),
                                color = semantic.warning,
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(CandyStroke.Hairline)
                            .background(scheme.dividerLine),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        webContainerTopPx = coords.positionInParent().y.roundToInt()
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .heightIn(min = if (pageReady) 48.dp else 220.dp),
            ) {
                val heightModifier = if (contentHeightDp > 0) {
                    Modifier.fillMaxWidth().height(contentHeightDp.dp)
                } else {
                    Modifier.fillMaxWidth().heightIn(min = 220.dp)
                }
                val surfaceArgb = cardColor.toArgb()

                if (allowWebView && document != null && loadKey != null && heightCacheKey != null && baseUrl != null && wrappedHtml != null) {
                    key(webViewHolder.recoveryEpoch) {
                        AndroidView(
                            modifier = heightModifier,
                            factory = { ctx -> webViewHolder.acquire(ctx, surfaceArgb) },
                            update = { wv ->
                                webViewHolder.syncSurfaceBackground(wv, surfaceArgb)
                                webViewHolder.loadIfNeeded(wv, document.path, loadKey, heightCacheKey, baseUrl, wrappedHtml)
                            },
                        )
                    }
                }

                // 首次渲染就绪前用纯 Compose 同色遮罩覆盖并平滑淡出；就绪后立即移出组合树、零拦截触摸
                if (!pageReady || coverAlpha > 0.001f) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = coverAlpha }
                            .background(cardColor),
                    ) {
                        if (showSkeleton) {
                            ReadmeInlineSkeleton(Modifier.fillMaxWidth().height(200.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadmeInlineSkeleton(modifier: Modifier = Modifier) {
    val base = io.candy.tick.ui.common.skeletonBaseColor()
    val pulse = io.candy.tick.ui.common.rememberSkeletonPulseState()
    androidx.compose.foundation.Canvas(modifier) {
        val color = base.copy(alpha = pulse?.value ?: SKELETON_STATIC_ALPHA)
        val radius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx())
        val heading = 18.dp.toPx()
        val body = 11.dp.toPx()
        val gap = 11.dp.toPx()
        var y = 4.dp.toPx()
        drawRoundRect(color, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Size(size.width * 0.56f, heading), radius)
        y += heading + 16.dp.toPx()
        val widths = floatArrayOf(0.96f, 0.88f, 0.72f, 0.92f, 0.60f)
        for (w in widths) {
            if (y + body > size.height) break
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Size(size.width * w, body), radius)
            y += body + gap
        }
    }
}

/**
 * 嵌入 `LazyColumn` 内的专用 WebView：
 * 垂直手势完全交由外层 `LazyColumn`（含下拉刷新与顶栏折叠），横向滑动宽表格/代码块时精准拦截防冲突。
 */
internal class ReadmeWebView(context: Context) : WebView(context) {
    private var downX = 0f
    private var downY = 0f

    override fun scrollTo(x: Int, y: Int) {
        // 垂直滚动完全由外层 LazyColumn 负责：物理锁死 scrollY = 0，彻底杜绝顶部内容被裁切
        super.scrollTo(x, 0)
    }

    override fun overScrollBy(
        deltaX: Int,
        deltaY: Int,
        scrollX: Int,
        scrollY: Int,
        scrollRangeX: Int,
        scrollRangeY: Int,
        maxOverScrollX: Int,
        maxOverScrollY: Int,
        isTouchEvent: Boolean,
    ): Boolean = super.overScrollBy(
        deltaX, 0, scrollX, 0, scrollRangeX, 0, maxOverScrollX, 0, isTouchEvent,
    )

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (abs(dx) > abs(dy) && abs(dx) > 12f) {
                    val direction = if (dx < 0) 1 else -1
                    if (canScrollHorizontally(direction)) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.onTouchEvent(event)
    }
}

@Keep
private class ReadmeJsBridge(
    private val onHeight: (Int) -> Unit,
    private val onScroll: (Int) -> Unit,
) {
    @Keep
    @JavascriptInterface
    fun onHeightChanged(heightCssPx: Int) = onHeight(heightCssPx)

    @Keep
    @JavascriptInterface
    fun onScrollToY(yCssPx: Int) = onScroll(yCssPx)
}

private suspend fun collectTranslatableBlocks(wv: WebView): List<Pair<Int, String>> =
    suspendCancellableCoroutine { cont ->
        wv.evaluateJavascript(
            "(function(){ return window.__candyCollectTranslatable ? window.__candyCollectTranslatable() : '[]'; })();",
        ) { raw ->
            if (!cont.isActive) return@evaluateJavascript
            val parsed = runCatching {
                val unquoted = Json.decodeFromString<String>(raw)
                Json.parseToJsonElement(unquoted).jsonArray.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    val html = obj["html"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    id to html
                }
            }.getOrNull().orEmpty()
            cont.resume(parsed)
        }
    }

private fun Color.toCssHex(): String {
    val argb = toArgb()
    return String.format("#%06X", argb and 0xFFFFFF)
}

private fun Color.toCssRgba(): String {
    val argb = toArgb()
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    val a = ((argb ushr 24) and 0xFF) / 255f
    return String.format(java.util.Locale.US, "rgba(%d,%d,%d,%.3f)", r, g, b, a)
}
