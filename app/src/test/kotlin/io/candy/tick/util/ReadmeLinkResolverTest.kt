package io.candy.tick.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadmeLinkResolverTest {

    private val owner = "JeffioZ"
    private val repo = "CandyTick"
    private val branch = "main"

    @Test
    fun `baseUrlFor handles root and subdirectory paths`() {
        assertEquals(
            "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/",
            ReadmeLinkResolver.baseUrlFor(owner, repo, branch, "README.md"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/docs/",
            ReadmeLinkResolver.baseUrlFor(owner, repo, branch, "docs/README_zh.md"),
        )
    }

    @Test
    fun `resolves raw and baseUrl-expanded anchors`() {
        assertEquals(
            ReadmeLinkAction.Anchor("installation"),
            ReadmeLinkResolver.resolve("#installation", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.Anchor("常见问题"),
            ReadmeLinkResolver.resolve(
                "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/#%E5%B8%B8%E8%A7%81%E9%97%AE%E9%A2%98",
                owner, repo, branch, "README.md",
            ),
        )
    }

    @Test
    fun `resolves relative and GitHub blob multi-language markdown links`() {
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "README_zh.md", ref = null, anchor = null),
            ReadmeLinkResolver.resolve("./README_zh.md", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "README.md", ref = null, anchor = "usage"),
            ReadmeLinkResolver.resolve("../README.md#usage", owner, repo, branch, "docs/README_zh.md"),
        )
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "docs/README_CN.md", ref = "dev", anchor = null),
            ReadmeLinkResolver.resolve(
                "https://github.com/jeffioz/candytick/blob/dev/docs/README_CN.md",
                owner, repo, branch, "README.md",
            ),
        )
    }

    @Test
    fun `resolves releases, tags, commits, and APK download links`() {
        assertEquals(
            ReadmeLinkAction.InRepoReleases(tag = null),
            ReadmeLinkResolver.resolve("https://github.com/JeffioZ/CandyTick/releases/latest", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.InRepoReleases(tag = "v0.9.0"),
            ReadmeLinkResolver.resolve("https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.InRepoCommits,
            ReadmeLinkResolver.resolve("https://github.com/JeffioZ/CandyTick/commits/main", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.DirectPackageDownload(
                url = "https://github.com/JeffioZ/CandyTick/releases/download/v0.9.0/CandyTick-arm64.apk",
                fileName = "CandyTick-arm64.apk",
                tag = "v0.9.0",
            ),
            ReadmeLinkResolver.resolve(
                "https://github.com/JeffioZ/CandyTick/releases/download/v0.9.0/CandyTick-arm64.apk",
                owner, repo, branch, "README.md",
            ),
        )
    }

    @Test
    fun `rewrites relative non-markdown files to GitHub blob URL and keeps external URLs`() {
        assertEquals(
            ReadmeLinkAction.ExternalUrl("https://github.com/JeffioZ/CandyTick/blob/main/LICENSE"),
            ReadmeLinkResolver.resolve("./LICENSE", owner, repo, branch, "README.md"),
        )
        val ext = ReadmeLinkResolver.resolve("https://f-droid.org/packages/io.candy.tick/", owner, repo, branch, "README.md")
        assertTrue(ext is ReadmeLinkAction.ExternalUrl)
        assertEquals("https://f-droid.org/packages/io.candy.tick/", (ext as ReadmeLinkAction.ExternalUrl).url)
    }

    @Test
    fun `handles branch names containing slashes`() {
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "docs/guide.md", ref = null, anchor = null),
            ReadmeLinkResolver.resolve(
                "https://raw.githubusercontent.com/JeffioZ/CandyTick/feature/v2/docs/guide.md",
                owner, repo, "feature/v2", "README.md",
            ),
        )
    }

    @Test
    fun `handles root-relative paths, plus in anchor, cross-branch raw anchor, and latest download`() {
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "docs/README_zh.md", ref = null, anchor = null),
            ReadmeLinkResolver.resolve("/docs/README_zh.md", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "guide.md", ref = null, anchor = null),
            ReadmeLinkResolver.resolve("/JeffioZ/CandyTick/blob/main/guide.md", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.Anchor("c++"),
            ReadmeLinkResolver.resolve("#c++", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "README.md", ref = "dev", anchor = "intro"),
            ReadmeLinkResolver.resolve(
                "https://raw.githubusercontent.com/JeffioZ/CandyTick/dev/README.md#intro",
                owner, repo, branch, "README.md",
            ),
        )
        assertEquals(
            ReadmeLinkAction.DirectPackageDownload(
                url = "https://github.com/JeffioZ/CandyTick/releases/latest/download/CandyTick.apk",
                fileName = "CandyTick.apk",
                tag = null,
            ),
            ReadmeLinkResolver.resolve(
                "https://github.com/JeffioZ/CandyTick/releases/latest/download/CandyTick.apk",
                owner, repo, branch, "README.md",
            ),
        )
    }

    @Test
    fun `handles bare relative markdown, file, and directory links`() {
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "port/ledger.md", ref = null, anchor = null),
            ReadmeLinkResolver.resolve("port/ledger.md", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.InRepoMarkdown(path = "CONTRIBUTING.md", ref = null, anchor = null),
            ReadmeLinkResolver.resolve("CONTRIBUTING.md", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.ExternalUrl("https://github.com/JeffioZ/CandyTick/blob/main/LICENSE.txt"),
            ReadmeLinkResolver.resolve("LICENSE.txt", owner, repo, branch, "README.md"),
        )
        assertEquals(
            ReadmeLinkAction.ExternalUrl("https://github.com/JeffioZ/CandyTick/tree/main/port/ledger"),
            ReadmeLinkResolver.resolve("port/ledger/", owner, repo, branch, "README.md"),
        )
    }

    @Test
    fun `resolveImageUrl handles relative, root-relative, GitHub blob, and external image URLs`() {
        assertEquals(
            "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/assets/logo.png",
            ReadmeLinkResolver.resolveImageUrl("./assets/logo.png", owner, repo, branch, "README.md"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/images/demo.png",
            ReadmeLinkResolver.resolveImageUrl("../images/demo.png", owner, repo, branch, "docs/README_zh.md"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/docs/banner.png",
            ReadmeLinkResolver.resolveImageUrl("/docs/banner.png", owner, repo, branch, "sub/README.md"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/art/shot.png",
            ReadmeLinkResolver.resolveImageUrl(
                "https://github.com/JeffioZ/CandyTick/blob/main/art/shot.png?raw=true",
                owner, repo, branch, "README.md",
            ),
        )
        assertEquals(
            "https://img.shields.io/github/v/release/JeffioZ/CandyTick",
            ReadmeLinkResolver.resolveImageUrl(
                "https://img.shields.io/github/v/release/JeffioZ/CandyTick",
                owner, repo, branch, "README.md",
            ),
        )
    }

    @Test
    fun `rewriteRelativeImageUrls rewrites markdown, img, and picture source srcset while skipping fences`() {
        val md = """
            <picture>
              <source media="(prefers-color-scheme: dark)" srcset="./assets/dark.png">
              <img src="assets/light.png" alt="Logo">
            </picture>
            ![Demo](../art/demo.png)
            ```html
            <img src="./keep-me.png">
            ```
        """.trimIndent()
        val rewritten = ReadmeLinkResolver.rewriteRelativeImageUrls(md, owner, repo, branch, "docs/README.md")
        assertTrue(rewritten.contains("""srcset="https://raw.githubusercontent.com/JeffioZ/CandyTick/main/docs/assets/dark.png""""))
        assertTrue(rewritten.contains("""src="https://raw.githubusercontent.com/JeffioZ/CandyTick/main/docs/assets/light.png""""))
        assertTrue(rewritten.contains("![Demo](https://raw.githubusercontent.com/JeffioZ/CandyTick/main/art/demo.png)"))
        assertTrue(rewritten.contains("""<img src="./keep-me.png">"""))
    }
}
