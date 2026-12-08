package io.candy.tick.ui.add

import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import io.candy.tick.ui.common.InlineErrorRow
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
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.util.UrlParser
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
                .padding(top = 6.dp)
                .padding(horizontal = CandySpacing.ScreenHorizontal),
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
                    .focusRequester(inputFocus),
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = state.parseError,
                enter = if (animateScroll) {
                    androidx.compose.animation.expandVertically(
                        tween(Motion.PANEL, easing = Motion.Decelerate),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(tween(Motion.MICRO))
                } else androidx.compose.animation.EnterTransition.None,
                exit = if (animateScroll) {
                    androidx.compose.animation.shrinkVertically(
                        tween(Motion.PHASE, easing = Motion.Decelerate),
                        shrinkTowards = Alignment.Top,
                    ) + androidx.compose.animation.fadeOut(tween(Motion.PRESS))
                } else androidx.compose.animation.ExitTransition.None,
            ) {
                InlineErrorRow(
                    message = stringResource(R.string.add_parse_error),
                    onRetry = null,
                )
            }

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

@Composable
private fun SearchContent(
    state: AddViewModel.UiState,
    resultsScroll: LazyListState?,
    onActiveDiscoverListState: (LazyListState) -> Unit,
    onReleaseDiscoverListState: (LazyListState) -> Unit,
    iconRevision: Int,
    extraBottomPadding: Dp = 0.dp,
    onRetry: () -> Unit,
    onRetryDirect: () -> Unit,
    onSelectDiscoverCategory: (DiscoverCategory) -> Unit,
    onShuffleDiscover: (DiscoverCategory) -> Unit,
    onRetryDiscover: (DiscoverCategory, Boolean) -> Unit,
    onPick: (RepoInfo) -> Unit,
) {
    when {
        state.directMatch !is AddViewModel.DirectMatchState.Idle -> when (val direct = state.directMatch) {
            AddViewModel.DirectMatchState.Loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                LoadingDots(dotSize = 5.dp)
            }
            is AddViewModel.DirectMatchState.Failed -> StatusPage(
                isError = true,
                title = stringResource(R.string.add_preview_failed),
                subtitle = sourceErrorText(direct.error),
                actionLabel = stringResource(R.string.retry),
                onAction = onRetryDirect,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .wrapContentHeight()
                    .padding(top = 16.dp, bottom = 16.dp + extraBottomPadding),
            )
            is AddViewModel.DirectMatchState.Loaded -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp + extraBottomPadding),
            ) {
                RepoResultCard(
                    info = direct.info,
                    linkedPackage = state.resultPackages[direct.info.githubId],
                    iconRevision = iconRevision,
                    subscribed = direct.info.githubId in state.subscribedIds,
                    onPick = onPick,
                )
            }
            AddViewModel.DirectMatchState.Idle -> Unit
        }
        state.searching -> Box(
            // 搜索等待：dots 居中于结果区（避免左上小点+大片空白的失衡构图）
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            LoadingDots(dotSize = 5.dp)
        }
        state.searchError != null -> StatusPage(
            isError = true,
            title = stringResource(R.string.add_search_failed),
            subtitle = sourceErrorText(state.searchError),
            actionLabel = stringResource(R.string.retry),
            onAction = onRetry,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .wrapContentHeight()
                .padding(top = 16.dp, bottom = 16.dp + extraBottomPadding),
        )
        resultsScroll != null -> {
            val motion = rememberMotionEnabled()
            val appear = remember(resultsScroll) {
                MutableTransitionState(!motion).apply { targetState = true }
            }
            val offset = with(LocalDensity.current) { 8.dp.roundToPx() }
            AnimatedVisibility(
                visibleState = appear,
                enter = if (motion) {
                    fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) +
                        slideInVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) { offset }
                } else androidx.compose.animation.EnterTransition.None,
            ) {
                LazyColumn(
                    state = resultsScroll,
                    modifier = Modifier
                        .fillMaxSize()
                        .topEdgeFeather(progress = { topFeatherProgress(resultsScroll) }),
                    contentPadding = PaddingValues(bottom = 32.dp + extraBottomPadding),
                    verticalArrangement = Arrangement.spacedBy(CandySpacing.CardGap),
                ) {
                    items(state.results.repositories, key = { it.githubId }) { info ->
                        RepoResultCard(
                            info = info,
                            linkedPackage = state.resultPackages[info.githubId],
                            iconRevision = iconRevision,
                            subscribed = info.githubId in state.subscribedIds,
                            onPick = onPick,
                        )
                    }
                    item(key = "search-end") {
                        val label = if (state.results.isComplete) R.plurals.footer_search_complete else R.plurals.footer_search_results
                        FooterText(label, state.results.repositories.size)
                    }
                }
            }
        }
        state.searched -> StatusPage(
            icon = ImageVector.vectorResource(R.drawable.ic_search),
            title = stringResource(R.string.add_search_empty),
            subtitle = stringResource(R.string.add_search_empty_hint),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .wrapContentHeight()
                .padding(top = 16.dp, bottom = 16.dp + extraBottomPadding),
        )
        state.parseError -> Unit
        else -> AddDiscoverSection(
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
    val (bg, fg, weight) = when (rank) {
        1 -> Triple(scheme.primary, scheme.onPrimary, FontWeight.SemiBold)
        2, 3 -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, FontWeight.SemiBold)
        else -> Triple(scheme.surfaceContainerHigh, scheme.onBackgroundVariant, FontWeight.Medium)
    }
    Text(
        text = "#$rank",
        style = MiuixTheme.textStyles.footnote2.copy(
            fontWeight = weight,
            fontFeatureSettings = "tnum",
        ),
        color = fg,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(CandyRadius.Badge))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
