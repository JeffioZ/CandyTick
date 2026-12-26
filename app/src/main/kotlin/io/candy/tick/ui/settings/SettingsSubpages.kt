package io.candy.tick.ui.settings

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.candy.tick.ui.common.rememberMotionEnabled

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.DiagnosticLog
import io.candy.tick.data.Notifications
import io.candy.tick.data.model.MeteredDownloadPolicy
import io.candy.tick.inspect.rules.RemoteV5Manifest
import io.candy.tick.inspect.RulesRepo
import io.candy.tick.inspect.RulesStatus
import io.candy.tick.inspect.SnapshotKeepMode
import io.candy.tick.ui.common.CandyConfirmButton
import io.candy.tick.ui.common.CandyConfirmDialog
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.captureGlassBackdrop
import io.candy.tick.ui.theme.rememberOptionalGlassBackdrop
import io.candy.tick.util.CountFormat
import io.candy.tick.util.openAppSettings
import io.candy.tick.util.runQuietly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

// ── 设置二级页统一脚手架 ──

@Composable
internal fun SettingsSubpageScaffold(
    title: String,
    onBack: () -> Unit,
    userScrollEnabled: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    val topBackdrop = rememberOptionalGlassBackdrop()
    val isListScrolled by remember { derivedStateOf { listState.isScrolledPastTop } }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            SecondaryScrollToTopBar(
                title = title,
                onBack = onBack,
                onTitleClick = { scope.launch { listState.scrollToTop(motionEnabled) } },
                backdrop = topBackdrop,
                isContentScrolled = isListScrolled,
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            userScrollEnabled = userScrollEnabled,
            overscrollEffect = null,
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(topBackdrop)
                .background(MiuixTheme.colorScheme.background)
                .overScrollVertical(isEnabled = { motionEnabled })
                .scrollEndHaptic()
                .candyScrollBar(
                    state = listState,
                    trackPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 32.dp,
                    ),
                )
                .then(
                    if (topBackdrop == null) {
                        Modifier.topEdgeFeather(
                            progress = { topFeatherProgress(listState) },
                            topOffset = padding.calculateTopPadding(),
                        )
                    } else {
                        Modifier
                    },
                ),
            contentPadding = PaddingValues(
                start = CandySpacing.ScreenHorizontal,
                end = CandySpacing.ScreenHorizontal,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            content = content,
        )
    }
}

/** 二级页状态小胶囊（已授权 / 未授权 / 崩溃日志体积等）。 */
@Composable
private fun StatusPillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    val pillShape = RoundedCornerShape(CandyRadius.Pill)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .alpha(if (enabled || busy) 1f else 0.55f)
            .clip(pillShape)
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        if (busy) {
            io.candy.tick.ui.common.LoadingDots(
                size = 10.dp,
                color = contentColor,
                contentDescription = null,
            )
        }
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = contentColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ── 1. 设置 › 应用分析 ──

@Composable
fun InspectSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val resources = LocalResources.current
    val app = context.applicationContext as CandyTickApp
    val scope = rememberCoroutineScope()
    val scheme = MiuixTheme.colorScheme

    val inspectPrefs by app.container.inspectPrefsStore.state.collectAsStateWithLifecycle()
    val rulesRevision by app.container.rulesDatabase.revision.collectAsStateWithLifecycle()
    val rulesSyncing by app.container.rulesUpdater.syncing.collectAsStateWithLifecycle()

    var showSnapshotBackupSheet by rememberSaveable { mutableStateOf(false) }
    var checkingRules by remember { mutableStateOf(false) }
    var downloadingRules by remember { mutableStateOf(false) }
    var remoteManifest by remember { mutableStateOf<RemoteV5Manifest?>(null) }

    val rulesStatus by produceState(
        initialValue = RulesStatus(0, 0, "", false),
        key1 = rulesRevision,
        key2 = inspectPrefs.rulesRepoKey,
    ) {
        value = withContext(Dispatchers.IO) {
            app.container.rulesDatabase.status()
        }
    }

    fun applyApkAnalyticsAlias(enabled: Boolean) {
        runQuietly {
            val cn = android.content.ComponentName(context.packageName, "${context.packageName}.ApkAnalyticsAlias")
            val newState = if (enabled) {
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            context.packageManager.setComponentEnabledSetting(
                cn,
                newState,
                android.content.pm.PackageManager.DONT_KILL_APP,
            )
        }
    }

    val snapExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        app.container.appScope.launch {
            runCatching {
                val payload = app.container.snapshotDatabase.exportBackupJson()
                withContext(Dispatchers.IO) {
                    val stream = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri)
                    stream?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open output stream")
                }
            }.onSuccess {
                feedback.showMessage(resources.getString(R.string.settings_snap_backup_export_ok))
            }.onFailure {
                feedback.showMessage(resources.getString(R.string.settings_snap_backup_export_fail), isError = true)
            }
        }
    }
    val snapImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        app.container.appScope.launch {
            val result = runCatching {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Cannot open input stream")
                }
                app.container.snapshotDatabase.importBackupJson(raw).getOrThrow()
            }
            result.onSuccess { count ->
                app.container.snapshotDiffLoader.invalidatePrewarm()
                app.container.snapshotReloadSignal.value = app.container.snapshotReloadSignal.value + 1
                feedback.showMessage(resources.getQuantityString(R.plurals.settings_snap_backup_import_ok, count, count))
            }.onFailure {
                feedback.showMessage(resources.getString(R.string.settings_snap_backup_import_fail), isError = true)
            }
        }
    }

    val motionEnabled = rememberMotionEnabled()

    fun handleRulesAction() {
        val busy = checkingRules || downloadingRules || rulesSyncing
        if (busy) return
        val manifest = remoteManifest
        val hasUpdate = manifest != null && (!rulesStatus.hasLocalDb || manifest.dataVersion > rulesStatus.dataVersion)
        if (hasUpdate) {
            scope.launch {
                val startedAt = android.os.SystemClock.elapsedRealtime()
                downloadingRules = true
                val result = try {
                    val r = app.container.rulesUpdater.downloadAndInstall(inspectPrefs.rulesRepo, manifest)
                    if (r.isSuccess) {
                        app.container.rulesUpdater.syncChartBundleNow(inspectPrefs.rulesRepo)
                    }
                    if (motionEnabled) {
                        val remain = 400L - (android.os.SystemClock.elapsedRealtime() - startedAt)
                        if (remain > 0L) delay(remain)
                    }
                    r
                } finally {
                    downloadingRules = false
                }
                result.onSuccess { count ->
                    remoteManifest = null
                    feedback.showMessage(
                        resources.getString(R.string.inspect_rules_updated_toast, count),
                    )
                }.onFailure { err ->
                    feedback.showMessage(
                        err.message ?: resources.getString(R.string.settings_cloud_rules_download_fail),
                        isError = true,
                    )
                }
            }
            return
        }
        scope.launch {
            val startedAt = android.os.SystemClock.elapsedRealtime()
            checkingRules = true
            val res = try {
                val r = app.container.rulesUpdater.fetchManifest(inspectPrefs.rulesRepo)
                val fetched = r.getOrNull()
                if (fetched != null && rulesStatus.hasLocalDb && fetched.dataVersion <= rulesStatus.dataVersion) {
                    app.container.rulesUpdater.syncChartBundleNow(inspectPrefs.rulesRepo)
                }
                if (motionEnabled) {
                    val remain = 450L - (android.os.SystemClock.elapsedRealtime() - startedAt)
                    if (remain > 0L) delay(remain)
                }
                r
            } finally {
                checkingRules = false
            }
            res.onSuccess { fetched ->
                if (!rulesStatus.hasLocalDb || fetched.dataVersion > rulesStatus.dataVersion) {
                    remoteManifest = fetched
                } else {
                    remoteManifest = null
                    feedback.showMessage(
                        resources.getString(R.string.settings_cloud_rules_up_to_date),
                    )
                }
            }.onFailure { err ->
                remoteManifest = null
                feedback.showMessage(
                    err.message ?: resources.getString(R.string.settings_cloud_rules_check_fail),
                    isError = true,
                )
            }
        }
    }

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_inspect_group),
        onBack = onBack,
    ) {
        item(key = "rules") {
            SettingsGroup(
                title = stringResource(R.string.settings_inspect_section_rules),
                topPadding = 12.dp,
            ) {
                val manifest = remoteManifest
                val hasUpdate = manifest != null && (!rulesStatus.hasLocalDb || manifest.dataVersion > rulesStatus.dataVersion)
                val isDownloading = downloadingRules || rulesSyncing
                val isBusy = checkingRules || isDownloading

                val summaryText = when {
                    checkingRules -> stringResource(R.string.settings_cloud_rules_checking)
                    isDownloading -> stringResource(R.string.settings_cloud_rules_downloading)
                    hasUpdate -> if (rulesStatus.hasLocalDb) {
                        stringResource(R.string.settings_cloud_rules_update_diff, rulesStatus.dataVersion, manifest.dataVersion)
                    } else {
                        stringResource(R.string.settings_cloud_rules_download_ver, manifest.dataVersion)
                    }
                    rulesStatus.hasLocalDb -> if (rulesStatus.ruleCount > 0) {
                        stringResource(R.string.settings_cloud_rules_local_desc, rulesStatus.dataVersion, rulesStatus.ruleCount)
                    } else {
                        stringResource(R.string.settings_cloud_rules_local_ver_only, rulesStatus.dataVersion)
                    }
                    else -> stringResource(R.string.settings_cloud_rules_not_downloaded_desc)
                }
                val actionText = when {
                    checkingRules -> stringResource(R.string.settings_cloud_rules_checking_short)
                    isDownloading -> stringResource(R.string.settings_cloud_rules_downloading_short)
                    hasUpdate -> if (rulesStatus.hasLocalDb) {
                        stringResource(R.string.settings_cloud_rules_update_short)
                    } else {
                        stringResource(R.string.settings_cloud_rules_download_short)
                    }
                    else -> stringResource(R.string.settings_cloud_rules_check_short)
                }

                SettingRow(
                    title = stringResource(R.string.settings_cloud_rules_title),
                    summary = summaryText,
                    icon = ImageVector.vectorResource(R.drawable.ic_inspect),
                    onClick = ::handleRulesAction,
                    trailing = {
                        Box(
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            },
                        ) {
                            StatusPillBadge(
                                text = actionText,
                                containerColor = if (hasUpdate) scheme.primary else scheme.primaryContainer,
                                contentColor = if (hasUpdate) scheme.onPrimary else scheme.onPrimaryContainer,
                                enabled = !isBusy,
                                busy = isBusy,
                            )
                        }
                    },
                )
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_cloud_rules_auto_update_title),
                    summary = stringResource(R.string.settings_cloud_rules_auto_update_summary_short),
                    checked = inspectPrefs.rulesAutoUpdate,
                    icon = ImageVector.vectorResource(R.drawable.ic_refresh),
                    onChange = { enabled ->
                        app.container.inspectPrefsStore.update { it.copy(rulesAutoUpdate = enabled) }
                    },
                )
                RowDivider()
                val repoEntries = listOf(RulesRepo.GITLAB, RulesRepo.GITHUB)
                val repoItems = repoEntries.map { DropdownItem(text = it.displayName) }
                CandyDropdownRow(
                    title = stringResource(R.string.settings_cloud_rules_repo_label),
                    items = repoItems,
                    selectedIndex = repoEntries.indexOf(inspectPrefs.rulesRepo).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val picked = repoEntries.getOrNull(idx) ?: return@CandyDropdownRow
                        if (picked != inspectPrefs.rulesRepo && !isBusy) {
                            remoteManifest = null
                            app.container.inspectPrefsStore.update { it.copy(rulesRepoKey = picked.key) }
                        }
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_globe),
                )
            }
        }

        item(key = "apk_snap") {
            SettingsGroup(title = stringResource(R.string.settings_inspect_section_apk_snap)) {
                SwitchRow(
                    title = stringResource(R.string.settings_apk_analytics_title),
                    summary = stringResource(R.string.settings_apk_analytics_summary),
                    checked = inspectPrefs.apkAnalyticsEnabled,
                    icon = ImageVector.vectorResource(R.drawable.ic_package),
                    onChange = { enabled ->
                        app.container.inspectPrefsStore.update { it.copy(apkAnalyticsEnabled = enabled) }
                        applyApkAnalyticsAlias(enabled)
                    },
                )
                RowDivider()
                val keepModes = listOf(
                    SnapshotKeepMode.ASK,
                    SnapshotKeepMode.KEEP,
                    SnapshotKeepMode.DISCARD,
                )
                val keepItems = listOf(
                    DropdownItem(text = stringResource(R.string.settings_snap_keep_ask)),
                    DropdownItem(text = stringResource(R.string.settings_snap_keep_keep)),
                    DropdownItem(text = stringResource(R.string.settings_snap_keep_discard)),
                )
                CandyDropdownRow(
                    title = stringResource(R.string.settings_snap_keep_title),
                    items = keepItems,
                    selectedIndex = keepModes.indexOf(inspectPrefs.snapshotKeepMode).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val picked = keepModes.getOrNull(idx) ?: return@CandyDropdownRow
                        app.container.inspectPrefsStore.update { it.copy(snapshotKeepKey = picked.key) }
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_save),
                )
                RowDivider()
                SettingRow(
                    title = stringResource(R.string.settings_snap_backup_title),
                    summary = stringResource(R.string.settings_snap_backup_summary),
                    icon = ImageVector.vectorResource(R.drawable.ic_import),
                    onClick = { showSnapshotBackupSheet = true },
                )
            }
        }
    }

    // 统一 ActionGridSheet 风格的快照备份浮层（明确标注 CandyTick JSON 格式）
    ActionGridSheet(
        show = showSnapshotBackupSheet,
        title = stringResource(R.string.settings_snap_backup_title),
        footnote = stringResource(R.string.settings_snap_backup_sheet_hint),
        actions = listOf(
            SheetActionItem(
                iconRes = R.drawable.ic_share,
                title = stringResource(R.string.settings_snap_backup_export),
                onClick = {
                    showSnapshotBackupSheet = false
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
                    runCatching {
                        snapExportLauncher.launch("candytick-snapshots-$stamp.json")
                    }.onFailure {
                        feedback.showMessage(resources.getString(R.string.file_picker_unavailable), isError = true)
                    }
                },
            ),
            SheetActionItem(
                iconRes = R.drawable.ic_import,
                title = stringResource(R.string.settings_snap_backup_import),
                onClick = {
                    showSnapshotBackupSheet = false
                    runCatching {
                        snapImportLauncher.launch(arrayOf("application/json", "*/*"))
                    }.onFailure {
                        feedback.showMessage(resources.getString(R.string.file_picker_unavailable), isError = true)
                    }
                },
            ),
        ),
        onDismiss = { showSnapshotBackupSheet = false },
    )
}

// ── 2. 设置 › 安装设置 ──

@Composable
fun DownloadSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val resources = LocalResources.current
    val app = context.applicationContext as CandyTickApp
    val scope = rememberCoroutineScope()
    val semantic = LocalCandySemanticColors.current

    val appState by app.container.appStateStore.state.collectAsStateWithLifecycle()
    val settings = appState.settings

    var installPermGranted by remember { mutableStateOf(true) }
    var notifGranted by remember { mutableStateOf(true) }

    suspend fun refreshPermissions() {
        val (installOk, notifOk) = withContext(Dispatchers.IO) {
            app.container.installManager.canRequestInstalls() to Notifications.canNotify(app)
        }
        installPermGranted = installOk
        notifGranted = notifOk
    }

    LaunchedEffect(Unit) { refreshPermissions() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var skipFirst = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (skipFirst) {
                    skipFirst = false
                    return@LifecycleEventObserver
                }
                scope.launch { refreshPermissions() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun updateSettings(transform: (io.candy.tick.data.model.Settings) -> io.candy.tick.data.model.Settings) {
        scope.launch {
            app.container.repoRepository.updateSettings(transform)
        }
    }

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_download_install_title),
        onBack = onBack,
    ) {
        item(key = "download_install") {
            SettingsGroup(
                title = stringResource(R.string.settings_download_install_section),
                topPadding = 12.dp,
            ) {
                SwitchRow(
                    title = stringResource(R.string.settings_auto_install),
                    summary = stringResource(R.string.settings_auto_install_summary),
                    checked = settings.autoInstallDownload,
                    icon = ImageVector.vectorResource(R.drawable.ic_package),
                    onChange = { enabled -> updateSettings { it.copy(autoInstallDownload = enabled) } },
                )
                RowDivider()
                val meteredPolicies = listOf(
                    Triple(MeteredDownloadPolicy.ALWAYS_ALLOW, R.string.store_metered_always_allow, R.string.store_metered_always_allow_desc),
                    Triple(MeteredDownloadPolicy.OVER_50MB, R.string.store_metered_over_50, R.string.store_metered_over_50_desc),
                    Triple(MeteredDownloadPolicy.OVER_200MB, R.string.store_metered_over_200, R.string.store_metered_over_200_desc),
                    Triple(MeteredDownloadPolicy.ALWAYS_ASK, R.string.store_metered_always_ask, R.string.store_metered_always_ask_desc),
                )
                val meteredItems = meteredPolicies.map { (_, labelRes, descRes) ->
                    DropdownItem(
                        text = stringResource(labelRes),
                        summary = stringResource(descRes),
                    )
                }
                CandyDropdownRow(
                    title = stringResource(R.string.store_metered_title),
                    summary = stringResource(R.string.settings_metered_summary),
                    items = meteredItems,
                    selectedIndex = meteredPolicies.indexOfFirst { it.first == settings.storePrefs.meteredDownloadPolicy }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val picked = meteredPolicies.getOrNull(idx)?.first ?: return@CandyDropdownRow
                        updateSettings { it.copy(storePrefs = it.storePrefs.copy(meteredDownloadPolicy = picked)) }
                    },
                    icon = ImageVector.vectorResource(R.drawable.ic_wifi),
                )
            }
        }

        item(key = "self_update") {
            SettingsGroup(title = stringResource(R.string.settings_self_update_group)) {
                SwitchRow(
                    title = stringResource(R.string.settings_self_update_check_short),
                    checked = settings.selfUpdateCheck,
                    icon = ImageVector.vectorResource(R.drawable.ic_refresh),
                    onChange = { enabled ->
                        updateSettings { it.copy(selfUpdateCheck = enabled) }
                    },
                )
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_self_update_download_short),
                    summary = stringResource(
                        if (settings.selfUpdateCheck) R.string.settings_self_update_download_summary
                        else R.string.settings_self_update_download_requires_check,
                    ),
                    checked = settings.canAutoDownloadUpdate,
                    enabled = settings.selfUpdateCheck,
                    icon = ImageVector.vectorResource(R.drawable.ic_download),
                    onChange = { enabled ->
                        updateSettings { if (it.selfUpdateCheck) it.copy(selfUpdateAutoDownload = enabled) else it }
                    },
                )
            }
        }

        item(key = "permissions") {
            SettingsGroup(title = stringResource(R.string.settings_permissions_group)) {
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_unlock),
                    iconTone = if (!installPermGranted) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                    title = stringResource(R.string.settings_perm_install_title_short),
                    summary = stringResource(R.string.settings_perm_install_summary_short),
                    trailing = {
                        StatusPillBadge(
                            text = stringResource(if (installPermGranted) R.string.perm_granted else R.string.perm_not_granted),
                            containerColor = if (installPermGranted) semantic.successContainer else semantic.warningContainer,
                            contentColor = if (installPermGranted) semantic.success else semantic.warning,
                        )
                    },
                    onClick = {
                        if (!app.container.installManager.openInstallPermissionSettings()) {
                            feedback.showMessage(resources.getString(R.string.system_settings_unavailable), isError = true, errorCode = "E-SYS")
                        }
                    },
                )
                RowDivider()
                val notifMissing = settings.notificationsEnabled && !notifGranted
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_shield),
                    iconTone = if (notifMissing) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                    title = stringResource(R.string.settings_perm_notifications_title_short),
                    summary = stringResource(R.string.settings_perm_notifications_summary_short),
                    trailing = {
                        StatusPillBadge(
                            text = stringResource(if (notifGranted) R.string.perm_granted else R.string.perm_not_granted),
                            containerColor = if (notifGranted) semantic.successContainer else semantic.warningContainer,
                            contentColor = if (notifGranted) semantic.success else semantic.warning,
                        )
                    },
                    onClick = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        if (!context.openAppSettings(intent)) {
                            feedback.showMessage(resources.getString(R.string.system_settings_unavailable), isError = true, errorCode = "E-SYS")
                        }
                    },
                )
            }
        }
    }
}

// ── 3. 设置 › 故障排查 ──

@Composable
fun DiagnosticsSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val feedback = rememberFeedbackController()
    val resources = LocalResources.current
    val app = context.applicationContext as CandyTickApp
    val scope = rememberCoroutineScope()
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }

    var crashLogSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var showCrashLogDialog by rememberSaveable { mutableStateOf(false) }
    var showDiagnosticLogDialog by rememberSaveable { mutableStateOf(false) }
    var diagnosticLogSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var diagnosticLogEventCount by rememberSaveable { mutableIntStateOf(0) }
    var showReloadAppsConfirm by rememberSaveable { mutableStateOf(false) }

    suspend fun refreshCrashLog() {
        crashLogSizeBytes = withContext(Dispatchers.IO) {
            app.container.cacheManager.crashLogBytes()
        }
    }

    LaunchedEffect(Unit) { refreshCrashLog() }

    suspend fun buildDiagnosticReport(): String = withContext(Dispatchers.IO) {
        val appState = app.container.appStateStore.state.value
        DiagnosticLog.exportReport(
            appVersion = app.container.selfUpdater.localVersionName(),
            repoCount = appState.repos.size,
            storeEnabled = appState.settings.storePrefs.enabled,
            enabledStores = appState.settings.storePrefs.enabledStores,
        )
    }

    suspend fun share(text: String) {
        try {
            shareSettingsText(context, text, backup = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            feedback.showMessage(resources.getString(R.string.share_unavailable), isError = true, errorCode = "E-SHARE")
        }
    }

    val crashLogExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val content = withContext(Dispatchers.IO) { app.container.cacheManager.readCrashLog() }
            if (content.isNullOrEmpty()) {
                crashLogSizeBytes = 0L
                feedback.showMessage(resources.getString(R.string.crash_log_empty))
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                try {
                    val stream = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri)
                    stream?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) } != null
                } catch (_: java.io.IOException) { false }
                catch (_: SecurityException) { false }
            }
            if (saved) feedback.showMessage(resources.getString(R.string.crash_log_saved))
            else feedback.showMessage(resources.getString(R.string.crash_log_save_failed), isError = true, errorCode = "E-CRASH")
        }
    }

    val diagnosticLogExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val content = buildDiagnosticReport()
            val saved = withContext(Dispatchers.IO) {
                try {
                    val stream = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri)
                    stream?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) } != null
                } catch (_: java.io.IOException) { false }
                catch (_: SecurityException) { false }
            }
            if (saved) feedback.showMessage(resources.getString(R.string.diagnostic_log_saved))
            else feedback.showMessage(resources.getString(R.string.diagnostic_log_save_failed), isError = true, errorCode = "E-DIAG")
        }
    }

    val hasCrash = crashLogSizeBytes > 0L

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_diag_title),
        onBack = onBack,
    ) {
        item(key = "logs") {
            SettingsGroup(
                title = stringResource(R.string.settings_diag_section_logs),
                topPadding = 12.dp,
            ) {
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_report),
                    iconTone = if (hasCrash) SettingIconTone.WARNING else SettingIconTone.NEUTRAL,
                    title = stringResource(R.string.settings_crash_log),
                    summary = stringResource(
                        if (hasCrash) R.string.settings_crash_log_has_record
                        else R.string.crash_log_empty,
                    ),
                    trailing = {
                        StatusPillBadge(
                            text = if (hasCrash) CountFormat.formatBytes(crashLogSizeBytes) else stringResource(R.string.settings_crash_log_empty_short),
                            containerColor = if (hasCrash) semantic.warningContainer else scheme.surfaceContainerHigh,
                            contentColor = if (hasCrash) semantic.warning else scheme.onSurfaceContainerVariant,
                        )
                    },
                    onClick = {
                        scope.launch {
                            refreshCrashLog()
                            if (crashLogSizeBytes <= 0L) {
                                feedback.showMessage(resources.getString(R.string.crash_log_empty))
                            } else {
                                showCrashLogDialog = true
                            }
                        }
                    },
                )
                RowDivider()
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_file),
                    title = stringResource(R.string.settings_diagnostic_log),
                    summary = stringResource(R.string.settings_diagnostic_log_summary_short),
                    onClick = {
                        scope.launch {
                            val report = buildDiagnosticReport()
                            diagnosticLogSizeBytes = report.toByteArray(Charsets.UTF_8).size.toLong()
                            diagnosticLogEventCount = DiagnosticLog.eventCount()
                            showDiagnosticLogDialog = true
                        }
                    },
                )
            }
        }

        item(key = "tools") {
            SettingsGroup(title = stringResource(R.string.settings_diag_section_tools)) {
                SettingRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_refresh),
                    title = stringResource(R.string.settings_reload_apps_title),
                    summary = stringResource(R.string.settings_reload_apps_summary),
                    onClick = { showReloadAppsConfirm = true },
                )
            }
        }
    }

    CrashLogActionDialog(
        show = showCrashLogDialog,
        sizeBytes = crashLogSizeBytes,
        onToFile = {
            showCrashLogDialog = false
            scope.launch {
                refreshCrashLog()
                if (crashLogSizeBytes <= 0L) {
                    feedback.showMessage(resources.getString(R.string.crash_log_empty))
                    return@launch
                }
                val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
                runCatching {
                    crashLogExportLauncher.launch("candytick-crash-$stamp.log")
                }.onFailure {
                    feedback.showMessage(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
                }
            }
        },
        onToClipboard = {
            showCrashLogDialog = false
            scope.launch {
                val content = withContext(Dispatchers.IO) { app.container.cacheManager.readCrashLog() }
                if (content.isNullOrEmpty()) {
                    crashLogSizeBytes = 0L
                    feedback.showMessage(resources.getString(R.string.crash_log_empty))
                    return@launch
                }
                if (content.length > MAX_SHARED_TEXT_CHARS) {
                    feedback.showMessage(resources.getString(R.string.crash_log_too_large_for_clipboard), isError = true, errorCode = "E-CRASH")
                    return@launch
                }
                if (runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(null, content)) }.isSuccess) {
                    feedback.showMessage(resources.getString(R.string.toast_copied))
                } else {
                    feedback.showMessage(resources.getString(R.string.crash_log_save_failed), isError = true, errorCode = "E-CRASH")
                }
            }
        },
        onShare = {
            showCrashLogDialog = false
            scope.launch {
                val content = withContext(Dispatchers.IO) { app.container.cacheManager.readCrashLog() }
                if (content.isNullOrEmpty()) {
                    crashLogSizeBytes = 0L
                    feedback.showMessage(resources.getString(R.string.crash_log_empty))
                    return@launch
                }
                share(content)
            }
        },
        onClear = {
            showCrashLogDialog = false
            scope.launch {
                val cleared = withContext(Dispatchers.IO) { app.container.cacheManager.clearCrashLog() }
                refreshCrashLog()
                if (cleared) feedback.showMessage(resources.getString(R.string.crash_log_cleared))
                else feedback.showMessage(resources.getString(R.string.crash_log_clear_failed), isError = true, errorCode = "E-CRASH")
            }
        },
        onDismiss = { showCrashLogDialog = false },
    )

    LogActionDialog(
        show = showDiagnosticLogDialog,
        title = stringResource(R.string.settings_diagnostic_log),
        footnote = stringResource(
            R.string.diagnostic_log_footnote,
            CountFormat.formatBytes(diagnosticLogSizeBytes),
        ),
        clearText = stringResource(R.string.diagnostic_log_clear),
        showClear = diagnosticLogEventCount > 0,
        onToFile = {
            showDiagnosticLogDialog = false
            val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
            runCatching {
                diagnosticLogExportLauncher.launch("candytick-diagnostic-$stamp.log")
            }.onFailure {
                feedback.showMessage(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
            }
        },
        onToClipboard = {
            showDiagnosticLogDialog = false
            scope.launch {
                val content = buildDiagnosticReport()
                if (content.length > MAX_SHARED_TEXT_CHARS) {
                    feedback.showMessage(resources.getString(R.string.diagnostic_log_too_large_for_clipboard), isError = true, errorCode = "E-DIAG")
                    return@launch
                }
                if (runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(null, content)) }.isSuccess) {
                    feedback.showMessage(resources.getString(R.string.toast_copied))
                } else {
                    feedback.showMessage(resources.getString(R.string.diagnostic_log_save_failed), isError = true, errorCode = "E-DIAG")
                }
            }
        },
        onShare = {
            showDiagnosticLogDialog = false
            scope.launch { share(buildDiagnosticReport()) }
        },
        onClear = {
            showDiagnosticLogDialog = false
            scope.launch {
                val cleared = withContext(Dispatchers.IO) { DiagnosticLog.clear() }
                if (cleared) feedback.showMessage(resources.getString(R.string.diagnostic_log_cleared))
                else feedback.showMessage(resources.getString(R.string.diagnostic_log_clear_failed), isError = true, errorCode = "E-DIAG")
            }
        },
        onDismiss = { showDiagnosticLogDialog = false },
    )

    // 统一横排 CandyConfirmDialog 风格（对齐 ResetDefaultsSheet）
    CandyConfirmDialog(
        show = showReloadAppsConfirm,
        title = stringResource(R.string.settings_reload_apps_confirm_title),
        summary = stringResource(R.string.settings_reload_apps_confirm_summary),
        onDismissRequest = { showReloadAppsConfirm = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CandyConfirmButton(
                text = stringResource(R.string.action_cancel),
                onClick = { showReloadAppsConfirm = false },
                modifier = Modifier.weight(1f),
            )
            CandyConfirmButton(
                text = stringResource(R.string.settings_reload_apps_confirm_action),
                onClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                    showReloadAppsConfirm = false
                    scope.launch {
                        app.container.inspectReloadSignal.value = app.container.inspectReloadSignal.value + 1
                        val storePrefs = app.container.appStateStore.state.value.settings.storePrefs
                        if (storePrefs.isActive) {
                            app.container.installedAppCache.refresh(includeSystemApps = storePrefs.includeSystemApps)
                        }
                        feedback.showMessage(resources.getString(R.string.settings_reload_apps_done))
                    }
                },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Primary,
            )
        }
    }
}
