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
import top.yukonga.miuix.kmp.squircle.squircleSurface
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
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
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
    val feedback = rememberFeedbackController()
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
            feedback.showMessage(
                if (okCount > 0) resources.getQuantityString(R.plurals.accel_test_done_available, okCount, okCount)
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
                        modifier = Modifier.fillMaxWidth(),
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
                                                        androidx.compose.ui.res.pluralStringResource(R.plurals.accel_show_more_nodes, tailNodes.size, tailNodes.size)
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
                                    .semantics { liveRegion = LiveRegionMode.Polite }
                                    .squircleSurface(
                                        color = semantic.warningContainer,
                                        cornerRadius = CandyRadius.Control,
                                    )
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
                                androidx.compose.ui.res.pluralStringResource(R.plurals.accel_remote_sub_count, subNodesCount, subNodesCount)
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
                                    feedback.showMessage(resources.getString(R.string.accel_already_default))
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
                feedback.showMessage(resources.getString(R.string.accel_copied))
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
                feedback.showMessage(resources.getString(R.string.accel_node_updated))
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
                feedback.showMessage(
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
            feedback.showMessage(
                if (skippedCount > 0) resources.getQuantityString(R.plurals.accel_added_with_skip, newNodes.size, newNodes.size, skippedCount)
                else resources.getQuantityString(R.plurals.accel_added, newNodes.size, newNodes.size),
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
                feedback.showMessage(resources.getQuantityString(R.plurals.accel_sub_updated, syncedCount, syncedCount))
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
            feedback.showMessage(resources.getString(R.string.accel_sub_removed))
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
                    feedback.showMessage(resources.getString(R.string.accel_restored))
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
