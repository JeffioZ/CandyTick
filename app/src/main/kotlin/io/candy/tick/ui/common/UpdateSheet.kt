package io.candy.tick.ui.common

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.R
import io.candy.tick.data.SelfUpdater
import io.candy.tick.data.SourceError
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.util.CountFormat
import io.candy.tick.util.ReleaseNotes
import io.candy.tick.util.VersionCompare
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 统一「版本与更新」底部浮层（全局宿主：挂 MainActivity 层，设置页未打开也能弹——
 * SyncJobService 后台自动检查发现新版同样触发）。
 *
 * 弹出策略：
 * - 自动：state 变为可比正式版 NewVersion 且该 tag 未被用户关过，或冷启动检测到已下载未装的新版包。
 * - 手动：设置页点「版本与更新」或底部落款调用 [UpdateSheetController.openManual]，
 *   无论当前是常态（浏览本机更新日志 + 检查更新）还是新版/下载/安装相均直接打开。
 */
object UpdateSheetController {
    /** 手动打开请求计数（单调递增，避免布尔标志竞态） */
    var manualOpenNonce by mutableIntStateOf(0)
        private set

    fun openManual() {
        manualOpenNonce++
    }
}

/** 弹窗处于新版升级流程的相位才带目标 tag：NewVersion/Downloading/Downloaded/DOWNLOAD|INSTALL Failed */
private fun contentTagOf(state: SelfUpdater.State): String? = when (state) {
    is SelfUpdater.State.NewVersion -> state.tag
    is SelfUpdater.State.Downloading -> state.tag
    is SelfUpdater.State.Downloaded -> state.tag
    is SelfUpdater.State.Failed -> state.tag
    else -> null
}

private sealed interface NotesSlotState {
    data object Grace : NotesSlotState
    data object Loading : NotesSlotState
    data class Loaded(val tag: String, val markdown: String) : NotesSlotState
    data class Empty(val tag: String?) : NotesSlotState
    data class Failed(val error: SourceError) : NotesSlotState
}

private data class VersionBannerData(
    val tag: String,
    val meta: String,
)

@Composable
fun UpdateSheet(
    selfUpdater: SelfUpdater,
    onOpenTokenSettings: (() -> Unit)? = null,
) {
    val state by selfUpdater.state.collectAsStateWithLifecycle()
    val releaseMeta by selfUpdater.releaseMeta.collectAsStateWithLifecycle()
    val localChangelog by selfUpdater.localChangelog.collectAsStateWithLifecycle()
    val localVersion = remember(selfUpdater) { selfUpdater.localVersionName() }
    val buildNumber = stringResource(R.string.app_build_number).trim()
    val localTagLabel = remember(localVersion) {
        localVersion
            ?.substringBefore('+')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { "v${VersionCompare.displayVersion(it)}" }
    }
    val localTagWithBuild = remember(localTagLabel, buildNumber) {
        localTagLabel?.let { label ->
            if (buildNumber.isNotEmpty()) "$label ($buildNumber)" else label
        }
    }

    val upToDateMsg = stringResource(R.string.version_local_current)
    val upToDateShort = stringResource(R.string.settings_version_up_to_date)
    val checkFailedMsg = stringResource(R.string.settings_update_failed)
    val rateLimitedMsg = stringResource(R.string.err_rate_limited_plain)

    var show by rememberSaveable { mutableStateOf(false) }
    var dismissedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var handledNonce by remember { mutableIntStateOf(UpdateSheetController.manualOpenNonce) }
    var manualChecking by remember { mutableStateOf(false) }
    var recheckingDownloaded by remember { mutableStateOf(false) }
    var lastCheck by remember(show) { mutableStateOf<Pair<SelfUpdater.State.Downloaded, SelfUpdater.State>?>(null) }
    // Checking 期间保留上一次「已是最新」状态，避免重查时顶部版本卡右侧文案闪断
    var knownUpToDate by remember { mutableStateOf(state is SelfUpdater.State.UpToDate) }
    if (state !is SelfUpdater.State.Checking) {
        knownUpToDate = state is SelfUpdater.State.UpToDate
    }
    val scope = rememberCoroutineScope()
    val uriHandler = rememberExternalUriHandler()

    val release = state as? SelfUpdater.State.NewVersion
    val downloaded = state as? SelfUpdater.State.Downloaded
    val contentTag = contentTagOf(state)
    val hasUpgrade = contentTag != null

    // 手动打开：立即展示浮层，常态无缓存时自动发起一次合并检查并填充本机日志
    LaunchedEffect(UpdateSheetController.manualOpenNonce) {
        val nonce = UpdateSheetController.manualOpenNonce
        if (nonce == handledNonce) return@LaunchedEffect
        handledNonce = nonce
        show = true
        val curState = selfUpdater.state.value
        val curLog = selfUpdater.localChangelog.value
        val alreadyFresh = curState is SelfUpdater.State.UpToDate &&
            (curLog is SelfUpdater.LocalChangelog.Loaded || curLog is SelfUpdater.LocalChangelog.Empty)
        if (contentTagOf(curState) == null && !alreadyFresh) {
            manualChecking = true
            try {
                selfUpdater.ensureLoadedForManualOpen()
            } finally {
                manualChecking = false
            }
        }
    }

    var deferredBySheet by remember { mutableStateOf(false) }
    val otherSheetsActive = CandySheetTracker.activeCount > 0
    val motion = rememberMotionEnabled()
    val shouldAutoShow =
        (release != null && release.tag != dismissedTag && !release.incomparable && !release.isPrerelease) ||
            (downloaded != null &&
                downloaded.tag != dismissedTag &&
                localVersion != null &&
                (VersionCompare.compare(downloaded.tag, localVersion) ?: 0) > 0)
    // 后台自动发现可比正式版新版或冷启动已有待安装新版包：每版本自动弹一次；
    // 若当前有其他浮层打开，延后到其完全退场并留短暂呼吸停顿后再弹出，避免双重遮罩叠层与突兀接续。
    LaunchedEffect(shouldAutoShow, otherSheetsActive) {
        if (!shouldAutoShow) {
            deferredBySheet = false
            return@LaunchedEffect
        }
        if (otherSheetsActive) {
            deferredBySheet = true
            return@LaunchedEffect
        }
        if (deferredBySheet) {
            if (motion) kotlinx.coroutines.delay(280L)
            deferredBySheet = false
        }
        show = true
    }

    val matchedMeta = releaseMeta?.takeIf { it.tag == contentTag }
    val isPrerelease = hasUpgrade && (release?.isPrerelease ?: (matchedMeta?.isPrerelease == true))
    val isIncomparable = release?.incomparable == true
    val sheetTitle = stringResource(
        when {
            !hasUpgrade -> R.string.settings_version_and_updates
            isPrerelease -> R.string.self_update_prerelease_title
            else -> R.string.notif_update_ready_title
        },
    )
    val scroll = rememberScrollState()
    val slug = "${SelfUpdater.APP_OWNER}/${SelfUpdater.APP_REPO}"
    val repoUrl = "https://github.com/$slug"

    val loadedLocal = localChangelog as? SelfUpdater.LocalChangelog.Loaded
    val activeNotes = release?.notes ?: matchedMeta?.notes
    val activePublishedAt = release?.publishedAt ?: matchedMeta?.publishedAt
    val downloadedFileSize by androidx.compose.runtime.produceState<Long?>(initialValue = null, downloaded?.file) {
        val file = downloaded?.file
        value = if (file == null) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            file.length().takeIf { it > 0L }
        }
    }
    val activeSizeBytes = release?.asset?.size?.takeIf { it > 0L }
        ?: downloadedFileSize
        ?: matchedMeta?.sizeBytes

    val notesSlotState: NotesSlotState = if (hasUpgrade) {
        if (!activeNotes.isNullOrBlank()) NotesSlotState.Loaded(contentTag, activeNotes)
        else NotesSlotState.Empty(contentTag)
    } else {
        when (val log = localChangelog) {
            SelfUpdater.LocalChangelog.Idle,
            SelfUpdater.LocalChangelog.Loading,
            -> NotesSlotState.Loading
            is SelfUpdater.LocalChangelog.Loaded -> NotesSlotState.Loaded(log.tag, log.notes)
            is SelfUpdater.LocalChangelog.Empty -> NotesSlotState.Empty(log.tag)
            is SelfUpdater.LocalChangelog.Failed -> NotesSlotState.Failed(log.error)
        }
    }

    val activeLoadedTag = (notesSlotState as? NotesSlotState.Loaded)?.tag
    LaunchedEffect(activeLoadedTag) {
        scroll.scrollTo(0)
    }

    fun runManualCheck(toastUpToDate: Boolean) {
        if (manualChecking) return
        manualChecking = true
        scope.launch {
            val result = try {
                selfUpdater.manualCheck()
            } finally {
                manualChecking = false
            }
            val showingFailedSlot = selfUpdater.localChangelog.value is SelfUpdater.LocalChangelog.Failed
            when (result) {
                SelfUpdater.State.UpToDate -> if (toastUpToDate) Feedback.show(upToDateMsg)
                is SelfUpdater.State.Failed -> if (!showingFailedSlot) {
                    when (result.reason) {
                        SelfUpdater.Reason.NETWORK ->
                            Feedback.show(checkFailedMsg, isError = true, errorCode = "E-NET")
                        SelfUpdater.Reason.RATE_LIMITED ->
                            Feedback.show(rateLimitedMsg, isError = true, errorCode = "HTTP 403")
                        else -> Unit
                    }
                }
                else -> Unit
            }
        }
    }

    val sheetSubtitle = if (hasUpgrade && localTagWithBuild != null) {
        stringResource(R.string.self_update_current_version_subtitle, localTagWithBuild)
    } else null

    // show 直通（勿用 if 包裹）：退场动画依赖组件持续组合（与全 App 弹层同一约定）
    CandySheet(
        show = show,
        onDismissRequest = {
            show = false
            if (contentTag != null) {
                // 任意新版内容相位关闭都记 tag：Downloading/Failed 期间关掉后，
                // 同 tag 回到 NewVersion 不得再次自动弹出
                dismissedTag = contentTag
            }
        },
        onDismissFinished = { scope.launch { scroll.scrollTo(0) } },
        toastClearance = 56.dp,
        trackOccupancy = false,
        startAction = {
            SheetScrollToTopTitle(
                text = sheetTitle,
                canScroll = scroll.canScrollBackward,
                scrollToTop = scroll::scrollToTop,
                animateText = true,
                subtitle = sheetSubtitle,
            )
        },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 12.dp),
        ) {
            val motionEnabled = rememberMotionEnabled()
            // 首帧即锁定内容槽高度，避免 OverlayBottomSheet 打开期间高度突变引发首次收起卡顿；
            // 预留高度按系统字号缩放，横屏或超大字号降级为整卡滚动且动作区前置
            val reservedChrome = 185.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val shortBody = maxHeight < 240.dp + reservedChrome
            val bodyHeight = minOf(240.dp, (maxHeight - reservedChrome).coerceAtLeast(96.dp))

            val initialLoading = !hasUpgrade && notesSlotState is NotesSlotState.Loading
            val bannerTag = if (hasUpgrade) {
                contentTag
            } else {
                val localBannerTag = loadedLocal?.tag
                    ?: (localChangelog as? SelfUpdater.LocalChangelog.Empty)?.tag
                    ?: localTagLabel
                localBannerTag?.let { tag ->
                    if (buildNumber.isNotEmpty()) "$tag ($buildNumber)" else tag
                }
            }
            val bannerMeta = when {
                hasUpgrade -> {
                    val sizeText = activeSizeBytes?.takeIf { it > 0L }?.let(CountFormat::formatBytes)
                    val timeText = activePublishedAt?.let { relTimeString(it) }
                    listOfNotNull(sizeText, timeText).joinToString(" · ")
                }
                initialLoading -> ""
                else -> {
                    val statusText = if (knownUpToDate) upToDateShort else null
                    val timeText = loadedLocal?.publishedAt?.let { relTimeString(it) }
                    listOfNotNull(statusText, timeText).joinToString(" · ")
                }
            }

            val notesShape = RoundedCornerShape(CandyRadius.Control)
            val skeletonReady = io.candy.tick.ui.detail.firstPagePlaceholderReady(
                show && notesSlotState is NotesSlotState.Loading,
            )
            val renderedNotesSlot = if (notesSlotState is NotesSlotState.Loading && !skeletonReady) {
                NotesSlotState.Grace
            } else {
                notesSlotState
            }
            val notesBlock: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (shortBody) Modifier else Modifier.height(bodyHeight))
                        .clip(notesShape)
                        .background(sheetCardColor(), notesShape)
                        .border(CandyStroke.Hairline, sheetCardBorderColor(), notesShape),
                ) {
                    AnimatedContent(
                        targetState = renderedNotesSlot,
                        contentKey = { slot ->
                            when (slot) {
                                NotesSlotState.Grace -> "grace"
                                NotesSlotState.Loading -> "loading"
                                is NotesSlotState.Loaded -> "loaded:${slot.tag}"
                                is NotesSlotState.Empty -> "empty:${slot.tag}"
                                is NotesSlotState.Failed -> "failed:${slot.error::class}"
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val spec = when {
                                !motionEnabled || targetState is NotesSlotState.Grace -> {
                                    EnterTransition.None togetherWith ExitTransition.None
                                }
                                initialState is NotesSlotState.Grace -> {
                                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith ExitTransition.None
                                }
                                // 骨架→真实内容：正文 Decelerate 柔和淡入，骨架 80ms 快速退场避免灰影重叠
                                initialState is NotesSlotState.Loading && targetState !is NotesSlotState.Loading -> {
                                    fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                                        fadeOut(tween(Motion.PRESS))
                                }
                                else -> {
                                    fadeIn(tween(Motion.PHASE, delayMillis = Motion.PRESS, easing = Motion.Decelerate)) togetherWith
                                        fadeOut(tween(Motion.PRESS))
                                }
                            }
                            spec.using(
                                if (shortBody) {
                                    SizeTransform(clip = false) { _, _ ->
                                        if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                                    }
                                } else {
                                    null
                                },
                            )
                        },
                        label = "updateNotesSlot",
                    ) { slot ->
                        when (slot) {
                            NotesSlotState.Grace -> Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (shortBody) Modifier.height(120.dp) else Modifier.fillMaxSize()),
                            )

                            NotesSlotState.Loading -> UpdateChangelogSkeleton(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (shortBody) Modifier.height(120.dp) else Modifier.fillMaxSize())
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            )

                            is NotesSlotState.Loaded -> ReleaseNotesBody(
                                markdown = slot.markdown,
                                repoSlug = slug,
                                repoUrl = repoUrl,
                                tag = slot.tag,
                                maxHeight = if (shortBody) null else bodyHeight,
                                spaceAfter = 0.dp,
                                showSource = false,
                                showPreviewLink = false,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                scrollState = scroll,
                                showScrollBar = true,
                                fadeColor = sheetCardColor(),
                            )

                            is NotesSlotState.Empty -> Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (shortBody) Modifier.padding(vertical = 20.dp) else Modifier.fillMaxSize())
                                    .then(if (shortBody) Modifier else Modifier.verticalScroll(rememberScrollState()))
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                StatusPage(
                                    compact = true,
                                    isError = false,
                                    icon = ImageVector.vectorResource(R.drawable.ic_book_open),
                                    title = stringResource(R.string.changelog_empty),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            is NotesSlotState.Failed -> Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (shortBody) Modifier.padding(vertical = 20.dp) else Modifier.fillMaxSize())
                                    .then(if (shortBody) Modifier else Modifier.verticalScroll(rememberScrollState()))
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                StatusPage(
                                    compact = true,
                                    isError = true,
                                    title = stringResource(R.string.changelog_load_failed),
                                    subtitle = sourceErrorText(slot.error),
                                    actionLabel = when {
                                        slot.error is SourceError.RateLimited && onOpenTokenSettings != null ->
                                            stringResource(R.string.action_configure_token)
                                        slot.error is SourceError.RateLimited -> null
                                        else -> stringResource(R.string.retry)
                                    },
                                    onAction = when {
                                        slot.error is SourceError.RateLimited && onOpenTokenSettings != null -> {
                                            {
                                                show = false
                                                onOpenTokenSettings()
                                            }
                                        }
                                        slot.error is SourceError.RateLimited -> null
                                        else -> {
                                            { runManualCheck(toastUpToDate = false) }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            // 仅底部动作区随阶段平滑切换；上方版本条与日志槽常驻不闪、不塌陷
            val actionZone: @Composable () -> Unit = {
                AnimatedContent(
                    targetState = state to (!hasUpgrade && notesSlotState is NotesSlotState.Failed),
                    contentKey = { (phase, hideRecheck) ->
                        when {
                            hideRecheck -> "noActionFailed"
                            contentTagOf(phase) == null -> "upToDate"
                            else -> phase::class
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    transitionSpec = { downloadActionTransition(duration = if (motionEnabled) Motion.PHASE else 0) },
                    label = "updatePhase",
                ) { (phase, hideRecheckOnFailedSlot) ->
                    // An outgoing phase stays composed during the fade and may still receive a tap.
                    fun runAction(action: suspend () -> Unit) {
                        scope.launch { if (show && selfUpdater.state.value == phase) action() }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when {
                            hideRecheckOnFailedSlot -> Unit

                            contentTagOf(phase) == null -> PrimaryButton(
                                text = stringResource(R.string.settings_current_version_title),
                                leadingIcon = R.drawable.ic_refresh,
                                busyText = if (manualChecking || initialLoading || state is SelfUpdater.State.Checking) {
                                    stringResource(R.string.settings_checking)
                                } else null,
                                onClick = { runManualCheck(toastUpToDate = true) },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            phase is SelfUpdater.State.NewVersion -> {
                                if (phase.asset == null) {
                                    Text(
                                        text = stringResource(R.string.self_update_no_apk),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                                    )
                                } else {
                                    PrimaryButton(
                                        text = stringResource(R.string.download_update_action),
                                        leadingIcon = R.drawable.ic_download,
                                        onClick = { runAction { selfUpdater.requestManualDownload(phase) } },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }

                            phase is SelfUpdater.State.Downloading -> DownloadProgress(
                                progress = phase.progress,
                                bytesRead = phase.bytesRead,
                                totalBytes = phase.totalBytes.takeIf { it > 0L } ?: activeSizeBytes ?: 0L,
                                verifying = phase.verifying,
                                onCancel = { selfUpdater.cancelDownload() },
                                onSheet = true,
                            )

                            phase is SelfUpdater.State.Downloaded -> {
                                val checked = lastCheck?.takeIf { it.first == phase }?.second
                                if (checked is SelfUpdater.State.Failed) {
                                    InlineErrorRow(
                                        message = stringResource(
                                            if (checked.reason == SelfUpdater.Reason.RATE_LIMITED) R.string.err_rate_limited_plain
                                            else R.string.settings_update_failed,
                                        ),
                                        onRetry = null,
                                    )
                                }
                                PrimaryButton(
                                    text = stringResource(R.string.settings_install_update),
                                    leadingIcon = R.drawable.ic_package,
                                    onClick = { runAction { selfUpdater.installDownloaded(phase) } },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                SecondaryButton(
                                    text = stringResource(R.string.settings_current_version_title),
                                    leadingIcon = R.drawable.ic_refresh,
                                    busyText = if (recheckingDownloaded) stringResource(R.string.settings_checking) else null,
                                    onClick = {
                                        runAction {
                                            if (recheckingDownloaded) return@runAction
                                            recheckingDownloaded = true
                                            lastCheck = null
                                            val result = try {
                                                selfUpdater.recheckDownloaded(phase)
                                            } finally {
                                                recheckingDownloaded = false
                                            }
                                            if (result != null && selfUpdater.state.value == phase) {
                                                if (result == phase) {
                                                    Feedback.show(upToDateMsg)
                                                } else {
                                                    lastCheck = phase to result
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            phase is SelfUpdater.State.Failed -> {
                                InlineErrorRow(
                                    message = when (phase.reason) {
                                        SelfUpdater.Reason.INSTALL ->
                                            Feedback.withErrorCode(stringResource(R.string.self_update_install_failed_note), "E-APK")
                                        SelfUpdater.Reason.DOWNLOAD ->
                                            Feedback.withErrorCode(stringResource(R.string.settings_download_failed), "E-DL")
                                        SelfUpdater.Reason.NETWORK ->
                                            Feedback.withErrorCode(stringResource(R.string.settings_update_failed), "E-NET")
                                        SelfUpdater.Reason.RATE_LIMITED ->
                                            Feedback.withErrorCode(stringResource(R.string.err_rate_limited_plain), "HTTP 403")
                                    },
                                    onRetry = null,
                                )
                                when (phase.reason) {
                                    SelfUpdater.Reason.DOWNLOAD -> {
                                        PrimaryButton(
                                            text = stringResource(R.string.retry),
                                            leadingIcon = R.drawable.ic_refresh,
                                            onClick = { runAction { selfUpdater.requestManualDownload(phase) } },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        phase.downloaded?.let { saved ->
                                            SecondaryButton(
                                                text = stringResource(R.string.self_update_install_saved_version, saved.tag),
                                                leadingIcon = R.drawable.ic_package,
                                                onClick = { runAction { selfUpdater.installDownloaded(phase) } },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                    // 安装失败：安装包已保留，直接重装
                                    SelfUpdater.Reason.INSTALL -> PrimaryButton(
                                        text = stringResource(R.string.settings_install_update),
                                        leadingIcon = R.drawable.ic_package,
                                        onClick = { runAction { selfUpdater.installDownloaded(phase) } },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    SelfUpdater.Reason.NETWORK -> PrimaryButton(
                                        text = stringResource(R.string.retry),
                                        leadingIcon = R.drawable.ic_refresh,
                                        onClick = { runAction { selfUpdater.manualCheck() } },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    // 限流：立即重试只会再吃 403，引导一键前往配置令牌提升限额
                                    SelfUpdater.Reason.RATE_LIMITED -> if (onOpenTokenSettings != null) {
                                        SecondaryButton(
                                            text = stringResource(R.string.action_configure_token),
                                            onClick = {
                                                show = false
                                                onOpenTokenSettings()
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }

                            else -> Unit
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (shortBody) Modifier.verticalScroll(scroll) else Modifier),
            ) {
                if (bannerTag != null) {
                    UpdateVersionBanner(
                        data = VersionBannerData(tag = bannerTag, meta = bannerMeta),
                        motionEnabled = motionEnabled,
                    )
                }

                AnimatedVisibility(
                    visible = isPrerelease,
                    enter = if (motionEnabled) {
                        expandVertically(
                            animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                        ) + fadeIn(tween(Motion.MICRO))
                    } else androidx.compose.animation.EnterTransition.None,
                    exit = if (motionEnabled) {
                        shrinkVertically(
                            animationSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                        ) + fadeOut(tween(Motion.PRESS))
                    } else androidx.compose.animation.ExitTransition.None,
                ) {
                    Text(
                        text = stringResource(R.string.self_update_prerelease_note),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }

                AnimatedVisibility(
                    visible = isIncomparable,
                    enter = if (motionEnabled) {
                        expandVertically(
                            animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                        ) + fadeIn(tween(Motion.MICRO))
                    } else androidx.compose.animation.EnterTransition.None,
                    exit = if (motionEnabled) {
                        shrinkVertically(
                            animationSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                        ) + fadeOut(tween(Motion.PRESS))
                    } else androidx.compose.animation.ExitTransition.None,
                ) {
                    Text(
                        text = stringResource(R.string.self_update_incomparable_note),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))

                if (!shortBody) {
                    notesBlock()
                    Spacer(Modifier.height(14.dp))
                    actionZone()
                } else {
                    actionZone()
                    Spacer(Modifier.height(14.dp))
                    notesBlock()
                }

                Spacer(Modifier.height(6.dp))
                val loadedNotes = notesSlotState as? NotesSlotState.Loaded
                val previewTag = loadedNotes?.takeIf { ReleaseNotes.isPreview(it.markdown) }?.tag
                LinkText(
                    text = stringResource(
                        if (previewTag != null) R.string.release_view_on_github else R.string.self_update_view_releases,
                    ),
                    onClick = {
                        val url = if (previewTag != null) {
                            "$repoUrl/releases/tag/${Uri.encode(previewTag)}"
                        } else {
                            "$repoUrl/releases"
                        }
                        uriHandler.openUri(url)
                    },
                    showIcon = true,
                    alignInk = true,
                )
            }
        }
    }
}

/** 统一浮层顶部单行版本信息条（定高不跳动）：左右各自独立过渡，状态文字变化不引起版本号闪烁 */
@Composable
private fun UpdateVersionBanner(
    data: VersionBannerData,
    motionEnabled: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    val bannerShape = RoundedCornerShape(CandyRadius.Control)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(bannerShape)
            .background(sheetCardColor(), bannerShape)
            .border(CandyStroke.Hairline, sheetCardBorderColor(), bannerShape)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        AnimatedContent(
            targetState = data.tag,
            transitionSpec = { statusTextTransition(motionEnabled) },
            modifier = Modifier.weight(1f),
            label = "updateBannerTag",
        ) { tag ->
            Text(
                text = tag,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = scheme.primaryVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.then(if (motionEnabled) Modifier.basicMarquee() else Modifier),
            )
        }
        AnimatedContent(
            targetState = data.meta,
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = { statusTextTransition(motionEnabled) },
            label = "updateBannerMeta",
        ) { meta ->
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onBackgroundVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun UpdateChangelogSkeleton(modifier: Modifier = Modifier) {
    val base = skeletonBaseColor()
    val staticAlpha = skeletonStaticAlpha()
    val pulse = rememberSkeletonPulseState()
    val loadingDesc = stringResource(R.string.loading)
    // 与 ReleaseNotesBody（16sp 分组标题 + 24sp 行高正文 + 块间空行）对齐节奏并随系统字号缩放
    androidx.compose.foundation.Canvas(
        modifier.clearAndSetSemantics {
            contentDescription = loadingDesc
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
    ) {
        val color = base.copy(alpha = pulse?.value ?: staticAlpha)
        val radius = androidx.compose.ui.geometry.CornerRadius(CandyRadius.Compact.toPx())
        val rowStep = 24.sp.toPx()
        val headingH = 14.sp.toPx()
        val lineH = 11.sp.toPx()
        val sectionGap = 14.sp.toPx()
        var y = 0f

        fun drawBar(widthFraction: Float, barHeight: Float): Boolean {
            val top = y + (rowStep - barHeight) / 2f
            if (top + barHeight > size.height) return false
            drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(0f, top),
                size = androidx.compose.ui.geometry.Size(size.width * widthFraction, barHeight),
                cornerRadius = radius,
            )
            y += rowStep
            return true
        }

        // 第一分组：短标题 + 3 行正文
        if (!drawBar(0.22f, headingH)) return@Canvas
        for (w in floatArrayOf(0.92f, 0.86f, 0.62f)) {
            if (!drawBar(w, lineH)) return@Canvas
        }
        // 第二分组：块间留白 + 短标题 + 2 行正文
        y += sectionGap
        if (!drawBar(0.28f, headingH)) return@Canvas
        for (w in floatArrayOf(0.90f, 0.74f)) {
            if (!drawBar(w, lineH)) return@Canvas
        }
    }
}
