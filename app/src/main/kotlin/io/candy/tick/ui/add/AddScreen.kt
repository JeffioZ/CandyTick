package io.candy.tick.ui.add

import android.content.ClipboardManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import io.candy.tick.ui.detail.firstPagePlaceholderReady
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.ScrollToTopTitle
import io.candy.tick.ui.common.TopBarActionRow
import io.candy.tick.ui.theme.CandyStroke
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.model.DiscoverCategory
import io.candy.tick.data.RepoInfo
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.FooterText
import io.candy.tick.ui.common.InputLimits
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressableCard
import io.candy.tick.ui.common.RepoAvatar
import io.candy.tick.ui.common.RepoIdentityHeader
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.TextFieldActionButton
import io.candy.tick.ui.common.clearTextFieldAction
import io.candy.tick.ui.common.rememberAppIconResult
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.repoAvatarIcon
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.sourceErrorText
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.util.UrlParser
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun AddScreen(
    onClose: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    reselectSignal: Int = 0,
    onOpenRepo: (RepoInfo, Boolean) -> Unit,
    onOpenDirectPreview: (String, String) -> Unit,
    extraBottomPadding: Dp = 0.dp,
) {
    val context = LocalContext.current
    val app = context.applicationContext as CandyTickApp
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val emptyClipMsg = stringResource(R.string.add_clipboard_empty)
    val vm: AddViewModel = viewModel { AddViewModel(app.container.repoRepository, createSavedStateHandle()) }
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val iconRevision by produceState(0, lifecycle) {
        var firstStart = true
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (firstStart) firstStart = false else value++
        }
    }
    val resultsScroll = if (state.results.repositories.isNotEmpty()) rememberLazyListState() else null
    var discoverScroll by remember { mutableStateOf<LazyListState?>(null) }
    val scope = rememberCoroutineScope()
    val animateScroll = rememberMotionEnabled()
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocus = remember { FocusRequester() }

    fun openRepo(info: RepoInfo) {
        keyboardController?.hide()
        onOpenRepo(info, info.githubId in state.subscribedIds)
    }
    var lastHandledReselect by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableIntStateOf(reselectSignal)
    }
    androidx.compose.runtime.LaunchedEffect(reselectSignal) {
        if (reselectSignal > lastHandledReselect) {
            lastHandledReselect = reselectSignal
            when {
                resultsScroll != null -> resultsScroll.scrollToTop(animateScroll)
                else -> discoverScroll?.scrollToTop(animateScroll)
            }
        }
    }

    Scaffold(
        // 键盘弹出时整页收缩到 ime 上方：居中的 loading/引导不被键盘盖住
        modifier = Modifier.imePadding(),
        containerColor = Color.Transparent,
        topBar = {
            val scrollToTopAction: () -> Unit = {
                scope.launch {
                    when {
                        resultsScroll != null -> resultsScroll.scrollToTop(animateScroll)
                        else -> discoverScroll?.scrollToTop(animateScroll)
                    }
                }
            }
            if (onClose != null) {
                SecondaryScrollToTopBar(
                    title = stringResource(R.string.add_repo),
                    onBack = onClose,
                    onTitleClick = scrollToTopAction,
                )
            } else {
                val scheme = MiuixTheme.colorScheme
                SmallTopAppBar(
                    title = "",
                    color = Color.Transparent,
                    actions = {
                        TopBarActionRow(minimum = if (onOpenSettings != null) 48.dp * 2 else 48.dp) {
                            ScrollToTopTitle(
                                text = stringResource(R.string.nav_tab_discover),
                                modifier = Modifier.weight(1f),
                                onClick = scrollToTopAction,
                            )
                            if (onOpenSettings != null) {
                                PressIconButton(
                                    onClick = onOpenSettings,
                                    contentDescription = stringResource(R.string.settings_title),
                                    containerColor = Color.Unspecified,
                                    outlined = true,
                                ) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_settings),
                                        contentDescription = null,
                                        tint = scheme.onBackground,
                                    )
                                }
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        val bottomPad = padding.calculateBottomPadding()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(CandySpacing.Md),
        ) {
            CandyTextField(
                value = state.input,
                onValueChange = { vm.onInput(it) },
                maxLength = InputLimits.SEARCH,
                label = stringResource(R.string.add_input_hint),
                // 单行：IME 确定显示「搜索」而非换行；长链接也不会被折行截断
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboardController?.hide()
                    val parsed = UrlParser.parse(state.input)
                    if (parsed != null) {
                        val loaded = state.directMatch as? AddViewModel.DirectMatchState.Loaded
                        if (loaded != null) {
                            onOpenRepo(loaded.info, loaded.info.githubId in state.subscribedIds)
                        } else {
                            vm.cancelPendingLookup()
                            onOpenDirectPreview(parsed.first, parsed.second)
                        }
                    } else {
                        vm.submit()
                    }
                }),
                // 非空时显示清空钮；为空时提供主动「粘贴」图标钮（与全站清空/显隐图标同源 48dp 热区，点击时才读剪贴板避免隐私弹窗）
                trailingIcon = if (state.input.isNotEmpty()) {
                    { TextFieldActionButton(onClick = clearTextFieldAction(inputFocus) { vm.onInput("") }) }
                } else {
                    {
                        TextFieldActionButton(
                            icon = R.drawable.ic_clipboard,
                            actionLabel = R.string.add_paste_action,
                            onClick = {
                                val pasted = runCatching {
                                    clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                }.getOrNull()?.trim().orEmpty()
                                if (pasted.isEmpty()) {
                                    Feedback.show(emptyClipMsg)
                                } else {
                                    vm.onInput(pasted)
                                    val parsed = UrlParser.parse(pasted)
                                    if (parsed != null) {
                                        keyboardController?.hide()
                                    }
                                }
                            },
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CandySpacing.ScreenHorizontal)
                    .focusRequester(inputFocus),
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                SearchContent(
                    state = state,
                    resultsScroll = resultsScroll,
                    onActiveDiscoverListState = { discoverScroll = it },
                    onReleaseDiscoverListState = { releasing ->
                        if (discoverScroll === releasing) discoverScroll = null
                    },
                    iconRevision = iconRevision,
                    extraBottomPadding = extraBottomPadding + bottomPad,
                    onClearInput = clearTextFieldAction(inputFocus) { vm.onInput("") },
                    onRetry = vm::submit,
                    onRetryDirect = vm::retryDirectMatch,
                    onSelectDiscoverCategory = vm::selectDiscoverCategory,
                    onShuffleDiscover = vm::shuffleRandomPicks,
                    onRetryDiscover = vm::retryDiscover,
                    onPick = ::openRepo,
                )
            }
        }
    }
}

private sealed interface AddContentPhase {
    val key: String
    data object DirectGrace : AddContentPhase { override val key = "direct-grace" }
    data object DirectLoading : AddContentPhase { override val key = "direct-loading" }
    data class DirectFailed(val error: io.candy.tick.data.SourceError) : AddContentPhase { override val key = "direct-failed" }
    data class DirectLoaded(val info: RepoInfo) : AddContentPhase { override val key = "direct-loaded" }
    data object SearchGrace : AddContentPhase { override val key = "search-grace" }
    data object Searching : AddContentPhase { override val key = "searching" }
    data class SearchError(val error: io.candy.tick.data.SourceError) : AddContentPhase { override val key = "search-error" }
    data class SearchResults(
        val repositories: List<RepoInfo>,
        val isComplete: Boolean,
        val scroll: LazyListState,
    ) : AddContentPhase { override val key = "search-results" }
    data object SearchEmpty : AddContentPhase { override val key = "search-empty" }
    data object ParseError : AddContentPhase { override val key = "parse-error" }
    data object Discover : AddContentPhase { override val key = "discover" }
}

@Composable
private fun SearchContent(
    state: AddViewModel.UiState,
    resultsScroll: LazyListState?,
    onActiveDiscoverListState: (LazyListState) -> Unit,
    onReleaseDiscoverListState: (LazyListState) -> Unit,
    iconRevision: Int,
    extraBottomPadding: Dp = 0.dp,
    onClearInput: () -> Unit,
    onRetry: () -> Unit,
    onRetryDirect: () -> Unit,
    onSelectDiscoverCategory: (DiscoverCategory) -> Unit,
    onShuffleDiscover: (DiscoverCategory) -> Unit,
    onRetryDiscover: (DiscoverCategory, Boolean) -> Unit,
    onPick: (RepoInfo) -> Unit,
) {
    val motion = rememberMotionEnabled()
    val directLoadingReady = firstPagePlaceholderReady(state.directMatch is AddViewModel.DirectMatchState.Loading)
    val searchLoadingReady = firstPagePlaceholderReady(state.searching)
    val currentPhase: AddContentPhase = when {
        state.directMatch is AddViewModel.DirectMatchState.Loading ->
            if (directLoadingReady) AddContentPhase.DirectLoading else AddContentPhase.DirectGrace
        state.directMatch is AddViewModel.DirectMatchState.Failed ->
            AddContentPhase.DirectFailed(state.directMatch.error)
        state.directMatch is AddViewModel.DirectMatchState.Loaded ->
            AddContentPhase.DirectLoaded(state.directMatch.info)
        state.searching ->
            if (searchLoadingReady) AddContentPhase.Searching else AddContentPhase.SearchGrace
        state.searchError != null ->
            AddContentPhase.SearchError(state.searchError)
        resultsScroll != null ->
            AddContentPhase.SearchResults(state.results.repositories, state.results.isComplete, resultsScroll)
        state.searched -> AddContentPhase.SearchEmpty
        state.parseError -> AddContentPhase.ParseError
        else -> AddContentPhase.Discover
    }
    AnimatedContent(
        targetState = currentPhase,
        contentKey = { it.key },
        transitionSpec = {
            if (!motion || targetState is AddContentPhase.DirectGrace || targetState is AddContentPhase.SearchGrace) {
                (EnterTransition.None togetherWith ExitTransition.None).using(null)
            } else {
                (fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                    fadeOut(tween(Motion.PRESS))).using(null)
            }
        },
        label = "addSearchContent",
        modifier = Modifier.fillMaxSize(),
    ) { phase ->
        when (phase) {
            AddContentPhase.DirectGrace, AddContentPhase.SearchGrace -> Box(Modifier.fillMaxSize())
            AddContentPhase.DirectLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(bottom = extraBottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LoadingDots(size = 18.dp, contentDescription = null)
                    Text(
                        text = stringResource(R.string.add_resolving_repo),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                    )
                }
            }
            is AddContentPhase.DirectFailed -> StatusPage(
                isError = true,
                title = stringResource(R.string.add_preview_failed),
                subtitle = sourceErrorText(phase.error),
                actionLabel = stringResource(R.string.retry),
                onAction = onRetryDirect,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .wrapContentHeight()
                    .padding(
                        start = CandySpacing.ScreenHorizontal,
                        end = CandySpacing.ScreenHorizontal,
                        top = 16.dp,
                        bottom = 16.dp + extraBottomPadding,
                    ),
            )
            is AddContentPhase.DirectLoaded -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = CandySpacing.ScreenHorizontal,
                        end = CandySpacing.ScreenHorizontal,
                        top = 2.dp,
                        bottom = 32.dp + extraBottomPadding,
                    ),
            ) {
                RepoResultCard(
                    info = phase.info,
                    linkedPackage = state.resultPackages[phase.info.githubId],
                    iconRevision = iconRevision,
                    subscribed = phase.info.githubId in state.subscribedIds,
                    onPick = onPick,
                )
            }
            AddContentPhase.Searching -> Box(
                // 搜索等待：dots + 说明居中于结果区（100ms 宽限期防闪，明确反馈正在搜索）
                modifier = Modifier.fillMaxSize().padding(bottom = extraBottomPadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LoadingDots(size = 18.dp, contentDescription = null)
                    Text(
                        text = stringResource(R.string.add_searching),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                    )
                }
            }
            is AddContentPhase.SearchError -> StatusPage(
                isError = true,
                title = stringResource(R.string.add_search_failed),
                subtitle = sourceErrorText(phase.error),
                actionLabel = stringResource(R.string.retry),
                onAction = onRetry,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .wrapContentHeight()
                    .padding(
                        start = CandySpacing.ScreenHorizontal,
                        end = CandySpacing.ScreenHorizontal,
                        top = 16.dp,
                        bottom = 16.dp + extraBottomPadding,
                    ),
            )
            is AddContentPhase.SearchResults -> {
                // 记录本次搜索结果批次是否已完成入场：从详情页返回重建组合时跳过 8dp 上移动画，仅首次搜出时播放
                val resultsBatchKey = remember(phase.repositories) {
                    "${phase.repositories.size}:${phase.repositories.firstOrNull()?.githubId}:${phase.repositories.lastOrNull()?.githubId}"
                }
                var revealedBatchKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
                // 冻结本批次的入场决策：避免 LaunchedEffect 在第 2 帧写入 revealedBatchKey 后中途把 enter 切为 None
                val skipEnterAnimation = remember(phase.scroll, resultsBatchKey) {
                    !motion || revealedBatchKey == resultsBatchKey
                }
                val appear = remember(phase.scroll, resultsBatchKey) {
                    MutableTransitionState(skipEnterAnimation).apply { targetState = true }
                }
                androidx.compose.runtime.LaunchedEffect(resultsBatchKey) {
                    revealedBatchKey = resultsBatchKey
                }
                val offset = with(LocalDensity.current) { 8.dp.roundToPx() }
                AnimatedVisibility(
                    visibleState = appear,
                    enter = if (!skipEnterAnimation) {
                        fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) +
                            slideInVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) { offset }
                    } else EnterTransition.None,
                ) {
                    val overscrollMotion = rememberMotionEnabled()
                    LazyColumn(
                        state = phase.scroll,
                        overscrollEffect = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .overScrollVertical(isEnabled = { overscrollMotion })
                            .scrollEndHaptic()
                            .candyScrollBar(
                                state = phase.scroll,
                                trackPadding = PaddingValues(top = 2.dp, bottom = 32.dp + extraBottomPadding),
                            )
                            .topEdgeFeather(progress = { topFeatherProgress(phase.scroll) }),
                        // 顶部留 2dp 安全边距、水平留 ScreenHorizontal，避免首卡顶边与卡片左右 0.5dp 描边紧贴裁切边缘
                        contentPadding = PaddingValues(
                            start = CandySpacing.ScreenHorizontal,
                            end = CandySpacing.ScreenHorizontal,
                            top = 2.dp,
                            bottom = 32.dp + extraBottomPadding,
                        ),
                        verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
                    ) {
                        items(phase.repositories, key = { it.githubId }) { info ->
                            RepoResultCard(
                                info = info,
                                linkedPackage = state.resultPackages[info.githubId],
                                iconRevision = iconRevision,
                                subscribed = info.githubId in state.subscribedIds,
                                onPick = onPick,
                            )
                        }
                        item(key = "search-end") {
                            val label = if (phase.isComplete) R.plurals.footer_search_complete else R.plurals.footer_search_results
                            FooterText(label, phase.repositories.size)
                        }
                    }
                }
            }
            AddContentPhase.SearchEmpty -> StatusPage(
                icon = ImageVector.vectorResource(R.drawable.ic_search),
                title = stringResource(R.string.add_search_empty),
                subtitle = stringResource(R.string.add_search_empty_hint),
                actionLabel = stringResource(R.string.search_clear),
                onAction = onClearInput,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .wrapContentHeight()
                    .padding(
                        start = CandySpacing.ScreenHorizontal,
                        end = CandySpacing.ScreenHorizontal,
                        top = 16.dp,
                        bottom = 16.dp + extraBottomPadding,
                    ),
            )
            AddContentPhase.ParseError -> StatusPage(
                icon = ImageVector.vectorResource(R.drawable.ic_link),
                isError = true,
                title = stringResource(R.string.add_parse_error_title),
                subtitle = stringResource(R.string.add_parse_error_examples),
                actionLabel = stringResource(R.string.search_clear),
                onAction = onClearInput,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .wrapContentHeight()
                    .padding(
                        start = CandySpacing.ScreenHorizontal,
                        end = CandySpacing.ScreenHorizontal,
                        top = 16.dp,
                        bottom = 16.dp + extraBottomPadding,
                    ),
            )
            AddContentPhase.Discover -> AddDiscoverSection(
                discover = state.discover,
                discoverPackages = state.discoverPackages,
                subscribedIds = state.subscribedIds,
                onActiveListStateChange = onActiveDiscoverListState,
                onReleaseListState = onReleaseDiscoverListState,
                iconRevision = iconRevision,
                extraBottomPadding = extraBottomPadding,
                onSelectCategory = onSelectDiscoverCategory,
                onShuffle = onShuffleDiscover,
                onRetry = onRetryDiscover,
                onPick = onPick,
            )
        }
    }
}

@Composable
internal fun RepoResultCard(
    info: RepoInfo,
    linkedPackage: String?,
    iconRevision: Int,
    rank: Int? = null,
    subscribed: Boolean = false,
    fixedDescriptionLines: Boolean = false,
    onPick: (RepoInfo) -> Unit,
) {
    val icon = rememberAppIconResult(linkedPackage, refreshKey = iconRevision)
    val scheme = MiuixTheme.colorScheme
    PressableCard(
        onClickLabel = stringResource(R.string.preview_repo_a11y),
        onClick = { onPick(info) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            RepoIdentityHeader(
                owner = info.owner,
                repo = info.repo,
                stars = info.stars,
                authorMaxLines = 1,
                badge = if (subscribed || rank != null) {
                    {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (subscribed) {
                                Text(
                                    text = stringResource(R.string.add_discover_subscribed),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = scheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(CandyRadius.Badge))
                                        .background(scheme.primaryContainer)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            if (rank != null) {
                                RankBadge(rank = rank)
                            }
                        }
                    }
                } else null,
            ) {
                RepoAvatar(info.owner, info.repo, repoAvatarIcon(linkedPackage, icon), 48.dp, 12.dp)
            }
            if (fixedDescriptionLines || !info.description.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = info.description.orEmpty(),
                    style = MiuixTheme.textStyles.body2,
                    color = scheme.onBackgroundVariant,
                    minLines = if (fixedDescriptionLines) 2 else 1,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RankBadge(rank: Int) {
    val scheme = MiuixTheme.colorScheme
    val dark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val shape = RoundedCornerShape(CandyRadius.Badge)
    val medal = when (rank) {
        1 -> if (dark) io.candy.tick.ui.theme.RankFirstDark else io.candy.tick.ui.theme.RankFirstLight
        2 -> if (dark) io.candy.tick.ui.theme.RankSecondDark else io.candy.tick.ui.theme.RankSecondLight
        3 -> if (dark) io.candy.tick.ui.theme.RankThirdDark else io.candy.tick.ui.theme.RankThirdLight
        else -> null
    }
    val fg = medal?.content ?: scheme.onBackgroundVariant
    val weight = if (medal != null) FontWeight.SemiBold else FontWeight.Medium
    val bgModifier = if (medal != null) {
        Modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(medal.top, medal.bottom)), shape)
            .border(CandyStroke.Hairline, medal.border, shape)
    } else {
        Modifier
            .clip(shape)
            .background(scheme.surfaceContainerHigh, shape)
    }
    Text(
        text = "#$rank",
        style = MiuixTheme.textStyles.footnote2.copy(
            fontWeight = weight,
            fontFeatureSettings = "tnum",
        ),
        color = fg,
        textAlign = TextAlign.Center,
        modifier = bgModifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
