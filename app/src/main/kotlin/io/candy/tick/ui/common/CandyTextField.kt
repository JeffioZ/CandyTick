package io.candy.tick.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.DpSize
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全 App 输入框唯一来源：纯原生 Miuix 0.9.5 状态式 [TextField]（L2 `surfaceContainerHigh` 实底无描边，零自绘），
 * 保留本地回声队列防快打/拼音上屏吞字、最大长度限制与密码遮罩。
 */
@Composable
fun CandyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String,
    singleLine: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    maskPassword: Boolean = false,
    maxLength: Int? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    insideMargin: DpSize = TextFieldDefaults.InsideMargin,
    glassBackdrop: Backdrop? = null,
) {
    val state = rememberTextFieldState(initialText = value)
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    // 记录本地刚发出的文本回声队列：外部 StateFlow 晚 1 帧回流旧值时跳过覆盖，防止快打/拼音连续上屏吞字或跳光标
    val pendingEchoes = remember { ArrayDeque<String>() }
    val inputTransformation = remember(maxLength) {
        maxLength?.let { InputTransformation.maxLengthReject(it) }
    }
    LaunchedEffect(value) {
        val idx = pendingEchoes.indexOf(value)
        if (idx >= 0) {
            repeat(idx + 1) { pendingEchoes.removeFirst() }
        } else if (state.text.toString() != value) {
            pendingEchoes.clear()
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != latestValue) {
                if (pendingEchoes.size >= 16) pendingEchoes.removeFirst()
                pendingEchoes.addLast(current)
                latestOnValueChange(current)
            }
        }
    }
    val actionHandler = remember(keyboardActions) {
        val action = keyboardActions.onSearch
            ?: keyboardActions.onDone
            ?: keyboardActions.onGo
            ?: keyboardActions.onSend
            ?: keyboardActions.onNext
        action?.let { cb -> KeyboardActionHandler { cb.invoke(EmptyKeyboardActionScope) } }
    }
    val outputTransformation = remember(maskPassword) {
        if (maskPassword) {
            OutputTransformation {
                for (i in 0 until length) replace(i, i + 1, "\u2022")
            }
        } else null
    }
    val scheme = MiuixTheme.colorScheme
    val glassEnabled = LocalGlassEffectEnabled.current
    if (glassEnabled && glassBackdrop != null) {
        GlassTextField(
            state = state,
            modifier = modifier
                .fillMaxWidth()
                .glass(
                    backdrop = glassBackdrop,
                    shape = GlassShape(CandyRadius.Control),
                    stroke = GlassTopAppBarDefaults.buttonStroke(),
                ),
            // 保留 GlassTextFieldDefaults 的半透明 tonal 填充，避免纯透明导致深浅背景下看不清输入框与文字
            colors = GlassTextFieldDefaults.textFieldColors(
                borderColor = scheme.primary,
            ),
            cornerRadius = CandyRadius.Control,
            label = label,
            insideMargin = insideMargin,
            inputTransformation = inputTransformation,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = actionHandler,
            outputTransformation = outputTransformation,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
        )
    } else {
        TextField(
            state = state,
            modifier = modifier.fillMaxWidth(),
            colors = TextFieldDefaults.textFieldColors(
                backgroundColor = scheme.surfaceContainerHigh,
                borderColor = scheme.primary,
            ),
            cornerRadius = CandyRadius.Control,
            label = label,
            insideMargin = insideMargin,
            inputTransformation = inputTransformation,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = actionHandler,
            outputTransformation = outputTransformation,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
        )
    }
}

private object EmptyKeyboardActionScope : KeyboardActionScope {
    override fun defaultKeyboardAction(imeAction: ImeAction) = Unit
}

/**
 * 监听滚动容器的用户真实手指拖拽（`DragInteraction.Start`），开始拖动时失焦并收起软键盘；
 * 程序化滚动（过滤结果重置、回顶等）不会触发，避免打断输入。
 */
@Composable
internal fun DismissKeyboardOnDrag(
    interactionSource: androidx.compose.foundation.interaction.InteractionSource,
    enabled: Boolean = true,
) {
    if (!enabled) return
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            if (interaction is androidx.compose.foundation.interaction.DragInteraction.Start) {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
            }
        }
    }
}

/**
 * 内联搜索栏展开后的一次性自动获焦辅助：
 * 仅在用户主动点开搜索（[pendingFocus] == true）且展开动画稳定后请求焦点并立刻消费标志，
 * 避免失焦收起键盘后切底栏再返回、或配置变更重建时再次强行拉起焦点与软键盘。
 */
@Composable
internal fun androidx.compose.animation.AnimatedVisibilityScope.FocusOnOpen(
    active: Boolean,
    pendingFocus: Boolean,
    focusRequester: androidx.compose.ui.focus.FocusRequester,
    onFocusConsumed: () -> Unit,
) {
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(active, pendingFocus) {
        if (active && pendingFocus) {
            androidx.compose.runtime.snapshotFlow {
                transition.currentState == androidx.compose.animation.EnterExitState.Visible &&
                    transition.targetState == androidx.compose.animation.EnterExitState.Visible &&
                    !transition.isRunning
            }.first { it }
            androidx.compose.runtime.withFrameNanos { }
            onFocusConsumed()
            if (active && lifecycleOwner.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) {
                focusRequester.requestFocus()
            }
        }
    }
}
