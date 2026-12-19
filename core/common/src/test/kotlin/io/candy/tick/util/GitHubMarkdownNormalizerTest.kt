package io.candy.tick.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubMarkdownNormalizerTest {

    @Test
    fun `strips cross-block center div wrappers and dedents inner HTML without leaking tags`() {
        val raw = """
            <div align="center">
                <img src="https://example.com/logo.png" alt="Logo" width="120" />
                <h1>CandyTick</h1>
                <p>Track GitHub releases on Android</p>
                <a href="https://github.com/JeffioZ/CandyTick/releases">
                    <img src="https://img.shields.io/github/v/release/JeffioZ/CandyTick" alt="Release" />
                </a>
                <p>
                    <a href="./README.md"><b>English</b></a> | <a href="./README_zh.md">中文</a>
                </p>
            </div>
        """.trimIndent()

        val out = GitHubMarkdownNormalizer.normalize(raw, isDark = false)
        assertFalse(out, out.contains("<div", ignoreCase = true))
        assertFalse(out, out.contains("</div>", ignoreCase = true))
        assertFalse(out, out.contains("<p", ignoreCase = true))
        assertFalse(out, out.contains("<img", ignoreCase = true))
        assertTrue(out, out.contains("![Logo](https://example.com/logo.png#ct-w=120)"))
        assertTrue(out, out.contains("# CandyTick"))
        assertTrue(out, out.contains("Track GitHub releases on Android"))
        assertTrue(out, out.contains("[![Release](https://img.shields.io/github/v/release/JeffioZ/CandyTick)](https://github.com/JeffioZ/CandyTick/releases)"))
        assertTrue(out, out.contains("[**English**](./README.md) | [中文](./README_zh.md)"))
        // Ensure no 4-space indented lines remain that would be parsed as code blocks
        assertTrue(out, out.lines().none { it.startsWith("    ") })
    }

    @Test
    fun `resolves picture element according to light and dark theme`() {
        val raw = """
            <picture>
              <source media="(prefers-color-scheme: dark)" srcset="https://example.com/banner-dark.png">
              <source media="(prefers-color-scheme: light)" srcset="https://example.com/banner-light.png">
              <img alt="Banner" src="https://example.com/banner-fallback.png">
            </picture>
        """.trimIndent()

        assertEquals(
            "![Banner](https://example.com/banner-dark.png)",
            GitHubMarkdownNormalizer.normalize(raw, isDark = true),
        )
        assertEquals(
            "![Banner](https://example.com/banner-light.png)",
            GitHubMarkdownNormalizer.normalize(raw, isDark = false),
        )
    }

    @Test
    fun `filters gh-dark-mode-only and gh-light-mode-only images`() {
        val raw = """
            ![Dark](https://example.com/dark.png#gh-dark-mode-only)
            ![Light](https://example.com/light.png#gh-light-mode-only)
        """.trimIndent()

        val dark = GitHubMarkdownNormalizer.normalize(raw, isDark = true)
        assertTrue(dark.contains("dark.png#gh-dark-mode-only"))
        assertFalse(dark.contains("light.png"))

        val light = GitHubMarkdownNormalizer.normalize(raw, isDark = false)
        assertTrue(light.contains("light.png#gh-light-mode-only"))
        assertFalse(light.contains("dark.png"))
    }

    @Test
    fun `converts HTML tables with and without thead to GFM pipe tables`() {
        val withHeader = """
            <table>
              <thead>
                <tr><th>Platform</th><th>Status</th></tr>
              </thead>
              <tbody>
                <tr><td><b>Android</b></td><td><code>Ready</code></td></tr>
              </tbody>
            </table>
        """.trimIndent()

        val out1 = GitHubMarkdownNormalizer.normalize(withHeader, isDark = false)
        assertTrue(out1, out1.contains("| Platform | Status |"))
        assertTrue(out1, out1.contains("| --- | --- |"))
        assertTrue(out1, out1.contains("| **Android** | `Ready` |"))
        assertFalse(out1, out1.contains("<table", ignoreCase = true))

        val screenshotGrid = """
            <table>
              <tr>
                <th>Home Screen</th>
                <th>Detail Screen</th>
              </tr>
              <tr>
                <td align="center"><img src="https://example.com/1.png" alt="Home"><p>Home caption</p></td>
                <td align="center"><img src="https://example.com/2.png" alt="Detail"><p>Detail caption</p></td>
              </tr>
            </table>
        """.trimIndent()

        val out2 = GitHubMarkdownNormalizer.normalize(screenshotGrid, isDark = false)
        assertFalse(out2, out2.contains("| --- |"))
        assertTrue(out2, out2.contains("**Home Screen**"))
        assertTrue(out2, out2.contains("![Home](https://example.com/1.png)"))
        assertTrue(out2, out2.contains("Home caption"))
        assertTrue(out2, out2.contains("**Detail Screen**"))
        assertTrue(out2, out2.contains("![Detail](https://example.com/2.png)"))
        assertTrue(out2, out2.contains("Detail caption"))
    }

    @Test
    fun `preserves fenced code blocks, inline code spans, and native details blocks`() {
        val raw = """
            <!-- comment to remove -->
            Use `<div align="center">` to center text.

            ```html
            <div align="center">
              <img src="keep-raw.png" />
            </div>
            ```

            <details>
            <summary><b>More info</b></summary>

            - Item 1

            </details>
        """.trimIndent()

        val out = GitHubMarkdownNormalizer.normalize(raw, isDark = false)
        assertFalse(out, out.contains("comment to remove"))
        assertTrue(out, out.contains("Use `<div align=\"center\">` to center text."))
        assertTrue(out, out.contains("<div align=\"center\">\n  <img src=\"keep-raw.png\" />\n</div>"))
        assertFalse(out, out.contains("<details", ignoreCase = true))
        assertFalse(out, out.contains("<summary", ignoreCase = true))
        assertTrue(out, out.contains("**More info**"))
        assertTrue(out, out.contains("- Item 1"))
    }

    @Test
    fun `handles greater-than signs and HTML entities inside quoted attributes`() {
        val raw = """<img src="https://img.shields.io/badge/Node.js-%3E%3D22.13-339933" height="20" alt="Node.js >= 22.13" />"""
        val out = GitHubMarkdownNormalizer.normalize(raw, isDark = false)
        assertEquals("![Node.js >= 22.13](https://img.shields.io/badge/Node.js-%3E%3D22.13-339933)", out)

        val amp = """<a href="https://example.com/a?x=1&amp;y=2"><img alt="Badge" src="https://img.shields.io/github/v/release/JeffioZ/IdleTrigger?display_name=tag&amp;color=37BFF3"></a>&ensp;ok"""
        val outAmp = GitHubMarkdownNormalizer.normalize(amp, isDark = false)
        assertEquals(
            "[![Badge](https://img.shields.io/github/v/release/JeffioZ/IdleTrigger?display_name=tag&color=37BFF3)](https://example.com/a?x=1&y=2) ok",
            outAmp,
        )
    }

    @Test
    fun `converts kbd tags to inline code and splits long markdown into safe chunks`() {
        val kbd = "Press <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Esc</kbd>"
        assertEquals("Press `Ctrl`+`Shift`+`Esc`", GitHubMarkdownNormalizer.normalize(kbd, isDark = false))

        val fence = "```kotlin\nfun a() {\n\n  println(1)\n}\n```"
        val longDoc = buildString {
            append("# Title\n\n")
            append("Intro ".repeat(40)).append("\n\n")
            append("## Section 1\n\n")
            append(fence).append("\n\n")
            append("## Section 2\n\n")
            append("See [docs][d].\n\n")
            append("[d]: https://example.com")
        }
        val chunks = GitHubMarkdownNormalizer.splitIntoRenderChunks(longDoc, maxChars = 180)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.any { it.contains(fence) })
        val refChunk = chunks.first { it.contains("[docs][d]") }
        assertTrue(refChunk.contains("[d]: https://example.com"))
    }

    @Test
    fun `unrolls GFM pipe image gallery tables while keeping text data tables intact`() {
        val md = """
            | English dark | Simplified Chinese light |
            | --- | --- |
            | ![Dark](https://example.com/dark.png) | ![Light](https://example.com/light.png) |

            | Key | Value |
            | --- | --- |
            | Mode | Fast |
        """.trimIndent()
        val out = GitHubMarkdownNormalizer.normalize(md, isDark = false)
        assertTrue(out, out.contains("**English dark**"))
        assertTrue(out, out.contains("![Dark](https://example.com/dark.png)"))
        assertTrue(out, out.contains("**Simplified Chinese light**"))
        assertTrue(out, out.contains("![Light](https://example.com/light.png)"))
        // Pure text table remains a GFM pipe table
        assertTrue(out, out.contains("| Key | Value |"))
        assertTrue(out, out.contains("| Mode | Fast |"))
    }

    @Test
    fun `preserves img width hint, multiline inline code angle brackets, and center alignment chunks`() {
        val raw = """
            <p align="center"><img src="https://example.com/arke.svg" width="96" alt="Arke logo"></p>
            <h1 align="center">Arke</h1>

            Run `gh attestation verify arke-<version>.exe -R
            Koimsurai/Arke` to verify.
        """.trimIndent()
        val withMarkers = GitHubMarkdownNormalizer.normalizeForChunking(raw, isDark = false)
        val chunks = GitHubMarkdownNormalizer.splitIntoStyledChunks(withMarkers)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks[0].centered)
        assertTrue(chunks[0].markdown, chunks[0].markdown.contains("https://example.com/arke.svg#ct-w=96"))
        assertTrue(chunks[0].markdown, chunks[0].markdown.contains("# Arke"))
        val bodyChunk = chunks.last()
        assertFalse(bodyChunk.centered)
        assertTrue(bodyChunk.markdown, bodyChunk.markdown.contains("arke-<version>.exe"))
    }

    @Test
    fun `preserves collapsible details chunks, height hints, and percentage width hints`() {
        val raw = """
            <p align="center">
              <img src="https://example.com/logo.png" width="40%" alt="Logo" />
              <img src="https://example.com/lang.svg" height="32" alt="ZH" />
            </p>

            <details>
            <summary><b>More info</b></summary>

            Hidden body text.

            </details>
        """.trimIndent()
        val withMarkers = GitHubMarkdownNormalizer.normalizeForChunking(raw, isDark = false)
        val chunks = GitHubMarkdownNormalizer.splitIntoStyledChunks(withMarkers)
        assertTrue(chunks[0].centered)
        assertTrue(chunks[0].markdown, chunks[0].markdown.contains("#ct-wp=40"))
        assertTrue(chunks[0].markdown, chunks[0].markdown.contains("#ct-h=32"))
        val detailsChunk = chunks.firstOrNull { it.summaryTitle != null }
        assertEquals("More info", detailsChunk?.summaryTitle)
        assertTrue(detailsChunk?.markdown.orEmpty().contains("Hidden body text."))
    }
}
