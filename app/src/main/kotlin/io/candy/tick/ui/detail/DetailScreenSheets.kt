package io.candy.tick.ui.detail

import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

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
import androidx.compose.ui.graphics.compositeOver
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import io.candy.tick.ui.theme.LocalDarkTheme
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
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = active.fileName,
                    style = io.candy.tick.ui.theme.MonoTokenStyle,
                    color = scheme.onBackgroundVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                val actionsEnabled = download != null
                if (allowInAppDownload) {
                    top.yukonga.miuix.kmp.basic.TextButton(
                        text = stringResource(R.string.readme_download_via_app),
                        onClick = { onDownloadInApp(active) },
                        enabled = actionsEnabled,
                        colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                top.yukonga.miuix.kmp.basic.TextButton(
                    text = stringResource(R.string.readme_download_via_browser),
                    onClick = { onOpenInBrowser(active) },
                    enabled = actionsEnabled,
                    colors = if (allowInAppDownload) {
                        top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColors()
                    } else {
                        top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColorsPrimary()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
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
    val glassEnabled = top.yukonga.miuix.kmp.material.isRuntimeShaderSupported()
    val translateTint by androidx.compose.animation.animateColorAsState(
        targetValue = if (translateEnabled) scheme.primaryVariant else scheme.onBackground,
        animationSpec = if (motion) tween(Motion.PHASE) else snap(),
        label = "translateTint",
    )
    val inactiveBg = if (glassEnabled) androidx.compose.ui.graphics.Color.Transparent else scheme.surfaceContainer
    val activeBg = if (glassEnabled) {
        scheme.primaryVariant.copy(alpha = 0.14f)
    } else {
        scheme.primaryVariant.copy(alpha = 0.14f).compositeOver(scheme.surfaceContainer)
    }
    val translateBg by androidx.compose.animation.animateColorAsState(
        targetValue = if (translateEnabled) activeBg else inactiveBg,
        animationSpec = if (motion) tween(Motion.PHASE) else snap(),
        label = "translateBg",
    )
    val pulseState: androidx.compose.runtime.State<Float>? = if (anyTranslating && motion) {
        val infinite = androidx.compose.animation.core.rememberInfiniteTransition(label = "translatePulse")
        infinite.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = tween(
                    durationMillis = 1000,
                    easing = androidx.compose.animation.core.EaseInOutSine,
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "translatePulseAlpha",
        )
    } else null
    PressIconButton(
        onClick = onClick,
        contentDescription = stringResource(
            if (translateEnabled) R.string.detail_show_original else R.string.detail_translate,
        ),
        containerColor = translateBg,
        glass = true,
        modifier = if (anyTranslating) {
            Modifier.graphicsLayer { alpha = pulseState?.value ?: 0.55f }
        } else Modifier,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_translate),
            contentDescription = null,
            tint = translateTint,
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
    ) {
        val dark = LocalDarkTheme.current
        val cardShape = RoundedCornerShape(16.dp)
        // 统一浮层软底分组卡（玻璃态微半透 / 低版本柔和实色）+ 薄荷淡底徽章；危险项沿用同款中性卡 + 淡红徽章 + 红字
        val groupBg = io.candy.tick.ui.common.sheetCardColor()
        val actionBadgeBg = scheme.primaryVariant.copy(alpha = 0.12f)
        val dangerBadgeBg = scheme.error.copy(alpha = if (dark) 0.14f else 0.11f)
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = if (repoPath != null) 0.dp else 8.dp, bottom = 18.dp),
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
                        .background(groupBg),
                ) {
                    DetailSheetActionRow(
                        icon = R.drawable.ic_external_link,
                        title = stringResource(R.string.open_in_browser),
                        titleColor = scheme.onSurface,
                        iconTint = scheme.primaryVariant,
                        badgeBg = actionBadgeBg,
                        onClick = {
                            onDismiss()
                            links.openUri(webUrl)
                        },
                    )
                    DetailSheetDivider(io.candy.tick.ui.common.sheetDividerColor())
                    DetailSheetActionRow(
                        icon = R.drawable.ic_link,
                        title = copyLabel,
                        titleColor = scheme.onSurface,
                        iconTint = scheme.primaryVariant,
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
                        .background(groupBg),
                ) {
                    DetailSheetActionRow(
                        icon = R.drawable.ic_delete,
                        title = stringResource(R.string.detail_remove_repo),
                        titleColor = scheme.onErrorContainer,
                        iconTint = scheme.onErrorContainer,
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
            .height(0.5.dp)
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
    val badgeShape = RoundedCornerShape(10.dp)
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
