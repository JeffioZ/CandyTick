package io.candy.tick.ui.detail

import io.candy.tick.ui.common.statusTextTransition

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.common.copyTextWithFeedback
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.rememberMotionEnabled
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.MonoCodeBlockStyle
import io.candy.tick.ui.theme.MonoTokenStyle
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val CommitGroupCorner = CandyRadius.Card

/** 提交历史分页（按本地日期全宽聚合卡片；每条提交保持独立 item key 守住已读与翻译契约） */
internal fun LazyListScope.commitList(
    state: DetailViewModel.UiState,
    entries: List<CommitListEntry>,
    contentModifier: Modifier,
    htmlBase: String,
    expandedCommits: Set<String>,
    onToggleCommitBody: (String) -> Unit,
    showPagingIndicator: Boolean,
    animateRefreshChanges: Boolean,
    onLoadMore: () -> Unit,
    translatedTexts: Map<String, String> = emptyMap(),
) {
    items(
        count = entries.size,
        key = { index ->
            when (val entry = entries[index]) {
                is CommitListEntry.DateHeader -> "commit-date:${entry.date ?: "unknown"}:${entry.occurrence}"
                is CommitListEntry.CommitItem -> "commits:${entry.commit.sha}"
            }
        },
        contentType = { index ->
            when (entries[index]) {
                is CommitListEntry.DateHeader -> "commit-header"
                is CommitListEntry.CommitItem -> "commit"
            }
        },
    ) { index ->
        when (val entry = entries[index]) {
            is CommitListEntry.DateHeader -> CommitDateHeaderRow(
                date = entry.date,
                isFirstGroup = entry.isFirstGroup,
                modifier = contentModifier,
            )
            is CommitListEntry.CommitItem -> CommitSegmentedRow(
                commit = entry.commit,
                position = entry.position,
                htmlBase = htmlBase,
                bodyExpanded = entry.commit.sha in expandedCommits,
                onToggleBody = { onToggleCommitBody(entry.commit.sha) },
                translatedTexts = translatedTexts,
                modifier = refreshItemMotion(animateRefreshChanges).then(contentModifier),
            )
        }
    }
    item(key = "commits-footer") {
        Box(modifier = Modifier.padding(top = HistoryItemSpacing)) {
            HistoryFooter(
                state = state,
                tab = DetailViewModel.DetailTab.COMMITS,
                displayedCount = state.commits.size,
                showPagingIndicator = showPagingIndicator,
                modifier = contentModifier,
                onLoadMore = onLoadMore,
            )
        }
    }
}

@Composable
private fun CommitDateHeaderRow(
    date: LocalDate?,
    isFirstGroup: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val label = commitDateHeaderText(date)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { heading() }
            .padding(
                start = 4.dp,
                end = 4.dp,
                top = if (isFirstGroup) 2.dp else 14.dp,
                bottom = 7.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_git_commit),
            contentDescription = null,
            tint = scheme.onSurfaceContainerVariant,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.subtitle,
            color = scheme.onBackgroundVariant,
        )
    }
}

@Composable
private fun commitDateHeaderText(date: LocalDate?): String {
    if (date == null) return stringResource(R.string.commit_date_unknown)
    val locale = LocalLocale.current.platformLocale
    val today = remember { LocalDate.now(ZoneId.systemDefault()) }
    val sameYear = date.year == today.year
    val formatted = remember(date, locale, sameYear) {
        val skeleton = if (sameYear) "MMMd" else "yMMMd"
        val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
        date.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
    return when (date) {
        today -> stringResource(R.string.commit_date_today, formatted)
        today.minusDays(1) -> stringResource(R.string.commit_date_yesterday, formatted)
        else -> formatted
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommitSegmentedRow(
    commit: CommitRecord,
    position: CommitRowPosition,
    htmlBase: String,
    bodyExpanded: Boolean,
    onToggleBody: () -> Unit,
    translatedTexts: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val links = rememberExternalUriHandler()
    val context = LocalContext.current
    val shaLabel = stringResource(R.string.copy_label_commit_sha)
    val title = remember(commit.message) { commitTitlePreview(commit.message) }
    val body = remember(commit.message) { commitBodyPreview(commit.message) }
    val shortSha = remember(commit.sha) { commit.sha.take(7) }
    val relTime = commit.date?.let { relTimeString(it) }
    val authorMeta = remember(commit.author, relTime) {
        val author = commit.author?.trim()?.takeIf { it.isNotEmpty() }
        when {
            author != null && relTime != null -> "$author · $relTime"
            author != null -> author
            relTime != null -> relTime
            else -> ""
        }
    }

    val topRadius = when (position) {
        CommitRowPosition.SINGLE, CommitRowPosition.FIRST -> CommitGroupCorner
        CommitRowPosition.MIDDLE, CommitRowPosition.LAST -> 0.dp
    }
    val bottomRadius = when (position) {
        CommitRowPosition.SINGLE, CommitRowPosition.LAST -> CommitGroupCorner
        CommitRowPosition.FIRST, CommitRowPosition.MIDDLE -> 0.dp
    }
    val showTopDivider = position == CommitRowPosition.MIDDLE || position == CommitRowPosition.LAST
    val indication = LocalIndication.current
    val motion = rememberMotionEnabled()

    // 遵循 DESIGN.md §6.5：与 CandyCard 统一零描边 L1 实底 + Squircle 平滑圆角 + 全局 MiuixIndication
    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleSurface(
                color = scheme.surfaceContainer,
                topStart = topRadius,
                topEnd = topRadius,
                bottomEnd = bottomRadius,
                bottomStart = bottomRadius,
            ),
    ) {
        if (showTopDivider) {
            SectionDivider(Modifier.padding(horizontal = 16.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = null,
                    indication = indication,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.open_in_browser),
                    onLongClickLabel = stringResource(R.string.action_copy_item, shaLabel),
                    // combinedClickable 已内置长按 LongPress 触觉，此处不再二次触发避免双震
                    onLongClick = { copyTextWithFeedback(context, shaLabel, commit.sha) },
                    onClick = { links.openUri("$htmlBase/commit/${commit.sha}") },
                )
                .padding(start = 16.dp, top = 11.dp, end = 16.dp, bottom = 5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // 第一行：提交首行标题（支持一键翻译过渡）
            val shownTitle = translatedTexts[title.trim()] ?: title
            AnimatedContent(
                targetState = shownTitle,
                transitionSpec = {
                    statusTextTransition(
                        motion = motion,
                        sizeTransform = SizeTransform(clip = false) { _, _ ->
                            if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                        },
                    )
                },
                label = "commitTitleTranslate",
            ) { text ->
                Text(
                    text = text,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurfaceContainer,
                )
            }

            // 第二行：左「作者 · 时间」| 右「[···] [📋 7位SHA]」
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = authorMeta,
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (body != null) {
                        val ellipsisBg = if (bodyExpanded) scheme.primaryContainer else scheme.surfaceContainerHigh
                        val ellipsisFg = if (bodyExpanded) scheme.onPrimaryContainer else scheme.onBackgroundVariant
                        val ellipsisBorder = if (bodyExpanded) {
                            Modifier
                        } else {
                            Modifier.squircleBorder(width = CandyStroke.Hairline, color = scheme.outline, cornerRadius = CandyRadius.Badge)
                        }
                        val ellipsisPress = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clickable(
                                    interactionSource = ellipsisPress,
                                    indication = null,
                                    role = Role.Button,
                                    onClickLabel = stringResource(
                                        if (bodyExpanded) R.string.commit_collapse_details else R.string.commit_expand_details,
                                    ),
                                    onClick = onToggleBody,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .squircleSurface(color = ellipsisBg, cornerRadius = CandyRadius.Badge)
                                    .then(ellipsisBorder)
                                    .indication(ellipsisPress, LocalIndication.current)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "···",
                                    style = MonoTokenStyle.copy(fontWeight = FontWeight.Bold),
                                    color = ellipsisFg,
                                )
                            }
                        }
                    }
                    val shaPress = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clickable(
                                interactionSource = shaPress,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.action_copy_item, shaLabel),
                                onClick = { copyTextWithFeedback(context, shaLabel, commit.sha) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Badge)
                                .squircleBorder(width = CandyStroke.Hairline, color = scheme.outline, cornerRadius = CandyRadius.Badge)
                                .indication(shaPress, LocalIndication.current)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_clipboard),
                                contentDescription = null,
                                tint = scheme.onBackgroundVariant,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = shortSha,
                                style = MonoTokenStyle,
                                color = scheme.primaryVariant,
                            )
                        }
                    }
                }
            }

            // 展开后的多行提交正文（出现在第二行下方，点击 [···] 时按钮不会跳位）
            if (body != null) {
                val dividerColor = scheme.dividerLine
                io.candy.tick.ui.common.CandyExpandableVisibility(
                    visible = bodyExpanded,
                    motionEnabled = motion,
                    expandFrom = Alignment.Top,
                    shrinkTowards = Alignment.Top,
                    label = "commitBody",
                ) {
                    val translatedBody = translatedTexts[body]
                    val shownBody = translatedBody ?: body
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .drawBehind {
                                val stroke = 2.dp.toPx()
                                drawLine(
                                    color = dividerColor,
                                    start = Offset(stroke / 2f, 2.dp.toPx()),
                                    end = Offset(stroke / 2f, size.height - 2.dp.toPx()),
                                    strokeWidth = stroke,
                                )
                            }
                            .padding(start = 10.dp, top = 2.dp, bottom = 2.dp),
                    ) {
                        Text(
                            text = shownBody,
                            style = if (translatedBody != null) MiuixTheme.textStyles.body2 else MonoCodeBlockStyle,
                            color = scheme.onBackgroundVariant,
                        )
                    }
                }
            }
        }
    }
}
