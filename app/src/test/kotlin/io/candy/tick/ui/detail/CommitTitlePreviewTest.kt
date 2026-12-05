package io.candy.tick.ui.detail

import io.candy.tick.data.model.CommitRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommitTitlePreviewTest {
    @Test fun preservesFirstLineIncludingAnExactlyFullTitle() {
        assertEquals("", commitTitlePreview("\nbody"))
        assertEquals("修复", commitTitlePreview("修复\r\n正文"))
        assertEquals("fix", commitTitlePreview("fix\rbody"))
        val full = "a".repeat(512)
        assertEquals(full, commitTitlePreview(full))
        assertEquals(full, commitTitlePreview(full + "\nbody"))
    }

    @Test fun longTitleHasABoundedPreviewAndAnExplicitEllipsis() {
        assertEquals("a".repeat(511) + "…", commitTitlePreview("a".repeat(40_000)))
    }

    @Test fun cutsOnlyBetweenCompleteGraphemes() {
        for ((width, cluster) in listOf(510 to "😀", 510 to "e\u0301", 509 to "🇨🇳", 507 to "👩🏽‍💻")) {
            val prefix = "x".repeat(width)
            assertEquals(prefix + "…", commitTitlePreview(prefix + cluster + " follow-up"))
        }
        val exact = "a".repeat(509) + "😀"
        assertEquals(exact + "…", commitTitlePreview(exact + " even longer"))
    }

    @Test fun extractsCommitBodyAfterFirstLineBreak() {
        assertNull(commitBodyPreview("single line commit"))
        assertNull(commitBodyPreview("title only\n   \n\t"))
        assertEquals("detail line 1\ndetail line 2", commitBodyPreview("title\n\ndetail line 1\ndetail line 2\n"))
        assertEquals("正文", commitBodyPreview("标题\r\n\r\n正文"))
    }

    @Test fun groupsConsecutiveCommitsByLocalDateWithPositions() {
        val zone = ZoneOffset.UTC
        val commits = listOf(
            CommitRecord("1", "c1", "a", Instant.parse("2026-12-05T15:00:00Z")),
            CommitRecord("2", "c2", "a", Instant.parse("2026-12-05T10:00:00Z")),
            CommitRecord("3", "c3", "a", Instant.parse("2026-12-05T02:00:00Z")),
            CommitRecord("4", "c4", "a", Instant.parse("2026-12-03T12:00:00Z")),
            CommitRecord("5", "c5", "a", null),
        )
        val entries = buildGroupedCommitEntries(commits, zone)
        assertEquals(
            listOf(
                CommitListEntry.DateHeader(LocalDate.of(2026, 12, 5), isFirstGroup = true),
                CommitListEntry.CommitItem(commits[0], CommitRowPosition.FIRST),
                CommitListEntry.CommitItem(commits[1], CommitRowPosition.MIDDLE),
                CommitListEntry.CommitItem(commits[2], CommitRowPosition.LAST),
                CommitListEntry.DateHeader(LocalDate.of(2026, 12, 3), isFirstGroup = false),
                CommitListEntry.CommitItem(commits[3], CommitRowPosition.SINGLE),
                CommitListEntry.DateHeader(null, isFirstGroup = false),
                CommitListEntry.CommitItem(commits[4], CommitRowPosition.SINGLE),
            ),
            entries,
        )
    }
}
