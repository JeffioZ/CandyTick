package io.candy.tick.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.translation.TranslationPresets
import io.candy.tick.data.translation.Translator
import io.candy.tick.data.model.TranslationConfig
import io.candy.tick.ui.common.CandyDialog
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.InlineErrorRow
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.PrimaryButton
import io.candy.tick.ui.common.TextFieldActionButton
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.sheetCardBorderColor
import io.candy.tick.ui.common.sheetCardColor
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TranslationSettingsSheet(
    show: Boolean,
    config: TranslationConfig,
    hasKey: Boolean,
    onReadApiKey: suspend () -> String,
    onFetchBalance: suspend (providerId: String, baseUrl: String, apiKey: String) -> String?,
    onVerifyAndSave: suspend (providerId: String, baseUrl: String, model: String, apiKey: String) -> SettingsViewModel.TranslationSaveResult,
    onRemoveKey: suspend () -> Boolean,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val keyFocus = remember { FocusRequester() }
    val urlFocus = remember { FocusRequester() }
    val modelFocus = remember { FocusRequester() }

    var providerId by rememberSaveable { mutableStateOf(config.providerId) }
    var baseUrl by rememberSaveable { mutableStateOf(config.baseUrl) }
    var model by rememberSaveable { mutableStateOf(config.model) }
    var customUrlDraft by rememberSaveable { mutableStateOf("") }
    var customModelDraft by rememberSaveable { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var savedApiKey by remember { mutableStateOf("") }
    var keyEdited by remember { mutableStateOf(false) }
    var loadedForOpen by rememberSaveable { mutableStateOf(false) }
    var loadingKey by remember { mutableStateOf(false) }
    var keyVisible by remember { mutableStateOf(false) }
    var advancedOpen by rememberSaveable { mutableStateOf(false) }
    var verifying by remember { mutableStateOf(false) }
    var removingInProgress by remember { mutableStateOf(false) }
    var verifyJob by remember { mutableStateOf<Job?>(null) }
    var statusFeedback by remember { mutableStateOf<TranslationFeedback?>(null) }
    var settled by remember { mutableStateOf(false) }
    var balanceText by remember { mutableStateOf<String?>(null) }

    val msgVerified = stringResource(R.string.translation_verified)
    val msgRemoved = stringResource(R.string.translation_removed)
    val msgInvalidKey = stringResource(R.string.translation_err_invalid_key)
    val msgModelNotFound = stringResource(R.string.translation_err_model)
    val msgRateLimited = stringResource(R.string.translation_err_rate_limit)
    val msgNetworkErr = stringResource(R.string.translation_err_network)
    val msgSaveFailed = stringResource(R.string.translation_err_save_failed)
    val msgIncomplete = stringResource(R.string.translation_err_incomplete)

    fun cancelPendingVerify() {
        verifyJob?.cancel()
        verifyJob = null
        verifying = false
        removingInProgress = false
    }

    LaunchedEffect(show) {
        if (!show) {
            cancelPendingVerify()
            loadingKey = false
            loadedForOpen = false
            return@LaunchedEffect
        }
        if (loadedForOpen) {
            // 配置变更（如旋转/折叠屏展开）后保留非敏感草稿；明文 API Key 不进 savedInstanceState，需按需从 KeyStore 回填
            if (hasKey && apiKey.isEmpty() && !keyEdited) {
                loadingKey = true
                val storedKey = onReadApiKey()
                loadingKey = false
                savedApiKey = storedKey
                if (!keyEdited) apiKey = storedKey
            }
            return@LaunchedEffect
        }
        loadedForOpen = true
        providerId = config.providerId
        baseUrl = config.baseUrl
        model = config.model
        if (config.providerId == TranslationPresets.ID_CUSTOM) {
            customUrlDraft = config.baseUrl
            customModelDraft = config.model
        } else {
            customUrlDraft = ""
            customModelDraft = ""
        }
        advancedOpen = config.providerId == TranslationPresets.ID_CUSTOM
        apiKey = ""
        savedApiKey = ""
        keyEdited = false
        keyVisible = false
        verifying = false
        statusFeedback = null
        settled = false
        balanceText = null
        loadingKey = hasKey
        val storedKey = onReadApiKey()
        loadingKey = false
        savedApiKey = storedKey
        if (!keyEdited) {
            apiKey = storedKey
        }
        if (storedKey.isBlank() && !keyEdited) {
            delay(150)
            try { keyFocus.requestFocus() } catch (_: Exception) {}
        } else if (storedKey.isNotBlank()) {
            val fetched = onFetchBalance(config.providerId, config.baseUrl, storedKey)
            if (providerId == config.providerId && baseUrl.trim().equals(config.baseUrl.trim(), ignoreCase = true)) {
                balanceText = fetched
            }
        }
    }

    fun removeKey() {
        if (loadingKey || verifying || removingInProgress || !hasKey) return
        focusManager.clearFocus()
        keyboard?.hide()
        cancelPendingVerify()
        removingInProgress = true
        verifyJob = scope.launch {
            try {
                val ok = onRemoveKey()
                if (ok) {
                    apiKey = ""
                    savedApiKey = ""
                    keyEdited = false
                    balanceText = null
                    statusFeedback = TranslationFeedback(TranslationFeedbackKind.REMOVED, msgRemoved)
                    settled = true
                } else {
                    statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, msgSaveFailed)
                }
            } finally {
                removingInProgress = false
            }
        }
    }

    fun submit() {
        if (loadingKey || verifying || removingInProgress) return
        focusManager.clearFocus()
        keyboard?.hide()
        if (settled) {
            onDismiss()
            return
        }
        val trimmedKey = apiKey.trim()
        val trimmedUrl = baseUrl.trim()
        val trimmedModel = model.trim()
        if (trimmedKey.isEmpty()) {
            statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, msgIncomplete)
            return
        }
        if (Translator.chatCompletionsUrl(trimmedUrl) == null || trimmedModel.isEmpty()) {
            advancedOpen = true
            statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, msgIncomplete)
            return
        }
        cancelPendingVerify()
        verifying = true
        statusFeedback = null
        verifyJob = scope.launch {
            try {
                when (val res = onVerifyAndSave(providerId, trimmedUrl, trimmedModel, trimmedKey)) {
                    SettingsViewModel.TranslationSaveResult.Saved -> {
                        verifying = false
                        savedApiKey = trimmedKey
                        keyEdited = false
                        statusFeedback = TranslationFeedback(TranslationFeedbackKind.VERIFIED, msgVerified)
                        settled = true
                        balanceText = onFetchBalance(providerId, trimmedUrl, trimmedKey)
                    }
                    SettingsViewModel.TranslationSaveResult.InvalidKey ->
                        statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, msgInvalidKey)
                    SettingsViewModel.TranslationSaveResult.ModelNotFound ->
                        statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, msgModelNotFound)
                    SettingsViewModel.TranslationSaveResult.RateLimited ->
                        statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, msgRateLimited)
                    SettingsViewModel.TranslationSaveResult.SaveFailed ->
                        statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, msgSaveFailed)
                    is SettingsViewModel.TranslationSaveResult.NetworkError ->
                        statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, "$msgNetworkErr (${res.code})")
                }
            } finally {
                verifying = false
            }
        }
    }

    val feedbackHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var lastHapticFeedback by remember { mutableStateOf(statusFeedback) }
    LaunchedEffect(statusFeedback) {
        val fb = statusFeedback
        if (fb == lastHapticFeedback) return@LaunchedEffect
        lastHapticFeedback = fb
        when (fb?.kind) {
            TranslationFeedbackKind.VERIFIED ->
                feedbackHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
            TranslationFeedbackKind.ERROR ->
                feedbackHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Reject)
            TranslationFeedbackKind.REMOVED, null -> Unit
        }
    }

    CandyDialog(
        show = show,
        title = stringResource(R.string.settings_translation_row),
        onDismissRequest = {
            cancelPendingVerify()
            onDismiss()
        },
    ) {
        val chipCardColor = sheetCardColor()
        val chipBorderColor = sheetCardBorderColor()
        val hasChanges = !hasKey ||
            providerId != config.providerId ||
            !baseUrl.trim().equals(config.baseUrl.trim(), ignoreCase = true) ||
            model.trim() != config.model.trim() ||
            apiKey.trim() != savedApiKey.trim()
        val canVerifyAndSave = !loadingKey && !verifying && !removingInProgress &&
            apiKey.isNotBlank() && hasChanges
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.7f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部功能与安全简述（对齐 GitHub 令牌语气）
            Text(
                text = stringResource(R.string.settings_translation_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onBackgroundVariant,
            )

            // 一线厂商预设胶囊：选中态走浮层克制着色（sheetSelectedRowColor + 0.5dp 主色细边），
            // 与未选中态共享同一 36dp 视觉高度与 0.5dp 外框，消除亮蓝实心块的光学膨胀；
            // 外层 48dp 热区上下各多 6dp，配合 verticalArrangement = 12dp 使相邻两行热区零重叠。
            val selectedChipBg = io.candy.tick.ui.common.sheetSelectedRowColor()
            val selectedChipFg = io.candy.tick.ui.common.sheetSelectedAccentColor()
            val selectedChipBorder = scheme.primary.copy(alpha = 0.45f)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().selectableGroup(),
            ) {
                val pillShape = RoundedCornerShape(CandyRadius.Pill)
                for (preset in TranslationPresets.all) {
                    val selected = providerId == preset.id
                    val bg by androidx.compose.animation.animateColorAsState(
                        targetValue = if (selected) selectedChipBg else chipCardColor,
                        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
                        label = "transPresetBg",
                    )
                    val fg by androidx.compose.animation.animateColorAsState(
                        targetValue = if (selected) selectedChipFg else scheme.onSurface,
                        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
                        label = "transPresetFg",
                    )
                    val borderColor by androidx.compose.animation.animateColorAsState(
                        targetValue = if (selected) selectedChipBorder else chipBorderColor,
                        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
                        label = "transPresetBorder",
                    )
                    val pillPress = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .then(io.candy.tick.ui.common.compactTouchHeightModifier(36.dp))
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                interactionSource = pillPress,
                                indication = null,
                            ) {
                                if (providerId != preset.id) {
                                    cancelPendingVerify()
                                    if (providerId == TranslationPresets.ID_CUSTOM) {
                                        customUrlDraft = baseUrl
                                        customModelDraft = model
                                    }
                                    providerId = preset.id
                                    statusFeedback = null
                                    settled = false
                                    balanceText = null
                                    if (preset.id != TranslationPresets.ID_CUSTOM) {
                                        baseUrl = preset.baseUrl
                                        model = preset.defaultModel
                                        advancedOpen = false
                                    } else {
                                        baseUrl = customUrlDraft
                                        model = customModelDraft
                                        advancedOpen = true
                                    }
                                }
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clip(pillShape)
                                .background(bg)
                                .border(CandyStroke.Hairline, borderColor, pillShape)
                                .indication(pillPress, androidx.compose.foundation.LocalIndication.current)
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = translationProviderLabel(preset.id),
                                color = fg,
                                style = io.candy.tick.ui.theme.LabelStrongStyle,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // API 密钥输入（单行密码式，带显隐切换）
            CandyTextField(
                value = apiKey,
                onValueChange = {
                    cancelPendingVerify()
                    keyEdited = true
                    apiKey = it
                    statusFeedback = null
                    settled = false
                },
                label = stringResource(R.string.translation_key_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(keyFocus),
                singleLine = true,
                maskPassword = !keyVisible,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = if (advancedOpen) ImeAction.Next else ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { try { urlFocus.requestFocus() } catch (_: Exception) {} },
                    onDone = { if (canVerifyAndSave) submit() },
                ),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (apiKey.isNotEmpty()) {
                            TextFieldActionButton(
                                onClick = io.candy.tick.ui.common.clearTextFieldAction(keyFocus) {
                                    cancelPendingVerify()
                                    keyEdited = true
                                    apiKey = ""
                                    statusFeedback = null
                                    settled = false
                                },
                                modifier = Modifier,
                            )
                        }
                        TextFieldActionButton(
                            onClick = { keyVisible = !keyVisible },
                            icon = if (keyVisible) R.drawable.ic_hide else R.drawable.ic_show,
                            actionLabel = if (keyVisible) R.string.token_hide else R.string.token_show,
                        )
                    }
                },
            )

            // 折叠的高级项：Base URL 与模型名称（选预设时自动填好并默认收起，自定义时展开）
            Column(modifier = Modifier.fillMaxWidth()) {
                val chevronRotation = animateFloatAsState(
                    targetValue = if (advancedOpen) 180f else 0f,
                    animationSpec = if (motion) {
                        tween(if (advancedOpen) Motion.PANEL else Motion.PHASE, easing = Motion.Decelerate)
                    } else androidx.compose.animation.core.snap(),
                    label = "transAdvancedChevron",
                )
                val expandStateDesc = stringResource(
                    if (advancedOpen) R.string.a11y_expanded else R.string.a11y_collapsed,
                )
                val expandPress = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                val expandIndication = androidx.compose.foundation.LocalIndication.current
                // 外层保留 48dp 触控热区并用 compactTouchHeight 收紧占位至 30dp，
                // 按压墨迹只画在内层紧贴文字的 Row 上，消除 48dp 大按压块与上下 27dp 过大空隙
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(io.candy.tick.ui.common.compactTouchHeightModifier(30.dp))
                        .heightIn(min = 48.dp)
                        .semantics { stateDescription = expandStateDesc }
                        .clickable(
                            interactionSource = expandPress,
                            indication = null,
                            role = Role.Button,
                        ) { advancedOpen = !advancedOpen },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleClip(CandyRadius.Compact)
                            .indication(expandPress, expandIndication)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (providerId == TranslationPresets.ID_CUSTOM) {
                                stringResource(R.string.translation_advanced_custom)
                            } else {
                                stringResource(R.string.translation_advanced_preset, model.ifBlank { "-" })
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                            contentDescription = null,
                            tint = scheme.onBackgroundVariant,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = chevronRotation.value },
                        )
                    }
                }
                io.candy.tick.ui.common.CandyExpandableVisibility(
                    visible = advancedOpen,
                    motionEnabled = motion,
                    label = "translationAdvanced",
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CandyTextField(
                            value = baseUrl,
                            onValueChange = {
                                cancelPendingVerify()
                                baseUrl = it
                                // 若用户把地址改成非预设地址，自动切为自定义避免误认预设身份
                                val presetUrl = TranslationPresets.find(providerId).baseUrl
                                if (providerId != TranslationPresets.ID_CUSTOM &&
                                    !it.trim().equals(presetUrl, ignoreCase = true)
                                ) {
                                    providerId = TranslationPresets.ID_CUSTOM
                                    balanceText = null
                                }
                                if (providerId == TranslationPresets.ID_CUSTOM) {
                                    customUrlDraft = it
                                }
                                statusFeedback = null
                                settled = false
                            },
                            label = stringResource(R.string.translation_base_url_hint),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(urlFocus),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { try { modelFocus.requestFocus() } catch (_: Exception) {} },
                            ),
                        )
                        CandyTextField(
                            value = model,
                            onValueChange = {
                                cancelPendingVerify()
                                model = it
                                if (providerId == TranslationPresets.ID_CUSTOM) {
                                    customModelDraft = it
                                }
                                statusFeedback = null
                                settled = false
                            },
                            label = stringResource(R.string.translation_model_hint),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(modelFocus),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { if (canVerifyAndSave) submit() },
                            ),
                        )
                    }
                }
            }

            // 校验反馈提示（对齐 TokenDialog：成功走 InlineSuccessRow，失败走 InlineErrorRow）
            // 校验反馈 + 主按钮合并为一组：反馈隐藏时不再留下空子项造成的额外 12dp 间距（按钮距上方元素过远）
            Column(modifier = Modifier.fillMaxWidth()) {
            io.candy.tick.ui.common.CandyExpandableVisibility(
                visible = statusFeedback != null,
                motionEnabled = motion,
                label = "translationFeedback",
            ) {
                var lastFb by remember { mutableStateOf(statusFeedback) }
                if (statusFeedback != null) lastFb = statusFeedback
                lastFb?.let { fb ->
                    Box(modifier = Modifier.padding(bottom = 12.dp)) {
                        if (fb.kind != TranslationFeedbackKind.ERROR) {
                            io.candy.tick.ui.common.InlineSuccessRow(message = fb.message)
                        } else {
                            InlineErrorRow(message = fb.message, onRetry = null)
                        }
                    }
                }
            }

            // 单主按钮（对齐 TokenDialog：已保存且未改动时禁用，避免误导；显式移除入口置于底部）
            val semantic = io.candy.tick.ui.theme.LocalCandySemanticColors.current
            val canSubmit = !loadingKey && !removingInProgress && (settled || (apiKey.isNotBlank() && hasChanges))
            val buttonLabel = if (settled) {
                stringResource(R.string.done)
            } else {
                stringResource(R.string.settings_token_test)
            }
            PrimaryButton(
                text = buttonLabel,
                enabled = canSubmit,
                busyText = if (verifying) stringResource(R.string.translation_verifying) else null,
                onClick = ::submit,
                modifier = Modifier.fillMaxWidth(),
            )
            if (hasKey && !settled && !loadingKey) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .then(io.candy.tick.ui.common.compactTouchHeightModifier(26.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    io.candy.tick.ui.common.LinkText(
                        text = stringResource(R.string.translation_remove),
                        onClick = ::removeKey,
                        enabled = !verifying && !removingInProgress,
                        contentColor = semantic.error,
                        alignment = Alignment.Center,
                    )
                }
            }
            }

            // 余额 + 累计 Token 居中注脚（仅在当前查看已保存服务商时展示，避免切换预览产生归属误解）
            val viewingSavedProvider = providerId == config.providerId &&
                baseUrl.trim().equals(config.baseUrl.trim(), ignoreCase = true)
            val footerParts = buildList {
                if (hasKey && viewingSavedProvider && !balanceText.isNullOrBlank()) {
                    add(stringResource(R.string.translation_balance_format, balanceText!!))
                }
                if (hasKey && viewingSavedProvider && config.totalTokens > 0L) {
                    add(stringResource(R.string.translation_tokens_format, formatTokenCount(config.totalTokens)))
                }
            }
            var lastFooterText by remember { mutableStateOf<String?>(null) }
            val footerText = footerParts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
            androidx.compose.runtime.SideEffect {
                if (footerText != null) lastFooterText = footerText
            }
            io.candy.tick.ui.common.CandyExpandableVisibility(
                visible = footerText != null,
                motionEnabled = motion,
                label = "translationFooter",
            ) {
                lastFooterText?.let { text ->
                    Text(
                        text = text,
                        style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceContainerVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun translationProviderLabel(providerId: String): String = when (providerId) {
    TranslationPresets.ID_DEEPSEEK -> "DeepSeek"
    TranslationPresets.ID_QWEN -> stringResource(R.string.translation_provider_qwen)
    TranslationPresets.ID_ZHIPU -> stringResource(R.string.translation_provider_zhipu)
    TranslationPresets.ID_OPENAI -> "OpenAI"
    TranslationPresets.ID_GEMINI -> "Gemini"
    else -> stringResource(R.string.translation_provider_custom)
}

private fun formatTokenCount(tokens: Long): String = when {
    tokens >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", tokens / 1_000_000.0)
    tokens >= 1_000L -> String.format(java.util.Locale.US, "%.1fk", tokens / 1_000.0)
    else -> tokens.toString()
}

private enum class TranslationFeedbackKind { VERIFIED, REMOVED, ERROR }

private data class TranslationFeedback(val kind: TranslationFeedbackKind, val message: String)
