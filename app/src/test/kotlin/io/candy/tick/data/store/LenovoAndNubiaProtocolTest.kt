package io.candy.tick.data.store

import io.candy.tick.data.download.HashAlgorithm
import io.candy.tick.data.store.lenovo.LenovoProtocol
import io.candy.tick.data.store.nubia.NubiaProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LenovoAndNubiaProtocolTest {

    @Test
    fun `lenovo parseDetailPage extracts versionCode, decoded versionName, size and downloadUrl`() {
        val html = """
            <a href="down?dlname=DemoApp&amp;dlvc=20405&amp;dlsize=41943040&amp;dlicon=http://img.example.com/a.png">下载</a>
            <span class="label">当前版本：</span><span class="text"> 2.4.5&nbsp;beta </span>
        """.trimIndent()

        val release = LenovoProtocol.parseDetailPage(html, "com.example.demo")
        assertNotNull(release)
        assertEquals(StoreCatalog.ID_LENOVO, release!!.storeId)
        assertEquals(20405L, release.versionCode)
        assertEquals("2.4.5 beta", release.versionName)
        assertEquals(41943040L, release.sizeBytes)
        assertEquals("https://3g.lenovomm.com/w3g/yydownload/com.example.demo/17071", release.downloadUrl)
    }

    @Test
    fun `lenovo parseDetailPage returns null when dlvc or dlname is missing`() {
        assertNull(LenovoProtocol.parseDetailPage("<html>empty</html>", "com.example.missing"))
        assertNull(LenovoProtocol.parseDetailPage("dlvc=100", "com.example.missing"))
    }

    @Test
    fun `nubia signParams produces deterministic MD5 signature and parsePackageResponse filters ads`() {
        val signed = NubiaProtocol.signParams(mapOf("PackageName" to "com.example.app"), epochSeconds = 1_700_000_000L)
        assertEquals("1700000000", signed["Time"])
        assertEquals(32, signed["Sign"]?.length)

        val okJson = """
            {
              "StateCode": 1,
              "Data": {
                "SoftId": 9988,
                "PackageName": "com.example.app",
                "SoftName": "Example",
                "AdSoft": false,
                "SoftItem": {
                  "IsAd": false,
                  "VersionCode": 310,
                  "VersionName": "3.1.0",
                  "UpdateDescription": "修复若干问题",
                  "DownloadUrl": {
                    "FullFileUrl": "http://cdn.nubia.com/example.apk",
                    "FileSize": 12345678,
                    "FileMd5": "ABCDEF0123456789ABCDEF0123456789"
                  }
                }
              }
            }
        """.trimIndent()

        val release = NubiaProtocol.parsePackageResponse(okJson, "com.example.app")
        assertNotNull(release)
        assertEquals(StoreCatalog.ID_NUBIA, release!!.storeId)
        assertEquals(310L, release.versionCode)
        assertEquals("3.1.0", release.versionName)
        assertEquals(12345678L, release.sizeBytes)
        assertEquals("https://cdn.nubia.com/example.apk", release.downloadUrl)
        assertEquals("abcdef0123456789abcdef0123456789", release.checksum)
        assertEquals("修复若干问题", release.changelog)

        val expectedHash = NubiaProtocol.expectedMd5(release.checksum)
        assertEquals(HashAlgorithm.MD5, expectedHash?.algorithm)
        assertEquals("abcdef0123456789abcdef0123456789", expectedHash?.hex)

        val adJson = okJson.replace("\"AdSoft\": false", "\"AdSoft\": true")
        assertNull(NubiaProtocol.parsePackageResponse(adJson, "com.example.app"))

        val unlistedJson = """{"StateCode": 1, "Data": null}"""
        assertNull(NubiaProtocol.parsePackageResponse(unlistedJson, "com.example.app"))
    }

    @Test
    fun `StoreSystemAppPolicy recognizes Lenovo and Nubia brand families as OEM stores`() {
        assertEquals(StoreCatalog.ID_LENOVO, StoreSystemAppPolicy.deviceOemStoreId("Lenovo", "LENOVO"))
        assertEquals(StoreCatalog.ID_LENOVO, StoreSystemAppPolicy.deviceOemStoreId("motorola", "motorola"))
        assertEquals(StoreCatalog.ID_LENOVO, StoreSystemAppPolicy.deviceOemStoreId("legion", "lenovo"))
        assertEquals(StoreCatalog.ID_NUBIA, StoreSystemAppPolicy.deviceOemStoreId("nubia", "nubia"))
        assertEquals(StoreCatalog.ID_NUBIA, StoreSystemAppPolicy.deviceOemStoreId("ZTE", "ZTE"))
        assertEquals(StoreCatalog.ID_NUBIA, StoreSystemAppPolicy.deviceOemStoreId("redmagic", "nubia"))

        val sysApp = LocalInstalledApp("com.android.calendar", "Calendar", 10L, "1.0", isSystemApp = true)
        assertTrue(StoreSystemAppPolicy.isStoreEligibleForApp(sysApp, StoreCatalog.ID_LENOVO, StoreCatalog.ID_LENOVO))
        assertFalse(StoreSystemAppPolicy.isStoreEligibleForApp(sysApp, StoreCatalog.ID_LENOVO, StoreCatalog.ID_XIAOMI))
        assertTrue(StoreSystemAppPolicy.isStoreEligibleForApp(sysApp, StoreCatalog.ID_NUBIA, StoreCatalog.ID_NUBIA))
        assertFalse(StoreSystemAppPolicy.isStoreEligibleForApp(sysApp, StoreCatalog.ID_NUBIA, StoreCatalog.ID_XIAOMI))
    }
}
