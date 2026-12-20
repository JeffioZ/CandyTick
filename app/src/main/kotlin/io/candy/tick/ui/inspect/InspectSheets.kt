package io.candy.tick.ui.inspect

import androidx.compose.foundation.indication
import io.candy.tick.ui.common.compactTouchHeight

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.candy.tick.R
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.AppSortMode
import io.candy.tick.inspect.DiffItemRow
import io.candy.tick.inspect.DiffKind
import io.candy.tick.inspect.InspectPrefs
import io.candy.tick.inspect.SnapshotDiffItem
import io.candy.tick.inspect.SnapshotMeta
import io.candy.tick.inspect.engine.androidVersionNameForApi
import io.candy.tick.inspect.engine.formatBytes
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.CandySortSheet
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.OptionRow
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SheetCard
import io.candy.tick.ui.common.SheetDestructiveAction
import io.candy.tick.ui.common.SortSheetOption
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable

/**
 * Single-page 「高级菜单」 sheet for the 「应用」 tab.
 * 100% aligned with LibChecker:
 * - Live `Example` preview card with stable min-height (avoids sheet height jitter when toggling appearance pills)
 * - 5 Appearance pills: Target 版本 / Android 版本 / Min 版本 / Compile 版本 / 着色 ABI 标签
 * - 5 Filter pills: 系统应用 / 系统框架应用 / 叠加层 / 64 位应用 / 32 位应用
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppsAdvancedMenuSheet(
    show: Boolean,
    prefs: InspectPrefs,
    onUpdate: ((InspectPrefs) -> InspectPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    CandyDialog(
        show = show,
        title = stringResource(R.string.inspect_advanced_menu_title),
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        val motionEnabled = rememberMotionEnabled()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.72f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1:1 aligned live preview card matching InspectAppRowCard exactly
            SheetCard(cornerRadius = CandyRadius.Card) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp)
                        .then(if (motionEnabled) Modifier.animateContentSize(tween(Motion.MICRO)) else Modifier)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .squircleSurface(color = scheme.primaryContainer, cornerRadius = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_package),
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Example",
                                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                            )
                            AbiBadgeChip(abi = AbiCode.ARMV8, tinted = prefs.tintAbiLabel)
                        }
                        Text(
                            text = "this.is.an.example",
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onSurfaceContainerVariant,
                            maxLines = 1,
                        )
                        val metaParts = buildList {
                            add("2.5.0 (250)")
                            if (prefs.showTargetApi) {
                                add(
                                    if (prefs.showAndroidVersion) "Target ${androidVersionNameForApi(36)}"
                                    else "Target 36",
                                )
                            }
                            if (prefs.showMinApi) add("Min 29")
                            if (prefs.showCompileApi) add("Compile 36")
                            add("arm64-v8a")
                        }
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = scheme.onSurfaceContainerVariant.copy(alpha = 0.85f),
                            maxLines = 2,
                        )
                    }
                }
            }

            // Section 1: 应用列表外观（标题上宽下紧 + 轻量胶囊「重置外观」）
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SheetSectionHeader(
                    title = stringResource(R.string.inspect_section_appearance),
                    showReset = prefs.isAppearanceCustomized,
                    resetLabel = stringResource(R.string.inspect_reset_appearance),
                    motionEnabled = motionEnabled,
                    onReset = {
                        onUpdate {
                            it.copy(
                                showTargetApi = true,
                                showAndroidVersion = false,
                                showMinApi = false,
                                showCompileApi = false,
                                tintAbiLabel = false,
                            )
                        }
                    },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_opt_show_target),
                        selected = prefs.showTargetApi,
                        onClick = { onUpdate { it.copy(showTargetApi = !it.showTargetApi) } },
                    )
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_opt_show_android_ver),
                        selected = prefs.showAndroidVersion,
                        onClick = { onUpdate { it.copy(showAndroidVersion = !it.showAndroidVersion) } },
                    )
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_opt_show_min),
                        selected = prefs.showMinApi,
                        onClick = { onUpdate { it.copy(showMinApi = !it.showMinApi) } },
                    )
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_opt_show_compile),
                        selected = prefs.showCompileApi,
                        onClick = { onUpdate { it.copy(showCompileApi = !it.showCompileApi) } },
                    )
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_opt_tint_abi),
                        selected = prefs.tintAbiLabel,
                        onClick = { onUpdate { it.copy(tintAbiLabel = !it.tintAbiLabel) } },
                    )
                }
            }

            // Section 2: 筛选范围（标题上宽下紧 + 轻量胶囊「重置筛选」原地淡入）
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SheetSectionHeader(
                    title = stringResource(R.string.inspect_section_filters),
                    showReset = prefs.isFilterCustomized,
                    resetLabel = stringResource(R.string.inspect_reset_filters),
                    motionEnabled = motionEnabled,
                    onReset = {
                        onUpdate {
                            it.copy(
                                showSystemApps = true,
                                showSystemFrameworkApps = true,
                                showOverlays = true,
                                show64BitApps = true,
                                show32BitApps = true,
                            )
                        }
                    },
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SoftCapsuleChip(
                            text = stringResource(R.string.inspect_filter_system),
                            selected = prefs.showSystemApps,
                            onClick = { onUpdate { it.copy(showSystemApps = !it.showSystemApps) } },
                        )
                        SoftCapsuleChip(
                            text = stringResource(R.string.inspect_filter_framework),
                            selected = prefs.showSystemFrameworkApps,
                            onClick = { onUpdate { it.copy(showSystemFrameworkApps = !it.showSystemFrameworkApps) } },
                        )
                        SoftCapsuleChip(
                            text = stringResource(R.string.inspect_filter_overlays),
                            selected = prefs.showOverlays,
                            onClick = { onUpdate { it.copy(showOverlays = !it.showOverlays) } },
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SoftCapsuleChip(
                            text = stringResource(R.string.inspect_filter_64bit),
                            selected = prefs.show64BitApps,
                            onClick = { onUpdate { it.copy(show64BitApps = !it.show64BitApps) } },
                        )
                        SoftCapsuleChip(
                            text = stringResource(R.string.inspect_filter_32bit),
                            selected = prefs.show32BitApps,
                            onClick = { onUpdate { it.copy(show32BitApps = !it.show32BitApps) } },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 5-mode Sort sheet reusing CandyTick's unified `CandySortSheet`.
 */
@Composable
internal fun AppsSortSheet(
    show: Boolean,
    prefs: InspectPrefs,
    onSelect: (AppSortMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(
        SortSheetOption(
            value = AppSortMode.NAME,
            title = stringResource(R.string.inspect_sort_name_title),
            summary = stringResource(
                if (if (prefs.sortMode == AppSortMode.NAME) prefs.sortAscending else AppSortMode.NAME.defaultAscending) {
                    R.string.inspect_sort_name_az
                } else {
                    R.string.inspect_sort_name_za
                },
            ),
            ascending = if (prefs.sortMode == AppSortMode.NAME) prefs.sortAscending else AppSortMode.NAME.defaultAscending,
        ),
        SortSheetOption(
            value = AppSortMode.UPDATE_TIME,
            title = stringResource(R.string.inspect_sort_update_title),
            summary = stringResource(
                if (if (prefs.sortMode == AppSortMode.UPDATE_TIME) prefs.sortAscending else AppSortMode.UPDATE_TIME.defaultAscending) {
                    R.string.inspect_sort_update_oldest
                } else {
                    R.string.inspect_sort_update_newest
                },
            ),
            ascending = if (prefs.sortMode == AppSortMode.UPDATE_TIME) prefs.sortAscending else AppSortMode.UPDATE_TIME.defaultAscending,
        ),
        SortSheetOption(
            value = AppSortMode.TARGET_API,
            title = stringResource(R.string.inspect_sort_target_title),
            summary = stringResource(
                if (if (prefs.sortMode == AppSortMode.TARGET_API) prefs.sortAscending else AppSortMode.TARGET_API.defaultAscending) {
                    R.string.inspect_sort_target_lowest
                } else {
                    R.string.inspect_sort_target_highest
                },
            ),
            ascending = if (prefs.sortMode == AppSortMode.TARGET_API) prefs.sortAscending else AppSortMode.TARGET_API.defaultAscending,
        ),
        SortSheetOption(
            value = AppSortMode.INSTALL_TIME,
            title = stringResource(R.string.inspect_sort_install_title),
            summary = stringResource(
                if (if (prefs.sortMode == AppSortMode.INSTALL_TIME) prefs.sortAscending else AppSortMode.INSTALL_TIME.defaultAscending) {
                    R.string.inspect_sort_install_oldest
                } else {
                    R.string.inspect_sort_install_newest
                },
            ),
            ascending = if (prefs.sortMode == AppSortMode.INSTALL_TIME) prefs.sortAscending else AppSortMode.INSTALL_TIME.defaultAscending,
        ),
        SortSheetOption(
            value = AppSortMode.SIZE,
            title = stringResource(R.string.inspect_sort_size_title),
            summary = stringResource(
                if (if (prefs.sortMode == AppSortMode.SIZE) prefs.sortAscending else AppSortMode.SIZE.defaultAscending) {
                    R.string.inspect_sort_size_smallest
                } else {
                    R.string.inspect_sort_size_largest
                },
            ),
            ascending = if (prefs.sortMode == AppSortMode.SIZE) prefs.sortAscending else AppSortMode.SIZE.defaultAscending,
        ),
    )
    CandySortSheet(
        show = show,
        title = stringResource(R.string.sort_title),
        options = options,
        selectedValue = prefs.sortMode,
        directionHint = stringResource(R.string.sort_direction_hint),
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

/**
 * Snapshot 「高级菜单」 sheet with live `Winter → Spring` preview card & 5 upstream toggles.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SnapshotAdvancedMenuSheet(
    show: Boolean,
    prefs: InspectPrefs,
    onUpdate: ((InspectPrefs) -> InspectPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    CandyDialog(
        show = show,
        title = stringResource(R.string.inspect_advanced_menu_title),
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        val motionEnabled = rememberMotionEnabled()
        val previewDiff = remember {
            SnapshotDiffItem(
                packageName = "this.is.an.example",
                oldLabel = "Winter",
                newLabel = "Spring",
                oldVersionName = "2020.3.19",
                newVersionName = "2026.12.9",
                oldVersionCode = 1120L,
                newVersionCode = 3001L,
                oldAbi = AbiCode.ARMV7,
                newAbi = AbiCode.ARMV8,
                oldTargetSdk = 34,
                newTargetSdk = 35,
                oldMinSdk = 24,
                newMinSdk = 24,
                oldCompileSdk = 35,
                newCompileSdk = 35,
                oldPackageSize = 12_350_000L,
                newPackageSize = 87_650_000L,
                updateTime = 1796811900000L,
                isNewInstalled = false,
                isDeleted = false,
                nativeDiffs = listOf(DiffItemRow("libdemo.so", DiffKind.ADDED)),
                serviceDiffs = listOf(DiffItemRow("DemoService", DiffKind.REMOVED)),
                activityDiffs = listOf(DiffItemRow("DemoActivity", DiffKind.CHANGED)),
                receiverDiffs = listOf(DiffItemRow("DemoReceiver", DiffKind.MOVED)),
                providerDiffs = emptyList(),
                permissionDiffs = emptyList(),
                metadataDiffs = emptyList(),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.72f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1:1 aligned live preview card sharing SnapshotDiffCardBody with the main snapshot list
            SheetCard(cornerRadius = CandyRadius.Card) {
                SnapshotDiffCardBody(
                    diff = previewDiff,
                    prefs = prefs,
                    modifier = Modifier.then(
                        if (motionEnabled) Modifier.animateContentSize(tween(Motion.MICRO)) else Modifier,
                    ),
                    iconContent = {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .squircleSurface(color = scheme.primaryContainer, cornerRadius = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_package),
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SheetSectionHeader(
                    title = stringResource(R.string.inspect_snap_section_options),
                    showReset = prefs.isSnapshotOptionsCustomized,
                    resetLabel = stringResource(R.string.inspect_reset_default),
                    motionEnabled = motionEnabled,
                    onReset = {
                        onUpdate {
                            it.copy(
                                snapshotShowUpdateTime = false,
                                snapshotHideNoCompChange = false,
                                snapshotDiffHighlight = false,
                                snapshotDiffEmphasis = false,
                                snapshotUseIecUnit = false,
                            )
                        }
                    },
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_snap_opt_update_time),
                        selected = prefs.snapshotShowUpdateTime,
                        onClick = { onUpdate { it.copy(snapshotShowUpdateTime = !it.snapshotShowUpdateTime) } },
                    )
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_snap_opt_hide_no_comp),
                        selected = prefs.snapshotHideNoCompChange,
                        onClick = { onUpdate { it.copy(snapshotHideNoCompChange = !it.snapshotHideNoCompChange) } },
                    )
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_snap_opt_diff_highlight),
                        selected = prefs.snapshotDiffHighlight,
                        onClick = { onUpdate { it.copy(snapshotDiffHighlight = !it.snapshotDiffHighlight) } },
                    )
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_snap_opt_diff_emphasis),
                        selected = prefs.snapshotDiffEmphasis,
                        onClick = { onUpdate { it.copy(snapshotDiffEmphasis = !it.snapshotDiffEmphasis) } },
                    )
                    SoftCapsuleChip(
                        text = stringResource(R.string.inspect_snap_opt_iec_unit),
                        selected = prefs.snapshotUseIecUnit,
                        onClick = { onUpdate { it.copy(snapshotUseIecUnit = !it.snapshotUseIecUnit) } },
                    )
                }
            }
        }
    }
}

/**
 * Snapshot History Timeline sheet (switch baseline, delete history, auto-remove threshold).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SnapshotHistorySheet(
    show: Boolean,
    snapshots: List<SnapshotMeta>,
    activeTimestamp: Long?,
    autoRemoveThreshold: Int,
    onSelectBaseline: (Long) -> Unit,
    onDeleteSnapshot: (Long) -> Unit,
    onThresholdChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd, HH:mm:ss", Locale.getDefault()) }
    val feedback = rememberFeedbackController()
    val deletedToast = stringResource(R.string.inspect_snap_deleted_toast)
    CandyDialog(
        show = show,
        title = stringResource(R.string.inspect_snap_history_title),
        onDismissRequest = onDismiss,
    ) {
        val scheme = MiuixTheme.colorScheme
        val motionEnabled = rememberMotionEnabled()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.68f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (snapshots.isNotEmpty()) {
                SheetCard {
                    snapshots.forEachIndexed { idx, meta ->
                        val isActive = meta.timestamp == activeTimestamp
                        val rowInteraction = remember(meta.timestamp) { MutableInteractionSource() }
                        val selectedFill = io.candy.tick.ui.common.sheetSelectedRowColor()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isActive) selectedFill else androidx.compose.ui.graphics.Color.Transparent)
                                .then(if (motionEnabled) Modifier.pressable(rowInteraction, SinkFeedback()) else Modifier)
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = null,
                                    role = Role.RadioButton,
                                ) {
                                    onSelectBaseline(meta.timestamp)
                                    onDismiss()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = fmt.format(Date(meta.timestamp)),
                                        style = MiuixTheme.textStyles.body2.copy(
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = if (isActive) scheme.primaryVariant else scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (isActive) {
                                        Box(
                                            modifier = Modifier
                                                .squircleSurface(
                                                    color = scheme.primaryContainer,
                                                    cornerRadius = CandyRadius.Pill,
                                                )
                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.inspect_snap_current_badge),
                                                style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                                                color = scheme.onPrimaryContainer,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(top = 2.dp),
                                ) {
                                    if (meta.recentPackages.isNotEmpty()) {
                                        meta.recentPackages.take(5).forEach { pkg ->
                                            PackageIconView(
                                                packageName = pkg,
                                                size = 18.dp,
                                                corner = 5.dp,
                                            )
                                        }
                                        Text(
                                            text = "·",
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = scheme.onSurfaceContainerVariant.copy(alpha = 0.55f),
                                        )
                                    }
                                    Text(
                                        text = androidx.compose.ui.res.pluralStringResource(R.plurals.inspect_snap_app_count, meta.appCount, meta.appCount),
                                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                        color = scheme.onSurfaceContainerVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                            if (isActive) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                    contentDescription = null,
                                    tint = scheme.primaryVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (snapshots.size > 1) {
                                val delInteraction = remember(meta.timestamp) { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .then(if (motionEnabled) Modifier.pressable(delInteraction, SinkFeedback()) else Modifier)
                                        .squircleClip(CandyRadius.Compact)
                                        .clickable(
                                            interactionSource = delInteraction,
                                            indication = null,
                                            role = Role.Button,
                                        ) {
                                            onDeleteSnapshot(meta.timestamp)
                                            feedback.showMessage(deletedToast)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.ic_delete),
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = scheme.onSurfaceContainerVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        if (idx < snapshots.lastIndex) {
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp), CandyStroke.Hairline, sheetDividerColor())
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.inspect_snap_auto_remove_title),
                        style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceContainerVariant,
                    )
                    Text(
                        text = stringResource(R.string.inspect_snap_auto_remove_summary),
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onSurfaceContainerVariant.copy(alpha = 0.78f),
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(-1 to stringResource(R.string.inspect_snap_auto_remove_off), 5 to "5", 10 to "10", 20 to "20").forEach { (limit, label) ->
                        SoftCapsuleChip(
                            text = label,
                            selected = autoRemoveThreshold == limit,
                            onClick = { onThresholdChange(limit) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSectionHeader(
    title: String,
    showReset: Boolean,
    resetLabel: String,
    motionEnabled: Boolean,
    onReset: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurfaceContainerVariant,
        )
        AnimatedVisibility(
            visible = showReset,
            enter = if (motionEnabled) {
                fadeIn(tween(Motion.MICRO)) + scaleIn(tween(Motion.MICRO), initialScale = 0.92f)
            } else EnterTransition.None,
            exit = if (motionEnabled) {
                fadeOut(tween(Motion.PRESS)) + scaleOut(tween(Motion.PRESS), targetScale = 0.92f)
            } else ExitTransition.None,
        ) {
            val resetInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .compactTouchHeight(24.dp)
                    .heightIn(min = 48.dp)
                    .clickable(
                        interactionSource = resetInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onReset,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .then(if (motionEnabled) Modifier.pressable(resetInteraction, SinkFeedback()) else Modifier)
                        .squircleSurface(color = scheme.primaryContainer, cornerRadius = CandyRadius.Pill)
                        .squircleClip(CandyRadius.Pill)
                        .indication(resetInteraction, androidx.compose.foundation.LocalIndication.current)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = resetLabel,
                        style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Save Snapshot confirmation sheet (shown when `snapshotKeepMode == ASK`).
 */
@Composable
internal fun SaveSnapshotAskSheet(
    show: Boolean,
    onKeepPrevious: () -> Unit,
    onDiscardPrevious: () -> Unit,
    onDismiss: () -> Unit,
) {
    CandyDialog(
        show = show,
        title = stringResource(R.string.inspect_snap_save_title),
        summary = stringResource(R.string.inspect_snap_save_ask_summary),
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(
                text = stringResource(R.string.inspect_snap_save_keep),
                onClick = {
                    onDismiss()
                    onKeepPrevious()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            SecondaryButton(
                text = stringResource(R.string.inspect_snap_save_discard),
                onClick = {
                    onDismiss()
                    onDiscardPrevious()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}


