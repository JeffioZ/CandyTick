package io.candy.tick.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.translation.TranslationPresets
import io.candy.tick.data.translation.Translator
import io.candy.tick.data.model.TranslationConfig
import io.candy.tick.ui.common.CandySheet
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
import io.candy.tick.ui.theme.LocalCandySemanticColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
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
    var apiKey by rememberSaveable { mutableStateOf("") }
    var keyEdited by rememberSaveable { mutableStateOf(false) }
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
            // 配置变更（如旋转/折叠屏展开）后保留用户未保存草稿，不覆盖输入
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
        keyEdited = false
        keyVisible = false
        verifying = false
        statusFeedback = null
        settled = false
        balanceText = null
        loadingKey = hasKey
        val storedKey = onReadApiKey()
        loadingKey = false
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
            if (!hasKey) {
                statusFeedback = TranslationFeedback(TranslationFeedbackKind.ERROR, msgIncomplete)
                return
            }
            cancelPendingVerify()
            removingInProgress = true
            verifyJob = scope.launch {
                try {
                    val ok = onRemoveKey()
                    if (ok) {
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

    CandySheet(
        show = show,
        title = stringResource(R.string.settings_translation_row),
        onDismissRequest = {
            cancelPendingVerify()
            onDismiss()
        },
    ) {
        val chipCardColor = sheetCardColor()
        val chipBorderColor = sheetCardBorderColor()
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部功能与安全简述（对齐 GitHub 令牌语气）
            Text(
                text = stringResource(R.string.settings_translation_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onBackgroundVariant,
            )

            // 一线厂商预设胶囊（统一实底 sheetCardColor + 0.5dp sheetCardBorderColor；外围透明热区补足 ≥48dp 触控高度）
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier.fillMaxWidth().selectableGroup(),
            ) {
                val pillShape = RoundedCornerShape(CandyRadius.Pill)
                for (preset in TranslationPresets.all) {
                    val selected = providerId == preset.id
                    val bg by androidx.compose.animation.animateColorAsState(
                        targetValue = if (selected) scheme.primary else chipCardColor,
                        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
                        label = "transPresetBg",
                    )
                    val fg by androidx.compose.animation.animateColorAsState(
                        targetValue = if (selected) scheme.onPrimary else scheme.onSurface,
                        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
                        label = "transPresetFg",
                    )
                    val borderColor by androidx.compose.animation.animateColorAsState(
                        targetValue = if (selected) chipBorderColor.copy(alpha = 0f) else chipBorderColor,
                        animationSpec = if (motion) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
                        label = "transPresetBorder",
                    )
                    val borderMod = if (borderColor.alpha > 0.001f) {
                        Modifier.border(CandyStroke.Hairline, borderColor, pillShape)
                    } else {
                        Modifier
                    }
                    val pillPress = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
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
                            }
                            .padding(vertical = 5.dp)
                            .heightIn(min = 38.dp)
                            .clip(pillShape)
                            .background(bg)
                            .then(borderMod)
                            .indication(pillPress, androidx.compose.foundation.LocalIndication.current)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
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
                    onDone = { if (!verifying && !removingInProgress && !loadingKey && (apiKey.isNotBlank() || hasKey)) submit() },
                ),
                trailingIcon = {
                    TextFieldActionButton(
                        onClick = { keyVisible = !keyVisible },
                        icon = if (keyVisible) R.drawable.ic_hide else R.drawable.ic_show,
                        actionLabel = if (keyVisible) R.string.token_hide else R.string.token_show,
                    )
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
                val expandIndication = io.candy.tick.ui.common.rememberImmediatePressIndication()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(CandyRadius.Inner))
                        .semantics { stateDescription = expandStateDesc }
                        .clickable(
                            interactionSource = null,
                            indication = expandIndication,
                            role = Role.Button,
                        ) { advancedOpen = !advancedOpen }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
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
                AnimatedVisibility(
                    visible = advancedOpen,
                    enter = if (motion) {
                        expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
                    } else androidx.compose.animation.EnterTransition.None,
                    exit = if (motion) {
                        shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
                    } else androidx.compose.animation.ExitTransition.None,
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
                                onDone = { if (!verifying && !removingInProgress && !loadingKey && (apiKey.isNotBlank() || hasKey)) submit() },
                            ),
                        )
                    }
                }
            }

            // 校验反馈提示（对齐 TokenDialog：成功带勾图标，失败走 InlineErrorRow）
            AnimatedVisibility(
                visible = statusFeedback != null,
                enter = if (motion) {
                    expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
                } else androidx.compose.animation.EnterTransition.None,
                exit = if (motion) {
                    shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
                } else androidx.compose.animation.ExitTransition.None,
            ) {
                var lastFb by remember { mutableStateOf(statusFeedback) }
                if (statusFeedback != null) lastFb = statusFeedback
                lastFb?.let { fb ->
                    if (fb.kind != TranslationFeedbackKind.ERROR) {
                        val semantic = LocalCandySemanticColors.current
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_check_circle),
                                contentDescription = null,
                                tint = semantic.success,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = fb.message,
                                style = MiuixTheme.textStyles.footnote1,
                                color = semantic.success,
                            )
                        }
                    } else {
                        InlineErrorRow(message = fb.message, onRetry = null)
                    }
                }
            }

            // 单主按钮（对齐全 App PrimaryButton + busyText 脉冲动效；读 Key 期间防闪现「移除」）
            val removing = !loadingKey && apiKey.isBlank() && hasKey
            val canSubmit = !loadingKey && !removingInProgress && (settled || apiKey.isNotBlank() || hasKey)
            val buttonLabel = when {
                settled -> stringResource(R.string.done)
                removing -> stringResource(R.string.translation_remove)
                else -> stringResource(R.string.settings_token_test)
            }
            PrimaryButton(
                text = buttonLabel,
                enabled = canSubmit,
                busyText = if (verifying) stringResource(R.string.translation_verifying) else null,
                onClick = ::submit,
                modifier = Modifier.fillMaxWidth(),
            )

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
            AnimatedVisibility(
                visible = footerText != null,
                enter = if (motion) {
                    expandVertically(tween(Motion.PANEL, easing = Motion.Decelerate)) + fadeIn(tween(Motion.MICRO))
                } else androidx.compose.animation.EnterTransition.None,
                exit = if (motion) {
                    shrinkVertically(tween(Motion.PHASE, easing = Motion.Decelerate)) + fadeOut(tween(Motion.PRESS))
                } else androidx.compose.animation.ExitTransition.None,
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
