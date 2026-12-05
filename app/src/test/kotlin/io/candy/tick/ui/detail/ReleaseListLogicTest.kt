package io.candy.tick.ui.detail

import io.candy.tick.data.model.ReleaseRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseListLogicTest {
    @Test fun latestStableSkipsPrereleasesAndDrafts() {
        val releases = listOf(
            ReleaseRecord(tagName = "v1.1.0-draft", name = null, publishedAt = null, draft = true),
            ReleaseRecord(tagName = "v1.1.0-beta.1", name = null, publishedAt = null, prerelease = true),
            ReleaseRecord(tagName = "v1.0.2", name = "Stable", publishedAt = null),
            ReleaseRecord(tagName = "v1.0.1", name = null, publishedAt = null),
        )
        assertEquals("v1.0.2", latestStableReleaseTag(releases))
    }

    @Test fun latestStableReturnsNullWhenOnlyPrereleasesExist() {
        val releases = listOf(
            ReleaseRecord(tagName = "v0.1.0-alpha.2", name = null, publishedAt = null, prerelease = true),
            ReleaseRecord(tagName = "v0.1.0-alpha.1", name = null, publishedAt = null, prerelease = true),
        )
        assertNull(latestStableReleaseTag(releases))
        assertNull(latestStableReleaseTag(emptyList()))
    }
}
