package io.candy.tick.data.translation

import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.PermissionItem
import io.candy.tick.inspect.engine.AlignmentDelta
import io.candy.tick.inspect.engine.PreInstallDiffReport
import io.candy.tick.inspect.engine.PreInstallRisk
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseSummaryEngineTest {

    private fun rel(tag: String, body: String = "Changes in $tag", draft: Boolean = false) = ReleaseRecord(
        tagName = tag,
        name = tag,
        publishedAt = Instant.parse("2026-01-01T00:00:00Z"),
        body = body,
        prerelease = false,
        draft = draft,
    )

    @Test
    fun `selectSpan picks all releases newer than installed version`() {
        val releases = listOf(rel("v1.7.2"), rel("v1.7.0"), rel("v1.6.0"), rel("v1.4.0"), rel("v1.3.0"))
        val span = ReleaseSummaryEngine.selectSpan(releases, localVersion = "1.4.0")
        assertNotNull(span)
        assertTrue(span!!.isUpdateSpan)
        assertEquals("1.4.0", span.fromVersion)
        assertEquals("v1.7.2", span.toVersion)
        assertEquals(listOf("v1.7.2", "v1.7.0", "v1.6.0"), span.releases.map { it.tagName })
        assertFalse(span.truncated)
    }

    @Test
    fun `selectSpan marks truncated when more than 8 newer releases exist`() {
        val releases = (10 downTo 1).map { rel("v1.$it.0") } + rel("v1.0.0")
        val span = ReleaseSummaryEngine.selectSpan(releases, localVersion = "1.0.0")
        assertNotNull(span)
        assertTrue(span!!.isUpdateSpan)
        assertTrue(span.truncated)
        assertEquals(8, span.releases.size)
        assertEquals("1.0.0", span.fromVersion)
        assertEquals("v1.10.0", span.toVersion)
    }

    @Test
    fun `selectSpan falls back to recent releases when already up to date`() {
        val releases = listOf(rel("v2.0.0"), rel("v1.9.0"), rel("v1.8.0"))
        val span = ReleaseSummaryEngine.selectSpan(releases, localVersion = "2.0.0")
        assertNotNull(span)
        assertFalse(span!!.isUpdateSpan)
        assertEquals("v1.8.0", span.fromVersion)
        assertEquals("v2.0.0", span.toVersion)
        assertEquals(3, span.releases.size)
    }

    @Test
    fun `selectSpan returns null when fewer than 2 visible releases`() {
        assertNull(ReleaseSummaryEngine.selectSpan(listOf(rel("v1.0.0")), localVersion = null))
        assertNull(ReleaseSummaryEngine.selectSpan(listOf(rel("v1.0.0"), rel("v1.1.0", draft = true)), localVersion = null))
    }

    @Test
    fun `parseResponse handles fenced JSON with apkCrossCheck`() {
        val raw = """
            ```json
            {
              "breaking": ["v1.6.0 changed pairing key format"],
              "features": ["Folder transfer support", "16KB page alignment"],
              "fixes": ["Fix LAN discovery after resume"],
              "apkCrossCheck": {
                "status": "consistent",
                "detail": "NEARBY_WIFI_DEVICES aligns with LAN discovery changes."
              }
            }
            ```
        """.trimIndent()
        val report = ReleaseSummaryEngine.parseResponse(raw, expectApkCheck = true)
        assertEquals(1, report.breaking.size)
        assertEquals(2, report.features.size)
        assertEquals(1, report.fixes.size)
        assertNotNull(report.apkCrossCheck)
        assertEquals(ApkCrossCheckStatus.CONSISTENT, report.apkCrossCheck!!.status)
    }

    @Test
    fun `buildUserPrompt includes APK static facts when cross-check enabled`() {
        val span = ReleaseSummaryEngine.selectSpan(listOf(rel("v1.7.0"), rel("v1.6.0")), null)!!
        val diff = PreInstallDiffReport(
            isFirstInstall = false,
            installedVersionName = "1.6.0",
            candidateVersionName = "1.7.0",
            installedSizeBytes = 10L * 1024 * 1024,
            candidateSizeBytes = 12L * 1024 * 1024,
            sizeDeltaBytes = 2L * 1024 * 1024,
            installedAbi = AbiCode.ARMV8,
            candidateAbi = AbiCode.ARMV8,
            abiDowngradedTo32Bit = false,
            alignmentDelta = AlignmentDelta.ADDED,
            installedTargetSdk = 35,
            candidateTargetSdk = 36,
            addedSensitivePermissions = listOf(
                PermissionItem(name = "android.permission.NEARBY_WIFI_DEVICES", granted = false, protectionLevel = "dangerous"),
            ),
            removedSensitivePermissions = emptyList(),
            addedSdks = emptyList(),
            removedSdks = emptyList(),
            addedNativeLibCount = 0,
            removedNativeLibCount = 0,
            risk = PreInstallRisk.CAUTION,
        )
        val prompt = ReleaseSummaryEngine.buildUserPrompt("localsend/localsend", span, diff)
        assertTrue(prompt.contains("NEARBY_WIFI_DEVICES"))
        assertTrue(prompt.contains("ADDED"))
    }
}
