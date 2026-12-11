package io.candy.tick.ui.settings

import io.candy.tick.ui.common.statusTextTransition

import io.candy.tick.util.runQuietly
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.InlineErrorRow
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.TextFieldActionButton
import io.candy.tick.ui.common.refreshRotation
import io.candy.tick.ui.common.relTimeUntilString
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.tilePressScrim
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ── 设置页弹窗与自身更新操作块（自 SettingsScreen 拆出）──

/** 恢复默认设置确认浮层：与 MeteredDownloadConfirmSheet 同源极简确认结构，退场后再落盘避免主题/语言闪烁 */
@Composable
internal fun ResetDefaultsSheet(
    show: Boolean,
    changedCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var cachedCount by remember { mutableStateOf(changedCount) }
    androidx.compose.runtime.SideEffect {
        if (show) cachedCount = changedCount
    }
    val displayCount = if (show) changedCount else cachedCount

    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.settings_reset_defaults),
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        val bodyText = if (displayCount > 0) {
            androidx.compose.ui.res.pluralStringResource(
                R.plurals.settings_reset_confirm_body,
                displayCount,
                displayCount,
            )
        } else {
            stringResource(R.string.settings_reset_confirm_body_fallback)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = bodyText,
                    style = MiuixTheme.textStyles.body1.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.settings_reset_confirm_note),
                    style = MiuixTheme.textStyles.body2,
                    color = scheme.onSurfaceContainerVariant,
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrimaryButton(
                    text = stringResource(R.string.settings_reset_confirm_action),
                    onClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                        onConfirm()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                io.candy.tick.ui.common.SecondaryButton(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 缓存清理浮层：打开前已拿到最新扫描快照 → 摘要卡展示体积 → 确认清理（loading 阻断 + 释放量反馈） */
@Composable
internal fun CacheCleanupSheet(
    show: Boolean,
    state: SettingsViewModel.CacheState,
    onClean: suspend () -> Long,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.settings_cache_cleanup),
        onDismissRequest = { if (!state.cleaning) onDismiss() },
    ) {
        val scheme = MiuixTheme.colorScheme
        val hasCache = !state.scanning && state.totalBytes > 0L
        val cardBg = io.candy.tick.ui.common.sheetCardColor()
        val cardShape = RoundedCornerShape(CandyRadius.Control)
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(cardBg, cardShape)
                    .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetCardBorderColor(), cardShape),
            ) {
                CacheCategoryRow(
                    iconRes = R.drawable.ic_package,
                    title = stringResource(R.string.settings_cache_apk),
                    subtitle = stringResource(R.string.settings_cache_apk_note),
                    bytes = state.apkBytes,
                    scanning = state.scanning,
                )
                io.candy.tick.ui.common.SectionDivider()
                CacheCategoryRow(
                    iconRes = R.drawable.ic_file,
                    title = stringResource(R.string.settings_cache_other),
                    subtitle = stringResource(R.string.settings_cache_other_note),
                    bytes = state.otherBytes,
                    scanning = state.scanning,
                )
            }
            val action = stringResource(R.string.settings_cache_clean_action)
            val label = when {
                state.scanning -> action
                state.totalBytes > 0L -> "$action · ${formatBytes(state.totalBytes)}"
                else -> stringResource(R.string.settings_cache_empty)
            }
            val freedTemplate = stringResource(R.string.settings_cache_freed)
            PrimaryButton(
                text = label,
                leadingIcon = if (hasCache) R.drawable.ic_delete else null,
                busyText = when {
                    state.scanning -> stringResource(R.string.settings_cache_scanning)
                    state.cleaning -> stringResource(R.string.settings_cache_cleaning)
                    else -> null
                },
                enabled = hasCache && !state.cleaning && !state.scanning,
                onClick = {
                    if (state.cleaning || state.scanning) return@PrimaryButton
                    scope.launch {
                        val freed = onClean()
                        io.candy.tick.ui.common.Feedback.show(
                            text = String.format(java.util.Locale.US, freedTemplate, formatBytes(freed)),
                        )
                        onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CacheCategoryRow(
    iconRes: Int,
    title: String,
    subtitle: String,
    bytes: Long,
    scanning: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val hasItems = !scanning && bytes > 0L
    val isEmpty = !scanning && bytes == 0L
    val rowAlpha by animateFloatAsState(
        targetValue = if (isEmpty) 0.62f else 1f,
        animationSpec = if (motionEnabled) tween(Motion.PHASE) else androidx.compose.animation.core.snap(),
        label = "cacheRowAlpha",
    )
    val badgeBg by androidx.compose.animation.animateColorAsState(
        targetValue = if (hasItems) scheme.primaryContainer else scheme.surfaceContainerHigh,
        animationSpec = if (motionEnabled) tween(Motion.PHASE) else androidx.compose.animation.core.snap(),
        label = "cacheRowBadgeBg",
    )
    val badgeTint by androidx.compose.animation.animateColorAsState(
        targetValue = if (hasItems) scheme.onPrimaryContainer else scheme.onSurfaceContainerVariant,
        animationSpec = if (motionEnabled) tween(Motion.PHASE) else androidx.compose.animation.core.snap(),
        label = "cacheRowBadgeTint",
    )
    val titleColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (isEmpty) scheme.onSurfaceContainerVariant else scheme.onSurface,
        animationSpec = if (motionEnabled) tween(Motion.PHASE) else androidx.compose.animation.core.snap(),
        label = "cacheRowTitleColor",
    )
    val sizeText = when {
        scanning -> "—"
        bytes == 0L -> stringResource(R.string.settings_cache_none)
        else -> formatBytes(bytes)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(rowAlpha)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(CandyRadius.Inner))
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = badgeTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AnimatedContent(
            targetState = Triple(sizeText, hasItems, isEmpty),
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = {
                statusTextTransition(
                    motion = motionEnabled,
                    sizeTransform = SizeTransform(clip = false) { _, _ ->
                        if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                    },
                )
            },
            label = "cacheCategorySize",
        ) { (shownText, shownHasItems, shownIsEmpty) ->
            if (shownIsEmpty) {
                val emptyBadgeShape = RoundedCornerShape(CandyRadius.Badge)
                Text(
                    text = shownText,
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontWeight = FontWeight.Medium,
                    ),
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(emptyBadgeShape)
                        .background(scheme.surfaceContainerHigh, emptyBadgeShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            } else {
                Text(
                    text = shownText,
                    style = MiuixTheme.textStyles.body2.copy(
                        fontWeight = if (shownHasItems) FontWeight.SemiBold else FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (shownHasItems) scheme.onSurface else scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 字节数格式化（util 单源，与下载进度/资产行共用） */
private fun formatBytes(bytes: Long): String = io.candy.tick.util.CountFormat.formatBytes(bytes)

/** 通用操作宫格浮层单项（导出 / 导入 / 崩溃日志共用） */
internal data class SheetActionItem(
    @DrawableRes val iconRes: Int,
    val title: String,
    val onClick: () -> Unit,
)

/**
 * 通用动作磁贴浮层：采用与「应用语言」同源的无外框 56dp 独立圆角磁贴（无常驻选中环）+ 底部说明，
 * 预留可选 footerContent 槽位给次级操作（如崩溃日志清空）。
 */
@Composable
internal fun ActionGridSheet(
    show: Boolean,
    title: String,
    actions: List<SheetActionItem>,
    onDismiss: () -> Unit,
    footnote: String? = null,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
    ) {
        val rowHorizontalPadding = if (actions.size <= 2) 36.dp else 20.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .padding(horizontal = rowHorizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                actions.forEach { item ->
                    ActionSourceCard(
                        iconRes = item.iconRes,
                        title = item.title,
                        onClick = item.onClick,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
            if (!footnote.isNullOrBlank()) {
                Text(
                    text = footnote,
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                )
            }
            if (footerContent != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    content = footerContent,
                )
            }
        }
    }
}

/** 导出去向选择浮层（本地文件 / 剪贴板 / 分享）：三列独立磁贴 + 底部格式说明 */
@Composable
internal fun ExportDestinationDialog(
    show: Boolean,
    onToFile: () -> Unit,
    onToClipboard: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    ActionGridSheet(
        show = show,
        title = stringResource(R.string.settings_export),
        actions = listOf(
            SheetActionItem(R.drawable.ic_file, stringResource(R.string.export_to_file), onToFile),
            SheetActionItem(R.drawable.ic_clipboard, stringResource(R.string.export_to_clipboard), onToClipboard),
            SheetActionItem(R.drawable.ic_share, stringResource(R.string.export_to_share), onShare),
        ),
        footnote = stringResource(R.string.export_sheet_hint),
        onDismiss = onDismiss,
    )
}

/** 导入来源选择浮层（本地文件 / 剪贴板）：两列独立磁贴 + 底部格式说明，与导出浮层同源 */
@Composable
internal fun ImportSourceDialog(
    show: Boolean,
    onFromFile: () -> Unit,
    onFromClipboard: () -> Unit,
    onDismiss: () -> Unit,
) {
    ActionGridSheet(
        show = show,
        title = stringResource(R.string.settings_import),
        actions = listOf(
            SheetActionItem(R.drawable.ic_file, stringResource(R.string.import_from_file), onFromFile),
            SheetActionItem(R.drawable.ic_clipboard, stringResource(R.string.import_from_clipboard), onFromClipboard),
        ),
        footnote = stringResource(R.string.import_sheet_hint),
        onDismiss = onDismiss,
    )
}

/** 崩溃日志浮层（本地文件 / 剪贴板 / 分享 + 底部体积与清空入口）：与导出浮层同源复用 ActionGridSheet */
@Composable
internal fun CrashLogActionDialog(
    show: Boolean,
    sizeBytes: Long,
    onToFile: () -> Unit,
    onToClipboard: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    ActionGridSheet(
        show = show,
        title = stringResource(R.string.settings_crash_log),
        actions = listOf(
            SheetActionItem(R.drawable.ic_file, stringResource(R.string.export_to_file), onToFile),
            SheetActionItem(R.drawable.ic_clipboard, stringResource(R.string.export_to_clipboard), onToClipboard),
            SheetActionItem(R.drawable.ic_share, stringResource(R.string.export_to_share), onShare),
        ),
        footnote = if (sizeBytes > 0L) "crash.log · ${formatBytes(sizeBytes)}" else null,
        footerContent = {
            CrashLogClearButton(onClick = onClear)
        },
        onDismiss = onDismiss,
    )
}

/** 崩溃日志底部次级清空按钮：中性底 + 低调警示色，不抢三列主操作风头 */
@Composable
private fun CrashLogClearButton(onClick: () -> Unit) {
    val semantic = LocalCandySemanticColors.current
    val baseBg = io.candy.tick.ui.common.sheetCardColor()
    val (press, pressColor) = io.candy.tick.ui.common.rememberRowPressTint(surface = baseBg)
    val shape = RoundedCornerShape(CandyRadius.Control)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(pressColor, shape)
            .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetCardBorderColor(), shape)
            .clickable(
                interactionSource = press,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_delete),
            contentDescription = null,
            tint = semantic.error,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = stringResource(R.string.crash_log_clear),
            style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
            color = semantic.error,
            maxLines = 1,
        )
    }
}

@Composable
private fun ActionSourceCard(
    iconRes: Int,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val hitShape = RoundedCornerShape(CandyRadius.Card)
    val tileShape = RoundedCornerShape(14.dp)
    val tileBg = io.candy.tick.ui.common.sheetTileColor()
    val press = io.candy.tick.ui.common.rememberTilePressState()
    Column(
        modifier = modifier
            .clip(hitShape)
            .background(press.focusBackground)
            .clickable(
                interactionSource = press.interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = press.tileScale
                    scaleY = press.tileScale
                }
                .size(56.dp)
                .clip(tileShape)
                .background(tileBg, tileShape)
                .tilePressScrim(press)
                .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetCardBorderColor(), tileShape)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = title,
            style = io.candy.tick.ui.theme.LabelStrongStyle.copy(
                lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
            ),
            color = scheme.onSurfaceContainer.copy(alpha = scheme.onSurfaceContainer.alpha * press.labelAlpha),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 全局原地导入订阅浮层：挂在根 Scaffold 内，供首页空态直接唤起，
 * 导入后原地呈现新仓库列表，避免为了弹一个浮层强行切去设置页。
 */
@Composable
fun GlobalImportSheet(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val app = context.applicationContext as io.candy.tick.CandyTickApp
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val clipboard = remember(context) {
        context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    }
    fun showImportResult(added: Int) {
        val msg = when {
            added < 0 -> resources.getString(R.string.import_failed)
            added == 0 -> resources.getString(R.string.import_no_new)
            else -> resources.getQuantityString(R.plurals.import_result, added, added)
        }
        io.candy.tick.ui.common.Feedback.show(msg, isError = added < 0, errorCode = if (added < 0) "E-IMPORT" else null)
        if (added > 0) {
            app.container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runQuietly { app.container.repoRepository.warmupUnsyncedAfterImport() }
            }
        }
    }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) scope.launch {
            val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { app.container.repoRepository.importState(it) } ?: -1
                } catch (_: java.io.IOException) { -1 }
                catch (_: SecurityException) { -1 }
            }
            showImportResult(added)
        }
    }
    ImportSourceDialog(
        show = show,
        onFromFile = {
            onDismiss()
            runCatching {
                importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }.onFailure {
                io.candy.tick.ui.common.Feedback.show(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
            }
        },
        onFromClipboard = {
            onDismiss()
            scope.launch {
                val text = runCatching { clipboard.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
                val added = if (text.isNullOrBlank()) -1 else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    app.container.repoRepository.importState(text)
                }
                showImportResult(added)
            }
        },
        onDismiss = onDismiss,
    )
}

/**
 * 全局原地 Token 配置浮层：挂在根 Scaffold 内（与 UpdateSheet 同级），供首页/详情/更新弹层直接唤起，
 * 避免为了配一个 Token 把用户强行切走去设置页。
 */
@Composable
fun GlobalTokenSheet(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = context.applicationContext as io.candy.tick.CandyTickApp
    val vm: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(key = "globalTokenSheet") {
        SettingsViewModel(
            repository = app.container.repoRepository,
            githubApi = app.container.githubApi,
            selfUpdater = app.container.selfUpdater,
            cacheManager = app.container.cacheManager,
            reconcileStoreDownloads = { app.container.storeDownloadHost.reconcileFiles() },
            translationKeyStore = app.container.translationKeyStore,
            translator = app.container.translator,
            clearExtraMemoryCaches = {
                app.container.clearStoreIndexMemoryCaches()
                io.candy.tick.ui.detail.clearReadmeHeightCache()
                io.candy.tick.ui.detail.clearDetailHistoryCache()
            },
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    var tokenVisible by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // 仅在 false -> true 上升沿重置草稿，避免旋转屏幕/切换语言重建时清空用户正在输入的 Token
    var wasShown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(show) {
        if (show && !wasShown) {
            vm.resetTokenDraft()
            tokenVisible = false
        }
        wasShown = show
    }
    TokenDialog(
        show = show,
        state = state,
        tokenVisible = tokenVisible,
        onToggleVisible = { tokenVisible = !tokenVisible },
        onTokenInput = vm::onTokenInput,
        onSaveAndTest = vm::saveAndTestToken,
        onRefreshRateLimit = { force, onFailed -> vm.refreshRateLimit(force = force, onFailed = onFailed) },
        onOpenHelp = { links.openUri("https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens") },
        onDismiss = {
            onDismiss()
            vm.resetTokenDraft()
        },
    )
}

/**
 * Token 弹窗：标题/说明走 Dialog 内置槽位；关闭 = 底部「取消」+ scrim 点击 + 返回键。
 * 输入框单行密码式，眼睛切换在原生 trailingIcon 槽位；帮助链接为下划线超链接样式。
 */
@Composable
internal fun TokenDialog(
    show: Boolean,
    state: SettingsViewModel.UiState,
    tokenVisible: Boolean,
    onToggleVisible: () -> Unit,
    onTokenInput: (String) -> Unit,
    onSaveAndTest: () -> Unit,
    onRefreshRateLimit: (force: Boolean, onFailed: (() -> Unit)?) -> Unit,
    onOpenHelp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val networkErrorMsg = stringResource(R.string.token_network_error)
    // 打开弹窗免费刷新一次当前额度（自动复用 5 秒内已有请求）；仅未配 Token 或当前 Token 被拒时自动聚焦输入
    val tokenFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(show) {
        if (show) {
            onRefreshRateLimit(false, null)
            if (state.settings.githubToken.isNullOrBlank() || state.tokenRejected) {
                kotlinx.coroutines.delay(150)
                runQuietly { tokenFocus.requestFocus() }
            }
        }
    }
    // show 直通（勿用 if 包裹）：退场动画依赖组件持续组合；底部浮层与选项浮层动效统一
    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.settings_token_row),
        onDismissRequest = { onDismiss() },
        toastClearance = 56.dp,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 账号与 API 额度卡：未填展示匿名额度，已填展示 @用户名 + 认证额度，免费接口实时刷新
            TokenRateLimitCard(
                username = state.settings.githubUsername,
                hasToken = !state.settings.githubToken.isNullOrBlank(),
                tokenRejected = state.tokenRejected,
                rateLimit = state.rateLimit,
                loading = state.rateLimitLoading,
                onRefresh = {
                    onRefreshRateLimit(true) {
                        io.candy.tick.ui.common.Feedback.show(networkErrorMsg, isError = true)
                    }
                },
            )
            // 说明（左对齐 + LineBreak.Heading 防大字号下末尾孤儿折行）
            Text(
                text = stringResource(R.string.settings_token_hint),
                style = MiuixTheme.textStyles.footnote1.copy(
                    lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
                ),
                color = scheme.onBackgroundVariant,
            )
            val tokenSettled = state.tokenTest == SettingsViewModel.TokenTest.VALID ||
                state.tokenTest == SettingsViewModel.TokenTest.REMOVED
            val removingToken = state.tokenInput.isBlank() && !state.settings.githubToken.isNullOrBlank()
            // 输入框：单行密码式，眼睛切换在原生 trailingIcon 槽位（48dp 触控），键盘「完成」直接触发验证保存
            CandyTextField(
                value = state.tokenInput,
                // Token 不设前端长度上限：官方无长度文档，正确性由 Save & verify 的
                // 服务端验证兜底——前端瞎猜的上限反而可能废掉未来的有效格式
                onValueChange = onTokenInput,
                label = stringResource(R.string.token_input_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(tokenFocus),
                singleLine = true,
                maskPassword = !tokenVisible,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onDone = {
                        if (state.tokenTest != SettingsViewModel.TokenTest.TESTING &&
                            (state.tokenInput.isNotBlank() || removingToken)
                        ) {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            onSaveAndTest()
                        }
                    },
                ),
                trailingIcon = {
                    TextFieldActionButton(
                        onClick = onToggleVisible,
                        icon = if (tokenVisible) R.drawable.ic_hide else R.drawable.ic_show,
                        actionLabel = if (tokenVisible) R.string.token_hide else R.string.token_show,
                    )
                },
            )
            // 验证结果 / 被拒提示（平滑展开与淡入，消除弹窗高度与文案突跳）
            val motionEnabled = rememberMotionEnabled()
            val tokenError = when {
                state.tokenTest == SettingsViewModel.TokenTest.INVALID -> R.string.token_invalid_short
                state.tokenTest == SettingsViewModel.TokenTest.NETWORK -> R.string.token_network_error
                state.tokenTest == SettingsViewModel.TokenTest.SAVE_FAILED -> R.string.token_save_failed
                state.tokenRejected -> R.string.settings_token_rejected
                else -> null
            }
            val tokenStatus: Pair<Boolean, Int>? = when {
                state.tokenTest == SettingsViewModel.TokenTest.VALID -> true to R.string.token_verified
                state.tokenTest == SettingsViewModel.TokenTest.REMOVED -> true to R.string.token_removed
                tokenError != null -> false to tokenError
                else -> null
            }
            val tokenHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            var lastHapticTest by remember { mutableStateOf(state.tokenTest) }
            androidx.compose.runtime.LaunchedEffect(state.tokenTest) {
                if (state.tokenTest == lastHapticTest) return@LaunchedEffect
                lastHapticTest = state.tokenTest
                when (state.tokenTest) {
                    SettingsViewModel.TokenTest.VALID ->
                        tokenHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                    SettingsViewModel.TokenTest.INVALID,
                    SettingsViewModel.TokenTest.NETWORK,
                    SettingsViewModel.TokenTest.SAVE_FAILED,
                    -> tokenHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Reject)
                    else -> Unit
                }
            }
            // 满宽主按钮：验证或移除成功后原地切「完成」一键关闭，重新编辑输入框自动复位
            Column {
                androidx.compose.animation.AnimatedVisibility(
                    visible = tokenStatus != null,
                    enter = if (motionEnabled) {
                        androidx.compose.animation.expandVertically(
                            animationSpec = tween(Motion.PANEL, easing = Motion.Decelerate),
                        ) + fadeIn(tween(Motion.MICRO))
                    } else androidx.compose.animation.EnterTransition.None,
                    exit = if (motionEnabled) {
                        androidx.compose.animation.shrinkVertically(
                            animationSpec = tween(Motion.PHASE, easing = Motion.Decelerate),
                        ) + fadeOut(tween(Motion.PRESS))
                    } else androidx.compose.animation.ExitTransition.None,
                ) {
                    var lastStatus by remember { mutableStateOf(tokenStatus) }
                    if (tokenStatus != null) lastStatus = tokenStatus
                    lastStatus?.let { (isValid, resId) ->
                        Column(modifier = Modifier.padding(bottom = 10.dp)) {
                            if (isValid) {
                                val semantic = LocalCandySemanticColors.current
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                        contentDescription = null,
                                        tint = semantic.success,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(resId),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = semantic.success,
                                    )
                                }
                            } else {
                                InlineErrorRow(message = stringResource(resId), onRetry = null)
                            }
                        }
                    }
                }
                PrimaryButton(
                    text = stringResource(
                        when {
                            tokenSettled -> R.string.done
                            removingToken -> R.string.remove_token
                            else -> R.string.settings_token_test
                        },
                    ),
                    onClick = {
                        if (tokenSettled) {
                            onDismiss()
                        } else {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            onSaveAndTest()
                        }
                    },
                    enabled = tokenSettled || state.tokenInput.isNotBlank() || removingToken,
                    busyText = if (state.tokenTest == SettingsViewModel.TokenTest.TESTING) {
                        stringResource(R.string.settings_token_verifying)
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                io.candy.tick.ui.common.LinkText(
                    text = stringResource(R.string.token_help_link),
                    onClick = onOpenHelp,
                    showIcon = true,
                    // 图标与弹层内的说明、输入框、按钮左缘对齐
                    alignInk = true,
                )
            }
        }
    }
}

@Composable
private fun TokenRateLimitCard(
    username: String?,
    hasToken: Boolean,
    tokenRejected: Boolean,
    rateLimit: io.candy.tick.data.GitHubApi.RateLimitInfo?,
    loading: Boolean,
    onRefresh: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motionEnabled = rememberMotionEnabled()
    val shape = RoundedCornerShape(CandyRadius.Control)
    val cardBg = io.candy.tick.ui.common.sheetCardColor()
    val identityLabel = when {
        tokenRejected -> stringResource(R.string.token_quota_rejected_mode)
        hasToken && !username.isNullOrBlank() -> "@$username"
        hasToken -> stringResource(R.string.token_quota_auth_mode)
        else -> stringResource(R.string.token_quota_anon_mode)
    }
    val identityColor = if (tokenRejected) semantic.error else scheme.onSurfaceContainer

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBg, shape)
            .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetCardBorderColor(), shape)
            // 右侧 0dp 配合 48dp 刷新热区，使 16dp 图标右缘自然与下方进度条对齐
            .padding(start = 14.dp, end = 0.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val dotColor by androidx.compose.animation.animateColorAsState(
                targetValue = when {
                    tokenRejected -> semantic.error
                    hasToken -> semantic.success
                    else -> scheme.onBackgroundVariant.copy(alpha = 0.45f)
                },
                animationSpec = if (motionEnabled) tween(Motion.PHASE) else androidx.compose.animation.core.snap(),
                label = "tokenStatusDot",
            )
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = identityLabel,
                    style = io.candy.tick.ui.theme.LabelStrongStyle,
                    color = identityColor,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                rateLimit?.resetAt?.let { reset ->
                    if (reset.isAfter(java.time.Instant.now())) {
                        Text(
                            text = stringResource(R.string.token_quota_reset, relTimeUntilString(reset)),
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onBackgroundVariant,
                        )
                    }
                }
                val spinning = io.candy.tick.ui.common.rememberMinDwellBusy(loading)
                val (refreshPress, refreshBg) = io.candy.tick.ui.common.rememberRowPressTint(
                    surface = androidx.compose.ui.graphics.Color.Transparent,
                )
                // 48×48dp 触控热区包住 32dp 按压圆与 16dp 图标
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(
                            enabled = !spinning,
                            interactionSource = refreshPress,
                            indication = null,
                            role = Role.Button,
                            onClick = onRefresh,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(refreshBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = scheme.primaryVariant,
                            modifier = Modifier
                                .size(16.dp)
                                .refreshRotation(spinning),
                        )
                    }
                }
            }
        }

        // 仅在「无数据 ↔ 有数据」之间做相变，点刷新时不重建进度条，消除闪烁；右侧 14dp 与左侧对称
        AnimatedContent(
            targetState = rateLimit != null,
            modifier = Modifier.padding(end = 14.dp),
            transitionSpec = {
                statusTextTransition(
                    motion = motionEnabled,
                    sizeTransform = SizeTransform(clip = false) { _, _ ->
                        if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else androidx.compose.animation.core.snap()
                    },
                )
            },
            label = "tokenRateLimitBody",
        ) { hasData ->
            val info = rateLimit
            if (hasData && info != null) {
                val targetFraction = if (info.limit > 0) {
                    (info.remaining.toFloat() / info.limit.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val animatedFraction = animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = if (motionEnabled) {
                        tween(Motion.PROGRESS, easing = androidx.compose.animation.core.LinearEasing)
                    } else androidx.compose.animation.core.snap(),
                    label = "rateLimitBar",
                )
                val barColor by androidx.compose.animation.animateColorAsState(
                    targetValue = if (tokenRejected || targetFraction < 0.2f) {
                        semantic.error
                    } else {
                        scheme.primary
                    },
                    animationSpec = if (motionEnabled) tween(Motion.PHASE) else androidx.compose.animation.core.snap(),
                    label = "rateLimitBarColor",
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 纯明度对比轨道（不依赖色相，色弱友好）+ 6dp 清晰高度，绘制期读动画进度零重组
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(scheme.onSurfaceContainer.copy(alpha = 0.16f))
                            .drawBehind {
                                val w = size.width * animatedFraction.value.coerceIn(0f, 1f)
                                if (w > 0f) {
                                    val r = size.height / 2f
                                    drawRoundRect(
                                        color = barColor,
                                        size = androidx.compose.ui.geometry.Size(w, size.height),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                                    )
                                }
                            },
                    )
                    Text(
                        text = stringResource(
                            R.string.token_quota_detail,
                            info.used,
                            info.remaining,
                            info.limit,
                        ),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onBackgroundVariant,
                    )
                }
            } else {
                Text(
                    text = stringResource(
                        if (loading) R.string.token_quota_loading else R.string.token_quota_unavailable,
                    ),
                    style = MiuixTheme.textStyles.footnote2,
                    color = scheme.onBackgroundVariant,
                )
            }
        }
    }
}
