package io.candy.tick.ui.inspect

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.candy.tick.R
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.DiffKind
import io.candy.tick.ui.common.CandyTextField
import io.candy.tick.ui.common.InputLimits
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.compactTouchHeight
import io.candy.tick.ui.common.TextFieldActionButton
import io.candy.tick.ui.common.TopBarIconButton
import io.candy.tick.ui.common.clearTextFieldAction
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.theme.CandyRadius
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable

/**
 * Snapshot 4-color CVD-friendly tokens tuned for >= 5.1:1 text contrast on Light surface
 * and >= 5.6:1 on Dark surface (Teal / Magenta / Deep Amber / Indigo).
 * Dual-coded badge foreground: Light `#FFFFFF` / Dark `#0B152E`.
 */
@Immutable
internal data class InspectDiffPalette(
    val add: Color,
    val addContainer: Color,
    val remove: Color,
    val removeContainer: Color,
    val change: Color,
    val changeContainer: Color,
    val move: Color,
    val moveContainer: Color,
    val onBadge: Color,
    val abi64Bg: Color,
    val abi64Fg: Color,
    val abi32Bg: Color,
    val abi32Fg: Color,
)

@Composable
internal fun rememberInspectDiffPalette(): InspectDiffPalette {
    val dark = LocalDarkTheme.current
    return if (dark) {
        InspectDiffPalette(
            add = Color(0xFF2DD4BF),           // Luminous Teal (9.6:1 on dark card, CVD-safe)
            addContainer = Color(0xFF122F2C),
            remove = Color(0xFFF472B6),        // Rose Magenta (6.6:1 on dark card, separates from warm amber)
            removeContainer = Color(0xFF3A192B),
            change = Color(0xFFFBBF24),        // Bright Gold Amber (10.8:1 on dark card)
            changeContainer = Color(0xFF36270F),
            move = Color(0xFF818CF8),          // Mineral Indigo (5.6:1 on dark card)
            moveContainer = Color(0xFF1E2142),
            onBadge = Color(0xFF0B152E),
            abi64Bg = Color(0xFF142F25),
            abi64Fg = Color(0xFF4DD19D),
            abi32Bg = Color(0xFF382710),
            abi32Fg = Color(0xFFF6B73C),
        )
    } else {
        InspectDiffPalette(
            add = Color(0xFF0A7873),           // Deep Mineral Teal (5.30:1 on white, CVD-safe)
            addContainer = Color(0xFFE0F4F3),
            remove = Color(0xFFC2185B),        // Deep Magenta Crimson (5.95:1 on white)
            removeContainer = Color(0xFFFCE7F0),
            change = Color(0xFFA85500),        // Deep Warm Amber (5.12:1 on white)
            changeContainer = Color(0xFFFEF2E0),
            move = Color(0xFF4338CA),          // Mineral Indigo (8.20:1 on white)
            moveContainer = Color(0xFFECEBFF),
            onBadge = Color(0xFFFFFFFF),
            abi64Bg = Color(0xFFE5F5EE),
            abi64Fg = Color(0xFF137A55),
            abi32Bg = Color(0xFFFEF3DC),
            abi32Fg = Color(0xFF965405),
        )
    }
}

internal fun InspectDiffPalette.colorFor(kind: DiffKind): Color = when (kind) {
    DiffKind.ADDED -> add
    DiffKind.REMOVED -> remove
    DiffKind.CHANGED -> change
    DiffKind.MOVED -> move
}

internal fun DiffKind.symbol(): String = when (this) {
    DiffKind.ADDED -> "+"
    DiffKind.REMOVED -> "−"
    DiffKind.CHANGED -> "~"
    DiffKind.MOVED -> "⇄"
}

@Composable
internal fun DiffSymbolBadge(
    symbol: String,
    color: Color,
    onBadge: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
) {
    val corner = if (size <= 16.dp) 4.dp else 5.dp
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = size, minHeight = size)
            .clip(RoundedCornerShape(corner))
            .background(color)
            .padding(horizontal = 2.dp)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = if (size <= 16.dp) 10.sp else 11.sp,
                lineHeight = if (size <= 16.dp) 12.sp else 13.sp,
                lineHeightStyle = io.candy.tick.ui.theme.OpticalCenterLineHeightStyle,
                fontWeight = FontWeight.Bold,
            ),
            color = onBadge,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun AbiBadgeChip(
    abi: Int,
    tinted: Boolean,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
) {
    val badgeText = AbiCode.bitBadge(abi) ?: return
    val scheme = MiuixTheme.colorScheme
    val palette = rememberInspectDiffPalette()
    val (bg, fg) = when {
        muted -> scheme.surfaceContainerHigh to scheme.onSurfaceContainerVariant.copy(alpha = 0.65f)
        tinted && AbiCode.is64Bit(abi) -> palette.abi64Bg to palette.abi64Fg
        tinted && AbiCode.is32Bit(abi) -> palette.abi32Bg to palette.abi32Fg
        else -> scheme.surfaceContainerHigh to scheme.onSurfaceContainerVariant
    }
    Box(
        modifier = modifier
            .squircleSurface(color = bg, cornerRadius = CandyRadius.Badge)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = badgeText,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
internal fun SoftCapsuleChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val isDark = LocalDarkTheme.current
    val inSheet = io.candy.tick.ui.common.LocalInSheetSurface.current
    val isGlassSheet = inSheet && io.candy.tick.ui.common.isGlassSheetSurface()
    val motion = rememberMotionEnabled()
    val interactionSource = remember { MutableInteractionSource() }
    val unselectedBg = when {
        isGlassSheet -> io.candy.tick.ui.common.sheetCardColor()
        inSheet -> io.candy.tick.ui.common.sheetCardColor()
        else -> scheme.surfaceContainerHigh
    }
    val bg by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else unselectedBg,
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "softCapsuleBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceContainerVariant,
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "softCapsuleFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            Color.Transparent
        } else if (isGlassSheet || inSheet) {
            io.candy.tick.ui.common.sheetCardBorderColor()
        } else {
            scheme.outline.copy(alpha = if (isDark) 0.9f else 0.55f)
        },
        animationSpec = if (motion) tween(Motion.MICRO) else snap(),
        label = "softCapsuleBorder",
    )
    Box(
        modifier = modifier
            .compactTouchHeight(34.dp)
            .heightIn(min = 48.dp)
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .then(if (motion) Modifier.pressable(interactionSource, SinkFeedback()) else Modifier)
                .squircleSurface(color = bg, cornerRadius = CandyRadius.Pill)
                .squircleBorder(
                    width = io.candy.tick.ui.theme.CandyStroke.Hairline,
                    color = borderColor,
                    cornerRadius = CandyRadius.Pill,
                )
                .indication(interactionSource, androidx.compose.foundation.LocalIndication.current)
                .padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontWeight = FontWeight.Medium,
                ),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                    ),
                    color = fg.copy(alpha = if (selected) 0.85f else 0.7f),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun SemanticPillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .squircleSurface(color = containerColor, cornerRadius = CandyRadius.Badge)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 100% aligned with ListScreen / StoreUpdatesScreen search bar:
 * - Reuses CandyTextField + InputLimits.SEARCH + TextFieldActionButton + clearTextFieldAction
 * - Auto-requests focus & keyboard on open; hides keyboard on IME Search
 */
@Composable
internal fun InspectSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }
    val clearSearch = clearTextFieldAction(searchFocus) { onQueryChange("") }

    LaunchedEffect(Unit) {
        io.candy.tick.util.runQuietly { searchFocus.requestFocus() }
        keyboard?.show()
    }

    CandyTextField(
        value = query,
        onValueChange = onQueryChange,
        maxLength = InputLimits.SEARCH,
        singleLine = true,
        label = placeholder,
        glassBackdrop = backdrop,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        trailingIcon = if (query.isNotEmpty()) {
            { TextFieldActionButton(onClick = clearSearch) }
        } else null,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(searchFocus),
    )
}

@Composable
internal fun PackageIconView(
    packageName: String,
    size: Dp = io.candy.tick.ui.common.AppIconSpec.CardSize,
    corner: Dp = io.candy.tick.ui.common.AppIconSpec.CardCorner,
    modifier: Modifier = Modifier,
) {
    io.candy.tick.ui.common.AppIconSlot(
        packageName = packageName,
        size = size,
        corner = corner,
        showFallbackGlyph = true,
        modifier = modifier,
    )
}

@Composable
internal fun InspectBarIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    val scheme = MiuixTheme.colorScheme
    TopBarIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        enabled = enabled,
        busy = busy,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(iconRes),
            contentDescription = null,
            tint = if (highlighted) scheme.primaryVariant else scheme.onBackground,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun Modifier.groupedCardSurface(
    index: Int,
    lastIndex: Int,
    color: Color,
): Modifier {
    val r = CandyRadius.Card
    val top = if (lastIndex <= 0 || index == 0) r else 0.dp
    val bottom = if (lastIndex <= 0 || index == lastIndex) r else 0.dp
    return this.squircleSurface(
        color = color,
        topStart = top,
        topEnd = top,
        bottomEnd = bottom,
        bottomStart = bottom,
    )
}

internal fun copyTextWithFeedback(
    context: android.content.Context,
    label: String,
    text: String,
    feedback: io.candy.tick.core.ui.FeedbackController? = null,
) {
    if (text.isBlank()) return
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
    val msg = context.getString(R.string.inspect_copied_toast)
    if (feedback != null) feedback.show(msg, false, null, null, null, null, false)
    else io.candy.tick.ui.common.Feedback.show(msg)
}
