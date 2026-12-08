package io.candy.tick.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationsLogicTest {

    @Test
    fun formatPreviewLineJoinsTitleAndVersionCleanly() {
        assertEquals("CandyTick · v1.0.0", Notifications.formatPreviewLine(" CandyTick ", " v1.0.0 "))
        assertEquals("CandyTick", Notifications.formatPreviewLine("CandyTick", null))
        assertEquals("CandyTick", Notifications.formatPreviewLine("CandyTick", "   "))
    }

    @Test
    fun summaryCancelsWhenRemainingDropsToOneOrZero() {
        assertEquals(
            Notifications.SummaryAction.Cancel,
            Notifications.planRepoSummaryAction(
                remainingCount = 1,
                previewLines = listOf("RepoA · v1.0"),
                existingSummaryCount = 2,
                existingSummaryLines = listOf("RepoA · v1.0", "RepoB · v2.0"),
            ),
        )
        assertEquals(
            Notifications.SummaryAction.Cancel,
            Notifications.planRepoSummaryAction(
                remainingCount = 0,
                previewLines = emptyList(),
                existingSummaryCount = 2,
                existingSummaryLines = listOf("RepoA · v1.0", "RepoB · v2.0"),
            ),
        )
        assertEquals(
            Notifications.SummaryAction.Keep,
            Notifications.planRepoSummaryAction(
                remainingCount = 1,
                previewLines = listOf("RepoA · v1.0"),
                existingSummaryCount = null,
                existingSummaryLines = null,
            ),
        )
    }

    @Test
    fun summaryPostsAndCapsPreviewLinesAtFive() {
        val lines = (1..7).map { "Repo$it · v$it.0" }
        assertEquals(
            Notifications.SummaryAction.Post(count = 7, lines = lines.take(5)),
            Notifications.planRepoSummaryAction(
                remainingCount = 7,
                previewLines = lines,
                existingSummaryCount = null,
                existingSummaryLines = null,
            ),
        )
    }

    @Test
    fun summaryKeepsWhenCountAndLinesUnchanged() {
        val lines = listOf("RepoA · v1.0", "RepoB · v2.0")
        assertEquals(
            Notifications.SummaryAction.Keep,
            Notifications.planRepoSummaryAction(
                remainingCount = 2,
                previewLines = lines,
                existingSummaryCount = 2,
                existingSummaryLines = lines,
            ),
        )
    }

    @Test
    fun summaryUpdatesWhenCountUnchangedButLinesChanged() {
        assertEquals(
            Notifications.SummaryAction.Post(count = 2, lines = listOf("RepoA · v1.1", "RepoC · v3.0")),
            Notifications.planRepoSummaryAction(
                remainingCount = 2,
                previewLines = listOf("RepoA · v1.1", "RepoC · v3.0"),
                existingSummaryCount = 2,
                existingSummaryLines = listOf("RepoA · v1.0", "RepoB · v2.0"),
            ),
        )
    }

    @Test
    fun summarySortsPreviewLinesDeterministicallyAcrossOrderChanges() {
        assertEquals(
            Notifications.SummaryAction.Keep,
            Notifications.planRepoSummaryAction(
                remainingCount = 2,
                previewLines = listOf("RepoB · v2.0", "RepoA · v1.0"),
                existingSummaryCount = 2,
                existingSummaryLines = listOf("RepoA · v1.0", "RepoB · v2.0"),
            ),
        )
    }
}
