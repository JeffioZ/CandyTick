package io.candy.tick.ui.settings

import io.candy.tick.ui.common.statusTextTransition
import top.yukonga.miuix.kmp.squircle.squircleBorder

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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.CandyConfirmDialog
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.InlineErrorRow
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.TextFieldActionRow
import io.candy.tick.ui.common.refreshRotation
import io.candy.tick.ui.common.relTimeUntilString
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ── 设置页弹窗与自身更新操作块（自 SettingsScreen 拆出）──

/** 恢复默认设置确认弹窗：采用 [io.candy.tick.ui.common.CandyConfirmDialog]（开启液态玻璃时为玻璃面，否则 L3 实底 + 冷墨遮罩），退场后再落盘避免主题/语言闪烁 */
@Composable
internal fun ResetDefaultsSheet(
    show: Boolean,
    changedCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val dark = LocalDarkTheme.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var cachedCount by remember { mutableStateOf(changedCount) }
    androidx.compose.runtime.SideEffect {
        if (show) cachedCount = changedCount
    }
    val displayCount = if (show) changedCount else cachedCount

    val bodyText = if (displayCount > 0) {
        androidx.compose.ui.res.pluralStringResource(
            R.plurals.settings_reset_confirm_body,
            displayCount,
            displayCount,
        )
    } else {
        stringResource(R.string.settings_reset_confirm_body_fallback)
    }
    val noteText = stringResource(R.string.settings_reset_confirm_note)

    io.candy.tick.ui.common.CandyConfirmDialog(
        show = show,
        title = stringResource(R.string.settings_reset_defaults),
        summary = "$bodyText\n$noteText",
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            io.candy.tick.ui.common.CandyConfirmButton(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            io.candy.tick.ui.common.CandyConfirmButton(
                text = stringResource(R.string.settings_reset_confirm_action),
                onClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                    onConfirm()
                },
                modifier = Modifier.weight(1f),
                role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
            )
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
    val feedback = rememberFeedbackController()

    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = stringResource(R.string.settings_cache_cleanup),
        onDismissRequest = { if (!state.cleaning) onDismiss() },
    ) {
        val hasCache = !state.scanning && state.totalBytes > 0L
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            io.candy.tick.ui.common.SheetCard {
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
                        feedback.showMessage(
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
    val hasItems = !scanning && bytes > 0L
    val isEmpty = !scanning && bytes == 0L
    val badgeBg = if (hasItems) scheme.primaryContainer else scheme.surfaceContainerHigh
    val badgeTint = if (hasItems) scheme.onPrimaryContainer else scheme.onSurfaceContainerVariant
    val titleColor = if (isEmpty) scheme.onSurfaceContainerVariant else scheme.onSurface
    val sizeText = when {
        scanning -> "—"
        bytes == 0L -> stringResource(R.string.settings_cache_none)
        else -> formatBytes(bytes)
    }
    val isGlassSheet = io.candy.tick.ui.common.isGlassSheetSurface()
    val glassBorderColor = io.candy.tick.ui.common.sheetCardBorderColor()
    top.yukonga.miuix.kmp.basic.BasicComponent(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isEmpty) 0.62f else 1f),
        title = title,
        titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = titleColor),
        summary = subtitle,
        startAction = {
            Box(
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(40.dp)
                    .squircleBackground(color = badgeBg, cornerRadius = CandyRadius.Inner)
                    .then(
                        if (!hasItems && isGlassSheet) {
                            Modifier.squircleBorder(
                                width = CandyStroke.Hairline,
                                color = glassBorderColor,
                                cornerRadius = CandyRadius.Inner,
                            )
                        } else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(iconRes),
                    contentDescription = null,
                    tint = badgeTint,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        endActions = {
            if (isEmpty) {
                Text(
                    text = sizeText,
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontWeight = FontWeight.Medium,
                    ),
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .squircleBackground(color = scheme.surfaceContainerHigh, cornerRadius = CandyRadius.Badge)
                        .then(
                            if (isGlassSheet) {
                                Modifier.squircleBorder(
                                    width = CandyStroke.Hairline,
                                    color = glassBorderColor,
                                    cornerRadius = CandyRadius.Badge,
                                )
                            } else Modifier,
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            } else {
                Text(
                    text = sizeText,
                    style = MiuixTheme.textStyles.body2.copy(
                        fontWeight = if (hasItems) FontWeight.SemiBold else FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (hasItems) scheme.onSurface else scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                )
            }
        },
        insideMargin = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 14.dp),
    )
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
    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = title,
        summary = footnote?.takeIf { it.isNotBlank() },
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        val dividerColor = io.candy.tick.ui.common.sheetDividerColor()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            io.candy.tick.ui.common.SheetCard {
                actions.forEachIndexed { index, item ->
                    top.yukonga.miuix.kmp.basic.BasicComponent(
                        modifier = Modifier.fillMaxWidth(),
                        title = item.title,
                        startAction = {
                            Icon(
                                imageVector = ImageVector.vectorResource(item.iconRes),
                                contentDescription = null,
                                tint = scheme.primaryVariant,
                                modifier = Modifier.padding(end = 4.dp).size(20.dp),
                            )
                        },
                        insideMargin = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        onClick = item.onClick,
                    )
                    if (index < actions.lastIndex) {
                        top.yukonga.miuix.kmp.basic.HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = CandyStroke.Hairline,
                            color = dividerColor,
                        )
                    }
                }
            }
            if (footerContent != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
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

/** 导入来源选择浮层（本地文件 / 剪贴板 / 粘贴链接）：三列独立磁贴 + 底部格式说明，与导出浮层同源 */
@Composable
internal fun ImportSourceDialog(
    show: Boolean,
    onFromFile: () -> Unit,
    onFromClipboard: () -> Unit,
    onFromLinks: () -> Unit,
    onDismiss: () -> Unit,
) {
    ActionGridSheet(
        show = show,
        title = stringResource(R.string.settings_import),
        actions = listOf(
            SheetActionItem(R.drawable.ic_file, stringResource(R.string.import_from_file), onFromFile),
            SheetActionItem(R.drawable.ic_clipboard, stringResource(R.string.import_from_clipboard), onFromClipboard),
            SheetActionItem(R.drawable.ic_link, stringResource(R.string.import_from_links), onFromLinks),
        ),
        footnote = stringResource(R.string.import_sheet_hint),
        onDismiss = onDismiss,
    )
}

/** 崩溃日志浮层（本地文件 / 剪贴板 / 分享 + 底部体积与清空入口）：与诊断日志共用 [LogActionDialog] */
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
    LogActionDialog(
        show = show,
        title = stringResource(R.string.settings_crash_log),
        footnote = if (sizeBytes > 0L) "crash.log · ${formatBytes(sizeBytes)}" else null,
        clearText = stringResource(R.string.crash_log_clear),
        onToFile = onToFile,
        onToClipboard = onToClipboard,
        onShare = onShare,
        onClear = onClear,
        onDismiss = onDismiss,
    )
}

/** 通用日志操作浮层（本地文件 / 剪贴板 / 分享 + 底部说明与清空入口）：崩溃日志与诊断日志复用同一套 UI/UX */
@Composable
internal fun LogActionDialog(
    show: Boolean,
    title: String,
    footnote: String?,
    clearText: String,
    showClear: Boolean = true,
    onToFile: () -> Unit,
    onToClipboard: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    ActionGridSheet(
        show = show,
        title = title,
        actions = listOf(
            SheetActionItem(R.drawable.ic_file, stringResource(R.string.export_to_file), onToFile),
            SheetActionItem(R.drawable.ic_clipboard, stringResource(R.string.export_to_clipboard), onToClipboard),
            SheetActionItem(R.drawable.ic_share, stringResource(R.string.export_to_share), onShare),
        ),
        footnote = footnote,
        footerContent = if (showClear) {
            {
                io.candy.tick.ui.common.SheetDestructiveAction(
                    text = clearText,
                    onClick = onClear,
                )
            }
        } else null,
        onDismiss = onDismiss,
    )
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
    val feedback = rememberFeedbackController()
    val app = context.applicationContext as io.candy.tick.CandyTickApp
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val clipboard = remember(context) {
        context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    }

    data class PendingQuotaConfirm(
        val parsed: io.candy.tick.data.SubscriptionImportParser.ParsedImport.ExternalGitHub,
        val toFetchCount: Int,
        val remainingQuota: Int?, // null = 无 Token 匿名模式；非空 = 已知剩余配额不足
    )
    var showPasteLinks by remember { mutableStateOf(false) }
    var linksDraft by remember { mutableStateOf("") }
    var pendingQuotaConfirm by remember { mutableStateOf<PendingQuotaConfirm?>(null) }
    var lastQuotaConfirm by remember { mutableStateOf<PendingQuotaConfirm?>(null) }
    if (pendingQuotaConfirm != null) lastQuotaConfirm = pendingQuotaConfirm
    var importProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var lastProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    if (importProgress != null) lastProgress = importProgress
    var importJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun showNativeImportResult(added: Int) {
        val msg = when {
            added < 0 -> resources.getString(R.string.import_failed)
            added == 0 -> resources.getString(R.string.import_no_new)
            else -> resources.getQuantityString(R.plurals.import_result, added, added)
        }
        feedback.showMessage(msg, isError = added < 0, errorCode = if (added < 0) "E-IMPORT" else null)
        if (added > 0) {
            app.container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runQuietly { app.container.repoRepository.warmupUnsyncedAfterImport() }
            }
        }
    }

    fun showExternalImportResult(summary: io.candy.tick.data.RepoRepository.ExternalImportSummary) {
        val parts = buildList {
            if (summary.added > 0) add(resources.getString(R.string.import_external_added, summary.added))
            if (summary.skippedExisting > 0) add(resources.getString(R.string.import_external_skipped_existing, summary.skippedExisting))
            if (summary.skippedNonGitHub > 0) add(resources.getString(R.string.import_external_skipped_other, summary.skippedNonGitHub))
            if (summary.failed > 0) add(resources.getString(R.string.import_external_failed, summary.failed))
            if (summary.rateLimitedRemaining > 0) add(resources.getString(R.string.import_external_rate_limited, summary.rateLimitedRemaining))
        }
        val sep = resources.getString(R.string.import_result_separator)
        val msg = parts.joinToString(sep).ifBlank { resources.getString(R.string.import_no_new) }
        val isError = summary.added == 0 && (summary.failed > 0 || summary.rateLimitedRemaining > 0)
        feedback.showMessage(
            msg,
            isError = isError,
            durationMs = if (summary.rateLimitedRemaining > 0 || parts.size >= 2) 4_500L else 2_500L,
        )
        if (summary.added > 0) {
            app.container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runQuietly { app.container.repoRepository.warmupUnsyncedAfterImport() }
            }
        }
    }

    fun runExternalImport(
        parsed: io.candy.tick.data.SubscriptionImportParser.ParsedImport.ExternalGitHub,
        initialTotal: Int,
    ) {
        importJob?.cancel()
        importProgress = 0 to initialTotal
        importJob = scope.launch {
            try {
                val summary = app.container.repoRepository.importExternalGitHubRepos(
                    candidates = parsed.repos,
                    skippedNonGitHub = parsed.skippedNonGitHub,
                    onProgress = { done, total -> importProgress = done to total },
                )
                showExternalImportResult(summary)
            } finally {
                importProgress = null
                importJob = null
            }
        }
    }

    fun handleRawImportText(rawText: String?) {
        if (rawText.isNullOrBlank()) {
            showNativeImportResult(-1)
            return
        }
        scope.launch {
            when (val parsed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                io.candy.tick.data.SubscriptionImportParser.parse(rawText)
            }) {
                io.candy.tick.data.SubscriptionImportParser.ParsedImport.CandyTickBackup -> {
                    val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        app.container.repoRepository.importState(rawText)
                    }
                    showNativeImportResult(added)
                }
                is io.candy.tick.data.SubscriptionImportParser.ParsedImport.ExternalGitHub -> {
                    val (toFetch, _) = app.container.repoRepository.filterNewExternalRepos(parsed.repos)
                    if (toFetch.isEmpty()) {
                        showExternalImportResult(
                            io.candy.tick.data.RepoRepository.ExternalImportSummary(
                                added = 0,
                                skippedExisting = parsed.repos.size,
                                skippedNonGitHub = parsed.skippedNonGitHub,
                                failed = 0,
                                rateLimitedRemaining = 0,
                            ),
                        )
                        return@launch
                    }
                    val hasToken = app.container.githubApi.hasToken
                    val remaining = app.container.githubApi.rateLimit.value?.remaining
                    val lowRemaining = remaining != null && toFetch.size > remaining
                    val anonBulk = !hasToken && toFetch.size > 30
                    if (anonBulk || lowRemaining) {
                        pendingQuotaConfirm = PendingQuotaConfirm(
                            parsed = parsed,
                            toFetchCount = toFetch.size,
                            remainingQuota = if (hasToken) remaining else null,
                        )
                    } else {
                        runExternalImport(parsed, toFetch.size)
                    }
                }
                io.candy.tick.data.SubscriptionImportParser.ParsedImport.Invalid -> showNativeImportResult(-1)
            }
        }
    }

    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) scope.launch {
            val raw = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val maxBytes = 4 * 1024 * 1024
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = stream.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > maxBytes) return@use null
                            out.write(buf, 0, n)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                } catch (_: java.io.IOException) { null }
                catch (_: SecurityException) { null }
            }
            handleRawImportText(raw)
        }
    }

    ImportSourceDialog(
        show = show,
        onFromFile = {
            onDismiss()
            runCatching {
                importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }.onFailure {
                feedback.showMessage(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
            }
        },
        onFromClipboard = {
            onDismiss()
            val text = runCatching { clipboard.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
            handleRawImportText(text)
        },
        onFromLinks = {
            onDismiss()
            linksDraft = ""
            showPasteLinks = true
        },
        onDismiss = onDismiss,
    )

    CandyDialog(
        show = showPasteLinks,
        title = stringResource(R.string.import_links_title),
        onDismissRequest = { showPasteLinks = false },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CandyTextField(
                value = linksDraft,
                onValueChange = { linksDraft = it },
                label = stringResource(R.string.import_links_placeholder),
                singleLine = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 112.dp, max = 220.dp),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrimaryButton(
                    text = stringResource(R.string.import_links_confirm),
                    enabled = linksDraft.isNotBlank(),
                    onClick = {
                        val text = linksDraft
                        showPasteLinks = false
                        handleRawImportText(text)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                SecondaryButton(
                    text = stringResource(R.string.cancel),
                    onClick = { showPasteLinks = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    val shownQuota = lastQuotaConfirm
    CandyConfirmDialog(
        show = pendingQuotaConfirm != null,
        title = stringResource(R.string.import_quota_warn_title),
        summary = shownQuota?.let { q ->
            if (q.remainingQuota != null) {
                stringResource(R.string.import_quota_warn_body_low_remaining, q.toFetchCount, q.remainingQuota)
            } else {
                stringResource(R.string.import_quota_warn_body, q.toFetchCount)
            }
        },
        onDismissRequest = { pendingQuotaConfirm = null },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton(
                text = stringResource(R.string.import_quota_warn_continue),
                onClick = {
                    val target = pendingQuotaConfirm
                    pendingQuotaConfirm = null
                    if (target != null) runExternalImport(target.parsed, target.toFetchCount)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            SecondaryButton(
                text = stringResource(R.string.cancel),
                onClick = { pendingQuotaConfirm = null },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    val shownProgress = lastProgress
    CandyDialog(
        show = importProgress != null,
        title = stringResource(R.string.import_progress_title),
        onDismissRequest = {
            importJob?.cancel()
            importProgress = null
        },
    ) {
        if (shownProgress != null) {
            val (done, total) = shownProgress
            val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            val importMotion = io.candy.tick.ui.common.rememberMotionEnabled()
            val animatedFraction by animateFloatAsState(
                targetValue = fraction,
                animationSpec = if (importMotion) {
                    tween(Motion.PROGRESS, easing = androidx.compose.animation.core.LinearEasing)
                } else androidx.compose.animation.core.snap(),
                label = "importProgressBar",
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.import_progress_count, done, total),
                    style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                )
                val importBarFgAlpha = (animatedFraction / 0.005f).coerceIn(0f, 1f)
                top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
                    progress = { animatedFraction.coerceIn(0f, 1f) },
                    colors = top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = MiuixTheme.colorScheme.primary.copy(alpha = importBarFgAlpha),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                SecondaryButton(
                    text = stringResource(R.string.cancel),
                    onClick = {
                        importJob?.cancel()
                        importProgress = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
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
                io.candy.tick.ui.detail.clearDetailHistoryCache()
            },
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val links = io.candy.tick.ui.common.rememberExternalUriHandler()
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
        onRemoveToken = vm::removeToken,
        onRefreshRateLimit = { force, onFailed -> vm.refreshRateLimit(force = force, onFailed = onFailed) },
        onOpenHelp = { links.openUri("https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens") },
        onDismiss = {
            onDismiss()
            vm.resetTokenDraft()
        },
    )
}

/**
 * 全局原地翻译配置浮层：挂在根 Scaffold 内，供详情页「更多」直接唤起，
 * 配完密钥后留在当前 README/更新日志上下文并自动解锁顶栏翻译按钮。
 */
@Composable
fun GlobalTranslationSheet(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = context.applicationContext as io.candy.tick.CandyTickApp
    val vm: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(key = "globalTranslationSheet") {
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
                io.candy.tick.ui.detail.clearDetailHistoryCache()
            },
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val hasKey by app.container.translator.isConfigured.collectAsStateWithLifecycle()
    TranslationSettingsSheet(
        show = show,
        config = state.settings.translationConfig,
        hasKey = hasKey,
        onReadApiKey = vm::readTranslationApiKey,
        onFetchBalance = vm::fetchTranslationBalance,
        onVerifyAndSave = vm::verifyAndSaveTranslation,
        onRemoveKey = vm::removeTranslationKey,
        onDismiss = onDismiss,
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
    onRemoveToken: () -> Unit,
    onRefreshRateLimit: (force: Boolean, onFailed: (() -> Unit)?) -> Unit,
    onOpenHelp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val networkErrorMsg = stringResource(R.string.token_network_error)
    val feedback = rememberFeedbackController()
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
    val extraFontScale = (androidx.compose.ui.platform.LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)
    // show 直通（勿用 if 包裹）：退场动画依赖组件持续组合；全应用弹窗动效统一
    // contentHorizontalPadding = 8.dp 配合内层 8.dp 边距，使底部 LinkText(alignInk = true) 的 ±8dp 负偏移按压墨迹不被 verticalScroll 裁切
    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = stringResource(R.string.settings_token_row),
        onDismissRequest = { onDismiss() },
        toastClearance = 56.dp + (20.dp * extraFontScale),
        contentHorizontalPadding = 8.dp,
    ) {
        val hasSavedToken = !state.settings.githubToken.isNullOrBlank()
        val isUnchanged = hasSavedToken &&
            state.tokenInput.trim() == state.settings.githubToken.trim()
        val tokenSettled = state.tokenTest == SettingsViewModel.TokenTest.VALID ||
            state.tokenTest == SettingsViewModel.TokenTest.REMOVED
        val testing = state.tokenTest == SettingsViewModel.TokenTest.TESTING
        val removing = state.tokenTest == SettingsViewModel.TokenTest.REMOVING
        val busy = testing || removing
        val canVerifyAndSave = !busy && state.tokenInput.isNotBlank() && (!isUnchanged || state.tokenRejected)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.7f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
        ) {
            // 账号与 API 额度卡：未填展示匿名额度，已填展示 @用户名 + 认证额度，免费接口实时刷新
            TokenRateLimitCard(
                username = state.settings.githubUsername,
                hasToken = hasSavedToken,
                tokenRejected = state.tokenRejected,
                rateLimit = state.rateLimit,
                loading = state.rateLimitLoading,
                onRefresh = {
                    onRefreshRateLimit(true) {
                        feedback.showMessage(networkErrorMsg, isError = true)
                    }
                },
            )
            // 说明贴近下方输入框（上宽 12dp、下紧 8dp），默认自然折行避免 LineBreak.Heading 拆词
            Text(
                text = stringResource(R.string.settings_token_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onBackgroundVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
            )
            // 输入框：单行密码式，提供一键清空 + 显隐切换，键盘「完成」直接触发验证保存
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
                        if (canVerifyAndSave) {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            onSaveAndTest()
                        }
                    },
                ),
                trailingIcon = {
                    TextFieldActionRow(
                        showClear = state.tokenInput.isNotEmpty(),
                        onClear = io.candy.tick.ui.common.clearTextFieldAction(tokenFocus) {
                            onTokenInput("")
                        },
                        trailingIcon = if (tokenVisible) R.drawable.ic_hide else R.drawable.ic_show,
                        trailingActionLabel = if (tokenVisible) R.string.token_hide else R.string.token_show,
                        onTrailingClick = onToggleVisible,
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
            // 满宽主按钮：未改动时禁用避免误导；验证或移除成功后原地切「完成」一键关闭，重新编辑输入框自动复位
            Column(modifier = Modifier.padding(top = 12.dp)) {
                io.candy.tick.ui.common.CandyExpandableVisibility(
                    visible = tokenStatus != null,
                    motionEnabled = motionEnabled,
                    label = "tokenStatusVisibility",
                ) {
                    var lastStatus by remember { mutableStateOf(tokenStatus) }
                    if (tokenStatus != null) lastStatus = tokenStatus
                    lastStatus?.let { (isValid, resId) ->
                        Column(modifier = Modifier.padding(bottom = 10.dp)) {
                            if (isValid) {
                                io.candy.tick.ui.common.InlineSuccessRow(message = stringResource(resId))
                            } else {
                                InlineErrorRow(message = stringResource(resId), onRetry = null)
                            }
                        }
                    }
                }
                PrimaryButton(
                    text = stringResource(
                        if (tokenSettled) R.string.done else R.string.settings_token_test,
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
                    enabled = tokenSettled || canVerifyAndSave,
                    busyText = if (testing) {
                        stringResource(R.string.settings_token_verifying)
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    io.candy.tick.ui.common.LinkText(
                        text = stringResource(R.string.token_help_link),
                        onClick = onOpenHelp,
                        showIcon = true,
                        // 图标与弹层内的说明、输入框、按钮左缘对齐
                        alignInk = true,
                    )
                    if (hasSavedToken && !tokenSettled) {
                        io.candy.tick.ui.common.LinkText(
                            text = stringResource(R.string.remove_token),
                            onClick = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                onRemoveToken()
                            },
                            enabled = !busy,
                            contentColor = semantic.error,
                            alignInk = true,
                            alignment = Alignment.CenterEnd,
                        )
                    }
                }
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
    val identityLabel = when {
        tokenRejected -> stringResource(R.string.token_quota_rejected_mode)
        hasToken && !username.isNullOrBlank() -> "@$username"
        hasToken -> stringResource(R.string.token_quota_auth_mode)
        else -> stringResource(R.string.token_quota_anon_mode)
    }
    val identityColor = if (tokenRejected) semantic.error else scheme.onSurfaceContainer

    io.candy.tick.ui.common.SheetCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 顶部 0dp 抵消 48dp 刷新热区自带的 ~14dp 上下透明余量，与 bottom = 14dp 保持上下视觉对称
                .padding(start = 14.dp, end = 0.dp, top = 0.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
        val spinning = io.candy.tick.ui.common.rememberMinDwellBusy(loading)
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
                top.yukonga.miuix.kmp.basic.Badge(containerColor = dotColor)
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
                // 48dp 触控热区保留，按压反馈只画 32dp 圆形淡底（原生 IconButton 的按压矩形铺满 48dp，视觉过大）
                val refreshPress = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                val refreshPressed by refreshPress.collectIsPressedAsState()
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(
                            interactionSource = refreshPress,
                            indication = null,
                            enabled = !spinning,
                            role = Role.Button,
                            onClick = onRefresh,
                        )
                        // 48dp 热区全宽可点，内容区左让 4dp（剩 44dp 居中 16dp 图标），使图标右缘精确落在 14dp 与进度条对齐
                        .padding(start = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(
                                scheme.onSurfaceContainer.copy(alpha = if (refreshPressed) 0.10f else 0f),
                                androidx.compose.foundation.shape.CircleShape,
                            ),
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

        // 仅在「无数据 ↔ 有数据」之间做相变，绑定 rateLimit 作为 targetState 避免退场帧闪空；右侧 14dp 与左侧对称
        AnimatedContent(
            targetState = rateLimit,
            contentKey = { it != null },
            contentAlignment = Alignment.CenterStart,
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
        ) { info ->
            if (info != null) {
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
                    // 原生 lambda 版 LinearProgressIndicator（绘制期读值零重组）+ 6dp 清晰高度；0 额度时隐去左端圆帽
                    val quotaFgAlpha = (animatedFraction.value / 0.005f).coerceIn(0f, 1f)
                    top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
                        progress = { animatedFraction.value.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 6.dp,
                        colors = top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults.progressIndicatorColors(
                            foregroundColor = barColor.copy(alpha = quotaFgAlpha),
                            backgroundColor = scheme.onSurfaceContainer.copy(alpha = 0.16f),
                        ),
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
                        if (spinning) R.string.token_quota_loading else R.string.token_quota_unavailable,
                    ),
                    style = MiuixTheme.textStyles.footnote2,
                    color = scheme.onBackgroundVariant,
                )
            }
        }
    }
    }
}

private val HelpFaqEntries = listOf(
    R.string.faq_token_q to R.string.faq_token_a,
    R.string.faq_signature_q to R.string.faq_signature_a,
    R.string.faq_gestures_q to R.string.faq_gestures_a,
)

/** 轻量本地常见问题浮层：集中解答 GitHub 限流、APK 签名冲突与首页快捷手势，不强制外跳浏览器。 */
@Composable
internal fun HelpFaqSheet(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val dividerColor = io.candy.tick.ui.common.sheetDividerColor()
    io.candy.tick.ui.common.CandyDialog(
        show = show,
        title = stringResource(R.string.settings_help_faq),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.68f)
                .verticalScroll(rememberScrollState()),
        ) {
            io.candy.tick.ui.common.SheetCard {
                HelpFaqEntries.forEachIndexed { index, (qRes, aRes) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(qRes),
                            style = MiuixTheme.textStyles.headline2,
                            color = scheme.onSurface,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = stringResource(aRes),
                            style = MiuixTheme.textStyles.body2,
                            color = scheme.onBackgroundVariant,
                        )
                    }
                    if (index < HelpFaqEntries.lastIndex) {
                        top.yukonga.miuix.kmp.basic.HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = CandyStroke.Hairline,
                            color = dividerColor,
                        )
                    }
                }
            }
        }
    }
}
