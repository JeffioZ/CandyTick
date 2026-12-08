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
        val cspNonce = Regex("script-src 'nonce-([a-f0-9]+)'").find(html)?.groupValues?.get(1)
        val scriptNonce = Regex("""<script nonce="([a-f0-9]+)">""").find(html)?.groupValues?.get(1)
        assertTrue(!cspNonce.isNullOrEmpty() && cspNonce == scriptNonce)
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

    @Test
    fun `includes enrichment loader hiding, pie renderer, and safe relative href handling`() {
        val html = ReadmeHtmlBuilder.wrap(
            bodyHtml = "<p><a href=\"port/ledger.md\">ledger</a></p>",
            theme = sampleTheme(isDark = false),
            labels = ReadmeUiLabels(
                viewOnGitHub = "在 GitHub 查看",
                viewSource = "查看源码",
                diagramHint = "交互图表暂不支持页内渲染",
            ),
            docUrl = "https://github.com/rokartur/vsrustium/blob/main/README.md",
        )
        assertTrue(html.contains(".js-render-enrichment-loader"))
        assertTrue(html.contains("parseMermaidPie"))
        assertTrue(html.contains("onOpenExternal"))
        assertTrue(html.contains("onLinkClick"))
        assertTrue(html.contains("在 GitHub 查看"))
        assertTrue(html.contains("https://github.com/rokartur/vsrustium/blob/main/README.md"))
        assertTrue(html.contains("a[href]"))
    }

    @Test
    fun `emits sanitized docLang, dark-mode optical rules, and lang update JS`() {
        val html = ReadmeHtmlBuilder.wrap(
            bodyHtml = "<p>测试</p>",
            theme = sampleTheme(isDark = true),
            docLang = "zh-Hans\" onclick=\"x",
        )
        assertTrue(html.contains("""<html lang="zh-Hansonclickx" data-theme="dark">"""))
        assertTrue(html.contains("""html[data-theme="dark"] body"""))
        assertTrue(html.contains("text-underline-offset: 2.5px"))
        val js = ReadmeHtmlBuilder.buildLangUpdateJs("zh-Hans")
        assertTrue(js.contains("""document.documentElement.lang="zh-Hans""""))
        assertTrue(js.contains("__candyReportHeight"))
        assertTrue(ReadmeHtmlBuilder.buildThemeUpdateJs(sampleTheme(isDark = true)).contains("__candyReportHeight"))
    }
}
