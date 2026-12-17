package io.candy.tick.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownImageViewerTest {

    @Test
    fun stripCandyImageHints_removesInternalSizeFragments() {
        assertEquals(
            "https://example.com/a.png",
            stripCandyImageHints("https://example.com/a.png#ct-w=320"),
        )
        assertEquals(
            "https://example.com/a.png#section",
            stripCandyImageHints("https://example.com/a.png#section&ct-wp=45"),
        )
        assertEquals(
            "https://example.com/b.webp",
            stripCandyImageHints("https://example.com/b.webp#ct-h=24"),
        )
    }

    @Test
    fun isPreviewableMarkdownImage_filtersBadgesSmallIconsAndWebButtons() {
        assertFalse(isPreviewableMarkdownImage("https://img.shields.io/github/v/release/a/b"))
        assertFalse(isPreviewableMarkdownImage("https://github.com/a/b/actions/workflows/ci.yml/badge.svg"))
        assertFalse(isPreviewableMarkdownImage("https://example.com/emoji.png#ct-h=20"))
        assertFalse(isPreviewableMarkdownImage("https://example.com/icon.png#ct-w=36"))
        assertFalse(
            isPreviewableMarkdownImage(
                url = "https://example.com/get-it-on.png",
                linkTarget = "https://play.google.com/store/apps/details?id=foo",
            ),
        )

        assertTrue(isPreviewableMarkdownImage("https://example.com/screenshot.png#ct-wp=48"))
        assertTrue(isPreviewableMarkdownImage("https://api.star-history.com/svg?repos=a/b"))
        assertTrue(
            isPreviewableMarkdownImage(
                url = "https://example.com/thumb.png",
                linkTarget = "https://example.com/full.png",
            ),
        )
    }

    @Test
    fun extractMarkdownGalleryImages_collectsInOrderAndDeduplicates() {
        val md = """
            [![Release](https://img.shields.io/github/v/release/a/b)](https://github.com/a/b/releases)
            [![Website](https://example.com/btn.png)](https://example.com)
            ![Home Screen](https://example.com/screen1.png#ct-wp=48)
            | ![Dark Mode](https://example.com/screen2.webp) | [![Zoom](https://example.com/thumb3.jpg)](https://example.com/full3.jpg) |
            ![Duplicate](https://example.com/screen1.png)
            ![Icon](https://example.com/small.png#ct-h=18)
        """.trimIndent()

        val images = extractMarkdownGalleryImages(md)
        assertEquals(
            listOf(
                MarkdownGalleryImage(url = "https://example.com/screen1.png", alt = "Home Screen"),
                MarkdownGalleryImage(url = "https://example.com/screen2.webp", alt = "Dark Mode"),
                MarkdownGalleryImage(url = "https://example.com/full3.jpg", alt = "Zoom"),
            ),
            images,
        )
    }
}
