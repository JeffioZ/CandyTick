package io.candy.tick.ui.list

import io.candy.tick.data.isInaccessible
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.candy.tick.R
import io.candy.tick.ui.common.InaccessibleBadge
import io.candy.tick.ui.common.RepoIdentityHeader
import io.candy.tick.ui.common.StatusBadge
import io.candy.tick.ui.common.VersionStatusLine
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.MonoTokenStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.layout.width
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import io.candy.tick.ui.common.Motion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** 首页仓库卡片：图标 + 名称 + 徽章 + 相对时间；展开显示提交与版本行 */
@Composable
internal fun RepoCard(
    item: ListViewModel.RepoListItem,
    extras: ListViewModel.CardExtras?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    readViewport: CardReadViewport?,
    onReleaseSeen: (String, Set<String>) -> Unit,
    onCommitSeen: (String, Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    manualRefreshing: Boolean = false,
    listRefreshing: Boolean = false,
    isChanged: Boolean = false,
    updatable: Boolean = false,
    onRetryExtras: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    interactionModifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val pinned = item.repo.pinnedAt != null
    val pinnedDescription = if (pinned) stringResource(R.string.pinned_a11y) else null
    val snapshot = item.snapshot
    val linked = item.repo.linkedPackage != null
    val trackedTag = snapshot?.trackedReleaseTag(linked)
    val trackedComparable = snapshot?.trackedComparableVersion(linked)
    // A successful sync can confirm that the last tracked release has been removed.
    val releaseTag = if (snapshot?.trackedReleaseBaselineKnown(linked) == true) {
        trackedTag
    } else {
        trackedTag ?: extras?.latestRelease?.tagName
    }
    val releaseDisplayVersion = if (snapshot?.trackedReleaseBaselineKnown(linked) == true) {
        trackedComparable
    } else {
        trackedComparable ?: extras?.latestRelease?.comparableVersion
    }
    val unreadRelease = !snapshot?.activity?.unreadReleaseTags.isNullOrEmpty()
    val unreadCommit = !snapshot?.activity?.unreadCommitShas.isNullOrEmpty()
    io.candy.tick.ui.common.PressableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        onClickLabel = stringResource(R.string.card_open_repo_a11y),
        onLongClick = onLongClick,
        onLongClickLabel = if (onLongClick != null) stringResource(R.string.store_more_actions) else null,
        interactionModifier = interactionModifier.semantics {
            if (pinnedDescription != null) stateDescription = pinnedDescription
        },
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                val nonDefaultBranch = item.repo.branch?.takeIf { it != snapshot?.defaultBranch }
                RepoIdentityHeader(
                    owner = item.repo.owner,
                    repo = item.repo.repo,
                    title = item.repo.noteName ?: item.repo.repo,
                    titleMaxLines = Int.MAX_VALUE,
                    pinned = pinned,
                    branch = nonDefaultBranch,
                    isNonDefaultBranch = nonDefaultBranch != null,
                    // 只有「确实不可访问」（404/Token 无权）才翻徽章；网络/限流等瞬时失败
                    // 不翻——快照状态仍真实（上次成功同步的活跃度），此前一律翻造成与详情页矛盾
                    badge = {
                        if (item.error?.isInaccessible == true) InaccessibleBadge() else StatusBadge(item.status)
                    },
                ) {
                    io.candy.tick.ui.common.RepoIconBlock(repo = item.repo, installedVersion = item.installedVersion)
                }

                val expandPress = remember { MutableInteractionSource() }
                // 从错误态点「重试」时由展开区就地承接加载态（避免无论有无缓存都跳去顶行双转圈）
                var retryingFromError by remember(expanded) { mutableStateOf(false) }
                // Keep cached content visible while the card shows an explicit repository refresh.
                // 全列表下拉刷新期间由顶部下拉头统一表达，展开卡不再重复叠出「正在刷新…」点阵。
                val refreshingLabel = io.candy.tick.ui.common.rememberMinDwellBusy(
                    expanded && !listRefreshing && extras?.commits != null && !retryingFromError &&
                        (manualRefreshing || extras.load == ListViewModel.CardLoad.USER_REFRESH),
                )
                val showHeaderUnread = isChanged && !expanded
                val motionEnabled = io.candy.tick.ui.common.rememberMotionEnabled()
                // 有「可更新」胶囊时，未读新版圆点由右侧胶囊接管（[ ● 可更新 ]），避免左侧重复拼接「· 有新版本」
                val pillAbsorbsRelease = updatable && showHeaderUnread && unreadRelease
                val leftUnreadRelease = showHeaderUnread && unreadRelease && !pillAbsorbsRelease
                val leftUnreadCommit = showHeaderUnread && unreadCommit
                val hasTimeLabel = item.activityAt != null
                // 仅向 TalkBack 补充视觉上未直接以文字显出的未读维度（如圆点/胶囊吸收态），避免与子 Text 重复朗读
                val unreadReleaseInText = (hasTimeLabel && !item.releaseIsLatest && leftUnreadRelease) ||
                    (!hasTimeLabel && leftUnreadRelease)
                val unreadCommitInText = (hasTimeLabel && item.releaseIsLatest && leftUnreadCommit) ||
                    (!hasTimeLabel && leftUnreadCommit)
                val hiddenUnreadRelease = showHeaderUnread && unreadRelease && !unreadReleaseInText
                val hiddenUnreadCommit = showHeaderUnread && unreadCommit && !unreadCommitInText
                val unreadA11y = when {
                    hiddenUnreadRelease && hiddenUnreadCommit -> stringResource(R.string.card_unread_both)
                    hiddenUnreadRelease -> stringResource(R.string.card_unread_release)
                    hiddenUnreadCommit -> stringResource(R.string.card_unread_commit)
                    else -> null
                }
                val expandIndication = androidx.compose.foundation.LocalIndication.current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(
                            onClickLabel = stringResource(if (expanded) R.string.collapse_details else R.string.expand_details),
                            role = androidx.compose.ui.semantics.Role.Button,
                            interactionSource = expandPress,
                            indication = null,
                        ) { onToggle() }
                        .semantics { if (unreadA11y != null) stateDescription = unreadA11y }
                        // 收起和展开共用同一对留白，留白也响应展开操作。
                        .padding(vertical = 4.dp)
                        .squircleClip(CandyRadius.Inner)
                        .indication(expandPress, expandIndication)
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        androidx.compose.animation.AnimatedContent(
                            targetState = expanded && !retryingFromError && extras?.commits != null && refreshingLabel,
                            transitionSpec = {
                                if (motionEnabled) {
                                    (
                                        androidx.compose.animation.fadeIn(
                                            androidx.compose.animation.core.tween(Motion.MICRO, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate),
                                        ) + androidx.compose.animation.slideInVertically(
                                            androidx.compose.animation.core.tween(Motion.PHASE, delayMillis = Motion.PRESS / 2, easing = Motion.Decelerate),
                                        ) { it / 4 }
                                    ).togetherWith(
                                        androidx.compose.animation.fadeOut(
                                            androidx.compose.animation.core.tween(Motion.PRESS),
                                        ) + androidx.compose.animation.slideOutVertically(
                                            androidx.compose.animation.core.tween(Motion.PRESS, easing = Motion.Decelerate),
                                        ) { -it / 4 },
                                    ).using(
                                        androidx.compose.animation.SizeTransform(clip = true) { _, _ ->
                                            androidx.compose.animation.core.tween(Motion.PHASE, easing = Motion.Decelerate)
                                        },
                                    )
                                } else {
                                    androidx.compose.animation.EnterTransition.None togetherWith
                                        androidx.compose.animation.ExitTransition.None
                                }
                            },
                            label = "cardActivity",
                        ) { refreshing ->
                            if (refreshing) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    io.candy.tick.ui.common.LoadingDots(size = 12.dp, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.card_refreshing),
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = scheme.onBackgroundVariant,
                                    )
                                }
                            } else {
                                val timeLabel = item.activityAt?.let { instant ->
                                    val label = when {
                                        item.releaseIsLatest -> R.string.card_last_release
                                        item.snapshot?.lastCommitDate != null -> R.string.card_last_commit
                                        else -> R.string.card_last_push
                                    }
                                    stringResource(label, relTimeString(instant))
                                }
                                val otherUnread = when {
                                    item.releaseIsLatest && leftUnreadCommit -> R.string.card_unread_commit
                                    !item.releaseIsLatest && leftUnreadRelease -> R.string.card_unread_release
                                    else -> null
                                }
                                // 左侧 12dp 单槽位：严格归属紧邻的主事件——主事件本身有未读且未被右侧胶囊接管时显示与详情页统一的 6dp 实心未读圆点（新版本主色 / 新提交中性灰），
                                // 其余情况（含右侧 [ ● 可更新 ] 接管新版未读，或仅附加另一类未读时）保持中性语义微图标，
                                // 避免「灰点修饰蓝字」或与右侧胶囊形成双圆点竞争。
                                val leadingGlyph = when {
                                    timeLabel != null && item.releaseIsLatest -> if (leftUnreadRelease) {
                                        CardLeadingGlyph.DOT_RELEASE
                                    } else {
                                        CardLeadingGlyph.ICON_RELEASE_MUTED
                                    }
                                    timeLabel != null -> when {
                                        leftUnreadCommit -> CardLeadingGlyph.DOT_COMMIT
                                        item.snapshot?.lastCommitDate != null -> CardLeadingGlyph.ICON_COMMIT_MUTED
                                        else -> CardLeadingGlyph.NONE
                                    }
                                    leftUnreadRelease -> CardLeadingGlyph.DOT_RELEASE
                                    leftUnreadCommit -> CardLeadingGlyph.DOT_COMMIT
                                    else -> CardLeadingGlyph.NONE
                                }
                                val microDuration = if (motionEnabled) Motion.MICRO else 0
                                // 右侧 [ ● 可更新 ] 接管新版未读后，左侧时间回落中性色，整行保持唯一钴蓝视觉焦点。
                                val mainEmphasizedRelease = (timeLabel == null && leftUnreadRelease) ||
                                    (timeLabel != null && item.releaseIsLatest && leftUnreadRelease)
                                val mainEmphasizedCommit = (timeLabel == null && !leftUnreadRelease && leftUnreadCommit) ||
                                    (timeLabel != null && !item.releaseIsLatest && leftUnreadCommit)
                                val targetMainTint = when {
                                    mainEmphasizedRelease -> scheme.primaryVariant
                                    mainEmphasizedCommit -> scheme.onSurfaceSecondary
                                    else -> scheme.onBackgroundVariant
                                }
                                val mainTint by androidx.compose.animation.animateColorAsState(
                                    targetValue = targetMainTint,
                                    animationSpec = androidx.compose.animation.core.tween(microDuration),
                                    label = "activityTint",
                                )
                                val otherUnreadText = otherUnread?.let { stringResource(it) }
                                val fallbackBoth = if (timeLabel == null && leftUnreadRelease && leftUnreadCommit) {
                                    stringResource(R.string.card_unread_both)
                                } else null
                                val fallbackSingle = if (timeLabel == null && fallbackBoth == null) {
                                    when {
                                        leftUnreadRelease -> stringResource(R.string.card_unread_release)
                                        leftUnreadCommit -> stringResource(R.string.card_unread_commit)
                                        item.snapshot == null -> stringResource(R.string.card_unsynced)
                                        else -> null
                                    }
                                } else null
                                val statusTextStyle = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum")
                                val firstLineHeightDp = with(LocalDensity.current) { statusTextStyle.lineHeight.toDp() }
                                val leadingTopPad = ((firstLineHeightDp - 12.dp) / 2f).coerceAtLeast(0.dp)
                                val showSlot = leadingGlyph != CardLeadingGlyph.NONE
                                var lastGlyph by remember { mutableStateOf(leadingGlyph) }
                                if (showSlot) lastGlyph = leadingGlyph
                                val slotWidth by androidx.compose.animation.core.animateDpAsState(
                                    targetValue = if (showSlot) 12.dp else 0.dp,
                                    animationSpec = androidx.compose.animation.core.tween(microDuration),
                                    label = "cardLeadingSlotWidth",
                                )
                                val slotAlpha by androidx.compose.animation.core.animateFloatAsState(
                                    targetValue = if (showSlot) 1f else 0f,
                                    animationSpec = androidx.compose.animation.core.tween(microDuration),
                                    label = "cardLeadingSlotAlpha",
                                )
                                Row(verticalAlignment = Alignment.Top) {
                                    if (slotWidth > 0.dp) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = leadingTopPad)
                                                .width(slotWidth)
                                                .height(12.dp)
                                                .alpha(slotAlpha),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Crossfade(
                                                targetState = lastGlyph,
                                                animationSpec = androidx.compose.animation.core.tween(microDuration),
                                                label = "cardLeadingGlyph",
                                            ) { glyph ->
                                                Box(
                                                    modifier = Modifier.requiredSize(12.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    when (glyph) {
                                                        CardLeadingGlyph.DOT_RELEASE -> Box(
                                                            modifier = Modifier
                                                                .size(6.dp)
                                                                .background(scheme.primaryVariant, CircleShape),
                                                        )
                                                        CardLeadingGlyph.DOT_COMMIT -> Box(
                                                            modifier = Modifier
                                                                .size(6.dp)
                                                                .background(scheme.onBackgroundVariant, CircleShape),
                                                        )
                                                        CardLeadingGlyph.ICON_RELEASE_MUTED -> Icon(
                                                            imageVector = ImageVector.vectorResource(R.drawable.ic_tag),
                                                            contentDescription = null,
                                                            tint = scheme.onSurfaceContainerVariant,
                                                            modifier = Modifier.size(12.dp),
                                                        )
                                                        CardLeadingGlyph.ICON_COMMIT_MUTED -> Icon(
                                                            imageVector = ImageVector.vectorResource(R.drawable.ic_git_commit),
                                                            contentDescription = null,
                                                            tint = scheme.onSurfaceContainerVariant,
                                                            modifier = Modifier.size(12.dp),
                                                        )
                                                        CardLeadingGlyph.NONE -> Unit
                                                    }
                                                }
                                            }
                                        }
                                        Spacer(Modifier.width(slotWidth * 0.5f))
                                    }
                                    // 同行用「 · 」连接，折行时自动隐藏中点并严格左对齐；避免逐字插 \u2060 导致 OEM 可变字体字重/字距异常，
                                    // 整行统一沿用 footnote2（Medium）恒定字重，靠色阶拉开主次，切换时无横向位移。
                                    when {
                                        timeLabel != null && otherUnread != null && otherUnreadText != null -> {
                                            val isRel = otherUnread == R.string.card_unread_release
                                            InlineSeparatedPair(
                                                first = {
                                                    Text(
                                                        text = timeLabel,
                                                        style = statusTextStyle,
                                                        color = mainTint,
                                                    )
                                                },
                                                separator = {
                                                    Text(
                                                        text = " · ",
                                                        style = statusTextStyle,
                                                        color = scheme.onSurfaceContainerVariant,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.clearAndSetSemantics {},
                                                    )
                                                },
                                                second = {
                                                    Text(
                                                        text = otherUnreadText,
                                                        style = statusTextStyle,
                                                        color = if (isRel) scheme.primaryVariant else scheme.onSurfaceSecondary,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                    )
                                                },
                                            )
                                        }
                                        timeLabel != null -> Text(
                                            text = timeLabel,
                                            style = statusTextStyle,
                                            color = mainTint,
                                        )
                                        fallbackBoth != null -> {
                                            val parts = fallbackBoth.split(" · ", limit = 2)
                                            if (parts.size == 2) {
                                                InlineSeparatedPair(
                                                    first = {
                                                        Text(
                                                            text = parts[0],
                                                            style = statusTextStyle,
                                                            color = scheme.primaryVariant,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                        )
                                                    },
                                                    separator = {
                                                        Text(
                                                            text = " · ",
                                                            style = statusTextStyle,
                                                            color = scheme.onSurfaceContainerVariant,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.clearAndSetSemantics {},
                                                        )
                                                    },
                                                    second = {
                                                        Text(
                                                            text = parts[1],
                                                            style = statusTextStyle,
                                                            color = scheme.onSurfaceSecondary,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                        )
                                                    },
                                                )
                                            } else {
                                                Text(
                                                    text = fallbackBoth,
                                                    style = statusTextStyle,
                                                    color = scheme.primaryVariant,
                                                )
                                            }
                                        }
                                        fallbackSingle != null -> Text(
                                            text = fallbackSingle,
                                            style = statusTextStyle,
                                            color = mainTint,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // 「可更新」直显标识（无描边纯软胶囊，与 StatusBadge / BranchChip 保持一致，避免与描边按钮混淆）：
                    // 展开与收起态始终常驻，保持头部稳定不跳动；有未读新版且折叠态时，胶囊内自带实心主色圆点 [ ● 可更新 ]。
                    androidx.compose.animation.AnimatedVisibility(
                        visible = updatable,
                        enter = if (motionEnabled) androidx.compose.animation.fadeIn(
                            animationSpec = androidx.compose.animation.core.tween(Motion.MICRO),
                        ) else androidx.compose.animation.EnterTransition.None,
                        exit = if (motionEnabled) androidx.compose.animation.fadeOut(
                            animationSpec = androidx.compose.animation.core.tween(Motion.MICRO),
                        ) else androidx.compose.animation.ExitTransition.None,
                    ) {
                        val pillDotDuration = if (motionEnabled) Motion.MICRO else 0
                        val pillDotSize by androidx.compose.animation.core.animateDpAsState(
                            targetValue = if (pillAbsorbsRelease) 5.5.dp else 0.dp,
                            animationSpec = androidx.compose.animation.core.tween(pillDotDuration),
                            label = "updatablePillDot",
                        )
                        val pillDotAlpha by androidx.compose.animation.core.animateFloatAsState(
                            targetValue = if (pillAbsorbsRelease) 1f else 0f,
                            animationSpec = androidx.compose.animation.core.tween(pillDotDuration),
                            label = "updatablePillDotAlpha",
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(scheme.primaryContainer, CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(pillDotSize)
                                        .alpha(pillDotAlpha)
                                        .background(scheme.primaryVariant, CircleShape),
                                )
                                Spacer(Modifier.width(pillDotSize * (5f / 5.5f)))
                                Text(
                                    text = stringResource(R.string.card_updatable),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = scheme.onPrimaryContainer,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                    // 与详情页 Release 卡片统一的 180° 平滑旋转展开箭头（遵循系统减弱动效）
                    val chevronRotation by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (expanded) 180f else 0f,
                        animationSpec = androidx.compose.animation.core.tween(
                            durationMillis = if (motionEnabled) Motion.PANEL else 0,
                            easing = Motion.Decelerate,
                        ),
                        label = "expandChevronRotation",
                    )
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                        contentDescription = null,
                        tint = scheme.onBackgroundVariant,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }

                // 展开收起钉 220 表层档：高度与透明度同拍（遵循系统减弱动效）
                androidx.compose.animation.AnimatedVisibility(
                    visible = expanded,
                    // 贴顶收展（expandFrom/shrinkTowards = Top）：内容锚定与卡身衔接的一侧，
                    // 底边与卡片高度同步生长/收缩——默认贴底时面板与卡底各自运动，
                    // 收起时"卡中卡"与卡身分离感（两个色块没一起收）
                    enter = if (motionEnabled) androidx.compose.animation.expandVertically(
                        animationSpec = androidx.compose.animation.core.tween(Motion.PANEL, easing = Motion.Decelerate),
                        expandFrom = Alignment.Top,
                    ) + androidx.compose.animation.fadeIn(
                        animationSpec = androidx.compose.animation.core.tween(Motion.MICRO),
                    ) else androidx.compose.animation.EnterTransition.None,
                    exit = if (motionEnabled) androidx.compose.animation.shrinkVertically(
                        animationSpec = androidx.compose.animation.core.tween(Motion.PHASE, easing = Motion.Decelerate),
                        shrinkTowards = Alignment.Top,
                    ) + androidx.compose.animation.fadeOut(
                        animationSpec = androidx.compose.animation.core.tween(Motion.PRESS),
                    ) else androidx.compose.animation.ExitTransition.None,
                ) {
                    // 图层隔离：展开动画逐帧只改裁剪/尺寸，面板内容缓存在独立层
                    // （与 ReleaseList 展开区同款缓解）
                    Column(
                        modifier = Modifier.graphicsLayer(),
                    ) {
                        // 卡中卡信息面板：展开内容有容器底，与折叠态主信息分层
                        ExpandedDetails(
                            item = item,
                            extras = extras,
                            releaseTag = releaseTag,
                            releaseDisplayVersion = releaseDisplayVersion,
                            onRetry = onRetryExtras?.let { retry ->
                                {
                                    retryingFromError = true
                                    retry()
                                }
                            },
                            readViewport = readViewport.takeIf { expanded },
                            onReleaseSeen = onReleaseSeen,
                            onCommitSeen = onCommitSeen,
                            retryingFromError = retryingFromError,
                            onRetrySettled = { retryingFromError = false },
                        )
                        // 展开面板底部与卡片顶部各留 8dp。
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
    }
}

@Composable
private fun ExpandedDetails(
    item: ListViewModel.RepoListItem,
    extras: ListViewModel.CardExtras?,
    releaseTag: String?,
    releaseDisplayVersion: String?,
    onRetry: (() -> Unit)?,
    readViewport: CardReadViewport?,
    onReleaseSeen: (String, Set<String>) -> Unit,
    onCommitSeen: (String, Set<String>) -> Unit,
    retryingFromError: Boolean,
    onRetrySettled: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val activity = item.snapshot?.activity
    val rawInitialLoad = extras == null || extras.load == ListViewModel.CardLoad.INITIAL
    val showingInitialLoading = io.candy.tick.ui.common.rememberMinDwellBusy(rawInitialLoad)
    val rawRetryLoad = retryingFromError &&
        (extras?.load == ListViewModel.CardLoad.INITIAL || extras?.load == ListViewModel.CardLoad.USER_REFRESH)
    var sawRetryActive by remember(retryingFromError) { mutableStateOf(false) }
    if (rawRetryLoad) sawRetryActive = true
    val showingRetryLoading = io.candy.tick.ui.common.rememberMinDwellBusy(rawRetryLoad)
    androidx.compose.runtime.LaunchedEffect(retryingFromError, sawRetryActive, extras?.load, extras?.failed, showingRetryLoading) {
        if (!retryingFromError) return@LaunchedEffect
        if (!sawRetryActive) {
            // 等待 StateFlow 下发 INITIAL/USER_REFRESH；若请求被忽略未触发则 150ms 兜底复位
            kotlinx.coroutines.delay(150L)
            onRetrySettled()
            return@LaunchedEffect
        }
        val idle = extras != null && extras.load == ListViewModel.CardLoad.IDLE
        if (idle && (!extras.failed || !showingRetryLoading)) {
            onRetrySettled()
        }
    }
    val showRetryRow = retryingFromError && (!sawRetryActive || rawRetryLoad || showingRetryLoading)
    val showErrorRow = !showRetryRow && extras != null && extras.failed && !(extras.commits == null && showingInitialLoading)
    val showInitialLoading = !showRetryRow && !showErrorRow && (extras == null || (extras.commits == null && showingInitialLoading))
    // 错误行与重试行自带 32dp 触控/居中高度，收紧面板纵衬到 4dp（视觉上下约 12dp），
    // 避免与常规 16dp 文本行的 10dp 纵衬叠加出过大空白
    val verticalPad = if (showErrorRow || showRetryRow) 4.dp else 10.dp
    val motionEnabled = io.candy.tick.ui.common.rememberMotionEnabled()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 首次展开时加载占位换成提交行、出错条出现 / 消失：面板高度走 220ms 渐变，
            // 下面的卡片跟着平滑移动，而不是瞬间跳一段。内容按完整高度排版，
            // 超出渐变高度的部分由外层 AnimatedVisibility 裁掉
            .then(
                if (motionEnabled) {
                    Modifier.animateContentSize(
                        androidx.compose.animation.core.tween(Motion.PANEL, easing = Motion.Decelerate),
                    )
                } else Modifier,
            )
            // 全宽（与按压色块同宽同圆角）：「按哪里、展开哪里」的视觉逻辑一致；
            // 内衬 8dp 与上方展开行同值：面板里的文字和「最近提交…」落在同一条文字线上
            .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Inner)
            .padding(horizontal = 8.dp, vertical = verticalPad),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when {
            showRetryRow -> Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                io.candy.tick.ui.common.LoadingDots(contentDescription = null)
                Text(
                    text = stringResource(R.string.card_refreshing),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onBackgroundVariant,
                )
            }
            showErrorRow -> io.candy.tick.ui.common.InlineErrorRow(
                message = extras.error?.let { io.candy.tick.ui.common.sourceErrorText(it) }
                    ?: stringResource(R.string.card_details_failed),
                onRetry = onRetry,
                announce = false,
            )
            showInitialLoading -> androidx.compose.foundation.layout.Box(
                contentAlignment = Alignment.CenterStart,
            ) {
                // 与提交行同源 footnote1 隐形占位：任意系统字体缩放下严格等高，加载→内容零跳动
                Text(
                    text = " ",
                    style = MiuixTheme.textStyles.footnote1,
                    maxLines = 1,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                io.candy.tick.ui.common.LoadingDots(contentDescription = null)
            }
            else -> {
                extras?.commits?.take(3)?.forEachIndexed { index, commit ->
                    // 只有与当前快照一致的首行代表积压。预览落后或首行不在屏内时，仍逐行确认。
                    val head = index == 0 && commit.sha == item.snapshot?.lastCommitSha
                    val batch = if (head) activity?.unreadCommitShas.orEmpty() else emptySet()
                    key(item.repo.addedAt, item.repo.branch, item.repo.branch ?: item.snapshot?.defaultBranch, commit.sha, head) {
                        val isUnreadRow = activity != null && commit.sha in activity.unreadCommitShas
                        val observe = activity != null && (isUnreadRow ||
                            batch.isNotEmpty() || (index == 0 && commit.sha !in activity.recentlyViewedCommits))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .whenRowSeen(readViewport, observe, isUnreadRow, batch) { onCommitSeen(commit.sha, it) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = commit.sha.take(7),
                                style = MonoTokenStyle,
                                color = scheme.primaryVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = commit.message.lineSequence().firstOrNull().orEmpty(),
                                style = MiuixTheme.textStyles.footnote1,
                                color = scheme.onBackgroundVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // 版本行：最新 release vs 本机版本（与详情页头部共用组件，口径一致）
                if (releaseTag != null) {
                    val head = releaseTag == item.snapshot?.trackedReleaseTag(item.repo.linkedPackage != null)
                    val batch = if (head) activity?.unreadReleaseTags.orEmpty() else emptySet()
                    key(item.repo.addedAt, releaseTag, head) {
                        val isUnreadRow = activity != null && releaseTag in activity.unreadReleaseTags
                        val observe = activity != null && (batch.isNotEmpty() || isUnreadRow ||
                            releaseTag !in activity.recentlyViewedReleases)
                        val displayedRelease = releaseDisplayVersion ?: releaseTag
                        VersionStatusLine(
                            remoteTag = displayedRelease,
                            installed = item.installedVersion,
                            comparison = item.comparisonFor(releaseTag, displayedRelease),
                            modifier = Modifier
                                .fillMaxWidth()
                                .whenRowSeen(readViewport, observe, isUnreadRow, batch) { onReleaseSeen(releaseTag, it) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.whenRowSeen(
    viewport: CardReadViewport?,
    active: Boolean,
    unreadHighlight: Boolean,
    batch: Set<String>,
    onSeen: (Set<String>) -> Unit,
): Modifier {
    if (viewport == null) return this
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = io.candy.tick.ui.common.rememberMotionEnabled()
    // Fresh tokens distinguish a brief loss of visibility or focus, even between emissions.
    var visibleInterval by remember(viewport) { mutableStateOf<Any?>(null) }
    val latestActive by rememberUpdatedState(active)
    val latestUnread by rememberUpdatedState(unreadHighlight)
    val latestBatch by rememberUpdatedState(batch)
    val notifySeen by rememberUpdatedState(onSeen)
    val highlightAlpha = remember(viewport) { androidx.compose.animation.core.Animatable(0f) }
    var highlightedOnce by remember(viewport) { mutableStateOf(false) }
    // 独立于 collectLatest 生命周期：250ms 标已读使 active 翻 false 时不会中途掐断淡出动画
    LaunchedEffect(highlightedOnce, motionEnabled) {
        if (!highlightedOnce) return@LaunchedEffect
        if (motionEnabled) {
            highlightAlpha.animateTo(1f, androidx.compose.animation.core.tween(Motion.MICRO))
            delay(350L)
            highlightAlpha.animateTo(0f, androidx.compose.animation.core.tween(Motion.PROGRESS, easing = Motion.Decelerate))
        } else {
            highlightAlpha.snapTo(1f)
            delay(600L)
            highlightAlpha.snapTo(0f)
        }
    }
    LaunchedEffect(lifecycle, viewport) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { Triple(latestActive, visibleInterval, viewport.focusInterval) }
                .collectLatest { (isActive, visible, focused) ->
                    if (!isActive || visible == null || focused == null) return@collectLatest
                    coroutineScope {
                        // 新提交/新版本行首次在屏内被看到时，触发一次克制的淡薄荷底色微亮（不改布局尺寸）
                        if (latestUnread && !highlightedOnce) {
                            highlightedOnce = true
                        }
                        // Entries first displayed together share a timer. A removal followed by a
                        // rediscovery starts a new timer even if the old one hasn't fired yet.
                        val timers = mutableMapOf<String, Any>()
                        var firstBatch = true
                        snapshotFlow { latestBatch }.collect { displayed ->
                            timers.keys.retainAll(displayed)
                            val added = displayed - timers.keys
                            val includesRow = firstBatch
                            if (!includesRow && added.isEmpty()) return@collect
                            firstBatch = false
                            val timer = Any()
                            added.forEach { timers[it] = timer }
                            launch {
                                delay(250L)
                                if (!latestActive || visibleInterval !== visible ||
                                    viewport.focusInterval !== focused ||
                                    lifecycle.currentState != Lifecycle.State.RESUMED
                                ) return@launch
                                val ready = added.filterTo(mutableSetOf()) { timers[it] === timer && it in latestBatch }
                                if (includesRow || ready.isNotEmpty()) notifySeen(ready)
                            }
                        }
                    }
                }
        }
    }
    val highlightTint = scheme.primaryVariant
    // 0.8f 容忍 1px 亚像素或动画边缘裁切，且在展开期间持续追踪可见性，避免 active 翻开时对静止节点漏触发
    return this
        .drawBehind {
            val a = highlightAlpha.value
            if (a > 0.001f) {
                val padX = 4.dp.toPx()
                val padY = 2.dp.toPx()
                val r = 6.dp.toPx()
                drawRoundRect(
                    color = highlightTint.copy(alpha = 0.12f * a),
                    topLeft = Offset(-padX, -padY),
                    size = Size(size.width + padX * 2f, size.height + padY * 2f),
                    cornerRadius = CornerRadius(r, r),
                )
            }
        }
        .onVisibilityChanged(0L, 0.8f, viewport.bounds) { visible ->
            visibleInterval = if (visible) visibleInterval ?: Any() else null
        }
}

private enum class CardLeadingGlyph {
    NONE,
    DOT_RELEASE,
    DOT_COMMIT,
    ICON_RELEASE_MUTED,
    ICON_COMMIT_MUTED,
}

/**
 * 同行展示 `first + separator + second`；当宽度不足需要折行时自动隐藏 `separator`，
 * 让 `second` 与 `first` 严格左对齐，避免次行出现孤立前导中点。
 */
@Composable
private fun InlineSeparatedPair(
    first: @Composable () -> Unit,
    separator: @Composable () -> Unit,
    second: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        content = {
            first()
            separator()
            second()
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val firstPlaceable = measurables[0].measure(loose)
        val sepPlaceable = measurables[1].measure(loose)
        val secondPlaceable = measurables[2].measure(loose)
        val singleLineWidth = firstPlaceable.width + sepPlaceable.width + secondPlaceable.width
        // first 自身已折成多行时不再尝试同行拼接，避免次项垂直居中挂在多行右侧
        val fitsOneLine = singleLineWidth <= constraints.maxWidth &&
            firstPlaceable.height <= sepPlaceable.height + 2
        if (fitsOneLine) {
            val width = singleLineWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
            val height = maxOf(firstPlaceable.height, sepPlaceable.height, secondPlaceable.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                firstPlaceable.placeRelative(0, (height - firstPlaceable.height) / 2)
                sepPlaceable.placeRelative(firstPlaceable.width, (height - sepPlaceable.height) / 2)
                secondPlaceable.placeRelative(firstPlaceable.width + sepPlaceable.width, (height - secondPlaceable.height) / 2)
            }
        } else {
            val width = maxOf(firstPlaceable.width, secondPlaceable.width)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
            val height = (firstPlaceable.height + secondPlaceable.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                firstPlaceable.placeRelative(0, 0)
                secondPlaceable.placeRelative(0, firstPlaceable.height)
            }
        }
    }
}
