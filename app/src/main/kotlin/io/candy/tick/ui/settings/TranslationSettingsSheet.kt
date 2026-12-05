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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.TranslationKeyStore
import io.candy.tick.data.TranslationPresets
import io.candy.tick.data.Translator
import io.candy.tick.data.model.TranslationConfig
import io.candy.tick.ui.common.CandySheet
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.TextFieldActionButton
import io.candy.tick.ui.common.rememberMotionEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TranslationSettingsSheet(
    show: Boolean,
    config: TranslationConfig,
    hasKey: Boolean,
    keyStore: TranslationKeyStore,
    translator: Translator,
    onSaveConfig: (TranslationConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motion = rememberMotionEnabled()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    var providerId by remember { mutableStateOf(config.providerId) }
    var baseUrl by remember { mutableStateOf(config.baseUrl) }
    var model by remember { mutableStateOf(config.model) }
    var apiKey by remember { mutableStateOf("") }
    var keyVisible by remember { mutableStateOf(false) }
    var advancedOpen by remember { mutableStateOf(false) }
    var verifying by remember { mutableStateOf(false) }
    var verifyJob by remember { mutableStateOf<Job?>(null) }
    var statusFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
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
    }

    LaunchedEffect(show) {
        if (!show) {
            cancelPendingVerify()
            return@LaunchedEffect
        }
        providerId = config.providerId
        baseUrl = config.baseUrl
        model = config.model
        advancedOpen = config.providerId == TranslationPresets.ID_CUSTOM
        keyVisible = false
        verifying = false
        statusFeedback = null
        settled = false
        balanceText = null
        val storedKey = withContext(Dispatchers.IO) { keyStore.read().orEmpty() }
        apiKey = storedKey
        if (storedKey.isNotBlank()) {
            val fetched = translator.fetchBalance(config.providerId, config.baseUrl, storedKey)
            if (providerId == config.providerId && baseUrl.trim().equals(config.baseUrl.trim(), ignoreCase = true)) {
                balanceText = fetched
            }
        }
    }

    fun submit() {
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
                statusFeedback = false to msgIncomplete
                return
            }
            cancelPendingVerify()
            verifyJob = scope.launch {
                val ok = withContext(Dispatchers.IO) { keyStore.write(null) }
                if (ok) {
                    balanceText = null
                    translator.clearMemoryCache()
                    statusFeedback = true to msgRemoved
                    settled = true
                } else {
                    statusFeedback = false to msgSaveFailed
                }
            }
            return
        }
        if (Translator.chatCompletionsUrl(trimmedUrl) == null || trimmedModel.isEmpty()) {
            advancedOpen = true
            statusFeedback = false to msgIncomplete
            return
        }
        cancelPendingVerify()
        verifying = true
        statusFeedback = null
        verifyJob = scope.launch {
            try {
                val res = translator.verifyConfig(trimmedUrl, trimmedModel, trimmedKey)
                verifying = false
                when (res) {
                    Translator.VerifyResult.Valid -> {
                        val saved = withContext(Dispatchers.IO) { keyStore.write(trimmedKey) }
                        if (!saved) {
                            statusFeedback = false to msgSaveFailed
                            return@launch
                        }
                        val nextConfig = config.copy(
                            providerId = providerId,
                            baseUrl = trimmedUrl,
                            model = trimmedModel,
                        )
                        onSaveConfig(nextConfig)
                        translator.clearMemoryCache()
                        statusFeedback = true to msgVerified
                        settled = true
                        balanceText = translator.fetchBalance(providerId, trimmedUrl, trimmedKey)
                    }
                    Translator.VerifyResult.InvalidKey -> statusFeedback = false to msgInvalidKey
                    Translator.VerifyResult.ModelNotFound -> statusFeedback = false to msgModelNotFound
                    Translator.VerifyResult.RateLimited -> statusFeedback = false to msgRateLimited
                    is Translator.VerifyResult.NetworkError -> statusFeedback = false to "$msgNetworkErr (${res.code})"
                }
            } finally {
                verifying = false
            }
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
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部功能与安全简述（对齐 GitHub 令牌语气）
            Text(
                text = stringResource(R.string.settings_translation_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = scheme.onBackgroundVariant,
            )

            // 一线厂商预设胶囊
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().selectableGroup(),
            ) {
                for (preset in TranslationPresets.all) {
                    val selected = providerId == preset.id
                    val bg = if (selected) scheme.primary else scheme.secondaryVariant
                    val fg = if (selected) scheme.onPrimary else scheme.onSurface
                    val borderMod = if (selected) Modifier else Modifier.border(0.5.dp, scheme.dividerLine, RoundedCornerShape(999.dp))
                    Text(
                        text = translationProviderLabel(preset.id),
                        color = fg,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bg)
                            .then(borderMod)
                            .selectable(
                                selected = selected,
                                enabled = !verifying,
                                role = Role.RadioButton,
                            ) {
                                if (providerId != preset.id) {
                                    cancelPendingVerify()
                                    providerId = preset.id
                                    statusFeedback = null
                                    settled = false
                                    balanceText = null
                                    if (preset.id != TranslationPresets.ID_CUSTOM) {
                                        baseUrl = preset.baseUrl
                                        model = preset.defaultModel
                                        advancedOpen = false
                                    } else {
                                        advancedOpen = true
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            // API 密钥输入（单行密码式，带显隐切换）
            CandyTextField(
                value = apiKey,
                onValueChange = {
                    cancelPendingVerify()
                    apiKey = it
                    statusFeedback = null
                    settled = false
                },
                label = stringResource(R.string.translation_key_hint),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                maskPassword = !keyVisible,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = if (advancedOpen) ImeAction.Next else ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (!verifying && (apiKey.isNotBlank() || hasKey)) submit() },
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
                val chevronRotation by animateFloatAsState(
                    targetValue = if (advancedOpen) 180f else 0f,
                    animationSpec = tween(if (motion) Motion.PANEL else 0),
                    label = "transAdvancedChevron",
                )
                val expandStateDesc = stringResource(
                    if (advancedOpen) R.string.a11y_expanded else R.string.a11y_collapsed,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .semantics { stateDescription = expandStateDesc }
                        .clickable(enabled = !verifying, role = Role.Button) { advancedOpen = !advancedOpen }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (providerId == TranslationPresets.ID_CUSTOM) {
                            stringResource(R.string.translation_advanced_custom)
                        } else {
                            stringResource(R.string.translation_advanced_preset, model.ifBlank { "-" })
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onBackgroundVariant,
                    )
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_chevron_down),
                        contentDescription = null,
                        tint = scheme.onBackgroundVariant,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
                AnimatedVisibility(
                    visible = advancedOpen,
                    enter = if (motion) expandVertically(tween(Motion.PANEL)) + fadeIn(tween(Motion.PANEL)) else androidx.compose.animation.EnterTransition.None,
                    exit = if (motion) shrinkVertically(tween(Motion.PHASE)) + fadeOut(tween(Motion.PHASE)) else androidx.compose.animation.ExitTransition.None,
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
                                statusFeedback = null
                                settled = false
                            },
                            label = stringResource(R.string.translation_base_url_hint),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        CandyTextField(
                            value = model,
                            onValueChange = {
                                cancelPendingVerify()
                                model = it
                                statusFeedback = null
                                settled = false
                            },
                            label = stringResource(R.string.translation_model_hint),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { if (!verifying && (apiKey.isNotBlank() || hasKey)) submit() },
                            ),
                        )
                    }
                }
            }

            // 校验反馈提示
            AnimatedVisibility(
                visible = statusFeedback != null,
                enter = if (motion) expandVertically(tween(Motion.PANEL)) + fadeIn(tween(Motion.PANEL)) else androidx.compose.animation.EnterTransition.None,
                exit = if (motion) shrinkVertically(tween(Motion.PHASE)) + fadeOut(tween(Motion.PHASE)) else androidx.compose.animation.ExitTransition.None,
            ) {
                var lastFb by remember { mutableStateOf(statusFeedback) }
                if (statusFeedback != null) lastFb = statusFeedback
                lastFb?.let { (ok, msg) ->
                    Text(
                        text = msg,
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (ok) scheme.primaryVariant else scheme.error,
                    )
                }
            }

            // 单主按钮：验证并保存（清空 Key 时切换为移除；验证成功后切「完成」；空输入且无旧 Key 时禁用）
            val removing = apiKey.isBlank() && hasKey
            val canSubmit = settled || apiKey.isNotBlank() || hasKey
            val buttonLabel = when {
                verifying -> stringResource(R.string.translation_verifying)
                settled -> stringResource(R.string.done)
                removing -> stringResource(R.string.translation_remove)
                else -> stringResource(R.string.settings_token_test)
            }
            TextButton(
                text = buttonLabel,
                enabled = !verifying && canSubmit,
                colors = if (removing && !settled) {
                    ButtonDefaults.textButtonColors()
                } else {
                    ButtonDefaults.textButtonColorsPrimary()
                },
                onClick = ::submit,
                modifier = Modifier.fillMaxWidth(),
            )

            // 余额 + 累计 Token 居中注脚（两者都为空时 0 高度不渲染）
            val footerParts = buildList {
                if (hasKey && !balanceText.isNullOrBlank()) {
                    add(stringResource(R.string.translation_balance_format, balanceText!!))
                }
                if (hasKey && config.totalTokens > 0L) {
                    add(stringResource(R.string.translation_tokens_format, formatTokenCount(config.totalTokens)))
                }
            }
            if (footerParts.isNotEmpty()) {
                Text(
                    text = footerParts.joinToString(" · "),
                    style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Spacer(Modifier.height(2.dp))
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
