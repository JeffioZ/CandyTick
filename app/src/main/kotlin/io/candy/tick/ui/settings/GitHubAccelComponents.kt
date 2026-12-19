package io.candy.tick.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.accel.AccelProbeResult
import io.candy.tick.data.accel.AccelProbeStatus
import io.candy.tick.data.model.AccelNode
import io.candy.tick.data.model.AccelNodeSource
import io.candy.tick.data.model.AccelRoutingMode
import io.candy.tick.data.model.GitHubAccelerationPreferences
import io.candy.tick.data.model.parseAccelNodeInputs
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.CandyExpandableVisibility
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.core.ui.showMessage
import io.candy.tick.ui.common.rememberFeedbackController
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.SecondaryButton
import io.candy.tick.ui.common.SheetCard
import io.candy.tick.ui.common.SheetDestructiveAction
import io.candy.tick.ui.common.downloadActionTransition
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetDividerColor
import io.candy.tick.ui.common.statusTextTransition
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.MonoTokenStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val LATENCY_GOOD_MAX_MS = 350
private const val MAX_IMPORT_FILE_BYTES = 512 * 1024

@Composable
internal fun DirectBaselineRow(
    probe: AccelProbeResult,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val motion = rememberMotionEnabled()
    val title = stringResource(R.string.accel_download_direct)
    val shortStatus = accelShortLatencyLabel(probe)
    val readableStatus = accelDetailedStatusLabel(probe)
    val statusColor by animateColorAsState(
        targetValue = accelStatusColor(probe, semantic, scheme),
        animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
        label = "directBaselineStatusColor",
    )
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
        AnimatedContent(
            targetState = shortStatus,
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = { statusTextTransition(motion) },
            label = "directBaselineStatus",
        ) { shown ->
            Text(
                text = shown,
                style = MonoTokenStyle,
                color = statusColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun NodeRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 34.dp, end = 16.dp),
        thickness = CandyStroke.Hairline,
    )
}

@Composable
internal fun AccelNodeRow(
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
    val motion = rememberMotionEnabled()
    val sourceLabel = accelSourceLabel(node.source)
    val shortStatus = accelShortLatencyLabel(probe)
    val readableStatus = accelDetailedStatusLabel(probe)
    val statusColor by animateColorAsState(
        targetValue = accelStatusColor(probe, semantic, scheme),
        animationSpec = if (motion) tween(Motion.PHASE, easing = Motion.Decelerate) else snap(),
        label = "accelNodeStatusColor",
    )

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
                .background(statusColor),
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
        AnimatedContent(
            targetState = shortStatus,
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = { statusTextTransition(motion) },
            label = "accelNodeStatus",
        ) { shown ->
            Text(
                text = shown,
                style = MonoTokenStyle,
                color = statusColor,
                maxLines = 1,
                softWrap = false,
            )
        }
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
internal fun AccelNodeDetailSheet(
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
                            leadingIcon = R.drawable.ic_bolt,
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
                            leadingIcon = R.drawable.ic_clipboard,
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
internal fun AddAccelNodesSheet(
    show: Boolean,
    existingUrls: Set<String>,
    onDismiss: () -> Unit,
    onAddNodes: (List<String>, Int) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val feedback = rememberFeedbackController()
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
                    leadingIcon = R.drawable.ic_import,
                    onClick = {
                        runCatching {
                            filePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }.onFailure {
                            feedback.showMessage(resources.getString(R.string.file_picker_unavailable), isError = true, errorCode = "E-PICK")
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    text = stringResource(R.string.accel_add_confirm),
                    leadingIcon = R.drawable.ic_add,
                    onClick = { submitText(draft) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun RemoteSubscriptionSheet(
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
                leadingIcon = R.drawable.ic_refresh,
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
