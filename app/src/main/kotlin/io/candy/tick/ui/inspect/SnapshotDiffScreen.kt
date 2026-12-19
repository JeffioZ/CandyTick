package io.candy.tick.ui.inspect

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import androidx.compose.ui.semantics.Role
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.DiffItemRow
import io.candy.tick.inspect.DiffKind
import io.candy.tick.inspect.RuleType
import io.candy.tick.inspect.SnapshotDiffItem
import io.candy.tick.inspect.engine.formatBytes
import io.candy.tick.inspect.snapshot.SnapshotDiffer
import io.candy.tick.ui.common.LoadingDots
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.SectionDivider
import io.candy.tick.ui.common.StatusPage
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SnapshotDiffScreen(
    snapshotTimestamp: Long,
    packageName: String,
    onBack: () -> Unit,
    onOpenAppDetail: (String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as CandyTickApp).container
    val prefs by container.inspectPrefsStore.state.collectAsStateWithLifecycle()
    val rulesRevision by container.rulesDatabase.revision.collectAsStateWithLifecycle()

    var loading by remember(snapshotTimestamp, packageName) { mutableStateOf(true) }
    var diff by remember(snapshotTimestamp, packageName) { mutableStateOf<SnapshotDiffItem?>(null) }
    var hasLoadedOnce by remember(snapshotTimestamp, packageName) { mutableStateOf(false) }
    var lastLoadedVersionStamp by remember(snapshotTimestamp, packageName) {
        mutableStateOf<Pair<Long, Long>?>(null)
    }
    var resumeEpoch by remember(snapshotTimestamp, packageName) { mutableIntStateOf(0) }
    var activeLibDetail by remember { mutableStateOf<LibDetailTarget?>(null) }
    var collapsedSections by remember(snapshotTimestamp, packageName) { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()

    val contentChangedLabel = stringResource(R.string.inspect_snap_content_changed)
    LaunchedEffect(snapshotTimestamp, packageName, rulesRevision, prefs.snapshotUseIecUnit, contentChangedLabel, resumeEpoch) {
        if (diff == null) loading = true
        val baselineItems = container.snapshotDatabase.loadSnapshotItems(snapshotTimestamp)
        val baselineForPkg = baselineItems.firstOrNull { it.packageName == packageName }
        val currentForPkg = container.snapshotCaptureEngine.captureSinglePackage(
            packageName = packageName,
            baseline = baselineForPkg,
        )
        lastLoadedVersionStamp = currentForPkg?.let { it.versionCode to it.lastUpdateTime }
        diff = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            SnapshotDiffer.computeDiffs(
                baseline = listOfNotNull(baselineForPkg),
                current = listOfNotNull(currentForPkg),
                ruleLookup = { name, type -> container.rulesDatabase.match(name, type) },
                useIec = prefs.snapshotUseIecUnit,
                contentChangedLabel = contentChangedLabel,
            ).firstOrNull()
        }
        hasLoadedOnce = true
        loading = false
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!hasLoadedOnce) return@LifecycleEventEffect
        scope.launch {
            val nowStamp = container.appInspector.loadPackageStamp(packageName)
                ?.let { it.versionCode to it.lastUpdateTime }
            if (nowStamp != lastLoadedVersionStamp) {
                resumeEpoch++
            }
        }
    }

    val glassEnabled = LocalGlassEffectEnabled.current
    val backdrop = rememberOptionalGlassBackdrop(enabled = glassEnabled)
    val scheme = MiuixTheme.colorScheme
    val palette = rememberInspectDiffPalette()
    val listState = rememberLazyListState()
    val motionEnabled = rememberMotionEnabled()
    val isScrolled by androidx.compose.runtime.remember {
        androidx.compose.runtime.derivedStateOf { listState.isScrolledPastTop }
    }

    Scaffold(
        topBar = {
            SecondaryScrollToTopBar(
                title = stringResource(R.string.inspect_snap_diff_title),
                onBack = onBack,
                onTitleClick = { scope.launch { listState.scrollToTop(motionEnabled) } },
                backdrop = backdrop,
                isContentScrolled = isScrolled,
                endActions = {
                    if (diff != null) {
                        InspectBarIconButton(
                            iconRes = R.drawable.ic_file,
                            contentDescription = stringResource(R.string.inspect_snap_export_report),
                            onClick = {
                                val report = SnapshotDiffer.generateTextReport(diff!!, prefs.snapshotUseIecUnit)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, report)
                                }
                                io.candy.tick.util.runQuietly {
                                    context.startActivity(Intent.createChooser(intent, diff!!.displayLabel))
                                }
                            },
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        val contentTopPad = innerPadding.calculateTopPadding()
        val showLoading = io.candy.tick.ui.common.rememberMinDwellBusy(busy = loading)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(backdrop)
                .background(scheme.background),
        ) {
            when {
                showLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingDots()
                    }
                }
                diff == null -> {
                    StatusPage(
                        icon = ImageVector.vectorResource(R.drawable.ic_package),
                        title = stringResource(R.string.inspect_snap_diff_no_changes),
                        subtitle = packageName,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    val data = diff!!
                    // Aligned 1:1 with LibChecker SnapshotDetailSectionBuilder.orderedTypes
                    val sections = listOf(
                        stringResource(R.string.inspect_tab_native) to data.nativeDiffs,
                        stringResource(R.string.inspect_tab_services) to data.serviceDiffs,
                        stringResource(R.string.inspect_tab_activities) to data.activityDiffs,
                        stringResource(R.string.inspect_tab_receivers) to data.receiverDiffs,
                        stringResource(R.string.inspect_tab_providers) to data.providerDiffs,
                        stringResource(R.string.inspect_tab_permissions) to data.permissionDiffs,
                        stringResource(R.string.inspect_tab_metadata) to data.metadataDiffs,
                        stringResource(R.string.inspect_snap_sec_package) to data.packageDiffs,
                    ).filter { it.second.isNotEmpty() }

                    LazyColumn(
                        state = listState,
                        overscrollEffect = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .overScrollVertical(isEnabled = { motionEnabled })
                            .scrollEndHaptic()
                            .candyScrollBar(
                                state = listState,
                                trackPadding = PaddingValues(top = contentTopPad),
                            )
                            .topEdgeFeather(
                                progress = { topFeatherProgress(listState) },
                                topOffset = contentTopPad,
                            ),
                        contentPadding = PaddingValues(
                            start = CandySpacing.ScreenHorizontal,
                            end = CandySpacing.ScreenHorizontal,
                            top = contentTopPad + 8.dp,
                            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp,
                        ),
                    ) {
                        // Header card
                        item(key = "diff_header") {
                            val timeFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
                            val haptics = LocalHapticFeedback.current
                            val indication = LocalIndication.current
                            val diffMetricColor = if (prefs.snapshotDiffHighlight) palette.change else scheme.onSurface
                            val diffMetricWeight = if (prefs.snapshotDiffEmphasis) FontWeight.SemiBold else FontWeight.Normal
                            CandyCard(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (!data.isDeleted) {
                                                    Modifier.clickable(
                                                        interactionSource = null,
                                                        indication = indication,
                                                        role = Role.Button,
                                                        onClick = { onOpenAppDetail(packageName) },
                                                    )
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        PackageIconView(
                                            packageName = data.packageName,
                                            size = io.candy.tick.ui.common.AppIconSpec.CardSize,
                                            corner = io.candy.tick.ui.common.AppIconSpec.CardCorner,
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            val isNewOrDeleted = data.isNewInstalled || data.isDeleted
                                            val isLabelChanged = !isNewOrDeleted &&
                                                data.oldLabel != null && data.newLabel != null && data.oldLabel != data.newLabel
                                            val headerTitleText = if (isLabelChanged) {
                                                "${data.oldLabel} → ${data.newLabel}"
                                            } else {
                                                data.displayLabel
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                val headerTitleColor = when {
                                                    !prefs.snapshotDiffHighlight -> scheme.onSurface
                                                    data.isNewInstalled -> palette.add
                                                    data.isDeleted -> palette.remove
                                                    isLabelChanged -> palette.change
                                                    else -> scheme.onSurface
                                                }
                                                Text(
                                                    text = headerTitleText,
                                                    style = MiuixTheme.textStyles.title4.copy(
                                                        fontWeight = if (prefs.snapshotDiffEmphasis && (isLabelChanged || isNewOrDeleted)) {
                                                            FontWeight.Bold
                                                        } else {
                                                            FontWeight.SemiBold
                                                        },
                                                    ),
                                                    color = headerTitleColor,
                                                    maxLines = if (isLabelChanged) 2 else 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .weight(1f, fill = false)
                                                        .combinedClickable(
                                                            interactionSource = null,
                                                            indication = null,
                                                            onClick = { if (!data.isDeleted) onOpenAppDetail(packageName) },
                                                            onLongClick = {
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                copyTextWithFeedback(context, "label", data.displayLabel)
                                                            },
                                                        ),
                                                )
                                                if (data.isNewInstalled) {
                                                    SemanticPillBadge(
                                                        text = stringResource(R.string.inspect_snap_badge_new),
                                                        containerColor = palette.addContainer,
                                                        contentColor = palette.add,
                                                    )
                                                } else if (data.isDeleted) {
                                                    SemanticPillBadge(
                                                        text = stringResource(R.string.inspect_snap_badge_deleted),
                                                        containerColor = palette.removeContainer,
                                                        contentColor = palette.remove,
                                                    )
                                                }
                                            }
                                            Text(
                                                text = data.packageName,
                                                style = io.candy.tick.ui.theme.MonoTokenStyle,
                                                color = scheme.onSurfaceContainerVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.combinedClickable(
                                                    interactionSource = null,
                                                    indication = null,
                                                    onClick = { if (!data.isDeleted) onOpenAppDetail(packageName) },
                                                    onLongClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        copyTextWithFeedback(context, "packageName", data.packageName)
                                                    },
                                                ),
                                            )
                                        }
                                        if (!data.isDeleted) {
                                            Icon(
                                                imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                                                contentDescription = stringResource(R.string.inspect_detail_title),
                                                tint = scheme.onSurfaceContainerVariant.copy(alpha = 0.55f),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }

                                    SectionDivider(modifier = Modifier.padding(horizontal = CandySpacing.CardPadding))

                                    Column(
                                        modifier = Modifier.padding(horizontal = CandySpacing.CardPadding, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        val isNewOrDeleted = data.isNewInstalled || data.isDeleted

                                        // 版本（长版本号按旧版本 / → 新版本整块折行，绝不截断或劈开括号）
                                        val versionChanged = !isNewOrDeleted &&
                                            (data.oldVersionCode != data.newVersionCode || data.oldVersionName != data.newVersionName)
                                        val versionColor = if (versionChanged) {
                                            diffMetricColor
                                        } else {
                                            scheme.onSurfaceContainerVariant
                                        }
                                        val versionWeight = if (versionChanged) diffMetricWeight else FontWeight.Normal
                                        DiffMetaSlotRow(label = stringResource(R.string.inspect_snap_meta_version)) {
                                            if (versionChanged) {
                                                val oldVer = "${data.oldVersionName ?: "—"} (${data.oldVersionCode ?: 0})"
                                                val newVer = "${data.newVersionName ?: "—"} (${data.newVersionCode ?: 0})"
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                                ) {
                                                    Text(
                                                        text = oldVer,
                                                        style = MiuixTheme.textStyles.footnote2.copy(
                                                            fontFeatureSettings = "tnum",
                                                            fontWeight = versionWeight,
                                                        ),
                                                        color = versionColor,
                                                    )
                                                    Text(
                                                        text = "→ $newVer",
                                                        style = MiuixTheme.textStyles.footnote2.copy(
                                                            fontFeatureSettings = "tnum",
                                                            fontWeight = versionWeight,
                                                        ),
                                                        color = versionColor,
                                                    )
                                                }
                                            } else {
                                                val verText = when {
                                                    data.isNewInstalled -> "${data.newVersionName ?: "—"} (${data.newVersionCode ?: 0})"
                                                    data.isDeleted -> "${data.oldVersionName ?: "—"} (${data.oldVersionCode ?: 0})"
                                                    else -> "${data.newVersionName ?: data.oldVersionName ?: "—"} (${data.newVersionCode ?: data.oldVersionCode ?: 0})"
                                                }
                                                Text(
                                                    text = verText,
                                                    style = MiuixTheme.textStyles.footnote2.copy(
                                                        fontFeatureSettings = "tnum",
                                                        fontWeight = versionWeight,
                                                    ),
                                                    color = versionColor,
                                                )
                                            }
                                        }

                                        // SDK（逐项展示 Target / Min / Compile，仅高亮/加粗发生变化的单项）
                                        val sdkEntries = listOf(
                                            Triple("Target", data.oldTargetSdk, data.newTargetSdk),
                                            Triple("Min", data.oldMinSdk, data.newMinSdk),
                                            Triple("Compile", data.oldCompileSdk, data.newCompileSdk),
                                        ).filter { (_, oldV, newV) ->
                                            val shown = if (data.isDeleted) oldV else (newV ?: oldV)
                                            (shown ?: 0) > 0
                                        }
                                        if (sdkEntries.isNotEmpty()) {
                                            DiffMetaSlotRow(label = stringResource(R.string.inspect_snap_meta_sdk)) {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                                ) {
                                                    sdkEntries.forEach { (prefix, oldSdk, newSdk) ->
                                                        val changed = !isNewOrDeleted &&
                                                            oldSdk != null && newSdk != null &&
                                                            oldSdk > 0 && newSdk > 0 && oldSdk != newSdk
                                                        val text = if (changed) {
                                                            "$prefix $oldSdk → $newSdk"
                                                        } else {
                                                            val cur = if (data.isDeleted) oldSdk else (newSdk ?: oldSdk)
                                                            "$prefix $cur"
                                                        }
                                                        Text(
                                                            text = text,
                                                            style = MiuixTheme.textStyles.footnote2.copy(
                                                                fontFeatureSettings = "tnum",
                                                                fontWeight = if (changed) diffMetricWeight else FontWeight.Normal,
                                                            ),
                                                            color = if (changed) diffMetricColor else scheme.onSurfaceContainerVariant,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // 体积（含变化百分比，长文本在增量块前智能折行）
                                        val sizeChanged = !isNewOrDeleted &&
                                            data.oldPackageSize != null && data.newPackageSize != null && data.oldPackageSize != data.newPackageSize
                                        val singleSize = if (data.isDeleted) data.oldPackageSize else (data.newPackageSize ?: data.oldPackageSize)
                                        if (sizeChanged || (singleSize != null && singleSize > 0L)) {
                                            DiffMetaSlotRow(label = stringResource(R.string.inspect_snap_meta_size)) {
                                                val oldSz = data.oldPackageSize
                                                val newSz = data.newPackageSize
                                                if (sizeChanged && oldSz != null && newSz != null) {
                                                    val delta = newSz - oldSz
                                                    val sign = if (delta >= 0L) "+" else "-"
                                                    val pctStr = if (oldSz > 0L) {
                                                        String.format(Locale.US, ", %s%.1f%%", sign, abs(delta).toDouble() / oldSz * 100.0)
                                                    } else {
                                                        ""
                                                    }
                                                    val mainPart = "${formatBytes(oldSz, prefs.snapshotUseIecUnit)} → ${formatBytes(newSz, prefs.snapshotUseIecUnit)}"
                                                    val deltaPart = "$sign${formatBytes(abs(delta), prefs.snapshotUseIecUnit)}$pctStr"
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalArrangement = Arrangement.spacedBy(1.dp),
                                                    ) {
                                                        Text(
                                                            text = mainPart,
                                                            style = MiuixTheme.textStyles.footnote2.copy(
                                                                fontFeatureSettings = "tnum",
                                                                fontWeight = diffMetricWeight,
                                                            ),
                                                            color = diffMetricColor,
                                                        )
                                                        Text(
                                                            text = deltaPart,
                                                            style = MiuixTheme.textStyles.footnote2.copy(
                                                                fontFeatureSettings = "tnum",
                                                                fontWeight = diffMetricWeight,
                                                            ),
                                                            color = diffMetricColor,
                                                        )
                                                    }
                                                } else {
                                                    Text(
                                                        text = formatBytes(singleSize!!, prefs.snapshotUseIecUnit),
                                                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                                        color = scheme.onSurfaceContainerVariant,
                                                    )
                                                }
                                            }
                                        }

                                        // ABI（默认展示，复用 AbiBadgeChip + 架构名，变更时展示旧 → 新）
                                        val abiChanged = !isNewOrDeleted &&
                                            data.oldAbi != null && data.newAbi != null && data.oldAbi != data.newAbi
                                        val displayAbi = if (data.isDeleted) data.oldAbi else (data.newAbi ?: data.oldAbi)
                                        if (abiChanged || displayAbi != null) {
                                            DiffMetaSlotRow(
                                                label = stringResource(R.string.inspect_snap_meta_abi),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                val oldAbi = data.oldAbi
                                                val newAbi = data.newAbi
                                                if (abiChanged && oldAbi != null && newAbi != null) {
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                                        itemVerticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        ) {
                                                            AbiBadgeChip(abi = oldAbi, tinted = prefs.tintAbiLabel)
                                                            Text(
                                                                text = AbiCode.label(oldAbi),
                                                                style = MiuixTheme.textStyles.footnote2,
                                                                color = scheme.onSurfaceContainerVariant,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                            )
                                                        }
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        ) {
                                                            Text(
                                                                text = "→",
                                                                style = MiuixTheme.textStyles.footnote2.copy(fontWeight = diffMetricWeight),
                                                                color = diffMetricColor,
                                                            )
                                                            AbiBadgeChip(abi = newAbi, tinted = prefs.tintAbiLabel)
                                                            Text(
                                                                text = AbiCode.label(newAbi),
                                                                style = MiuixTheme.textStyles.footnote2.copy(fontWeight = diffMetricWeight),
                                                                color = diffMetricColor,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                            )
                                                        }
                                                    }
                                                } else if (displayAbi != null) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                    ) {
                                                        AbiBadgeChip(abi = displayAbi, tinted = prefs.tintAbiLabel)
                                                        Text(
                                                            text = AbiCode.label(displayAbi),
                                                            style = MiuixTheme.textStyles.footnote2,
                                                            color = scheme.onSurfaceContainerVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // 更新时间（变更时显示，长文本在 → 前整块折行）
                                        val oldUpdateTime = data.oldUpdateTime
                                        if (oldUpdateTime != null && oldUpdateTime != data.updateTime && data.updateTime > 0L) {
                                            DiffMetaSlotRow(label = stringResource(R.string.inspect_snap_meta_time)) {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                                ) {
                                                    Text(
                                                        text = timeFmt.format(Date(oldUpdateTime)),
                                                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                                        color = scheme.onSurfaceContainerVariant.copy(alpha = 0.85f),
                                                    )
                                                    Text(
                                                        text = "→ ${timeFmt.format(Date(data.updateTime))}",
                                                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                                        color = scheme.onSurfaceContainerVariant.copy(alpha = 0.85f),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (data.isNewInstalled || data.isDeleted || sections.isEmpty()) {
                            item(key = "diff_empty_components") {
                                val (emptyIcon, emptyTitle, emptySub) = when {
                                    data.isNewInstalled -> Triple(
                                        R.drawable.ic_check_circle,
                                        stringResource(R.string.inspect_snap_diff_new_install_title),
                                        stringResource(R.string.inspect_snap_diff_new_install_sub),
                                    )
                                    data.isDeleted -> Triple(
                                        R.drawable.ic_package,
                                        stringResource(R.string.inspect_snap_diff_deleted_title),
                                        null,
                                    )
                                    else -> Triple(
                                        R.drawable.ic_package,
                                        stringResource(R.string.inspect_snap_diff_no_comp_title),
                                        stringResource(R.string.inspect_snap_diff_no_comp_sub),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillParentMaxHeight(0.62f)
                                        .padding(bottom = 24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .background(scheme.surfaceContainerHigh, CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = ImageVector.vectorResource(emptyIcon),
                                                contentDescription = null,
                                                tint = scheme.onSurfaceContainerVariant,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        Text(
                                            text = emptyTitle,
                                            style = MiuixTheme.textStyles.body2,
                                            color = scheme.onSurfaceContainerVariant,
                                        )
                                        if (emptySub != null) {
                                            Text(
                                                text = emptySub,
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = scheme.onSurfaceContainerVariant.copy(alpha = 0.72f),
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            sections.forEach { (sectionTitle, rows) ->
                                val isCollapsed = sectionTitle in collapsedSections
                                val addCount = rows.count { it.kind == DiffKind.ADDED }
                                val remCount = rows.count { it.kind == DiffKind.REMOVED }
                                val chgCount = rows.count { it.kind == DiffKind.CHANGED }
                                val movCount = rows.count { it.kind == DiffKind.MOVED }
                                item(key = "sec_$sectionTitle") {
                                    val chevronRotation by animateFloatAsState(
                                        targetValue = if (isCollapsed) -90f else 0f,
                                        animationSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else snap(),
                                        label = "diffSectionChevron",
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp, bottom = 4.dp)
                                            .squircleClip(CandyRadius.Inner)
                                            .clickable(
                                                role = Role.Button,
                                                onClick = {
                                                    collapsedSections = if (isCollapsed) {
                                                        collapsedSections - sectionTitle
                                                    } else {
                                                        collapsedSections + sectionTitle
                                                    }
                                                },
                                            )
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = sectionTitle,
                                                style = MiuixTheme.textStyles.footnote1.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = scheme.onSurfaceContainerVariant,
                                            )
                                            if (addCount > 0) {
                                                Text(
                                                    text = "+$addCount",
                                                    style = MiuixTheme.textStyles.footnote2.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = palette.add,
                                                )
                                            }
                                            if (remCount > 0) {
                                                Text(
                                                    text = "-$remCount",
                                                    style = MiuixTheme.textStyles.footnote2.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = palette.remove,
                                                )
                                            }
                                            if (chgCount > 0) {
                                                Text(
                                                    text = "~$chgCount",
                                                    style = MiuixTheme.textStyles.footnote2.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = palette.change,
                                                )
                                            }
                                            if (movCount > 0) {
                                                Text(
                                                    text = "→$movCount",
                                                    style = MiuixTheme.textStyles.footnote2.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = palette.move,
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                                            contentDescription = null,
                                            tint = scheme.onSurfaceContainerVariant.copy(alpha = 0.72f),
                                            modifier = Modifier
                                                .size(16.dp)
                                                .graphicsLayer { rotationZ = chevronRotation },
                                        )
                                    }
                                }
                                if (rows.size <= 30) {
                                    item(key = "sec_body_$sectionTitle") {
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = !isCollapsed,
                                            enter = if (motionEnabled) {
                                                androidx.compose.animation.expandVertically(
                                                    tween(Motion.PHASE, easing = Motion.Decelerate),
                                                    expandFrom = Alignment.Top,
                                                ) + androidx.compose.animation.fadeIn(
                                                    tween(Motion.MICRO, easing = Motion.Decelerate),
                                                )
                                            } else androidx.compose.animation.EnterTransition.None,
                                            exit = if (motionEnabled) {
                                                androidx.compose.animation.shrinkVertically(
                                                    tween(Motion.PHASE, easing = Motion.Decelerate),
                                                    shrinkTowards = Alignment.Top,
                                                ) + androidx.compose.animation.fadeOut(
                                                    tween(Motion.PRESS, easing = Motion.Decelerate),
                                                )
                                            } else androidx.compose.animation.ExitTransition.None,
                                        ) {
                                            val indication = LocalIndication.current
                                            val haptics = LocalHapticFeedback.current
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .squircleSurface(
                                                        color = scheme.surfaceContainer,
                                                        cornerRadius = CandyRadius.Card,
                                                    ),
                                            ) {
                                                rows.forEachIndexed { idx, row ->
                                                    val rowRuleType = row.ruleType
                                                    val rowClick = if (rowRuleType != null) {
                                                        {
                                                            activeLibDetail = LibDetailTarget(
                                                                name = row.name,
                                                                ruleType = rowRuleType,
                                                                rule = row.rule,
                                                            )
                                                        }
                                                    } else {
                                                        null
                                                    }
                                                    DiffRowContent(
                                                        row = row,
                                                        palette = palette,
                                                        ruleLang = prefs.ruleLanguage,
                                                        emphasize = prefs.snapshotDiffEmphasis,
                                                        modifier = Modifier.combinedClickable(
                                                            interactionSource = null,
                                                            indication = if (rowClick != null) indication else null,
                                                            onClick = { rowClick?.invoke() },
                                                            onLongClickLabel = stringResource(R.string.action_copy),
                                                            onLongClick = {
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                copyTextWithFeedback(context, row.name, row.name)
                                                            },
                                                        ),
                                                    )
                                                    if (idx < rows.lastIndex) {
                                                        SectionDivider(modifier = Modifier.padding(horizontal = 14.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else if (!isCollapsed) {
                                    itemsIndexed(
                                        items = rows,
                                        key = { idx, row -> "diff_${sectionTitle}_${row.kind}_${row.name}_$idx" },
                                    ) { idx, row ->
                                        val indication = LocalIndication.current
                                        val haptics = LocalHapticFeedback.current
                                        val rowRuleType = row.ruleType
                                        val rowClick = if (rowRuleType != null) {
                                            {
                                                activeLibDetail = LibDetailTarget(
                                                    name = row.name,
                                                    ruleType = rowRuleType,
                                                    rule = row.rule,
                                                )
                                            }
                                        } else {
                                            null
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .animateItem(
                                                    fadeInSpec = if (motionEnabled) tween(Motion.MICRO) else null,
                                                    placementSpec = if (motionEnabled) tween(Motion.PHASE, easing = Motion.Decelerate) else null,
                                                    fadeOutSpec = if (motionEnabled) tween(Motion.PRESS) else null,
                                                )
                                                .groupedCardSurface(idx, rows.lastIndex, scheme.surfaceContainer),
                                        ) {
                                            DiffRowContent(
                                                row = row,
                                                palette = palette,
                                                ruleLang = prefs.ruleLanguage,
                                                emphasize = prefs.snapshotDiffEmphasis,
                                                modifier = Modifier.combinedClickable(
                                                    interactionSource = null,
                                                    indication = if (rowClick != null) indication else null,
                                                    onClick = { rowClick?.invoke() },
                                                    onLongClickLabel = stringResource(R.string.action_copy),
                                                    onLongClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        copyTextWithFeedback(context, row.name, row.name)
                                                    },
                                                ),
                                            )
                                            if (idx < rows.lastIndex) {
                                                SectionDivider(modifier = Modifier.padding(horizontal = 14.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LibDetailSheet(
                        target = activeLibDetail,
                        rulesUpdater = container.rulesUpdater,
                        repo = prefs.rulesRepo,
                        preferredLang = prefs.ruleLanguage,
                        onLanguageChange = { lang ->
                            container.inspectPrefsStore.update { it.copy(ruleLanguage = lang) }
                        },
                        onDismiss = { activeLibDetail = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiffMetaSlotRow(
    label: String,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = verticalAlignment,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceContainerVariant.copy(alpha = 0.72f),
            maxLines = 1,
            modifier = Modifier.widthIn(min = 48.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}

@Composable
private fun DiffRowContent(
    row: DiffItemRow,
    palette: InspectDiffPalette,
    ruleLang: String,
    emphasize: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val badgeColor = palette.colorFor(row.kind)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Square 4-color diff badge with Light #FFFFFF / Dark #0B152E foreground
        Box(
            modifier = Modifier
                .size(22.dp)
                .squircleSurface(
                    color = badgeColor,
                    cornerRadius = CandyRadius.Badge,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = row.kind.symbol(),
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = palette.onBadge,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = row.name,
                style = MiuixTheme.textStyles.body2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = when (row.kind) {
                DiffKind.CHANGED -> if (row.oldDetail != null) {
                    "${row.oldDetail} → ${row.newDetail.orEmpty()}"
                } else {
                    row.newDetail
                }
                DiffKind.MOVED -> "${row.oldDetail.orEmpty()} →"
                DiffKind.ADDED -> row.newDetail
                DiffKind.REMOVED -> row.oldDetail
            }
            if (!sub.isNullOrBlank()) {
                Text(
                    text = sub,
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        row.rule?.let { rule ->
            SemanticPillBadge(
                text = rule.displayLabel(ruleLang),
                containerColor = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
            )
        }
    }
}
