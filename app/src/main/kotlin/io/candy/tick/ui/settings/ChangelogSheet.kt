package io.candy.tick.ui.settings

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.SelfUpdater
import io.candy.tick.data.SourceError
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.LinkText
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.ReleaseNotesBody
import io.candy.tick.ui.common.SheetScrollToTopTitle
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sourceErrorText
import io.candy.tick.ui.theme.MonoTokenStyle
import io.candy.tick.util.ReleaseNotes
import io.candy.tick.util.VersionCompare
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 当前版本更新日志浮层：在线拉取对应 tag 的 GitHub Release 正文，固定内容区高度避免加载后高度突变与收起卡顿。 */
@Composable
internal fun ChangelogSheet(
    show: Boolean,
    localVersion: String?,
    state: SettingsViewModel.ChangelogState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val uriHandler = rememberExternalUriHandler()
    val motionEnabled = rememberMotionEnabled()
    val slug = "${SelfUpdater.APP_OWNER}/${SelfUpdater.APP_REPO}"
    val repoUrl = "https://github.com/$slug"

    CandySheet(
        show = show,
        onDismissRequest = onDismiss,
        onDismissFinished = { scope.launch { scroll.scrollTo(0) } },
        startAction = {
            SheetScrollToTopTitle(
                text = stringResource(R.string.settings_changelog),
                canScroll = scroll.canScrollBackward,
                scrollToTop = scroll::scrollToTop,
            )
        },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 14.dp),
        ) {
            // 与 AppPickerSheet 同款：首帧即锁定内容槽高度，加载完成只做淡入淡出，
            // 避免 GlassBottomSheet 打开期间高度突变引发首次收起卡顿；预留高度按系统字号缩放防横屏/大字号溢出
            val reservedChrome = 130.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val bodyHeight = minOf(280.dp, (maxHeight - reservedChrome).coerceAtLeast(96.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                val loaded = state as? SettingsViewModel.ChangelogState.Loaded
                val displayTag = loaded?.tag
                    ?: (state as? SettingsViewModel.ChangelogState.Empty)?.tag
                    ?: localVersion
                        ?.substringBefore('+')
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { "v${VersionCompare.displayVersion(it)}" }

                if (displayTag != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(sheetCardColor())
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = displayTag,
                            style = MonoTokenStyle.copy(fontWeight = FontWeight.Bold),
                            color = MiuixTheme.colorScheme.primaryVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        loaded?.publishedAt?.let { publishedAt ->
                            Text(
                                text = relTimeString(publishedAt),
                                style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                color = MiuixTheme.colorScheme.onBackgroundVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(bodyHeight)
                        .clip(RoundedCornerShape(14.dp))
                        .background(sheetCardColor()),
                ) {
                    AnimatedContent(
                        targetState = state,
                        contentKey = {
                            when (it) {
                                SettingsViewModel.ChangelogState.Idle,
                                SettingsViewModel.ChangelogState.Loading,
                                -> "loading"
                                else -> it::class
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val enterDur = if (motionEnabled) Motion.PHASE else 0
                            val exitDur = if (motionEnabled) Motion.MICRO else 0
                            (fadeIn(tween(enterDur)) togetherWith fadeOut(tween(exitDur))).using(null)
                        },
                        label = "changelogPhase",
                    ) { phase ->
                        when (phase) {
                            SettingsViewModel.ChangelogState.Idle,
                            SettingsViewModel.ChangelogState.Loading,
                            -> Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingDots(
                                    dotSize = 5.dp,
                                    contentDescription = stringResource(R.string.loading),
                                )
                            }

                            is SettingsViewModel.ChangelogState.Loaded -> Box(
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                ReleaseNotesBody(
                                    markdown = phase.notes,
                                    repoSlug = slug,
                                    repoUrl = repoUrl,
                                    tag = phase.tag,
                                    maxHeight = bodyHeight,
                                    spaceAfter = 0.dp,
                                    showSource = false,
                                    showPreviewLink = false,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    scrollState = scroll,
                                )
                            }

                            is SettingsViewModel.ChangelogState.Empty -> Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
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

                            is SettingsViewModel.ChangelogState.Failed -> Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                StatusPage(
                                    compact = true,
                                    isError = true,
                                    title = stringResource(R.string.changelog_load_failed),
                                    subtitle = sourceErrorText(phase.error),
                                    actionLabel = if (phase.error is SourceError.RateLimited) null else stringResource(R.string.retry),
                                    onAction = if (phase.error is SourceError.RateLimited) null else onRetry,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                val truncatedPreview = loaded != null && ReleaseNotes.isPreview(loaded.notes)
                LinkText(
                    text = stringResource(
                        if (truncatedPreview) R.string.release_view_on_github else R.string.self_update_view_releases,
                    ),
                    onClick = {
                        val url = if (truncatedPreview) {
                            "$repoUrl/releases/tag/${Uri.encode(loaded.tag)}"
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
