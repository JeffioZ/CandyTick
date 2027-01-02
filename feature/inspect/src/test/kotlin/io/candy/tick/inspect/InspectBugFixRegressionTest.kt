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

    @Test
    fun `SnapshotDiffer resolves RuleType NATIVE rules and leaves packageDiffs ruleType null for added apps`() {
        val addedApp = SnapshotAppRecord(
            packageName = "com.demo.added",
            label = "Added",
            versionName = "1.0",
            versionCode = 1L,
            abi = AbiCode.ARMV8,
            targetSdk = 35,
            minSdk = 29,
            compileSdk = 35,
            firstInstallTime = 1_000L,
            lastUpdateTime = 1_000L,
            packageSizeBytes = 2048L,
            isSystem = false,
            nativeLibs = listOf(SnapshotNativeEntry("libfoo.so", 1024L)),
            packageEntries = listOf(SnapshotPackageEntry("classes.dex", 1024L, 10)),
        )
        val nativeRule = RuleEntity(
            id = 1,
            name = "libfoo.so",
            label = "Foo Native SDK",
            labelEn = "Foo Native SDK",
            type = RuleType.NATIVE,
            iconIndex = 0,
            isRegexRule = false,
            regexName = null,
            priority = 0,
        )
        val diffs = io.candy.tick.inspect.snapshot.SnapshotDiffer.computeDiffs(
            baseline = emptyList(),
            current = listOf(addedApp),
            ruleLookup = { name, type -> if (name == "libfoo.so" && type == RuleType.NATIVE) nativeRule else null },
        )
        assertEquals(1, diffs.size)
        val diff = diffs.single()
        assertEquals(1, diff.nativeDiffs.size)
        assertEquals(RuleType.NATIVE, diff.nativeDiffs.single().ruleType)
        assertEquals("Foo Native SDK", diff.nativeDiffs.single().rule?.label)
        assertEquals(1, diff.packageDiffs.size)
        assertEquals(null, diff.packageDiffs.single().ruleType)
        assertEquals(null, diff.packageDiffs.single().rule)
    }

    @Test
    fun `BinaryIo readBytesBounded rejects maxBytes+1 stream when expectedSize equals maxBytes`() {
        val data = ByteArray(101) { it.toByte() }
        val result = io.candy.tick.inspect.engine.BinaryIo.readBytesBounded(
            input = data.inputStream(),
            expectedSize = 100L,
            maxBytes = 100,
        )
        assertEquals(null, result)
    }

    @Test
    fun `ElfAnalyzer parseElfStream preserves header alignment for over-12MiB deflated stream with unknown entrySize`() {
        val huge = ByteArray(12 * 1024 * 1024 + 1024)
        huge[0] = 0x7F; huge[1] = 'E'.code.toByte(); huge[2] = 'L'.code.toByte(); huge[3] = 'F'.code.toByte()
        huge[4] = 2 // ELFCLASS64
        huge[5] = 1 // ELFDATA2LSB
        val bb = ByteBuffer.wrap(huge).order(ByteOrder.LITTLE_ENDIAN)
        bb.putShort(18, 183)
        bb.putLong(32, 64L)
        bb.putShort(54, 56)
        bb.putShort(56, 1)
        bb.putInt(64, 1)
        bb.putLong(64 + 48, 16_384L)

        val info = ElfAnalyzer.parseElfStream(huge.inputStream(), entrySize = -1L)
        assertTrue("Over-12MiB ELF stream must preserve isElf via 64KB prefix fallback", info.isElf)
        assertTrue(info.is64Bit)
        assertTrue(info.isElf16KbAligned)
        assertEquals(16_384L, info.minPageSize)
    }

    @Test
    fun `AtomicFilePairPublisher recoverBackups rolls back both files after crash mid-promotion`() {
        val dir = Files.createTempDirectory("pair_recover_test").toFile()
        try {
            val primary = File(dir, "rules.db").apply { writeText("v2-primary") }
            val meta = File(dir, "metadata.json") // missing: crashed before meta promotion
            val primaryBak = File(dir, "rules.db.bak").apply { writeText("v1-primary") }
            val metaBak = File(dir, "metadata.json.bak").apply { writeText("v1-meta") }

            AtomicFilePairPublisher.recoverBackups(primary, meta)

            assertEquals("v1-primary", primary.readText())
            assertEquals("v1-meta", meta.readText())
            assertFalse(primaryBak.exists())
            assertFalse(metaBak.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `DexPackageScanner binary search matches non-ASCII class name and prefix on sorted DEX`() {
        val dir = Files.createTempDirectory("dex_unicode_test").toFile()
        try {
            // Sorted in UTF-16 order: "La/A;" < "Lpkg/测试Class;"
            val dexBytes = buildMinimalSortedDex(listOf("La/A;", "Lpkg/测试Class;"))
            val apk = File(dir, "unicode.apk")
            java.util.zip.ZipOutputStream(apk.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("classes.dex"))
                zos.write(dexBytes)
                zos.closeEntry()
            }
            val exactQuery = io.candy.tick.inspect.rules.ChartDexClassQuery(
                name = io.candy.tick.inspect.rules.ChartDexNameMatcher("equal", "Lpkg/测试Class;"),
            )
            val prefixQuery = io.candy.tick.inspect.rules.ChartDexClassQuery(
                name = io.candy.tick.inspect.rules.ChartDexNameMatcher("starts_with", "Lpkg/测试"),
            )
            val res = io.candy.tick.inspect.engine.DexPackageScanner.scanApkPathsWithQueries(
                apkPaths = listOf(apk.absolutePath),
                ownPackageName = "com.example.own",
                queries = setOf(exactQuery, prefixQuery),
            )
            assertTrue("Exact non-ASCII class query must match", exactQuery in res.matchedQueries)
            assertTrue("Prefix non-ASCII class query must match", prefixQuery in res.matchedQueries)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun buildMinimalSortedDex(descriptors: List<String>): ByteArray {
        val n = descriptors.size
        val headerSize = 112
        val stringIdsOff = headerSize
        val typeIdsOff = stringIdsOff + n * 4
        val classDefsOff = typeIdsOff + n * 4
        val stringDataStart = classDefsOff + n * 32

        val dataChunks = descriptors.map { s ->
            val out = java.io.ByteArrayOutputStream()
            // ULEB128 utf16 length (small strings < 128)
            out.write(s.length)
            for (ch in s) {
                val c = ch.code
                when {
                    c in 1..0x7F -> out.write(c)
                    c <= 0x07FF -> {
                        out.write(0xC0 or (c ushr 6))
                        out.write(0x80 or (c and 0x3F))
                    }
                    else -> {
                        out.write(0xE0 or (c ushr 12))
                        out.write(0x80 or ((c ushr 6) and 0x3F))
                        out.write(0x80 or (c and 0x3F))
                    }
                }
            }
            out.write(0)
            out.toByteArray()
        }
        val totalSize = stringDataStart + dataChunks.sumOf { it.size }
        val buf = ByteArray(totalSize)
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        "dex\n035\u0000".toByteArray(Charsets.US_ASCII).copyInto(buf, 0)
        bb.putInt(32, totalSize)       // file_size
        bb.putInt(36, headerSize)      // header_size
        bb.putInt(40, 0x12345678)      // endian_tag
        bb.putInt(56, n)               // string_ids_size
        bb.putInt(60, stringIdsOff)    // string_ids_off
        bb.putInt(64, n)               // type_ids_size
        bb.putInt(68, typeIdsOff)      // type_ids_off
        bb.putInt(96, n)               // class_defs_size
        bb.putInt(100, classDefsOff)   // class_defs_off

        var curOff = stringDataStart
        for (i in 0 until n) {
            bb.putInt(stringIdsOff + i * 4, curOff)
            bb.putInt(typeIdsOff + i * 4, i)
            bb.putInt(classDefsOff + i * 32, i) // class_idx
            dataChunks[i].copyInto(buf, curOff)
            curOff += dataChunks[i].size
        }
        return buf
    }
}
