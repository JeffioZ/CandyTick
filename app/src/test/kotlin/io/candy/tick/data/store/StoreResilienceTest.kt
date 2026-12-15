package io.candy.tick.data.store

import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import io.candy.tick.data.model.StoreAppUpdate
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.appchina.AppchinaStore
import io.candy.tick.data.store.fdroid.FdroidStore
import io.candy.tick.data.store.samsung.SamsungProtocol
import io.candy.tick.data.store.samsung.SamsungStore
import io.candy.tick.data.store.xiaomi.XiaomiStore
import java.io.EOFException
import java.io.File
import java.net.SocketException
import java.net.UnknownHostException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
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

    @Test
    fun `XiaomiStore persists instanceId across restarts and rechecks missing system app when miuiApp is present`() = runBlocking {
        val tempDir = Files.createTempDirectory("xiaomi-store-test").toFile()
        try {
            val seenInstanceIds = mutableListOf<String>()
            val updateRequests = mutableListOf<String>()
            val client = mockClient { req ->
                val url = req.url.toString()
                if ("/expId" in url) {
                    textResponse(req, 200, """{"dctx":"exp-1"}""")
                } else {
                    val buf = okio.Buffer()
                    req.body?.writeTo(buf)
                    val form = buf.readUtf8()
                    updateRequests += form
                    val instanceId = form.split('&')
                        .firstOrNull { it.startsWith("instance_id=") }
                        ?.substringAfter('=')
                        .orEmpty()
                    seenInstanceIds += instanceId
                    val pkgs = form.split('&')
                        .firstOrNull { it.startsWith("packageName=") }
                        ?.substringAfter('=')
                        ?.let { java.net.URLDecoder.decode(it, "UTF-8") }
                        .orEmpty()
                    val body = if ("com.demo.app" in pkgs) {
                        // First batch returns miuiApp array (hasSystemList=true) but omits com.miui.browser.
                        """{"listApp":[],"miuiApp":[{"packageName":"com.miui.other","versionCode":2,"appId":2}]}"""
                    } else {
                        """{"listApp":[],"miuiApp":[{"packageName":"com.miui.browser","versionCode":200,"versionName":"2.0","appId":123}]}"""
                    }
                    textResponse(req, 200, body)
                }
            }

            val browser = LocalInstalledApp("com.miui.browser", "Browser", 100, "1.0", isSystemApp = true)
            val normalApp = LocalInstalledApp("com.demo.app", "Demo", 10, "1.0", isSystemApp = false)
            val previous = mapOf(
                browser.packageName to StoreAppUpdate(
                    packageName = browser.packageName,
                    displayName = browser.displayName,
                    installedVersionCode = 100L,
                    installedVersionName = "1.0",
                    candidates = listOf(StoreReleaseInfo(StoreCatalog.ID_XIAOMI, 200L, "2.0", appId = 123L)),
                    isSystemApp = true,
                ),
            )

            val store1 = XiaomiStore(stateDir = tempDir, httpClient = client) { previous }
            val result1 = store1.checkBatch(listOf(normalApp, browser))
            assertEquals(200L, result1.updates["com.miui.browser"]?.versionCode)
            assertEquals(2, updateRequests.size)
            assertTrue(File(tempDir, "instance-id").isFile)
            val persistedId = File(tempDir, "instance-id").readText().trim()
            assertEquals(32, persistedId.length)

            val store2 = XiaomiStore(stateDir = tempDir, httpClient = client) { emptyMap() }
            store2.checkBatch(listOf(normalApp))
            assertTrue(seenInstanceIds.isNotEmpty())
            assertTrue(seenInstanceIds.all { it == persistedId })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `XiaomiStore resolveDownload falls back to detail on HTTP 404 or empty apks and handles root apk`() = runBlocking {
        val refs = mutableListOf<String?>()
        val scenario = AtomicInteger(0)
        val client = mockClient { req ->
            when {
                req.url.encodedPath.endsWith("/expId") -> textResponse(req, 200, """{"dctx":"ctx"}""")
                "/apm/download/" in req.url.encodedPath -> {
                    val ref = req.url.queryParameter("ref")
                    refs += ref
                    when (scenario.get()) {
                        0 -> if (ref == "upgrade") {
                            textResponse(req, 404, "not found")
                        } else {
                            textResponse(req, 200, """{"host":"https://dl.example.com/dl/","apk":"root_200.apk","apkSize":2048,"versionCode":200}""")
                        }
                        1 -> if (ref == "upgrade") {
                            textResponse(req, 200, """{"apks":[]}""")
                        } else {
                            textResponse(req, 200, """{"apks":[]}""")
                        }
                        else -> textResponse(req, 500, "err")
                    }
                }
                else -> textResponse(req, 200, "{}")
            }
        }

        val app = LocalInstalledApp("com.demo.app", "Demo", 100L, "1.0", isSystemApp = false)
        val release = StoreReleaseInfo(StoreCatalog.ID_XIAOMI, 200L, "2.0", appId = 123L)
        val store = XiaomiStore(httpClient = client) { emptyMap() }

        val spec = store.resolveDownload(app, release)
        assertEquals("https://dl.example.com/dl/root_200.apk", spec.url)
        assertEquals(2048L, spec.sizeBytes)
        assertEquals(listOf("upgrade", "detail"), refs)

        refs.clear()
        scenario.set(1)
        try {
            store.resolveDownload(app, release)
            fail("Expected SourceException with MI:EMPTY_APKS")
        } catch (e: SourceException) {
            assertEquals(SourceError.NotFound, e.error)
            assertEquals("MI:EMPTY_APKS", e.detailCode)
            assertEquals(listOf("upgrade", "detail"), refs)
        }
    }

    @Test
    fun `XiaomiStore gray probe persists 4 auxiliary buckets, merges highest version, and binds download across restarts`() = runBlocking {
        val tempDir = Files.createTempDirectory("xiaomi-gray-probe-test").toFile()
        try {
            val seenUpdateIids = java.util.Collections.synchronizedList(mutableListOf<String>())
            val seenDownloadIids = java.util.Collections.synchronizedList(mutableListOf<String>())
            val winningBucketIid = java.util.concurrent.atomic.AtomicReference<String?>(null)

            val client = mockClient { req ->
                val url = req.url.toString()
                when {
                    "/expId" in url -> textResponse(req, 200, """{"dctx":"exp-primary"}""")
                    "/updateinfo/v2" in url -> {
                        val buf = okio.Buffer()
                        req.body?.writeTo(buf)
                        val form = buf.readUtf8()
                        val iid = form.split('&').firstOrNull { it.startsWith("instance_id=") }
                            ?.substringAfter('=').orEmpty()
                        seenUpdateIids += iid
                        val probeFile = File(tempDir, "probe-instance-ids")
                        val probes = if (probeFile.isFile) probeFile.readLines().map(String::trim) else emptyList()
                        val targetIid = probes.getOrNull(1)
                        if (targetIid != null && iid == targetIid) {
                            winningBucketIid.set(iid)
                            textResponse(
                                req,
                                200,
                                """{"listApp":[],"miuiApp":[{"packageName":"com.android.browser","versionCode":200,"versionName":"2.0","appId":105559}]}""",
                            )
                        } else {
                            textResponse(req, 200, """{"listApp":[],"miuiApp":[]}""")
                        }
                    }
                    "/apm/download/" in url -> {
                        val iid = req.url.queryParameter("instance_id").orEmpty()
                        seenDownloadIids += iid
                        if (iid == winningBucketIid.get()) {
                            textResponse(
                                req,
                                200,
                                """{"host":"https://dl.example.com/","apks":[{"apk":"browser_200.apk","apkSize":4096,"versionCode":200}]}""",
                            )
                        } else {
                            textResponse(req, 200, """{"apks":[]}""")
                        }
                    }
                    else -> textResponse(req, 200, "{}")
                }
            }

            val browser = LocalInstalledApp("com.android.browser", "Browser", 100L, "1.0", isSystemApp = true)
            val store1 = XiaomiStore(
                stateDir = tempDir,
                httpClient = client,
                grayProbeEnabled = { true },
            ) { emptyMap() }
            val result = store1.checkBatch(listOf(browser))
            val release = result.updates["com.android.browser"]
            assertEquals(200L, release?.versionCode)
            assertEquals(5, seenUpdateIids.distinct().size)

            val primaryId = File(tempDir, "instance-id").readText().trim()
            val probeIds = File(tempDir, "probe-instance-ids").readLines().map(String::trim).filter { it.isNotEmpty() }
            assertEquals(4, probeIds.size)
            assertTrue(probeIds.none { it == primaryId })

            val hitBucketsText = File(tempDir, "hit-buckets.tsv").readText().trim()
            assertEquals("com.android.browser\t200\t2", hitBucketsText)

            // Fresh XiaomiStore instance (simulating process restart) should try bucket 2 first for download.
            val store2 = XiaomiStore(
                stateDir = tempDir,
                httpClient = client,
                grayProbeEnabled = { true },
            ) { emptyMap() }
            val spec = store2.resolveDownload(browser, release!!)
            assertEquals("https://dl.example.com/browser_200.apk", spec.url)
            assertEquals(listOf(probeIds[1]), seenDownloadIids)
        } finally {
            StoreHttp.clearCooldowns()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `XiaomiStore gray probe preserves primary result and stops auxiliary buckets on HTTP 429`() = runBlocking {
        val tempDir = Files.createTempDirectory("xiaomi-gray-429-test").toFile()
        try {
            val updateCalls = AtomicInteger(0)
            val client = mockClient { req ->
                val url = req.url.toString()
                when {
                    "/expId" in url -> textResponse(req, 200, """{"dctx":"exp-primary"}""")
                    "/updateinfo/v2" in url -> {
                        val call = updateCalls.incrementAndGet()
                        if (call == 1) {
                            textResponse(
                                req,
                                200,
                                """{"listApp":[{"packageName":"com.demo.app","versionCode":150,"versionName":"1.5","appId":777}],"miuiApp":[]}""",
                            )
                        } else {
                            Response.Builder()
                                .request(req)
                                .protocol(Protocol.HTTP_1_1)
                                .code(429)
                                .message("Too Many Requests")
                                .header("Retry-After", "60")
                                .body("rate limited".toResponseBody("text/plain".toMediaType()))
                                .build()
                        }
                    }
                    else -> textResponse(req, 200, "{}")
                }
            }

            val app = LocalInstalledApp("com.demo.app", "Demo", 100L, "1.0", isSystemApp = false)
            val store = XiaomiStore(
                stateDir = tempDir,
                httpClient = client,
                grayProbeEnabled = { true },
            ) { emptyMap() }
            val result = store.checkBatch(listOf(app))
            assertEquals(150L, result.updates["com.demo.app"]?.versionCode)
            assertTrue(result.unconfirmed.isEmpty())
            assertTrue("Expected rate-limit early-stop (<5 total calls), got ${updateCalls.get()}", updateCalls.get() <= 3)
        } finally {
            StoreHttp.clearCooldowns()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `AppchinaStore upgrades gateway 302 to https CDN and ignores non-allowlisted redirects`() = runBlocking {
        val gateway = "https://mobile.d.appchina.com/McDonald/e/7721802/package_3220.1"
        val cdn = "qn.yingyonghui.com/apk/7721802/data?sign=a%2Bb&t=123&attname=app.apk"
        val methods = mutableListOf<String>()
        val scenario = AtomicInteger(0)

        val client = mockClient { req ->
            when (req.url.host) {
                "m.appchina.com" -> textResponse(
                    req,
                    200,
                    """<a class="normal-down-btn" href="$gateway">下载</a>""",
                )
                "mobile.d.appchina.com" -> {
                    methods += req.method
                    when (scenario.get()) {
                        0 -> Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(302)
                            .message("Found")
                            .header("Location", "http://$cdn")
                            .body("".toResponseBody("text/plain".toMediaType()))
                            .build()
                        1 -> Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(302)
                            .message("Found")
                            .header("Location", "http://qn.yingyonghui.com.evil.test/apk/file")
                            .body("".toResponseBody("text/plain".toMediaType()))
                            .build()
                        else -> textResponse(req, 200, "direct")
                    }
                }
                else -> textResponse(req, 404, "unexpected")
            }
        }

        val store = AppchinaStore(httpClient = client)
        val app = LocalInstalledApp("com.demo.app", "Demo", 100L, "1.0", isSystemApp = false)
        val release = StoreReleaseInfo(StoreCatalog.ID_APPCHINA, 3220L, "3.2", downloadUrl = gateway)

        val upgraded = store.resolveDownload(app, release)
        assertEquals("https://$cdn", upgraded.url)
        assertEquals(listOf("GET"), methods)
        assertFalse("Referer" in upgraded.headers)

        methods.clear()
        scenario.set(1)
        val rejected = store.resolveDownload(app, release)
        assertEquals(gateway, rejected.url)
        assertEquals(listOf("GET"), methods)
        assertTrue("Referer" in rejected.headers)
    }

    @Test
    fun `SamsungStore resolveDownload falls back to 2316 downloadForRestore when 2311 is rejected`() = runBlocking {
        val seenReqIds = mutableListOf<String?>()
        val client = mockClient { req ->
            val reqId = req.url.queryParameter("reqId")
            seenReqIds += reqId
            when (reqId) {
                SamsungProtocol.REQ_COUNTRY_SEARCH -> textResponse(
                    req,
                    200,
                    """<SamsungProtocol><response returnCode="0"><list><value name="countryURL">https://cn-ms.galaxyappstore.com/ods.as</value></list></response></SamsungProtocol>""",
                )
                SamsungProtocol.REQ_DOWNLOAD -> textResponse(
                    req,
                    200,
                    """<SamsungProtocol><response returnCode="1002"><errorInfo><errorString errorCode="1002">rejected</errorString></errorInfo></response></SamsungProtocol>""",
                )
                SamsungProtocol.REQ_DOWNLOAD_RESTORE -> textResponse(
                    req,
                    200,
                    """<SamsungProtocol><response returnCode="0"><list><value name="downLoadURI">https://cdn.samsung.com/restore.apk</value><value name="fileSize">4096</value><value name="versionCode">20</value></list></response></SamsungProtocol>""",
                )
                else -> error("Unexpected reqId: $reqId")
            }
        }
        val store = SamsungStore(httpClient = client, retryDelaysMs = longArrayOf(1L))
        val app = LocalInstalledApp("com.demo.app", "Demo", 10L, "1.0", false)
        val release = StoreReleaseInfo(StoreCatalog.ID_SAMSUNG, 20L, "2.0", appId = 123456L)
        val spec = store.resolveDownload(app, release)
        assertEquals("https://cdn.samsung.com/restore.apk", spec.url)
        assertEquals(4096L, spec.sizeBytes)
        assertEquals(listOf("2300", "2311", "2311", "2316"), seenReqIds)
    }

    @Test
    fun `FdroidStore caches Last-Modified and hits 304 via If-Modified-Since without ETag`() = runBlocking {
        val tempDir = Files.createTempDirectory("fdroid-store-test").toFile()
        try {
            val calls = AtomicInteger()
            val seenIfModifiedSince = mutableListOf<String?>()
            val sha = "b".repeat(64)
            val indexBody = """
                {
                  "packages": {
                    "org.demo.app": {
                      "versions": {
                        "v2": {
                          "file": { "name": "/demo_2.apk", "sha256": "$sha", "size": 512 },
                          "manifest": { "versionCode": 2, "versionName": "2.0" }
                        }
                      }
                    }
                  }
                }
            """.trimIndent()
            val lastMod = "Mon, 14 Dec 2026 12:00:00 GMT"
            val client = mockClient { req ->
                seenIfModifiedSince += req.header("If-Modified-Since")
                if (calls.incrementAndGet() == 1) {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Last-Modified", lastMod)
                        .body(indexBody.toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(304)
                        .message("Not Modified")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                }
            }
            val store = FdroidStore(StoreCatalog.ID_FDROID, tempDir, httpClient = client)
            val apps = listOf(LocalInstalledApp("org.demo.app", "Demo", 1L, "1.0", false))
            val first = store.checkBatch(apps)
            assertEquals(2L, first.updates["org.demo.app"]?.versionCode)
            val second = store.checkBatch(apps)
            assertEquals(2L, second.updates["org.demo.app"]?.versionCode)
            assertEquals(listOf(null, lastMod), seenIfModifiedSince)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `StoreHttp scan cooldown aborts queryWithCoverage with resume point without blocking manual downloads`() = runBlocking {
        val now = AtomicLong(1_000_000L)
        StoreHttp.clockMillis = { now.get() }
        StoreHttp.clearCooldowns()
        try {
            val scanCalls = AtomicInteger()
            val client = mockClient { req ->
                val pkg = req.url.queryParameter("pkg")
                if (req.url.encodedPath == "/download") {
                    return@mockClient textResponse(req, 200, "dl-ok")
                }
                scanCalls.incrementAndGet()
                when (pkg) {
                    "pkg.err" -> textResponse(req, 500, "boom")
                    "pkg.a" -> textResponse(req, 200, "ok")
                    "pkg.b" -> Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(429)
                        .message("Too Many Requests")
                        .header("Retry-After", "45")
                        .body("slow down".toResponseBody("text/plain".toMediaType()))
                        .build()
                    else -> textResponse(req, 200, "should-not-hit")
                }
            }
            val fakeStore = object : StoreSource {
                override val id = "fake"
                override val speed = StoreQuerySpeed.FAST_BATCH
                override val batchSize = 1
                override suspend fun checkUpdates(apps: List<LocalInstalledApp>): Map<String, StoreReleaseInfo> {
                    val pkg = apps.single().packageName
                    val req = Request.Builder().url("https://cooldown.test/check?pkg=$pkg").get().build()
                    StoreHttp.execute(req, client) { resp ->
                        if (!resp.isSuccessful) throw SourceException(SourceError.Http(resp.code))
                        resp.body.string()
                    }
                    return mapOf(pkg to StoreReleaseInfo("fake", 20L, "2.0"))
                }
                override suspend fun resolveDownload(app: LocalInstalledApp, release: StoreReleaseInfo): StoreDownloadSpec =
                    error("unused")
            }

            val apps = listOf(
                LocalInstalledApp("pkg.err", "Err", 10L, "1.0", false),
                LocalInstalledApp("pkg.a", "A", 10L, "1.0", false),
                LocalInstalledApp("pkg.b", "B", 10L, "1.0", false),
                LocalInstalledApp("pkg.c", "C", 10L, "1.0", false),
            )
            val result = fakeStore.queryWithCoverage(apps, timeoutMs = 10_000L)
            assertEquals(setOf("pkg.a"), result.updates.keys)
            assertEquals(setOf("pkg.err", "pkg.b", "pkg.c"), result.unconfirmed)
            // 跳过更早的普通失败 pkg.err，续扫断点指向触发限流的 pkg.b，避免坏包饿死后段队列
            assertEquals("pkg.b", result.nextPackage)
            assertEquals(3, scanCalls.get())

            // Cooldown does NOT block manual download bucket on the same host.
            val dlReq = Request.Builder().url("https://cooldown.test/download").get().build()
            val dlBody = StoreHttp.execute(dlReq, client) { it.body.string() }
            assertEquals("dl-ok", dlBody)

            // Advancing clock past 45s clears cooldown so SCAN works again.
            now.addAndGet(46_000L)
            val checkReq = Request.Builder().url("https://cooldown.test/check?pkg=pkg.a").get().build()
            val bodyAfter = StoreHttp.execute(checkReq, client, cooldownBucket = StoreHttp.CooldownBucket.SCAN) { it.body.string() }
            assertEquals("ok", bodyAfter)
        } finally {
            StoreHttp.clearCooldowns()
            StoreHttp.clockMillis = System::currentTimeMillis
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
