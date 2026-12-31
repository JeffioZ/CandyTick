package io.candy.tick.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommonRegressionTest {

    @Test
    fun `GitHubMarkdownNormalizer preserves double-backtick inline code with embedded backtick`() {
        val input = "Use ``a ` <b> b`` inside prose."
        val out = GitHubMarkdownNormalizer.normalize(input, isDark = false)
        assertTrue("Expected double-backtick inline code preserved, got: $out", out.contains("``a ` <b> b``"))
    }

    @Test
    fun `GitHubMarkdownNormalizer preserves content of unclosed details and strips unclosed center div`() {
        val details = "<details><summary>Notes</summary>\nImportant changelog item\n"
        val outDetails = GitHubMarkdownNormalizer.normalize(details, isDark = false)
        assertTrue("Unclosed <details> must not drop body: $outDetails", outDetails.contains("Important changelog item"))

        val div = "<div align=\"center\">\nHello World\n"
        val outDiv = GitHubMarkdownNormalizer.normalize(div, isDark = false)
        assertFalse("Unclosed <div align=\"center\"> tag should not leak: $outDiv", outDiv.contains("<div"))
        assertTrue("Unclosed <div> body must remain: $outDiv", outDiv.contains("Hello World"))
    }

    @Test
    fun `MarkdownFences handles nested 4-backtick fences and rejects 4-space indented fences`() {
        val tracker = MarkdownFences.Tracker()
        assertTrue(tracker.consumeLine("````markdown"))
        assertTrue(tracker.inFence)
        // Inner 3-backtick fence must NOT close a 4-backtick fence
        assertTrue(tracker.consumeLine("```"))
        assertTrue(tracker.inFence)
        // Closing 4-backtick fence closes it (while itself belonging to the fence)
        assertTrue(tracker.consumeLine("````"))
        assertFalse(tracker.inFence)

        // 4-space indented fence is an indented code block, not a fenced block
        assertFalse(tracker.consumeLine("    ```kotlin"))
        assertFalse(tracker.inFence)
    }

    @Test
    fun `HexEncoding encodes lower, upper, colon-separated, and sha256Hex accurately`() {
        val bytes = byteArrayOf(0x00, 0x0A, 0x7F, 0x80.toByte(), 0xFF.toByte())
        assertEquals("000a7f80ff", HexEncoding.encodeLower(bytes))
        assertEquals("000A7F80FF", HexEncoding.encodeUpper(bytes))
        assertEquals("00:0A:7F:80:FF", HexEncoding.encodeColonUpper(bytes))
        assertEquals(32, HexEncoding.sha256Hex("candytick", maxBytes = 16).length)
    }

    @Test
    fun `GitHubMarkdownNormalizer strips closing details tag after fenced code block`() {
        val md = "<details><summary>Logs</summary>\n\n```kotlin\nval x = 1\n```\n\n</details>"
        val out = GitHubMarkdownNormalizer.normalize(md, isDark = false)
        assertFalse("Raw </details> must not leak after fenced code block: $out", out.contains("</details>", ignoreCase = true))
        assertTrue("Fenced code body must remain: $out", out.contains("val x = 1"))
    }

    @Test
    fun `SafeFilename rejects path traversal and control characters while allowing benign double dots`() {
        assertTrue(SafeFilename.isValid("app-release-v1.2.apk"))
        assertTrue(SafeFilename.isValid("app..v2.apk"))
        assertFalse(SafeFilename.isValid(""))
        assertFalse(SafeFilename.isValid("."))
        assertFalse(SafeFilename.isValid(".."))
        assertFalse(SafeFilename.isValid("../evil.apk"))
        assertFalse(SafeFilename.isValid("dir/app.apk"))
        assertFalse(SafeFilename.isValid("dir\\app.apk"))
        assertFalse(SafeFilename.isValid("bad\u0000name.apk"))
    }
}
