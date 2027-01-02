package io.candy.tick.ui.detail

import io.candy.tick.ui.common.statusTextTransition

import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.RepoDownloadState
import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.model.DownloadedApk
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.ui.common.DownloadProgress
import io.candy.tick.ui.common.InlineErrorRow
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PressIconButton
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.ReleaseNotesBody
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.longPressCopy
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.rememberMotionEnabled
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import io.candy.tick.ui.theme.BadgeNumericStyle
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.ui.theme.SectionLabelStyle
import io.candy.tick.util.ApkPicker
import io.candy.tick.util.CountFormat
import io.candy.tick.util.VersionCompare
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 判定 GitHub 语义的 Latest 版本 tag：基于原始发布列表（排除通知临时置顶项）中
 * 第一条非预发布、非草稿的正式版本。
 */
internal fun latestStableReleaseTag(releases: List<ReleaseRecord>): String? =
    releases.firstOrNull { !it.prerelease && !it.draft }?.tagName

/** Release 历史 + APK 资产（GitHub Native 卡片结构：语义徽章 + 折叠更新说明 + 分层 Assets） */
fun LazyListScope.releaseList(
    state: DetailViewModel.UiState,
    releases: List<ReleaseRecord>,
    latestStableTag: String?,
    localTarget: DownloadedApk?,
    notificationTag: String?,
    contentModifier: Modifier,
    localVersion: String?,
    htmlBase: String,
    expandedNotes: Set<String>,
    onToggleNotes: (String) -> Unit,
    showPagingIndicator: Boolean,
    animateRefreshChanges: Boolean,
    onLoadMore: () -> Unit,
    onSelectAsset: (String, ApkAsset) -> Unit,
    onRead: (String) -> Unit,
    onDownload: (ReleaseRecord, ApkAsset) -> Unit,
    onRetry: (ReleaseRecord, ApkAsset) -> Unit,
    onInstallDownloaded: (DownloadedApk) -> Unit,
    onDeleteDownloaded: (DownloadedApk) -> Unit,
    onCancelDownload: () -> Unit,
    allowDownload: Boolean = true,
    onAddSubscription: (() -> Unit)? = null,
    translatedTexts: Map<String, String> = emptyMap(),
    translateEnabled: Boolean = false,
    failedBodies: Set<String> = emptySet(),
    hasTranslationKey: Boolean = false,
    targetLang: String = "zh-CN",
    onOpenTranslationSettings: (() -> Unit)? = null,
) {
    val activeRepoId = state.repo?.id ?: state.previewInfo?.githubId
    val repoSlug = state.displayOwner?.let { o -> state.displayRepo?.let { r -> "$o/$r" } }
    val summarySpan = if (repoSlug != null && onOpenTranslationSettings != null) {
        io.candy.tick.data.translation.ReleaseSummaryEngine.selectSpan(releases, localVersion)
    } else null
    if (summarySpan != null && repoSlug != null && onOpenTranslationSettings != null) {
        item(key = "detail:ai-summary", contentType = "releaseSummary") {
            val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as io.candy.tick.CandyTickApp
            val downloadedRec = state.repo?.downloadedApk ?: state.previewDownloadedApk
            val retainedApk by androidx.compose.runtime.produceState<java.io.File?>(
                initialValue = null,
                key1 = activeRepoId,
                key2 = downloadedRec,
            ) {
                value = if (activeRepoId != null && downloadedRec != null) {
                    app.container.repoDownloadHost.retainedApkFile(activeRepoId, downloadedRec)
                } else null
            }
            ReleaseSummaryCard(
                repoSlug = repoSlug,
                span = summarySpan,
                hasTranslationKey = hasTranslationKey,
                targetLang = targetLang,
                retainedApkFile = retainedApk,
                linkedPackage = state.repo?.linkedPackage,
                onOpenTranslationSettings = onOpenTranslationSettings,
                modifier = contentModifier.padding(bottom = HistoryItemSpacing),
            )
        }
    }
    // 头部行动区已在展示新版待装包体检卡时，同版本 Release 卡片不再重复渲染第二张体检卡
    val headerDiffTag = state.repo?.let { r ->
        val snap = state.snapshot
        val apkTag = snap?.currentReleaseTag
        val downloaded = r.downloadedApk
        if (!r.linkedPackage.isNullOrBlank() && apkTag != null && downloaded != null &&
            downloaded.version == apkTag && localVersion != null &&
            snap.compareWithInstalled(snap.currentComparableVersion ?: apkTag, localVersion)?.let { it > 0 } == true
        ) {
            apkTag
        } else null
    }
    if (localTarget != null) {
        item(key = "releases:${localTarget.version}", contentType = "release") {
            CandyCard(modifier = contentModifier.padding(bottom = HistoryItemSpacing).fillMaxWidth()) {
                SavedPackageAction(
                    record = localTarget,
                    repoId = activeRepoId,
                    onInstall = {
                        onRead(it.version)
                        onInstallDownloaded(it)
                    },
                )
            }
        }
    }
    items(
        count = releases.size,
        key = { "releases:${releases[it].tagName}" },
        contentType = { "release" },
    ) { index ->
        val release = releases[index]
        val isLatest = release.tagName == latestStableTag
        val fromNotification = release.tagName == notificationTag
        ReleaseCard(
            release = release,
            repoId = activeRepoId,
            suppressPreInstallDiff = release.tagName == headerDiffTag,
            isLatest = isLatest,
            defaultExpandAssets = index == 0 || isLatest || fromNotification,
            modifier = refreshItemMotion(animateRefreshChanges).then(contentModifier).padding(bottom = HistoryItemSpacing),
            saved = (state.repo?.downloadedApk ?: state.previewDownloadedApk)?.takeIf { it.version == release.tagName },
            preferredAssetPattern = state.repo?.preferredAssetPattern,
            releaseTransfer = state.download?.takeIf { it.releaseKey == release.tagName },
            selectedAssetName = state.selectedAssets[release.tagName]?.name,
            anyDownloadActive = state.download is RepoDownloadState.Active,
            repoSlug = state.displayOwner?.let { o -> state.displayRepo?.let { r -> "$o/$r" } },
            localVersion = localVersion,
            htmlBase = htmlBase,
            fromNotification = fromNotification,
            notesExpanded = release.tagName in expandedNotes,
            onToggleNotes = { onToggleNotes(release.tagName) },
            onRead = { onRead(release.tagName) },
            onSelectAsset = onSelectAsset,
            onDownload = onDownload,
            onRetry = onRetry,
            onInstallDownloaded = {
                onRead(release.tagName)
                onInstallDownloaded(it)
            },
            onDeleteDownloaded = onDeleteDownloaded,
            onCancelDownload = onCancelDownload,
            allowDownload = allowDownload,
            addingSubscription = state.addingSubscription,
            onAddSubscription = onAddSubscription,
            translatedName = release.name?.trim()?.let { translatedTexts[it] },
            translatedBody = translatedTexts[release.body],
            translateEnabled = translateEnabled,
            bodyTranslateFailed = release.body in failedBodies,
        )
    }
    item(key = "releases-footer") {
        HistoryFooter(
            state = state,
            tab = DetailViewModel.DetailTab.RELEASES,
            displayedCount = releases.size + if (localTarget == null) 0 else 1,
            showPagingIndicator = showPagingIndicator,
            modifier = contentModifier,
            onLoadMore = onLoadMore,
        )
    }
}

private enum class ReleaseBadgeKind { LATEST, PRERELEASE, INSTALLED }

private data class ReleaseBadgeSpec(
    val id: String,
    val label: String,
    val kind: ReleaseBadgeKind,
)

@Composable
private fun ReleaseCard(
    release: ReleaseRecord,
    repoId: Long?,
    suppressPreInstallDiff: Boolean = false,
    isLatest: Boolean,
    defaultExpandAssets: Boolean,
    modifier: Modifier,
    saved: DownloadedApk?,
    preferredAssetPattern: String? = null,
    releaseTransfer: RepoDownloadState?,
    selectedAssetName: String?,
    anyDownloadActive: Boolean,
    repoSlug: String?,
    localVersion: String?,
    htmlBase: String,
    fromNotification: Boolean,
    notesExpanded: Boolean,
    onToggleNotes: () -> Unit,
    onRead: () -> Unit,
    onSelectAsset: (String, ApkAsset) -> Unit,
    onDownload: (ReleaseRecord, ApkAsset) -> Unit,
    onRetry: (ReleaseRecord, ApkAsset) -> Unit,
    onInstallDownloaded: (DownloadedApk) -> Unit,
    onDeleteDownloaded: (DownloadedApk) -> Unit,
    onCancelDownload: () -> Unit,
    allowDownload: Boolean = true,
    addingSubscription: Boolean = false,
    onAddSubscription: (() -> Unit)? = null,
    translatedName: String? = null,
    translatedBody: String? = null,
    translateEnabled: Boolean = false,
    bodyTranslateFailed: Boolean = false,
) {
    val scheme = MiuixTheme.colorScheme
    val uriHandler = rememberExternalUriHandler()
    val candidates = remember(release) { ApkPicker.apkCandidates(release.apkAssets) }
    val pickResult = remember(release, preferredAssetPattern) {
        ApkPicker.pickWithPreference(release.apkAssets, Build.SUPPORTED_ABIS.toList(), preferredAssetPattern)
    }
    val autoPick = pickResult.asset
    val isAuto = pickResult.isAuto
    val fromMemory = pickResult.fromMemory
    val preferredName = selectedAssetName ?: releaseTransfer?.assetName ?: saved?.displayAssetName
    val selected = candidates.find { it.name == preferredName } ?: autoPick
    val hasNotes = release.body.isNotBlank()
    val totalAssetsCount = candidates.size + release.otherAssets.size
    val showAssetsSection = totalAssetsCount > 0 || saved != null
    val hasCardTransfer = releaseTransfer != null &&
        (releaseTransfer !is RepoDownloadState.Active || !releaseTransfer.fromHeader)
    val initialAssetsOpen = defaultExpandAssets || hasCardTransfer || saved != null
    // 仅以 tagName 为 key 保留用户手动折叠状态；卡片内开始下载/失败时按需自动展开
    var assetsExpanded by rememberSaveable(release.tagName) {
        mutableStateOf(initialAssetsOpen)
    }
    LaunchedEffect(hasCardTransfer) {
        if (hasCardTransfer) assetsExpanded = true
    }
    var otherAssetsExpanded by rememberSaveable(release.tagName) { mutableStateOf(false) }

    val motion = rememberMotionEnabled()
    val shownMarkdown = translatedBody ?: release.body

    CandyCard(modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ReleaseHeader(
                release = release,
                translatedName = translatedName,
                isLatest = isLatest,
                current = localVersion != null && (
                    VersionCompare.matchesTag(release.tagName, localVersion) ||
                        release.resolvedVersion?.let { VersionCompare.matchesTag(it, localVersion) } == true
                    ),
                onOpenOnGitHub = {
                    onRead()
                    uriHandler.openUri("$htmlBase/releases/tag/${Uri.encode(release.tagName)}")
                },
            )
            if (fromNotification) {
                Text(
                    text = stringResource(R.string.detail_release_from_notification),
                    style = MiuixTheme.textStyles.footnote2,
                    color = scheme.primaryVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                )
            }

            // ── 更新说明区（固定手风琴标题 Release notes ▾/▴；正文 260dp 限高内滚）──
            if (hasNotes) {
                SectionDivider(Modifier.padding(horizontal = 16.dp))
                ReleaseNotesToggleHeader(
                    expanded = notesExpanded,
                    onClick = {
                        onRead()
                        onToggleNotes()
                    },
                )
                io.candy.tick.ui.common.CandyExpandableVisibility(
                    visible = notesExpanded,
                    motionEnabled = motion,
                    expandFrom = Alignment.Top,
                    shrinkTowards = Alignment.Top,
                    label = "releaseNotes",
                ) {
                    Column(
                        modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                    ) {
                        val bodyTranslating = translateEnabled &&
                            release.body.isNotBlank() &&
                            translatedBody == null &&
                            !bodyTranslateFailed
                        val showBodyTranslating = io.candy.tick.ui.common.rememberMinDwellBusy(busy = bodyTranslating)
                        val bodyAlpha = animateFloatAsState(
                            targetValue = if (showBodyTranslating) 0.50f else 1f,
                            animationSpec = if (motion) tween(Motion.PHASE) else androidx.compose.animation.core.snap(),
                            label = "releaseBodyAlpha",
                        )
                        AnimatedVisibility(
                            visible = showBodyTranslating,
                            enter = if (motion) {
                                expandVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
                            } else androidx.compose.animation.EnterTransition.None,
                            exit = if (motion) {
                                shrinkVertically(tween(Motion.MICRO, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
                            } else androidx.compose.animation.ExitTransition.None,
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                                    .squircleBackground(color = scheme.primaryContainer, cornerRadius = CandyRadius.Badge)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LoadingDots(size = 12.dp, contentDescription = null)
                                Text(
                                    text = stringResource(R.string.detail_translating),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = scheme.primaryVariant,
                                )
                            }
                        }
                        AnimatedContent(
                            targetState = shownMarkdown,
                            transitionSpec = {
                                statusTextTransition(
                                    motion = motion,
                                    sizeTransform = SizeTransform(clip = false) { _, _ ->
                                        if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                                    },
                                )
                            },
                            modifier = Modifier.graphicsLayer { alpha = bodyAlpha.value },
                            label = "releaseBodyTranslate",
                        ) { bodyText ->
                            ReleaseNotesBody(
                                markdown = bodyText,
                                repoSlug = repoSlug,
                                repoUrl = htmlBase,
                                tag = release.tagName,
                                maxHeight = 260.dp,
                                spaceAfter = 0.dp,
                                // 右上角已有 ↗ 直达入口；仅当正文超长被截断预览时才在底部补完整日志入口
                                showSource = false,
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                showScrollBar = true,
                                fadeColor = scheme.surfaceContainer,
                            )
                        }
                    }
                }
            }

            // ── Assets 折叠区（主区 APK 单选与下载四相动效 + 次级非 APK 资产）──
            if (showAssetsSection) {
                SectionDivider(Modifier.padding(horizontal = 16.dp))
                AssetsAccordionHeader(
                    count = totalAssetsCount,
                    expanded = assetsExpanded,
                    onClick = {
                        onRead()
                        assetsExpanded = !assetsExpanded
                    },
                )
                io.candy.tick.ui.common.CandyExpandableVisibility(
                    visible = assetsExpanded,
                    motionEnabled = motion,
                    expandFrom = Alignment.Top,
                    shrinkTowards = Alignment.Top,
                    label = "releaseAssets",
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (saved != null && candidates.none { it.name == saved.displayAssetName }) {
                            SavedPackageAction(saved, repoId, onInstallDownloaded)
                        }
                        if (candidates.isNotEmpty()) {
                            val multiple = candidates.size > 1
                            Column(if (allowDownload && multiple) Modifier.selectableGroup() else Modifier) {
                                candidates.forEach { asset ->
                                    AssetRow(
                                        asset = asset,
                                        recommended = multiple && isAuto && autoPick?.name == asset.name,
                                        remembered = multiple && fromMemory && autoPick?.name == asset.name,
                                        selectable = allowDownload && multiple,
                                        selected = allowDownload && selected?.name == asset.name,
                                        onSelect = {
                                            if (allowDownload) {
                                                onRead()
                                                onSelectAsset(release.tagName, asset)
                                            }
                                        },
                                    )
                                }
                            }
                        } else if (saved == null) {
                            Text(
                                text = stringResource(R.string.detail_no_apk),
                                style = MiuixTheme.textStyles.footnote2,
                                color = scheme.onBackgroundVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }

                        if (release.otherAssets.isNotEmpty()) {
                            if (candidates.isEmpty()) {
                                // 纯无 APK 版本直接列出其他资产，避免「Assets → +N other assets」折叠套折叠
                                OtherAssetsList(
                                    assets = release.otherAssets,
                                    onOpenAsset = { uriHandler.openUri(it.url) },
                                )
                            } else {
                                OtherAssetsToggleRow(
                                    count = release.otherAssets.size,
                                    expanded = otherAssetsExpanded,
                                    onClick = { otherAssetsExpanded = !otherAssetsExpanded },
                                )
                                io.candy.tick.ui.common.CandyExpandableVisibility(
                                    visible = otherAssetsExpanded,
                                    motionEnabled = motion,
                                    expandFrom = Alignment.Top,
                                    shrinkTowards = Alignment.Top,
                                    label = "releaseOtherAssets",
                                ) {
                                    OtherAssetsList(
                                        assets = release.otherAssets,
                                        onOpenAsset = { uriHandler.openUri(it.url) },
                                    )
                                }
                            }
                        }

                        if (allowDownload && candidates.isNotEmpty()) {
                            ReleaseDownloadActionArea(
                                release = release,
                                repoId = repoId,
                                suppressPreInstallDiff = suppressPreInstallDiff,
                                candidates = candidates,
                                selected = selected,
                                saved = saved,
                                releaseTransfer = releaseTransfer,
                                anyDownloadActive = anyDownloadActive,
                                onDownload = onDownload,
                                onRetry = onRetry,
                                onInstallDownloaded = onInstallDownloaded,
                                onDeleteDownloaded = onDeleteDownloaded,
                                onCancelDownload = onCancelDownload,
                            )
                        } else if (!allowDownload && candidates.isNotEmpty() && onAddSubscription != null) {
                            io.candy.tick.ui.common.SecondaryButton(
                                text = stringResource(R.string.preview_add_to_download),
                                leadingIcon = R.drawable.ic_add,
                                onClick = onAddSubscription,
                                enabled = !addingSubscription,
                                busyText = if (addingSubscription) stringResource(R.string.add_saving) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseDownloadActionArea(
    release: ReleaseRecord,
    repoId: Long?,
    suppressPreInstallDiff: Boolean = false,
    candidates: List<ApkAsset>,
    selected: ApkAsset?,
    saved: DownloadedApk?,
    releaseTransfer: RepoDownloadState?,
    anyDownloadActive: Boolean,
    onDownload: (ReleaseRecord, ApkAsset) -> Unit,
    onRetry: (ReleaseRecord, ApkAsset) -> Unit,
    onInstallDownloaded: (DownloadedApk) -> Unit,
    onDeleteDownloaded: (DownloadedApk) -> Unit,
    onCancelDownload: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val mine = releaseTransfer != null && releaseTransfer.assetName == selected?.name
    val downloaded = saved?.takeIf { selected != null && it.matchesAsset(selected) }
    val actionPhase = when {
        releaseTransfer is RepoDownloadState.Active && !releaseTransfer.fromHeader -> "progress"
        mine && releaseTransfer is RepoDownloadState.Failed -> "failed"
        else -> "button"
    }
    val motion = rememberMotionEnabled()
    val actionDuration = if (motion) Motion.PHASE else 0
    Box(modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
        AnimatedContent(
            targetState = actionPhase to releaseTransfer,
            contentKey = { it.first },
            transitionSpec = { downloadActionTransition(duration = actionDuration, clip = true) },
            label = "releaseAction",
        ) { (phase, transfer) ->
            val current = phase == actionPhase
            when (phase) {
                "progress" -> {
                    val active = transfer as RepoDownloadState.Active
                    val totalBytes = active.totalBytes.takeIf { it > 0L }
                        ?: candidates.find { it.name == active.assetName }?.size
                        ?: 0L
                    DownloadProgress(
                        progress = active.progress,
                        bytesRead = active.bytesRead,
                        totalBytes = totalBytes,
                        verifying = active.verifying,
                        channelHost = active.accelHost,
                        showChannel = active.showChannel,
                        channelPending = active.channelPending,
                        onCancel = { if (current) onCancelDownload() },
                    )
                }
                "failed" -> InlineErrorRow(
                    message = downloadFailureText(transfer as? RepoDownloadState.Failed),
                    onRetry = { if (current) selected?.let { onRetry(release, it) } },
                )
                else -> {
                    // 安装 ↔ 下载共用同一枚主按钮壳，删除钮独立水平收展，消除删除瞬间的双按钮错位重影
                    val isDownloaded = downloaded != null
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PrimaryButton(
                                text = stringResource(
                                    when {
                                        isDownloaded -> R.string.install_apk
                                        selected != null -> R.string.download_apk
                                        else -> R.string.detail_select_asset_hint
                                    },
                                ),
                                leadingIcon = when {
                                    isDownloaded -> R.drawable.ic_package
                                    selected != null -> R.drawable.ic_download
                                    else -> null
                                },
                                onClick = {
                                    if (!current) return@PrimaryButton
                                    if (isDownloaded) {
                                        onInstallDownloaded(downloaded)
                                    } else {
                                        selected?.let { onDownload(release, it) }
                                    }
                                },
                                enabled = isDownloaded || (selected != null && !anyDownloadActive),
                                modifier = Modifier.weight(1f),
                            )
                            AnimatedVisibility(
                                visible = isDownloaded,
                                enter = if (motion) {
                                    androidx.compose.animation.expandHorizontally(
                                        tween(Motion.PHASE, easing = Motion.Decelerate),
                                        expandFrom = Alignment.End,
                                    ) + fadeIn(tween(Motion.MICRO, delayMillis = Motion.PRESS / 2))
                                } else androidx.compose.animation.EnterTransition.None,
                                exit = if (motion) {
                                    fadeOut(tween(Motion.PRESS)) + androidx.compose.animation.shrinkHorizontally(
                                        tween(Motion.PHASE, easing = Motion.Decelerate),
                                        shrinkTowards = Alignment.End,
                                    )
                                } else androidx.compose.animation.ExitTransition.None,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Spacer(Modifier.width(12.dp))
                                    PressIconButton(
                                        onClick = {
                                            downloaded?.let {
                                                onDeleteDownloaded(it)
                                            }
                                        },
                                        enabled = current && isDownloaded,
                                        contentDescription = stringResource(R.string.detail_delete_download),
                                    ) {
                                        val semantic = LocalCandySemanticColors.current
                                        Icon(
                                            imageVector = ImageVector.vectorResource(R.drawable.ic_delete),
                                            contentDescription = null,
                                            tint = semantic.onErrorContainer,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (isDownloaded && repoId != null && !suppressPreInstallDiff) {
                            val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as io.candy.tick.CandyTickApp
                            val retainedApk by androidx.compose.runtime.produceState<java.io.File?>(
                                initialValue = null,
                                key1 = repoId,
                                key2 = downloaded,
                            ) {
                                value = app.container.repoDownloadHost.retainedApkFile(repoId, downloaded)
                            }
                            retainedApk?.let { apk ->
                                io.candy.tick.ui.common.PreInstallDiffCard(
                                    packageName = null,
                                    apkFiles = listOf(apk),
                                    appInspector = app.container.appInspector,
                                    inSheet = false,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedPackageAction(
    record: DownloadedApk,
    repoId: Long? = null,
    onInstall: (DownloadedApk) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        StatusPage(
            title = stringResource(R.string.detail_saved_package, record.version),
            subtitle = record.displayAssetName,
            actionLabel = stringResource(R.string.install_apk),
            onAction = { onInstall(record) },
            compact = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        if (repoId != null) {
            val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as io.candy.tick.CandyTickApp
            val retainedApk by androidx.compose.runtime.produceState<java.io.File?>(
                initialValue = null,
                key1 = repoId,
                key2 = record,
            ) {
                value = app.container.repoDownloadHost.retainedApkFile(repoId, record)
            }
            retainedApk?.let { apk ->
                io.candy.tick.ui.common.PreInstallDiffCard(
                    packageName = null,
                    apkFiles = listOf(apk),
                    appInspector = app.container.appInspector,
                    inSheet = false,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ReleaseHeader(
    release: ReleaseRecord,
    translatedName: String?,
    isLatest: Boolean,
    current: Boolean,
    onOpenOnGitHub: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val rawName = release.name?.trim()?.takeIf {
        it.isNotEmpty() && !VersionCompare.displayVersion(it).equals(VersionCompare.displayVersion(release.tagName), ignoreCase = true)
    }
    val customName = if (rawName != null) translatedName ?: rawName else null
    val published = if (release.isRollingTag && release.hasUpdatedAssets) {
        release.assetsUpdatedAt?.let { stringResource(R.string.store_sort_meta_updated, relTimeString(it)) }
    } else {
        release.publishedAt?.let { relTimeString(it) }
    }
    val versionLabel = stringResource(R.string.copy_label_version)

    val latestLabel = stringResource(R.string.release_badge_latest)
    val prereleaseLabel = stringResource(R.string.release_badge_prerelease)
    val installedLabel = stringResource(R.string.release_current)
    val badges = remember(isLatest, release.prerelease, current, latestLabel, prereleaseLabel, installedLabel) {
        buildList {
            if (isLatest) add(ReleaseBadgeSpec("latest", latestLabel, ReleaseBadgeKind.LATEST))
            if (release.prerelease) add(ReleaseBadgeSpec("pre", prereleaseLabel, ReleaseBadgeKind.PRERELEASE))
            if (current) add(ReleaseBadgeSpec("installed", installedLabel, ReleaseBadgeKind.INSTALLED))
        }
    }

    val titleStyle: TextStyle = MiuixTheme.textStyles.title4.copy(
        fontFeatureSettings = "tnum",
        color = scheme.onBackground,
    )
    val badgeTextStyle = BadgeNumericStyle

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressCopy(versionLabel, release.tagName)
            .padding(start = 16.dp, end = 0.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = customName ?: release.tagName,
                style = titleStyle,
            )
            if (badges.isNotEmpty() || published != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    badges.forEach { badge ->
                        ReleaseBadgePill(badge.label, badge.kind, badgeTextStyle)
                    }
                    if (published != null) {
                        Text(
                            text = published,
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onBackgroundVariant,
                        )
                    }
                }
            }
        }
        // 右上角外链图标（标准 PressIconButton：48dp 热区 + 40dp 按压圆；end=0dp 使 16dp 图标右缘落在标准 16dp 边距线上）
        io.candy.tick.ui.common.PressIconButton(
            onClick = onOpenOnGitHub,
            contentDescription = stringResource(R.string.release_open_on_github),
            containerColor = scheme.surfaceContainer,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_external_link),
                contentDescription = null,
                tint = scheme.onBackgroundVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ReleaseBadgePill(
    label: String,
    kind: ReleaseBadgeKind,
    textStyle: TextStyle,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val (bgColor, fgColor) = when (kind) {
        ReleaseBadgeKind.LATEST -> scheme.primaryContainer to scheme.onPrimaryContainer
        ReleaseBadgeKind.PRERELEASE -> semantic.warningContainer to semantic.warning
        ReleaseBadgeKind.INSTALLED -> semantic.successContainer to semantic.success
    }
    Box(
        modifier = Modifier
            .background(bgColor, CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = textStyle,
            color = fgColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ReleaseNotesToggleHeader(
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(if (motion) Motion.PANEL else 0, easing = Motion.Decelerate),
        label = "notesChevron",
    )
    val indication = LocalIndication.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = indication,
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.collapse_details else R.string.expand_details),
                onClick = onClick,
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_book_open),
            contentDescription = null,
            tint = scheme.onBackgroundVariant,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = stringResource(R.string.release_notes),
            style = SectionLabelStyle,
            color = scheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
            contentDescription = null,
            tint = scheme.onBackgroundVariant,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = rotation },
        )
    }
}

@Composable
private fun AssetsAccordionHeader(
    count: Int,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(if (motion) Motion.PANEL else 0, easing = Motion.Decelerate),
        label = "assetsChevron",
    )
    val indication = LocalIndication.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = indication,
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.collapse_details else R.string.expand_details),
                onClick = onClick,
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_package),
            contentDescription = null,
            tint = scheme.onBackgroundVariant,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = stringResource(R.string.release_assets),
            style = SectionLabelStyle,
            color = scheme.onBackground,
        )
        if (count > 0) {
            Box(
                modifier = Modifier
                    .heightIn(min = 18.dp)
                    .widthIn(min = 18.dp)
                    .background(scheme.surfaceContainerHigh, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = count.toString(),
                    style = BadgeNumericStyle,
                    color = scheme.onBackgroundVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
            contentDescription = null,
            tint = scheme.onBackgroundVariant,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = rotation },
        )
    }
}

@Composable
private fun OtherAssetsToggleRow(
    count: Int,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(if (motion) Motion.PANEL else 0, easing = Motion.Decelerate),
        label = "otherAssetsChevron",
    )
    val indication = LocalIndication.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(CandyRadius.Inner)
            .clickable(
                interactionSource = null,
                indication = indication,
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.collapse_details else R.string.expand_details),
                onClick = onClick,
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = TextInset, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
            contentDescription = null,
            tint = scheme.onBackgroundVariant,
            modifier = Modifier
                .size(14.dp)
                .graphicsLayer { rotationZ = rotation },
        )
        Text(
            text = pluralStringResource(R.plurals.release_other_assets, count, count),
            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
            color = scheme.onBackgroundVariant,
        )
    }
}

@Composable
private fun OtherAssetsList(
    assets: List<ApkAsset>,
    onOpenAsset: (ApkAsset) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    // 去嵌套卡片（/distill）：在 ReleaseCard 内直接以极细分割线平铺次级资产行，避免卡中套卡
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        assets.forEachIndexed { idx, asset ->
            if (idx > 0) SectionDivider(Modifier.padding(horizontal = 8.dp))
            val assetIndication = androidx.compose.foundation.LocalIndication.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = null,
                        indication = assetIndication,
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.open_in_browser),
                        onClick = { onOpenAsset(asset) },
                    )
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_file),
                    contentDescription = null,
                    tint = scheme.onBackgroundVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = asset.name,
                    style = MonoTokenStyle,
                    color = scheme.onBackgroundVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                asset.size.takeIf { it > 0 }?.let { size ->
                    Text(
                        text = CountFormat.formatBytes(size),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onBackgroundVariant,
                    )
                }
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_external_link),
                    contentDescription = null,
                    tint = scheme.onBackgroundVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

private val AssetRowInset = 4.dp
private val TextInset = 8.dp

@Composable
private fun AssetRow(
    asset: ApkAsset,
    recommended: Boolean,
    remembered: Boolean = false,
    selectable: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val selection = if (selectable) {
        val indication = LocalIndication.current
        Modifier
            .squircleClip(CandyRadius.Inner)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = null,
                indication = indication,
                onClick = onSelect,
            )
            .heightIn(min = 48.dp)
    } else Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(selection)
            .padding(horizontal = TextInset, vertical = AssetRowInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectable) {
            top.yukonga.miuix.kmp.basic.RadioButton(
                selected = selected,
                onClick = null,
            )
            Spacer(Modifier.width(8.dp))
        } else {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_package),
                contentDescription = null,
                tint = scheme.onBackgroundVariant,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = asset.name,
            style = MonoTokenStyle,
            color = scheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        asset.size.takeIf { it > 0 }?.let { size ->
            Spacer(Modifier.width(8.dp))
            Text(
                text = CountFormat.formatBytes(size),
                style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                color = scheme.onBackgroundVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (recommended) {
            Spacer(Modifier.width(8.dp))
            ReleaseBadgePill(
                label = stringResource(if (remembered) R.string.asset_remembered else R.string.asset_recommended),
                kind = ReleaseBadgeKind.LATEST,
                textStyle = MiuixTheme.textStyles.footnote2,
            )
        }
    }
}
