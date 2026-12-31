package io.candy.tick.inspect

import io.candy.tick.inspect.engine.ChartRuleEvaluator
import io.candy.tick.inspect.engine.ElfAnalyzer
import io.candy.tick.inspect.engine.androidVersionNameForApi
import io.candy.tick.inspect.engine.formatBytes
import io.candy.tick.inspect.rules.AtomicFilePairPublisher
import io.candy.tick.inspect.rules.ChartRuleCondition
import io.candy.tick.inspect.rules.ChartRuleValue
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectBugFixRegressionTest {

    @Test
    fun `ElfAnalyzer treats PT_LOAD p_align == 1 as unaligned and ElfInfo formats exact KB multiples`() {
        val elf = ByteArray(128)
        elf[0] = 0x7F; elf[1] = 'E'.code.toByte(); elf[2] = 'L'.code.toByte(); elf[3] = 'F'.code.toByte()
        elf[4] = 2 // ELFCLASS64
        elf[5] = 1 // ELFDATA2LSB
        val bb = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN)
        bb.putShort(18, 183) // EM_AARCH64
        bb.putLong(32, 64L)  // e_phoff
        bb.putShort(54, 56)  // e_phentsize
        bb.putShort(56, 1)   // e_phnum
        bb.putInt(64, 1)     // PT_LOAD
        bb.putLong(64 + 48, 1L) // p_align == 1 (unaligned)

        val info = ElfAnalyzer.parseElfBytes(elf)
        assertTrue(info.isElf)
        assertTrue(info.is64Bit)
        assertFalse(info.isElf16KbAligned)
        assertEquals(-1L, info.minPageSize)

        assertEquals("8 KB", ElfInfo(isElf = true, is64Bit = true, minPageSize = 8_192L).pageSizeLabel)
        assertEquals("32 KB", ElfInfo(isElf = true, is64Bit = true, minPageSize = 32_768L).pageSizeLabel)
    }

    @Test
    fun `ChartRuleEvaluator does not invert depth-exceeded not() condition into true`() {
        // Build a deeply nested NOT chain exceeding MAX_CONDITION_DEPTH (32)
        var cond = ChartRuleCondition(
            evidence = "archive_entry",
            operator = "contains_any",
            value = ChartRuleValue(strings = listOf("missing.so")),
        )
        repeat(35) {
            cond = ChartRuleCondition(not = cond)
        }
        val def = io.candy.tick.inspect.rules.ChartRuleDefinition(
            id = "test.deep-not",
            revision = 1,
            releaseChannel = "stable",
            title = io.candy.tick.inspect.rules.ChartLocalizedText(mapOf("en" to "DeepNot")),
            details = io.candy.tick.inspect.rules.ChartRuleDetails(
                description = io.candy.tick.inspect.rules.ChartLocalizedText(mapOf("en" to "desc")),
            ),
            calculation = io.candy.tick.inspect.rules.ChartRuleCalculation(
                kind = "predicate",
                predicate = io.candy.tick.inspect.rules.ChartRulePredicate(
                    matchedTitle = io.candy.tick.inspect.rules.ChartLocalizedText(mapOf("en" to "Matched")),
                    condition = cond,
                ),
            ),
        )
        val signals = io.candy.tick.inspect.engine.ChartEvalSignals(
            targetSdk = 35,
            nativeLibNames = emptySet(),
            archiveEntries = emptySet(),
            manifestSignals = io.candy.tick.inspect.engine.ManifestSignals(),
            requestedPermissions = emptySet(),
            hasAdaptiveIcon = true,
        )
        val badges = ChartRuleEvaluator.evaluateCore(
            definitions = listOf(def),
            signals = signals,
            dexReady = true,
            language = "en",
        )
        assertTrue("Depth-overflow NOT condition must not produce a matched badge, got: $badges", badges.isEmpty())
    }

    @Test
    fun `formatBytes avoids 1000_00 KB rounding edge case and maps modern API versions`() {
        assertEquals("1.00 MB", formatBytes(999_999L, useIec = false))
        assertEquals("Android 16", androidVersionNameForApi(36))
        assertEquals("Android 17", androidVersionNameForApi(37))
    }

    @Test
    fun `AtomicFilePairPublisher rolls back primary file if meta promotion fails`() {
        val dir = Files.createTempDirectory("pair_pub_test").toFile()
        try {
            val primary = File(dir, "rules.json").apply { writeText("old-primary") }
            val meta = File(dir, "rules.meta").apply { writeText("old-meta") }
            val newPrimary = File(dir, "rules.json.tmp").apply { writeText("new-primary") }
            val missingMeta = File(dir, "does-not-exist.tmp")

            var threw = false
            try {
                AtomicFilePairPublisher.promotePair(newPrimary, primary, missingMeta, meta)
            } catch (_: Exception) {
                threw = true
            }
            assertTrue(threw)
            assertEquals("old-primary", primary.readText())
            assertEquals("old-meta", meta.readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
