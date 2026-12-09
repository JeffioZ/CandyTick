package io.candy.tick.ui.store

import io.candy.tick.util.runQuietly
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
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
import io.candy.tick.ui.common.sheetCardBorderColor
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.common.candyScrollBar
import io.candy.tick.ui.common.topEdgeFeather
import io.candy.tick.ui.common.topFeatherProgress
import io.candy.tick.ui.settings.RowDivider
import io.candy.tick.ui.settings.SettingIconTone
import io.candy.tick.ui.settings.SettingRow
import io.candy.tick.ui.settings.SettingsGroup
import io.candy.tick.ui.settings.SwitchRow
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandySpacing
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.candy.tick.util.openAppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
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
    val health = storeState.health
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()

    var permissionDenied by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(prefs.isActive) {
        permissionDenied = prefs.isActive && needsInstalledAppsPermission(context)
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
                    .background(scheme.background),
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
                start = CandySpacing.ScreenHorizontal,
                end = CandySpacing.ScreenHorizontal,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            modifier = Modifier
                .fillMaxSize()
                .candyScrollBar(
                    state = listState,
                    trackPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 32.dp,
                    ),
                )
                .topEdgeFeather(
                    progress = { topFeatherProgress(listState) },
                    topOffset = padding.calculateTopPadding(),
                ),
        ) {
            item(key = "master_toggle") {
                CandyCard(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    SwitchRow(
                        title = stringResource(R.string.store_settings_master_toggle),
                        summary = stringResource(R.string.store_settings_master_toggle_desc),
                        checked = prefs.enabled,
                        icon = ImageVector.vectorResource(R.drawable.ic_package),
                        onChange = { nextEnabled ->
                            if (nextEnabled && prefs.enabledStores.isNotEmpty()) {
                                requestAppListPermissionIfNeeded()
                            }
                            scope.launch {
                                stateStore.update { st ->
                                    st.copy(
                                        settings = st.settings.copy(
                                            storePrefs = st.settings.storePrefs.copy(enabled = nextEnabled),
                                        ),
                                    )
                                }
                            }
                        },
                    )
                }
            }

            item(key = "store_settings_body") {
                val panelEnter = if (motionEnabled) {
                    expandVertically(tween(io.candy.tick.ui.common.Motion.PANEL, easing = io.candy.tick.ui.common.Motion.Decelerate)) +
                        fadeIn(tween(io.candy.tick.ui.common.Motion.MICRO))
                } else EnterTransition.None
                val panelExit = if (motionEnabled) {
                    shrinkVertically(tween(io.candy.tick.ui.common.Motion.PANEL, easing = io.candy.tick.ui.common.Motion.Decelerate)) +
                        fadeOut(tween(io.candy.tick.ui.common.Motion.MICRO))
                } else ExitTransition.None

                val bodyEnter = if (motionEnabled) {
                    fadeIn(tween(io.candy.tick.ui.common.Motion.PHASE, easing = io.candy.tick.ui.common.Motion.Decelerate))
                } else EnterTransition.None
                val bodyExit = if (motionEnabled) {
                    fadeOut(tween(io.candy.tick.ui.common.Motion.MICRO))
                } else ExitTransition.None

                AnimatedVisibility(
                    visible = prefs.enabled,
                    enter = bodyEnter,
                    exit = bodyExit,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (permissionDenied && enabledSet.isNotEmpty()) {
                            CandyCard(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                SettingRow(
                                    title = stringResource(R.string.store_permission_needed),
                                    summary = stringResource(R.string.store_permission_settings),
                                    icon = ImageVector.vectorResource(R.drawable.ic_shield),
                                    iconTone = SettingIconTone.WARNING,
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

                        // 在 48dp 热区内让文字靠下留 8dp 底距（上约 22dp / 下 8dp），与下方「其他应用商店」20dp/8dp 视觉齐平，且右缘对齐卡片
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 0.dp, top = 0.dp, bottom = 0.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.store_settings_oem_stores_section),
                                style = MiuixTheme.textStyles.subtitle,
                                color = scheme.onBackgroundVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = 8.dp),
                            )
                            io.candy.tick.ui.common.CompactTextAction(
                                onClick = { showPrivacySheet = true },
                                modifier = Modifier.offset(x = io.candy.tick.ui.common.TextActionInset),
                                hitAreaPadding = PaddingValues(bottom = 3.dp),
                                alignment = Alignment.BottomEnd,
                                spacing = 4.dp,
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

                        Text(
                            text = stringResource(R.string.store_settings_other_stores_section),
                            style = MiuixTheme.textStyles.subtitle,
                            color = scheme.onBackgroundVariant,
                            modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp),
                        )
                        StoreListCard(
                            stores = otherStores,
                            enabledSet = enabledSet,
                            health = health,
                            onToggle = ::toggleStore,
                        )

                        SettingsGroup(title = stringResource(R.string.store_settings_behavior_section)) {
                            AnimatedVisibility(
                                visible = prefs.enabledStores.size >= 2,
                                enter = panelEnter,
                                exit = panelExit,
                            ) {
                                Column {
                                    SettingRow(
                                        title = stringResource(R.string.store_priority_title),
                                        summary = stringResource(R.string.store_priority_summary),
                                        icon = ImageVector.vectorResource(R.drawable.ic_list_numbers),
                                        onClick = { showPrioritySheet = true },
                                    )
                                    RowDivider()
                                }
                            }
                            SwitchRow(
                                title = stringResource(R.string.store_settings_system_apps),
                                summary = stringResource(R.string.store_settings_system_apps_desc),
                                checked = prefs.includeSystemApps,
                                icon = ImageVector.vectorResource(R.drawable.ic_package),
                                onChange = ::setIncludeSystemApps,
                            )
                            AnimatedVisibility(
                                visible = fdroidEnabled,
                                enter = panelEnter,
                                exit = panelExit,
                            ) {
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
                                icon = ImageVector.vectorResource(R.drawable.ic_hide),
                                onClick = { showExcludedSheet = true },
                            )
                        }
                    }
                }
            }
        }
    }

    StorePrioritySheet(
        show = showPrioritySheet,
        enabledStores = prefs.enabledStores,
        isCustomized = prefs.priorityCustomized,
        onDismiss = { showPrioritySheet = false },
        onCommitOrder = { nextOrder ->
            val isDefault = nextOrder == StoreCatalog.sortByDefaultPriority(nextOrder)
            scope.launch {
                stateStore.update { st ->
                    st.copy(
                        settings = st.settings.copy(
                            storePrefs = st.settings.storePrefs.copy(
                                enabledStores = nextOrder,
                                priorityCustomized = !isDefault,
                            ),
                        ),
                    )
                }
            }
        },
        onResetDefault = { defaultOrder ->
            scope.launch {
                stateStore.update { st ->
                    st.copy(
                        settings = st.settings.copy(
                            storePrefs = st.settings.storePrefs.copy(
                                enabledStores = defaultOrder,
                                priorityCustomized = false,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
        ) {
            val noteShape = RoundedCornerShape(CandyRadius.Control)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(noteShape)
                    .background(sheetCardColor(), noteShape)
                    .border(CandyStroke.Hairline, sheetCardBorderColor(), noteShape)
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

    val dismissMirror = io.candy.tick.ui.common.rememberDelayedDismiss(showMirrorSheet) {
        showMirrorSheet = false
    }
    CandySheet(
        show = showMirrorSheet,
        title = stringResource(R.string.store_fdroid_mirror_title),
        onDismissRequest = { showMirrorSheet = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 4.dp, bottom = 16.dp),
        ) {
            OptionRow(
                label = stringResource(R.string.store_fdroid_mirror_tuna_short),
                summary = stringResource(R.string.store_fdroid_mirror_tuna_desc),
                selected = prefs.fdroidMirror == FdroidMirror.TUNA,
                onClick = {
                    dismissMirror {
                        updateCheckScope { st ->
                            st.copy(settings = st.settings.copy(storePrefs = st.settings.storePrefs.copy(fdroidMirror = FdroidMirror.TUNA)))
                        }
                    }
                },
            )
            OptionRow(
                label = stringResource(R.string.store_fdroid_mirror_official),
                summary = stringResource(R.string.store_fdroid_mirror_official_desc),
                selected = prefs.fdroidMirror == FdroidMirror.OFFICIAL,
                onClick = {
                    dismissMirror {
                        updateCheckScope { st ->
                            st.copy(settings = st.settings.copy(storePrefs = st.settings.storePrefs.copy(fdroidMirror = FdroidMirror.OFFICIAL)))
                        }
                    }
                },
            )
        }
    }

    LaunchedEffect(showExcludedSheet) {
        if (showExcludedSheet) appContainer.storeUpdateChecker.reconcileTrackedPackages()
    }
    var excludedLabels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(prefs.excludedPackages, showExcludedSheet) {
        if (!showExcludedSheet) return@LaunchedEffect
        val missing = prefs.excludedPackages.filter { it !in excludedLabels }
        if (missing.isEmpty()) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            missing.associateWith { pkg -> io.candy.tick.util.labelOf(context, pkg) ?: pkg }
        }
        excludedLabels = excludedLabels + loaded
    }

    // 退场动画期间保留最后一次排除列表快照，避免点击「全部恢复」后滑出瞬间闪现空态
    var cachedExcluded by remember { mutableStateOf(prefs.excludedPackages) }
    androidx.compose.runtime.SideEffect {
        if (showExcludedSheet) cachedExcluded = prefs.excludedPackages
    }
    val shownExcluded = if (showExcludedSheet) prefs.excludedPackages else cachedExcluded
    val sortedExcluded = remember(shownExcluded, excludedLabels) {
        shownExcluded.sortedBy { excludedLabels[it] ?: it }
    }
    // 列表删行（N→N-1, N≥2）时保留刚移除的项 180ms 走淡出收拢动效；1→0 直接由外层 AnimatedContent 原地交叉融合
    var renderedExcluded by remember { mutableStateOf(sortedExcluded) }
    LaunchedEffect(sortedExcluded, showExcludedSheet, motionEnabled) {
        if (!showExcludedSheet || !motionEnabled || sortedExcluded.isEmpty()) {
            renderedExcluded = sortedExcluded
            return@LaunchedEffect
        }
        val currentSet = sortedExcluded.toSet()
        val hasRemoved = renderedExcluded.any { it !in currentSet }
        if (!hasRemoved) {
            renderedExcluded = sortedExcluded
        } else {
            // 保留已移除项的当前位置参与退场，同时合入可能新增的项
            val merged = buildList {
                renderedExcluded.forEach { add(it) }
                sortedExcluded.forEach { if (it !in this) add(it) }
            }
            renderedExcluded = merged
            kotlinx.coroutines.delay(310L)
            renderedExcluded = sortedExcluded
        }
    }

    val dismissExcludedAll = io.candy.tick.ui.common.rememberDelayedDismiss(
        show = showExcludedSheet,
        delayMillis = 100L,
    ) {
        showExcludedSheet = false
    }
    CandySheet(
        show = showExcludedSheet,
        title = stringResource(R.string.store_settings_excluded_apps),
        onDismissRequest = { showExcludedSheet = false },
    ) {
        val cardShape = RoundedCornerShape(CandyRadius.Control)
        val rowExit = if (motionEnabled) {
            fadeOut(tween(105, easing = io.candy.tick.ui.common.Motion.Decelerate)) +
                shrinkVertically(
                    animationSpec = tween(180, delayMillis = 90, easing = io.candy.tick.ui.common.Motion.Decelerate),
                    shrinkTowards = Alignment.Top,
                )
        } else ExitTransition.None
        val buttonEnter = if (motionEnabled) {
            expandVertically(tween(io.candy.tick.ui.common.Motion.PANEL, easing = io.candy.tick.ui.common.Motion.Decelerate)) +
                fadeIn(tween(io.candy.tick.ui.common.Motion.MICRO))
        } else EnterTransition.None
        val buttonExit = if (motionEnabled) {
            fadeOut(tween(105, easing = io.candy.tick.ui.common.Motion.Decelerate)) +
                shrinkVertically(
                    animationSpec = tween(180, delayMillis = 90, easing = io.candy.tick.ui.common.Motion.Decelerate),
                    shrinkTowards = Alignment.Top,
                )
        } else ExitTransition.None

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
        ) {
            // 列表态与空态共用同一张外层内嵌卡（单行 62dp 与空态 62dp 等高）；外框不叠 animateContentSize，避免与行内 shrinkVertically 打架
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .clip(cardShape)
                    .background(sheetCardColor(), cardShape)
                    .border(CandyStroke.Hairline, sheetCardBorderColor(), cardShape),
            ) {
                AnimatedContent(
                    targetState = shownExcluded.isEmpty(),
                    transitionSpec = {
                        if (motionEnabled) {
                            // Material Fade-Through：80ms 淡出接 140ms 淡入，零文字重影且外框全程等高稳态
                            (fadeIn(tween(140, delayMillis = 80, easing = io.candy.tick.ui.common.Motion.Decelerate)) togetherWith
                                fadeOut(tween(80, easing = io.candy.tick.ui.common.Motion.Decelerate)))
                                .using(
                                    SizeTransform(clip = true) { _, _ ->
                                        tween(io.candy.tick.ui.common.Motion.PANEL, easing = io.candy.tick.ui.common.Motion.Decelerate)
                                    },
                                )
                        } else {
                            (EnterTransition.None togetherWith ExitTransition.None).using(null)
                        }
                    },
                    label = "excludedSheetState",
                ) { isEmpty ->
                    if (isEmpty) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 62.dp)
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(R.drawable.ic_hide),
                                    contentDescription = null,
                                    tint = scheme.onSurfaceContainerVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.store_settings_excluded_empty),
                                        style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                                        color = scheme.onSurfaceContainer,
                                    )
                                    Text(
                                        text = stringResource(R.string.store_settings_excluded_empty_desc),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = scheme.onSurfaceContainerVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        val activeSet = shownExcluded
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            val listItems = if (renderedExcluded.isEmpty()) sortedExcluded else renderedExcluded
                            val lastActivePkg = listItems.lastOrNull { it in activeSet }
                            listItems.forEach { pkg ->
                                androidx.compose.runtime.key(pkg) {
                                    val isVisible = pkg in activeSet
                                    AnimatedVisibility(
                                        visible = isVisible,
                                        enter = EnterTransition.None,
                                        exit = rowExit,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                                        ) {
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
                                            if (pkg != lastActivePkg && lastActivePkg != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp)
                                                        .height(CandyStroke.Hairline)
                                                        .background(sheetDividerColor()),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = shownExcluded.size >= 2,
                enter = buttonEnter,
                exit = buttonExit,
            ) {
                SecondaryButton(
                    text = stringResource(R.string.store_settings_restore_all),
                    onClick = {
                        val previous = prefs.excludedPackages
                        dismissExcludedAll {
                            // 锁住退场快照后再清数据，避免确认拍期间列表突变或闪空态
                            cachedExcluded = previous
                            scope.launch {
                                if (motionEnabled) kotlinx.coroutines.delay(180L)
                                stateStore.update { st ->
                                    previous.fold(st) { acc, pkg ->
                                        acc.withStorePreferenceFor(pkg) { p -> p.copy(excludedPackages = p.excludedPackages - pkg) }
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
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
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
    CandyCard(modifier = Modifier.fillMaxWidth()) {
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
    val dark = io.candy.tick.ui.theme.LocalDarkTheme.current
    val icon = io.candy.tick.ui.common.rememberAppIcon(packageName)
    val pillShape = RoundedCornerShape(CandyRadius.Pill)
    val pillBaseBg = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainer
    val (press, pillBg) = io.candy.tick.ui.common.rememberRowPressTint(surface = pillBaseBg)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
    ) {
        StoreAppIconSlot(icon = icon, size = 36.dp, corner = 10.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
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
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(
                    interactionSource = press,
                    indication = null,
                    role = Role.Button,
                    onClick = onRestore,
                )
                .padding(start = 4.dp, end = 8.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(pillBg, pillShape)
                    .border(CandyStroke.Hairline, sheetCardBorderColor(), pillShape)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.store_settings_restore),
                    style = io.candy.tick.ui.theme.LabelStrongStyle,
                    color = scheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun StoreRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(CandyStroke.Hairline)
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
    val semantic = LocalCandySemanticColors.current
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
            .alpha(if (desc.implemented) 1f else 0.45f)
            .then(
                if (desc.implemented) {
                    Modifier.semantics(mergeDescendants = true) {
                        role = Role.Switch
                        toggleableState = ToggleableState(checked)
                    }
                } else Modifier,
            ),
        title = stringResource(desc.nameRes),
        summary = summary,
        summaryColor = if (autoDisabled) {
            BasicComponentDefaults.summaryColor(color = semantic.error)
        } else {
            BasicComponentDefaults.summaryColor()
        },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        enabled = desc.implemented,
        onClick = if (desc.implemented) ({ onCheckedChange(!checked) }) else null,
        endActions = {
            if (desc.implemented) {
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        },
    )
}
