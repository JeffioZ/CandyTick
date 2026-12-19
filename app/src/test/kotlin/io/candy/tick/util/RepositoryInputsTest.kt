package io.candy.tick.util

import io.candy.tick.data.model.ApkAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositoryInputsTest {
    @Test fun parsesSharedRepoLinksAndBareNames() {
        for (text in listOf(
            "owner/repo", " github.com/owner/repo/ ", "https://github.com/owner/repo/releases/tag/v1",
            "https://github.com/owner/repo?tab=readme", "https://github.com/owner/repo#install",
            // 克隆地址：.git 后缀不属于仓库名（带上会向 GitHub 请求 repo.git → 404）
            "https://github.com/owner/repo.git", "github.com/owner/repo.GIT/", "owner/repo.git",
        )) {
            assertEquals(text, "owner" to "repo", UrlParser.parse(text))
        }
        assertNull(UrlParser.parse("https://example.com/owner/repo"))
        assertNull(UrlParser.parse("https://github.com/owner/../releases"))
        assertNull(UrlParser.parse("https://github.com/owner/.git"))
    }

    @Test fun comparesEveryPaddedComponentAndPrerelease() {
        assertTrue(VersionCompare.compare("1.2.0.1", "1.2")!! > 0)
        assertTrue(VersionCompare.compare("1.2", "1.2.0.1")!! < 0)
        assertEquals(0, VersionCompare.compare("1.2", "1.2.0.0"))
        assertTrue(VersionCompare.compare("1.0~rc1", "1.0")!! < 0)
        assertTrue(VersionCompare.compare("1.0-rc.1", "1.0-rc")!! > 0)
        assertTrue(VersionCompare.compare("1.99999999999999999999", "1.99999999999999999998")!! > 0)
        assertNull(VersionCompare.compare("latest", "1.0"))
    }

    @Test fun installedVersionCountsAsUpToDateUnlessRemoteIsNewer() {
        assertTrue(VersionCompare.installedIsUpToDate("1.2", "1.2.0"))
        assertFalse(VersionCompare.installedIsUpToDate("1.3", "1.2"))
        // 不可比视为已追平：宁可不报，不误报
        assertTrue(VersionCompare.installedIsUpToDate("latest", "1.0"))
        // 没有本机版本就无从判断
        assertFalse(VersionCompare.installedIsUpToDate("1.0", null))
        // 前置渠道标签仅在远端 vs 本机匹配时忽略（Obtainium #3610），不改变 compare() 严格语义
        assertEquals(0, VersionCompare.compareInstalled("beta-1.81", "1.81"))
        assertEquals(0, VersionCompare.compareInstalled("beta_1.81", "1.81"))
        assertEquals(0, VersionCompare.compareInstalled("nightly-v2.3.0", "2.3.0"))
        assertTrue(VersionCompare.installedIsUpToDate("beta-1.81", "1.81"))
        assertNull(VersionCompare.compare("beta-1.81", "1.81"))
        assertNull(VersionCompare.compareInstalled("beta-1.81", "1.80"))
        assertNull(VersionCompare.compareInstalled("beta-1.81-rc1", "1.81"))
        assertEquals(-1, VersionCompare.compareInstalled("1.81-beta", "1.81"))
        assertNull(VersionCompare.compareInstalled("beta", "1.81"))
    }

    @Test fun comparesGitDescribeVersionsAndExtractsRollingReleaseVersion() {
        assertTrue(VersionCompare.compare("0.10-126-g376a4c9", "0.10")!! > 0)
        assertTrue(VersionCompare.compare("v0.10", "0.10-126-g376a4c9")!! < 0)
        assertTrue(VersionCompare.compare("0.10-126-g376a4c9", "0.10-100-gabcdef0")!! > 0)
        assertTrue(VersionCompare.compare("0.11", "0.10-126-g376a4c9")!! > 0)
        assertEquals(0, VersionCompare.compare("0.10-126-g376a4c9", "0.10-126-g376a4c9"))
        assertEquals(0, VersionCompare.compare("0.10-126-g376a4c9", "0.10-126-g376a4c9-release"))
        // 同提交数不同 hash：仍不可比
        assertNull(VersionCompare.compare("0.10-126-g376a4c9", "0.10-126-gabcdef0"))
        // 带预发布基线的 git describe
        assertTrue(VersionCompare.compare("1.0-beta.1-12-g376a4c9", "1.0-beta.1")!! > 0)
        assertTrue(VersionCompare.compare("1.0", "1.0-beta.1-12-g376a4c9")!! > 0)

        // 滚动 tag 判定与保守版本提取
        assertTrue(VersionCompare.isRollingTag("beta", prerelease = true))
        assertTrue(VersionCompare.isRollingTag("nightly", prerelease = false))
        assertFalse(VersionCompare.isRollingTag("v0.10", prerelease = false))
        assertFalse(VersionCompare.isRollingTag("initial-release", prerelease = false))

        assertEquals(
            "0.10-126-g376a4c9",
            VersionCompare.resolveComparableVersion("beta", "iDroid beta 0.10-126-g376a4c9"),
        )
        assertEquals(
            "0.10-126-g376a4c9",
            VersionCompare.resolveComparableVersion("beta", "iDroid Beta", listOf("iDroid-0.10-126-g376a4c9-arm64-v8a.apk")),
        )
        assertEquals(
            "0.10-126-g376a4c9",
            VersionCompare.resolveComparableVersion("beta", "iDroid Beta", listOf("iDroid_0.10-126-g376a4c9_arm64-v8a.apk")),
        )
        assertEquals(
            "1.2.3",
            VersionCompare.resolveComparableVersion("nightly", null, listOf("app_v1.2.3_universal.apk")),
        )
        assertNull(VersionCompare.resolveComparableVersion("v0.10", "iDroid 0.10"))
        assertNull(VersionCompare.resolveComparableVersion("nightly", "Nightly 2026-12-18 (Fix #1234)"))
        assertNull(VersionCompare.resolveComparableVersion("beta", "Android 16 support"))

        // 同基线不同 Git 哈希提取（供 Compare API 裁决）
        assertEquals("4c51e23" to "7e5b766", VersionCompare.comparableCommitHashes("26.12.4c51e23", "26.12.7e5b766"))
        assertEquals("376a4c9" to "abcdef0", VersionCompare.comparableCommitHashes("0.10-126-g376a4c9", "0.10-126-gabcdef0"))
        assertNull(VersionCompare.comparableCommitHashes("26.12.4c51e23", "26.09"))
        assertNull(VersionCompare.comparableCommitHashes("26.12.4c51e23", "26.12.4c51e23"))
        assertNull(VersionCompare.comparableCommitHashes("26.12.20261218", "26.12.20261217"))
        assertNull(VersionCompare.comparableCommitHashes("latest", "1.0"))

        // 列表「已安装」匹配：远端 tag 无 +build 时兼容本机 +build 元数据；远端自带 +build 时仍严格区分
        assertTrue(VersionCompare.matchesTag("v1.4.0", "1.4.0+816b4a3"))
        assertTrue(VersionCompare.matchesTag("v1.4.0+816b4a3", "1.4.0+816b4a3"))
        assertFalse(VersionCompare.matchesTag("v1.4.0+aaa", "1.4.0+bbb"))
        assertFalse(VersionCompare.matchesTag("v1.4.0", "1.4.0-beta.2"))
    }

    @Test fun prefersExactDeviceArchitectureWithoutPartialAliasMatches() {
        val files = listOf("wallet-arm64.apk", "client-x86_64.apk", "client-x86.apk", "client-universal.apks")
            .map { ApkAsset(it, "") }
        assertEquals(files[2], ApkPicker.pick(files, listOf("x86")).first)
        assertEquals(files[3], ApkPicker.pick(files, listOf("armeabi-v7a")).first)
        assertEquals(files[1], ApkPicker.pick(files, listOf("x86_64", "x86")).first)
        assertNull(ApkPicker.pick(files.take(2), listOf("x86")).first)
    }
}
