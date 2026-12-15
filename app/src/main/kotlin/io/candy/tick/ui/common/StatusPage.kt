package io.candy.tick.ui.common

import androidx.annotation.PluralsRes
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.candy.tick.R
import io.candy.tick.data.SourceError
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalCandySemanticColors
import io.candy.tick.ui.theme.SectionLabelStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.pressable

/** 表单内联校验成功提示行（与 [InlineErrorRow] 对称，供 TokenDialog 与 TranslationSettingsSheet 复用）。 */
@Composable
internal fun InlineSuccessRow(
    message: String,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalCandySemanticColors.current
    Row(
        modifier = modifier,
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
            text = message,
            style = MiuixTheme.textStyles.footnote1,
            color = semantic.success,
        )
    }
}

/** Inline recovery for repository cards. Measure the retry action before the message wraps. */
@Composable
internal fun InlineErrorRow(
    message: String,
    onRetry: (() -> Unit)?,
    retryEnabled: Boolean = true,
    retrying: Boolean = false,
    announce: Boolean = true,
    actionLabel: String? = null,
    isWarning: Boolean = false,
) {
    val semantic = LocalCandySemanticColors.current
    val errorBg = if (isWarning) semantic.warningContainer else semantic.errorContainer
    val errorFg = if (isWarning) semantic.warning else semantic.onErrorContainer
    val iconTint = if (isWarning) semantic.warning else semantic.error
    val hasLabelAction = onRetry != null && actionLabel != null
    Row(
        // 圆角与内衬同卡内按压块（10dp 圆角）：左 10dp；右侧胶囊 10dp、右侧图标钮 48dp 热区含 10dp 内衬 + 0dp 外衬 = 10dp 严格对称
        modifier = Modifier.fillMaxWidth()
            .squircleSurface(color = errorBg, cornerRadius = CandyRadius.Inner)
            .padding(
                start = 10.dp,
                end = if (onRetry == null || hasLabelAction) 10.dp else 0.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_info),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = message,
            modifier = Modifier.weight(1f).padding(vertical = 10.dp)
                // liveRegion 只给不在可点卡内的调用点：merge 进 clickable 后，卡内相对时间
                // 每分钟一变会让 TalkBack 整卡重播（RepoCard 关掉）
                .semantics { if (announce) liveRegion = LiveRegionMode.Polite },
            style = MiuixTheme.textStyles.footnote1,
            color = errorFg,
        )
        if (hasLabelAction) {
            ErrorBannerActionPill(
                text = actionLabel,
                containerColor = lerp(errorBg, errorFg, 0.12f),
                contentColor = errorFg,
                enabled = retryEnabled && !retrying,
                onClick = onRetry,
            )
        } else if (onRetry != null) {
            InlineRetryButton(
                color = lerp(errorBg, errorFg, 0.09f),
                iconTint = errorFg,
                onClick = onRetry,
                enabled = retryEnabled,
                retrying = retrying,
            )
        }
    }
}

@Composable
private fun InlineRetryButton(
    color: Color,
    iconTint: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
    retrying: Boolean = false,
) {
    val activeSpin = rememberMinDwellBusy(retrying)
    PressIconButton(
        onClick = onClick,
        enabled = enabled,
        busy = activeSpin,
        contentDescription = stringResource(R.string.retry),
        containerColor = color,
        // 保持 48dp 最小触控热区，10dp 内衬收出 28dp 视觉圆（配 16dp 图标）
        tintInset = 10.dp,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp).refreshRotation(activeSpin),
        )
    }
}

/**
 * 统一的空态 / 错误态页面组件：圆底图标 + 主文案 + 可选副文案 + 可选操作。
 * 全应用的「没有内容」时刻共用同一结构——居中呈现，不再缩在角落。
 *
 * 布局由调用方给：LazyColumn 里用 fillParentMaxHeight(0.45f)，
 * 普通容器里用 weight(1f)，弹层等紧凑场景用 [compact] + 固定纵向留白。
 *
 * @param icon 空态按内容使用搜索、提交或版本图标；错误态默认使用信息图标。
 * @param compact 紧凑档用于弹层和局部状态。
 */
@Composable
fun StatusPage(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isError: Boolean = false,
    compact: Boolean = false,
    subtitle: String? = null,
    subtitleMinLines: Int = 1,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionEnabled: Boolean = true,
    actionBusyText: String? = null,
    primaryAction: Boolean = !compact,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    secondaryActionEnabled: Boolean = true,
    @androidx.annotation.DrawableRes secondaryActionIcon: Int? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val statusIcon = icon ?: if (isError) ImageVector.vectorResource(R.drawable.ic_info) else null
    val circle = if (compact) 40.dp else 48.dp
    val iconSize = if (compact) 18.dp else 22.dp
    Column(
        modifier = modifier.padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (statusIcon != null) {
            Box(
                modifier = Modifier
                    .size(circle)
                    .clip(CircleShape)
                    .background(if (isError) semantic.errorContainer else scheme.surfaceContainerHigh)
                    .border(
                        width = CandyStroke.Hairline,
                        color = if (isError) semantic.error.copy(alpha = 0.24f) else scheme.outline,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = if (isError) semantic.error else scheme.onBackgroundVariant,
                    modifier = Modifier.size(iconSize),
                )
            }
            Spacer(Modifier.height(if (compact) 10.dp else 14.dp))
        }
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) {
                if (isError) liveRegion = LiveRegionMode.Polite
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = (if (compact) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.title2)
                    .copy(lineBreak = LineBreak.Heading),
                color = scheme.onBackground,
                textAlign = TextAlign.Center,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = (if (compact) MiuixTheme.textStyles.footnote1 else MiuixTheme.textStyles.body2)
                        .copy(
                            lineBreak = LineBreak.Heading,
                            fontFeatureSettings = "tnum",
                        ),
                    color = scheme.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                    minLines = subtitleMinLines,
                    modifier = Modifier.widthIn(max = 300.dp),
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
            val actionMod = Modifier.widthIn(min = if (compact) 104.dp else 128.dp)
            if (primaryAction) {
                PrimaryButton(
                    text = actionLabel,
                    onClick = onAction,
                    modifier = actionMod,
                    enabled = actionEnabled,
                    busyText = actionBusyText,
                )
            } else {
                SecondaryButton(
                    text = actionLabel,
                    onClick = onAction,
                    modifier = actionMod,
                    enabled = actionEnabled,
                    busyText = actionBusyText,
                )
            }
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            val hasPrimaryAction = actionLabel != null && onAction != null
            // 有主按钮时保留 ≥ 8dp 可点击目标净距；无主按钮时紧贴说明文案（6dp + 内置 8dp = 14dp，与图标→标题对称）
            Spacer(Modifier.height(if (hasPrimaryAction) 8.dp else 6.dp))
            LinkText(
                text = secondaryActionLabel,
                onClick = onSecondaryAction,
                enabled = secondaryActionEnabled,
                leadingIcon = secondaryActionIcon,
                textStyle = MiuixTheme.textStyles.body2.copy(
                    fontWeight = FontWeight.Medium,
                    lineHeightStyle = io.candy.tick.ui.theme.OpticalCenterLineHeightStyle,
                ),
                alignment = Alignment.Center,
            )
        }
    }
}

/** 在列表末尾显示当前列表的数量与单位（全站统一静默纯排印页脚，无装饰短线）。 */
@Composable
fun FooterText(@PluralsRes countLabel: Int, count: Int, modifier: Modifier = Modifier) {
    val footerColor = MiuixTheme.colorScheme.onSurfaceContainerVariant
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
    ) {
        Text(
            text = pluralStringResource(countLabel, count, count),
            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
            color = footerColor,
            textAlign = TextAlign.Center,
        )
    }
}

private val BannerButtonInset = 6.dp
private val BannerPillTouchInset = 9.dp

/** 首页和详情共用的刷新提示。已知恢复时间优先于缓存说明；点刷新钮原地旋转不触发下拉头。 */
@Composable
fun ErrorBanner(
    error: SourceError,
    hasSavedDetails: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    retrying: Boolean = false,
    onConfigureToken: (() -> Unit)? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val semantic = LocalCandySemanticColors.current
    val limited = error as? SourceError.RateLimited
    val isWarningTone = limited != null || hasSavedDetails
    val title = if (limited != null) stringResource(R.string.banner_rate_limit_title) else sourceErrorText(error)
    val hint = when {
        limited?.retryAt != null -> stringResource(R.string.banner_retry_after, relTimeUntilString(limited.retryAt))
        limited != null -> stringResource(R.string.status_error_subtitle)
        hasSavedDetails -> stringResource(R.string.banner_old_data_kept)
        else -> null
    }
    val containerBase = if (isWarningTone) semantic.warningContainer else semantic.errorContainer
    val accentColor = if (isWarningTone) semantic.warning else semantic.error
    val titleColor = if (isWarningTone) semantic.warning else semantic.onErrorContainer
    val panel = lerp(scheme.surfaceContainer, containerBase, 0.72f)
    val buttonColor = lerp(panel, accentColor, 0.12f)
    val pillColor = lerp(panel, accentColor, 0.15f)
    val tokenAction = onConfigureToken?.takeIf { limited != null }
    val horizontalPad = 14.dp
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(vertical = 6.dp)
            .squircleSurface(color = panel, cornerRadius = CandyRadius.Card)
            .squircleBorder(width = CandyStroke.Hairline, color = accentColor.copy(alpha = 0.24f), cornerRadius = CandyRadius.Card)
            // 左 14dp，右 8dp + 6dp 按钮内衬 = 14dp 严格对称
            .padding(start = horizontalPad, end = horizontalPad - BannerButtonInset),
    ) {
        // 左徽章（32+12=44dp）+ 两枚按钮（96dp）+ 间隔（8dp）= 148dp；大字体或窄窗时操作钮换行靠右。
        val minTextWidth = 156.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val narrowLayout = maxWidth - 148.dp < minTextWidth
        // 纵向留白按场景严格对称：
        // - 窄屏折行：顶 12dp、底 6dp + 按钮 6dp 内衬 = 12dp
        // - 常规带轻胶囊：顶 8dp + 标题 4dp = 12dp、底 3dp + 胶囊 9dp 透明热区 = 12dp
        // - 常规无胶囊：上下均 10dp
        val topPad = when {
            narrowLayout -> 12.dp
            tokenAction != null -> 8.dp
            else -> 10.dp
        }
        val bottomPad = when {
            narrowLayout -> 6.dp
            tokenAction != null -> 12.dp - BannerPillTouchInset
            else -> 10.dp
        }
        Column(Modifier.fillMaxWidth().padding(top = topPad, bottom = bottomPad)) {
            if (narrowLayout) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = BannerButtonInset),
                    verticalAlignment = if (tokenAction != null) Alignment.Top else Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ErrorBannerBadge(
                        buttonColor,
                        accentColor,
                        modifier = if (tokenAction != null) Modifier.padding(top = 2.dp) else Modifier,
                    )
                    ErrorBannerMessage(title, hint, titleColor, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tokenAction != null) {
                        ErrorBannerActionPill(
                            text = stringResource(R.string.action_configure_token),
                            containerColor = pillColor,
                            contentColor = accentColor,
                            onClick = tokenAction,
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    ErrorBannerActions(onRetry, onDismiss, buttonColor, accentColor, retrying = retrying)
                }
            } else if (tokenAction != null) {
                Row(verticalAlignment = Alignment.Top) {
                    ErrorBannerBadge(buttonColor, accentColor, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f).padding(top = 4.dp, end = 6.dp)) {
                        ErrorBannerMessage(title, hint, titleColor, Modifier.fillMaxWidth())
                        // 1dp + 胶囊上方 9dp 透明热区 = 10dp 视觉间距
                        Spacer(Modifier.height(10.dp - BannerPillTouchInset))
                        ErrorBannerActionPill(
                            text = stringResource(R.string.action_configure_token),
                            containerColor = pillColor,
                            contentColor = accentColor,
                            onClick = tokenAction,
                        )
                    }
                    ErrorBannerActions(onRetry, onDismiss, buttonColor, accentColor, retrying = retrying)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ErrorBannerBadge(buttonColor, accentColor)
                    Spacer(Modifier.width(12.dp))
                    ErrorBannerMessage(title, hint, titleColor, Modifier.weight(1f).padding(end = 6.dp))
                    ErrorBannerActions(onRetry, onDismiss, buttonColor, accentColor, retrying = retrying)
                }
            }
        }
    }
}

@Composable
private fun ErrorBannerBadge(color: Color, iconTint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(32.dp)
            .squircleSurface(color = color, cornerRadius = CandyRadius.Inner),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_info),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ErrorBannerMessage(title: String, hint: String?, titleColor: Color, modifier: Modifier) {
    val scheme = MiuixTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium, lineBreak = LineBreak.Heading),
            color = titleColor,
        )
        if (hint != null) {
            Text(
                text = hint,
                style = MiuixTheme.textStyles.footnote1.copy(lineBreak = LineBreak.Heading),
                color = scheme.onBackgroundVariant,
            )
        }
    }
}

@Composable
internal fun ErrorBannerActionPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val pressSrc = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    val motion = rememberMotionEnabled()
    // clickable 在纵向透明热区之前：视觉胶囊紧凑利落，触控热区完整达到 48dp；圆角与全站按钮体系统一为 12dp Squircle
    Box(
        modifier = Modifier
            .clickable(enabled = enabled, interactionSource = pressSrc, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = BannerPillTouchInset)
            .then(if (motion && enabled) Modifier.pressable(pressSrc, top.yukonga.miuix.kmp.utils.SinkFeedback()) else Modifier)
            .squircleSurface(
                color = if (enabled) containerColor else containerColor.copy(alpha = 0.5f),
                cornerRadius = CandyRadius.Control,
            )
            .indication(pressSrc, indication)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = SectionLabelStyle,
            color = contentColor.copy(alpha = if (enabled) 1f else 0.38f),
        )
    }
}

@Composable
private fun ErrorBannerActions(
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    color: Color,
    iconTint: Color,
    retrying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(modifier) {
        ErrorBannerButton(R.drawable.ic_refresh, R.string.retry, color, iconTint, onRetry, spinning = retrying)
        ErrorBannerButton(R.drawable.ic_close, R.string.banner_dismiss, color, iconTint, onDismiss)
    }
}

@Composable
private fun ErrorBannerButton(
    icon: Int,
    label: Int,
    color: Color,
    iconTint: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
    spinning: Boolean = false,
) {
    val activeSpin = if (icon == R.drawable.ic_refresh) rememberMinDwellBusy(spinning) else false
    PressIconButton(
        onClick = onClick,
        enabled = enabled,
        busy = activeSpin,
        contentDescription = stringResource(label),
        containerColor = color,
        tintInset = BannerButtonInset,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(icon),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp).then(if (icon == R.drawable.ic_refresh) Modifier.refreshRotation(activeSpin) else Modifier),
        )
    }
}
