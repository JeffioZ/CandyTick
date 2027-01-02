package io.candy.tick.inspect

import io.candy.tick.inspect.engine.AlignmentDelta
import io.candy.tick.inspect.engine.PreInstallDiffEngine
import io.candy.tick.inspect.engine.PreInstallRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreInstallDiffEngineTest {

    private fun sampleDetail(
        versionName: String = "1.0.0",
        sizeBytes: Long = 20L * 1024 * 1024,
        abi: Int = AbiCode.ARMV8,
        targetSdk: Int = 35,
        permissions: List<PermissionItem> = emptyList(),
        nativeLibs: List<NativeLibItem> = emptyList(),
        services: List<ComponentItem> = emptyList(),
    ): AppDetailData = AppDetailData(
        packageName = "com.example.demo",
        label = "Demo",
        versionName = versionName,
        versionCode = 1L,
        abi = abi,
        targetSdk = targetSdk,
        minSdk = 29,
        compileSdk = 35,
        packageSizeBytes = sizeBytes,
        firstInstallTime = 0L,
        lastUpdateTime = 0L,
        isExternalApk = false,
        sourceDir = null,
        splitSourceDirs = emptyList(),
        installSource = null,
        features = emptyList(),
        appProperties = emptyList(),
        localeResources = emptyList(),
        nativeLibsByDir = if (nativeLibs.isEmpty()) emptyMap() else mapOf("arm64-v8a" to nativeLibs),
        services = services,
        activities = emptyList(),
        receivers = emptyList(),
        providers = emptyList(),
        permissions = permissions,
        metadata = emptyList(),
        staticLibs = emptyList(),
        signatures = emptyList(),
        launchActivities = emptyList(),
    )

    private fun elfLib(name: String, aligned16Kb: Boolean, rule: RuleEntity? = null): NativeLibItem =
        NativeLibItem(
            name = name,
            abiDir = "arm64-v8a",
            sizeBytes = 1024L,
            sourcePath = "",
            apkFileName = "base.apk",
            elfInfo = ElfInfo(
                isElf = true,
                is64Bit = true,
                minPageSize = if (aligned16Kb) 16_384L else 4_096L,
                zipAlignment = 16_384L,
            ),
            rule = rule,
        )

    @Test
    fun `compare detects newly added sensitive permissions and third-party SDK as CAUTION`() {
        val adRule = RuleEntity(
            id = 42,
            name = "libpangle.so",
            label = "穿山甲广告 SDK",
            labelEn = "Pangle Ads SDK",
            type = RuleType.NATIVE,
            iconIndex = 0,
            isRegexRule = false,
            regexName = null,
            priority = 0,
        )
        val installed = sampleDetail(
            versionName = "4.18.2",
            sizeBytes = 64L * 1024 * 1024,
            permissions = listOf(PermissionItem("android.permission.INTERNET", true, "normal")),
            nativeLibs = listOf(elfLib("libcore.so", aligned16Kb = true)),
        )
        val candidate = sampleDetail(
            versionName = "4.20.0",
            sizeBytes = 82L * 1024 * 1024,
            permissions = listOf(
                PermissionItem("android.permission.INTERNET", true, "normal"),
                PermissionItem("android.permission.ACCESS_FINE_LOCATION", false, "dangerous"),
                PermissionItem("android.permission.QUERY_ALL_PACKAGES", false, "normal"),
            ),
            nativeLibs = listOf(
                elfLib("libcore.so", aligned16Kb = true),
                elfLib("libpangle.so", aligned16Kb = true, rule = adRule),
            ),
        )

        val report = PreInstallDiffEngine.compare(installed, candidate)
        assertEquals(PreInstallRisk.CAUTION, report.risk)
        assertEquals(2, report.addedSensitivePermissions.size)
        assertEquals(1, report.addedSdks.size)
        assertEquals("穿山甲广告 SDK", report.addedSdks.single().label)
        assertEquals(18L * 1024 * 1024, report.sizeDeltaBytes)
        assertEquals(AlignmentDelta.ALIGNED, report.alignmentDelta)
        assertFalse(report.abiDowngradedTo32Bit)
    }

    @Test
    fun `compare detects clean update gaining 16KB alignment as CLEAN`() {
        val installed = sampleDetail(
            sizeBytes = 20L * 1024 * 1024,
            nativeLibs = listOf(elfLib("libcore.so", aligned16Kb = false)),
        )
        val candidate = sampleDetail(
            sizeBytes = 19L * 1024 * 1024,
            nativeLibs = listOf(elfLib("libcore.so", aligned16Kb = true)),
        )
        val report = PreInstallDiffEngine.compare(installed, candidate)
        assertEquals(PreInstallRisk.CLEAN, report.risk)
        assertEquals(AlignmentDelta.ADDED, report.alignmentDelta)
        assertTrue(report.addedSensitivePermissions.isEmpty())
        assertTrue(report.addedSdks.isEmpty())
    }

    @Test
    fun `compare flags 16KB regression and 64-to-32-bit downgrade as CAUTION`() {
        val installed = sampleDetail(
            abi = AbiCode.ARMV8,
            nativeLibs = listOf(elfLib("libcore.so", aligned16Kb = true)),
        )
        val candidate = sampleDetail(
            abi = AbiCode.ARMV7,
            nativeLibs = listOf(elfLib("libcore.so", aligned16Kb = false)),
        )
        val report = PreInstallDiffEngine.compare(installed, candidate)
        assertEquals(PreInstallRisk.CAUTION, report.risk)
        assertTrue(report.abiDowngradedTo32Bit)
        assertEquals(AlignmentDelta.LOST, report.alignmentDelta)
    }

    @Test
    fun `inspectFirstInstall classifies clean, notice, and high-impact caution`() {
        val clean = sampleDetail(
            sizeBytes = 6L * 1024 * 1024,
            abi = AbiCode.ARMV8,
            nativeLibs = listOf(elfLib("libcore.so", aligned16Kb = true)),
        )
        val cleanReport = PreInstallDiffEngine.inspectFirstInstall(clean)
        assertTrue(cleanReport.isFirstInstall)
        assertEquals(PreInstallRisk.CLEAN, cleanReport.risk)
        assertEquals(AlignmentDelta.ALIGNED, cleanReport.alignmentDelta)

        val notice = sampleDetail(
            permissions = listOf(
                PermissionItem(name = "android.permission.CAMERA", granted = false, protectionLevel = "dangerous"),
            ),
            nativeLibs = listOf(elfLib("libcore.so", aligned16Kb = true)),
        )
        val noticeReport = PreInstallDiffEngine.inspectFirstInstall(notice)
        assertEquals(PreInstallRisk.NOTICE, noticeReport.risk)
        assertEquals(1, noticeReport.addedSensitivePermissions.size)

        val caution = sampleDetail(
            permissions = listOf(
                PermissionItem(name = "android.permission.REQUEST_INSTALL_PACKAGES", granted = false, protectionLevel = "signature"),
            ),
            nativeLibs = listOf(elfLib("libcore.so", aligned16Kb = true)),
        )
        val cautionReport = PreInstallDiffEngine.inspectFirstInstall(caution)
        assertEquals(PreInstallRisk.CAUTION, cautionReport.risk)
    }
}
