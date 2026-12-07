package io.candy.tick.ui.settings

import io.candy.tick.util.runQuietly
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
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
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ── 设置页弹窗与自身更新操作块（自 SettingsScreen 拆出）──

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
        val motionEnabled = rememberMotionEnabled()
        val hasCache = !state.scanning && state.totalBytes > 0L
        val neutralBadgeBg = scheme.surfaceContainerHigh
        val badgeBg by androidx.compose.animation.animateColorAsState(
            targetValue = if (hasCache) scheme.primaryContainer else neutralBadgeBg,
            animationSpec = tween(if (motionEnabled) Motion.PHASE else 0),
            label = "cacheSummaryBadgeBg",
        )
        val badgeTint by androidx.compose.animation.animateColorAsState(
            targetValue = if (hasCache) scheme.onPrimaryContainer else scheme.onSurfaceContainerVariant,
            animationSpec = tween(if (motionEnabled) Motion.PHASE else 0),
            label = "cacheSummaryBadgeTint",
        )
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
                    .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetDividerColor(), cardShape),
            ) {
                CacheCategoryRow(
                    iconRes = R.drawable.ic_package,
                    title = stringResource(R.string.settings_cache_apk),
                    subtitle = stringResource(R.string.settings_cache_apk_note),
                    bytes = state.apkBytes,
                    scanning = state.scanning,
                    badgeBg = badgeBg,
                    badgeTint = badgeTint,
                    neutralBadgeBg = neutralBadgeBg,
                )
                io.candy.tick.ui.common.SectionDivider()
                CacheCategoryRow(
                    iconRes = R.drawable.ic_file,
                    title = stringResource(R.string.settings_cache_other),
                    subtitle = stringResource(R.string.settings_cache_other_note),
                    bytes = state.otherBytes,
                    scanning = state.scanning,
                    badgeBg = badgeBg,
                    badgeTint = badgeTint,
                    neutralBadgeBg = neutralBadgeBg,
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
    badgeBg: androidx.compose.ui.graphics.Color,
    badgeTint: androidx.compose.ui.graphics.Color,
    neutralBadgeBg: androidx.compose.ui.graphics.Color,
) {
    val scheme = MiuixTheme.colorScheme
    val hasItems = !scanning && bytes > 0L
    val sizeText = when {
        scanning -> "—"
        bytes == 0L -> stringResource(R.string.settings_cache_none)
        else -> formatBytes(bytes)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (hasItems) badgeBg else neutralBadgeBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = if (hasItems) badgeTint else scheme.onSurfaceContainerVariant,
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
                color = scheme.onSurface,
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
        val motionEnabled = rememberMotionEnabled()
        AnimatedContent(
            targetState = sizeText to hasItems,
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = {
                if (motionEnabled) {
                    (
                        fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) togetherWith
                            fadeOut(tween(Motion.PRESS))
                        ).using(
                        SizeTransform(clip = false) { _, _ ->
                            tween(Motion.MICRO, easing = Motion.Decelerate)
                        },
                    )
                } else {
                    (androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None).using(
                        SizeTransform(clip = false) { _, _ -> androidx.compose.animation.core.snap() },
                    )
                }
            },
            label = "cacheCategorySize",
        ) { (shownText, shownHasItems) ->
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

/** 字节数格式化（util 单源，与下载进度/资产行共用） */
private fun formatBytes(bytes: Long): String = io.candy.tick.util.CountFormat.formatBytes(bytes)

/** 通用操作宫格浮层单项（导出 / 导入 / 崩溃日志共用） */
internal data class SheetActionItem(
    @DrawableRes val iconRes: Int,
    val title: String,
    val onClick: () -> Unit,
)

/**
 * 通用操作宫格浮层：统一承载 2~3 列极简动作卡 + 底部说明，预留可选 footerContent 槽位给次级操作。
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
        val spacing = if (actions.size >= 3) 8.dp else 10.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(spacing),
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                )
            }
            footerContent?.invoke(this)
        }
    }
}

/** 导出去向选择浮层（本地文件 / 剪贴板 / 分享）：三列极简卡片 + 底部格式说明 */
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

/** 导入来源选择浮层（本地文件 / 剪贴板）：两列极简卡片 + 底部格式说明，与导出浮层同源 */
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
            .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetDividerColor(), shape)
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
    val cardShape = RoundedCornerShape(CandyRadius.Card)
    val badgeShape = RoundedCornerShape(CandyRadius.Control)
    val cardBg = io.candy.tick.ui.common.sheetCardColor()
    val (press, pressColor) = io.candy.tick.ui.common.rememberRowPressTint(surface = cardBg)
    Column(
        modifier = modifier
            .clip(cardShape)
            .background(pressColor, cardShape)
            .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetDividerColor(), cardShape)
            .clickable(
                interactionSource = press,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 6.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(badgeShape)
                .background(scheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = title,
            style = MiuixTheme.textStyles.body2.copy(
                fontWeight = FontWeight.Medium,
                lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
            ),
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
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
                    SettingsViewModel.TokenTest.VALID,
                    SettingsViewModel.TokenTest.REMOVED,
                    -> tokenHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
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
                    enter = androidx.compose.animation.expandVertically(
                        animationSpec = tween(if (motionEnabled) Motion.PANEL else 0, easing = Motion.Decelerate),
                    ) + fadeIn(tween(if (motionEnabled) Motion.PANEL else 0)),
                    exit = androidx.compose.animation.shrinkVertically(
                        animationSpec = tween(if (motionEnabled) Motion.PHASE else 0),
                    ) + fadeOut(tween(if (motionEnabled) Motion.PHASE else 0)),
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
            .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetDividerColor(), shape)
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
                animationSpec = tween(if (motionEnabled) Motion.PHASE else 0),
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
                    style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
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
                if (motionEnabled) {
                    val spec = tween<Float>(Motion.PHASE)
                    (fadeIn(spec) togetherWith fadeOut(spec)).using(SizeTransform(clip = false))
                } else {
                    (androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None)
                        .using(SizeTransform(clip = false) { _, _ -> androidx.compose.animation.core.snap() })
                }
            },
            label = "tokenRateLimitBody",
        ) { hasData ->
            val info = rateLimit
            if (hasData && info != null) {
                val targetFraction = if (info.limit > 0) {
                    (info.remaining.toFloat() / info.limit.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val animatedFraction by animateFloatAsState(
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
                    animationSpec = tween(if (motionEnabled) Motion.PHASE else 0),
                    label = "rateLimitBarColor",
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 纯明度对比轨道（不依赖色相，色弱友好）+ 6dp 清晰高度
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(scheme.onSurfaceContainer.copy(alpha = 0.16f)),
                    ) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedFraction)
                                .fillMaxHeight()
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(barColor),
                        )
                    }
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
