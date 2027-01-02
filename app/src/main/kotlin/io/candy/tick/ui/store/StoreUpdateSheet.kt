package io.candy.tick.ui.store

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.ui.graphics.compositeOver
import top.yukonga.miuix.kmp.utils.pressable

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.download.SignatureVerdict
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.model.StoreSignatureRecord
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.ManualDownloadState
import io.candy.tick.data.store.ManualLookupResult
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDownloadFailure
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.ui.common.AppIconImage
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.DownloadProgress
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.LinkText
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SheetDestructiveAction
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.longPressCopy
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.util.CountFormat
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 固定尺寸应用图标槽：解码未完成前占稳空间显示柔和占位底，解码完成即展示真实图标，消除列表与浮层横向跳动。
 */
@Composable
internal fun StoreAppIconSlot(
    icon: ImageBitmap?,
    size: Dp,
    corner: Dp,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .size(size)
            .squircleSurface(color = scheme.surfaceContainerHigh, cornerRadius = corner),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            AppIconImage(bitmap = icon, size = size, corner = corner)
        }
    }
}

/**
 * 本机应用浮层共享头部（可更新浮层 / 已安装浮层 100% 对齐）：
 * 左侧 48dp 圆角应用图标（与全站主列表卡/详情头卡一致），右侧应用名称 + 等宽包名（均支持长按复制）。
 */
@Composable
internal fun StoreSheetAppHeader(
    icon: ImageBitmap?,
    displayName: String,
    packageName: String,
    onInspect: (() -> Unit)? = null,
) {
    val scheme = MiuixTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        StoreAppIconSlot(
            icon = icon,
            size = io.candy.tick.ui.common.AppIconSpec.CardSize,
            corner = io.candy.tick.ui.common.AppIconSpec.CardCorner,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = displayName,
                style = MiuixTheme.textStyles.title4,
                color = scheme.onSurfaceContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.longPressCopy(stringResource(R.string.copy_label_app_name), displayName),
            )
            Text(
                text = packageName,
                style = io.candy.tick.ui.theme.MonoTokenStyle,
                color = scheme.onSurfaceContainerVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.longPressCopy(stringResource(R.string.copy_label_package_name), packageName),
            )
        }
        if (onInspect != null) {
            val motion = rememberMotionEnabled()
            val pressSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val isGlassSheet = io.candy.tick.ui.common.isGlassSheetSurface()
            val isDark = io.candy.tick.ui.theme.LocalDarkTheme.current
            val pillBg = when {
                isGlassSheet -> io.candy.tick.ui.common.sheetCardColor()
                isDark -> scheme.onSurface.copy(alpha = 0.08f).compositeOver(scheme.surfaceContainerHighest)
                else -> scheme.secondary
            }
            val pillBorder = when {
                isGlassSheet -> io.candy.tick.ui.common.sheetCardBorderColor()
                isDark -> scheme.onSurface.copy(alpha = 0.14f)
                else -> scheme.outline
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(
                        interactionSource = pressSrc,
                        indication = null,
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClick = onInspect,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .then(
                            if (motion) {
                                Modifier.pressable(pressSrc, top.yukonga.miuix.kmp.utils.SinkFeedback())
                            } else Modifier,
                        )
                        .heightIn(min = 32.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(pillBg, androidx.compose.foundation.shape.CircleShape)
                        .border(CandyStroke.Hairline, pillBorder, androidx.compose.foundation.shape.CircleShape)
                        .indication(pressSrc, LocalIndication.current)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_inspect),
                        contentDescription = null,
                        tint = scheme.onSurfaceContainerVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.nav_inspect),
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * 浮层底部共享轻量化次级链接栏：常规屏居中单行细竖线分隔，窄屏/大字体自动优雅折行防截断。
 */
@Composable
internal fun StoreSheetLinkRow(
    actions: List<Pair<String, () -> Unit>>,
) {
    if (actions.isEmpty()) return
    val scheme = MiuixTheme.colorScheme
    val dark = io.candy.tick.ui.theme.LocalDarkTheme.current
    // 12dp 短竖线视觉面积远小于全宽横分隔线，采用 1dp 线宽 + 更高不透明度保证在深浅实底/玻璃上均清晰利落
    val tickColor = scheme.onSurface.copy(alpha = if (dark) 0.22f else 0.18f)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        actions.forEachIndexed { idx, (label, onClick) ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(width = 1.dp, height = 12.dp)
                        .background(tickColor, androidx.compose.foundation.shape.CircleShape),
                )
            }
            LinkText(
                text = label,
                onClick = onClick,
                alignment = Alignment.Center,
            )
        }
    }
}

@Composable
private fun PinSourceIconButton(
    pinned: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = io.candy.tick.ui.common.rememberMotionEnabled()
    val dur = if (motion) Motion.MICRO else 0
    val bg by animateColorAsState(
        targetValue = if (pinned) scheme.primaryContainer else scheme.primaryContainer.copy(alpha = 0f),
        animationSpec = tween(dur),
        label = "pinSourceBg",
    )
    val tint by animateColorAsState(
        targetValue = if (pinned) scheme.onPrimaryContainer else scheme.onSurfaceContainerVariant,
        animationSpec = tween(dur),
        label = "pinSourceTint",
    )
    val pressSrc = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(
                interactionSource = pressSrc,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                this.contentDescription = contentDescription
                this.selected = pinned
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .squircleSurface(color = bg, cornerRadius = CandyRadius.Inner)
                .indication(pressSrc, LocalIndication.current),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(if (pinned) R.drawable.ic_pin_fill else R.drawable.ic_pin),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun StoreInstalledAppActions(
    item: StoreUpdateRowItem,
    icon: ImageBitmap?,
    singleChecking: Boolean,
    checkingThisApp: Boolean,
    onCheckSingle: () -> Unit,
    onOpenInSystemMarket: () -> Unit,
    onUnskipVersion: () -> Unit,
    onDeleteDownloaded: () -> Unit,
    onOpenSystemInfo: () -> Unit,
    onExcludeApp: () -> Unit,
    onUnexcludeApp: () -> Unit,
    onInspectApp: (() -> Unit)? = null,
    onOpenManualDownload: (() -> Unit)? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val canDeleteDownloaded = item.downloadedBytes > 0L && item.task !is StoreTaskState.Downloading &&
        item.task !is StoreTaskState.Verifying && item.task !is StoreTaskState.Installing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.7f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StoreSheetAppHeader(icon, item.local.displayName, item.local.packageName, onInspect = onInspectApp)
        io.candy.tick.ui.common.SheetCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.store_current_version_label),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onBackgroundVariant,
                    )
                    Text(
                        item.local.versionName,
                        style = io.candy.tick.ui.theme.LabelStrongStyle.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .longPressCopy(stringResource(R.string.copy_label_version), item.local.versionName),
                    )
                }
                if (item.isExcluded) {
                    Text(
                        text = stringResource(R.string.store_excluded_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                    )
                } else if (item.isSkipped && item.skippedThrough != null) {
                    Text(
                        text = stringResource(R.string.store_skipped_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                    )
                }
            }
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            when {
                item.isExcluded -> {
                    PrimaryButton(
                        text = stringResource(R.string.store_unexclude_action),
                        onClick = onUnexcludeApp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item.isSkipped -> {
                    PrimaryButton(
                        text = stringResource(R.string.store_unskip_version),
                        onClick = onUnskipVersion,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PrimaryButton(
                            text = stringResource(R.string.store_action_check_single),
                            busyText = if (checkingThisApp) stringResource(R.string.store_checking_empty_title) else null,
                            leadingIcon = R.drawable.ic_refresh,
                            onClick = onCheckSingle,
                            enabled = !singleChecking && item.sourceChecks.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (item.sourceChecks.isNotEmpty() && onOpenManualDownload != null) {
                            SecondaryButton(
                                text = stringResource(R.string.store_manual_download),
                                leadingIcon = R.drawable.ic_download,
                                onClick = onOpenManualDownload,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            AnimatedDeleteDownloadedApkRow(
                visible = canDeleteDownloaded,
                bytes = item.downloadedBytes,
                onClick = onDeleteDownloaded,
            )
        }
        StoreSheetLinkRow(
            actions = buildList {
                add(stringResource(R.string.store_open_in_store) to onOpenInSystemMarket)
                add(stringResource(R.string.store_open_app_info) to onOpenSystemInfo)
                if (!item.isExcluded) {
                    add(stringResource(R.string.store_exclude_app) to onExcludeApp)
                }
            },
        )
    }
}

@Composable
private fun AnimatedDeleteDownloadedApkRow(
    visible: Boolean,
    bytes: Long,
    onClick: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    // 退场动画期间保留最后一次展示的体积，避免点击删除瞬间按钮硬消失或文案跳变
    var cachedBytes by remember { mutableLongStateOf(bytes) }
    androidx.compose.runtime.SideEffect {
        if (visible && bytes > 0L) cachedBytes = bytes
    }
    val displayBytes = if (visible) bytes else cachedBytes
    AnimatedVisibility(
        visible = visible,
        enter = if (motion) {
            expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
        } else EnterTransition.None,
        exit = if (motion) {
            shrinkVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeOut(tween(Motion.MICRO))
        } else ExitTransition.None,
        label = "deleteDownloadedApk",
    ) {
        Box(modifier = Modifier.padding(top = 12.dp)) {
            DeleteDownloadedApkButton(
                bytes = displayBytes,
                onClick = onClick,
            )
        }
    }
}

@Composable
internal fun DeleteDownloadedApkButton(
    bytes: Long,
    onClick: () -> Unit,
    label: String? = null,
) {
    val text = label ?: if (bytes > 0L) {
        stringResource(R.string.store_delete_apk_size, CountFormat.formatBytes(bytes))
    } else {
        stringResource(R.string.store_delete_apk)
    }
    SheetDestructiveAction(
        text = text,
        onClick = onClick,
        maxLines = 2,
        tabularNumbers = true,
    )
}

@Composable
internal fun StoreUpdateSheet(
    show: Boolean,
    item: StoreUpdateRowItem?,
    autoInstall: Boolean,
    pinnedStoreId: String?,
    signatures: Map<String, StoreSignatureRecord>,
    shouldPromptMetered: (Long) -> Boolean,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit = {},
    onDownload: (LocalInstalledApp, StoreReleaseInfo, Boolean) -> Unit,
    onCancelDownload: () -> Unit = {},
    onInstallReady: (String, StoreTaskState.ReadyToInstall) -> Unit,
    singleChecking: Boolean,
    checkingThisApp: Boolean,
    onCheckSingle: () -> Unit,
    onOpenSystemInfo: () -> Unit,
    onPinSource: (String?) -> Unit,
    onSkipVersion: (Long) -> Unit,
    onUnskipVersion: () -> Unit,
    onDeleteDownloaded: () -> Unit,
    onOpenInMarket: (String) -> Unit,
    onOpenInSystemMarket: () -> Unit = {},
    onExcludeApp: () -> Unit,
    onUnexcludeApp: () -> Unit = {},
    onClearSignature: (String) -> Unit = {},
    onInspectApp: (() -> Unit)? = null,
    manualDownloadStateFlow: kotlinx.coroutines.flow.StateFlow<ManualDownloadState>? = null,
    preserveManualDownload: Boolean = false,
    onLookupManualLatest: suspend (LocalInstalledApp, String) -> ManualLookupResult = { _, _ -> ManualLookupResult.NotFound },
    onStartManualDownload: (LocalInstalledApp, StoreReleaseInfo, Boolean) -> Boolean = { _, _, _ -> false },
    onInstallManualReady: (String) -> Unit = {},
    onCancelManualDownload: () -> Unit = {},
    onClearManualFailure: () -> Unit = {},
) {
    // 退场动画期间保留最后一次展示的应用与图标，防止下滑瞬间内容变空
    var cachedItem by remember { mutableStateOf(item) }
    androidx.compose.runtime.SideEffect {
        if (show && item != null) cachedItem = item
    }
    val current = if (show && item != null) item else cachedItem
    val displayIcon = io.candy.tick.ui.common.rememberAppIcon(current?.local?.packageName)

    val extraFontScale = (androidx.compose.ui.platform.LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)
    CandyDialog(
        show = show && current != null,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        // 主按钮下方还有 48dp StoreSheetLinkRow + 12dp 间距，并随系统字号放大按比例抬升
        toastClearance = 108.dp + (44.dp * extraFontScale),
    ) {
        if (current == null) return@CandyDialog
        val manualDownloadState = if (manualDownloadStateFlow != null) {
            manualDownloadStateFlow.collectAsStateWithLifecycle().value
        } else {
            ManualDownloadState.Idle
        }
        val candidates = remember(current.local.packageName, current.update?.candidates) {
            current.update?.candidates.orEmpty().sortedByDescending { it.versionCode }
        }
        var showManualPicker by remember(current.local.packageName) { mutableStateOf(false) }
        val sheetMotion = rememberMotionEnabled()
        androidx.compose.runtime.LaunchedEffect(show) {
            if (show) {
                showManualPicker = false
            } else {
                if (!preserveManualDownload &&
                    manualDownloadState.packageName == current.local.packageName &&
                    manualDownloadState !is ManualDownloadState.Idle &&
                    manualDownloadState !is ManualDownloadState.Installing
                ) {
                    onCancelManualDownload()
                }
            }
        }
        if (showManualPicker || candidates.isEmpty()) {
            AnimatedContent(
                targetState = showManualPicker,
                transitionSpec = {
                    if (!sheetMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val forward = targetState
                        val enterOffset = { fullWidth: Int -> if (forward) fullWidth / 12 else -fullWidth / 12 }
                        val exitOffset = { fullWidth: Int -> if (forward) -fullWidth / 12 else fullWidth / 12 }
                        (fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) +
                            slideInHorizontally(tween(Motion.PANEL, easing = Motion.Decelerate), initialOffsetX = enterOffset)) togetherWith
                            (fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) +
                                slideOutHorizontally(tween(Motion.PHASE, easing = Motion.Decelerate), targetOffsetX = exitOffset)) using
                            SizeTransform(clip = false) { _, _ -> tween(Motion.PANEL, easing = Motion.Decelerate) }
                    }
                },
                label = "installedSheetManualTransition",
            ) { inManual ->
                if (inManual) {
                    StoreManualDownloadView(
                        item = current,
                        signatures = signatures,
                        manualState = manualDownloadState,
                        shouldPromptMetered = shouldPromptMetered,
                        onBack = {
                            if (manualDownloadState.packageName == current.local.packageName &&
                                manualDownloadState !is ManualDownloadState.Idle &&
                                manualDownloadState !is ManualDownloadState.Installing
                            ) {
                                onCancelManualDownload()
                            }
                            showManualPicker = false
                        },
                        onLookupLatest = onLookupManualLatest,
                        onStartDownload = onStartManualDownload,
                        onInstallReady = onInstallManualReady,
                        onCancelDownload = onCancelManualDownload,
                        onClearFailure = onClearManualFailure,
                        onOpenInMarket = { storeId ->
                            onOpenInMarket(storeId)
                            onDismiss()
                        },
                    )
                } else {
                    StoreInstalledAppActions(
                        item = current,
                        icon = displayIcon,
                        singleChecking = singleChecking,
                        checkingThisApp = checkingThisApp,
                        onCheckSingle = onCheckSingle,
                        onOpenInSystemMarket = {
                            onOpenInSystemMarket()
                            onDismiss()
                        },
                        onUnskipVersion = {
                            onUnskipVersion()
                            onDismiss()
                        },
                        onDeleteDownloaded = onDeleteDownloaded,
                        onOpenSystemInfo = onOpenSystemInfo,
                        onExcludeApp = onExcludeApp,
                        onUnexcludeApp = {
                            onUnexcludeApp()
                            onDismiss()
                        },
                        onInspectApp = onInspectApp,
                        onOpenManualDownload = {
                            onClearManualFailure()
                            showManualPicker = true
                        },
                    )
                }
            }
            return@CandyDialog
        }
        fun resolveInitialStoreId(): String {
            val switchSource = (current.task as? StoreTaskState.Failed)?.reason == StoreDownloadFailure.SIGNATURE_MISMATCH
            val initial = if (switchSource) current.best else current.displayedRelease ?: current.best
            return initial?.storeId ?: candidates.firstOrNull()?.storeId.orEmpty()
        }
        var selectedStoreId by remember(current.local.packageName, current.best?.storeId) {
            mutableStateOf(resolveInitialStoreId())
        }
        val selected = candidates.firstOrNull { it.storeId == selectedStoreId } ?: current.best ?: candidates.first()
        val selectedIsSkipped = current.isVersionSkipped(selected.versionCode)
        val ready = (current.task as? StoreTaskState.ReadyToInstall)?.takeIf { it.matches(selected) }
        val needsReview = ready == null && !current.isConfirmed(selected)
        var askMeteredConfirm by remember(current.local.packageName, selected, ready) { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(show) {
            if (show) {
                selectedStoreId = resolveInitialStoreId()
                askMeteredConfirm = false
            }
        }
        val context = LocalContext.current
        val feedback = rememberFeedbackController()
        val resources = LocalResources.current
        val scheme = MiuixTheme.colorScheme
        val semantic = LocalCandySemanticColors.current
            val sizeText = if (selected.sizeBytes > 0L) CountFormat.formatBytes(selected.sizeBytes) else ""
        fun signatureOf(candidate: StoreReleaseInfo) = io.candy.tick.data.store.StoreUpdateChecker.validSignatureVerdict(
            signatures["${current.local.packageName}|${candidate.storeId}"],
            current.local.signatureSha256, candidate,
        )
        val selectedSig = signatureOf(selected)
        fun togglePin(storeId: String, storeName: String) {
            val isPinned = storeId == pinnedStoreId
            onPinSource(if (isPinned) null else storeId)
            feedback.showMessage(
                if (isPinned) resources.getString(R.string.store_unpin_source_toast)
                else resources.getString(R.string.store_pin_source_toast, storeName),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.72f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            // 1. 头部：应用图标 + 名称 + 包名 + 轻量化分析入口
            StoreSheetAppHeader(
                icon = displayIcon,
                displayName = current.local.displayName,
                packageName = current.local.packageName,
                onInspect = onInspectApp,
            )

            // 2. 核心版本 + 更新日志单卡
            val singleStoreName = if (candidates.size == 1) {
                StoreCatalog.descriptorOf(selected.storeId)?.let { stringResource(it.nameRes) } ?: selected.storeId
            } else ""
            val singlePinned = candidates.size == 1 && pinnedStoreId == selected.storeId
            val sheetMotion = io.candy.tick.ui.common.rememberMotionEnabled()
            io.candy.tick.ui.common.SheetCard(
                modifier = Modifier.animateContentSize(
                    animationSpec = if (sheetMotion) {
                        tween(Motion.PHASE, easing = Motion.Decelerate)
                    } else {
                        snap()
                    },
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = selected.versionName,
                                style = MiuixTheme.textStyles.footnote1.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = scheme.primaryVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .longPressCopy(stringResource(R.string.copy_label_version), selected.versionName),
                            )
                            if (sizeText.isNotEmpty()) {
                                Text(
                                    text = sizeText,
                                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.onBackgroundVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                        val currentLine = buildString {
                            append(stringResource(R.string.store_sheet_current_ver, current.local.versionName))
                            if (singleStoreName.isNotBlank()) {
                                append(" · ")
                                append(singleStoreName)
                                if (singlePinned) append(stringResource(R.string.store_pinned_suffix))
                            }
                            if (selectedIsSkipped) {
                                append(" · ")
                                append(stringResource(R.string.store_skipped_badge))
                            }
                        }
                        Text(
                            text = currentLine,
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.longPressCopy(stringResource(R.string.copy_label_version), current.local.versionName),
                        )
                    }
                    if (singlePinned) {
                        PinSourceIconButton(
                            pinned = true,
                            contentDescription = stringResource(R.string.store_use_automatic),
                            onClick = { togglePin(selected.storeId, singleStoreName) },
                        )
                    }
                }
                if (selected.changelog.isNotBlank()) {
                    top.yukonga.miuix.kmp.basic.HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        thickness = CandyStroke.Hairline,
                        color = sheetDividerColor(),
                    )
                    val trimmedChangelog = selected.changelog.trim()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .longPressCopy(stringResource(R.string.copy_label_changelog), trimmedChangelog)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                    ) {
                        Text(
                            text = trimmedChangelog,
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 3. 多渠道单选卡（仅 >= 2 源显示；固定来源收为选中行右侧图钉按钮）
            if (candidates.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.store_sheet_choose_source),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    io.candy.tick.ui.common.SheetCard(
                        modifier = Modifier.selectableGroup(),
                    ) {
                        candidates.forEachIndexed { idx, cand ->
                            if (idx > 0) {
                                top.yukonga.miuix.kmp.basic.HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    thickness = CandyStroke.Hairline,
                                    color = sheetDividerColor(),
                                )
                            }
                            val isSelected = cand.storeId == selected.storeId
                            val isPinned = cand.storeId == pinnedStoreId
                            val desc = StoreCatalog.descriptorOf(cand.storeId)
                            val storeName = desc?.let { stringResource(it.nameRes) } ?: cand.storeId
                            val sigRecord = signatureOf(cand)
                            val compatText = when (sigRecord) {
                                SignatureVerdict.MATCH -> stringResource(R.string.store_sig_compatible)
                                SignatureVerdict.DIFFERENT -> stringResource(R.string.store_sig_different_short)
                                else -> stringResource(R.string.store_sig_verify_after_download)
                            }
                            val candSize = if (cand.sizeBytes > 0L) CountFormat.formatBytes(cand.sizeBytes) + " · " else ""
                            val radioMotion = io.candy.tick.ui.common.rememberMotionEnabled()
                            val radioTitleColor by animateColorAsState(
                                targetValue = if (isSelected) scheme.primaryVariant else scheme.onSurfaceContainer,
                                animationSpec = if (radioMotion) tween(Motion.MICRO) else androidx.compose.animation.core.snap(),
                                label = "storeSourceRadioTitle",
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = isSelected,
                                        interactionSource = null,
                                        indication = LocalIndication.current,
                                        role = Role.RadioButton,
                                    ) {
                                        selectedStoreId = cand.storeId
                                    }
                                    .padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                                    .heightIn(min = 48.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$storeName · ${cand.versionName}",
                                        style = MiuixTheme.textStyles.body2.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = radioTitleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sourceStatus = if (current.isConfirmed(cand)) candSize + compatText
                                        else stringResource(R.string.store_pending_review) + " · " + compatText
                                    Text(
                                        text = sourceStatus,
                                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                        color = if (sigRecord == SignatureVerdict.DIFFERENT) semantic.error else scheme.onSurfaceContainerVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isSelected) {
                                    PinSourceIconButton(
                                        pinned = isPinned,
                                        contentDescription = stringResource(if (isPinned) R.string.store_use_automatic else R.string.store_pin_source),
                                        onClick = { togglePin(cand.storeId, storeName) },
                                    )
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                        contentDescription = null,
                                        tint = scheme.primaryVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (ready != null) {
                val app = context.applicationContext as io.candy.tick.CandyTickApp
                val readyApks by androidx.compose.runtime.produceState(
                    initialValue = emptyList(),
                    key1 = current.local.packageName,
                    key2 = ready.fileName,
                    key3 = ready.extraFileNames,
                ) {
                    value = app.container.storeDownloadHost.readyApkFiles(current.local.packageName, ready)
                }
                if (readyApks.isNotEmpty()) {
                    io.candy.tick.ui.common.PreInstallDiffCard(
                        packageName = current.local.packageName,
                        apkFiles = readyApks,
                        appInspector = app.container.appInspector,
                        inSheet = true,
                    )
                }
            }
            }

            val changedDownloadSize = (current.task as? StoreTaskState.Failed)?.let {
                it.reason == StoreDownloadFailure.METERED_CONFIRMATION && it.storeId == selected.storeId && it.versionCode == selected.versionCode
            } == true
            val sizeForConsent = selected.exactSizeBytes?.takeIf { it > 0 && !changedDownloadSize }
            val needsMeteredConsent = ready == null && shouldPromptMetered(sizeForConsent ?: 0L)
            val sheetMotion = rememberMotionEnabled()
            io.candy.tick.ui.common.CandyExpandableVisibility(
                visible = ready?.is32BitWarning == true,
                motionEnabled = sheetMotion,
                label = "storeSheet32BitWarning",
            ) {
                Text(text = stringResource(R.string.store_32bit_warning), style = MiuixTheme.textStyles.footnote1, color = semantic.warning)
            }
            io.candy.tick.ui.common.CandyExpandableVisibility(
                visible = askMeteredConfirm && !needsReview,
                motionEnabled = sheetMotion,
                label = "storeSheetMeteredConfirm",
            ) {
                val confirmText = if (sizeForConsent != null && sizeText.isNotBlank()) {
                    stringResource(R.string.store_metered_confirm, sizeText)
                } else {
                    stringResource(R.string.store_metered_confirm_unknown)
                }
                Text(
                    text = confirmText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = semantic.warning,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            // 4. 固定贴底的唯一主按钮 + 仅必要时的兜底条 + 底部 1 行轻量次级链接
            val isIncompatible = selectedSig == SignatureVerdict.DIFFERENT
            val isStoreRestricted = (current.task as? StoreTaskState.Failed)?.let {
                it.reason == StoreDownloadFailure.STORE_RESTRICTED &&
                    it.storeId == selected.storeId &&
                    it.versionCode == selected.versionCode
            } == true
            val canDeleteDownloaded = current.downloadedBytes > 0L &&
                current.task !is StoreTaskState.Downloading &&
                current.task !is StoreTaskState.Verifying &&
                current.task !is StoreTaskState.Installing
            val btnLabel = when {
                needsReview -> stringResource(R.string.store_action_recheck_single)
                isIncompatible -> stringResource(R.string.store_sig_different_short)
                ready != null -> stringResource(R.string.store_install_now)
                askMeteredConfirm -> stringResource(R.string.store_metered_continue)
                !autoInstall -> if (sizeText.isBlank()) stringResource(R.string.download_apk)
                    else stringResource(R.string.store_download_size, sizeText)
                sizeText.isNotBlank() -> stringResource(R.string.store_download_and_install_size, sizeText)
                else -> stringResource(R.string.store_download_and_install)
            }
            val btnIcon = when {
                needsReview -> R.drawable.ic_refresh
                isIncompatible -> null
                ready != null -> R.drawable.ic_package
                else -> R.drawable.ic_download
            }
            val activeDownload = (current.task as? StoreTaskState.Downloading)?.takeIf { it.storeId == selected.storeId }
            val activeVerifying = (current.task as? StoreTaskState.Verifying)?.takeIf { it.storeId == selected.storeId }
            val activeInstalling = (current.task as? StoreTaskState.Installing)?.takeIf { it.storeId == selected.storeId }
            val anyTaskBusy = current.task is StoreTaskState.Downloading ||
                current.task is StoreTaskState.Verifying ||
                current.task is StoreTaskState.Installing
            val sheetActionPhase = when {
                activeDownload != null || activeVerifying != null -> "progress"
                else -> "button"
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedContent(
                    targetState = Triple(sheetActionPhase, activeDownload, activeVerifying),
                    contentKey = { it.first },
                    transitionSpec = { downloadActionTransition(duration = if (sheetMotion) Motion.PHASE else 0, clip = true) },
                    modifier = Modifier.fillMaxWidth(),
                    label = "storeSheetPrimaryAction",
                ) { (phase, dl, verifying) ->
                    val currentPhase = phase == sheetActionPhase
                    when (phase) {
                        "progress" -> DownloadProgress(
                            progress = if (dl != null && !dl.resolving) dl.fraction else null,
                            bytesRead = dl?.bytesRead ?: 0L,
                            totalBytes = dl?.totalBytes?.takeIf { it > 0L } ?: selected.sizeBytes.coerceAtLeast(0L),
                            resolving = dl?.resolving == true,
                            verifying = verifying != null,
                            onCancel = { if (currentPhase) onCancelDownload() },
                            onSheet = true,
                        )

                        else -> PrimaryButton(
                            text = btnLabel,
                            busyText = when {
                                activeInstalling != null -> stringResource(R.string.store_installing)
                                needsReview && checkingThisApp -> stringResource(R.string.store_checking_empty_title)
                                else -> null
                            },
                            leadingIcon = btnIcon,
                            enabled = when {
                                anyTaskBusy -> false
                                needsReview -> !singleChecking
                                else -> !isIncompatible
                            },
                            onClick = {
                                if (!currentPhase) return@PrimaryButton
                                if (needsReview) {
                                    onCheckSingle()
                                } else if (ready != null) {
                                    onInstallReady(current.local.packageName, ready)
                                    onDismiss()
                                } else if (!askMeteredConfirm && needsMeteredConsent) {
                                    askMeteredConfirm = true
                                } else {
                                    onDownload(current.local, selected, askMeteredConfirm)
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (isStoreRestricted) {
                    val selectedStoreName = StoreCatalog.descriptorOf(selected.storeId)?.let { stringResource(it.nameRes) }
                        ?: selected.storeId
                    SecondaryButton(
                        text = stringResource(R.string.store_open_in_named_store, selectedStoreName),
                        onClick = {
                            onOpenInMarket(selected.storeId)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
                AnimatedDeleteDownloadedApkRow(
                    visible = canDeleteDownloaded,
                    bytes = current.downloadedBytes,
                    onClick = onDeleteDownloaded,
                )
            }

            val skipLabel = stringResource(if (selectedIsSkipped) R.string.store_unskip_version else R.string.store_skip_version)
            val skipAction: () -> Unit = {
                if (selectedIsSkipped) onUnskipVersion() else onSkipVersion(selected.versionCode)
                onDismiss()
            }
            val excludeAction: () -> Unit = {
                onExcludeApp()
                onDismiss()
            }
            val bottomActions = buildList {
                if (!isStoreRestricted) {
                    add(stringResource(R.string.store_open_in_store) to {
                        onOpenInSystemMarket()
                        onDismiss()
                    })
                }
                if (isIncompatible && !selectedIsSkipped) {
                    add(stringResource(R.string.store_reverify_signature) to {
                        onClearSignature(selected.storeId)
                    })
                } else {
                    add(skipLabel to skipAction)
                }
                add(stringResource(R.string.store_exclude_app) to excludeAction)
            }
            StoreSheetLinkRow(actions = bottomActions)
        }
    }
}

@Composable
private fun StoreManualDownloadView(
    item: StoreUpdateRowItem,
    signatures: Map<String, StoreSignatureRecord>,
    manualState: ManualDownloadState,
    shouldPromptMetered: (Long) -> Boolean,
    onBack: () -> Unit,
    onLookupLatest: suspend (LocalInstalledApp, String) -> ManualLookupResult,
    onStartDownload: (LocalInstalledApp, StoreReleaseInfo, Boolean) -> Boolean,
    onInstallReady: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onClearFailure: () -> Unit,
    onOpenInMarket: (String) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val feedback = rememberFeedbackController()
    val resources = LocalResources.current
    val eligibleStores = remember(item.local.packageName, item.sourceChecks) {
        item.sourceChecks.keys.toList()
    }
    var selectedStoreId by remember(item.local.packageName, eligibleStores) {
        mutableStateOf(eligibleStores.firstOrNull().orEmpty())
    }
    var retrySeq by remember { mutableStateOf(0) }
    val lookupCache = remember(item.local.packageName) {
        androidx.compose.runtime.mutableStateMapOf<String, ManualLookupResult>()
    }
    var lookupLoading by remember(selectedStoreId, retrySeq) {
        mutableStateOf(selectedStoreId !in lookupCache)
    }
    var lookupResult by remember(selectedStoreId, retrySeq) {
        mutableStateOf(lookupCache[selectedStoreId])
    }
    var askMeteredConfirm by remember(selectedStoreId, retrySeq) { mutableStateOf(false) }

    val activeForApp = manualState.takeIf { it.packageName == item.local.packageName && it.storeId == selectedStoreId }
    val activeBusy = activeForApp is ManualDownloadState.Downloading ||
        activeForApp is ManualDownloadState.Verifying ||
        activeForApp is ManualDownloadState.Installing

    androidx.compose.runtime.LaunchedEffect(item.local.packageName, selectedStoreId, retrySeq) {
        if (selectedStoreId.isBlank()) {
            lookupLoading = false
            lookupResult = ManualLookupResult.NotFound
            return@LaunchedEffect
        }
        val cached = lookupCache[selectedStoreId]
        if (cached != null) {
            lookupLoading = false
            lookupResult = cached
            return@LaunchedEffect
        }
        lookupLoading = true
        lookupResult = null
        val res = onLookupLatest(item.local, selectedStoreId)
        lookupCache[selectedStoreId] = res
        lookupResult = res
        lookupLoading = false
    }

    val selectedStoreName = StoreCatalog.descriptorOf(selectedStoreId)?.let { stringResource(it.nameRes) } ?: selectedStoreId
    val foundRelease = (lookupResult as? ManualLookupResult.Found)?.release
    val sigVerdict = remember(foundRelease, signatures, item.local.signatureSha256) {
        if (foundRelease == null) {
            SignatureVerdict.UNKNOWN
        } else {
            val cached = io.candy.tick.data.store.StoreUpdateChecker.validSignatureVerdict(
                signatures["${item.local.packageName}|${foundRelease.storeId}"],
                item.local.signatureSha256,
                foundRelease,
            )
            if (cached != SignatureVerdict.UNKNOWN) {
                cached
            } else if (item.local.signatureSha256.isNotBlank() && foundRelease.signerSha256s.size == 1) {
                io.candy.tick.data.download.ApkVerifier.compareSignatures(
                    item.local.signatureSha256.split('+').toSet(),
                    foundRelease.signerSha256s.toSet(),
                )
            } else {
                SignatureVerdict.UNKNOWN
            }
        }
    }
    val failedState = activeForApp as? ManualDownloadState.Failed
    val isIdentical = activeForApp is ManualDownloadState.Identical
    val isMeteredPrompt = failedState?.reason == StoreDownloadFailure.METERED_CONFIRMATION
    androidx.compose.runtime.LaunchedEffect(isMeteredPrompt) {
        if (isMeteredPrompt) askMeteredConfirm = true
    }
    val isRestricted = failedState?.reason == StoreDownloadFailure.STORE_RESTRICTED
    val isOlder = foundRelease != null && foundRelease.versionCode < item.local.versionCode
    val isSigMismatch = sigVerdict == SignatureVerdict.DIFFERENT ||
        failedState?.reason == StoreDownloadFailure.SIGNATURE_MISMATCH
    val isSameVersion = foundRelease != null && foundRelease.versionCode == item.local.versionCode
    val sizeText = foundRelease?.sizeBytes?.takeIf { it > 0L }?.let { CountFormat.formatBytes(it) }.orEmpty()
    val sizeForConsent = foundRelease?.exactSizeBytes?.takeIf { it > 0L } ?: 0L

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.72f),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Symmetric centered header aligned with CandyDialog title/summary rhythm
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(48.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                if (activeBusy) {
                                    feedback.showMessage(resources.getString(R.string.store_manual_cancelled))
                                }
                                onBack()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                        contentDescription = stringResource(R.string.back),
                        tint = scheme.onSurfaceContainer,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = 180f },
                    )
                }
                Text(
                    text = stringResource(R.string.store_manual_download),
                    style = MiuixTheme.textStyles.title3,
                    color = scheme.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 52.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                StoreAppIconSlot(
                    icon = io.candy.tick.ui.common.rememberAppIcon(item.local.packageName),
                    size = 20.dp,
                    corner = 6.dp,
                )
                Text(
                    text = "${item.local.displayName} · ${stringResource(R.string.store_sheet_current_ver, item.local.versionName)}",
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Store selector: single-store skips radio list
            if (eligibleStores.size > 1) {
                io.candy.tick.ui.common.SheetCard(
                    modifier = Modifier.selectableGroup(),
                ) {
                    eligibleStores.forEachIndexed { idx, storeId ->
                        if (idx > 0) {
                            top.yukonga.miuix.kmp.basic.HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = CandyStroke.Hairline,
                                color = sheetDividerColor(),
                            )
                        }
                        val isSelected = storeId == selectedStoreId
                        val storeName = StoreCatalog.descriptorOf(storeId)?.let { stringResource(it.nameRes) } ?: storeId
                        val titleColor by animateColorAsState(
                            targetValue = if (isSelected) scheme.primaryVariant else scheme.onSurfaceContainer,
                            animationSpec = if (motion) tween(Motion.MICRO) else snap(),
                            label = "manualStoreTitle",
                        )
                        val cachedEntry = lookupCache[storeId]
                        val cachedRelease = (cachedEntry as? ManualLookupResult.Found)?.release
                        val subText = when (cachedEntry) {
                            is ManualLookupResult.Found -> buildString {
                                append(cachedRelease!!.versionName)
                                append(" (")
                                append(cachedRelease.versionCode)
                                append(")")
                                if (cachedRelease.sizeBytes > 0L) {
                                    append(" · ")
                                    append(CountFormat.formatBytes(cachedRelease.sizeBytes))
                                }
                            }
                            is ManualLookupResult.NotFound -> stringResource(R.string.store_manual_not_found)
                            is ManualLookupResult.Failed -> stringResource(R.string.store_manual_query_failed)
                            null -> if (isSelected && lookupLoading) stringResource(R.string.store_manual_querying_short) else null
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = isSelected,
                                    enabled = !activeBusy,
                                    interactionSource = null,
                                    indication = LocalIndication.current,
                                    role = Role.RadioButton,
                                ) {
                                    if (storeId != selectedStoreId) {
                                        onClearFailure()
                                        selectedStoreId = storeId
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .heightIn(min = 42.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = storeName,
                                    style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                                    color = titleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (subText != null) {
                                    Text(
                                        text = subText,
                                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                        color = if (cachedEntry is ManualLookupResult.Failed) semantic.error else scheme.onSurfaceContainerVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                    contentDescription = null,
                                    tint = scheme.primaryVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                io.candy.tick.ui.common.SheetCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = selectedStoreName,
                            style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                            color = scheme.onSurfaceContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (sizeText.isNotEmpty() && !lookupLoading) {
                            Text(
                                text = sizeText,
                                style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                color = scheme.onBackgroundVariant,
                            )
                        }
                    }
                }
            }

            // Status / version comparison card
            val hasNonRestrictedFailure = failedState != null && !isRestricted && !isSigMismatch && !isMeteredPrompt
            val targetStatusBg = when {
                lookupLoading -> scheme.surfaceContainerHigh
                isSigMismatch || hasNonRestrictedFailure || lookupResult is ManualLookupResult.Failed -> semantic.errorContainer
                isOlder || isRestricted -> semantic.warningContainer
                foundRelease != null && !isSameVersion -> semantic.infoContainer
                else -> scheme.surfaceContainerHigh
            }
            val targetStatusFg = when {
                lookupLoading -> scheme.onSurfaceContainerVariant
                isSigMismatch || hasNonRestrictedFailure || lookupResult is ManualLookupResult.Failed -> semantic.error
                isOlder || isRestricted -> semantic.warning
                foundRelease != null && !isSameVersion -> semantic.info
                else -> scheme.onSurfaceContainerVariant
            }
            val statusBg by animateColorAsState(
                targetValue = targetStatusBg,
                animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
                label = "manualStatusBg",
            )
            val statusFg by animateColorAsState(
                targetValue = targetStatusFg,
                animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
                label = "manualStatusFg",
            )
            val statusContent = when {
                lookupLoading -> ManualStatusContent(
                    key = "loading:$selectedStoreId",
                    singleLine = stringResource(R.string.store_manual_querying, selectedStoreName),
                )
                lookupResult is ManualLookupResult.Failed -> ManualStatusContent(
                    key = "failed:$selectedStoreId",
                    singleLine = stringResource(R.string.store_manual_query_failed),
                )
                lookupResult is ManualLookupResult.NotFound || foundRelease == null -> ManualStatusContent(
                    key = "notfound:$selectedStoreId",
                    singleLine = stringResource(R.string.store_manual_not_found_desc),
                )
                else -> ManualStatusContent(
                    key = when {
                        isIdentical -> "identical:$selectedStoreId:${foundRelease.versionCode}"
                        isRestricted -> "restricted:$selectedStoreId:${foundRelease.versionCode}"
                        isSigMismatch -> "sigdiff:$selectedStoreId:${foundRelease.versionCode}"
                        hasNonRestrictedFailure -> "dlfail:$selectedStoreId:${failedState.reason}"
                        isOlder -> "older:$selectedStoreId:${foundRelease.versionCode}"
                        isSameVersion -> "same:$selectedStoreId:${foundRelease.versionCode}:$sigVerdict"
                        else -> "newer:$selectedStoreId:${foundRelease.versionCode}:$sigVerdict"
                    },
                    versionLine = "${item.local.versionName} (${item.local.versionCode}) → ${foundRelease.versionName} (${foundRelease.versionCode})",
                    badge = when {
                        isIdentical -> stringResource(R.string.store_coverage_tag_same)
                        isRestricted -> stringResource(R.string.store_manual_tag_restricted)
                        isSigMismatch -> stringResource(R.string.store_manual_tag_sig_mismatch)
                        isOlder -> stringResource(R.string.store_manual_tag_older)
                        isSameVersion -> stringResource(R.string.store_current_version_label)
                        else -> stringResource(R.string.store_manual_tag_newer)
                    },
                    note = when {
                        isIdentical -> stringResource(R.string.store_manual_identical_desc)
                        isRestricted -> stringResource(R.string.store_manual_restricted_desc)
                        isSigMismatch -> stringResource(R.string.store_manual_sig_mismatch_desc)
                        failedState?.reason == StoreDownloadFailure.VERIFY_HASH -> stringResource(R.string.store_err_verify_hash)
                        failedState?.reason == StoreDownloadFailure.VERIFY_ARCHIVE -> stringResource(R.string.store_err_verify_archive)
                        failedState?.reason == StoreDownloadFailure.INSTALL_FAILED -> stringResource(R.string.store_err_install_failed)
                        failedState?.reason == StoreDownloadFailure.BUNDLE_INSTALLER_REQUIRED -> stringResource(R.string.bundle_installer_required)
                        failedState?.reason == StoreDownloadFailure.NETWORK -> stringResource(R.string.store_manual_query_failed)
                        isOlder -> stringResource(R.string.store_manual_older_desc)
                        sigVerdict == SignatureVerdict.MATCH -> stringResource(R.string.store_manual_sig_match_desc)
                        else -> stringResource(R.string.store_sig_verify_after_download)
                    },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .squircleSurface(color = statusBg, cornerRadius = CandyRadius.Inner)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                AnimatedContent(
                    targetState = statusContent,
                    contentKey = { it.key },
                    transitionSpec = {
                        if (!motion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            fadeIn(tween(Motion.PHASE, easing = Motion.Decelerate)) togetherWith
                                fadeOut(tween(Motion.PRESS, easing = Motion.Decelerate)) using
                                SizeTransform(clip = false) { _, _ -> tween(Motion.PHASE, easing = Motion.Decelerate) }
                        }
                    },
                    label = "manualStatusContent",
                ) { content ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    ) {
                        if (content.singleLine != null) {
                            Text(
                                text = content.singleLine,
                                style = MiuixTheme.textStyles.footnote1,
                                color = statusFg,
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = content.versionLine.orEmpty(),
                                    style = MiuixTheme.textStyles.footnote1.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = statusFg,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = content.badge.orEmpty(),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = statusFg,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                            Text(
                                text = content.note.orEmpty(),
                                style = MiuixTheme.textStyles.footnote1,
                                color = statusFg,
                            )
                        }
                    }
                }
            }

            val readyInScroll = activeForApp as? ManualDownloadState.Ready
            if (readyInScroll != null && readyInScroll.files.isNotEmpty()) {
                val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as io.candy.tick.CandyTickApp
                io.candy.tick.ui.common.PreInstallDiffCard(
                    packageName = item.local.packageName,
                    apkFiles = readyInScroll.files,
                    appInspector = app.container.appInspector,
                    inSheet = true,
                )
            }
        }

        io.candy.tick.ui.common.CandyExpandableVisibility(
            visible = askMeteredConfirm && !lookupLoading && foundRelease != null,
            motionEnabled = motion,
            label = "manualMeteredConfirm",
        ) {
            val confirmText = if (sizeForConsent > 0L && sizeText.isNotBlank()) {
                stringResource(R.string.store_metered_confirm, sizeText)
            } else {
                stringResource(R.string.store_metered_confirm_unknown)
            }
            Text(
                text = confirmText,
                style = MiuixTheme.textStyles.footnote1,
                color = semantic.warning,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        val activeDl = activeForApp as? ManualDownloadState.Downloading
        val activeVerify = activeForApp as? ManualDownloadState.Verifying
        val activeReady = activeForApp as? ManualDownloadState.Ready
        val activeInstalling = activeForApp as? ManualDownloadState.Installing
        val actionPhase = when {
            activeDl != null || activeVerify != null -> "progress"
            isRestricted -> "restricted"
            else -> "button"
        }

        AnimatedContent(
            targetState = Triple(actionPhase, activeDl, activeVerify),
            contentKey = { it.first },
            transitionSpec = { downloadActionTransition(duration = if (motion) Motion.PHASE else 0, clip = true) },
            modifier = Modifier.fillMaxWidth(),
            label = "manualSheetPrimaryAction",
        ) { (phase, dl, verifying) ->
            when (phase) {
                "progress" -> DownloadProgress(
                    progress = if (dl != null && !dl.resolving) dl.fraction else null,
                    bytesRead = dl?.bytesRead ?: 0L,
                    totalBytes = dl?.totalBytes?.takeIf { it > 0L } ?: (foundRelease?.sizeBytes ?: 0L),
                    resolving = dl?.resolving == true,
                    verifying = verifying != null,
                    onCancel = {
                        if (phase != actionPhase) return@DownloadProgress
                        onCancelDownload()
                        feedback.showMessage(resources.getString(R.string.store_manual_cancelled))
                    },
                    onSheet = true,
                )
                "restricted" -> SecondaryButton(
                    text = stringResource(R.string.store_open_in_named_store, selectedStoreName),
                    onClick = {
                        if (phase != actionPhase) return@SecondaryButton
                        onOpenInMarket(selectedStoreId)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                else -> {
                    val isError = !lookupLoading && lookupResult is ManualLookupResult.Failed
                    val isNotFound = !lookupLoading && (lookupResult is ManualLookupResult.NotFound || foundRelease == null)
                    val btnText = when {
                        lookupLoading -> stringResource(R.string.store_manual_querying_short)
                        activeReady != null -> stringResource(R.string.store_install_now)
                        isIdentical -> stringResource(R.string.store_manual_no_need_install)
                        isError -> stringResource(R.string.retry)
                        isOlder || isSigMismatch -> stringResource(R.string.store_manual_cannot_install)
                        isNotFound -> stringResource(R.string.store_manual_not_found)
                        askMeteredConfirm -> stringResource(R.string.store_metered_continue)
                        sizeText.isNotBlank() -> stringResource(R.string.store_download_and_install_size, sizeText)
                        else -> stringResource(R.string.store_download_and_install)
                    }
                    val btnEnabled = when {
                        lookupLoading || activeInstalling != null || isIdentical -> false
                        isError || activeReady != null -> true
                        isOlder || isSigMismatch || isNotFound -> false
                        else -> true
                    }
                    val btnIcon = when {
                        lookupLoading || isIdentical -> null
                        activeReady != null -> R.drawable.ic_package
                        isError -> R.drawable.ic_refresh
                        isOlder || isSigMismatch || isNotFound -> null
                        else -> R.drawable.ic_download
                    }
                    PrimaryButton(
                        text = btnText,
                        busyText = if (activeInstalling != null) stringResource(R.string.store_installing) else null,
                        leadingIcon = btnIcon,
                        enabled = btnEnabled,
                        onClick = {
                            if (phase != actionPhase) return@PrimaryButton
                            when {
                                activeReady != null -> onInstallReady(item.local.packageName)
                                isError -> {
                                    lookupCache.remove(selectedStoreId)
                                    onClearFailure()
                                    retrySeq++
                                }
                                foundRelease != null -> {
                                    if (!askMeteredConfirm && shouldPromptMetered(sizeForConsent)) {
                                        askMeteredConfirm = true
                                    } else {
                                        val confirmed = askMeteredConfirm
                                        askMeteredConfirm = false
                                        onStartDownload(item.local, foundRelease, confirmed).let { }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private data class ManualStatusContent(
    val key: String,
    val singleLine: String? = null,
    val versionLine: String? = null,
    val badge: String? = null,
    val note: String? = null,
)
