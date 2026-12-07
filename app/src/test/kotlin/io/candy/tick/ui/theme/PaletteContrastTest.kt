package io.candy.tick.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteContrastTest {
    @Test fun settingsIconContainersStayReadableInLightAndDark() {
        assertContrast(LightTextPrimary, LightSurfaceHigh, 4.5f)
        assertContrast(DarkTextPrimary, DarkSurfaceHigh, 4.5f)
        assertContrast(LightOnPrimaryContainer, LightPrimaryContainer, 4.5f)
        assertContrast(DarkOnPrimaryContainer, DarkPrimaryContainer, 4.5f)
        assertContrast(LightWarning, LightWarningContainer, 4.5f)
        assertContrast(DarkWarning, DarkWarningContainer, 4.5f)
        assertContrast(LightError, LightErrorContainer, 4.5f)
        assertContrast(DarkError, DarkErrorContainer, 4.5f)
        assertContrast(LightSuccess, LightSuccessContainer, 4.5f)
        assertContrast(DarkSuccess, DarkSuccessContainer, 4.5f)
        assertContrast(LightInfo, LightInfoContainer, 4.5f)
        assertContrast(DarkInfo, DarkInfoContainer, 4.5f)
    }

    @Test fun lightFeedbackTextActionsAndStatusIconsStayReadable() {
        // Decorative hairline edge against the L3 pill fill, separate from text and action contrast.
        assertContrast(LightOutline, LightSurfaceOverlay, 1.25f)
        assertContrast(LightTextPrimary, LightSurfaceOverlay, 4.5f)
        assertContrast(LightPrimaryVariant, LightSurfaceOverlay, 4.5f)
        assertContrast(LightError, LightSurfaceOverlay, 4.5f)
        assertContrast(LightOnErrorContainer, LightSurfaceOverlay, 4.5f)
    }

    @Test fun fieldStrokesStayVisibleAgainstTheirSurfaces() {
        // 未聚焦输入框描边（outline 槽）与页面/容器底色保持清晰边界。
        assertContrast(LightOutline, LightSurface, 1.25f)
        assertContrast(DarkOutline, DarkBackground, 1.3f)
    }

    @Test fun darkFeedbackTextActionsAndStatusIconsStayReadable() {
        assertContrast(DarkOutline, DarkSurfaceOverlay, 1.1f)
        assertContrast(DarkTextPrimary, DarkSurfaceOverlay, 4.5f)
        assertContrast(DarkPrimaryVariant, DarkSurfaceOverlay, 4.5f)
        assertContrast(DarkError, DarkSurfaceOverlay, 4.5f)
        assertContrast(DarkOnErrorContainer, DarkSurfaceOverlay, 4.5f)
    }

    @Test fun smallSupportingTextStaysReadableOnItsSurfaces() {
        assertContrast(LightOnPrimary, LightPrimary, 6.0f)
        assertContrast(DarkOnPrimary, DarkPrimary, 6.0f)
        assertContrast(LightTextSecondary, LightSurface, 6.5f)
        assertContrast(DarkTextSecondary, DarkSurface, 6.5f)
        for (background in listOf(LightBackground, LightSurface, LightSurfaceHigh)) {
            assertContrast(LightTextSecondary, background, 4.5f)
            assertContrast(LightTextTertiary, background, 4.5f)
        }
        for (background in listOf(DarkBackground, DarkSurface, DarkSurfaceHigh, DarkSurfaceOverlay)) {
            assertContrast(DarkTextSecondary, background, 4.5f)
            assertContrast(DarkTextTertiary, background, 4.5f)
        }
    }

    @Test fun repositoryInitialsStayReadableAcrossAvatarGradients() {
        for ((start, end) in AvatarPalette) {
            assertContrast(Color.White, start, 4.5f)
            assertContrast(Color.White, end, 4.5f)
        }
    }

    @Test fun releaseOutlineBadgeTextStaysReadableOnCardSurfaces() {
        assertContrast(LightPrimaryVariant, LightSurface, 4.5f)
        assertContrast(LightWarning, LightSurface, 4.5f)
        assertContrast(DarkPrimaryVariant, DarkSurface, 4.5f)
        assertContrast(DarkWarning, DarkSurface, 4.5f)
    }

    @Test fun statusBadgesAndReadmeAlertsMeetContrastInLightAndDark() {
        for (status in listOf(
            StatusActiveLight, StatusModerateLight, StatusLowLight, StatusAbandonedLight, StatusArchivedLight,
            StatusActiveDark, StatusModerateDark, StatusLowDark, StatusAbandonedDark, StatusArchivedDark,
        )) {
            assertContrast(status.badgeText, status.badgeContainer, 4.5f)
        }
        for (fg in listOf(LightInfo, LightSuccess, LightWarning, LightError, LightPrimaryVariant)) {
            assertContrast(fg, LightSurfaceHigh, 4.5f)
        }
        for (fg in listOf(DarkInfo, DarkSuccess, DarkWarning, DarkError, DarkPrimaryVariant)) {
            assertContrast(fg, DarkSurfaceHigh, 4.5f)
        }
    }

    private fun assertContrast(a: Color, b: Color, minimum: Float) {
        val first = a.luminance()
        val second = b.luminance()
        val ratio = (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
        assertTrue("Expected at least $minimum, got $ratio", ratio >= minimum)
    }
}
