package io.candy.tick.ui.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import io.candy.tick.ui.common.AppLinkRow
import io.candy.tick.ui.common.downloadActionTransition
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
import io.candy.tick.util.VersionCompare
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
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
    val scheme = MiuixTheme.colorScheme
    // 底部浮层容器：与选项浮层同款动效
    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = message,
                style = MiuixTheme.textStyles.body2,
                color = scheme.onBackgroundVariant,
            )
            // 与导入弹层同构：主上副下、全宽竖排（dialog 式右对齐小按钮不属于 sheet 体系）
            if (destructive) {
                io.candy.tick.ui.common.DangerButton(text = confirmText, onClick = onConfirm, modifier = Modifier.fillMaxWidth())
            } else {
                io.candy.tick.ui.common.PrimaryButton(text = confirmText, onClick = onConfirm, modifier = Modifier.fillMaxWidth())
            }
            io.candy.tick.ui.common.SecondaryButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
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
    val duration = if (rememberMotionEnabled()) Motion.PHASE else 0
    AnimatedContent(
        targetState = value,
        contentKey = { it?.let(sectionKey) },
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            // The local-version row handles its own change while the release tag stays the same.
            if (initialState?.let(sectionKey) == targetState?.let(sectionKey)) {
                (EnterTransition.None togetherWith ExitTransition.None).using(null)
            } else {
                (fadeIn(tween(duration)) togetherWith fadeOut(tween(duration / 2)))
                    .using(SizeTransform { _, _ -> tween(duration, easing = Motion.Decelerate) })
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
    Card(modifier = Modifier.fillMaxWidth()) {
        // 双层间距体系：跨组 8dp（Spacer）、组内 6dp——头卡多组累加，组距收紧一档防松散
        Column(modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)) {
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

            // ── 信息组（描述；无描述时跨组 8dp 不叠加）——统计行与推送时间已分别
            // 迁往名称旁（star）与首页折叠卡，此处只承载描述 ──
            HeaderInfoSection(snapshot?.description?.takeIf { it.isNotBlank() }, { it }) { description ->
                val shownDescription = translatedDescription ?: description
                val motion = rememberMotionEnabled()
                AnimatedContent(
                    targetState = shownDescription,
                    transitionSpec = {
                        val spec = tween<Float>(if (motion) Motion.PHASE else 0)
                        (fadeIn(spec) togetherWith fadeOut(spec)).using(SizeTransform(clip = false))
                    },
                    label = "repoDescTranslate",
                ) { text ->
                    Text(
                        text = text,
                        style = MiuixTheme.textStyles.body2,
                        color = scheme.onBackgroundVariant,
                        maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            // 统计行已删（Fork/Issue 是档案页惯性搬运，健康度由活跃徽章承担；
            // star 挪名称旁，push 时间由首页折叠卡表达）

            // ── 版本分区（有 tag 时显示分隔线 + 版本行 + 操作按钮）──
            val isLinked = isTracked && headerApp.link?.let { !it.suggested } == true
            val apkTag = snapshot?.currentReleaseTag
            val tag = snapshot?.trackedReleaseTag(isLinked)
            val displayedVersion = headerApp.version.takeIf { isLinked }
            val version = remember(tag, displayedVersion, isLinked, apkTag) {
                tag?.let { remote ->
                    val order = if (isLinked && apkTag != null && remote == apkTag) {
                        displayedVersion?.let { VersionCompare.compare(remote, it) }
                    } else null
                    HeaderVersion(remote, displayedVersion, order)
                }
            }
            HeaderInfoSection(version, HeaderVersion::tag) { shown ->
                SectionDivider()
                Spacer(Modifier.height(6.dp))
                LinkedVersionSummary(shown.tag, shown.local, shown.comparison)
            }
            val hasUpdate = isTracked && isLinked && apkTag != null && version?.comparison?.let { it > 0 } == true
            val downloadedMatches = isTracked && apkTag != null && repo.downloadedApk?.version == apkTag
            val updatePhase = when {
                // 进度必须绑定正在浏览的 tag：下载中改选资产/换版本后，旧传输不得显示到新版本行下
                apkTag != null && state.download is RepoDownloadState.Active &&
                    state.download.fromHeader && state.download.releaseKey == apkTag -> "progress"
                // 失败相：此前头部无 failed 分支——失败回落"下载"按钮复原 + 错误条只在
                // 版本 tab 的卡里（停留提交 tab 时不可见）→ 感知"点了没反应"
                hasUpdate && state.download is RepoDownloadState.Failed &&
                    state.download.fromHeader && state.download.releaseKey == apkTag -> "failed"
                hasUpdate && downloadedMatches -> "install"
                hasUpdate -> "download"
                else -> null // idle 不渲染（零占位）
            }
            val actionDuration = if (rememberMotionEnabled()) Motion.PHASE else 0
            AnimatedContent(
                targetState = updatePhase to state.download,
                modifier = Modifier.fillMaxWidth(),
                contentKey = { it.first },
                transitionSpec = { downloadActionTransition(duration = actionDuration, clip = true) },
                label = "updatePhase",
            ) { (phase, transfer) ->
                if (phase == null) return@AnimatedContent
                val actionCurrent = phase == updatePhase && displayedVersion == localVersion
                Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    when (phase) {
                        "failed" -> InlineErrorRow(
                            message = downloadFailureText(transfer as? RepoDownloadState.Failed),
                            onRetry = onDownloadUpdate,
                            retryEnabled = actionCurrent,
                        )
                        "progress" -> DownloadProgress(
                            progress = (transfer as RepoDownloadState.Active).progress,
                            onCancel = onCancelDownload,
                            cancelEnabled = actionCurrent,
                        )
                        "install" -> PrimaryButton(
                            text = stringResource(R.string.install_apk),
                            leadingIcon = R.drawable.ic_package,
                            onClick = onInstallUpdate,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = actionCurrent,
                        )
                        "download" -> PrimaryButton(
                            text = stringResource(R.string.download_update_action),
                            leadingIcon = R.drawable.ic_download,
                            onClick = onDownloadUpdate,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = actionCurrent && state.download !is RepoDownloadState.Active,
                        )
                    }
                }
            }

            // ── 卡底分区：已订阅态为本地应用关联行，预览态为「添加订阅」主按钮（原地升级平滑过渡）──
            Spacer(Modifier.height(8.dp))
            SectionDivider()
            val footerDuration = if (rememberMotionEnabled()) Motion.PHASE else 0
            AnimatedContent(
                targetState = isTracked,
                transitionSpec = {
                    (fadeIn(tween(footerDuration)) togetherWith fadeOut(tween(footerDuration / 2)))
                        .using(SizeTransform(clip = false) { _, _ -> tween(footerDuration, easing = Motion.Decelerate) })
                },
                label = "headerFooterMode",
            ) { trackedMode ->
                if (trackedMode) {
                    LinkedAppRow(headerApp.link, headerApp.linkIcon, onChangeLinked, onLinkSuggestion, onUnlink)
                } else {
                    PrimaryButton(
                        text = stringResource(R.string.add_confirm),
                        leadingIcon = R.drawable.ic_add,
                        onClick = onAddSubscription,
                        busyText = if (state.addingSubscription) stringResource(R.string.add_saving) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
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
    onChangeLinked: () -> Unit,
    onLinkSuggestion: () -> Unit,
    onUnlink: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val duration = if (rememberMotionEnabled()) Motion.PHASE else 0
    val suggested = link?.suggested == true
    val linked = link != null && !suggested
    val rowText = when {
        link == null -> stringResource(R.string.detail_link_app)
        suggested -> stringResource(R.string.detail_auto_link_hint, link.label)
        else -> stringResource(R.string.detail_linked_app, link.label)
    }
    AppLinkRow(
        appIcon = icon?.bitmap,
        iconPending = link != null && icon == null,
        onClick = when {
            linked -> null
            suggested -> onLinkSuggestion
            else -> onChangeLinked
        },
        modifier = Modifier.padding(vertical = 8.dp),
        suggested = suggested,
        onChangeApp = if (link == null) null else onChangeLinked,
        onUnlink = if (linked) onUnlink else null,
    ) {
        AnimatedContent(
            targetState = rowText to suggested,
            contentAlignment = Alignment.CenterStart,
            transitionSpec = {
                (fadeIn(tween(duration)) togetherWith fadeOut(tween(duration / 2)))
                    .using(SizeTransform(clip = false) { _, _ -> tween(duration, easing = Motion.Decelerate) })
            },
            label = "linkedAppLabel",
        ) { (text, isSuggested) ->
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1,
                color = if (isSuggested) scheme.onPrimaryContainer else scheme.onBackgroundVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
