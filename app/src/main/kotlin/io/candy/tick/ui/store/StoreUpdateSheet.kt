package io.candy.tick.ui.store

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreDownloadFailure
import io.candy.tick.data.store.StoreTaskState
import io.candy.tick.data.download.SignatureVerdict
import io.candy.tick.data.model.StoreSignatureRecord
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.ui.common.AppIconImage
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.LinkText
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.longPressCopy
import io.candy.tick.ui.common.relTimeString
import io.candy.tick.ui.common.rememberRowPressTint
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.theme.MonoTokenStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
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
            .clip(RoundedCornerShape(corner))
            .background(scheme.surfaceVariant.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            AppIconImage(bitmap = icon, size = size, corner = corner)
        }
    }
}

/**
 * 本机应用浮层共享头部（可更新浮层 / 已安装浮层 100% 对齐）：
 * 左侧 44dp 圆角应用图标，右侧应用名称 + 包名。
 */
@Composable
internal fun StoreSheetAppHeader(
    icon: ImageBitmap?,
    displayName: String,
    packageName: String,
) {
    val scheme = MiuixTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        StoreAppIconSlot(icon = icon, size = 44.dp, corner = 12.dp)
        Column(modifier = Modifier.weight(1f)) {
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
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.longPressCopy(stringResource(R.string.copy_label_package_name), packageName),
            )
        }
    }
}

/**
 * 本机应用浮层共享信息胶囊条（对齐全局 UpdateSheet 去线框柔和实色层）。
 */
@Composable
internal fun StoreSheetInfoBar(
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(sheetCardColor())
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        content = content,
    )
}

/**
 * 浮层底部共享轻量化次级链接行（与空态「导入订阅」同款 LinkText，居中并排、淡竖线分隔）。
 */
@Composable
internal fun StoreSheetLinkActions(
    leftText: String,
    onLeftClick: () -> Unit,
    rightText: String,
    onRightClick: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        LinkText(
            text = leftText,
            onClick = onLeftClick,
            alignment = Alignment.Center,
        )
        Box(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .width(1.dp)
                .height(12.dp)
                .background(sheetDividerColor()),
        )
        LinkText(
            text = rightText,
            onClick = onRightClick,
            alignment = Alignment.Center,
        )
    }
}

/**
 * 本机应用更新确认弹层（对齐全局 UpdateSheet 审美与动效）：
 * - `show` 直通 [CandySheet]（常驻组合树），关闭时播放完整液态玻璃退场动画；
 * - 去线框柔和实色层（sheetCardColor）、单行版本胶囊条、统一勾选态，避免粗描边和底部拥挤。
 */
@Composable
private fun StoreSourceResults(
    item: StoreUpdateRowItem,
    expanded: Boolean,
    onToggle: () -> Unit,
    signatureOf: (StoreReleaseInfo) -> SignatureVerdict = { SignatureVerdict.UNKNOWN },
) {
    val scheme = MiuixTheme.colorScheme
    val stateLabel = stringResource(if (expanded) R.string.store_source_results_expanded else R.string.store_source_results_collapsed)
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(sheetCardColor()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics { stateDescription = stateLabel }
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.store_source_results),
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurfaceContainer,
            )
            Icon(
                ImageVector.vectorResource(if (expanded) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = scheme.onSurfaceContainerVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        if (!expanded) return@Column
        if (item.sourceChecks.isEmpty()) {
            Text(
                stringResource(R.string.store_no_eligible_source),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
            )
        }
        item.sourceChecks.forEach { (id, result) ->
            val candidate = item.update?.candidates?.firstOrNull { it.storeId == id }
            val pending = result?.pending == true || candidate != null && !item.isConfirmed(candidate)
            val status = when {
                pending -> stringResource(R.string.store_pending_review)
                result?.confirmedAt == null -> stringResource(R.string.store_source_not_checked)
                result.versionCode == null -> stringResource(R.string.store_source_no_newer)
                else -> stringResource(R.string.store_source_found_version, candidate?.versionName ?: result.versionCode.toString())
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(sheetDividerColor()))
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val name = StoreCatalog.descriptorOf(id)?.let { stringResource(it.nameRes) } ?: id
                Text(name, style = MiuixTheme.textStyles.body2, color = scheme.onSurfaceContainer)
                Text(status, style = MiuixTheme.textStyles.footnote1, color = scheme.onSurfaceContainerVariant)
                result?.confirmedAt?.let {
                    Text(
                        stringResource(R.string.store_source_last_confirmed, relTimeString(it)),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                    )
                }
                candidate?.let {
                    val signature = signatureOf(it)
                    val label = when (signature) {
                        SignatureVerdict.MATCH -> R.string.store_sig_compatible
                        SignatureVerdict.DIFFERENT -> R.string.store_signature_incompatible_status
                        SignatureVerdict.UNKNOWN -> R.string.store_sig_verify_after_download
                    }
                    Text(
                        stringResource(label),
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (signature == SignatureVerdict.DIFFERENT) scheme.error else scheme.onSurfaceContainerVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreInstalledAppActions(
    item: StoreUpdateRowItem,
    icon: ImageBitmap?,
    resultsExpanded: Boolean,
    onToggleResults: () -> Unit,
    singleChecking: Boolean,
    checkingThisApp: Boolean,
    onCheckSingle: () -> Unit,
    openSystemMarketLabel: String,
    onOpenInSystemMarket: () -> Unit,
    onUnskipVersion: () -> Unit,
    onDeleteDownloaded: () -> Unit,
    onOpenSystemInfo: () -> Unit,
    onExcludeApp: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val canDeleteDownloaded = item.downloadedBytes > 0L && item.task !is StoreTaskState.Downloading &&
        item.task !is StoreTaskState.Verifying && item.task !is StoreTaskState.Installing
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StoreSheetAppHeader(icon, item.local.displayName, item.local.packageName)
        StoreSheetInfoBar {
            Text(
                stringResource(R.string.store_current_version_label),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onBackgroundVariant,
            )
            Text(
                item.local.versionName,
                style = MonoTokenStyle.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurfaceContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .longPressCopy(stringResource(R.string.copy_label_version), item.local.versionName),
            )
        }
        if (item.isSkipped && item.skippedThrough != null) {
            Text(
                text = stringResource(R.string.store_skipped_through_code, item.skippedThrough),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceContainerVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        StoreSourceResults(item, resultsExpanded, onToggleResults)
        PrimaryButton(
            text = stringResource(if (checkingThisApp) R.string.store_checking_empty_title else R.string.store_action_check_single),
            onClick = onCheckSingle,
            enabled = !singleChecking && item.sourceChecks.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        )
        SecondaryButton(
            text = openSystemMarketLabel,
            onClick = onOpenInSystemMarket,
            modifier = Modifier.fillMaxWidth(),
        )
        if (item.isSkipped) {
            SecondaryButton(
                text = stringResource(R.string.store_unskip_version),
                onClick = {
                    onUnskipVersion()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (canDeleteDownloaded) {
            DeleteDownloadedApkButton(bytes = item.downloadedBytes, onClick = onDeleteDownloaded)
        }
        StoreSheetLinkActions(
            leftText = stringResource(R.string.store_open_app_info),
            onLeftClick = onOpenSystemInfo,
            rightText = stringResource(R.string.store_exclude_app),
            onRightClick = onExcludeApp,
        )
    }
}

@Composable
internal fun DeleteDownloadedApkButton(
    bytes: Long,
    onClick: () -> Unit,
    label: String? = null,
) {
    val context = LocalContext.current
    val scheme = MiuixTheme.colorScheme
    val (press, pressColor) = rememberRowPressTint(surface = sheetCardColor())
    val text = label ?: if (bytes > 0L) {
        stringResource(R.string.store_delete_apk_size, Formatter.formatShortFileSize(context, bytes))
    } else {
        stringResource(R.string.store_delete_apk)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(pressColor)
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
            tint = scheme.error,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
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
    systemStoreId: String? = null,
    onOpenInSystemMarket: () -> Unit = {},
    onExcludeApp: () -> Unit,
) {
    // 退场动画期间保留最后一次展示的应用与图标，防止下滑瞬间内容变空
    var cachedItem by remember { mutableStateOf(item) }
    if (show && item != null) cachedItem = item
    val current = if (show && item != null) item else cachedItem
    val displayIcon = io.candy.tick.ui.common.rememberAppIcon(current?.local?.packageName)

    CandySheet(
        show = show && current != null,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        if (current == null) return@CandySheet
        val candidates = remember(current.local.packageName, current.update?.candidates) {
            current.update?.candidates.orEmpty().sortedByDescending { it.versionCode }
        }
        var resultsExpanded by remember(show, current.local.packageName) { mutableStateOf(false) }
        val systemStoreName = systemStoreId?.let { id ->
            StoreCatalog.descriptorOf(id)?.let { stringResource(it.nameRes) }
        }
        val openSystemMarketLabel = if (systemStoreName != null) {
            stringResource(R.string.store_open_in_named_store, systemStoreName)
        } else {
            stringResource(R.string.store_open_in_store)
        }
        if (candidates.isEmpty()) {
            StoreInstalledAppActions(
                item = current,
                icon = displayIcon,
                resultsExpanded = resultsExpanded,
                onToggleResults = { resultsExpanded = !resultsExpanded },
                singleChecking = singleChecking,
                checkingThisApp = checkingThisApp,
                onCheckSingle = onCheckSingle,
                openSystemMarketLabel = openSystemMarketLabel,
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
            )
            return@CandySheet
        }
        var selectedStoreId by remember(show, current.local.packageName, current.best?.storeId) {
            val switchSource = (current.task as? StoreTaskState.Failed)?.reason == StoreDownloadFailure.SIGNATURE_MISMATCH
            val initial = if (switchSource) current.best else current.displayedRelease ?: current.best
            mutableStateOf(initial?.storeId ?: candidates.firstOrNull()?.storeId.orEmpty())
        }
        val selected = candidates.firstOrNull { it.storeId == selectedStoreId } ?: current.best ?: candidates.first()
        val selectedIsSkipped = current.isVersionSkipped(selected.versionCode)
        val ready = (current.task as? StoreTaskState.ReadyToInstall)?.takeIf { it.matches(selected) }
        val needsReview = ready == null && !current.isConfirmed(selected)
        var askMeteredConfirm by remember(current.local.packageName, selected, ready, show) { mutableStateOf(false) }
        val context = LocalContext.current
        val scheme = MiuixTheme.colorScheme
        val sizeText = if (selected.sizeBytes > 0L) Formatter.formatShortFileSize(context, selected.sizeBytes) else ""
        fun signatureOf(candidate: StoreReleaseInfo) = io.candy.tick.data.store.StoreUpdateChecker.validSignatureVerdict(
            signatures["${current.local.packageName}|${candidate.storeId}"],
            current.local.signatureSha256, candidate,
        )
        val selectedSig = signatureOf(selected)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. 头部：应用图标 + 名称 + 包名（与已安装浮层共用组件）
            StoreSheetAppHeader(
                icon = displayIcon,
                displayName = current.local.displayName,
                packageName = current.local.packageName,
            )

            // 2. 统一信息卡：新版本号优先展示（不被长旧版本号截断）+ 当前版本/单源信息 + 可滚更新日志
            val singleStoreName = if (candidates.size == 1) {
                StoreCatalog.descriptorOf(selected.storeId)?.let { stringResource(it.nameRes) } ?: selected.storeId
            } else ""
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(sheetCardColor()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = selected.versionName,
                            style = MonoTokenStyle.copy(fontWeight = FontWeight.Bold),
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
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    val currentLine = stringResource(R.string.store_sheet_current_ver, current.local.versionName) +
                        if (singleStoreName.isNotBlank()) " · $singleStoreName" else ""
                    Text(
                        text = currentLine,
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.longPressCopy(stringResource(R.string.copy_label_version), current.local.versionName),
                    )
                }
                if (selected.changelog.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .height(1.dp)
                            .background(sheetDividerColor()),
                    )
                    val trimmedChangelog = selected.changelog.trim()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp)
                            .verticalScroll(rememberScrollState())
                            .longPressCopy(stringResource(R.string.copy_label_changelog), trimmedChangelog)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                    ) {
                        Text(
                            text = trimmedChangelog,
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurfaceContainerVariant,
                        )
                    }
                }
            }

            // 3. 多渠道切换卡片（仅 >= 2 个来源时展示，单源不额外多画框）
            if (candidates.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.store_sheet_choose_source),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(sheetCardColor()),
                    ) {
                        candidates.forEachIndexed { idx, cand ->
                            if (idx > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .height(1.dp)
                                        .background(sheetDividerColor()),
                                )
                            }
                            val isSelected = cand.storeId == selected.storeId
                            val desc = StoreCatalog.descriptorOf(cand.storeId)
                            val storeName = desc?.let { stringResource(it.nameRes) } ?: cand.storeId
                            val sigRecord = signatureOf(cand)
                            val compatText = when (sigRecord) {
                                SignatureVerdict.MATCH -> stringResource(R.string.store_sig_compatible)
                                SignatureVerdict.DIFFERENT -> stringResource(R.string.store_sig_different_short)
                                else -> stringResource(R.string.store_sig_verify_after_download)
                            }
                            val candSize = if (cand.sizeBytes > 0L) Formatter.formatShortFileSize(context, cand.sizeBytes) + " · " else ""
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.RadioButton) {
                                        selectedStoreId = cand.storeId
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$storeName · ${cand.versionName}",
                                        style = MiuixTheme.textStyles.body2.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (isSelected) scheme.primaryVariant else scheme.onSurfaceContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sourceStatus = if (current.isConfirmed(cand)) candSize + compatText
                                        else stringResource(R.string.store_pending_review) + " · " + compatText
                                    Text(
                                        text = sourceStatus,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = if (sigRecord == SignatureVerdict.DIFFERENT) scheme.error else scheme.onSurfaceContainerVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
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
                }
            }

            if (candidates.size > 1 || pinnedStoreId != null) {
                val isPinned = selected.storeId == pinnedStoreId
                io.candy.tick.ui.common.LinkText(
                    text = stringResource(if (isPinned) R.string.store_use_automatic else R.string.store_pin_source),
                    onClick = { onPinSource(if (isPinned) null else selected.storeId) },
                )
            }
            val changedDownloadSize = (current.task as? StoreTaskState.Failed)?.let {
                it.reason == StoreDownloadFailure.METERED_CONFIRMATION && it.storeId == selected.storeId && it.versionCode == selected.versionCode
            } == true
            val sizeForConsent = selected.exactSizeBytes?.takeIf { it > 0 && !changedDownloadSize }
            val needsMeteredConsent = ready == null && shouldPromptMetered(sizeForConsent ?: 0L)
            if (ready?.is32BitWarning == true) {
                Text(text = stringResource(R.string.store_32bit_warning), style = MiuixTheme.textStyles.footnote1, color = scheme.error)
            }
            if (askMeteredConfirm && !needsReview) {
                val confirmText = if (sizeForConsent != null && sizeText.isNotBlank()) {
                    stringResource(R.string.store_metered_confirm, sizeText)
                } else {
                    stringResource(R.string.store_metered_confirm_unknown)
                }
                Text(
                    text = confirmText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            // 4. 主按钮 + 轻量化次级链接（与空态「导入订阅」同款 LinkText）
            val isIncompatible = selectedSig == SignatureVerdict.DIFFERENT
            StoreSourceResults(
                current, resultsExpanded, onToggle = { resultsExpanded = !resultsExpanded },
                signatureOf = ::signatureOf,
            )
            if (resultsExpanded && !needsReview) {
                SecondaryButton(
                    text = stringResource(if (checkingThisApp) R.string.store_checking_empty_title else R.string.store_action_recheck_single),
                    onClick = onCheckSingle,
                    enabled = !singleChecking,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val btnLabel = when {
                needsReview -> stringResource(if (checkingThisApp) R.string.store_checking_empty_title else R.string.store_action_recheck_single)
                isIncompatible -> stringResource(R.string.store_sig_different_short)
                ready != null -> stringResource(R.string.store_install_now)
                askMeteredConfirm -> stringResource(R.string.store_metered_continue)
                !autoInstall -> if (sizeText.isBlank()) stringResource(R.string.download_apk)
                    else stringResource(R.string.store_download_size, sizeText)
                sizeText.isNotBlank() -> stringResource(R.string.store_download_and_install_size, sizeText)
                else -> stringResource(R.string.store_download_and_install)
            }
            PrimaryButton(
                text = btnLabel,
                enabled = if (needsReview) !singleChecking else !isIncompatible,
                onClick = {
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
            val isStoreRestricted = (current.task as? StoreTaskState.Failed)?.let {
                it.reason == StoreDownloadFailure.STORE_RESTRICTED &&
                    it.storeId == selected.storeId &&
                    it.versionCode == selected.versionCode
            } == true
            if (isStoreRestricted) {
                val selectedStoreName = StoreCatalog.descriptorOf(selected.storeId)?.let { stringResource(it.nameRes) }
                    ?: selected.storeId
                SecondaryButton(
                    text = stringResource(R.string.store_open_in_named_store, selectedStoreName),
                    onClick = {
                        onOpenInMarket(selected.storeId)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                SecondaryButton(
                    text = openSystemMarketLabel,
                    onClick = {
                        onOpenInSystemMarket()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val canDeleteDownloaded = current.downloadedBytes > 0L &&
                current.task !is StoreTaskState.Downloading &&
                current.task !is StoreTaskState.Verifying &&
                current.task !is StoreTaskState.Installing
            if (canDeleteDownloaded) {
                DeleteDownloadedApkButton(bytes = current.downloadedBytes, onClick = onDeleteDownloaded)
            }

            StoreSheetLinkActions(
                leftText = if (selectedIsSkipped) {
                    stringResource(R.string.store_unskip_version)
                } else {
                    stringResource(R.string.store_skip_version)
                },
                onLeftClick = {
                    if (selectedIsSkipped) {
                        onUnskipVersion()
                    } else {
                        onSkipVersion(selected.versionCode)
                    }
                    onDismiss()
                },
                rightText = stringResource(R.string.store_exclude_app),
                onRightClick = {
                    onExcludeApp()
                    onDismiss()
                },
            )
        }
    }
}
