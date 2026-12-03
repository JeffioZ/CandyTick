package io.candy.tick.util

import org.junit.Assert.assertTrue
import org.junit.Test

class ReadmeHtmlBuilderTest {

    private fun sampleTheme(isDark: Boolean) = ReadmeThemeColors(
        isDark = isDark,
        textHex = if (isDark) "#E6E6E6" else "#1A1A1A",
        mutedTextHex = "#888888",
        linkHex = "#3482FF",
        surfaceHex = if (isDark) "#1C1C1E" else "#FFFFFF",
        subtleSurfaceHex = if (isDark) "#2C2C2E" else "#F4F5F7",
        borderHex = "#333333",
        accentHex = "#3482FF",
        noteHex = "#3482FF",
        tipHex = "#2EA043",
        importantHex = "#8957E5",
        warningHex = "#D29922",
        cautionHex = "#F85149",
    )

    @Test
    fun `wraps body with CSP, dark color-scheme, theme CSS and JS bridges`() {
        val html = ReadmeHtmlBuilder.wrap("<h1 id=\"user-content-hello\">Hello</h1>", sampleTheme(isDark = true))
        assertTrue(html.contains("Content-Security-Policy"))
        assertTrue(html.contains("script-src 'nonce-"))
        assertTrue(html.contains("<script nonce=\""))
        assertTrue(html.contains("""<meta name="color-scheme" content="dark">"""))
        assertTrue(html.contains("#gh-light-mode-only"))
        assertTrue(html.contains(ReadmeHtmlBuilder.JS_BRIDGE_NAME))
        assertTrue(html.contains("__candyScrollToAnchor"))
        assertTrue(html.contains("getClientRects"))
        assertTrue(html.contains("href.charAt(0) === '#'"))
        assertTrue(html.contains("__candyCollectTranslatable"))
        assertTrue(html.contains("__candyApplyTranslations"))
        assertTrue(html.contains("__candyRestoreOriginal"))
        assertTrue(html.contains("user-content-hello"))
    }

    @Test
    fun `hides dark-mode-only images in light theme`() {
        val html = ReadmeHtmlBuilder.wrap("<p>Hi</p>", sampleTheme(isDark = false))
        assertTrue(html.contains("""<meta name="color-scheme" content="light">"""))
        assertTrue(html.contains("#gh-dark-mode-only"))
    }
}
