package io.candy.tick.data.store

import io.candy.tick.data.download.SignatureVerdict
import io.candy.tick.data.model.StoreAppChecks
import io.candy.tick.data.model.StoreAppUpdate
import io.candy.tick.data.model.StorePreferences
import io.candy.tick.data.model.StoreReleaseInfo
import io.candy.tick.data.model.StoreSignatureRecord
import io.candy.tick.data.model.StoreSourceCheck
import io.candy.tick.data.model.StoreState
import io.candy.tick.data.store.fdroid.FdroidProtocol
import io.candy.tick.data.store.samsung.SamsungProtocol
import io.candy.tick.data.store.xiaomi.XiaomiProtocol
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreCatalogTest {

    private fun release(
        storeId: String,
        versionCode: Long,
        versionName: String = "$versionCode.0",
        checksum: String = "",
    ) = StoreReleaseInfo(
        storeId = storeId,
        versionCode = versionCode,
        versionName = versionName,
        checksum = checksum,
    )

    private fun sampleUpdate(
        candidates: List<StoreReleaseInfo>,
        installedVersionCode: Long = 10L,
        isSystemApp: Boolean = false,
        cert: String = "a".repeat(64),
    ) = StoreAppUpdate(
        packageName = "com.example.app",
        displayName = "Example",
        installedVersionCode = installedVersionCode,
        installedVersionName = "1.0",
        isSystemApp = isSystemApp,
        installedCertSha256 = cert,
        candidates = candidates,
        checkedAt = Instant.EPOCH,
    )

    @Test
    fun `eligibleCandidates filters excluded, system apps, disabled stores, and non-newer versions`() {
        val update = sampleUpdate(
            candidates = listOf(
                release(StoreCatalog.ID_TENCENT, 10L), // not newer
                release(StoreCatalog.ID_COOLAPK, 20L), // disabled
                release(StoreCatalog.ID_WANDOUJIA, 20L), // eligible
            ),
        )
        val prefs = StorePreferences(
            enabled = true,
            enabledStores = listOf(StoreCatalog.ID_TENCENT, StoreCatalog.ID_WANDOUJIA),
            includeSystemApps = false,
        )

        val eligible = StoreCatalog.eligibleCandidates(update, prefs)
        assertEquals(listOf(StoreCatalog.ID_WANDOUJIA), eligible.map { it.storeId })

        val excludedPrefs = prefs.copy(excludedPackages = setOf("com.example.app"))
        assertTrue(StoreCatalog.eligibleCandidates(update, excludedPrefs).isEmpty())

        val sysUpdate = sampleUpdate(
            candidates = listOf(release(StoreCatalog.ID_WANDOUJIA, 20L)),
            isSystemApp = true,
        )
        assertTrue(StoreCatalog.eligibleCandidates(sysUpdate, prefs).isEmpty())
    }

    @Test
    fun `selectBestCandidate excludes incompatible signer, honors pin, and ranks by version then signer then priority`() {
        val c1 = release(StoreCatalog.ID_TENCENT, 20L)
        val c2 = release(StoreCatalog.ID_WANDOUJIA, 20L)
        val c3 = release(StoreCatalog.ID_COOLAPK, 25L)
        val order = listOf(StoreCatalog.ID_TENCENT, StoreCatalog.ID_WANDOUJIA, StoreCatalog.ID_COOLAPK)

        // Highest version wins unless signer is incompatible
        val bestHigh = StoreCatalog.selectBestCandidate(
            candidates = listOf(c1, c2, c3),
            enabledOrder = order,
            verdictOf = { if (it == StoreCatalog.ID_COOLAPK) SignatureVerdict.DIFFERENT else SignatureVerdict.UNKNOWN },
        )
        assertEquals(StoreCatalog.ID_TENCENT, bestHigh?.storeId)

        // Same version: MATCH signer beats earlier store priority
        val bestMatch = StoreCatalog.selectBestCandidate(
            candidates = listOf(c1, c2),
            enabledOrder = order,
            verdictOf = { if (it == StoreCatalog.ID_WANDOUJIA) SignatureVerdict.MATCH else SignatureVerdict.UNKNOWN },
        )
        assertEquals(StoreCatalog.ID_WANDOUJIA, bestMatch?.storeId)

        // Pinned source wins even over higher version if compatible
        val bestPinned = StoreCatalog.selectBestCandidate(
            candidates = listOf(c1, c3),
            enabledOrder = order,
            pinnedStoreId = StoreCatalog.ID_TENCENT,
            verdictOf = { SignatureVerdict.MATCH },
        )
        assertEquals(StoreCatalog.ID_TENCENT, bestPinned?.storeId)

        // All incompatible -> null
        assertNull(
            StoreCatalog.selectBestCandidate(
                candidates = listOf(c1),
                enabledOrder = order,
                verdictOf = { SignatureVerdict.DIFFERENT },
            ),
        )
    }

    @Test
    fun `actionableCandidate and confirmedCandidate respect skipped versions and sourceChecks`() {
        val cert = "a".repeat(64)
        val md5 = "b".repeat(32)
        val c = release(StoreCatalog.ID_WANDOUJIA, 20L, checksum = md5)
        val update = sampleUpdate(candidates = listOf(c), cert = cert)
        val prefs = StorePreferences(
            enabled = true,
            enabledStores = listOf(StoreCatalog.ID_WANDOUJIA),
            skippedVersions = mapOf("com.example.app" to 20L),
        )

        // Skipped version is hidden by default, visible with includeSkipped = true
        assertNull(StoreCatalog.actionableCandidate(update, prefs, emptyMap()))
        assertEquals(
            StoreCatalog.ID_WANDOUJIA,
            StoreCatalog.actionableCandidate(update, prefs, emptyMap(), includeSkipped = true)?.storeId,
        )

        // Confirmed candidate requires matching StoreSourceCheck
        val activePrefs = prefs.copy(skippedVersions = emptyMap())
        val unconfirmedState = StoreState()
        assertNull(StoreCatalog.confirmedCandidate(update, activePrefs, unconfirmedState))

        val confirmedState = StoreState(
            sourceChecks = mapOf(
                "com.example.app" to StoreAppChecks(
                    installedVersionCode = 10L,
                    installedCertSha256 = cert,
                    sources = mapOf(
                        StoreCatalog.ID_WANDOUJIA to StoreSourceCheck(
                            confirmedAt = Instant.EPOCH,
                            versionCode = 20L,
                            pending = false,
                        ),
                    ),
                ),
            ),
        )
        assertEquals(
            StoreCatalog.ID_WANDOUJIA,
            StoreCatalog.confirmedCandidate(update, activePrefs, confirmedState)?.storeId,
        )

        // Signature mismatch record filters out candidate
        val mismatchState = confirmedState.copy(
            signatures = mapOf(
                "com.example.app|${StoreCatalog.ID_WANDOUJIA}" to StoreSignatureRecord(
                    verdict = "DIFFERENT",
                    localCertSha256 = cert,
                    versionCode = 20L,
                    checksum = md5,
                ),
            ),
        )
        assertNull(StoreCatalog.confirmedCandidate(update, activePrefs, mismatchState))
    }

    @Test
    fun `sortByDefaultPriority places device OEM store first and preserves catalog order`() {
        val sorted = StoreCatalog.sortByDefaultPriority(
            storeIds = listOf(StoreCatalog.ID_FDROID, StoreCatalog.ID_TENCENT, StoreCatalog.ID_OPPO, StoreCatalog.ID_XIAOMI),
            deviceOemStoreId = StoreCatalog.ID_OPPO,
        )
        assertEquals(
            listOf(StoreCatalog.ID_OPPO, StoreCatalog.ID_XIAOMI, StoreCatalog.ID_TENCENT, StoreCatalog.ID_FDROID),
            sorted,
        )
    }

    @Test
    fun `matchesArtifactChecksum enforces strict matching for index stores`() {
        val sha = "1".repeat(64)
        val fdroidRel = release(StoreCatalog.ID_FDROID, 20L, checksum = sha)
        val tencentRel = release(StoreCatalog.ID_TENCENT, 20L, checksum = sha)

        assertTrue(fdroidRel.matchesArtifactChecksum(sha.uppercase()))
        assertFalse(fdroidRel.matchesArtifactChecksum("2".repeat(64)))
        assertFalse(fdroidRel.matchesArtifactChecksum(""))
        assertTrue(tencentRel.matchesArtifactChecksum(""))
    }

    @Test
    fun `FdroidProtocol prefers higher-priority ABI on equal versionCode regardless of JSON order`() {
        val sha32 = "a".repeat(64)
        val sha64 = "b".repeat(64)
        val pkgJson = """
            {
              "versions": {
                "v32": {
                  "manifest": { "versionCode": 200, "versionName": "2.0", "nativecode": ["armeabi-v7a"] },
                  "file": { "name": "/app-32.apk", "sha256": "$sha32", "size": 1000 }
                },
                "v64": {
                  "manifest": { "versionCode": 200, "versionName": "2.0", "nativecode": ["arm64-v8a"] },
                  "file": { "name": "/app-64.apk", "sha256": "$sha64", "size": 1200 }
                }
              }
            }
        """.trimIndent()

        val best = FdroidProtocol.parseBestVersion(
            packageJson = pkgJson,
            storeId = StoreCatalog.ID_FDROID,
            repoBase = "https://f-droid.org/repo",
            installedVersionCode = 100L,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            sdkInt = 35,
        )
        assertNotNull(best)
        assertEquals(sha64, best?.checksum)
        assertTrue(best?.downloadUrl?.endsWith("/app-64.apk") == true)
    }

    @Test
    fun `XiaomiProtocol ignores non-hex 32-char and 64-char hash placeholders`() {
        val json = """
            {
              "host": "https://cdn.example.com",
              "apk": "app.apk",
              "apkHash": "not-a-valid-hex-md5-placeholder!",
              "apkSize": 1024
            }
        """.trimIndent()
        val spec = XiaomiProtocol.parseDownloadSpec(json)
        assertNotNull(spec)
        assertNull(spec?.expectedHash)
    }

    @Test
    fun `SamsungProtocol decodes supplementary-plane emoji XML entities in changelogs`() {
        val xml = """
            <SamsungProtocol>
              <response returnCode="0">
                <list>
                  <value name="GUID">com.example.emoji</value>
                  <value name="productID">12345</value>
                  <value name="versionCode">20</value>
                  <value name="version">2.0</value>
                  <value name="contentSize">2048</value>
                  <value name="updateDescription">Launch &#128640; update</value>
                </list>
              </response>
            </SamsungProtocol>
        """.trimIndent()
        val installed = mapOf(
            "com.example.emoji" to LocalInstalledApp("com.example.emoji", "Emoji", 10L, "1.0", false),
        )
        val parsed = SamsungProtocol.parseUpdateResponse(xml, installed)
        val entry = parsed["com.example.emoji"]
        assertNotNull(entry)
        assertEquals("Launch 🚀 update", entry?.release?.changelog)
    }

    @Test
    fun `StoreHttp noRedirectClient disables redirects and strips inherited network interceptors`() {
        val base = okhttp3.OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .addNetworkInterceptor { chain -> chain.proceed(chain.request()) }
            .build()
        val probe = StoreHttp.noRedirectClient(base)
        assertFalse(probe.followRedirects)
        assertFalse(probe.followSslRedirects)
        assertTrue(probe.networkInterceptors.isEmpty())
    }
}
