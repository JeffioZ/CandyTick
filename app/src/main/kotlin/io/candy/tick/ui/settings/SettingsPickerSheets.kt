package io.candy.tick.ui.settings

import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.candy.tick.R
import io.candy.tick.ui.common.Motion
import io.candy.tick.ui.common.TilePressTone
import io.candy.tick.ui.common.rememberMotionEnabled
import io.candy.tick.ui.common.rememberTilePressState
import io.candy.tick.ui.common.tilePressScrim
import io.candy.tick.ui.theme.CandyStroke
import io.candy.tick.ui.theme.LocalDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// 同心圆角约束：外圈选中环圆角 = 内缩略图圆角(14dp) + 环宽与呼吸缝(5dp) = 19dp
private val VisualThumbCorner = 14.dp
private val VisualRingPadding = 5.dp
private val VisualRingCorner = VisualThumbCorner + VisualRingPadding

// 可视化缩略图底色：统一复用 CandySheet.sheetTileColor()
@Composable
private fun visualPickerTileColor(): androidx.compose.ui.graphics.Color =
    io.candy.tick.ui.common.sheetTileColor()

/** 桌面图标三档可视化选择弹层：3 枚通透大图标 + 外呼吸选中环（跟随系统垂直正中对称双拼） */
@Composable
internal fun AppIconPickerSheet(
    show: Boolean,
    selected: io.candy.tick.data.model.AppIconMode,
    onSelect: (io.candy.tick.data.model.AppIconMode) -> Unit,
    onDismiss: () -> Unit,
) {
    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.settings_app_icon),
        onDismissRequest = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .selectableGroup()
                    .padding(horizontal = 20.dp)
                    .padding(top = 0.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VisualPickerOption(
                    label = stringResource(R.string.app_icon_system),
                    selected = selected == io.candy.tick.data.model.AppIconMode.SYSTEM,
                    onClick = { onSelect(io.candy.tick.data.model.AppIconMode.SYSTEM) },
                    pressTone = TilePressTone.SPLIT,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { AppIconThumbnail(io.candy.tick.data.model.AppIconMode.SYSTEM) }
                VisualPickerOption(
                    label = stringResource(R.string.app_icon_light),
                    selected = selected == io.candy.tick.data.model.AppIconMode.LIGHT,
                    onClick = { onSelect(io.candy.tick.data.model.AppIconMode.LIGHT) },
                    pressTone = TilePressTone.LIGHT,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { AppIconThumbnail(io.candy.tick.data.model.AppIconMode.LIGHT) }
                VisualPickerOption(
                    label = stringResource(R.string.app_icon_dark),
                    selected = selected == io.candy.tick.data.model.AppIconMode.DARK,
                    onClick = { onSelect(io.candy.tick.data.model.AppIconMode.DARK) },
                    pressTone = TilePressTone.DARK,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { AppIconThumbnail(io.candy.tick.data.model.AppIconMode.DARK) }
            }
        }
    }
}

/** 深浅模式三档可视化选择弹层：与「桌面图标」同款三枚通透预览 + 外呼吸选中环 */
@Composable
internal fun ThemeModePickerSheet(
    show: Boolean,
    selected: io.candy.tick.data.model.ThemeMode,
    onSelect: (io.candy.tick.data.model.ThemeMode) -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: (() -> Unit)? = null,
) {
    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.settings_theme_mode),
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .selectableGroup()
                    .padding(horizontal = 20.dp)
                    .padding(top = 0.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VisualPickerOption(
                    label = stringResource(R.string.theme_mode_system),
                    selected = selected == io.candy.tick.data.model.ThemeMode.SYSTEM,
                    onClick = { onSelect(io.candy.tick.data.model.ThemeMode.SYSTEM) },
                    pressTone = TilePressTone.SPLIT,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { ThemeModeThumbnail(io.candy.tick.data.model.ThemeMode.SYSTEM) }
                VisualPickerOption(
                    label = stringResource(R.string.theme_mode_light),
                    selected = selected == io.candy.tick.data.model.ThemeMode.LIGHT,
                    onClick = { onSelect(io.candy.tick.data.model.ThemeMode.LIGHT) },
                    pressTone = TilePressTone.LIGHT,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { ThemeModeThumbnail(io.candy.tick.data.model.ThemeMode.LIGHT) }
                VisualPickerOption(
                    label = stringResource(R.string.theme_mode_dark),
                    selected = selected == io.candy.tick.data.model.ThemeMode.DARK,
                    onClick = { onSelect(io.candy.tick.data.model.ThemeMode.DARK) },
                    pressTone = TilePressTone.DARK,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { ThemeModeThumbnail(io.candy.tick.data.model.ThemeMode.DARK) }
            }
        }
    }
}

/** 同步频率四档可视化选择弹层：2×2 宫格（大字号/窄屏不挤碰，与深浅模式/图标/语言同款外呼吸选中环） */
@Composable
internal fun SyncFrequencyPickerSheet(
    show: Boolean,
    selected: io.candy.tick.data.model.SyncFrequency,
    onSelect: (io.candy.tick.data.model.SyncFrequency) -> Unit,
    onDismiss: () -> Unit,
) {
    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.settings_sync_frequency),
        onDismissRequest = onDismiss,
    ) {
        val rows = listOf(
            listOf(
                io.candy.tick.data.model.SyncFrequency.ON_OPEN,
                io.candy.tick.data.model.SyncFrequency.EVERY_6_HOURS,
            ),
            listOf(
                io.candy.tick.data.model.SyncFrequency.EVERY_12_HOURS,
                io.candy.tick.data.model.SyncFrequency.DAILY,
            ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .selectableGroup()
                .padding(horizontal = 20.dp)
                .padding(top = 0.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rows.forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { freq ->
                        val isSelected = selected == freq
                        VisualPickerOption(
                            label = frequencyLabel(freq),
                            selected = isSelected,
                            onClick = { onSelect(freq) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            SyncFrequencyThumbnail(frequency = freq, selected = isSelected)
                        }
                    }
                }
            }
        }
    }
}

/** 同步频率 52dp 缩略徽章：刷新图标 / 6h / 12h / 24h，与语言缩略图同材质并锁定 fontScale=1f */
@Composable
private fun SyncFrequencyThumbnail(
    frequency: io.candy.tick.data.model.SyncFrequency,
    selected: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val thumbShape = RoundedCornerShape(VisualThumbCorner)
    val tileBg = visualPickerTileColor()
    val fgColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) scheme.primaryVariant else scheme.onSurface,
        animationSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
        label = "syncFreqThumbFg",
    )
    val baseDensity = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1f)) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(thumbShape)
                .background(tileBg)
                .border(CandyStroke.Hairline, scheme.outline, thumbShape)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            if (frequency == io.candy.tick.data.model.SyncFrequency.ON_OPEN) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_refresh),
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                val code = when (frequency) {
                    io.candy.tick.data.model.SyncFrequency.EVERY_6_HOURS -> "6h"
                    io.candy.tick.data.model.SyncFrequency.EVERY_12_HOURS -> "12h"
                    else -> "24h"
                }
                Text(
                    text = code,
                    fontSize = 16.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor,
                )
            }
        }
    }
}

/** 语言三档可视化选择弹层：与「桌面图标 / 深浅模式」同款三枚字标缩略图 + 外呼吸选中环 */
@Composable
internal fun LanguagePickerSheet(
    show: Boolean,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: (() -> Unit)? = null,
) {
    io.candy.tick.ui.common.CandySheet(
        show = show,
        title = stringResource(R.string.settings_language),
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .selectableGroup()
                    .padding(horizontal = 20.dp)
                    .padding(top = 0.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VisualPickerOption(
                    label = stringResource(R.string.lang_system),
                    selected = selected.isEmpty(),
                    onClick = { onSelect("") },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { LanguageThumbnail(language = "", selected = selected.isEmpty()) }
                VisualPickerOption(
                    label = stringResource(R.string.lang_chinese),
                    selected = selected == "zh",
                    onClick = { onSelect("zh") },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { LanguageThumbnail(language = "zh", selected = selected == "zh") }
                VisualPickerOption(
                    label = stringResource(R.string.lang_english),
                    selected = selected == "en",
                    onClick = { onSelect("en") },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { LanguageThumbnail(language = "en", selected = selected == "en") }
            }
        }
    }
}

/** 语言 56dp 缩略预览（BCP 47 标准代码）：跟随系统用地球图标，语种统一 14.5sp 居中（zh-CN / en） */
@Composable
private fun LanguageThumbnail(language: String, selected: Boolean) {
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val thumbShape = RoundedCornerShape(VisualThumbCorner)
    val fgColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) scheme.primaryVariant else scheme.onSurface,
        animationSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
        label = "langThumbFg",
    )
    val tileBg = visualPickerTileColor()
    val baseDensity = LocalDensity.current
    // 缩略图内为图形化徽章（下方已有随系统缩放的可读标题），锁定 fontScale=1f 防大字号下挤碰裁切
    CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1f)) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(thumbShape)
                .background(tileBg)
                .border(CandyStroke.Hairline, scheme.outline, thumbShape)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            if (language.isEmpty()) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_globe),
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                val code = when (language) {
                    "zh" -> "zh-CN"
                    "en" -> "en"
                    else -> language
                }
                Text(
                    text = code,
                    fontSize = 14.5.sp,
                    lineHeight = 16.sp,
                    letterSpacing = (-0.2).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun VisualPickerOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pressTone: TilePressTone = TilePressTone.AUTO,
    thumbnail: @Composable () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val motionEnabled = rememberMotionEnabled()
    val hitShape = RoundedCornerShape(
        topStart = VisualRingCorner + 5.dp,
        topEnd = VisualRingCorner + 5.dp,
        bottomStart = io.candy.tick.ui.theme.CandyRadius.Card,
        bottomEnd = io.candy.tick.ui.theme.CandyRadius.Card,
    )
    val ringShape = RoundedCornerShape(VisualRingCorner)
    val ringColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) scheme.primaryVariant else scheme.primaryVariant.copy(alpha = 0f),
        animationSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
        label = "visualPickerRing",
    )
    val labelColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) scheme.primaryVariant else scheme.onSurfaceContainer,
        animationSpec = if (motionEnabled) tween(Motion.MICRO, easing = Motion.Decelerate) else androidx.compose.animation.core.snap(),
        label = "visualPickerLabel",
    )
    val press = rememberTilePressState(pressTone)
    Column(
        modifier = modifier
            .clip(hitShape)
            .background(press.focusBackground)
            .selectable(
                selected = selected,
                interactionSource = press.interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 外圈 2dp 主题主色选中环 + 3dp 呼吸缝（与桌面图标选择器共用）
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = press.tileScale
                    scaleY = press.tileScale
                }
                .border(2.dp, ringColor, ringShape)
                .padding(VisualRingPadding),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(VisualThumbCorner))
                    .tilePressScrim(press),
            ) {
                thumbnail()
            }
        }
        Text(
            text = label,
            style = io.candy.tick.ui.theme.LabelStrongStyle.copy(
                lineBreak = LineBreak.Heading,
            ),
            color = labelColor.copy(alpha = labelColor.alpha * press.labelAlpha),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 迷你深浅界面 56dp 缩略预览（100% 取自 Color.kt Mineral Cobalt 双色板 + 跟随系统垂直正中双拼） */
@Composable
private fun ThemeModeThumbnail(mode: io.candy.tick.data.model.ThemeMode) {
    val thumbShape = RoundedCornerShape(VisualThumbCorner)

    androidx.compose.foundation.Canvas(
        modifier = Modifier
            .size(56.dp)
            .clip(thumbShape)
            .border(CandyStroke.Hairline, io.candy.tick.ui.common.sheetCardBorderColor(), thumbShape),
    ) {
        fun drawMiniUi(dark: Boolean) {
            val bg = if (dark) io.candy.tick.ui.theme.DarkBackground else io.candy.tick.ui.theme.LightBackground
            val card = if (dark) io.candy.tick.ui.theme.DarkSurface else io.candy.tick.ui.theme.LightSurface
            val accent = if (dark) io.candy.tick.ui.theme.DarkPrimary else io.candy.tick.ui.theme.LightPrimary
            val pillBg = if (dark) io.candy.tick.ui.theme.DarkPrimaryContainer else io.candy.tick.ui.theme.LightPrimaryContainer
            val line1 = if (dark) io.candy.tick.ui.theme.DarkTextPrimary.copy(alpha = 0.58f)
            else io.candy.tick.ui.theme.LightTextPrimary.copy(alpha = 0.48f)
            val line2 = if (dark) io.candy.tick.ui.theme.DarkTextSecondary.copy(alpha = 0.36f)
            else io.candy.tick.ui.theme.LightTextSecondary.copy(alpha = 0.30f)

            drawRect(color = bg)
            val w = size.width
            val h = size.height
            val pad = w * 0.125f
            val cardW = w - pad * 2
            val r = androidx.compose.ui.geometry.CornerRadius(w * 0.10f, w * 0.10f)

            // 上方仓库卡片：钴蓝容器圆角方徽章 + 主色圆点 + 两行骨架
            val c1Top = h * 0.143f
            val c1H = h * 0.34f
            drawRoundRect(
                color = card,
                topLeft = androidx.compose.ui.geometry.Offset(pad, c1Top),
                size = androidx.compose.ui.geometry.Size(cardW, c1H),
                cornerRadius = r,
            )
            val badgeSize = w * 0.17f
            val badgeX = pad + w * 0.072f
            val badgeY = c1Top + (c1H - badgeSize) / 2f
            drawRoundRect(
                color = pillBg,
                topLeft = androidx.compose.ui.geometry.Offset(badgeX, badgeY),
                size = androidx.compose.ui.geometry.Size(badgeSize, badgeSize),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.054f, w * 0.054f),
            )
            drawCircle(
                color = accent,
                radius = w * 0.04f,
                center = androidx.compose.ui.geometry.Offset(badgeX + badgeSize / 2f, badgeY + badgeSize / 2f),
            )
            val textX = badgeX + badgeSize + w * 0.054f
            drawRoundRect(
                color = line1,
                topLeft = androidx.compose.ui.geometry.Offset(textX, c1Top + c1H * 0.30f),
                size = androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.05f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
            )
            drawRoundRect(
                color = line2,
                topLeft = androidx.compose.ui.geometry.Offset(textX, c1Top + c1H * 0.56f),
                size = androidx.compose.ui.geometry.Size(w * 0.215f, h * 0.043f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
            )

            // 下方次卡片：PrimaryContainer 浅钴蓝胶囊 + 主色圆点 + 细强调条
            val c2Top = c1Top + c1H + h * 0.062f
            val c2H = h * 0.312f
            drawRoundRect(
                color = card,
                topLeft = androidx.compose.ui.geometry.Offset(pad, c2Top),
                size = androidx.compose.ui.geometry.Size(cardW, c2H),
                cornerRadius = r,
            )
            val pillH = h * 0.134f
            val pillX = pad + w * 0.08f
            val pillW = cardW - w * 0.16f
            val pillY = c2Top + (c2H - pillH) / 2f
            drawRoundRect(
                color = pillBg,
                topLeft = androidx.compose.ui.geometry.Offset(pillX, pillY),
                size = androidx.compose.ui.geometry.Size(pillW, pillH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillH / 2f, pillH / 2f),
            )
            drawCircle(
                color = accent,
                radius = w * 0.036f,
                center = androidx.compose.ui.geometry.Offset(pillX + w * 0.09f, pillY + pillH / 2f),
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.85f),
                topLeft = androidx.compose.ui.geometry.Offset(pillX + w * 0.17f, pillY + (pillH - h * 0.045f) / 2f),
                size = androidx.compose.ui.geometry.Size(w * 0.30f, h * 0.045f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
            )
        }

        when (mode) {
            io.candy.tick.data.model.ThemeMode.LIGHT -> drawMiniUi(dark = false)
            io.candy.tick.data.model.ThemeMode.DARK -> drawMiniUi(dark = true)
            io.candy.tick.data.model.ThemeMode.SYSTEM -> {
                drawMiniUi(dark = false)
                val darkHalf = androidx.compose.ui.graphics.Path().apply {
                    addRect(
                        androidx.compose.ui.geometry.Rect(
                            left = size.width / 2f,
                            top = 0f,
                            right = size.width,
                            bottom = size.height,
                        ),
                    )
                }
                clipPath(darkHalf) {
                    drawMiniUi(dark = true)
                }
            }
        }
    }
}

/** 按桌面自适应图标真实几何比例绘制 56dp 缩略图（极简节拍环 Mineral Cobalt） */
@Composable
private fun AppIconThumbnail(mode: io.candy.tick.data.model.AppIconMode) {
    io.candy.tick.ui.common.CandyAppIconBadge(mode = mode, size = 56.dp, cornerRadius = VisualThumbCorner)
}

