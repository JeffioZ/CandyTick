package io.candy.tick.ui.common

import androidx.annotation.PluralsRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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

/** Inline recovery for repository cards. Measure the retry action before the message wraps. */
@Composable
internal fun InlineErrorRow(
    message: String,
    onRetry: (() -> Unit)?,
    retryEnabled: Boolean = true,
    showRetryLabel: Boolean = false,
    announce: Boolean = true,
    actionLabel: String? = null,
    isWarning: Boolean = false,
) {
    val semantic = LocalCandySemanticColors.current
    val errorBg = if (isWarning) semantic.warningContainer else semantic.errorContainer
    val errorFg = if (isWarning) semantic.warning else semantic.onErrorContainer
    val iconTint = if (isWarning) semantic.warning else semantic.error
    Row(
        // 圆角与内衬同卡内按压块（10dp 圆角、8dp 内衬）：图标落在所在卡片的文字线上
        modifier = Modifier.fillMaxWidth()
            .background(errorBg, RoundedCornerShape(CandyRadius.Inner))
            .padding(start = 10.dp, end = if (onRetry == null) 10.dp else 4.dp),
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
        if (onRetry != null && (showRetryLabel || actionLabel != null)) {
            CompactTextAction(onClick = onRetry, enabled = retryEnabled, surface = errorBg) {
                Text(
                    text = actionLabel ?: stringResource(R.string.retry),
                    style = SectionLabelStyle,
                    color = errorFg.copy(alpha = if (retryEnabled) 1f else 0.38f),
                )
            }
        } else if (onRetry != null) {
            ErrorBannerButton(
                R.drawable.ic_refresh, R.string.retry, lerp(errorBg, errorFg, 0.09f), errorFg,
                onRetry, enabled = retryEnabled,
            )
        }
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
            if (primaryAction) {
                PrimaryButton(
                    text = actionLabel,
                    onClick = onAction,
                    enabled = actionEnabled,
                    busyText = actionBusyText,
                )
            } else {
                SecondaryButton(
                    text = actionLabel,
                    onClick = onAction,
                    enabled = actionEnabled,
                    busyText = actionBusyText,
                )
            }
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            // 相邻可点击热区保留 ≥ 8dp 净距（DESIGN.md §6.4）
            Spacer(Modifier.height(8.dp))
            LinkText(
                text = secondaryActionLabel,
                onClick = onSecondaryAction,
                enabled = secondaryActionEnabled,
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
            .padding(top = 24.dp),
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

/** 首页和详情共用的刷新提示。已知恢复时间优先于缓存说明。 */
@Composable
fun ErrorBanner(
    error: SourceError,
    hasSavedDetails: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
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
    val bannerShape = RoundedCornerShape(CandyRadius.Card)
    val tokenAction = onConfigureToken?.takeIf { limited != null }
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(vertical = 6.dp)
            .background(panel, bannerShape)
            .border(CandyStroke.Hairline, accentColor.copy(alpha = 0.24f), bannerShape)
            // 底部存在 48dp CompactTextAction 时其下缘已含 ~15dp 透明留白，收掉外层 8dp 避免上紧下松
            .padding(
                start = 16.dp,
                end = 16.dp - BannerButtonInset,
                top = 8.dp,
                bottom = if (tokenAction != null) 0.dp else 8.dp,
            ),
    ) {
        // 左徽章（32+12=44dp）+ 两枚按钮（96dp）+ 间隔（8dp）= 148dp；大字体或窄窗时操作钮换行靠右。
        val minTextWidth = 156.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val narrowLayout = maxWidth - 148.dp < minTextWidth
        Column(Modifier.fillMaxWidth()) {
            if (narrowLayout) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = BannerButtonInset),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ErrorBannerBadge(buttonColor, accentColor)
                    ErrorBannerMessage(title, hint, titleColor, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tokenAction != null) {
                        CompactTextAction(onClick = tokenAction, surface = panel) {
                            Text(
                                text = stringResource(R.string.action_configure_token),
                                style = SectionLabelStyle,
                                color = accentColor,
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    ErrorBannerActions(onRetry, onDismiss, buttonColor, accentColor)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ErrorBannerBadge(buttonColor, accentColor)
                    Spacer(Modifier.width(12.dp))
                    ErrorBannerMessage(title, hint, titleColor, Modifier.weight(1f).padding(end = 8.dp))
                    ErrorBannerActions(onRetry, onDismiss, buttonColor, accentColor)
                }
                if (tokenAction != null) {
                    // 抵消 CompactTextAction 左侧 6dp 墨迹内衬，使「配置令牌」文字左缘与上方标题（44dp）严格对齐
                    Box(modifier = Modifier.padding(start = 44.dp - TextActionInset)) {
                        CompactTextAction(onClick = tokenAction, surface = panel) {
                            Text(
                                text = stringResource(R.string.action_configure_token),
                                style = SectionLabelStyle,
                                color = accentColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBannerBadge(color: Color, iconTint: Color) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(CandyRadius.Inner))
            .background(color),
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
            Text(text = hint, style = MiuixTheme.textStyles.footnote1, color = scheme.onBackgroundVariant)
        }
    }
}

@Composable
private fun ErrorBannerActions(
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    color: Color,
    iconTint: Color,
    modifier: Modifier = Modifier,
) {
    Row(modifier) {
        ErrorBannerButton(R.drawable.ic_refresh, R.string.retry, color, iconTint, onRetry)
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
) {
    PressIconButton(
        onClick = onClick,
        enabled = enabled,
        contentDescription = stringResource(label),
        containerColor = color,
        tintInset = BannerButtonInset,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(icon),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
    }
}
