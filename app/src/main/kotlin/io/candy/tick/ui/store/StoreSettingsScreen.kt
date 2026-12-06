package io.candy.tick.ui.store

import io.candy.tick.util.runQuietly
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.model.AppState
import io.candy.tick.data.model.FdroidMirror
import io.candy.tick.data.model.withStorePreferenceFor
import io.candy.tick.data.store.PERM_GET_INSTALLED_APPS
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.StoreDescriptor
import io.candy.tick.data.store.StoreQuerySpeed
import io.candy.tick.data.store.StoreSystemAppPolicy
import io.candy.tick.data.store.needsInstalledAppsPermission
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.OptionRow
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SecondaryScrollToTopBar
import io.candy.tick.ui.common.longPressCopy
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.scrollToTop
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.common.isScrolledPastTop
import io.candy.tick.ui.common.topBarProgressiveBlur
import io.candy.tick.ui.settings.RowDivider
import io.candy.tick.ui.settings.SettingRow
import io.candy.tick.ui.settings.SettingsGroup
import io.candy.tick.ui.settings.SwitchRow
import io.candy.tick.ui.theme.ChipBlue
import io.candy.tick.ui.theme.ChipOrange
import io.candy.tick.ui.theme.ChipSlate
import io.candy.tick.ui.theme.ChipTeal
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.candy.tick.ui.theme.ChipViolet
import io.candy.tick.util.openAppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「设置 › 本机应用更新」子页：
 * - 复用主设置页统一视觉体系（SettingsGroup + 语义色图标芯片 + 缩进分隔线）；
 * - 商店来源拆为「手机厂商商店」与「第三方与开源商店」两张紧凑卡片，隐私说明收敛为右上「数据说明」弹层；
 * - 「来源优先级」下沉为带实时顺序预览的正式设置行；「已排除的应用」提供精致空态与全部恢复。
 */
@Composable
fun StoreSettingsScreen(
    onBack: () -> Unit,
    onOpenStoreUpdates: () -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val appContainer = remember(context) { (context.applicationContext as CandyTickApp).container }
    val stateStore = appContainer.appStateStore
    val installedCache = appContainer.installedAppCache
    val storeStateSliceFlow = remember(stateStore) {
        stateStore.state
            .map { it.settings.storePrefs to it.storeState }
            .distinctUntilChanged()
    }
    val initialSlice = remember(stateStore) {
        stateStore.state.value.let { it.settings.storePrefs to it.storeState }
    }
    val storeSlice by storeStateSliceFlow.collectAsStateWithLifecycle(initialValue = initialSlice)
    val (prefs, storeState) = storeSlice
    val storeChecking by appContainer.storeUpdateChecker.checking.collectAsStateWithLifecycle()
    val health = storeState.health
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()

    var permissionDenied by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(prefs.enabledStores.isNotEmpty()) {
        permissionDenied = prefs.enabledStores.isNotEmpty() && needsInstalledAppsPermission(context)
        onPauseOrDispose { }
    }
    val appListPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionDenied = !granted
        if (granted) {
            scope.launch {
                runQuietly { installedCache.refresh(stateStore.state.value.settings.storePrefs.includeSystemApps) }
            }
        }
    }
    fun requestAppListPermissionIfNeeded() {
        if (needsInstalledAppsPermission(context)) {
            appListPermLauncher.launch(PERM_GET_INSTALLED_APPS)
        }
    }

    var showExcludedSheet by remember { mutableStateOf(false) }
    var showMirrorSheet by remember { mutableStateOf(false) }
    var showPrioritySheet by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }

    val scheme = MiuixTheme.colorScheme
    val listState = rememberLazyListState()
    val pageBackdrop = if (isRuntimeShaderSupported()) rememberLayerBackdrop(backgroundColor = scheme.background) else null
    val scrolled by remember(listState) { derivedStateOf { listState.isScrolledPastTop } }

    val enabledSet = remember(prefs.enabledStores) { prefs.enabledStores.toSet() }
    val fdroidEnabled = StoreCatalog.ID_FDROID in enabledSet
    val oemStores = remember { StoreCatalog.all.filter { it.id in StoreSystemAppPolicy.OEM_STORE_IDS } }
    val otherStores = remember { StoreCatalog.all.filter { it.id !in StoreSystemAppPolicy.OEM_STORE_IDS } }

    fun updateCheckScope(transform: (AppState) -> AppState) {
        scope.launch {
            stateStore.update { old ->
                val next = transform(old)
                if (next == old) return@update old
                val before = old.settings.storePrefs
                val after = next.settings.storePrefs
                val invalidated = (before.enabledStores.toSet() - after.enabledStores.toSet()) +
                    if (before.fdroidMirror != after.fdroidMirror) setOf(StoreCatalog.ID_FDROID) else emptySet()
                val checks = if (invalidated.isEmpty()) next.storeState.sourceChecks else buildMap {
                    next.storeState.sourceChecks.forEach { (pkg, app) ->
                        val entries = app.sources - invalidated
                        if (entries.isNotEmpty()) put(pkg, app.copy(sources = entries))
                    }
                }
                next.copy(storeState = next.storeState.copy(
                    lastAttemptAt = null, lastCheckedAt = null, lastCheckComplete = null, lastFailedStoreIds = emptyList(),
                    sourceChecks = checks,
                ))
            }
        }
    }

    fun setIncludeSystemApps(enabled: Boolean) {
        if (enabled) requestAppListPermissionIfNeeded()
        updateCheckScope { st ->
            st.copy(settings = st.settings.copy(storePrefs = st.settings.storePrefs.copy(includeSystemApps = enabled)))
        }
    }

    fun toggleStore(storeId: String, enabled: Boolean) {
        if (enabled) requestAppListPermissionIfNeeded()
        updateCheckScope { st ->
            val p = st.settings.storePrefs
            val next = if (enabled) {
                val combined = (p.enabledStores + storeId).distinct()
                if (p.priorityCustomized) combined else StoreCatalog.sortByDefaultPriority(combined)
            } else {
                p.enabledStores.filterNot { it == storeId }
            }
            val nextHealth = if (enabled) st.storeState.health - storeId else st.storeState.health
            val nextCustomized = if (next.isEmpty()) false else p.priorityCustomized
            st.copy(
                settings = st.settings.copy(
                    storePrefs = p.copy(enabledStores = next, priorityCustomized = nextCustomized),
                ),
                storeState = st.storeState.copy(health = nextHealth),
            )
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .topBarProgressiveBlur(pageBackdrop, active = scrolled),
            ) {
                SecondaryScrollToTopBar(
                    title = stringResource(R.string.store_settings_title),
                    onBack = onBack,
                    onTitleClick = { scope.launch { listState.scrollToTop(motionEnabled) } },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            modifier = Modifier
                .fillMaxSize()
                .then(if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier),
        ) {
            item(key = "home_store_entry") {
                HomeStoreCard(
                    prefs = prefs,
                    storeState = storeState,
                    checking = storeChecking,
                    onClick = onOpenStoreUpdates,
                    alwaysShowWhenEnabled = true,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            if (permissionDenied && enabledSet.isNotEmpty()) {
                item(key = "permission_warning") {
                    Card(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        SettingRow(
                            title = stringResource(R.string.store_permission_needed),
                            summary = stringResource(R.string.store_permission_settings),
                            icon = ImageVector.vectorResource(R.drawable.ic_shield),
                            iconTint = ChipOrange,
                            onClick = {
                                context.openAppSettings(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.fromParts("package", context.packageName, null),
                                    ),
                                )
                            },
                        )
                    }
                }
            }

            item(key = "stores_oem") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.store_settings_oem_stores_section),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onBackgroundVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { showPrivacySheet = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_info),
                            contentDescription = null,
                            tint = scheme.onBackgroundVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.store_settings_data_note_action),
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onBackgroundVariant,
                        )
                    }
                }
                StoreListCard(
                    stores = oemStores,
                    enabledSet = enabledSet,
                    health = health,
                    onToggle = ::toggleStore,
                )
            }

            item(key = "stores_other") {
                Text(
                    text = stringResource(R.string.store_settings_other_stores_section),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onBackgroundVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
                )
                StoreListCard(
                    stores = otherStores,
                    enabledSet = enabledSet,
                    health = health,
                    onToggle = ::toggleStore,
                )
            }

            item(key = "check_settings_group") {
                SettingsGroup(title = stringResource(R.string.store_settings_behavior_section)) {
                    AnimatedVisibility(visible = prefs.enabledStores.size >= 2) {
                        Column {
                            SettingRow(
                                title = stringResource(R.string.store_priority_title),
                                summary = stringResource(R.string.store_priority_summary),
                                value = stringResource(R.string.store_priority_action),
                                icon = ImageVector.vectorResource(R.drawable.ic_sort),
                                iconTint = ChipViolet,
                                onClick = { showPrioritySheet = true },
                            )
                            RowDivider()
                        }
                    }
                    SwitchRow(
                        title = stringResource(R.string.store_settings_hide_home_card),
                        summary = stringResource(R.string.store_settings_hide_home_card_desc),
                        checked = prefs.hideHomeCardWhenUpToDate,
                        icon = ImageVector.vectorResource(R.drawable.ic_hide),
                        iconTint = ChipSlate,
                        onChange = { checked ->
                            scope.launch {
                                stateStore.update { st ->
                                    st.copy(
                                        settings = st.settings.copy(
                                            storePrefs = st.settings.storePrefs.copy(hideHomeCardWhenUpToDate = checked),
                                        ),
                                    )
                                }
                            }
                        },
                    )
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.store_settings_system_apps),
                        summary = stringResource(R.string.store_settings_system_apps_desc),
                        checked = prefs.includeSystemApps,
                        icon = ImageVector.vectorResource(R.drawable.ic_package),
                        iconTint = ChipBlue,
                        onChange = ::setIncludeSystemApps,
                    )
                    AnimatedVisibility(visible = fdroidEnabled) {
                        Column {
                            RowDivider()
                            SettingRow(
                                title = stringResource(R.string.store_fdroid_mirror_title),
                                value = if (prefs.fdroidMirror == FdroidMirror.TUNA) {
                                    stringResource(R.string.store_fdroid_mirror_tuna_short)
                                } else {
                                    stringResource(R.string.store_fdroid_mirror_official)
                                },
                                icon = ImageVector.vectorResource(R.drawable.ic_globe),
                                iconTint = ChipTeal,
                                onClick = { showMirrorSheet = true },
                            )
                        }
                    }
                    RowDivider()
                    SettingRow(
                        title = stringResource(R.string.store_settings_excluded_apps),
                        summary = stringResource(R.string.store_settings_excluded_apps_desc),
                        value = if (prefs.excludedPackages.isEmpty()) {
                            stringResource(R.string.store_settings_none)
                        } else {
                            stringResource(R.string.store_settings_excluded_short, prefs.excludedPackages.size)
                        },
                        icon = ImageVector.vectorResource(R.drawable.ic_close_circle),
                        iconTint = ChipOrange,
                        onClick = { showExcludedSheet = true },
                    )
                }
            }
        }
    }

    StorePrioritySheet(
        show = showPrioritySheet,
        enabledStores = prefs.enabledStores,
        onDismiss = { showPrioritySheet = false },
        onCommitOrder = { nextOrder ->
            scope.launch {
                stateStore.update { st ->
                    st.copy(
                        settings = st.settings.copy(
                            storePrefs = st.settings.storePrefs.copy(
                                enabledStores = nextOrder,
                                priorityCustomized = true,
                            ),
                        ),
                    )
                }
            }
        },
    )

    CandySheet(
        show = showPrivacySheet,
        title = stringResource(R.string.store_settings_data_note_title),
        onDismissRequest = { showPrivacySheet = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 18.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(sheetCardColor())
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Text(
                    text = stringResource(R.string.store_settings_privacy_note),
                    style = MiuixTheme.textStyles.body2,
                    color = scheme.onSurfaceContainerVariant,
                )
            }
        }
    }

    CandySheet(
        show = showMirrorSheet,
        title = stringResource(R.string.store_fdroid_mirror_title),
        onDismissRequest = { showMirrorSheet = false },
    ) {
        OptionRow(
            label = stringResource(R.string.store_fdroid_mirror_tuna_short),
            summary = stringResource(R.string.store_fdroid_mirror_tuna_desc),
            selected = prefs.fdroidMirror == FdroidMirror.TUNA,
            onClick = {
                showMirrorSheet = false
                updateCheckScope { st ->
                    st.copy(settings = st.settings.copy(storePrefs = st.settings.storePrefs.copy(fdroidMirror = FdroidMirror.TUNA)))
                }
            },
        )
        OptionRow(
            label = stringResource(R.string.store_fdroid_mirror_official),
            summary = stringResource(R.string.store_fdroid_mirror_official_desc),
            selected = prefs.fdroidMirror == FdroidMirror.OFFICIAL,
            onClick = {
                showMirrorSheet = false
                updateCheckScope { st ->
                    st.copy(settings = st.settings.copy(storePrefs = st.settings.storePrefs.copy(fdroidMirror = FdroidMirror.OFFICIAL)))
                }
            },
        )
        Spacer(Modifier.height(8.dp))
    }

    LaunchedEffect(showExcludedSheet) {
        if (showExcludedSheet) appContainer.storeUpdateChecker.reconcileTrackedPackages()
    }
    var excludedLabels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(prefs.excludedPackages, showExcludedSheet) {
        if (prefs.excludedPackages.isEmpty()) {
            excludedLabels = emptyMap()
            return@LaunchedEffect
        }
        if (!showExcludedSheet) {
            return@LaunchedEffect
        }
        excludedLabels = withContext(Dispatchers.IO) {
            prefs.excludedPackages.associateWith { pkg -> io.candy.tick.util.labelOf(context, pkg) ?: pkg }
        }
    }

    // 退场动画期间保留最后一次排除列表快照，避免点击「全部恢复」后滑出瞬间闪现空态
    var cachedExcluded by remember { mutableStateOf(prefs.excludedPackages) }
    if (showExcludedSheet) cachedExcluded = prefs.excludedPackages
    val shownExcluded = if (showExcludedSheet) prefs.excludedPackages else cachedExcluded

    CandySheet(
        show = showExcludedSheet,
        title = stringResource(R.string.store_settings_excluded_apps),
        onDismissRequest = { showExcludedSheet = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (shownExcluded.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(scheme.secondaryVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_hide),
                            contentDescription = null,
                            tint = scheme.onSurfaceContainerVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.store_settings_excluded_empty),
                        style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurfaceContainer,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.store_settings_excluded_empty_desc),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(sheetCardColor())
                        .verticalScroll(rememberScrollState()),
                ) {
                    val sortedExcluded = shownExcluded.sortedBy { excludedLabels[it] ?: it }
                    sortedExcluded.forEachIndexed { idx, pkg ->
                        if (idx > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(1.dp)
                                    .background(sheetDividerColor()),
                            )
                        }
                        ExcludedAppRow(
                            packageName = pkg,
                            displayName = excludedLabels[pkg] ?: pkg,
                            onRestore = {
                                scope.launch {
                                    stateStore.update { st ->
                                        st.withStorePreferenceFor(pkg) { p -> p.copy(excludedPackages = p.excludedPackages - pkg) }
                                    }
                                }
                            },
                        )
                    }
                }
                if (shownExcluded.size >= 2) {
                    SecondaryButton(
                        text = stringResource(R.string.store_settings_restore_all),
                        onClick = {
                            val previous = prefs.excludedPackages
                            showExcludedSheet = false
                            scope.launch {
                                stateStore.update { st ->
                                    previous.fold(st) { acc, pkg ->
                                        acc.withStorePreferenceFor(pkg) { p -> p.copy(excludedPackages = p.excludedPackages - pkg) }
                                    }
                                }
                            }
                            Feedback.show(
                                text = resources.getQuantityString(R.plurals.store_settings_restored_all_toast, previous.size, previous.size),
                                actionLabel = resources.getString(R.string.undo),
                                onAction = {
                                    scope.launch {
                                        stateStore.update { st ->
                                            previous.fold(st) { acc, pkg ->
                                                acc.withStorePreferenceFor(pkg) { p -> p.copy(excludedPackages = p.excludedPackages + pkg) }
                                            }
                                        }
                                    }
                                },
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreListCard(
    stores: List<StoreDescriptor>,
    enabledSet: Set<String>,
    health: Map<String, io.candy.tick.data.model.StoreHealth>,
    onToggle: (String, Boolean) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            stores.forEachIndexed { idx, desc ->
                val isOn = desc.id in enabledSet
                if (idx > 0) StoreRowDivider()
                StoreToggleRow(
                    desc = desc,
                    checked = isOn,
                    autoDisabled = !isOn && health[desc.id]?.autoDisabled == true,
                    onCheckedChange = { onToggle(desc.id, it) },
                )
            }
        }
    }
}

@Composable
private fun ExcludedAppRow(
    packageName: String,
    displayName: String,
    onRestore: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val icon = io.candy.tick.ui.common.rememberAppIcon(packageName)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
    ) {
        StoreAppIconSlot(icon = icon, size = 36.dp, corner = 10.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurfaceContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (displayName != packageName) {
                Text(
                    text = packageName,
                    style = MiuixTheme.textStyles.footnote2,
                    color = scheme.onSurfaceContainerVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.longPressCopy(stringResource(R.string.copy_label_package_name), packageName),
                )
            }
        }
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onRestore)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.store_settings_restore),
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                color = scheme.primaryVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun StoreRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(MiuixTheme.colorScheme.dividerLine),
    )
}

@Composable
private fun StoreToggleRow(
    desc: StoreDescriptor,
    checked: Boolean,
    autoDisabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val summary = when {
        !desc.implemented -> stringResource(R.string.store_tag_coming_soon)
        autoDisabled -> stringResource(R.string.store_tag_auto_paused)
        desc.speed == StoreQuerySpeed.LOCAL_INDEX -> stringResource(R.string.store_tag_local_index)
        desc.speed == StoreQuerySpeed.SLOW_PER_APP -> stringResource(R.string.store_tag_per_app)
        else -> null
    }
    BasicComponent(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (desc.implemented) 1f else 0.45f),
        title = stringResource(desc.nameRes),
        summary = summary,
        summaryColor = if (autoDisabled) {
            BasicComponentDefaults.summaryColor(color = scheme.error)
        } else {
            BasicComponentDefaults.summaryColor()
        },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        enabled = desc.implemented,
        onClick = if (desc.implemented) ({ onCheckedChange(!checked) }) else null,
        endActions = {
            if (desc.implemented) {
                Switch(checked = checked, onCheckedChange = onCheckedChange)
            }
        },
    )
}
