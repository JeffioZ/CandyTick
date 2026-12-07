package io.candy.tick.data

import io.candy.tick.data.model.ReleaseRecord
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfUpdateReleasePickTest {

    @Test
    fun pickLatestReleasePrefersHighestVersionAcrossPrereleaseAndStable() {
        val rBeta3 = ReleaseRecord(tagName = "v0.9.0-beta.3", name = null, publishedAt = null, prerelease = true)
        val rStablePatch = ReleaseRecord(tagName = "v0.8.1", name = null, publishedAt = null, prerelease = false)
        val rStable090 = ReleaseRecord(tagName = "v0.9.0", name = null, publishedAt = null, prerelease = false)

        // 旧分支补丁晚于新测试版发布时，仍应选出版本号更高的测试版
        val pickedBeta = GitHubApi.pickLatestRelease(listOf(rStablePatch, rBeta3))
        assertNotNull(pickedBeta)
        assertEquals("v0.9.0-beta.3", pickedBeta?.tagName)
        assertTrue(pickedBeta?.prerelease == true)

        // 同主版本正式版高于测试版
        val pickedStable = GitHubApi.pickLatestRelease(listOf(rBeta3, rStable090))
        assertEquals("v0.9.0", pickedStable?.tagName)
        assertFalse(pickedStable?.prerelease == true)

        assertNull(GitHubApi.pickLatestRelease(emptyList()))
    }

    @Test
    fun parseSelfReleasesAtomExtractsTagsPrereleaseAssetsAndMarkdown() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/1/v0.9.0-beta.10</id>
                <updated>2026-12-07T11:18:13Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/JeffioZ/candytick/releases/tag/v0.9.0-beta.10"/>
                <title>自定义标题不影响 Tag</title>
                <content type="html">&lt;h3&gt;新增&lt;/h3&gt;
                &lt;ul&gt;
                &lt;li&gt;修复 &lt;code&gt;oaId&lt;/code&gt; 参数与 &lt;strong&gt;缓存&lt;/strong&gt;。&lt;/li&gt;
                &lt;/ul&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/1/v0.8.5</id>
                <updated>2026-11-20T08:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/JeffioZ/candytick/releases/tag/v0.8.5"/>
                <title>v0.8.5</title>
                <content type="html">&lt;p&gt;稳定版发布&lt;/p&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val releases = GitHubApi.parseSelfReleasesAtom(xml, "JeffioZ", "candytick")
        assertEquals(2, releases.size)

        val beta = releases[0]
        assertEquals("v0.9.0-beta.10", beta.tagName)
        assertTrue(beta.prerelease)
        assertNotNull(beta.publishedAt)
        assertEquals(1, beta.apkAssets.size)
        assertEquals("candytick-v0.9.0-beta.10.apk", beta.apkAssets[0].name)
        assertEquals(
            "https://github.com/JeffioZ/candytick/releases/download/v0.9.0-beta.10/candytick-v0.9.0-beta.10.apk",
            beta.apkAssets[0].url,
        )
        assertEquals(0L, beta.apkAssets[0].size)
        assertTrue(beta.body.contains("### 新增"))
        assertTrue(beta.body.contains("- 修复 `oaId` 参数与 **缓存**。"))

        val stable = releases[1]
        assertEquals("v0.8.5", stable.tagName)
        assertFalse(stable.prerelease)
        assertEquals("稳定版发布", stable.body)
    }

    @Test
    fun extractTagFromReleaseLocationHandlesValidAndNonTagRedirects() {
        assertEquals(
            "v0.9.0",
            GitHubApi.extractTagFromReleaseLocation("https://github.com/JeffioZ/candytick/releases/tag/v0.9.0"),
        )
        assertEquals(
            "v0.9.0+1",
            GitHubApi.extractTagFromReleaseLocation("/JeffioZ/candytick/releases/tag/v0.9.0%2B1?foo=1#top"),
        )
        assertEquals(
            "v0.9.0+1",
            GitHubApi.extractTagFromReleaseLocation("https://github.com/JeffioZ/candytick/releases/tag/v0.9.0+1"),
        )
        // 无正式版时 /releases/latest 会跳转到 /releases，绝不能误判为 tag
        assertNull(GitHubApi.extractTagFromReleaseLocation("https://github.com/JeffioZ/candytick/releases"))
        assertNull(GitHubApi.extractTagFromReleaseLocation("https://github.com/JeffioZ/candytick/releases/tag/"))
        assertNull(GitHubApi.extractTagFromReleaseLocation(null))
    }

    @Test
    fun atomHtmlToMarkdownConvertsLinksAndPreservesEscapedEntities() {
        val html = """<p>查看 <a href="https://example.com">文档</a>，示例：<code>&amp;lt;tag&amp;gt;</code>&#x27;s</p>"""
        val md = GitHubApi.atomHtmlToMarkdown(html)
        assertEquals("查看 [文档](https://example.com)，示例：`&lt;tag&gt;`'s", md)
    }

    @Test
    fun selfReleasesFromAtomFallsBackToLatestStableHeadWhenAtomHasOnlyPrereleases() = runBlocking {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/1/v0.9.0-beta.10</id>
                <updated>2026-12-07T11:18:13Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/JeffioZ/candytick/releases/tag/v0.9.0-beta.10"/>
                <title>v0.9.0-beta.10</title>
                <content type="html">&lt;p&gt;Beta&lt;/p&gt;</content>
              </entry>
            </feed>
        """.trimIndent()
        val seenRequests = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                assertNull("Fallback must stay anonymous", req.header("Authorization"))
                seenRequests += "${req.method} ${req.url.encodedPath}"
                when {
                    req.url.encodedPath.endsWith("/releases.atom") -> Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(atomXml.toResponseBody("application/atom+xml".toMediaType()))
                        .build()
                    req.url.encodedPath.endsWith("/releases/latest") -> Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(302)
                        .message("Found")
                        .header("Location", "https://github.com/JeffioZ/candytick/releases/tag/v0.8.0")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                    else -> error("Unexpected request: ${req.url}")
                }
            }
            .build()

        val api = GitHubApi(tokenProvider = { "ghp_secret_should_not_be_sent" }, baseClient = client)

        // includePrerelease = true: only fetches releases.atom
        val betaList = api.selfReleasesFromAtom("JeffioZ", "candytick", includePrerelease = true)
        assertEquals(listOf("v0.9.0-beta.10"), betaList.map { it.tagName })
        assertEquals(listOf("GET /JeffioZ/candytick/releases.atom"), seenRequests)

        // includePrerelease = false: supplements with HEAD /releases/latest for stable tag
        seenRequests.clear()
        val stableList = api.selfReleasesFromAtom("JeffioZ", "candytick", includePrerelease = false)
        assertEquals(listOf("v0.9.0-beta.10", "v0.8.0"), stableList.map { it.tagName })
        assertFalse(stableList.last().prerelease)
        assertEquals(
            listOf("GET /JeffioZ/candytick/releases.atom", "HEAD /JeffioZ/candytick/releases/latest"),
            seenRequests,
        )
    }
}
