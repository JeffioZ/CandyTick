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
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.rememberExternalUriHandler
import io.candy.tick.ui.common.TopBarIconButton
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
    io.candy.tick.ui.common.CandyDialog(
        show = download != null,
        title = stringResource(R.string.readme_download_sheet_title),
        onDismissRequest = onDismiss,
    ) {
        if (active != null) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                io.candy.tick.ui.common.SheetCard {
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_package),
                            contentDescription = null,
                            tint = scheme.onSurfaceContainerVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        top.yukonga.miuix.kmp.basic.Text(
                            text = active.fileName,
                            style = io.candy.tick.ui.theme.MonoTokenStyle,
                            color = scheme.onSurfaceContainer,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val actionsEnabled = download != null
                if (allowInAppDownload) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        io.candy.tick.ui.common.PrimaryButton(
                            text = stringResource(R.string.readme_download_via_app),
                            onClick = { onDownloadInApp(active) },
                            enabled = actionsEnabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        io.candy.tick.ui.common.SecondaryButton(
                            text = stringResource(R.string.readme_download_via_browser),
                            onClick = { onOpenInBrowser(active) },
                            enabled = actionsEnabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    io.candy.tick.ui.common.PrimaryButton(
                        text = stringResource(R.string.readme_download_via_browser),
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
    TopBarIconButton(
        onClick = onClick,
        contentDescription = stringResource(
            if (translateEnabled) R.string.detail_show_original else R.string.detail_translate,
        ),
        containerColor = translateBg,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_translate),
            contentDescription = null,
            tint = translateTint,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer { alpha = pulseAlpha.value },
        )
    }
}

@Composable
internal fun DetailMoreActionsSheet(
    show: Boolean,
    repoPath: String?,
    webUrl: String?,
    showRemove: Boolean,
    includePrerelease: Boolean = true,
    onToggleIncludePrerelease: ((Boolean) -> Unit)? = null,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: (() -> Unit)? = null,
    onConfigureTranslation: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scheme = MiuixTheme.colorScheme
    val links = rememberExternalUriHandler()
    val copyLabel = stringResource(R.string.copy_repo_link)

    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = stringResource(R.string.detail_more_actions),
        summary = repoPath,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        val semantic = LocalCandySemanticColors.current
        val dividerColor = io.candy.tick.ui.common.sheetDividerColor()
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (webUrl != null) {
                io.candy.tick.ui.common.SheetCard {
                    DetailSheetActionRow(
                        icon = R.drawable.ic_external_link,
                        title = stringResource(R.string.open_in_browser),
                        titleColor = scheme.onSurface,
                        iconTint = scheme.primaryVariant,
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
                        iconTint = scheme.primaryVariant,
                        onClick = {
                            onDismiss()
                            runCatching {
                                val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                                clipboard.setPrimaryClip(ClipData.newPlainText(copyLabel, webUrl))
                            }.onSuccess {
                                feedback.showMessage(resources.getString(R.string.toast_copied))
                            }.onFailure {
                                feedback.showMessage(resources.getString(R.string.copy_repo_link_failed), isError = true, errorCode = "E-CLIP")
                            }
                        },
                    )
                    if (onConfigureTranslation != null) {
                        DetailSheetDivider(dividerColor)
                        DetailSheetActionRow(
                            icon = R.drawable.ic_translate,
                            title = stringResource(R.string.detail_translate_menu),
                            titleColor = scheme.onSurface,
                            iconTint = scheme.primaryVariant,
                            endValue = stringResource(R.string.token_unset),
                            onClick = onConfigureTranslation,
                        )
                    }
                    if (showRemove && onToggleIncludePrerelease != null) {
                        DetailSheetDivider(dividerColor)
                        top.yukonga.miuix.kmp.preference.SwitchPreference(
                            title = stringResource(R.string.detail_include_prerelease),
                            summary = stringResource(R.string.detail_include_prerelease_summary),
                            checked = includePrerelease,
                            onCheckedChange = onToggleIncludePrerelease,
                            startAction = {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_tag),
                                    contentDescription = null,
                                    tint = scheme.primaryVariant,
                                    modifier = Modifier.padding(end = 4.dp).size(20.dp),
                                )
                            },
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }
            }
            if (showRemove) {
                io.candy.tick.ui.common.SheetCard {
                    DetailSheetActionRow(
                        icon = R.drawable.ic_delete,
                        title = stringResource(R.string.detail_remove_repo),
                        titleColor = semantic.error,
                        iconTint = semantic.error,
                        onClick = onRemove,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailSheetDivider(color: androidx.compose.ui.graphics.Color) {
    top.yukonga.miuix.kmp.basic.HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = CandyStroke.Hairline,
        color = color,
    )
}

@Composable
private fun DetailSheetActionRow(
    icon: Int,
    title: String,
    titleColor: androidx.compose.ui.graphics.Color,
    iconTint: androidx.compose.ui.graphics.Color,
    endValue: String? = null,
    onClick: () -> Unit,
) {
    top.yukonga.miuix.kmp.basic.BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        title = title,
        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = titleColor),
        startAction = {
            Icon(
                imageVector = ImageVector.vectorResource(icon),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.padding(end = 4.dp).size(20.dp),
            )
        },
        endActions = {
            if (endValue != null) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = endValue,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                )
            }
        },
        onClick = onClick,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    )
}
