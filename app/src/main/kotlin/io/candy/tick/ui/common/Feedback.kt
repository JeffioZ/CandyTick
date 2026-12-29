package io.candy.tick.ui.common

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.LocalDarkTheme
import io.candy.tick.ui.theme.LocalGlassEffectEnabled
import io.candy.tick.ui.theme.LocalRootBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.material.GlassShape
import io.candy.tick.ui.theme.MonoTokenStyle

/**
 * 底部居中的瞬时反馈。明暗共用圆角、描边、阴影和动效，主题色用于状态图标和操作文字。
 */
object Feedback {

    class Message(
        val text: String,
        val isError: Boolean = false,
        val errorCode: String? = null,
        val actionLabel: String? = null,
        val onAction: (() -> Unit)? = null,
        val durationMs: Long,
        val retainOnConfigurationChange: Boolean,
    ) {
        private val createdAt = SystemClock.elapsedRealtime()
        @Volatile var accessibleDurationMs: Long = durationMs
        fun remainingMs(): Long = accessibleDurationMs - (SystemClock.elapsedRealtime() - createdAt)
    }

    private val _current = MutableStateFlow<Message?>(null)
    val current: StateFlow<Message?> = _current

    /** 底部导航栏在场时的额外底部避让（由主壳层设置，防止提示胶囊压在底部导航栏上） */
    private val _extraBottomClearance = MutableStateFlow(0.dp)
    val extraBottomClearance: StateFlow<androidx.compose.ui.unit.Dp> = _extraBottomClearance

    /** 底部弹层（如自更新 / 商店更新 / Token 浮层）在场时的独立底部避让：按浮层 token 维护并取最大值，避免嵌套或先后关闭互相清零 */
    private val overlayClearanceLock = Any()
    private val overlayClearances = linkedMapOf<Any, androidx.compose.ui.unit.Dp>()
    private val _overlayBottomClearance = MutableStateFlow(0.dp)
    val overlayBottomClearance: StateFlow<androidx.compose.ui.unit.Dp> = _overlayBottomClearance

    fun setExtraBottomClearance(clearance: androidx.compose.ui.unit.Dp) {
        _extraBottomClearance.value = clearance
    }

    fun setOverlayBottomClearance(token: Any, clearance: androidx.compose.ui.unit.Dp) {
        synchronized(overlayClearanceLock) {
            if (clearance > 0.dp) overlayClearances[token] = clearance else overlayClearances.remove(token)
            _overlayBottomClearance.value = overlayClearances.values.maxOrNull() ?: 0.dp
        }
    }

    fun clearOverlayBottomClearance(token: Any) {
        synchronized(overlayClearanceLock) {
            if (overlayClearances.remove(token) != null) {
                _overlayBottomClearance.value = overlayClearances.values.maxOrNull() ?: 0.dp
            }
        }
    }

    /** 被逐出的可操作消息（单条暂存；连撤多条时只保最新一条被逐出的） */
    private val heldLock = Any()
    private var held: Message? = null

    /** 展示一条反馈；同屏只保留最新（瞬时消息不排队）。破坏性动作的撤销窗口可放长 */
    fun show(
        text: String,
        isError: Boolean = false,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long? = null,
        errorCode: String? = null,
        retainOnConfigurationChange: Boolean = false,
    ) {
        val normalizedCode = errorCode?.trim()?.takeIf { it.isNotEmpty() && !text.contains("($it)") }
        val next = Message(
            text = text,
            isError = isError,
            errorCode = normalizedCode,
            actionLabel = actionLabel,
            onAction = onAction,
            retainOnConfigurationChange = retainOnConfigurationChange,
            durationMs = durationMs ?: when {
                actionLabel != null -> 4_500L
                isError -> 3_500L
                else -> 2_000L
            },
        )
        // 被逐出的可操作消息（目前仅滑删撤销）若仍在有效期内，暂存待槽空出后重新上屏：
        // 单槽只显示最新，但「可撤销」承诺不因后续消息静默作废（自然到期才作废）
        synchronized(heldLock) {
            val evicted = _current.value
            if (evicted?.onAction != null && evicted.remainingMs() > 0) {
                held = evicted
            }
            _current.value = next
        }
    }

    /** 统一在失败文案末尾拼短错误码（已含同码时不重复追加） */
    fun withErrorCode(text: String, errorCode: String?): String {
        val code = errorCode?.trim()?.takeIf { it.isNotEmpty() } ?: return text
        return if (text.contains("($code)")) text else "$text ($code)"
    }

    internal fun dismiss(message: Message): Boolean = _current.compareAndSet(message, null)

    /** 收起当前及暂存的带操作按钮反馈（如滑删/批量撤销），避免浮层打开时旧撤销胶囊遮挡内容 */
    fun dismissActionable() {
        synchronized(heldLock) {
            held = null
            val cur = _current.value
            if (cur?.onAction != null) {
                _current.compareAndSet(cur, null)
            }
        }
    }

    /** Only actions explicitly bound to a retained ViewModel can outlive their Activity. */
    internal fun detach(changingConfiguration: Boolean) {
        synchronized(heldLock) {
            held = held?.takeIf { changingConfiguration && it.retainOnConfigurationChange && it.remainingMs() > 0 }
        }
        val message = _current.value
        if (message != null && (!changingConfiguration || !message.retainOnConfigurationChange || message.remainingMs() <= 0)) {
            dismiss(message)
        }
    }

    /** 槽空出后取回仍在窗口内的暂存消息（过期即作废，返回 null） */
    internal fun retakeHeld(): Message? {
        val m = synchronized(heldLock) {
            val cur = held
            held = null
            cur
        } ?: return null
        return m.takeIf { it.remainingMs() > 0 }
    }

    internal fun resurface(message: Message) {
        _current.compareAndSet(null, message)
    }
}

/**
 * 在 Compose 层优先读取 [io.candy.tick.core.ui.LocalFeedbackController]，未提供时兜底委托给 [Feedback.show]。
 */
@Composable
internal fun rememberFeedbackController(): io.candy.tick.core.ui.FeedbackController {
    val provided = io.candy.tick.core.ui.LocalFeedbackController.current
    return remember(provided) {
        provided ?: io.candy.tick.core.ui.FeedbackController { msg, isError, durationMs, errorCode, actionLabel, onAction, retain ->
            Feedback.show(
                text = msg,
                isError = isError,
                durationMs = durationMs,
                errorCode = errorCode,
                actionLabel = actionLabel,
                onAction = onAction,
                retainOnConfigurationChange = retain,
            )
        }
    }
}

private val feedbackRadius = 24.dp
private val feedbackActionInset = 6.dp
private val feedbackBaseShape = GlassShape(feedbackRadius)

/** 置于导航与浮层上方，底部居中展示。 */
@Composable
fun FeedbackHost() {
    val scheme = MiuixTheme.colorScheme
    val feedbackShape = rememberSquircleShape(feedbackBaseShape)
    val msg by Feedback.current.collectAsStateWithLifecycle()
    val accessibility = LocalAccessibilityManager.current
    val dark = LocalDarkTheme.current

    // 末值捕获：退出动画期间继续渲染（内容塌空 = 瞬间消失的教训）
    var shown by remember { mutableStateOf<Feedback.Message?>(null) }
    var visible by remember { mutableStateOf(false) }
    val activity = androidx.activity.compose.LocalActivity.current
    DisposableEffect(activity) {
        onDispose { Feedback.detach(activity?.isChangingConfigurations == true) }
    }
    LaunchedEffect(msg, accessibility) {
        val m = msg
        if (m == null) {
            visible = false
            // 退出动画结束后释放引用：onAction 闭包持有 VM/快照，不能留到进程结束
            delay(Motion.MICRO.toLong() + 100)
            if (Feedback.current.value == null) {
                shown = null
                // 被逐出的撤销类消息：槽已空且仍在窗口内，重新上屏（显示窗口重算，可撤销性以 createdAt 为准）
                Feedback.retakeHeld()?.let { Feedback.resurface(it) }
            }
            return@LaunchedEffect
        }
        // 展示窗口自上屏起一次性计时（不随后台/遮挡暂停）；可撤销性另由 Message.createdAt 把关
        m.accessibleDurationMs = accessibility?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = m.durationMs,
            containsIcons = true,
            containsText = true,
            containsControls = m.onAction != null,
        ) ?: m.durationMs
        val remaining = if (m.onAction == null) m.accessibleDurationMs else m.remainingMs()
        if (remaining <= 0) {
            Feedback.dismiss(m)
            return@LaunchedEffect
        }
        shown = m
        visible = true
        delay(remaining)
        Feedback.dismiss(m)
    }

    val motionEnabled = rememberMotionEnabled()
    val textMeasurer = rememberTextMeasurer()

    val extraBottom by Feedback.extraBottomClearance.collectAsStateWithLifecycle()
    val overlayBottom by Feedback.overlayBottomClearance.collectAsStateWithLifecycle()
    val animatedExtraBottom by androidx.compose.animation.core.animateDpAsState(
        targetValue = maxOf(extraBottom, overlayBottom),
        animationSpec = if (motionEnabled) tween(Motion.PANEL, easing = Motion.Decelerate) else snap(),
        label = "feedbackExtraBottom",
    )

    // 底部居中（对齐系统原生 Toast 高度）：外层预留阴影外扩缓冲（落在 AnimatedVisibility 内部），
    // dropShadow(radius=12dp, offsetY=4dp) 下缘尾羽延伸约 22–24dp，因此底部单独给足 24dp 缓冲，
    // 外层底距等额扣减 24dp（64-24=40dp），使胶囊视觉落点与原先像素一致且四边柔影全程零裁切。
    val shadowBleedH = 16.dp
    val shadowBleedTop = 16.dp
    val shadowBleedBottom = 24.dp
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                    .union(
                        WindowInsets.navigationBars
                            .add(WindowInsets(bottom = (64.dp - shadowBleedBottom) + animatedExtraBottom)),
                    )
                    .union(WindowInsets.ime),
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = visible,
            // 原位淡入淡出 + 克制微缩放（不做位移：可交互目标不移动，点撤销不落空；关闭系统动画直接显隐）
            enter = if (motionEnabled) {
                fadeIn(tween(Motion.MICRO, easing = Motion.Decelerate)) +
                    scaleIn(tween(Motion.PANEL, easing = Motion.Decelerate), initialScale = 0.96f)
            } else EnterTransition.None,
            exit = if (motionEnabled) {
                fadeOut(tween(Motion.MICRO)) +
                    scaleOut(tween(Motion.MICRO, easing = Motion.Decelerate), targetScale = 0.96f)
            } else ExitTransition.None,
        ) {
            shown?.let { m ->
                val semantic = LocalCandySemanticColors.current
                val textTint = scheme.onSurfaceContainerHighest
                val toastBg = scheme.surfaceContainerHighest
                val shadowTint = Color.Black.copy(alpha = if (dark) 0.36f else 0.11f)
                val borderColor = if (m.isError) {
                    semantic.error.copy(alpha = if (dark) 0.36f else 0.28f)
                } else if (dark) {
                    Color.White.copy(alpha = 0.09f)
                } else {
                    scheme.outline
                }
                val glassBackdrop = if (LocalGlassEffectEnabled.current) LocalRootBackdrop.current else null
                val surfaceModifier = if (glassBackdrop != null) {
                    // 液态玻璃：采样根内容并复用玻璃高光描边，避免再叠第二层普通描边；错误态才显式叠警示细边
                    Modifier
                        .glass(
                            backdrop = glassBackdrop,
                            shape = feedbackShape,
                            stroke = GlassTopAppBarDefaults.buttonStroke(),
                        )
                        .background(toastBg.copy(alpha = if (dark) 0.62f else 0.70f), feedbackShape)
                        .then(
                            if (m.isError) {
                                Modifier.border(
                                    width = CandyStroke.Hairline,
                                    color = borderColor,
                                    shape = feedbackShape,
                                )
                            } else {
                                Modifier
                            },
                        )
                } else {
                    Modifier
                        .background(toastBg, feedbackShape)
                        .border(
                            width = CandyStroke.Hairline,
                            color = borderColor,
                            shape = feedbackShape,
                        )
                }
                // 内层四周留白（底部 24dp 覆盖 12dp 模糊 + 4dp 偏移尾羽）：让 AnimatedVisibility 离屏层完整包住柔影
                Box(
                    modifier = Modifier.padding(
                        start = shadowBleedH,
                        end = shadowBleedH,
                        top = shadowBleedTop,
                        bottom = shadowBleedBottom,
                    ),
                ) {
                Box(
                    modifier = Modifier
                        // 仅限平板/横屏最大宽度，竖屏手机保留自然左右 16dp 留白避免人为折行
                        .widthIn(max = 460.dp)
                        // dropShadow 置于 surfaceModifier 之前：外阴影不被裁剪，且跟随 AnimatedContent 尺寸同步缩放
                        .dropShadow(
                            shape = feedbackShape,
                            shadow = Shadow(
                                radius = 12.dp,
                                spread = 0.dp,
                                color = shadowTint,
                                offset = DpOffset(0.dp, 4.dp),
                            ),
                        )
                        .then(surfaceModifier)
                        // 读屏直播（Polite）：同步结果/安装结果此前 TalkBack 完全无感知
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    // 中心对齐形变 + 错峰淡入淡出：宽胶囊切窄胶囊时从两侧对称收缩，不再先跳左再缩空壳；
                    // 相同无操作提示重复触发时通过 contentKey 复用原视图只续期，避免反复点击闪烁
                    AnimatedContent(
                        targetState = m,
                        contentKey = { item ->
                            if (item.onAction != null) item
                            else Triple(item.text, item.errorCode, item.isError)
                        },
                        contentAlignment = Alignment.Center,
                        transitionSpec = {
                            statusTextTransition(
                                motion = motionEnabled,
                                sizeTransform = SizeTransform(clip = false) { _, _ ->
                                    if (motionEnabled) tween(Motion.PANEL, easing = Motion.Decelerate) else snap()
                                },
                            )
                        },
                        label = "feedbackContent",
                    ) { current ->
                        val currentAccent = if (current.isError) semantic.error else scheme.primaryVariant
                        val bodyStyle = MiuixTheme.textStyles.body2.copy(
                            lineBreak = LineBreak.Heading,
                        )
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .padding(
                                    start = 18.dp,
                                    end = if (current.actionLabel == null) 18.dp else feedbackActionInset,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // 状态符 Phosphor 带圈版（check-circle/x-circle，不套圆底徽章防圈套圈）
                            top.yukonga.miuix.kmp.basic.Icon(
                                imageVector = ImageVector.vectorResource(
                                    if (current.isError) io.candy.tick.R.drawable.ic_close_circle else io.candy.tick.R.drawable.ic_check_circle,
                                ),
                                contentDescription = null,
                                tint = currentAccent,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = current.text,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .padding(vertical = 12.dp)
                                    // LineBreak.Heading 均分两行后，Compose Text 默认仍占满 constraints.maxWidth；
                                    // 首帧测量收缩至实际最长行宽，保留两行均衡同时消除右侧大空白
                                    .layout { measurable, constraints ->
                                        val maxW = constraints.maxWidth
                                        val targetConstraints = if (maxW != Constraints.Infinity && maxW > 0) {
                                            val measured = textMeasurer.measure(
                                                text = current.text,
                                                style = bodyStyle,
                                                constraints = Constraints(maxWidth = maxW),
                                            )
                                            if (measured.lineCount > 1) {
                                                var widest = 0f
                                                for (i in 0 until measured.lineCount) {
                                                    val lineW = measured.getLineRight(i) - measured.getLineLeft(i)
                                                    if (lineW > widest) widest = lineW
                                                }
                                                val tightW = (ceil(widest).toInt() + 2).coerceIn(0, maxW)
                                                constraints.copy(minWidth = 0, maxWidth = tightW)
                                            } else {
                                                constraints
                                            }
                                        } else {
                                            constraints
                                        }
                                        val placeable = measurable.measure(targetConstraints)
                                        layout(placeable.width, placeable.height) {
                                            placeable.placeRelative(0, 0)
                                        }
                                    },
                                style = bodyStyle,
                                color = textTint,
                            )
                            if (current.actionLabel == null) current.errorCode?.let { code ->
                                Spacer(Modifier.width(8.dp))
                                // 紧凑技术标签（L3 浮层深浅呼应：深色叠亮防融边，浅色走 errorContainer）
                                val tagBg = if (dark) {
                                    semantic.error.copy(alpha = 0.20f).compositeOver(toastBg)
                                } else {
                                    semantic.errorContainer
                                }
                                val tagBorder = semantic.error.copy(alpha = if (dark) 0.32f else 0.16f)
                                Box(
                                    modifier = Modifier
                                        .squircleSurface(color = tagBg, cornerRadius = io.candy.tick.ui.theme.CandyRadius.Badge)
                                        .squircleBorder(width = CandyStroke.Hairline, color = tagBorder, cornerRadius = io.candy.tick.ui.theme.CandyRadius.Badge)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = code,
                                        style = MonoTokenStyle.copy(letterSpacing = 0.2.sp),
                                        color = semantic.onErrorContainer,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            current.actionLabel?.let { label ->
                                Spacer(Modifier.width(10.dp))
                                // 操作钮遵循 CandySheet L3 深浅呼应法则：深色先叠亮合成为不透明实底再交给按压染色
                                val chipColor = if (current.isError) {
                                    if (dark) semantic.error.copy(alpha = 0.20f).compositeOver(toastBg)
                                    else semantic.errorContainer
                                } else {
                                    if (dark) scheme.primary.copy(alpha = 0.22f).compositeOver(toastBg)
                                    else scheme.primaryContainer
                                }
                                val chipBorder = if (current.isError) {
                                    semantic.error.copy(alpha = if (dark) 0.32f else 0.16f)
                                } else {
                                    scheme.primary.copy(alpha = if (dark) 0.34f else 0.18f)
                                }
                                val chipTextColor = if (current.isError) semantic.onErrorContainer else scheme.onPrimaryContainer
                                val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                                val indication = androidx.compose.foundation.LocalIndication.current
                                val actionMotion = rememberMotionEnabled()
                                Box(
                                    modifier = Modifier
                                        .clickable(interactionSource = press, indication = null, role = Role.Button) {
                                            if (Feedback.dismiss(current)) {
                                                current.onAction?.invoke()
                                            }
                                        }
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .padding(vertical = feedbackActionInset)
                                        .then(if (actionMotion) Modifier.pressable(press, SinkFeedback()) else Modifier)
                                        .squircleSurface(color = chipColor, cornerRadius = 18.dp)
                                        .squircleBorder(width = CandyStroke.Hairline, color = chipBorder, cornerRadius = 18.dp)
                                        .indication(press, indication)
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MiuixTheme.textStyles.body2.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeightStyle = io.candy.tick.ui.theme.OpticalCenterLineHeightStyle,
                                        ),
                                        color = chipTextColor,
                                        maxLines = 1,
                                        softWrap = false,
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
}
