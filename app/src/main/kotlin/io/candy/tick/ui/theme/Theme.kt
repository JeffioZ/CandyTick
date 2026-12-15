package io.candy.tick.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.candy.tick.data.model.ThemeMode
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import top.yukonga.miuix.kmp.utils.MiuixIndication

/** 当前生效的主题是否深色（状态色深浅变体等消费方使用） */
val LocalDarkTheme = staticCompositionLocalOf { false }

// Mineral Cobalt 双色板：Miuix 53 槽全量映射，不残留库默认蓝
val CandyLightColors = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryVariant = LightPrimaryVariant,
    onPrimaryVariant = LightOnPrimaryVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    disabledPrimary = LightDisabledPrimary,
    disabledOnPrimary = LightDisabledOnPrimary,
    disabledPrimaryButton = LightDisabledButton,
    disabledOnPrimaryButton = LightDisabledOnButton,
    disabledPrimarySlider = LightDisabledPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightTextPrimary,
    secondaryVariant = LightSecondaryVariant,
    onSecondaryVariant = LightTextSecondary,
    disabledSecondary = LightDisabledSecondary,
    disabledOnSecondary = LightDisabledOnButton,
    disabledSecondaryVariant = LightDisabledSecondary,
    disabledOnSecondaryVariant = LightDisabledOnButton,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightTextSecondary,
    secondaryContainerVariant = LightSecondaryVariant,
    onSecondaryContainerVariant = LightTextTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnPrimaryContainer,
    tertiaryContainerVariant = LightTertiaryContainer,
    background = LightBackground,
    onBackground = LightTextPrimary,
    onBackgroundVariant = LightTextSecondary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurface,
    onSurfaceSecondary = LightOnSurfaceSecondary,
    onSurfaceVariantSummary = LightOnSurfaceSummary,
    onSurfaceVariantActions = LightOnSurfaceActions,
    disabledOnSurface = LightDisabledSurfaceText,
    surfaceContainer = LightSurface,
    onSurfaceContainer = LightTextPrimary,
    onSurfaceContainerVariant = LightTextTertiary,
    surfaceContainerHigh = LightSurfaceHigh,
    onSurfaceContainerHigh = LightTextSecondary,
    surfaceContainerHighest = LightSurfaceOverlay,
    onSurfaceContainerHighest = LightTextPrimary,
    outline = LightOutline,
    dividerLine = LightDivider,
    windowDimming = LightWindowDimming,
    sliderKeyPoint = LightSliderKeyPoint,
    sliderKeyPointForeground = LightSliderKeyPointForeground,
    sliderBackground = LightSliderBackground,
)

val CandyDarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryVariant = DarkPrimaryVariant,
    onPrimaryVariant = DarkOnPrimaryVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    disabledPrimary = DarkDisabledPrimary,
    disabledOnPrimary = DarkDisabledOnPrimary,
    disabledPrimaryButton = DarkDisabledButton,
    disabledOnPrimaryButton = DarkDisabledOnButton,
    disabledPrimarySlider = DarkDisabledPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkTextPrimary,
    secondaryVariant = DarkSecondaryVariant,
    onSecondaryVariant = DarkTextSecondary,
    disabledSecondary = DarkDisabledSecondary,
    disabledOnSecondary = DarkDisabledOnButton,
    disabledSecondaryVariant = DarkDisabledSecondary,
    disabledOnSecondaryVariant = DarkDisabledOnButton,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkTextSecondary,
    secondaryContainerVariant = DarkSecondaryVariant,
    onSecondaryContainerVariant = DarkTextTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnPrimaryContainer,
    tertiaryContainerVariant = DarkTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    onBackgroundVariant = DarkTextSecondary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkBackground,
    onSurfaceSecondary = DarkOnSurfaceSecondary,
    onSurfaceVariantSummary = DarkOnSurfaceSummary,
    onSurfaceVariantActions = DarkOnSurfaceActions,
    disabledOnSurface = DarkDisabledSurfaceText,
    surfaceContainer = DarkSurface,
    onSurfaceContainer = DarkTextPrimary,
    onSurfaceContainerVariant = DarkTextTertiary,
    surfaceContainerHigh = DarkSurfaceHigh,
    onSurfaceContainerHigh = DarkTextSecondary,
    surfaceContainerHighest = DarkSurfaceOverlay,
    onSurfaceContainerHighest = DarkTextPrimary,
    outline = DarkOutline,
    dividerLine = DarkDivider,
    windowDimming = DarkWindowDimming,
    sliderKeyPoint = DarkSliderKeyPoint,
    sliderKeyPointForeground = DarkSliderKeyPointForeground,
    sliderBackground = DarkSliderBackground,
)

/**
 * CandyTick 根主题：
 * - 支持 ThemeMode 三档（SYSTEM / LIGHT / DARK）及 Android 12+ 动态取色扩展（dynamicColor）；
 * - 统一覆写 MiuixTheme 14 槽 TextStyles 与 53 槽 Colors；
 * - 固定语义色通过 LocalCandySemanticColors 独立下发，确保动态取色下语义不漂移。
 */
@Composable
fun CandyTickTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    glassEffect: Boolean = true,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val useMonet = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val glassEnabled = glassEffect && isGlassEffectSupported()
    val semanticColors = if (dark) DarkCandySemanticColors else LightCandySemanticColors

    @Composable
    fun ThemeBindings(body: @Composable () -> Unit) {
        io.candy.tick.ui.common.ProvideMotionPreference {
            val activeColors = MiuixTheme.colorScheme
            // 全局按压反馈统一使用 Miuix 原生 MiuixIndication
            val indication = remember(activeColors.onBackground) {
                MiuixIndication(color = activeColors.onBackground)
            }
            // 静态 MiuixTheme 不会自动同步 LocalContentColor，这里统一补齐
            CompositionLocalProvider(
                LocalContentColor provides activeColors.onBackground,
                LocalDarkTheme provides dark,
                LocalGlassEffectEnabled provides glassEnabled,
                LocalCandySemanticColors provides semanticColors,
                LocalIndication provides indication,
            ) {
                SystemBars(dark = dark, windowBackground = activeColors.background)
                body()
            }
        }
    }

    // 单一 MiuixTheme(controller = ...) 组合分支：切换 dynamicColor / themeMode 时
    // 原地更新色板而不销毁内容子树，避免重置 AppNavHost 导航栈与页面状态。
    val mode = when {
        useMonet && themeMode == ThemeMode.SYSTEM -> ColorSchemeMode.MonetSystem
        useMonet && themeMode == ThemeMode.LIGHT -> ColorSchemeMode.MonetLight
        useMonet -> ColorSchemeMode.MonetDark
        themeMode == ThemeMode.SYSTEM -> ColorSchemeMode.System
        themeMode == ThemeMode.LIGHT -> ColorSchemeMode.Light
        else -> ColorSchemeMode.Dark
    }
    val controller = remember(mode) {
        ThemeController(
            colorSchemeMode = mode,
            lightColors = CandyLightColors,
            darkColors = CandyDarkColors,
        )
    }
    MiuixTheme(controller = controller, textStyles = CandyTextStyles) {
        ThemeBindings(content)
    }
}

/** edge-to-edge：按主题档差值同步窗口底色与系统栏图标明暗（避免首帧与 onCreate 重复触发 DecorView 重绘） */
@Composable
private fun SystemBars(dark: Boolean, windowBackground: Color) {
    val view = LocalView.current
    DisposableEffect(view, dark, windowBackground) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val bgArgb = windowBackground.toArgb()
            // 同步窗口底色：主题切换时消除 Compose 深色内容叠在浅色窗口底上的闪白
            if ((window.decorView.background as? ColorDrawable)?.color != bgArgb) {
                window.decorView.setBackgroundColor(bgArgb)
            }
            // 29+：关掉系统给三键导航栏强加的灰色对比纱罩
            if (window.isNavigationBarContrastEnforced) {
                window.isNavigationBarContrastEnforced = false
            }
            val controller = WindowCompat.getInsetsController(window, view)
            val lightBars = !dark
            if (controller.isAppearanceLightStatusBars != lightBars) {
                controller.isAppearanceLightStatusBars = lightBars
            }
            if (controller.isAppearanceLightNavigationBars != lightBars) {
                controller.isAppearanceLightNavigationBars = lightBars
            }
        }
        onDispose {}
    }
}
