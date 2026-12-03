package io.candy.tick.data

import io.candy.tick.data.model.ReleaseRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfUpdateReleasePickTest {

    @Test
    fun pickLatestReleasePrefersHighestVersionAcrossPrereleaseAndStable() {
        val rBeta3 = ReleaseRecord(tagName = "v0.9.0-beta.3", name = null, publishedAt = null, prerelease = true)
        val rStablePatch = ReleaseRecord(tagName = "v0.8.1", name = null, publishedAt = null, prerelease = false)
        val rStable090 = ReleaseRecord(tagName = "v0.9.0", name = null, publishedAt = null, prerelease = false)

        // 旧分支补丁晚于新测试版发布时，仍应选出版本号更高的测试版
        val pickedBeta = GitHubApi.pickLatestRelease(listOf(rStablePatch, rBeta3))
        assertNotNull(pickedBeta)
        assertEquals("v0.9.0-beta.3", pickedBeta?.tagName)
        assertTrue(pickedBeta?.prerelease == true)

        // 同主版本正式版高于测试版
        val pickedStable = GitHubApi.pickLatestRelease(listOf(rBeta3, rStable090))
        assertEquals("v0.9.0", pickedStable?.tagName)
        assertFalse(pickedStable?.prerelease == true)

        assertNull(GitHubApi.pickLatestRelease(emptyList()))
    }
}
