package io.candy.tick.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.PressIconButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.common.Motion

@Composable
internal fun ReadmeDownloadSheet(
    download: io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload?,
    allowInAppDownload: Boolean,
    onDownloadInApp: (io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload) -> Unit,
    onOpenInBrowser: (io.candy.tick.util.ReadmeLinkAction.DirectPackageDownload) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    var lastDownload by remember { mutableStateOf(download) }
    if (download != null) lastDownload = download
    val active = lastDownload
    io.candy.tick.ui.common.CandySheet(
        show = download != null,
        title = stringResource(R.string.readme_download_sheet_title),
        onDismissRequest = onDismiss,
    ) {
        if (active != null) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val fileCardShape = RoundedCornerShape(CandyRadius.Control)
                val badgeShape = RoundedCornerShape(CandyRadius.Inner)
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(fileCardShape)
                        .background(io.candy.tick.ui.common.sheetCardColor(), fileCardShape)
                        .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetCardBorderColor(), fileCardShape)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(badgeShape)
                            .background(scheme.surfaceContainerHigh, badgeShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_package),
                            contentDescription = null,
                            tint = scheme.onSurfaceContainerVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    top.yukonga.miuix.kmp.basic.Text(
                        text = active.fileName,
                        style = io.candy.tick.ui.theme.MonoTokenStyle,
                        color = scheme.onSurfaceContainer,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                val actionsEnabled = download != null
                if (allowInAppDownload) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        io.candy.tick.ui.common.PrimaryButton(
                            text = stringResource(R.string.readme_download_via_app),
                            leadingIcon = R.drawable.ic_download,
                            onClick = { onDownloadInApp(active) },
                            enabled = actionsEnabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        io.candy.tick.ui.common.SecondaryButton(
                            text = stringResource(R.string.readme_download_via_browser),
                            leadingIcon = R.drawable.ic_external_link,
                            onClick = { onOpenInBrowser(active) },
                            enabled = actionsEnabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    io.candy.tick.ui.common.PrimaryButton(
                        text = stringResource(R.string.readme_download_via_browser),
                        leadingIcon = R.drawable.ic_external_link,
                        onClick = { onOpenInBrowser(active) },
                        enabled = actionsEnabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun TranslateTopBarButton(
    translateEnabled: Boolean,
    anyTranslating: Boolean,
    motion: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val translateTint by androidx.compose.animation.animateColorAsState(
        targetValue = if (translateEnabled) scheme.primaryVariant else scheme.onBackground,
        animationSpec = if (motion) tween(Motion.PHASE) else snap(),
        label = "translateTint",
    )
    val translateBg by androidx.compose.animation.animateColorAsState(
        targetValue = if (translateEnabled) scheme.primaryContainer else scheme.surfaceContainer,
        animationSpec = if (motion) tween(Motion.PHASE) else snap(),
        label = "translateBg",
    )
    val pulseAlpha = remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(anyTranslating, motion) {
        if (anyTranslating) {
            if (!motion) {
                pulseAlpha.snapTo(0.55f)
            } else {
                val spec = tween<Float>(
                    durationMillis = 1000,
                    easing = androidx.compose.animation.core.EaseInOutSine,
                )
                while (true) {
                    pulseAlpha.animateTo(0.28f, spec)
                    pulseAlpha.animateTo(1f, spec)
                }
            }
        } else if (motion) {
            pulseAlpha.animateTo(1f, tween(Motion.MICRO, easing = Motion.Decelerate))
        } else {
            pulseAlpha.snapTo(1f)
        }
    }
    PressIconButton(
        onClick = onClick,
        contentDescription = stringResource(
            if (translateEnabled) R.string.detail_show_original else R.string.detail_translate,
        ),
        containerColor = translateBg,
        outlined = true,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_translate),
            contentDescription = null,
            tint = translateTint,
            modifier = Modifier.graphicsLayer { alpha = pulseAlpha.value },
        )
    }
}

@Composable
internal fun DetailMoreActionsSheet(
    show: Boolean,
    repoPath: String?,
    webUrl: String?,
    showRemove: Boolean,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scheme = MiuixTheme.colorScheme
    val links = rememberExternalUriHandler()
    val copyLabel = stringResource(R.string.copy_repo_link)

    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.detail_more_actions),
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        val semantic = LocalCandySemanticColors.current
        val cardShape = RoundedCornerShape(CandyRadius.Control)
        val groupBg = io.candy.tick.ui.common.sheetCardColor()
        val cardBorderColor = io.candy.tick.ui.common.sheetCardBorderColor()
        val dividerColor = io.candy.tick.ui.common.sheetDividerColor()
        val actionBadgeBg = scheme.primaryContainer
        val dangerBadgeBg = semantic.errorContainer
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = if (repoPath != null) 0.dp else 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (repoPath != null) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = repoPath,
                    style = io.candy.tick.ui.theme.MonoTokenStyle,
                    color = scheme.onBackgroundVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
                )
            }
            if (webUrl != null) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(groupBg, cardShape)
                        .border(CandyStroke.Hairline, cardBorderColor, cardShape),
                ) {
                    DetailSheetActionRow(
                        icon = R.drawable.ic_external_link,
                        title = stringResource(R.string.open_in_browser),
                        titleColor = scheme.onSurface,
                        iconTint = scheme.onPrimaryContainer,
                        badgeBg = actionBadgeBg,
                        onClick = {
                            onDismiss()
                            links.openUri(webUrl)
                        },
                    )
                    DetailSheetDivider(dividerColor)
                    DetailSheetActionRow(
                        icon = R.drawable.ic_link,
                        title = copyLabel,
                        titleColor = scheme.onSurface,
                        iconTint = scheme.onPrimaryContainer,
                        badgeBg = actionBadgeBg,
                        onClick = {
                            onDismiss()
                            runCatching {
                                val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                                clipboard.setPrimaryClip(ClipData.newPlainText(copyLabel, webUrl))
                            }.onSuccess {
                                Feedback.show(resources.getString(R.string.toast_copied))
                            }.onFailure {
                                Feedback.show(resources.getString(R.string.copy_repo_link_failed), isError = true, errorCode = "E-CLIP")
                            }
                        },
                    )
                }
            }
            if (showRemove) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(groupBg, cardShape)
                        .border(CandyStroke.Hairline, cardBorderColor, cardShape),
                ) {
                    DetailSheetActionRow(
                        icon = R.drawable.ic_delete,
                        title = stringResource(R.string.detail_remove_repo),
                        titleColor = semantic.error,
                        iconTint = semantic.error,
                        badgeBg = dangerBadgeBg,
                        onClick = onRemove,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailSheetDivider(color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 60.dp, end = 16.dp)
            .height(CandyStroke.Hairline)
            .background(color),
    )
}

@Composable
private fun DetailSheetActionRow(
    icon: Int,
    title: String,
    titleColor: androidx.compose.ui.graphics.Color,
    iconTint: androidx.compose.ui.graphics.Color,
    badgeBg: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val badgeShape = RoundedCornerShape(CandyRadius.Inner)
    top.yukonga.miuix.kmp.basic.BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        title = title,
        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = titleColor),
        startAction = {
            Box(
                modifier = Modifier
                    // end=4dp 配合 BasicComponent 默认 8dp 凑齐 12dp 图文间距，与 DetailSheetDivider(start=60dp) 对齐
                    .padding(end = 4.dp)
                    .size(34.dp)
                    .clip(badgeShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(icon),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        onClick = onClick,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    )
}
