package io.candy.tick.ui.detail

import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.parseMarkdown
import io.candy.tick.R
import io.candy.tick.data.ReadmeDocument
import io.candy.tick.data.SourceError
import androidx.compose.ui.graphics.lerp
import io.candy.tick.ui.common.CandyMarkdown
import io.candy.tick.ui.common.CompactTextAction
import io.candy.tick.ui.common.ErrorBannerActionPill
import io.candy.tick.ui.common.MarkdownGalleryImage
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.extractMarkdownGalleryImages
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.rememberSkeletonPulseState
import io.candy.tick.ui.common.skeletonBaseColor
import io.candy.tick.ui.common.skeletonStaticAlpha
import io.candy.tick.ui.common.sourceErrorText
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.util.GitHubMarkdownNormalizer
import io.candy.tick.util.ReadmeLinkAction
import io.candy.tick.util.ReadmeLinkResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val README_CONTENT_KEY = "readme:content"

private data class ReadmeChunksCacheKey(
    val owner: String,
    val repo: String,
    val branch: String,
    val path: String,
    val markdown: String,
    val isDark: Boolean,
)

internal data class ParsedReadmeChunk(
    val markdown: String,
    val state: State,
    val centered: Boolean = false,
    val summaryTitle: String? = null,
)

private data class ParsedReadmeBundle(
    val chunks: List<ParsedReadmeChunk>,
    val galleryImages: List<MarkdownGalleryImage>,
)

/** 进程级分块缓存：后台归一化、切分、提取画廊图片并预解析 AST 的渲染块，切 Tab / 再次进页 0ms 复用 */
private val readmeChunksCache = LruCache<ReadmeChunksCacheKey, ParsedReadmeBundle>(24)

internal fun clearReadmeChunksCache() {
    readmeChunksCache.evictAll()
}

internal data class ReadmeRenderState(
    val chunks: List<ParsedReadmeChunk>?,
    val galleryImages: List<MarkdownGalleryImage>,
    val tailReady: Boolean,
    val translateProgress: Pair<Int, Int>?,
    val docScope: String,
)

/**
 * 在后台线程完成 README 的相对图片路径改写、GitHub HTML 归一化、分块切片以及流式翻译，
 * 使 `LazyColumn` 真正按屏懒加载每个分段（避免 30+ SVG / 400+ 块在进页首帧一次性挂载卡顿）。
 */
@Composable
internal fun rememberReadmeRenderState(
    document: ReadmeDocument?,
    owner: String,
    repo: String,
    activeTabIsReadme: Boolean,
    allowRender: Boolean,
    translateEnabled: Boolean,
    targetLang: String,
    translationConfigKey: String,
    onRequestTranslateMarkdown: suspend (String, suspend (Int, Int, String) -> Unit) -> Boolean,
    onTranslatingChange: (Boolean) -> Unit,
    onHasTranslationChange: (Boolean) -> Unit,
): ReadmeRenderState {
    val isDark = LocalDarkTheme.current
    val currentRequestTranslate by androidx.compose.runtime.rememberUpdatedState(onRequestTranslateMarkdown)
    val currentOnTranslatingChange by androidx.compose.runtime.rememberUpdatedState(onTranslatingChange)
    val currentOnHasTranslationChange by androidx.compose.runtime.rememberUpdatedState(onHasTranslationChange)
    val docScope = remember(owner, repo, document?.branch, document?.path) {
        document?.let { "$owner/$repo|${it.branch}|${it.path}" }.orEmpty()
    }
    val docKey = remember(docScope, document?.markdown) {
        document?.let { "$docScope|${it.markdown.hashCode()}|${it.markdown.length}" }
    }

    var translatedMarkdown by remember(docKey, targetLang, translationConfigKey) { mutableStateOf<String?>(null) }
    var translationComplete by remember(docKey, targetLang, translationConfigKey) { mutableStateOf(false) }
    var translateProgress by remember(docKey, targetLang, translationConfigKey) { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(docKey, targetLang, translationConfigKey) {
        currentOnHasTranslationChange(false)
    }

    LaunchedEffect(docKey, activeTabIsReadme, translateEnabled, targetLang, translationConfigKey) {
        val activeDoc = document
        if (activeDoc == null || !activeTabIsReadme || !translateEnabled) {
            translateProgress = null
            if (!translateEnabled) {
                translatedMarkdown = null
                translationComplete = false
                currentOnHasTranslationChange(false)
            }
            currentOnTranslatingChange(false)
            return@LaunchedEffect
        }
        if (translationComplete && translatedMarkdown != null) {
            currentOnHasTranslationChange(true)
            currentOnTranslatingChange(false)
            return@LaunchedEffect
        }
        currentOnTranslatingChange(true)
        try {
            val ok = currentRequestTranslate(activeDoc.markdown) { done, total, partial ->
                translateProgress = if (total > 1) done to total else null
                if (done > 0) {
                    translatedMarkdown = partial
                    currentOnHasTranslationChange(true)
                }
            }
            translationComplete = ok
            if (!ok && translatedMarkdown == null) {
                currentOnHasTranslationChange(false)
            }
        } finally {
            translateProgress = null
            currentOnTranslatingChange(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose { currentOnTranslatingChange(false) }
    }

    val rawMarkdown = if (translateEnabled && translatedMarkdown != null) {
        translatedMarkdown!!
    } else {
        document?.markdown
    }

    val cacheKey = remember(owner, repo, document?.branch, document?.path, rawMarkdown, isDark) {
        if (document != null && rawMarkdown != null) {
            ReadmeChunksCacheKey(owner, repo, document.branch, document.path, rawMarkdown, isDark)
        } else null
    }
    val cached = remember(cacheKey) { cacheKey?.let { readmeChunksCache.get(it) } }
    var bundle by remember(docScope) { mutableStateOf(cached) }
    if (cached != null && bundle !== cached) {
        bundle = cached
    }

    // 进场转场期间即在后台并行完成归一化、分块、画廊图片提取与 AST 预解析；UI 挂载仍由 allowRender 门控
    LaunchedEffect(cacheKey) {
        if (cacheKey == null) return@LaunchedEffect
        if (cached != null) return@LaunchedEffect
        val built = withContext(Dispatchers.Default) {
            val rewritten = ReadmeLinkResolver.rewriteRelativeImageUrls(
                markdown = cacheKey.markdown,
                owner = cacheKey.owner,
                repo = cacheKey.repo,
                branch = cacheKey.branch,
                currentPath = cacheKey.path,
            )
            val normalized = GitHubMarkdownNormalizer.normalizeForChunking(rewritten, isDark = cacheKey.isDark)
            val parsedChunks = GitHubMarkdownNormalizer.splitIntoStyledChunks(normalized).map { chunk ->
                ParsedReadmeChunk(
                    markdown = chunk.markdown,
                    state = parseMarkdown(chunk.markdown),
                    centered = chunk.centered,
                    summaryTitle = chunk.summaryTitle,
                )
            }
            val seen = LinkedHashSet<String>()
            val collectedImages = ArrayList<MarkdownGalleryImage>()
            for (chunk in parsedChunks) {
                for (img in extractMarkdownGalleryImages(chunk.markdown)) {
                    if (seen.add(img.url)) collectedImages += img
                }
            }
            ParsedReadmeBundle(parsedChunks, collectedImages)
        }
        readmeChunksCache.put(cacheKey, built)
        bundle = built
    }

    val visibleChunks = if (allowRender) bundle?.chunks else null
    val galleryImages = if (allowRender) bundle?.galleryImages.orEmpty() else emptyList()
    // 两帧分批挂载：仅首次进入该文档时第 1 帧先挂 Hero 块、下一帧放行后续块；
    // 不以 allowRender 为 key，避免切页再切回已加载 README 时 tailReady 归零导致单帧高度骤缩跳顶
    var tailReady by remember(docScope) { mutableStateOf(false) }
    LaunchedEffect(docScope, allowRender, visibleChunks != null) {
        if (allowRender && visibleChunks != null && !tailReady) {
            androidx.compose.runtime.withFrameNanos { }
            tailReady = true
        }
    }

    return ReadmeRenderState(
        chunks = visibleChunks,
        galleryImages = galleryImages,
        tailReady = tailReady,
        translateProgress = translateProgress,
        docScope = docScope,
    )
}

/**
 * 仓库详情页 README Tab 内容区：
 * - 多语言/子文档面包屑（支持一步返回或回到主 README、在 GitHub 打开）
 * - 无 README 空态 / 无缓存错误重试态 / 缓存降级弱提示
 * - 分段虚拟化渲染：每段独立挂载进外层 `LazyColumn`，滑到哪段才组合与解码哪段的图片/SVG
 */
internal fun LazyListScope.readmeSection(
    state: DetailViewModel.UiState,
    owner: String,
    repo: String,
    renderState: ReadmeRenderState,
    contentModifier: Modifier,
    showLoadingPlaceholder: Boolean,
    preserveStickyViewport: Boolean = false,
    onStopTranslate: () -> Unit,
    onLinkClick: (ReadmeLinkAction) -> Unit,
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
                val emptyMinHeight = LocalDetailEmptyMinHeight.current
                val emptyHeightMod = if (emptyMinHeight != Dp.Unspecified) {
                    Modifier.heightIn(min = emptyMinHeight)
                } else {
                    Modifier.fillParentMaxHeight(0.45f)
                }
                StatusPage(
                    icon = ImageVector.vectorResource(R.drawable.ic_book_open),
                    isError = false,
                    title = stringResource(R.string.readme_empty_title),
                    subtitle = stringResource(R.string.readme_empty_subtitle),
                    actionLabel = if (inSubDoc) stringResource(R.string.readme_back_to_main) else null,
                    onAction = if (inSubDoc) onResetToMain else null,
                    modifier = contentModifier.then(emptyHeightMod).fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        }

        // 无缓存且加载失败：与正常 README 共用同款 surfaceContainer 卡片容器，重试后原地无缝切回骨架/正文
        doc == null && state.readmeError != null && !state.readmeLoading -> {
            val err: SourceError = state.readmeError
            item(key = "readme:error", contentType = DetailViewModel.DetailTab.README) {
                val title = state.readmeTargetPath?.let {
                    stringResource(R.string.readme_subdoc_load_failed, it)
                } ?: stringResource(R.string.readme_load_failed)
                CandyCard(
                    modifier = contentModifier.fillMaxWidth(),
                    containerColor = MiuixTheme.colorScheme.surfaceContainer,
                    contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
                ) {
                    StatusPage(
                        isError = true,
                        title = title,
                        subtitle = sourceErrorText(err),
                        actionLabel = stringResource(R.string.retry),
                        onAction = onRetry,
                        primaryAction = false,
                        secondaryActionLabel = if (inSubDoc) stringResource(R.string.readme_back_to_main) else null,
                        onSecondaryAction = if (inSubDoc) onResetToMain else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                    )
                }
            }
        }

        // 已有文档或无缓存首屏骨架已过宽限期
        doc != null || (state.readmeLoading && showLoadingPlaceholder) -> {
            val chunks = renderState.chunks
            val waitingTransition = doc != null && chunks.isNullOrEmpty()
            val showSkeleton = showLoadingPlaceholder || waitingTransition
            if (doc == null || chunks.isNullOrEmpty() || showLoadingPlaceholder) {
                item(key = README_CONTENT_KEY, contentType = DetailViewModel.DetailTab.README) {
                    CandyCard(
                        modifier = contentModifier
                            .fillMaxWidth()
                            .then(if (preserveStickyViewport) Modifier.fillParentMaxHeight() else Modifier),
                        containerColor = MiuixTheme.colorScheme.surfaceContainer,
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ReadmeCardBanners(
                                document = doc,
                                isStale = state.readmeStale,
                                retrying = state.readmeLoading,
                                inSubDoc = inSubDoc,
                                hasDeepStack = state.readmeStack.size > 1,
                                translateProgress = renderState.translateProgress,
                                onStopTranslate = onStopTranslate,
                                onNavigateBack = onNavigateBack,
                                onOpenOnGitHub = onOpenOnGitHub,
                                onRetry = onRetry,
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                    .heightIn(min = 220.dp),
                            ) {
                                // 有缓存等待 280ms 进场动画期间从第 0 帧即展示柔和静态骨架（既不空白也不突兀闪烁）；
                                // 无缓存慢网越过宽限期后展示呼吸动画骨架（至少停留 320ms）
                                if (showSkeleton) {
                                    ReadmeInlineSkeleton(
                                        animated = doc == null,
                                        modifier = Modifier.fillMaxWidth().height(200.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // 首块：承载顶部横幅 + 第 0 段正文（仅 1 段时四角圆角，多段时仅顶角圆角）
                item(key = README_CONTENT_KEY, contentType = DetailViewModel.DetailTab.README) {
                    val scheme = MiuixTheme.colorScheme
                    val isSingle = chunks.size == 1
                    val currentLinkClick by rememberUpdatedState(onLinkClick)
                    val motion = rememberMotionEnabled()
                    var contentRevealed by remember(renderState.docScope) { mutableStateOf(!motion || renderState.tailReady) }
                    LaunchedEffect(renderState.docScope, motion) {
                        contentRevealed = true
                    }
                    val contentAlpha by animateFloatAsState(
                        targetValue = if (contentRevealed) 1f else 0f,
                        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
                        label = "readmeContentReveal",
                    )
                    val holdViewportUntilTail = preserveStickyViewport && chunks.size > 1 && !renderState.tailReady
                    Column(
                        modifier = contentModifier
                            .fillMaxWidth()
                            .then(if (holdViewportUntilTail) Modifier.fillParentMaxHeight() else Modifier)
                            .squircleSurface(
                                color = scheme.surfaceContainer,
                                topStart = CandyRadius.Card,
                                topEnd = CandyRadius.Card,
                                bottomEnd = if (isSingle) CandyRadius.Card else 0.dp,
                                bottomStart = if (isSingle) CandyRadius.Card else 0.dp,
                            ),
                    ) {
                        ReadmeCardBanners(
                            document = doc,
                            isStale = state.readmeStale,
                            retrying = state.readmeLoading,
                            inSubDoc = inSubDoc,
                            hasDeepStack = state.readmeStack.size > 1,
                            translateProgress = renderState.translateProgress,
                            onStopTranslate = onStopTranslate,
                            onNavigateBack = onNavigateBack,
                            onOpenOnGitHub = onOpenOnGitHub,
                            onRetry = onRetry,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = contentAlpha }
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 14.dp,
                                    bottom = if (isSingle) 14.dp else 6.dp,
                                ),
                        ) {
                            ReadmeChunkBody(
                                chunk = chunks[0],
                                cacheScope = "${renderState.docScope}#0",
                                galleryImages = renderState.galleryImages,
                                onLinkClick = { url ->
                                    currentLinkClick(
                                        ReadmeLinkResolver.resolve(
                                            rawUrl = url,
                                            owner = owner,
                                            repo = repo,
                                            branch = doc.branch,
                                            currentPath = doc.path,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }

                // 后续分段：第 2 帧放行，真正按屏懒加载，离开可视区自动回收，视觉上无缝衔接成一张整卡
                if (chunks.size > 1 && renderState.tailReady) {
                    val tailChunks = chunks.subList(1, chunks.size)
                    itemsIndexed(
                        items = tailChunks,
                        key = { idx, _ -> "$README_CONTENT_KEY:${idx + 1}" },
                        contentType = { _, _ -> DetailViewModel.DetailTab.README },
                    ) { idx, chunk ->
                        val isLast = idx == tailChunks.lastIndex
                        val scheme = MiuixTheme.colorScheme
                        val currentLinkClick by rememberUpdatedState(onLinkClick)
                        Box(
                            modifier = contentModifier
                                .fillMaxWidth()
                                .squircleSurface(
                                    color = scheme.surfaceContainer,
                                    topStart = 0.dp,
                                    topEnd = 0.dp,
                                    bottomEnd = if (isLast) CandyRadius.Card else 0.dp,
                                    bottomStart = if (isLast) CandyRadius.Card else 0.dp,
                                )
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 6.dp,
                                    bottom = if (isLast) 14.dp else 6.dp,
                                ),
                        ) {
                            ReadmeChunkBody(
                                chunk = chunk,
                                cacheScope = "${renderState.docScope}#${idx + 1}",
                                galleryImages = renderState.galleryImages,
                                onLinkClick = { url ->
                                    currentLinkClick(
                                        ReadmeLinkResolver.resolve(
                                            rawUrl = url,
                                            owner = owner,
                                            repo = repo,
                                            branch = doc.branch,
                                            currentPath = doc.path,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        // 100ms 宽限期内保留等高空白占位，防止切到未加载 README 时吸顶页签跳回顶部
        preserveStickyViewport -> {
            item(key = README_CONTENT_KEY, contentType = DetailViewModel.DetailTab.README) {
                Spacer(modifier = Modifier.fillMaxWidth().fillParentMaxHeight())
            }
        }
    }
}

@Composable
private fun ReadmeChunkBody(
    chunk: ParsedReadmeChunk,
    cacheScope: String,
    galleryImages: List<MarkdownGalleryImage>,
    onLinkClick: (String) -> Unit,
) {
    val summary = chunk.summaryTitle
    if (summary == null) {
        CandyMarkdown(
            markdown = chunk.markdown,
            modifier = Modifier.fillMaxWidth(),
            cacheScope = cacheScope,
            alreadyNormalized = true,
            preParsedState = chunk.state,
            centered = chunk.centered,
            enableSelection = true,
            galleryImages = galleryImages,
            onLinkClick = onLinkClick,
        )
        return
    }

    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    var expanded by remember(cacheScope, summary) { mutableStateOf(false) }
    val enter = if (motion) {
        expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
    } else androidx.compose.animation.EnterTransition.None
    val exit = if (motion) {
        shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
    } else androidx.compose.animation.ExitTransition.None

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(CandyRadius.Compact)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (expanded) "▾" else "▸",
                color = scheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.paragraph,
            )
            Text(
                text = summary,
                color = scheme.onSurface,
                style = MiuixTheme.textStyles.paragraph,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
        }
        AnimatedVisibility(visible = expanded, enter = enter, exit = exit) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 4.dp, bottom = 6.dp),
            ) {
                CandyMarkdown(
                    markdown = chunk.markdown,
                    modifier = Modifier.fillMaxWidth(),
                    cacheScope = cacheScope,
                    alreadyNormalized = true,
                    preParsedState = chunk.state,
                    centered = false,
                    enableSelection = true,
                    galleryImages = galleryImages,
                    onLinkClick = onLinkClick,
                )
            }
        }
    }
}

@Composable
private fun ReadmeCardBanners(
    document: ReadmeDocument?,
    isStale: Boolean,
    retrying: Boolean,
    inSubDoc: Boolean,
    hasDeepStack: Boolean,
    translateProgress: Pair<Int, Int>?,
    onStopTranslate: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenOnGitHub: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val bannerEnter = if (motion) {
        expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
    } else androidx.compose.animation.EnterTransition.None
    val bannerExit = if (motion) {
        shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
    } else androidx.compose.animation.ExitTransition.None

    AnimatedVisibility(
        visible = inSubDoc && document != null,
        enter = bannerEnter,
        exit = bannerExit,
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
        enter = bannerEnter,
        exit = bannerExit,
    ) {
        var lastProg by remember { mutableStateOf(translateProgress) }
        if (translateProgress != null) lastProg = translateProgress
        lastProg?.let { (done, total) ->
            val rawProgress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
            val smoothProgress = animateFloatAsState(
                targetValue = rawProgress,
                animationSpec = if (motion) {
                    tween(Motion.PROGRESS, easing = LinearEasing)
                } else snap(),
                label = "readmeTranslateProgress",
            )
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
                    CompactTextAction(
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
                val fgAlpha = (smoothProgress.value / 0.005f).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { smoothProgress.value },
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = scheme.primary.copy(alpha = fgAlpha),
                        backgroundColor = scheme.outline,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                )
                HorizontalDivider(thickness = CandyStroke.Hairline)
            }
        }
    }

    AnimatedVisibility(
        visible = isStale,
        enter = bannerEnter,
        exit = bannerExit,
    ) {
        val pillBg = lerp(semantic.warningContainer, semantic.warning, 0.14f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(semantic.warningContainer),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_info),
                    contentDescription = null,
                    tint = semantic.warning,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.readme_stale_hint),
                    color = semantic.warning,
                    style = MiuixTheme.textStyles.footnote1,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 10.dp),
                )
                ErrorBannerActionPill(
                    text = stringResource(R.string.retry),
                    containerColor = pillBg,
                    contentColor = semantic.warning,
                    enabled = !retrying,
                    onClick = onRetry,
                )
            }
            HorizontalDivider(thickness = CandyStroke.Hairline)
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
            val backPressSrc = remember { MutableInteractionSource() }
            val indication = LocalIndication.current
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(
                        interactionSource = backPressSrc,
                        indication = null,
                        role = Role.Button,
                        onClick = onBack,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(scheme.primaryContainer)
                        .indication(backPressSrc, indication)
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
            Text(
                text = currentPath,
                color = scheme.onSurface,
                style = MonoTokenStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (githubUrl != null) {
                IconButton(
                    onClick = { onOpenOnGitHub(githubUrl) },
                    minWidth = 48.dp,
                    minHeight = 48.dp,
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
        HorizontalDivider(thickness = CandyStroke.Hairline)
    }
}

@Composable
private fun ReadmeInlineSkeleton(
    modifier: Modifier = Modifier,
    animated: Boolean = true,
) {
    val base = skeletonBaseColor()
    val staticAlpha = skeletonStaticAlpha()
    val pulse = if (animated) rememberSkeletonPulseState() else null
    Canvas(modifier) {
        val color = base.copy(alpha = pulse?.value ?: staticAlpha)
        val radius = CornerRadius(CandyRadius.Compact.toPx())
        val heading = 18.dp.toPx()
        val body = 11.dp.toPx()
        val gap = 11.dp.toPx()
        var y = 4.dp.toPx()
        drawRoundRect(color, Offset(0f, y), Size(size.width * 0.56f, heading), radius)
        y += heading + 16.dp.toPx()
        val widths = floatArrayOf(0.96f, 0.88f, 0.72f, 0.92f, 0.60f)
        for (w in widths) {
            if (y + body > size.height) break
            drawRoundRect(color, Offset(0f, y), Size(size.width * w, body), radius)
            y += body + gap
        }
    }
}
