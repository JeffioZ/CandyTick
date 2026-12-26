package io.candy.tick.data.accel

import io.candy.tick.data.model.AccelNode
import io.candy.tick.data.model.AccelNodeSource
import io.candy.tick.data.model.AccelRoutingMode
import io.candy.tick.data.model.AccelScope
import io.candy.tick.data.model.GitHubAccelerationPreferences
import io.candy.tick.data.model.defaultBuiltInAccelNodes
import io.candy.tick.data.model.normalizeAccelNodeUrl
import io.candy.tick.data.model.parseAccelNodeInputs
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubAccelerationTest {

    @Test
    fun defaultsDisabledWithCuratedBuiltInNodesEnabled() {
        val prefs = GitHubAccelerationPreferences()
        assertFalse(prefs.enabled)
        assertEquals(AccelScope.ALL, prefs.scope)
        assertTrue(prefs.fallbackToDirect)
        assertEquals(9, prefs.nodes.size)
        assertTrue(prefs.nodes.all { it.enabled && it.source == AccelNodeSource.BUILT_IN })
        assertTrue(prefs.isBuiltInAtDefault())
    }

    @Test
    fun normalizeAccelNodeUrlEnforcesHttpsAndCleanPath() {
        assertEquals("https://gh.zwy.one/", normalizeAccelNodeUrl("https://gh.zwy.one"))
        assertEquals("https://gh.zwy.one/", normalizeAccelNodeUrl("  HTTPS://GH.ZWY.ONE/ "))
        assertEquals("https://example.com/proxy/", normalizeAccelNodeUrl("https://example.com/proxy"))
        assertNull(normalizeAccelNodeUrl("http://gh.zwy.one/"))
        assertNull(normalizeAccelNodeUrl("https://localhost/"))
        assertNull(normalizeAccelNodeUrl("https://127.0.0.1/"))
        assertNull(normalizeAccelNodeUrl("https://gh.zwy.one/?q=1"))
        assertNull(normalizeAccelNodeUrl("not-a-url"))
    }

    @Test
    fun parseAccelNodeInputsSupportsPlainTextAndJson() {
        val (plain, plainSkipped) = parseAccelNodeInputs(
            """
            # comment
            https://ghfast.top
            https://gh-proxy.com/, http://insecure.example
            https://ghfast.top/
            """.trimIndent(),
        )
        assertEquals(listOf("https://ghfast.top/", "https://gh-proxy.com/"), plain)
        assertEquals(2, plainSkipped)

        val (jsonUrls, jsonSkipped) = parseAccelNodeInputs(
            """{"nodes":["https://ghfast.top",{"url":"https://gh-proxy.com/"},"http://bad.test"]}""",
        )
        assertEquals(listOf("https://ghfast.top/", "https://gh-proxy.com/"), jsonUrls)
        assertEquals(1, jsonSkipped)
    }

    @Test
    fun whitelistAllowsOnlyPublicGitHubStaticAndReleaseEntrypoints() {
        assertTrue(
            GitHubAccelerationEngine.isAcceleratableUrl(
                "https://github.com/JeffioZ/CandyTick/releases/download/v1.1.0/app.apk".toHttpUrl(),
                hasAuthHeader = false,
            ),
        )
        assertTrue(
            GitHubAccelerationEngine.isAcceleratableUrl(
                "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/LICENSE".toHttpUrl(),
                hasAuthHeader = false,
            ),
        )
        assertFalse(
            GitHubAccelerationEngine.isAcceleratableUrl(
                "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/LICENSE".toHttpUrl(),
                hasAuthHeader = true,
            ),
        )
        assertFalse(
            GitHubAccelerationEngine.isAcceleratableUrl(
                "https://api.github.com/repos/JeffioZ/CandyTick/releases".toHttpUrl(),
                hasAuthHeader = false,
            ),
        )
        assertFalse(
            GitHubAccelerationEngine.isAcceleratableUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/123?sig=abc".toHttpUrl(),
                hasAuthHeader = false,
            ),
        )
        assertFalse(
            GitHubAccelerationEngine.isAcceleratableUrl(
                "https://f-droid.org/repo/app.apk".toHttpUrl(),
                hasAuthHeader = false,
            ),
        )
    }

    @Test
    fun restoreBuiltInKeepsCustomNodes() {
        val custom = AccelNode("c1", "https://custom.example.com/", AccelNodeSource.CUSTOM, enabled = true)
        val mutated = GitHubAccelerationPreferences(
            nodes = listOf(custom) + defaultBuiltInAccelNodes().drop(2).map { it.copy(enabled = false) },
        )
        assertFalse(mutated.isBuiltInAtDefault())
        val restored = mutated.withRestoredBuiltInNodes()
        assertTrue(restored.isBuiltInAtDefault())
        assertTrue(restored.nodes.any { it.id == "c1" })
        assertEquals(10, restored.nodes.size)
    }

    @Test
    fun buildAcceleratedUrlAndHostExtraction() {
        assertEquals(
            "https://gh-proxy.com/https://github.com/a/b/releases/download/v1/app.apk",
            GitHubAccelerationEngine.buildAcceleratedUrl(
                "https://gh-proxy.com/",
                "https://github.com/a/b/releases/download/v1/app.apk",
            ),
        )
        val node = AccelNode("n1", "https://hk.gh-proxy.com/", AccelNodeSource.BUILT_IN)
        assertEquals("hk.gh-proxy.com", node.host)
    }

    @Test
    fun candidateNodesOrdersByLatencyThenUntestedAndFallsBackToCooling() {
        var now = 10_000L
        val n1 = AccelNode("n1", "https://n1.example.com/", AccelNodeSource.CUSTOM, enabled = true)
        val n2 = AccelNode("n2", "https://n2.example.com/", AccelNodeSource.CUSTOM, enabled = true)
        val n3 = AccelNode("n3", "https://n3.example.com/", AccelNodeSource.CUSTOM, enabled = true)
        val n4 = AccelNode("n4", "https://n4.example.com/", AccelNodeSource.CUSTOM, enabled = false)
        var prefs = GitHubAccelerationPreferences(
            enabled = true,
            routingMode = AccelRoutingMode.AUTO_FASTEST,
            nodes = listOf(n1, n2, n3, n4),
        )
        val engine = GitHubAccelerationEngine(
            prefsProvider = { prefs },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            baseClient = OkHttpClient(),
            clockMs = { now },
            autoProbeOnRequest = false,
        )

        engine.setProbeResultForTest("n1", AccelProbeResult(AccelProbeStatus.AVAILABLE, latencyMs = 320, testedAtMs = now))
        engine.setProbeResultForTest("n2", AccelProbeResult(AccelProbeStatus.AVAILABLE, latencyMs = 110, testedAtMs = now))
        // n3 untested, n4 disabled -> expected order: n2 (110ms), n1 (320ms), n3 (untested)
        assertEquals(listOf("n2", "n1", "n3"), engine.candidateNodesForRequest().map { it.id })

        // Putting all enabled nodes into cooldown still returns them as last-resort candidates
        engine.reportNodeFailure("n1")
        engine.reportNodeFailure("n2")
        engine.reportNodeFailure("n3")
        assertEquals(listOf("n1", "n2", "n3"), engine.candidateNodesForRequest().map { it.id })

        // Clearing runtime resets probe and cooldown state
        engine.clearNodeRuntime("n1")
        assertEquals(AccelProbeStatus.UNTESTED, engine.runtime.value.effectiveProbe("n1", now).status)

        // Fixed node mode selects explicit fixedNodeId, falling back if removed
        prefs = prefs.copy(routingMode = AccelRoutingMode.FIXED_NODE, fixedNodeId = "n4")
        assertEquals(listOf("n4"), engine.candidateNodesForRequest().map { it.id })
        prefs = prefs.copy(fixedNodeId = "missing")
        assertEquals(listOf("n1"), engine.candidateNodesForRequest().map { it.id })
    }

    @Test
    fun interceptorBlocksHtmlPasses304AvoidsCoolingOn404AndFallsBack() {
        val now = 20_000L
        val n1 = AccelNode("n1", "https://proxy1.example.com/", AccelNodeSource.CUSTOM, enabled = true)
        val n2 = AccelNode("n2", "https://proxy2.example.com/", AccelNodeSource.CUSTOM, enabled = true)
        var prefs = GitHubAccelerationPreferences(
            enabled = true,
            scope = AccelScope.ALL,
            routingMode = AccelRoutingMode.AUTO_FASTEST,
            fallbackToDirect = true,
            nodes = listOf(n1, n2),
        )
        val engine = GitHubAccelerationEngine(
            prefsProvider = { prefs },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            baseClient = OkHttpClient(),
            clockMs = { now },
            autoProbeOnRequest = false,
        )
        val requestedUrls = mutableListOf<String>()
        var responder: (Request) -> Response = { req -> mockResponse(req, 200, "ok", "text/plain") }
        val client = OkHttpClient.Builder()
            .addInterceptor(engine.interceptor())
            .addInterceptor { chain ->
                val req = chain.request()
                requestedUrls += req.url.toString()
                responder(req)
            }
            .build()

        val rawUrl = "https://raw.githubusercontent.com/JeffioZ/CandyTick/main/README.md"

        // 1. HTML hijack on proxy1 -> marked BLOCKED, seamlessly fails over to proxy2
        responder = { req ->
            if (req.url.host == "proxy1.example.com") {
                mockResponse(req, 200, "<html>blocked</html>", "text/html")
            } else {
                mockResponse(req, 200, "real-content", "text/plain")
            }
        }
        client.newCall(Request.Builder().url(rawUrl).build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals("real-content", resp.body.string())
        }
        assertEquals(AccelProbeStatus.BLOCKED, engine.runtime.value.effectiveProbe("n1", now).status)
        assertEquals(2, requestedUrls.size)

        // 2. 304 Not Modified passes through without cooling proxy2
        requestedUrls.clear()
        responder = { req -> mockResponse(req, 304, "", "text/plain") }
        client.newCall(Request.Builder().url(rawUrl).build()).execute().use { resp ->
            assertEquals(304, resp.code)
        }
        assertEquals(listOf("https://proxy2.example.com/$rawUrl"), requestedUrls)
        assertEquals(AccelProbeStatus.UNTESTED, engine.runtime.value.effectiveProbe("n2", now).status)

        // 3. Upstream 404 tries fallback to direct without putting proxy2 into cooldown
        requestedUrls.clear()
        responder = { req -> mockResponse(req, 404, "Not Found", "text/plain") }
        client.newCall(Request.Builder().url(rawUrl).build()).execute().use { resp ->
            assertEquals(404, resp.code)
        }
        assertEquals(
            listOf("https://proxy2.example.com/$rawUrl", rawUrl),
            requestedUrls,
        )
        assertEquals(AccelProbeStatus.UNTESTED, engine.runtime.value.effectiveProbe("n2", now).status)

        // 4. fallbackToDirect = false propagates failure without hitting direct GitHub
        requestedUrls.clear()
        prefs = prefs.copy(fallbackToDirect = false)
        responder = { _ -> throw IOException("simulated timeout") }
        val thrown = runCatching {
            client.newCall(Request.Builder().url(rawUrl).build()).execute()
        }.exceptionOrNull()
        assertTrue(thrown is IOException)
        assertEquals(listOf("https://proxy2.example.com/$rawUrl"), requestedUrls)
        assertEquals(AccelProbeStatus.COOLING, engine.runtime.value.effectiveProbe("n2", now).status)
    }

    @Test
    fun readBoundedAndPrefixBytesEnforceCaps() {
        val data = ByteArray(1024) { (it % 127).toByte() }
        assertArrayEquals(data, GitHubAccelerationEngine.readBoundedBytes(ByteArrayInputStream(data), 1024))
        assertNull(GitHubAccelerationEngine.readBoundedBytes(ByteArrayInputStream(data), 512))
        assertEquals(128, GitHubAccelerationEngine.readPrefixBytes(ByteArrayInputStream(data), 128).size)
    }

    @Test
    fun readProbePayloadDecompressesGzipResponse() {
        val plain = "GNU GENERAL PUBLIC LICENSE\nVersion 3, 29 June 2007\n"
        val gzBuf = ByteArrayOutputStream()
        GZIPOutputStream(gzBuf).use { it.write(plain.toByteArray(Charsets.UTF_8)) }
        val decoded = GitHubAccelerationEngine.readProbePayload(
            input = ByteArrayInputStream(gzBuf.toByteArray()),
            gzipEncoded = true,
            maxBytes = 4096,
        ).toString(Charsets.UTF_8)
        assertTrue(decoded.contains("GNU GENERAL PUBLIC LICENSE"))

        // Corrupted/fake gzip payload returns empty array so probe classifies it as BLOCKED rather than TIMEOUT
        val bogus = GitHubAccelerationEngine.readProbePayload(
            input = ByteArrayInputStream("not-really-gzip".toByteArray(Charsets.UTF_8)),
            gzipEncoded = true,
            maxBytes = 4096,
        )
        assertEquals(0, bogus.size)
    }

    @Test
    fun migrateBuiltInNodesPreservesCustomAndToggleState() {
        val legacy = GitHubAccelerationPreferences(
            builtInRevision = 0,
            fixedNodeId = "builtin_6",
            nodes = listOf(
                AccelNode("custom_1", "https://my.proxy.example/", AccelNodeSource.CUSTOM, enabled = true),
                AccelNode("builtin_old_dead", "https://slink.ltd/", AccelNodeSource.BUILT_IN, enabled = true),
                AccelNode("builtin_hk_old", "https://hk.gh-proxy.com/", AccelNodeSource.BUILT_IN, enabled = false),
                AccelNode("builtin_6", "https://ghproxy.vip/", AccelNodeSource.BUILT_IN, enabled = true),
            ),
        )
        assertTrue(legacy.needsBuiltInMigration())
        val migrated = legacy.withMigratedBuiltInNodes()
        assertFalse(migrated.needsBuiltInMigration())
        assertTrue(migrated.nodes.any { it.id == "custom_1" })
        assertFalse(migrated.nodes.any { it.url == "https://slink.ltd/" })
        // hk.gh-proxy.com -> hk.gh-proxy.org preserves disabled state
        val hk = migrated.nodes.first { it.url == "https://hk.gh-proxy.org/" }
        assertFalse(hk.enabled)
        // fixedNodeId remaps by URL instead of drifting onto the new node at old index builtin_6
        val remappedFixed = migrated.nodes.first { it.id == migrated.fixedNodeId }
        assertEquals("https://ghproxy.vip/", remappedFixed.url)

        // Removed fixed node falls back to an available node
        val removedFixed = legacy.copy(fixedNodeId = "builtin_old_dead").withMigratedBuiltInNodes()
        assertTrue(removedFixed.nodes.any { it.id == removedFixed.fixedNodeId })
    }

    @Test
    fun requestAutoProbeSkipsFixedNodeMode() {
        val prefs = GitHubAccelerationPreferences(
            enabled = true,
            routingMode = AccelRoutingMode.FIXED_NODE,
            fixedNodeId = "builtin_1",
        )
        val engine = GitHubAccelerationEngine(
            prefsProvider = { prefs },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            baseClient = OkHttpClient(),
            clockMs = { 1_000L },
            autoProbeOnRequest = true,
        )
        engine.triggerAutoTestOnRequest()
        assertFalse(engine.runtime.value.hasEverTested)
        assertFalse(engine.runtime.value.testing)
    }

    @Test
    fun probeTtlExpiresAfterFifteenMinutes() {
        var now = 1_000L
        val prefs = GitHubAccelerationPreferences(enabled = true)
        val engine = GitHubAccelerationEngine(
            prefsProvider = { prefs },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            baseClient = OkHttpClient(),
            clockMs = { now },
            autoProbeOnRequest = false,
        )
        assertTrue(engine.isProbeStale(nowMs = now))
        val fresh = AccelRuntimeState(hasEverTested = true, lastTestStartedAtMs = now)
        assertFalse(engine.isProbeStale(fresh, nowMs = now + GitHubAccelerationEngine.PROBE_TTL_MS - 1))
        assertTrue(engine.isProbeStale(fresh, nowMs = now + GitHubAccelerationEngine.PROBE_TTL_MS))
    }

    @Test
    fun isPublicAccelHostRejectsLocalPrivateShorthandAndTrailingDotHosts() {
        val blocked = listOf(
            "",
            "localhost",
            "localhost.",
            "foo.local",
            "foo.local.",
            "sub.localhost.",
            "127.0.0.1",
            "127.1",
            "2130706433",
            "10.0.0.1",
            "169.254.169.254",
            "192.168.1.1",
            "::1",
            "[::1]",
            "bad host name",
            "intranet",
        )
        for (host in blocked) {
            assertFalse("Expected blocked host: $host", io.candy.tick.data.model.isPublicAccelHost(host))
        }
        assertTrue(io.candy.tick.data.model.isPublicAccelHost("ghfast.top"))
        assertTrue(io.candy.tick.data.model.isPublicAccelHost("1.1.1.1"))
        assertNull(normalizeAccelNodeUrl("https://localhost./"))
        assertNull(normalizeAccelNodeUrl("http://ghfast.top/"))
        assertEquals("https://ghfast.top/", normalizeAccelNodeUrl("https://ghfast.top"))
    }

    private fun mockResponse(request: Request, code: Int, body: String, contentType: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 304) "Not Modified" else "OK")
            .header("Content-Type", contentType)
            .body(body.toResponseBody(contentType.toMediaType()))
            .build()
}
