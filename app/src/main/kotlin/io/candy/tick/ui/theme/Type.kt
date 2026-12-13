package io.candy.tick.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.defaultTextStyles

/** 按钮、胶囊徽章与紧凑技术标签的光学垂直居中行高配置（保持标准行盒高度并居中字形，消除中英文混排视觉偏下）。 */
val OpticalCenterLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/*
 * CandyTick 排版阶梯（对齐 DESIGN.md §3.1）：
 * - 系统无衬线字体作为主字体，覆盖 miuix-ui 0.9.5-rc05 的 TextStyles 全部 14 个槽位；
 * - 等宽与语义扩展样式作为独立 Token，不侵入 14 槽，供业务组件收敛复用。
 */
val CandyTextStyles: TextStyles = defaultTextStyles(
    title1 = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    title2 = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    title3 = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    title4 = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    headline1 = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
    headline2 = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
    subtitle = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
    ),
    main = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    body1 = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    paragraph = TextStyle(
        fontSize = 15.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    body2 = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    button = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
        lineHeightStyle = OpticalCenterLineHeightStyle,
    ),
    footnote1 = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    footnote2 = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp,
        lineHeightStyle = OpticalCenterLineHeightStyle,
    ),
)

/** 次级强调标签样式：版本对比、筛选芯片、次级状态行、紧凑文字操作（13sp Medium）。 */
val LabelStrongStyle = TextStyle(
    fontSize = 13.sp,
    lineHeight = 18.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.sp,
)

/** 折叠头 / 区块内联小标题样式：Release 折叠头、内联操作强调（13sp SemiBold）。 */
val SectionLabelStyle = TextStyle(
    fontSize = 13.sp,
    lineHeight = 18.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.1.sp,
)

/** 计数角标与强调型微徽章样式：底栏更新角标、Release 徽章、安装包计数（12sp SemiBold + tnum + 光学居中）。 */
val BadgeNumericStyle = TextStyle(
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.1.sp,
    fontFeatureSettings = "tnum",
    lineHeightStyle = OpticalCenterLineHeightStyle,
)

/** 等宽技术标识样式：短 SHA、文件名、仓库路径、子文档路径、错误码（12sp 整数阶梯 + tnum + 光学居中）。 */
val MonoTokenStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.Medium,
    fontFeatureSettings = "tnum",
    lineHeightStyle = OpticalCenterLineHeightStyle,
)

/** 等宽代码块样式：Release Notes 代码块与英文提交原文。 */
val MonoCodeBlockStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 20.sp,
    fontWeight = FontWeight.Normal,
)

/**
 * 分段页签局部排版覆写：Miuix 原生页签用 `body2`（未选中）与 `subtitle`（选中）；
 * 本项目全局 `subtitle` 为 13sp 分组标题，局部覆写为与 `body2` 同字号（14sp SemiBold）消除选中缩字。
 */
@Composable
internal fun SegmentedTabTheme(content: @Composable () -> Unit) {
    val baseStyles = MiuixTheme.textStyles
    val tabTextStyles = remember(baseStyles) {
        baseStyles.copy(subtitle = baseStyles.body2.copy(fontWeight = FontWeight.SemiBold))
    }
    MiuixTheme(
        colors = MiuixTheme.colorScheme,
        textStyles = tabTextStyles,
        content = content,
    )
}
