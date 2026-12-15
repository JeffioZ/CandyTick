package io.candy.tick.ui.theme

import androidx.compose.ui.graphics.Color

/*
 * CandyTick 全量色板 —— Mineral Cobalt（矿物钴蓝 + 冷灰中性阶梯）
 * 规范基准：DESIGN.md §2.1–§2.4（全工程唯一取色来源，禁止业务页面硬编码色值）
 */

// ── 浅色主题 · 四级中性实底表面阶梯（L0 → L1 → L2 → L3）──
val LightBackground = Color(0xFFF4F6F9)       // L0 Canvas / Background
val LightSurface = Color(0xFFFFFFFF)          // L1 Surface / Card
val LightSurfaceHigh = Color(0xFFEAEFF5)      // L2 Elevated / Tonal Surface
val LightSurfaceOverlay = Color(0xFFFFFFFF)   // L3 Floating Overlay（配 0.5dp 描边 + 轻阴影）

// ── 浅色主题 · 品牌主色（Mineral Cobalt · 与 V3-B 海蓝宝石标识同源）──
val LightPrimary = Color(0xFF2658D6)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryVariant = Color(0xFF1E4EC7)
val LightOnPrimaryVariant = LightOnPrimary
val LightPrimaryContainer = Color(0xFFE8F0FE)
val LightOnPrimaryContainer = Color(0xFF193E9E)

// ── 浅色主题 · 文字阶梯 ──
val LightTextPrimary = Color(0xFF111622)
val LightTextSecondary = Color(0xFF4E586B)
val LightTextTertiary = Color(0xFF616D82)
val LightTextDisabled = Color(0xFFA6B0C2)

// ── 浅色主题 · 描边、分割线与遮罩 ──
val LightOutline = Color(0xFFDCE2EC)
val LightDivider = Color(0xFFE6EBF2)
val LightWindowDimming = Color(0x520B0F19)    // 32%

// ── 浅色主题 · 四大语义色（固定高辨识度，不随 Monet 漂移）──
val LightSuccess = Color(0xFF137A55)
val LightSuccessContainer = Color(0xFFE5F5EE)
val LightWarning = Color(0xFF965405)
val LightWarningContainer = Color(0xFFFDF3E3)
val LightError = Color(0xFFC42B37)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFCEBEC)
val LightOnErrorContainer = Color(0xFFA61F2B)
val LightInfo = Color(0xFF0D70A3)
val LightInfoContainer = Color(0xFFE6F4FC)

// ── 浅色主题 · 控件扩展槽位 ──
val LightOnSurfaceSecondary = Color(0xCC111622)
val LightOnSurfaceSummary = LightTextSecondary
val LightOnSurfaceActions = LightTextTertiary
val LightDisabledSurfaceText = LightTextDisabled
val LightSecondary = LightSurfaceHigh
val LightSecondaryVariant = LightSurfaceHigh
val LightSecondaryContainer = LightSurfaceHigh
val LightTertiaryContainer = LightPrimaryContainer
val LightDisabledPrimary = Color(0xFFAFC3F2)
val LightDisabledOnPrimary = Color(0xFFFFFFFF)
val LightDisabledButton = Color(0xFFE9EDF4)
val LightDisabledOnButton = Color(0xFF8B95A8)
val LightDisabledSecondary = LightDisabledButton
val LightSliderKeyPoint = Color(0x4D2658D6)
val LightSliderKeyPointForeground = LightPrimary
val LightSliderBackground = Color(0x12111622)

// ── 深色主题 · 四级中性实底表面阶梯（L0 → L1 → L2 → L3，严格按明度递增）──
val DarkBackground = Color(0xFF0F1115)        // L0 Canvas / Background
val DarkSurface = Color(0xFF171A20)           // L1 Surface / Card
val DarkSurfaceHigh = Color(0xFF20242D)       // L2 Elevated / Tonal Surface
val DarkSurfaceOverlay = Color(0xFF252A34)    // L3 Floating Overlay

// ── 深色主题 · 品牌主色（Mineral Cobalt · 呼应 V3-B 冰蓝天光）──
val DarkPrimary = Color(0xFF6FA0FF)
val DarkOnPrimary = Color(0xFF0B152E)
val DarkPrimaryVariant = Color(0xFF87AAFF)
val DarkOnPrimaryVariant = DarkOnPrimary
val DarkPrimaryContainer = Color(0xFF1C2A4A)
val DarkOnPrimaryContainer = Color(0xFFC7DAFF)

// ── 深色主题 · 文字阶梯 ──
val DarkTextPrimary = Color(0xFFEEF1F6)
val DarkTextSecondary = Color(0xFFA4AEBF)
val DarkTextTertiary = Color(0xFF8993A6)
val DarkTextDisabled = Color(0xFF4E5666)

// ── 深色主题 · 描边、分割线与遮罩 ──
val DarkOutline = Color(0xFF2D3340)
val DarkDivider = Color(0xFF252B36)
val DarkWindowDimming = Color(0x8A05070B)     // 54%

// ── 深色主题 · 四大语义色（固定高辨识度，不随 Monet 漂移）──
val DarkSuccess = Color(0xFF4DD19D)
val DarkSuccessContainer = Color(0xFF142F25)
val DarkWarning = Color(0xFFF0B44C)
val DarkWarningContainer = Color(0xFF332713)
val DarkError = Color(0xFFF57680)
val DarkOnError = Color(0xFF2D0A0E)
val DarkErrorContainer = Color(0xFF3B1B20)
val DarkOnErrorContainer = Color(0xFFFFA3AA)
val DarkInfo = Color(0xFF58C4F6)
val DarkInfoContainer = Color(0xFF132A3C)

// ── 深色主题 · 控件扩展槽位 ──
val DarkOnSurfaceSecondary = Color(0xCCEEF1F6)
val DarkOnSurfaceSummary = DarkTextSecondary
val DarkOnSurfaceActions = DarkTextTertiary
val DarkDisabledSurfaceText = DarkTextDisabled
val DarkSecondary = DarkSurfaceHigh
val DarkSecondaryVariant = DarkSurfaceHigh
val DarkSecondaryContainer = DarkSurfaceHigh
val DarkTertiaryContainer = DarkPrimaryContainer
val DarkDisabledPrimary = Color(0xFF253558)
val DarkDisabledOnPrimary = DarkTextTertiary
val DarkDisabledButton = Color(0xFF262B36)
val DarkDisabledOnButton = Color(0xFF7C8598)
val DarkDisabledSecondary = DarkDisabledButton
val DarkSliderKeyPoint = Color(0x4D6FA0FF)
val DarkSliderKeyPointForeground = DarkPrimary
val DarkSliderBackground = Color(0x24EEF1F6)

// ── 仓库活跃度状态五色（与新语义色体系对齐）──
data class StatusColors(val bar: Color, val badgeContainer: Color, val badgeText: Color)

val StatusActiveLight = StatusColors(LightSuccess, LightSuccessContainer, LightSuccess)
val StatusModerateLight = StatusColors(LightWarning, LightWarningContainer, LightWarning)
val StatusLowLight = StatusColors(Color(0xFFC25E10), Color(0xFFFCEFE4), Color(0xFF9A4708))
val StatusAbandonedLight = StatusColors(LightError, LightErrorContainer, LightOnErrorContainer)
val StatusArchivedLight = StatusColors(LightTextTertiary, LightSurfaceHigh, LightTextSecondary)

val StatusActiveDark = StatusColors(DarkSuccess, Color(0xFF172B26), Color(0xFF63D1A7))
val StatusModerateDark = StatusColors(DarkWarning, Color(0xFF2D2518), Color(0xFFE8B55B))
val StatusLowDark = StatusColors(Color(0xFFF59A57), Color(0xFF302119), Color(0xFFEE9B5F))
val StatusAbandonedDark = StatusColors(DarkError, Color(0xFF331D22), Color(0xFFF59BA2))
val StatusArchivedDark = StatusColors(DarkTextTertiary, DarkSurfaceHigh, DarkTextSecondary)

// ── 发现页排行榜 #1 / #2 / #3 纯正金属金/银/铜徽章色（极轻顶光渐变 + 0.5dp 细边，去蓝银/粉铜偏色，全对 ≥ 5.8:1 WCAG AA）──
data class RankBadgeColors(val top: Color, val bottom: Color, val border: Color, val content: Color)

val RankFirstLight = RankBadgeColors(Color(0xFFFDF0C4), Color(0xFFF7DF9B), Color(0xFFDFBA5D), Color(0xFF7A4B00))  // 香槟暖金
val RankSecondLight = RankBadgeColors(Color(0xFFF0F1F4), Color(0xFFDCDFE5), Color(0xFFB6BCC7), Color(0xFF343942)) // 纯正冷银
val RankThirdLight = RankBadgeColors(Color(0xFFF5E1CE), Color(0xFFE7C8AA), Color(0xFFCE9D72), Color(0xFF763E16))  // 暖古铜

val RankFirstDark = RankBadgeColors(Color(0xFF433414), Color(0xFF31250D), Color(0xFF785E24), Color(0xFFF7CB5C))   // 深锻金
val RankSecondDark = RankBadgeColors(Color(0xFF3A3E47), Color(0xFF2B2F37), Color(0xFF5C626E), Color(0xFFE5E8EE))  // 深冷银
val RankThirdDark = RankBadgeColors(Color(0xFF402A1B), Color(0xFF2E1E13), Color(0xFF704A30), Color(0xFFE8A574))   // 深古铜

// ── 仓库字母头像（低眩光矿物色调，渐变两端对白字均 ≥ 4.5:1 WCAG AA）──
val AvatarPalette = listOf(
    Color(0xFF2658D6) to Color(0xFF1C44BA), // 矿物钴蓝（与 V3-B 标识同源）
    Color(0xFF156D68) to Color(0xFF0E524E), // 深青瓷
    Color(0xFF4752C4) to Color(0xFF333C9C), // 靛蓝
    Color(0xFF6B48C7) to Color(0xFF5133A1), // 柔紫
    Color(0xFFB53B62) to Color(0xFF8C2A4A), // 莓红
    Color(0xFF1B6E8C) to Color(0xFF12526B), // 雾海蓝
    Color(0xFF23754E) to Color(0xFF175739), // 松针绿
    Color(0xFF4B5E75) to Color(0xFF364559), // 岩灰蓝
)
