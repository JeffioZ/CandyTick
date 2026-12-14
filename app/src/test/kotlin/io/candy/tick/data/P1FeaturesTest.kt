package io.candy.tick.data

import io.candy.tick.data.download.PackageBundleExtractor
import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.huawei.HuaweiStore
import io.candy.tick.util.ApkPicker
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P1FeaturesTest {

    @Test
    fun `PackageBundleExtractor extracts base first, filters ABI splits, and rejects Zip-Slip`() {
        val tempDir = Files.createTempDirectory("bundle-extract-test").toFile()
        try {
            val bundle = File(tempDir, "app.apks")
            ZipOutputStream(bundle.outputStream()).use { zos ->
                listOf(
                    "splits/split_config.armeabi_v7a.apk" to "v7a",
                    "splits/split_config.arm64_v8a.apk" to "arm64",
                    "splits/split_config.zh.apk" to "zh",
                    "splits/base.apk" to "base",
                    "manifest.json" to "{}",
                ).forEach { (name, content) ->
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray())
                    zos.closeEntry()
                }
            }
            val outDir = File(tempDir, "out")
            val files = PackageBundleExtractor.extract(bundle, outDir, listOf("arm64-v8a", "armeabi-v7a"))
            assertNotNull(files)
            val names = files!!.map { it.name.substringAfter('_') }
            assertEquals("base.apk", names.first())
            assertTrue("split_config.arm64_v8a.apk" in names)
            assertTrue("split_config.zh.apk" in names)
            assertFalse("split_config.armeabi_v7a.apk" in names)

            // Zip-Slip 路径必须拒绝
            val evilBundle = File(tempDir, "evil.apks")
            ZipOutputStream(evilBundle.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("../escape.apk"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
            assertNull(PackageBundleExtractor.extract(evilBundle, File(tempDir, "out-evil"), listOf("arm64-v8a")))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `ApkPicker variantSignature normalizes versions and pickWithPreference remembers same-ABI variant`() {
        val sig1 = ApkPicker.variantSignature("DemoApp-v1.2.3-arm64-v8a-foss.apk")
        val sig2 = ApkPicker.variantSignature("DemoApp-v1.3.0-rc1-arm64-v8a-foss.apk")
        val sigGms = ApkPicker.variantSignature("DemoApp-v1.3.0-arm64-v8a-gms.apk")
        assertEquals(sig1, sig2)
        assertFalse(sig1 == sigGms)

        val assets = listOf(
            ApkAsset("DemoApp-v1.3.0-arm64-v8a-gms.apk", "https://example.test/gms.apk", 100),
            ApkAsset("DemoApp-v1.3.0-arm64-v8a-foss.apk", "https://example.test/foss.apk", 100),
            ApkAsset("DemoApp-v1.3.0-armeabi-v7a-foss.apk", "https://example.test/v7a.apk", 100),
        )
        // 无记忆时同 ABI 双变体无法自动区分
        val noMem = ApkPicker.pickWithPreference(assets, listOf("arm64-v8a"), preferredPattern = null)
        assertNull(noMem.asset)
        assertFalse(noMem.isAuto)

        // 有记忆时精确命中 foss 变体
        val withMem = ApkPicker.pickWithPreference(assets, listOf("arm64-v8a"), preferredPattern = sig1)
        assertEquals("DemoApp-v1.3.0-arm64-v8a-foss.apk", withMem.asset?.name)
        assertTrue(withMem.isAuto)
        assertTrue(withMem.fromMemory)
    }

    @Test
    fun `HuaweiStore persists session sign for 24h across instances and refreshes after TTL`() = runBlocking {
        val tempDir = Files.createTempDirectory("huawei-session-test").toFile()
        try {
            val now = AtomicLong(10_000_000L)
            val frontCalls = AtomicInteger()
            val seenDeviceIds = mutableListOf<String>()
            val client = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val req = chain.request()
                    val buf = okio.Buffer()
                    req.body?.writeTo(buf)
                    val form = GZIPInputStream(buf.inputStream()).bufferedReader().readText()
                    val method = form.split('&').firstOrNull { it.startsWith("method=") }?.substringAfter('=')
                    val devId = form.split('&').firstOrNull { it.startsWith("deviceId=") }?.substringAfter('=').orEmpty()
                    seenDeviceIds += devId
                    val body = if (method == "client.front2") {
                        val n = frontCalls.incrementAndGet()
                        """{"rtnCode":0,"sign":"sig-$n"}"""
                    } else {
                        """{"rtnCode":0,"list":[]}"""
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build()

            val apps = listOf(LocalInstalledApp("com.demo.app", "Demo", 10L, "1.0", false))
            val store1 = HuaweiStore(stateDir = tempDir, httpClient = client) { now.get() }
            store1.checkUpdates(apps)
            assertEquals(1, frontCalls.get())

            // 新实例在 24h 内复用持久化会话，不再握手 client.front2
            now.addAndGet(12L * 60 * 60 * 1000)
            val store2 = HuaweiStore(stateDir = tempDir, httpClient = client) { now.get() }
            store2.checkUpdates(apps)
            assertEquals(1, frontCalls.get())

            // 超过 24h 后重新握手并保持相同 deviceId
            now.addAndGet(13L * 60 * 60 * 1000)
            store2.checkUpdates(apps)
            assertEquals(2, frontCalls.get())
            assertEquals(1, seenDeviceIds.distinct().size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `SubscriptionImportParser sniffs CandyTick, Obtainium JSON, and GitHub URL lists`() {
        assertEquals(
            SubscriptionImportParser.ParsedImport.CandyTickBackup,
            SubscriptionImportParser.parse("""{"repos":[]}"""),
        )

        val obtainiumJson = """
            {
              "schemaVersion": 2,
              "apps": [
                {"id": "a", "url": "https://github.com/ImranR98/Obtainium"},
                {"id": "b", "url": "https://github.com/imranr98/obtainium/releases"},
                {"id": "c", "url": "https://f-droid.org/packages/org.fdroid.fdroid"},
                {"id": "d", "url": "https://github.com/JeffioZ/candytick.git"}
              ]
            }
        """.trimIndent()
        val parsedObtainium = SubscriptionImportParser.parse(obtainiumJson)
        assertTrue(parsedObtainium is SubscriptionImportParser.ParsedImport.ExternalGitHub)
        val ext = parsedObtainium as SubscriptionImportParser.ParsedImport.ExternalGitHub
        assertEquals(SubscriptionImportParser.ExternalSourceKind.OBTAINIUM_JSON, ext.kind)
        assertEquals(listOf("imranr98/obtainium", "jeffioz/candytick"), ext.repos.map { it.key })
        assertEquals(1, ext.skippedNonGitHub)

        val urlList = """
            # comment
            - https://github.com/octocat/Hello-World
            owner/repo-two
            https://gitlab.com/foo/bar
            https://github.com/topics/android
        """.trimIndent()
        val parsedUrls = SubscriptionImportParser.parse(urlList) as SubscriptionImportParser.ParsedImport.ExternalGitHub
        assertEquals(SubscriptionImportParser.ExternalSourceKind.URL_LIST, parsedUrls.kind)
        assertEquals(listOf("octocat/hello-world", "owner/repo-two"), parsedUrls.repos.map { it.key })
        assertEquals(2, parsedUrls.skippedNonGitHub)

        assertEquals(SubscriptionImportParser.ParsedImport.Invalid, SubscriptionImportParser.parse("hello world"))
    }

    @Test
    fun `DiagnosticLog redacts secrets and exports structured report`() {
        DiagnosticLog.clearForTest()
        try {
            DiagnosticLog.record("GitHub", "Auth failed with Bearer ghp_1234567890abcdef and sk_live_abcdef123456", "HTTP 401")
            val report = DiagnosticLog.exportReport(
                appVersion = "0.9.0",
                repoCount = 5,
                storeEnabled = true,
                enabledStores = listOf("xiaomi", "fdroid"),
            )
            assertFalse("ghp_1234567890abcdef" in report)
            assertFalse("sk_live_abcdef123456" in report)
            assertTrue("[REDACTED]" in report)
            assertTrue("App Version: 0.9.0" in report)
            assertTrue("Tracked Repos: 5" in report)
        } finally {
            DiagnosticLog.clearForTest()
        }
    }
}
