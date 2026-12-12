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
