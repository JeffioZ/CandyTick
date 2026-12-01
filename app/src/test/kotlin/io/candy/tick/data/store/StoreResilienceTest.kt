package io.candy.tick.data.store

import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.store.samsung.SamsungProtocol
import io.candy.tick.data.store.samsung.SamsungStore
import java.io.EOFException
import java.io.File
import java.net.SocketException
import java.net.UnknownHostException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class StoreResilienceTest {

    @Test
    fun `StoreHttp retries transient SocketException, mid-body EOFException, and HTTP 502`() = runBlocking {
        val attempts = AtomicInteger()
        val client = mockClient { req ->
            when (attempts.incrementAndGet()) {
                1 -> throw SocketException("Connection reset")
                2 -> textResponse(req, 502, "bad gateway")
                else -> textResponse(req, 200, "ok")
            }
        }
        val req = Request.Builder().url("https://example.test/api").get().build()
        val body = StoreHttp.execute(req, client, maxRetries = 2, retryDelaysMs = longArrayOf(1L, 1L)) { resp ->
            if (!resp.isSuccessful) throw SourceException(SourceError.Http(resp.code))
            resp.body.string()
        }
        assertEquals("ok", body)
        assertEquals(3, attempts.get())

        val readAttempts = AtomicInteger()
        val eofClient = mockClient { req ->
            textResponse(req, 200, "ok")
        }
        val eofBody = StoreHttp.execute(req, eofClient, maxRetries = 2, retryDelaysMs = longArrayOf(1L, 1L)) { resp ->
            if (readAttempts.incrementAndGet() == 1) throw EOFException("stream truncated")
            resp.body.string()
        }
        assertEquals("ok", eofBody)
        assertEquals(2, readAttempts.get())
    }

    @Test
    fun `StoreHttp does not retry HTTP 404, StoreResponseException, or UnknownHostException when retryDns is false`() = runBlocking {
        val req = Request.Builder().url("https://example.test/api").get().build()

        val http404Attempts = AtomicInteger()
        val client404 = mockClient { textResponse(it, 404, "not found").also { http404Attempts.incrementAndGet() } }
        try {
            StoreHttp.execute(req, client404, maxRetries = 2, retryDelaysMs = longArrayOf(1L, 1L)) { resp ->
                throw SourceException(SourceError.Http(resp.code))
            }
            fail("Expected HTTP 404")
        } catch (e: SourceException) {
            assertEquals(SourceError.Http(404), e.error)
        }
        assertEquals(1, http404Attempts.get())

        val bizAttempts = AtomicInteger()
        val clientBiz = mockClient { textResponse(it, 200, "err").also { bizAttempts.incrementAndGet() } }
        try {
            StoreHttp.execute(req, clientBiz, maxRetries = 2, retryDelaysMs = longArrayOf(1L, 1L)) {
                throw StoreResponseException(4002L)
            }
            fail("Expected StoreResponseException")
        } catch (e: StoreResponseException) {
            assertEquals(4002L, e.code)
        }
        assertEquals(1, bizAttempts.get())

        val dnsAttempts = AtomicInteger()
        val clientDns = mockClient {
            dnsAttempts.incrementAndGet()
            throw UnknownHostException("example.test")
        }
        try {
            StoreHttp.execute(req, clientDns, maxRetries = 2, retryDns = false, retryDelaysMs = longArrayOf(1L, 1L)) {
                it.body.string()
            }
            fail("Expected NetworkUnreachable")
        } catch (e: SourceException) {
            assertEquals(SourceError.NetworkUnreachable, e.error)
        }
        assertEquals(1, dnsAttempts.get())
    }

    @Test
    fun `SamsungStore persists installId, caches country endpoint, sends cookies, and invalidates endpoint on network error`() = runBlocking {
        val tempDir = Files.createTempDirectory("samsung-store-test").toFile()
        try {
            val countryCalls = AtomicInteger()
            val updateCalls = AtomicInteger()
            val seenCookies = mutableListOf<String?>()
            var failNextUpdate = false

            val client = mockClient { req ->
                when (req.url.queryParameter("reqId")) {
                    SamsungProtocol.REQ_COUNTRY_SEARCH -> {
                        val call = countryCalls.incrementAndGet()
                        val host = if (call == 1) "https://node1.galaxyappstore.com/ods.as" else "https://node2.galaxyappstore.com/ods.as"
                        val xml = """
                            <SamsungProtocol><response returnCode="0"><list>
                              <value name="countryURL">$host</value>
                            </list></response></SamsungProtocol>
                        """.trimIndent()
                        textResponse(req, 200, xml)
                    }
                    SamsungProtocol.REQ_UPDATE_LIST -> {
                        updateCalls.incrementAndGet()
                        seenCookies += req.header("Cookie")
                        if (failNextUpdate) {
                            throw SocketException("Connection reset")
                        }
                        val xml = """
                            <SamsungProtocol><response returnCode="0"><list>
                              <value name="GUID">com.demo.app</value>
                              <value name="productID">000001234567</value>
                              <value name="versionCode">20</value>
                              <value name="version">2.0</value>
                              <value name="realContentSize">1024</value>
                            </list></response></SamsungProtocol>
                        """.trimIndent()
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .addHeader("Set-Cookie", "ODCSESS=abc123; Path=/")
                            .addHeader("Set-Cookie", "BAD NAME=val\t1; Path=/")
                            .body(xml.toResponseBody("text/xml; charset=utf-8".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected reqId: ${req.url}")
                }
            }

            val apps = listOf(LocalInstalledApp("com.demo.app", "Demo", 10, "1.0", false))
            val store1 = SamsungStore(stateDir = tempDir, httpClient = client, retryDelaysMs = longArrayOf(1L, 1L))
            val first = store1.checkUpdates(apps)
            assertEquals(20L, first["com.demo.app"]?.versionCode)
            assertEquals(1, countryCalls.get())
            assertTrue(File(tempDir, "install-id").isFile)
            assertEquals("https://node1.galaxyappstore.com/ods.as", File(tempDir, "country-url").readText().trim())
            val firstInstallId = File(tempDir, "install-id").readText().trim()

            // Second check reuses in-memory endpoint and sends session cookie.
            store1.checkUpdates(apps)
            assertEquals(1, countryCalls.get())
            assertEquals("ODCSESS=abc123", seenCookies.last())

            // New instance reuses persisted installId and persisted endpoint without calling 2300.
            val store2 = SamsungStore(stateDir = tempDir, httpClient = client, retryDelaysMs = longArrayOf(1L, 1L))
            store2.checkUpdates(apps)
            assertEquals(firstInstallId, File(tempDir, "install-id").readText().trim())
            assertEquals(1, countryCalls.get())

            // Exhausting retries on NetworkUnreachable clears cached endpoint so next round re-discovers node2.
            failNextUpdate = true
            try {
                store2.checkUpdates(apps)
                fail("Expected NetworkUnreachable")
            } catch (e: SourceException) {
                assertEquals(SourceError.NetworkUnreachable, e.error)
            }
            assertFalse(File(tempDir, "country-url").exists())

            failNextUpdate = false
            store2.checkUpdates(apps)
            assertEquals(2, countryCalls.get())
            assertEquals("https://node2.galaxyappstore.com/ods.as", File(tempDir, "country-url").readText().trim())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun mockClient(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun textResponse(req: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "ERR")
            .body(body.toResponseBody("text/plain; charset=utf-8".toMediaType()))
            .build()
}
