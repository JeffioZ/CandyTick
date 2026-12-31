package io.candy.tick.data

import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.store.LocalInstalledApp
import io.candy.tick.data.store.StoreCatalog
import io.candy.tick.data.store.samsung.SamsungProtocol
import io.candy.tick.data.store.xiaomi.XiaomiProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchitectureRegressionTest {

    @Test
    fun `GitHubAtomFallback pickLatestRelease ignores leading incomparable rolling tag`() {
        val releases = listOf(
            ReleaseRecord(tagName = "nightly", name = null, publishedAt = null, body = "", prerelease = true, draft = false),
            ReleaseRecord(tagName = "v1.2.0", name = null, publishedAt = null, body = "", prerelease = false, draft = false),
            ReleaseRecord(tagName = "v2.0.1", name = null, publishedAt = null, body = "", prerelease = false, draft = false),
        )
        val picked = GitHubAtomFallback.pickLatestRelease(releases)
        assertEquals("v2.0.1", picked?.tagName)
    }

    @Test
    fun `GitHubAtomFallback atomHtmlToMarkdown strips syntax highlight spans inside code while preserving generics`() {
        val md = GitHubAtomFallback.atomHtmlToMarkdown(
            "<p>Fixed <code>List&lt;String&gt;</code>, <code>Map<K, V></code>, and <code><span class=\"pl-k\">val</span> x = 1</code>.</p>",
        )
        assertTrue("Expected <String> preserved in code span: $md", md.contains("`List<String>`"))
        assertTrue("Expected <K, V> preserved in code span: $md", md.contains("`Map<K, V>`"))
        assertTrue("Expected syntax-highlight span stripped inside code: $md", md.contains("`val x = 1`"))
        assertTrue("Raw <span must not leak: $md", !md.contains("<span"))
    }

    @Test
    fun `SamsungProtocol handles unclosed quote inside tag in changelog without truncating later apps`() {
        val xml = """
            <SamsungProtocol><response returnCode="0">
              <list>
                <value name="GUID">com.demo.first</value>
                <value name="productID">000000000001</value>
                <value name="versionCode">20</value>
                <value name="version">2.0</value>
                <value name="realContentSize">1024</value>
                <value name="newFeature">size <abc "unclosed</value>
              </list>
              <list>
                <value name="GUID">com.demo.second</value>
                <value name="productID">000000000002</value>
                <value name="versionCode">30</value>
                <value name="version">3.0</value>
                <value name="realContentSize">2048</value>
              </list>
            </response></SamsungProtocol>
        """.trimIndent()
        val installed = mapOf(
            "com.demo.first" to LocalInstalledApp("com.demo.first", "First", 10L, "1.0", false),
            "com.demo.second" to LocalInstalledApp("com.demo.second", "Second", 10L, "1.0", false),
        )
        val parsed = SamsungProtocol.parseUpdateResponse(xml, installed)
        assertEquals(2, parsed.size)
        assertEquals(30L, parsed["com.demo.second"]?.release?.versionCode)
    }

    @Test
    fun `XiaomiProtocol signUrl appends signature parameters`() {
        val signed = XiaomiProtocol.signUrl("https://api.market.xiaomi.com/apm/expId?os=15&la=zh", nowMillis = 1_700_000_000_000L)
        assertTrue("Expected signed URL to contain _n= param: $signed", signed.contains("&_n=1700000000000_"))
        assertTrue("Expected signed URL to contain _s= param: $signed", signed.contains("&_s="))
        assertTrue("Expected signed URL to end with &_v=1: $signed", signed.endsWith("&_v=1"))
    }

    @Test
    fun `StoreCatalog selectBestCandidate respects highest version, priority tiebreak, and pin`() {
        val c1 = StoreReleaseInfo(StoreCatalog.ID_XIAOMI, versionCode = 200L, versionName = "2.0")
        val c2 = StoreReleaseInfo(StoreCatalog.ID_HUAWEI, versionCode = 200L, versionName = "2.0")
        val c3 = StoreReleaseInfo(StoreCatalog.ID_OPPO, versionCode = 190L, versionName = "1.9")
        val priority = listOf(StoreCatalog.ID_HUAWEI, StoreCatalog.ID_XIAOMI, StoreCatalog.ID_OPPO)

        val best = StoreCatalog.selectBestCandidate(listOf(c1, c2, c3), priority, pinnedStoreId = null)
        assertNotNull(best)
        assertEquals(StoreCatalog.ID_HUAWEI, best?.storeId)

        val pinned = StoreCatalog.selectBestCandidate(listOf(c1, c2, c3), priority, pinnedStoreId = StoreCatalog.ID_OPPO)
        assertEquals(StoreCatalog.ID_OPPO, pinned?.storeId)
    }

    @Test
    fun `OppoProtocol parseUpgradeResponse parses submessage whose first 16 bytes are all printable ASCII`() {
        fun varint(v: Long): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var n = v
            while (n >= 0x80L) {
                out.write(((n and 0x7FL) or 0x80L).toInt())
                n = n ushr 7
            }
            out.write(n.toInt())
            return out.toByteArray()
        }
        fun fieldBytes(num: Int, data: ByteArray): ByteArray =
            varint(((num shl 3) or 2).toLong()) + varint(data.size.toLong()) + data
        fun fieldVarint(num: Int, v: Long): ByteArray =
            varint(((num shl 3) or 0).toLong()) + varint(v)

        // Field 7 (tag 0x3A = ':'), 33-char package (len 0x21 = '!') -> first 16 bytes are all printable ASCII!
        val pkg = "com.google.android.apps.messaging"
        val appMsg = fieldBytes(7, pkg.toByteArray()) +
            fieldBytes(8, "2.0.0".toByteArray()) +
            fieldVarint(9, 200L) +
            fieldVarint(10, 4096L) +
            fieldBytes(22, "https://cdn.example.com/app.apk".toByteArray())
        val root = fieldBytes(2, appMsg)
        val installed = mapOf(pkg to LocalInstalledApp(pkg, "Messages", 100L, "1.0.0", false))
        val parsed = io.candy.tick.data.store.oppo.OppoProtocol.parseUpgradeResponse(root, installed)
        assertEquals(1, parsed.size)
        assertEquals(200L, parsed[pkg]?.release?.versionCode)
    }

    @Test
    fun `StoreUpdateChecker reconcileInstalledAppsState invalidates sourceChecks when signing cert changes`() {
        val pkg = "com.demo.certchange"
        val candidate = StoreReleaseInfo(StoreCatalog.ID_OPPO, versionCode = 200L, versionName = "2.0")
        val initial = io.candy.tick.data.model.AppState(
            storeState = io.candy.tick.data.model.StoreState(
                updates = mapOf(
                    pkg to io.candy.tick.data.model.StoreAppUpdate(
                        packageName = pkg,
                        displayName = "Demo",
                        installedVersionCode = 100L,
                        installedVersionName = "1.0",
                        candidates = listOf(candidate),
                        installedCertSha256 = "cert-old",
                    ),
                ),
                sourceChecks = mapOf(
                    pkg to io.candy.tick.data.model.StoreAppChecks(
                        installedVersionCode = 100L,
                        installedCertSha256 = "cert-old",
                        sources = mapOf(
                            StoreCatalog.ID_OPPO to io.candy.tick.data.model.StoreSourceCheck(
                                confirmedAt = java.time.Instant.ofEpochSecond(1_000L),
                                versionCode = 200L,
                            ),
                        ),
                    ),
                ),
            ),
        )
        val scan = io.candy.tick.data.store.InstalledAppScan(
            apps = listOf(LocalInstalledApp(pkg, "Demo", 100L, "1.0", false, signatureSha256 = "cert-new")),
            complete = true,
        )
        val next = io.candy.tick.data.store.StoreUpdateChecker.reconcileInstalledAppsState(initial, scan)
        assertEquals(null, next.storeState.sourceChecks[pkg])
        assertEquals("cert-new", next.storeState.updates[pkg]?.installedCertSha256)
    }
}
