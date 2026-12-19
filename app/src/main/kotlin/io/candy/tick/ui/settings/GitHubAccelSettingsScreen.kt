package io.candy.tick.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.candy.tick.CandyTickApp
import io.candy.tick.R
import io.candy.tick.data.accel.AccelProbeResult
import io.candy.tick.data.accel.AccelProbeStatus
import io.candy.tick.data.accel.AccelRuntimeState
import io.candy.tick.data.model.AccelNode
import io.candy.tick.data.model.AccelNodeSource
import io.candy.tick.data.model.AccelRoutingMode
import io.candy.tick.data.model.AccelScope
import io.candy.tick.data.model.GitHubAccelerationPreferences
import io.candy.tick.data.model.normalizeAccelNodeUrl
import io.candy.tick.data.model.parseAccelNodeInputs
import io.candy.tick.ui.common.CandyConfirmButton
import io.candy.tick.ui.common.CandyConfirmDialog
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.CandyExpandableVisibility
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.CompactTextAction
import io.candy.tick.ui.common.Feedback
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SheetCard
import io.candy.tick.ui.common.SheetDestructiveAction
import io.candy.tick.ui.common.TextActionInset
import io.candy.tick.ui.common.compactTouchHeight
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.theme.CandyCard
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.MonoTokenStyle
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val COLLAPSED_NODE_LIMIT = 6
private const val LATENCY_GOOD_MAX_MS = 350
private const val MAX_IMPORT_FILE_BYTES = 512 * 1024

/**
 * 「设置 › 核心服务 › GitHub 加速」二级设置页：
 * - 总开关默认关闭，首次开启自动并发测速；
 * - 复用 SettingsSubpageScaffold、CandyDropdownRow、CandyExpandableVisibility 与 CandyDialog；
 * - 节点列表默认展示前 6 项并支持平滑展开/收起，三类节点按来源分级提供浮层操作。
 */
@Composable
fun GitHubAccelSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = remember(context) { context.applicationContext as CandyTickApp }
    val repository = app.container.repoRepository
    val engine = app.container.githubAccelEngine
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberMotionEnabled()
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current

    val accelFlow = remember(app) {
        app.container.appStateStore.state
            .map { it.settings.githubAccel }
            .distinctUntilChanged()
    }
    val initialPrefs = remember(app) { app.container.appStateStore.state.value.settings.githubAccel }
    val prefs by accelFlow.collectAsStateWithLifecycle(initialValue = initialPrefs)
    val runtime by engine.runtime.collectAsStateWithLifecycle()

    var nodesExpanded by rememberSaveable { mutableStateOf(false) }
    var activeNodeId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var showSubSheet by rememberSaveable { mutableStateOf(false) }
    var showRestoreConfirm by rememberSaveable { mutableStateOf(false) }

    fun updateAccel(transform: (GitHubAccelerationPreferences) -> GitHubAccelerationPreferences) {
        scope.launch {
            repository.updateSettings { s ->
                val next = transform(s.githubAccel)
                if (next == s.githubAccel) s else s.copy(githubAccel = next)
            }
        }
    }

    val orderedNodes = remember(prefs.nodes, runtime) {
        engine.orderedNodesForDisplay(prefs, runtime)
    }
    val fastest = remember(prefs, runtime) { engine.fastestAvailableNode(prefs, runtime) }
    val subNodesCount = remember(prefs.nodes) { prefs.nodes.count { it.source == AccelNodeSource.SUBSCRIPTION } }

    // 进入页面或开启总开关时，若尚未测速或超过 15 分钟 TTL 则静默自动补测（不弹 Toast）
    LaunchedEffect(prefs.enabled) {
        if (prefs.enabled) {
            engine.triggerAutoTestIfStale()
        }
    }

    // 仅在用户主动点击「测速」完成后播报轻提示
    var announceTestDone by remember { mutableStateOf(false) }
    var prevTesting by remember { mutableStateOf(runtime.testing) }
    LaunchedEffect(runtime.testing) {
        if (prevTesting && !runtime.testing && announceTestDone && runtime.testDone >= runtime.testTotal && runtime.testTotal > 0) {
            val okCount = prefs.nodes.count { node ->
                (prefs.routingMode == AccelRoutingMode.FIXED_NODE || node.enabled) &&
                    runtime.effectiveProbe(node.id).status == AccelProbeStatus.AVAILABLE
            }
            Feedback.show(
                if (okCount > 0) resources.getString(R.string.accel_test_done_available, okCount)
                else resources.getString(R.string.accel_test_done_none),
            )
            announceTestDone = false
        } else if (!runtime.testing) {
            announceTestDone = false
        }
        prevTesting = runtime.testing
    }

    val allDisabledInAuto = prefs.routingMode == AccelRoutingMode.AUTO_FASTEST && prefs.nodes.none { it.enabled }
    val fixedNode = if (prefs.routingMode == AccelRoutingMode.FIXED_NODE) {
        prefs.nodes.find { it.id == prefs.fixedNodeId }
            ?: fastest?.first
            ?: prefs.nodes.firstOrNull { it.enabled }
    } else null
    val fixedNodeProbe = fixedNode?.let { runtime.effectiveProbe(it.id) }
    val fixedNodeBad = fixedNodeProbe != null && (
        fixedNodeProbe.status == AccelProbeStatus.TIMEOUT ||
            fixedNodeProbe.status == AccelProbeStatus.BLOCKED ||
            fixedNodeProbe.status == AccelProbeStatus.COOLING
        )
    val warnMessage = when {
        allDisabledInAuto -> stringResource(R.string.accel_warn_all_disabled)
        fixedNodeBad -> stringResource(R.string.accel_warn_fixed_unavailable)
        else -> null
    }

    SettingsSubpageScaffold(
        title = stringResource(R.string.settings_github_accel),
        onBack = onBack,
    ) {
        // 1. 总开关卡
        item(key = "master_toggle") {
            CandyCard(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                SwitchRow(
                    title = stringResource(R.string.accel_master_title),
                    summary = stringResource(
                        when {
                            !prefs.enabled -> R.string.accel_master_summary_off
                            prefs.scope == AccelScope.DOWNLOADS_ONLY -> R.string.accel_master_summary_on_downloads
                            else -> R.string.accel_master_summary_on
                        },
                    ),
                    checked = prefs.enabled,
                    icon = ImageVector.vectorResource(R.drawable.ic_rocket),
                    iconTone = if (prefs.enabled) SettingIconTone.ACCENT else SettingIconTone.NEUTRAL,
                    onChange = { nextEnabled ->
                        if (nextEnabled) {
                            updateAccel { it.copy(enabled = true) }
                        } else {
                            announceTestDone = false
                            engine.stopSpeedTest()
                            updateAccel { it.copy(enabled = false) }
                        }
                    },
                )
            }
        }

        // 2-4. 开启后的配置体（总开关关闭时平滑收起）
        item(key = "accel_body") {
            CandyExpandableVisibility(
                visible = prefs.enabled,
                motionEnabled = motionEnabled,
                expandFrom = Alignment.Top,
                shrinkTowards = Alignment.Top,
                exitFadeDuration = Motion.PHASE,
                label = "accelSettingsBody",
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 2. 连接方式
                    SettingsGroup(title = stringResource(R.string.accel_group_connection)) {
                        val scopeEntries = listOf(AccelScope.ALL, AccelScope.DOWNLOADS_ONLY)
                        val scopeItems = listOf(
                            DropdownItem(
                                text = stringResource(R.string.accel_scope_all),
                                summary = stringResource(R.string.accel_scope_all_desc),
                            ),
                            DropdownItem(
                                text = stringResource(R.string.accel_scope_downloads),
                                summary = stringResource(R.string.accel_scope_downloads_desc),
                            ),
                        )
                        CandyDropdownRow(
                            title = stringResource(R.string.accel_scope_title),
                            items = scopeItems,
                            selectedIndex = scopeEntries.indexOf(prefs.scope).coerceAtLeast(0),
                            onSelectedIndexChange = { idx ->
                                val picked = scopeEntries.getOrNull(idx) ?: return@CandyDropdownRow
                                if (picked != prefs.scope) {
                                    updateAccel { it.copy(scope = picked) }
                                }
                            },
                            icon = ImageVector.vectorResource(R.drawable.ic_globe),
                        )
                        RowDivider()
                        val modeEntries = listOf(AccelRoutingMode.AUTO_FASTEST, AccelRoutingMode.FIXED_NODE)
                        val modeItems = listOf(
                            DropdownItem(
                                text = stringResource(R.string.accel_mode_auto),
                                summary = stringResource(R.string.accel_mode_auto_desc),
                            ),
                            DropdownItem(
                                text = stringResource(R.string.accel_mode_fixed),
                                summary = stringResource(R.string.accel_mode_fixed_desc),
                            ),
                        )
                        CandyDropdownRow(
                            title = stringResource(R.string.accel_node_selection),
                            items = modeItems,
                            selectedIndex = modeEntries.indexOf(prefs.routingMode).coerceAtLeast(0),
                            onSelectedIndexChange = { idx ->
                                val picked = modeEntries.getOrNull(idx) ?: return@CandyDropdownRow
                                if (picked != prefs.routingMode) {
                                    updateAccel { cur ->
                                        val nextFixed = if (picked == AccelRoutingMode.FIXED_NODE) {
                                            cur.fixedNodeId?.takeIf { id -> cur.nodes.any { it.id == id } }
                                                ?: fastest?.first?.id
                                                ?: cur.nodes.firstOrNull { it.enabled }?.id
                                                ?: cur.nodes.firstOrNull()?.id
                                        } else cur.fixedNodeId
                                        cur.copy(routingMode = picked, fixedNodeId = nextFixed)
                                    }
                                }
                            },
                            icon = ImageVector.vectorResource(R.drawable.ic_sliders_horizontal),
                        )
                        RowDivider()
                        SwitchRow(
                            title = stringResource(R.string.accel_fallback_title),
                            summary = stringResource(R.string.accel_fallback_summary),
                            checked = prefs.fallbackToDirect,
                            icon = ImageVector.vectorResource(R.drawable.ic_shield),
                            onChange = { next -> updateAccel { it.copy(fallbackToDirect = next) } },
                        )
                    }

                    // 3. 加速节点
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 20.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SmallTitle(
                                text = stringResource(R.string.accel_group_nodes),
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { heading() },
                                insideMargin = PaddingValues(start = 12.dp),
                            )
                            val testLabel = if (runtime.testing) {
                                stringResource(R.string.accel_testing_progress, runtime.testDone, runtime.testTotal)
                            } else {
                                stringResource(R.string.accel_test_speed)
                            }
                            CompactTextAction(
                                onClick = {
                                    if (runtime.testing) {
                                        announceTestDone = false
                                        engine.stopSpeedTest()
                                    } else {
                                        announceTestDone = true
                                        engine.startSpeedTest()
                                    }
                                },
                                alignment = Alignment.CenterEnd,
                                spacing = 4.dp,
                                modifier = Modifier
                                    .compactTouchHeight(26.dp)
                                    .offset(x = TextActionInset),
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(
                                        if (runtime.testing) R.drawable.ic_stop_fill else R.drawable.ic_bolt,
                                    ),
                                    contentDescription = null,
                                    tint = scheme.primaryVariant,
                                    modifier = Modifier.size(if (runtime.testing) 13.dp else 14.dp),
                                )
                                Text(
                                    text = testLabel,
                                    style = MiuixTheme.textStyles.subtitle.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.primaryVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }

                        val hasOverflow = orderedNodes.size > COLLAPSED_NODE_LIMIT
                        val headNodes = if (hasOverflow) orderedNodes.take(COLLAPSED_NODE_LIMIT) else orderedNodes
                        val tailNodes = if (hasOverflow) orderedNodes.drop(COLLAPSED_NODE_LIMIT) else emptyList()

                        CandyCard(modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // 首行固定「GitHub 直连」测速基准对比行（与节点行同源 L1 底 + 6dp 状态圆点 + 34dp 缩进线）
                                    DirectBaselineRow(probe = runtime.directProbe)

                                    if (orderedNodes.isEmpty()) {
                                        NodeRowDivider()
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 20.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.accel_nodes_empty),
                                                style = MiuixTheme.textStyles.body2,
                                                color = scheme.onSurfaceContainerVariant,
                                            )
                                        }
                                    } else {
                                        NodeRowDivider()
                                        headNodes.forEachIndexed { idx, node ->
                                            if (idx > 0) NodeRowDivider()
                                            AccelNodeRow(
                                                node = node,
                                                probe = runtime.effectiveProbe(node.id),
                                                routingMode = prefs.routingMode,
                                                selectedFixed = fixedNode?.id == node.id,
                                                onClick = { activeNodeId = node.id },
                                                onToggle = { enabled ->
                                                    updateAccel { cur ->
                                                        cur.copy(
                                                            nodes = cur.nodes.map {
                                                                if (it.id == node.id) it.copy(enabled = enabled) else it
                                                            },
                                                        )
                                                    }
                                                },
                                                onSelectFixed = {
                                                    updateAccel { it.copy(fixedNodeId = node.id) }
                                                },
                                            )
                                        }

                                        if (hasOverflow) {
                                            CandyExpandableVisibility(
                                                visible = nodesExpanded,
                                                motionEnabled = motionEnabled,
                                                expandFrom = Alignment.Top,
                                                shrinkTowards = Alignment.Top,
                                                exitFadeDuration = Motion.PHASE,
                                                label = "accelExtraNodes",
                                            ) {
                                                Column(modifier = Modifier.fillMaxWidth()) {
                                                    tailNodes.forEach { node ->
                                                        NodeRowDivider()
                                                        AccelNodeRow(
                                                            node = node,
                                                            probe = runtime.effectiveProbe(node.id),
                                                            routingMode = prefs.routingMode,
                                                            selectedFixed = fixedNode?.id == node.id,
                                                            onClick = { activeNodeId = node.id },
                                                            onToggle = { enabled ->
                                                                updateAccel { cur ->
                                                                    cur.copy(
                                                                        nodes = cur.nodes.map {
                                                                            if (it.id == node.id) it.copy(enabled = enabled) else it
                                                                        },
                                                                    )
                                                                }
                                                            },
                                                            onSelectFixed = {
                                                                updateAccel { it.copy(fixedNodeId = node.id) }
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 16.dp),
                                                thickness = CandyStroke.Hairline,
                                            )
                                            val arrowRotation by animateFloatAsState(
                                                targetValue = if (nodesExpanded) 180f else 0f,
                                                animationSpec = if (motionEnabled) {
                                                    tween(Motion.PANEL, easing = Motion.Decelerate)
                                                } else snap(),
                                                label = "accelExpandArrow",
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clickable(role = Role.Button) { nodesExpanded = !nodesExpanded }
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = if (nodesExpanded) {
                                                        stringResource(R.string.accel_collapse_nodes)
                                                    } else {
                                                        stringResource(R.string.accel_show_more_nodes, tailNodes.size)
                                                    },
                                                    style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                                                    color = scheme.primaryVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Icon(
                                                    imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                                                    contentDescription = null,
                                                    tint = scheme.primaryVariant,
                                                    modifier = Modifier
                                                        .size(14.dp)
                                                        .graphicsLayer { rotationZ = arrowRotation },
                                                )
                                            }
                                        }
                                    }
                                }

                                // 顶缘覆盖式 2dp 扫描进度条（零布局位移，仅纯淡入淡出）
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = runtime.testing,
                                    enter = if (motionEnabled) fadeIn(tween(Motion.MICRO)) else EnterTransition.None,
                                    exit = if (motionEnabled) fadeOut(tween(Motion.PHASE)) else ExitTransition.None,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .fillMaxWidth(),
                                    label = "accelProbeOverlayBar",
                                ) {
                                    val fraction = if (runtime.testTotal > 0) {
                                        (runtime.testDone.toFloat() / runtime.testTotal.toFloat()).coerceIn(0f, 1f)
                                    } else 0f
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        height = 2.dp,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        // 异常预警条（自动模式全关 / 固定节点不可用）
                        CandyExpandableVisibility(
                            visible = warnMessage != null,
                            motionEnabled = motionEnabled,
                            expandFrom = Alignment.Top,
                            shrinkTowards = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .clip(RoundedCornerShape(CandyRadius.Control))
                                    .background(semantic.warningContainer)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = warnMessage.orEmpty(),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = semantic.warning,
                                )
                            }
                        }
                    }

                    // 4. 节点管理
                    SettingsGroup(title = stringResource(R.string.accel_group_manage)) {
                        SettingRow(
                            title = stringResource(R.string.accel_add_nodes),
                            icon = ImageVector.vectorResource(R.drawable.ic_add),
                            onClick = { showAddSheet = true },
                        )
                        RowDivider()
                        SettingRow(
                            title = stringResource(R.string.accel_remote_sub),
                            value = if (prefs.subscriptionUrl.isNotBlank()) {
                                stringResource(R.string.accel_remote_sub_count, subNodesCount)
                            } else {
                                stringResource(R.string.token_unset)
                            },
                            icon = ImageVector.vectorResource(R.drawable.ic_broadcast),
                            onClick = { showSubSheet = true },
                        )
                        RowDivider()
                        SettingRow(
                            title = stringResource(R.string.accel_restore_defaults),
                            icon = ImageVector.vectorResource(R.drawable.ic_reset),
                            onClick = {
                                if (prefs.isBuiltInAtDefault()) {
                                    Feedback.show(resources.getString(R.string.accel_already_default))
                                } else {
                                    showRestoreConfirm = true
                                }
                            },
                        )
                    }

                    // 安全提示底注
                    Text(
                        text = stringResource(R.string.accel_security_footer),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurfaceContainerVariant,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
            }
        }
    }

    // ── 节点详情浮层（冻结末帧防退场塌陷） ──
    val liveActiveNode = activeNodeId?.let { id -> prefs.nodes.find { it.id == id } }
    var frozenNode by remember { mutableStateOf<AccelNode?>(null) }
    if (liveActiveNode != null) frozenNode = liveActiveNode
    val sheetNode = liveActiveNode ?: frozenNode
    if (sheetNode != null) {
        AccelNodeDetailSheet(
            show = liveActiveNode != null,
            node = sheetNode,
            probe = runtime.effectiveProbe(sheetNode.id),
            onDismiss = { activeNodeId = null },
            onTestSingle = {
                engine.testSingleNode(sheetNode.id)
                return@AccelNodeDetailSheet
            },
            onCopy = {
                clipboard?.setPrimaryClip(ClipData.newPlainText(null, sheetNode.url))
                activeNodeId = null
                Feedback.show(resources.getString(R.string.accel_copied))
            },
            onSaveEdit = { newUrl ->
                val normalized = normalizeAccelNodeUrl(newUrl) ?: return@AccelNodeDetailSheet false
                if (prefs.nodes.any { it.id != sheetNode.id && it.url == normalized }) return@AccelNodeDetailSheet false
                if (normalized != sheetNode.url) {
                    engine.clearNodeRuntime(sheetNode.id)
                }
                updateAccel { cur ->
                    cur.copy(nodes = cur.nodes.map { if (it.id == sheetNode.id) it.copy(url = normalized) else it })
                }
                activeNodeId = null
                Feedback.show(resources.getString(R.string.accel_node_updated))
                true
            },
            onDelete = {
                val removed = sheetNode
                val removedIdx = prefs.nodes.indexOfFirst { it.id == removed.id }
                updateAccel { cur ->
                    val nextList = cur.nodes.filterNot { it.id == removed.id }
                    val nextFixed = if (cur.fixedNodeId == removed.id) nextList.firstOrNull()?.id else cur.fixedNodeId
                    cur.copy(nodes = nextList, fixedNodeId = nextFixed)
                }
                activeNodeId = null
                Feedback.show(
                    text = resources.getString(R.string.accel_node_removed),
                    actionLabel = resources.getString(R.string.undo),
                    onAction = {
                        updateAccel { cur ->
                            if (cur.nodes.any { it.id == removed.id }) cur
                            else {
                                val mutable = cur.nodes.toMutableList()
                                val insertIdx = removedIdx.coerceIn(0, mutable.size)
                                mutable.add(insertIdx, removed)
                                cur.copy(nodes = mutable)
                            }
                        }
                    },
                )
            },
        )
    }

    // ── 添加节点浮层 ──
    AddAccelNodesSheet(
        show = showAddSheet,
        existingUrls = remember(prefs.nodes) { prefs.nodes.map { it.url }.toSet() },
        onDismiss = { showAddSheet = false },
        onAddNodes = { newUrls, skippedCount ->
            val newNodes = newUrls.map { url ->
                AccelNode(
                    id = "custom_${UUID.randomUUID()}",
                    url = url,
                    source = AccelNodeSource.CUSTOM,
                    enabled = true,
                )
            }
            updateAccel { cur -> cur.copy(nodes = newNodes + cur.nodes) }
            showAddSheet = false
            Feedback.show(
                if (skippedCount > 0) resources.getString(R.string.accel_added_with_skip, newNodes.size, skippedCount)
                else resources.getString(R.string.accel_added, newNodes.size),
            )
        },
    )

    // ── 远程订阅浮层 ──
    RemoteSubscriptionSheet(
        show = showSubSheet,
        currentUrl = prefs.subscriptionUrl,
        onDismiss = { showSubSheet = false },
        onUpdate = { url ->
            val result = engine.fetchRemoteSubscription(url)
            val fetched = result.getOrNull()
            if (fetched != null) {
                var syncedCount = 0
                repository.updateSettings { s ->
                    val cur = s.githubAccel
                    val nonSub = cur.nodes.filter { it.source != AccelNodeSource.SUBSCRIPTION }
                    val existingUrls = nonSub.map { it.url }.toSet()
                    val dedupedSub = fetched.filterNot { it.url in existingUrls }
                    syncedCount = dedupedSub.size
                    val nextNodes = nonSub + dedupedSub
                    val nextFixed = if (nextNodes.any { it.id == cur.fixedNodeId }) cur.fixedNodeId
                    else nextNodes.firstOrNull { it.enabled }?.id ?: nextNodes.firstOrNull()?.id
                    s.copy(
                        githubAccel = cur.copy(
                            subscriptionUrl = url.trim(),
                            nodes = nextNodes,
                            fixedNodeId = nextFixed,
                        ),
                    )
                }
                showSubSheet = false
                Feedback.show(resources.getString(R.string.accel_sub_updated, syncedCount))
                null
            } else {
                resources.getString(R.string.accel_sub_fetch_failed)
            }
        },
        onRemove = {
            updateAccel { cur ->
                val remaining = cur.nodes.filter { it.source != AccelNodeSource.SUBSCRIPTION }
                val nextFixed = if (remaining.any { it.id == cur.fixedNodeId }) cur.fixedNodeId
                else remaining.firstOrNull { it.enabled }?.id ?: remaining.firstOrNull()?.id
                cur.copy(subscriptionUrl = "", nodes = remaining, fixedNodeId = nextFixed)
            }
            showSubSheet = false
            Feedback.show(resources.getString(R.string.accel_sub_removed))
        },
    )

    // ── 恢复默认节点确认框 ──
    CandyConfirmDialog(
        show = showRestoreConfirm,
        title = stringResource(R.string.accel_restore_confirm_title),
        summary = stringResource(R.string.accel_restore_confirm_summary),
        onDismissRequest = { showRestoreConfirm = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CandyConfirmButton(
                text = stringResource(R.string.cancel),
                onClick = { showRestoreConfirm = false },
                modifier = Modifier.weight(1f),
            )
            CandyConfirmButton(
                text = stringResource(R.string.accel_restore_confirm_action),
                role = GlassDialogButtonRole.Primary,
                onClick = {
                    updateAccel { it.withRestoredBuiltInNodes() }
                    showRestoreConfirm = false
                    Feedback.show(resources.getString(R.string.accel_restored))
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DirectBaselineRow(
    probe: AccelProbeResult,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val title = stringResource(R.string.accel_download_direct)
    val shortStatus = accelShortLatencyLabel(probe)
    val readableStatus = accelDetailedStatusLabel(probe)
    val statusColor = accelStatusColor(probe, semantic, scheme)
    val rowA11y = stringResource(R.string.accel_direct_a11y, title, readableStatus)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics(mergeDescendants = true) { contentDescription = rowA11y }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(statusColor),
        )
        Text(
            text = title,
            style = MiuixTheme.textStyles.headline1,
            color = scheme.onSurfaceContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = shortStatus,
            style = MonoTokenStyle,
            color = statusColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun NodeRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 34.dp, end = 16.dp),
        thickness = CandyStroke.Hairline,
    )
}

@Composable
private fun AccelNodeRow(
    node: AccelNode,
    probe: AccelProbeResult,
    routingMode: AccelRoutingMode,
    selectedFixed: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onSelectFixed: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val sourceLabel = accelSourceLabel(node.source)
    val shortStatus = accelShortLatencyLabel(probe)
    val readableStatus = accelDetailedStatusLabel(probe)
    val dotColor = accelStatusColor(probe, semantic, scheme)
    val latencyColor = accelStatusColor(probe, semantic, scheme)

    val rowA11y = stringResource(R.string.accel_node_a11y, node.host, sourceLabel, readableStatus)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = rowA11y }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = node.host,
                style = MiuixTheme.textStyles.headline1,
                color = scheme.onSurfaceContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sourceLabel,
                style = MiuixTheme.textStyles.footnote2,
                color = scheme.onSurfaceContainerVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = shortStatus,
            style = MonoTokenStyle,
            color = latencyColor,
            maxLines = 1,
            softWrap = false,
        )
        if (routingMode == AccelRoutingMode.FIXED_NODE) {
            RadioButton(
                selected = selectedFixed,
                onClick = onSelectFixed,
            )
        } else {
            Switch(
                checked = node.enabled,
                onCheckedChange = onToggle,
            )
        }
    }
}

@Composable
private fun AccelNodeDetailSheet(
    show: Boolean,
    node: AccelNode,
    probe: AccelProbeResult,
    onDismiss: () -> Unit,
    onTestSingle: suspend () -> Unit,
    onCopy: () -> Unit,
    onSaveEdit: (String) -> Boolean,
    onDelete: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val motion = rememberMotionEnabled()
    var testingSingle by remember { mutableStateOf(false) }
    var editing by remember(node.id, show) { mutableStateOf(false) }
    var editDraft by remember(node.id, show) { mutableStateOf(node.url) }
    var editError by remember(node.id, show) { mutableStateOf<String?>(null) }

    CandyDialog(
        show = show,
        onDismissRequest = onDismiss,
        title = if (editing) stringResource(R.string.accel_edit_node) else node.host,
    ) {
        AnimatedContent(
            targetState = editing,
            transitionSpec = { downloadActionTransition(duration = if (motion) Motion.PHASE else 0, clip = false) },
            label = "accelNodeDetailMode",
        ) { isEditing ->
            if (isEditing) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CandyTextField(
                            value = editDraft,
                            onValueChange = {
                                editDraft = it
                                editError = null
                            },
                            label = stringResource(R.string.accel_node_url_label),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        CandyExpandableVisibility(visible = editError != null) {
                            Text(
                                text = editError.orEmpty(),
                                style = MiuixTheme.textStyles.footnote1,
                                color = semantic.error,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = { editing = false },
                            modifier = Modifier.weight(1f),
                        )
                        PrimaryButton(
                            text = stringResource(R.string.accel_save_edit),
                            onClick = {
                                if (!onSaveEdit(editDraft)) {
                                    editError = resources.getString(R.string.accel_invalid_url_inline)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                val statusColor = accelStatusColor(probe, semantic, scheme)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SheetCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.accel_node_url_label),
                                    style = MiuixTheme.textStyles.body2,
                                    color = scheme.onSurfaceContainerVariant,
                                )
                                Text(
                                    text = node.url,
                                    style = MonoTokenStyle,
                                    color = scheme.onSurfaceContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            HorizontalDivider(thickness = CandyStroke.Hairline, color = sheetDividerColor())
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.accel_node_status_label),
                                    style = MiuixTheme.textStyles.body2,
                                    color = scheme.onSurfaceContainerVariant,
                                )
                                Text(
                                    text = accelDetailedStatusLabel(probe),
                                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                    color = statusColor,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PrimaryButton(
                            text = stringResource(R.string.accel_test_single),
                            busyText = if (testingSingle) stringResource(R.string.accel_testing_single) else null,
                            onClick = {
                                if (testingSingle) return@PrimaryButton
                                testingSingle = true
                                scope.launch {
                                    try {
                                        onTestSingle()
                                    } finally {
                                        testingSingle = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = stringResource(R.string.accel_copy_url),
                            onClick = onCopy,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    when (node.source) {
                        AccelNodeSource.CUSTOM -> {
                            SecondaryButton(
                                text = stringResource(R.string.accel_edit_node),
                                onClick = {
                                    editDraft = node.url
                                    editError = null
                                    editing = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            SheetDestructiveAction(
                                text = stringResource(R.string.accel_delete_node),
                                onClick = onDelete,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        AccelNodeSource.BUILT_IN -> {
                            Text(
                                text = stringResource(R.string.accel_builtin_hint),
                                style = MiuixTheme.textStyles.footnote1,
                                color = scheme.onSurfaceContainerVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                        AccelNodeSource.SUBSCRIPTION -> {
                            Text(
                                text = stringResource(R.string.accel_sub_node_hint),
                                style = MiuixTheme.textStyles.footnote1,
                                color = scheme.onSurfaceContainerVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddAccelNodesSheet(
    show: Boolean,
    existingUrls: Set<String>,
    onDismiss: () -> Unit,
    onAddNodes: (List<String>, Int) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val semantic = LocalCandySemanticColors.current
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable(show) { mutableStateOf("") }
    var inlineError by remember(show) { mutableStateOf<String?>(null) }

    fun submitText(raw: String) {
        val (parsed, parseSkipped) = parseAccelNodeInputs(raw)
        val fresh = parsed.filterNot { it in existingUrls }
        val totalSkipped = parseSkipped + (parsed.size - fresh.size)
        if (fresh.isEmpty()) {
            inlineError = resources.getString(R.string.accel_add_invalid_inline)
            return
        }
        onAddNodes(fresh, totalSkipped)
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        io.candy.tick.data.accel.GitHubAccelerationEngine
                            .readBoundedBytes(input, MAX_IMPORT_FILE_BYTES)
                            ?.toString(Charsets.UTF_8)
                    }
                }.getOrNull()
            }
            if (content.isNullOrBlank()) {
                inlineError = resources.getString(R.string.accel_import_file_failed)
            } else {
                submitText(content)
            }
        }
    }

    CandyDialog(
        show = show,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.accel_add_nodes),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CandyTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        inlineError = null
                    },
                    label = stringResource(R.string.accel_add_placeholder),
                    singleLine = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 108.dp),
                )
                CandyExpandableVisibility(visible = inlineError != null) {
                    Text(
                        text = inlineError.orEmpty(),
                        style = MiuixTheme.textStyles.footnote1,
                        color = semantic.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SecondaryButton(
                    text = stringResource(R.string.accel_import_file),
                    onClick = {
                        runCatching {
                            filePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }.onFailure {
                            Feedback.show(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    text = stringResource(R.string.accel_add_confirm),
                    onClick = { submitText(draft) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RemoteSubscriptionSheet(
    show: Boolean,
    currentUrl: String,
    onDismiss: () -> Unit,
    onUpdate: suspend (String) -> String?,
    onRemove: () -> Unit,
) {
    val resources = LocalResources.current
    val semantic = LocalCandySemanticColors.current
    val scope = rememberCoroutineScope()
    var urlDraft by remember(show, currentUrl) { mutableStateOf(currentUrl) }
    var inlineError by remember(show) { mutableStateOf<String?>(null) }
    var updating by remember(show) { mutableStateOf(false) }

    CandyDialog(
        show = show,
        onDismissRequest = { if (!updating) onDismiss() },
        title = stringResource(R.string.accel_remote_sub),
        summary = stringResource(R.string.accel_remote_sub_desc),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CandyTextField(
                    value = urlDraft,
                    onValueChange = {
                        urlDraft = it
                        inlineError = null
                    },
                    label = stringResource(R.string.accel_remote_sub_placeholder),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                CandyExpandableVisibility(visible = inlineError != null) {
                    Text(
                        text = inlineError.orEmpty(),
                        style = MiuixTheme.textStyles.footnote1,
                        color = semantic.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            PrimaryButton(
                text = stringResource(R.string.accel_remote_sub_update),
                busyText = if (updating) stringResource(R.string.accel_remote_sub_updating) else null,
                onClick = {
                    val trimmed = urlDraft.trim()
                    if (!trimmed.startsWith("https://", ignoreCase = true)) {
                        inlineError = resources.getString(R.string.accel_invalid_url_inline)
                        return@PrimaryButton
                    }
                    if (updating) return@PrimaryButton
                    updating = true
                    inlineError = null
                    scope.launch {
                        try {
                            val err = onUpdate(trimmed)
                            if (err != null) inlineError = err
                        } finally {
                            updating = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            if (currentUrl.isNotBlank()) {
                SheetDestructiveAction(
                    text = stringResource(R.string.accel_remote_sub_remove),
                    onClick = { if (!updating) onRemove() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun accelSourceLabel(source: AccelNodeSource): String = stringResource(
    when (source) {
        AccelNodeSource.BUILT_IN -> R.string.accel_source_builtin
        AccelNodeSource.CUSTOM -> R.string.accel_source_custom
        AccelNodeSource.SUBSCRIPTION -> R.string.accel_source_sub
    },
)

@Composable
private fun accelShortLatencyLabel(probe: AccelProbeResult): String = when (probe.status) {
    AccelProbeStatus.AVAILABLE -> probe.latencyMs?.let { stringResource(R.string.accel_latency_ms, it) } ?: "—"
    AccelProbeStatus.TIMEOUT -> stringResource(R.string.accel_status_timeout)
    AccelProbeStatus.BLOCKED -> stringResource(R.string.accel_status_blocked)
    AccelProbeStatus.COOLING -> stringResource(R.string.accel_status_cooling)
    AccelProbeStatus.UNTESTED -> "—"
}

@Composable
private fun accelDetailedStatusLabel(probe: AccelProbeResult): String = when (probe.status) {
    AccelProbeStatus.AVAILABLE -> probe.latencyMs?.let { stringResource(R.string.accel_detail_available, it) }
        ?: stringResource(R.string.accel_detail_untested)
    AccelProbeStatus.TIMEOUT -> stringResource(R.string.accel_detail_timeout)
    AccelProbeStatus.BLOCKED -> stringResource(R.string.accel_detail_blocked)
    AccelProbeStatus.COOLING -> stringResource(R.string.accel_detail_cooling)
    AccelProbeStatus.UNTESTED -> stringResource(R.string.accel_detail_untested)
}

@Composable
private fun accelStatusColor(
    probe: AccelProbeResult,
    semantic: io.candy.tick.ui.theme.CandySemanticColors,
    scheme: top.yukonga.miuix.kmp.theme.Colors,
): Color = when (probe.status) {
    AccelProbeStatus.AVAILABLE -> if ((probe.latencyMs ?: Int.MAX_VALUE) <= LATENCY_GOOD_MAX_MS) {
        semantic.success
    } else {
        semantic.warning
    }
    AccelProbeStatus.COOLING -> semantic.warning
    AccelProbeStatus.TIMEOUT, AccelProbeStatus.BLOCKED -> semantic.error
    AccelProbeStatus.UNTESTED -> scheme.onSurfaceContainerVariant
}

/** 供「设置 › 核心服务」一级入口行复用的状态摘要格式化函数。 */
@Composable
internal fun githubAccelEntrySummary(
    prefs: GitHubAccelerationPreferences,
    fastestMs: Int?,
): String = when {
    !prefs.enabled -> stringResource(R.string.store_settings_off)
    prefs.routingMode == AccelRoutingMode.FIXED_NODE -> {
        val picked = prefs.nodes.find { it.id == prefs.fixedNodeId }
            ?: prefs.nodes.firstOrNull { it.enabled }
        picked?.host ?: stringResource(R.string.accel_mode_fixed)
    }
    fastestMs != null -> stringResource(R.string.accel_entry_auto_ms, fastestMs)
    else -> stringResource(R.string.accel_mode_auto)
}
