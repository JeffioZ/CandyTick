package io.candy.tick.ui.detail

import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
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
import io.candy.tick.ui.common.copyTextWithFeedback
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.longPressCopy
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.rememberRowPressTint
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.ui.theme.ReleaseLatestDark
import io.candy.tick.ui.theme.ReleaseLatestLight
import io.candy.tick.ui.theme.ReleasePrereleaseDark
import io.candy.tick.ui.theme.ReleasePrereleaseLight
import io.candy.tick.util.ApkPicker
import io.candy.tick.util.CountFormat
import io.candy.tick.util.VersionCompare
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 判定 GitHub 语义的 Latest 版本 tag：基于原始发布列表（排除通知临时置顶项）中
 * 第一条非预发布、非草稿的正式版本。
 */
internal fun latestStableReleaseTag(releases: List<ReleaseRecord>): String? =
    releases.firstOrNull { !it.prerelease && !it.draft }?.tagName

private val MD_LINK_REGEX = Regex("""\[([^\]]+)]\([^)]+\)""")
private val MD_HTML_TAG_REGEX = Regex("""<[^>]+>""")
private val MD_HTML_COMMENT_REGEX = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
private val MD_DECORATION_REGEX = Regex("""[*_`~]+""")
private val MD_HEADING_OR_LIST_PREFIX = Regex("""^(?:#+\s*|[-*+]\s+|\d+\.\s+|>\s+|\[[ xX]]\s+)""")
private val WHITESPACE_REGEX = Regex("""\s+""")
private const val PREVIEW_SCAN_LIMIT = 2048

/** 为折叠态更新日志提取干净的单行纯文本摘要（轻量扫描前 2048 字符，不触发完整 Markdown 解析）。 */
internal fun releaseNotesFirstLinePreview(markdown: String): String {
    if (markdown.isBlank()) return ""
    val head = if (markdown.length > PREVIEW_SCAN_LIMIT) markdown.substring(0, PREVIEW_SCAN_LIMIT) else markdown
    val cleaned = MD_HTML_COMMENT_REGEX.replace(head, "")
    for (rawLine in cleaned.lineSequence()) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) continue
        // 跳过纯分割线、HTML 块标签行及未闭合的长 HTML 注释起始行
        if (trimmed.all { it == '-' || it == '*' || it == '_' || it == '=' }) continue
        if (trimmed.startsWith("<!--") || (trimmed.startsWith("<") && trimmed.endsWith(">"))) continue
        var line = trimmed
        // 剥离多层前缀（如 "- [x] **Fix**"）
        repeat(3) {
            val stripped = MD_HEADING_OR_LIST_PREFIX.replaceFirst(line, "").trim()
            if (stripped == line) return@repeat
            line = stripped
        }
        line = MD_LINK_REGEX.replace(line, "$1")
        line = MD_HTML_TAG_REGEX.replace(line, " ")
        line = MD_DECORATION_REGEX.replace(line, "")
        line = WHITESPACE_REGEX.replace(line, " ").trim()
        if (line.isNotEmpty()) return line
    }
    return ""
}

/** Release 历史 + APK 资产（GitHub Native 卡片结构：语义徽章 + 摘要折叠 + 分层 Assets） */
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
    translatedTexts: Map<String, String> = emptyMap(),
    translateEnabled: Boolean = false,
    failedBodies: Set<String> = emptySet(),
) {
    if (localTarget != null) {
        item(key = "releases:${localTarget.version}", contentType = "release") {
            Card(modifier = contentModifier.fillMaxWidth()) {
                SavedPackageAction(localTarget) {
                    onRead(it.version)
                    onInstallDownloaded(it)
                }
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
            isLatest = isLatest,
            defaultExpandAssets = index == 0 || isLatest || fromNotification,
            modifier = refreshItemMotion(animateRefreshChanges).then(contentModifier),
            state = state,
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
            translatedTexts = translatedTexts,
            translateEnabled = translateEnabled,
            failedBodies = failedBodies,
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
    isLatest: Boolean,
    defaultExpandAssets: Boolean,
    modifier: Modifier,
    state: DetailViewModel.UiState,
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
    translatedTexts: Map<String, String> = emptyMap(),
    translateEnabled: Boolean = false,
    failedBodies: Set<String> = emptySet(),
) {
    val scheme = MiuixTheme.colorScheme
    val uriHandler = rememberExternalUriHandler()
    val candidates = remember(release) { ApkPicker.apkCandidates(release.apkAssets) }
    val (autoPick, isAuto) = remember(release) {
        ApkPicker.pick(release.apkAssets, Build.SUPPORTED_ABIS.toList())
    }
    val saved = state.repo?.downloadedApk?.takeIf { it.version == release.tagName }
    val releaseTransfer = state.download?.takeIf { it.releaseKey == release.tagName }
    val preferredName = state.selectedAssets[release.tagName]?.name ?: releaseTransfer?.assetName ?: saved?.displayAssetName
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
    val panelDur = if (motion) Motion.PANEL else 0
    val shownMarkdown = translatedTexts[release.body] ?: release.body
    val notesPreview = remember(shownMarkdown) { releaseNotesFirstLinePreview(shownMarkdown) }

    Card(modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ReleaseHeader(
                release = release,
                translatedName = release.name?.trim()?.let { translatedTexts[it] },
                isLatest = isLatest,
                current = localVersion != null && VersionCompare.matchesTag(release.tagName, localVersion),
                hasNotes = hasNotes,
                expanded = notesExpanded,
                onToggleNotes = {
                    onRead()
                    onToggleNotes()
                },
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

            // ── 更新说明区（常驻折叠行：收起显示 1 行摘要 ▾，展开原地切为 Release notes ▴；正文 260dp 限高内滚）──
            if (hasNotes) {
                SectionDivider(Modifier.padding(horizontal = 16.dp))
                ReleaseNotesToggleHeader(
                    preview = notesPreview.ifEmpty { stringResource(R.string.release_notes) },
                    expanded = notesExpanded,
                    onClick = {
                        onRead()
                        onToggleNotes()
                    },
                )
                AnimatedVisibility(
                    visible = notesExpanded,
                    enter = expandVertically(
                        animationSpec = tween(panelDur, easing = Motion.Decelerate),
                    ) + fadeIn(animationSpec = tween(panelDur)),
                    exit = shrinkVertically(
                        animationSpec = tween(panelDur, easing = Motion.Decelerate),
                    ) + fadeOut(animationSpec = tween(panelDur)),
                ) {
                    Column(
                        modifier = Modifier
                            .graphicsLayer()
                            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
                    ) {
                        val bodyTranslating = translateEnabled &&
                            release.body.isNotBlank() &&
                            release.body !in translatedTexts &&
                            release.body !in failedBodies
                        val bodyAlpha by animateFloatAsState(
                            targetValue = if (bodyTranslating) 0.50f else 1f,
                            animationSpec = tween(if (motion) Motion.PHASE else 0),
                            label = "releaseBodyAlpha",
                        )
                        AnimatedVisibility(
                            visible = bodyTranslating,
                            enter = expandVertically(tween(if (motion) Motion.PHASE else 0)) +
                                fadeIn(tween(if (motion) Motion.PHASE else 0)),
                            exit = shrinkVertically(tween(if (motion) Motion.PHASE else 0)) +
                                fadeOut(tween(if (motion) Motion.PHASE else 0)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(bottom = 8.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(scheme.primaryVariant.copy(alpha = 0.12f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LoadingDots(dotSize = 4.5.dp, contentDescription = null)
                                Text(
                                    text = stringResource(R.string.detail_translating),
                                    style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                                    color = scheme.primaryVariant,
                                )
                            }
                        }
                        AnimatedContent(
                            targetState = shownMarkdown,
                            transitionSpec = {
                                val enterDur = if (motion) Motion.PANEL else 0
                                val exitDur = if (motion) Motion.MICRO else 0
                                (
                                    fadeIn(tween(enterDur)) + slideInVertically(
                                        tween(enterDur, easing = Motion.Decelerate),
                                    ) { 10 }
                                ).togetherWith(fadeOut(tween(exitDur))).using(
                                    SizeTransform(clip = false) { _, _ -> tween(enterDur) },
                                )
                            },
                            modifier = Modifier.graphicsLayer { alpha = bodyAlpha },
                            label = "releaseBodyTranslate",
                        ) { bodyText ->
                            ReleaseNotesBody(
                                markdown = bodyText,
                                repoSlug = state.displayOwner?.let { o -> state.displayRepo?.let { r -> "$o/$r" } },
                                repoUrl = htmlBase,
                                tag = release.tagName,
                                maxHeight = 260.dp,
                                spaceAfter = 0.dp,
                                // 右上角已有 ↗ 直达入口；仅当正文超长被截断预览时才在底部补完整日志入口
                                showSource = false,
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
                AnimatedVisibility(
                    visible = assetsExpanded,
                    enter = expandVertically(tween(panelDur, easing = Motion.Decelerate)) + fadeIn(tween(panelDur)),
                    exit = shrinkVertically(tween(panelDur, easing = Motion.Decelerate)) + fadeOut(tween(panelDur)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (saved != null && candidates.none { it.name == saved.displayAssetName }) {
                            SavedPackageAction(saved, onInstallDownloaded)
                        }
                        if (candidates.isNotEmpty()) {
                            val multiple = candidates.size > 1
                            Column(if (allowDownload && multiple) Modifier.selectableGroup() else Modifier) {
                                candidates.forEach { asset ->
                                    AssetRow(
                                        asset = asset,
                                        recommended = multiple && isAuto && autoPick?.name == asset.name,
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
                                AnimatedVisibility(
                                    visible = otherAssetsExpanded,
                                    enter = expandVertically(tween(panelDur, easing = Motion.Decelerate)) +
                                        fadeIn(tween(panelDur)),
                                    exit = shrinkVertically(tween(panelDur, easing = Motion.Decelerate)) +
                                        fadeOut(tween(panelDur)),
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
                                candidates = candidates,
                                selected = selected,
                                saved = saved,
                                releaseTransfer = releaseTransfer,
                                anyDownloadActive = state.download is RepoDownloadState.Active,
                                onDownload = onDownload,
                                onRetry = onRetry,
                                onInstallDownloaded = onInstallDownloaded,
                                onDeleteDownloaded = onDeleteDownloaded,
                                onCancelDownload = onCancelDownload,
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
    val downloaded = saved?.takeIf { it.displayAssetName == selected?.name }
    val actionPhase = when {
        releaseTransfer is RepoDownloadState.Active && !releaseTransfer.fromHeader -> "progress"
        downloaded != null -> "downloaded"
        mine && releaseTransfer is RepoDownloadState.Failed -> "failed"
        else -> "download"
    }
    val actionDuration = if (rememberMotionEnabled()) Motion.PHASE else 0
    Box(modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
        AnimatedContent(
            targetState = actionPhase to releaseTransfer,
            contentKey = { it.first },
            transitionSpec = { downloadActionTransition(duration = actionDuration) },
            label = "releaseAction",
        ) { (phase, transfer) ->
            val current = phase == actionPhase
            when (phase) {
                "downloaded" -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        PrimaryButton(
                            text = stringResource(R.string.install_apk),
                            onClick = { downloaded?.let(onInstallDownloaded) },
                            enabled = current,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    PressIconButton(
                        onClick = { downloaded?.let(onDeleteDownloaded) },
                        enabled = current,
                        contentDescription = stringResource(R.string.detail_delete_download),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_delete),
                            contentDescription = null,
                            tint = scheme.onErrorContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                "progress" -> {
                    val active = transfer as RepoDownloadState.Active
                    DownloadProgress(
                        progress = active.progress,
                        sizeBytes = candidates.find { it.name == active.assetName }?.size ?: 0L,
                        onCancel = onCancelDownload,
                        cancelEnabled = current,
                    )
                }
                "failed" -> InlineErrorRow(
                    message = downloadFailureText(transfer as? RepoDownloadState.Failed),
                    onRetry = { selected?.let { onRetry(release, it) } },
                    retryEnabled = current,
                )
                else -> {
                    PrimaryButton(
                        text = stringResource(
                            if (selected != null) R.string.download_apk else R.string.detail_select_asset_hint,
                        ),
                        onClick = { selected?.let { onDownload(release, it) } },
                        enabled = selected != null && current && !anyDownloadActive,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedPackageAction(record: DownloadedApk, onInstall: (DownloadedApk) -> Unit) {
    StatusPage(
        title = stringResource(R.string.detail_saved_package, record.version),
        subtitle = record.displayAssetName,
        actionLabel = stringResource(R.string.install_apk),
        onAction = { onInstall(record) },
        compact = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReleaseHeader(
    release: ReleaseRecord,
    translatedName: String?,
    isLatest: Boolean,
    current: Boolean,
    hasNotes: Boolean,
    expanded: Boolean,
    onToggleNotes: () -> Unit,
    onOpenOnGitHub: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val rawName = release.name?.trim()?.takeIf {
        it.isNotEmpty() && !VersionCompare.displayVersion(it).equals(VersionCompare.displayVersion(release.tagName), ignoreCase = true)
    }
    val customName = if (rawName != null) translatedName ?: rawName else null
    val published = release.publishedAt?.let { relTimeString(it) }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val versionLabel = stringResource(R.string.copy_label_version)
    val copyVersionLabel = stringResource(R.string.action_copy_item, versionLabel)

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

    val headerAction = if (hasNotes) {
        val (pressSrc, pressColor) = rememberRowPressTint()
        Modifier
            .background(pressColor)
            .combinedClickable(
                interactionSource = pressSrc,
                indication = null,
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.collapse_details else R.string.expand_details),
                onLongClickLabel = copyVersionLabel,
                onLongClick = { copyTextWithFeedback(context, haptic, versionLabel, release.tagName) },
                onClick = onToggleNotes,
            )
    } else {
        Modifier.longPressCopy(versionLabel, release.tagName)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(headerAction)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(modifier = Modifier.weight(1f).padding(top = 2.dp)) {
                ReleaseInlineTitleWithBadges(
                    title = customName ?: release.tagName,
                    isMonoTitle = customName == null,
                    badges = badges,
                )
            }
            // 右上角纯斜箭头 ↗：专职跳转 GitHub Release，绝不与展开日志打架、也不像「分享」
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.release_open_on_github),
                        onClick = onOpenOnGitHub,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_up_right),
                    contentDescription = stringResource(R.string.release_open_on_github),
                    tint = scheme.onBackgroundVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (published != null) {
            Text(
                text = published,
                style = MiuixTheme.textStyles.footnote2,
                color = scheme.onBackgroundVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

/** 标题与语义胶囊行内混排：多行标题折行后胶囊紧贴最后一行末尾，并通过 TextMeasurer 适配大字号缩放。 */
@Composable
private fun ReleaseInlineTitleWithBadges(
    title: String,
    isMonoTitle: Boolean,
    badges: List<ReleaseBadgeSpec>,
) {
    val scheme = MiuixTheme.colorScheme
    val titleStyle: TextStyle = if (isMonoTitle) {
        MonoTokenStyle.copy(
            fontSize = MiuixTheme.textStyles.headline2.fontSize,
            lineHeight = MiuixTheme.textStyles.headline2.lineHeight,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
    } else {
        MiuixTheme.textStyles.headline2.copy(
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
    }
    if (badges.isEmpty()) {
        Text(text = title, style = titleStyle)
        return
    }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val badgeTextStyle = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.SemiBold)
    val badgeHPaddingPx = with(density) { 8.dp.roundToPx() }
    val badgeStartGapPx = with(density) { 6.dp.roundToPx() }
    val badgeVPaddingPx = with(density) { 2.dp.roundToPx() }
    val minBadgeHeightPx = with(density) { 20.dp.roundToPx() }

    val annotated = remember(title, badges) {
        buildAnnotatedString {
            append(title)
            badges.forEach { badge ->
                appendInlineContent(badge.id, " [${badge.label}]")
            }
        }
    }
    val inlineContent = remember(badges, badgeTextStyle, density) {
        badges.associate { badge ->
            val measured = measurer.measure(badge.label, style = badgeTextStyle, maxLines = 1, softWrap = false)
            val totalWidthSp = with(density) { (badgeStartGapPx + measured.size.width + badgeHPaddingPx * 2 + 2).toSp() }
            val totalHeightSp = with(density) { maxOf(minBadgeHeightPx, measured.size.height + badgeVPaddingPx * 2).toSp() }
            badge.id to InlineTextContent(
                placeholder = Placeholder(
                    width = totalWidthSp,
                    height = totalHeightSp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                ),
            ) {
                Box(
                    modifier = Modifier.padding(start = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ReleaseBadgePill(badge.label, badge.kind, badgeTextStyle)
                }
            }
        }
    }
    BasicText(
        text = annotated,
        style = titleStyle,
        inlineContent = inlineContent,
    )
}

@Composable
private fun ReleaseBadgePill(
    label: String,
    kind: ReleaseBadgeKind,
    textStyle: TextStyle,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val pillModifier = when (kind) {
        ReleaseBadgeKind.LATEST -> {
            val colors = if (dark) ReleaseLatestDark else ReleaseLatestLight
            Modifier.border(1.dp, colors.border, CircleShape)
        }
        ReleaseBadgeKind.PRERELEASE -> {
            val colors = if (dark) ReleasePrereleaseDark else ReleasePrereleaseLight
            Modifier.border(1.dp, colors.border, CircleShape)
        }
        ReleaseBadgeKind.INSTALLED -> Modifier.background(scheme.secondaryVariant, CircleShape)
    }
    val textColor: Color = when (kind) {
        ReleaseBadgeKind.LATEST -> if (dark) ReleaseLatestDark.text else ReleaseLatestLight.text
        ReleaseBadgeKind.PRERELEASE -> if (dark) ReleasePrereleaseDark.text else ReleasePrereleaseLight.text
        ReleaseBadgeKind.INSTALLED -> scheme.onBackgroundVariant
    }
    Box(
        modifier = pillModifier.padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = textStyle,
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ReleaseNotesToggleHeader(
    preview: String,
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
    val (pressSrc, pressColor) = rememberRowPressTint()
    val expandedTitle = stringResource(R.string.release_notes)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(pressColor)
            .clickable(
                interactionSource = pressSrc,
                indication = null,
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.collapse_details else R.string.expand_details),
                onClick = onClick,
            )
            .heightIn(min = 40.dp)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                val dur = if (motion) Motion.MICRO else 0
                fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
            },
            modifier = Modifier.weight(1f),
            label = "notesHeaderText",
        ) { isOpen ->
            Text(
                text = if (isOpen) expandedTitle else preview,
                style = if (isOpen) {
                    MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MiuixTheme.textStyles.footnote1
                },
                color = scheme.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
    val (pressSrc, pressColor) = rememberRowPressTint()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(pressColor)
            .clickable(
                interactionSource = pressSrc,
                indication = null,
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.collapse_details else R.string.expand_details),
                onClick = onClick,
            )
            .heightIn(min = 44.dp)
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
            style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onBackground,
        )
        if (count > 0) {
            Text(
                text = count.toString(),
                style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                color = scheme.onBackgroundVariant,
                modifier = Modifier
                    .background(scheme.secondaryVariant, CircleShape)
                    .padding(horizontal = 7.dp, vertical = 1.dp),
            )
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
    val (pressSrc, pressColor) = rememberRowPressTint()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(pressColor, RoundedCornerShape(9.dp))
            .clickable(
                interactionSource = pressSrc,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .heightIn(min = 38.dp)
            .padding(horizontal = TextInset, vertical = 6.dp),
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
            style = MiuixTheme.textStyles.footnote2,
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
    val containerSurface = scheme.secondaryVariant
    val containerShape = RoundedCornerShape(11.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(containerShape)
            .background(containerSurface, containerShape),
    ) {
        assets.forEachIndexed { idx, asset ->
            if (idx > 0) SectionDivider(Modifier.padding(horizontal = 10.dp))
            val (pressSrc, pressColor) = rememberRowPressTint(surface = containerSurface)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pressColor)
                    .clickable(
                        interactionSource = pressSrc,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.open_in_browser),
                        onClick = { onOpenAsset(asset) },
                    )
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onBackgroundVariant,
                    )
                }
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_arrow_up_right),
                    contentDescription = null,
                    tint = scheme.onBackgroundVariant,
                    modifier = Modifier.size(13.dp),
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
    selectable: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val selection = if (selectable) {
        val (pressSrc, pressColor) = rememberRowPressTint()
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(pressColor, RoundedCornerShape(10.dp))
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = pressSrc,
                indication = null,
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
            val radioTint by animateColorAsState(
                targetValue = if (selected) scheme.primaryVariant
                else scheme.onBackgroundVariant.copy(alpha = 0.45f),
                animationSpec = tween(Motion.MICRO),
                label = "radioTint",
            )
            Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_radio_off),
                    contentDescription = null,
                    tint = radioTint,
                    modifier = Modifier.size(20.dp),
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(tween(Motion.MICRO)) + scaleIn(initialScale = 0.6f, animationSpec = tween(Motion.MICRO)),
                    exit = fadeOut(tween(Motion.MICRO)) + scaleOut(targetScale = 0.6f, animationSpec = tween(Motion.MICRO)),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryVariant),
                    )
                }
            }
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
                style = MiuixTheme.textStyles.footnote2,
                color = scheme.onBackgroundVariant,
            )
        }
        if (recommended) {
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(scheme.primaryContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = stringResource(R.string.asset_recommended),
                    color = scheme.onPrimaryContainer,
                    style = MiuixTheme.textStyles.footnote2,
                )
            }
        }
    }
}
