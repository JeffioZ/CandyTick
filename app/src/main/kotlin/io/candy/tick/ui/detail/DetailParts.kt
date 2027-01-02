package io.candy.tick.ui.detail

import io.candy.tick.ui.common.statusTextTransition

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.RepoDownloadState
import io.candy.tick.data.model.statusAt
import io.candy.tick.ui.common.AppIconResult
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.revealActionTransition
import io.candy.tick.ui.common.DownloadProgress
import io.candy.tick.ui.common.InlineErrorRow
import io.candy.tick.ui.common.LinkedRepoAvatar
import io.candy.tick.ui.common.LinkedVersionSummary
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.RepoIdentityHeader
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.common.StatusBadge
import io.candy.tick.ui.common.rememberAppIconResult
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.repoAvatarIcon
import io.candy.tick.ui.common.sourceErrorText
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.util.VersionCompare
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.clip
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ── 详情页子组件（自 DetailScreen 拆出：头部卡 / 移除确认）──

/** 网络与 API 错误按分类出文案；下载本地环节的失败按资源出文案；其余不透出异常原文。 */
@Composable
internal fun downloadFailureText(failure: RepoDownloadState.Failed?): String {
    val reason = failure?.error?.let { sourceErrorText(it) } ?: when (failure?.local) {
        RepoDownloadState.LocalFailure.INCOMPLETE ->
            io.candy.tick.ui.common.Feedback.withErrorCode(stringResource(R.string.download_incomplete), "E-DL")
        RepoDownloadState.LocalFailure.SAVE_FAILED ->
            io.candy.tick.ui.common.Feedback.withErrorCode(stringResource(R.string.download_save_failed), "E-IO")
        RepoDownloadState.LocalFailure.TARGET_MISMATCH -> stringResource(R.string.repo_download_target_mismatch)
        else -> null
    }
    return if (reason.isNullOrBlank()) {
        io.candy.tick.ui.common.Feedback.withErrorCode(stringResource(R.string.settings_download_failed), "E-DL")
    } else stringResource(R.string.download_failed_reason, reason)
}

@Composable
internal fun DetailConfirmationSheet(
    show: Boolean,
    title: String,
    message: String,
    confirmText: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    io.candy.tick.ui.common.CandyConfirmDialog(
        show = show,
        title = title,
        summary = message,
        onDismissRequest = onDismiss,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            io.candy.tick.ui.common.CandyConfirmButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            io.candy.tick.ui.common.CandyConfirmButton(
                text = confirmText,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                role = if (destructive) {
                    top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Destructive
                } else {
                    top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary
                },
            )
        }
    }
}

private data class LinkRow(val packageName: String, val label: String, val suggested: Boolean)
private data class HeaderApp(
    val icon: AppIconResult?,
    val version: String?,
    val title: String,
    val link: LinkRow?,
    val linkIcon: AppIconResult?,
)
private data class HeaderVersion(val tag: String, val local: String?, val comparison: Int?)

/** Only the changed section takes up or releases space, including its gap above. */
@Composable
private fun <T : Any> HeaderInfoSection(
    value: T?,
    sectionKey: (T) -> String,
    content: @Composable (T) -> Unit,
) {
    val motion = rememberMotionEnabled()
    AnimatedContent(
        targetState = value,
        contentKey = { it?.let(sectionKey) },
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            // The local-version row handles its own change while the release tag stays the same.
            if (initialState?.let(sectionKey) == targetState?.let(sectionKey)) {
                (EnterTransition.None togetherWith ExitTransition.None).using(null)
            } else {
                statusTextTransition(
                    motion = motion,
                    sizeTransform = SizeTransform { _, _ ->
                        if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                    },
                )
            }
        },
        label = "headerInfoSection",
    ) { section ->
        if (section != null) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) { content(section) }
        }
    }
}

@Composable
internal fun HeaderCard(
    state: DetailViewModel.UiState,
    localVersion: String?,
    onSelectBranch: () -> Unit,
    onChangeLinked: () -> Unit,
    onInspectLinked: ((String) -> Unit)? = null,
    onUnlink: () -> Unit,
    onLinkSuggestion: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onCancelDownload: () -> Unit = {},
    onAddSubscription: () -> Unit = {},
    translatedDescription: String? = null,
) {
    val owner = state.displayOwner ?: return
    val repoName = state.displayRepo ?: return
    val repo = state.repo
    val isTracked = repo != null
    val snapshot = state.snapshot
    val defaultBranch = snapshot?.defaultBranch
    val explicitBranch = state.displayExplicitBranch
    val currentBranch = explicitBranch ?: defaultBranch
    val isNonDefaultBranch = explicitBranch != null && explicitBranch != defaultBranch
    val scheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    val linked = remember(context, repo?.linkedPackage, repo?.autoNote, repo?.noteName, state.installEpoch) {
        repo?.linkedPackage?.let {
            val label = repo.noteName.takeIf { repo.autoNote } ?: io.candy.tick.util.labelOf(context, it) ?: it
            LinkRow(it, label, false)
        }
    }
    val link = if (isTracked) linked ?: state.linkSuggestion?.let { LinkRow(it.first, it.second, true) } else null
    val iconResult = rememberAppIconResult(link?.packageName, refreshKey = state.installEpoch)
    val avatar = repoAvatarIcon(linked?.packageName, iconResult.takeIf { linked != null })
    val targetTitle = repo?.noteName?.takeIf { it.isNotBlank() } ?: repoName
    val headerKey = state.displayRepoId ?: "$owner/$repoName"
    // Keep the previous avatar, title, local version, and link row together while another app's icon is being read.
    val headerApp by key(headerKey) {
        produceState(
            HeaderApp(avatar, localVersion, targetTitle, link, iconResult),
            linked?.packageName,
            localVersion,
            targetTitle,
            link,
            avatar,
            iconResult,
        ) {
            if (avatar != null && (link == null || iconResult != null)) {
                value = HeaderApp(avatar, localVersion, targetTitle, link, iconResult)
            }
        }
    }
    CandyCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = CandySpacing.CardPadding, top = 12.dp, end = CandySpacing.CardPadding, bottom = 12.dp)) {
            RepoIdentityHeader(
                owner = owner,
                repo = repoName,
                title = headerApp.title,
                stars = snapshot?.stars,
                branch = currentBranch,
                isNonDefaultBranch = isNonDefaultBranch,
                onBranchClick = onSelectBranch,
                animateTitle = true,
                copyableTitle = true,
                // 源明确不可访问时与首页同口径翻「不可访问」徽章（成功刷新经 refresh() 复位）；
                // 瞬时失败不翻——快照活跃度仍真实
                badge = {
                    if (state.sourceGone) {
                        io.candy.tick.ui.common.InaccessibleBadge()
                    } else {
                        StatusBadge(snapshot?.statusAt() ?: io.candy.tick.data.model.RepoStatus.UNKNOWN)
                    }
                },
            ) {
                LinkedRepoAvatar(
                    owner = owner,
                    repo = repoName,
                    icon = headerApp.icon,
                    label = headerApp.title,
                )
            }

            // 非 GitHub 多源扩展展示槽位（GitHub 默认源已在上方 RepoIdentityHeader 展示，不再重复）
            val isNonDefaultProvider = !state.displayProvider.equals("github", ignoreCase = true)
            if (isNonDefaultProvider) {
                val providerLabel = remember(state.displayProvider) { formatProviderLabel(state.displayProvider) }
                Row(
                    modifier = Modifier.padding(top = CandySpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CandySpacing.Xs),
                ) {
                    Text(
                        text = providerLabel,
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onBackgroundVariant,
                        modifier = Modifier
                            .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Badge)
                            .squircleBorder(width = CandyStroke.Hairline, color = scheme.outline, cornerRadius = CandyRadius.Badge)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }

            // ── 信息组（描述收敛为最多 2 行，提升首屏正文露出）──
            HeaderInfoSection(snapshot?.description?.takeIf { it.isNotBlank() }, { it }) { description ->
                val shownDescription = translatedDescription ?: description
                val motion = rememberMotionEnabled()
                AnimatedContent(
                    targetState = shownDescription,
                    transitionSpec = {
                        statusTextTransition(
                            motion = motion,
                            sizeTransform = SizeTransform(clip = false) { _, _ ->
                                if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                            },
                        )
                    },
                    label = "repoDescTranslate",
                ) { text ->
                    Text(
                        text = text,
                        style = MiuixTheme.textStyles.body2,
                        color = scheme.onBackgroundVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // ── 融合行动区（L2 实底胶囊承载版本状态 + 更新主动作 + 本地应用关联，消除双分割线堆叠）──
            val isLinked = isTracked && headerApp.link?.let { !it.suggested } == true
            val apkTag = snapshot?.currentReleaseTag
            val apkComparable = snapshot?.currentComparableVersion
            val tag = snapshot?.trackedReleaseTag(isLinked)
            val displayVersion = snapshot?.trackedComparableVersion(isLinked)
            val displayedVersion = headerApp.version.takeIf { isLinked }
            val version = remember(tag, displayVersion, displayedVersion, isLinked, apkTag, apkComparable, snapshot?.commitVersionOrder) {
                tag?.let { remoteTag ->
                    val comparable = displayVersion ?: remoteTag
                    val order = if (isLinked && apkTag != null && remoteTag == apkTag) {
                        val target = apkComparable ?: remoteTag
                        displayedVersion?.let {
                            snapshot.compareWithInstalled(target, it)
                        }
                    } else null
                    HeaderVersion(comparable, displayedVersion, order)
                }
            }
            val hasUpdate = isTracked && isLinked && apkTag != null && version?.comparison?.let { it > 0 } == true
            val apkRelease = remember(state.releases, apkTag) {
                apkTag?.let { t -> state.releases.firstOrNull { it.tagName == t } }
            }
            val pickedAsset = remember(apkRelease, repo?.preferredAssetPattern) {
                apkRelease?.let {
                    io.candy.tick.util.ApkPicker.pickWithPreference(
                        it.apkAssets,
                        android.os.Build.SUPPORTED_ABIS.toList(),
                        repo?.preferredAssetPattern,
                    ).asset
                }
            }
            val downloadedMatches = isTracked && apkTag != null &&
                repo.downloadedApk?.let { saved ->
                    saved.version == apkTag && (pickedAsset == null || saved.matchesAsset(pickedAsset))
                } == true
            val updatePhase = when {
                apkTag != null && state.download is RepoDownloadState.Active &&
                    state.download.fromHeader && state.download.releaseKey == apkTag -> "progress"
                hasUpdate && state.download is RepoDownloadState.Failed &&
                    state.download.fromHeader && state.download.releaseKey == apkTag -> "failed"
                hasUpdate && downloadedMatches -> "install"
                hasUpdate -> "download"
                else -> null
            }
            val updateSlotPhase = when (updatePhase) {
                "install", "download" -> "button"
                else -> updatePhase
            }
            val motionEnabled = rememberMotionEnabled()
            val footerDuration = if (motionEnabled) Motion.PHASE else 0
            val actionDuration = footerDuration
            SectionDivider(Modifier.padding(top = 10.dp, bottom = 8.dp))
            AnimatedContent(
                targetState = isTracked,
                transitionSpec = {
                    (fadeIn(tween(footerDuration)) togetherWith fadeOut(tween(footerDuration / 2)))
                        .using(SizeTransform(clip = false) { _, _ -> tween(footerDuration, easing = Motion.Decelerate) })
                },
                label = "headerFooterMode",
            ) { trackedMode ->
                if (trackedMode) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AnimatedContent(
                            targetState = version,
                            modifier = Modifier.fillMaxWidth(),
                            contentKey = { it != null },
                            transitionSpec = {
                                if ((initialState != null) == (targetState != null)) {
                                    (EnterTransition.None togetherWith ExitTransition.None).using(null)
                                } else {
                                    statusTextTransition(
                                        motion = motionEnabled,
                                        sizeTransform = SizeTransform(clip = true) { _, _ ->
                                            if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                                        },
                                    )
                                }
                            },
                            label = "headerVersionRow",
                        ) { shownVersion ->
                            if (shownVersion != null) {
                                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                                    LinkedVersionSummary(shownVersion.tag, shownVersion.local, shownVersion.comparison)
                                }
                            }
                        }
                        AnimatedContent(
                            targetState = Triple(updateSlotPhase, updatePhase, state.download),
                            modifier = Modifier.fillMaxWidth(),
                            contentKey = { it.first },
                            transitionSpec = {
                                if (initialState.first == null || targetState.first == null) {
                                    revealActionTransition(
                                        motion = motionEnabled,
                                        entering = targetState.first != null,
                                        clip = true,
                                    )
                                } else {
                                    downloadActionTransition(duration = actionDuration, clip = true)
                                }
                            },
                            label = "updatePhase",
                        ) { (slotPhase, exactPhase, transfer) ->
                            if (slotPhase == null) return@AnimatedContent
                            val actionCurrent = exactPhase == updatePhase && displayedVersion == localVersion
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                            ) {
                                when (slotPhase) {
                                    "failed" -> InlineErrorRow(
                                        message = downloadFailureText(transfer as? RepoDownloadState.Failed),
                                        onRetry = { if (actionCurrent) onDownloadUpdate() },
                                    )
                                    "progress" -> {
                                        val active = transfer as RepoDownloadState.Active
                                        DownloadProgress(
                                            progress = active.progress,
                                            bytesRead = active.bytesRead,
                                            totalBytes = active.totalBytes,
                                            verifying = active.verifying,
                                            channelHost = active.accelHost,
                                            showChannel = active.showChannel,
                                            channelPending = active.channelPending,
                                            onCancel = { if (actionCurrent) onCancelDownload() },
                                        )
                                    }
                                    "button" -> {
                                        val isInstall = exactPhase == "install"
                                        PrimaryButton(
                                            text = stringResource(if (isInstall) R.string.install_apk else R.string.download_update_action),
                                            leadingIcon = if (isInstall) R.drawable.ic_package else R.drawable.ic_download,
                                            onClick = {
                                                if (!actionCurrent) return@PrimaryButton
                                                if (isInstall) onInstallUpdate() else onDownloadUpdate()
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            enabled = isInstall || state.download !is RepoDownloadState.Active,
                                            cornerRadius = CandyRadius.Inner,
                                        )
                                        val trackedRepo = state.repo
                                        val linkedPkg = trackedRepo?.linkedPackage
                                        val downloadedRec = trackedRepo?.downloadedApk
                                        if (isInstall && trackedRepo != null && !linkedPkg.isNullOrBlank() && downloadedRec != null) {
                                            val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as io.candy.tick.CandyTickApp
                                            val retainedApk by androidx.compose.runtime.produceState<java.io.File?>(
                                                initialValue = null,
                                                key1 = trackedRepo.id,
                                                key2 = downloadedRec,
                                            ) {
                                                value = app.container.repoDownloadHost.retainedApkFile(trackedRepo.id, downloadedRec)
                                            }
                                            retainedApk?.let { apk ->
                                                io.candy.tick.ui.common.PreInstallDiffCard(
                                                    packageName = linkedPkg,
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
                        LinkedAppRow(
                            link = headerApp.link,
                            icon = headerApp.linkIcon,
                            canInspect = headerApp.version != null && onInspectLinked != null,
                            onInspect = onInspectLinked,
                            onChangeLinked = onChangeLinked,
                            onLinkSuggestion = onLinkSuggestion,
                            onUnlink = onUnlink,
                        )
                    }
                } else {
                    PrimaryButton(
                        text = stringResource(R.string.add_confirm),
                        leadingIcon = R.drawable.ic_add,
                        onClick = onAddSubscription,
                        busyText = if (state.addingSubscription) stringResource(R.string.add_saving) else null,
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = CandyRadius.Inner,
                    )
                }
            }
        }
    }
}

@Composable
private fun LinkedAppRow(
    link: LinkRow?,
    icon: AppIconResult?,
    canInspect: Boolean,
    onInspect: ((String) -> Unit)?,
    onChangeLinked: () -> Unit,
    onLinkSuggestion: () -> Unit,
    onUnlink: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val linkedMotion = rememberMotionEnabled()
    val suggested = link?.suggested == true
    val linked = link != null && !suggested
    val inspectAction = if (linked && canInspect && onInspect != null) {
        { onInspect(link.packageName) }
    } else null
    val rowText = when {
        link == null -> stringResource(R.string.detail_link_app)
        suggested -> stringResource(R.string.detail_auto_link_hint, link.label)
        else -> stringResource(R.string.detail_linked_app, link.label)
    }
    AppLinkRow(
        appIcon = icon?.bitmap,
        iconPending = link != null && icon == null,
        onClick = when {
            linked -> inspectAction
            suggested -> onLinkSuggestion
            else -> onChangeLinked
        },
        splitLeadingClick = inspectAction != null,
        suggested = suggested,
        onChangeApp = if (link == null) null else onChangeLinked,
        onUnlink = if (linked) onUnlink else null,
    ) {
        AnimatedContent(
            targetState = Triple(rowText, suggested, link == null),
            contentAlignment = Alignment.CenterStart,
            transitionSpec = {
                statusTextTransition(
                    motion = linkedMotion,
                    sizeTransform = SizeTransform(clip = false) { _, _ ->
                        if (linkedMotion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap()
                    },
                )
            },
            label = "linkedAppLabel",
        ) { (text, isSuggested, isUnlinked) ->
            if (isUnlinked) {
                Column(
                    modifier = Modifier.padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = text,
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.detail_link_app_subtitle),
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = text,
                    modifier = Modifier.padding(vertical = 8.dp),
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (isSuggested) scheme.onPrimaryContainer else scheme.onBackgroundVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatProviderLabel(provider: String): String = when (provider.lowercase()) {
    "github" -> "GitHub"
    "gitlab" -> "GitLab"
    "codeberg" -> "Codeberg"
    "gitea" -> "Gitea"
    "forgejo" -> "Forgejo"
    else -> provider.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}
