package io.candy.tick.inspect

import io.candy.tick.inspect.engine.DexPackageScanner
import io.candy.tick.inspect.engine.ElfAnalyzer
import io.candy.tick.inspect.rules.ChartDexClassQuery
import io.candy.tick.inspect.rules.ChartDexNameMatcher
import io.candy.tick.inspect.rules.ChartMethodReference
import io.candy.tick.inspect.snapshot.SnapshotDiffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectHotPathBenchmarkTest {

    @Test
    fun benchmarkDexExtractAndQuery() {
        val descriptors = buildList {
            for (pkg in 0 until 200) {
                for (cls in 0 until 40) {
                    add("Lcom/vendor$pkg/sdk$pkg/sub/Class$cls;")
                }
            }
            add("Lcom/tencent/mm/opensdk/openapi/IWXAPI;")
            add("Lio/flutter/embedding/android/FlutterActivity;")
        }.sorted()

        val dexBytes = buildSortedDexWithStringsAndMethods(descriptors)
        val queries = buildSet {
            add(ChartDexClassQuery(name = ChartDexNameMatcher("equal", "Lcom/tencent/mm/opensdk/openapi/IWXAPI;")))
            add(ChartDexClassQuery(name = ChartDexNameMatcher("starts_with", "Lio/flutter/embedding/")))
            add(ChartDexClassQuery(name = ChartDexNameMatcher("equal", "Lcom/missing/A;")))
            add(ChartDexClassQuery(name = ChartDexNameMatcher("equal", "Lcom/missing/B;")))
            add(
                ChartDexClassQuery(
                    stringConstants = (0 until 20).map { "probe_token_$it" } + "Lio/flutter/embedding/android/FlutterActivity;",
                ),
            )
            add(
                ChartDexClassQuery(
                    methodReferences = listOf(
                        ChartMethodReference(
                            definingClass = "Lio/flutter/embedding/android/FlutterActivity;",
                            name = "Lio/flutter/embedding/android/FlutterActivity;",
                        ),
                    ),
                ),
            )
        }

        repeat(3) {
            val out = linkedSetOf<String>()
            DexPackageScanner.extractPackagesFromDexBytes(dexBytes, "io.candy.tick", out)
            DexPackageScanner.matchQueriesInDexBytes(dexBytes, queries)
        }

        val extractIters = 10
        val t0 = System.nanoTime()
        var pkgCount = 0
        repeat(extractIters) {
            val out = linkedSetOf<String>()
            DexPackageScanner.extractPackagesFromDexBytes(dexBytes, "io.candy.tick", out)
            pkgCount = out.size
        }
        val extractMs = (System.nanoTime() - t0) / 1_000_000.0 / extractIters

        val queryIters = 10
        val t1 = System.nanoTime()
        var matchedCount = 0
        repeat(queryIters) {
            matchedCount = DexPackageScanner.matchQueriesInDexBytes(dexBytes, queries).size
        }
        val queryMs = (System.nanoTime() - t1) / 1_000_000.0 / queryIters

        println("BENCH_DEX_EXTRACT_MS=%.3f pkgs=%d".format(extractMs, pkgCount))
        println("BENCH_DEX_QUERY_MS=%.3f hits=%d".format(queryMs, matchedCount))
        assertTrue(pkgCount >= 200)
        assertTrue(matchedCount >= 3)
    }

    @Test
    fun benchmarkElfZipDataOffsets() {
        val tmp = File.createTempFile("bench-apk", ".apk")
        try {
            val dummy = ByteArray(16) { 1 }
            val elf = ByteArray(256).also {
                it[0] = 0x7F; it[1] = 'E'.code.toByte(); it[2] = 'L'.code.toByte(); it[3] = 'F'.code.toByte()
                it[4] = 2; it[5] = 1
            }
            val targets = linkedSetOf<String>()
            ZipOutputStream(tmp.outputStream().buffered()).use { zos ->
                for (i in 0 until 4000) {
                    val e = ZipEntry("res/drawable/item_$i.png").apply {
                        method = ZipEntry.STORED
                        size = dummy.size.toLong()
                        compressedSize = dummy.size.toLong()
                        crc = CRC32().apply { update(dummy) }.value
                    }
                    zos.putNextEntry(e)
                    zos.write(dummy)
                    zos.closeEntry()
                }
                for (i in 0 until 20) {
                    val name = "lib/arm64-v8a/libmod$i.so"
                    targets += name
                    val e = ZipEntry(name).apply {
                        method = ZipEntry.STORED
                        size = elf.size.toLong()
                        compressedSize = elf.size.toLong()
                        crc = CRC32().apply { update(elf) }.value
                    }
                    zos.putNextEntry(e)
                    zos.write(elf)
                    zos.closeEntry()
                }
            }

            repeat(3) { ElfAnalyzer.readZipDataOffsets(tmp, targets) }
            val iters = 10
            val t0 = System.nanoTime()
            var count = 0
            repeat(iters) {
                count = ElfAnalyzer.readZipDataOffsets(tmp, targets).size
            }
            val ms = (System.nanoTime() - t0) / 1_000_000.0 / iters
            println("BENCH_ELF_ZIP_OFFSETS_MS=%.3f targets=%d".format(ms, count))
            assertTrue(count == 20)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun benchmarkSnapshotDifferUnchanged() {
        val apps = (0 until 300).map { i ->
            SnapshotAppRecord(
                packageName = "com.example.app$i",
                label = "App $i",
                versionName = "1.0.$i",
                versionCode = i.toLong() + 1L,
                firstInstallTime = 1690000000000L,
                lastUpdateTime = 1700000000000L,
                abi = AbiCode.ARMV8,
                targetSdk = 35,
                minSdk = 26,
                compileSdk = 35,
                packageSizeBytes = 10_000_000L,
                isSystem = false,
                nativeLibs = (0 until 15).map { SnapshotNativeEntry("lib$it.so", 500_000L) },
                packageEntries = (0 until 100).map { SnapshotPackageEntry("res/file_$it.xml", 1024L, 12345L) },
                services = (0 until 10).map { "com.example.app$i.Svc$it" },
                activities = (0 until 20).map { "com.example.app$i.Act$it" },
                receivers = (0 until 8).map { "com.example.app$i.Rcv$it" },
                providers = (0 until 5).map { "com.example.app$i.Prv$it" },
                permissions = (0 until 25).map { "android.permission.PERM_$it" },
                metadata = (0 until 15).associate { "meta_key_$it" to "meta_val_$it" },
            )
        }
        repeat(3) { SnapshotDiffer.computeDiffs(apps, apps) }
        val iters = 20
        val t0 = System.nanoTime()
        var diffCount = 0
        repeat(iters) {
            diffCount = SnapshotDiffer.computeDiffs(apps, apps).size
        }
        val ms = (System.nanoTime() - t0) / 1_000_000.0 / iters
        println("BENCH_SNAPSHOT_DIFF_UNCHANGED_MS=%.3f diffs=%d".format(ms, diffCount))
        assertTrue(diffCount == 0)
    }

    private fun buildSortedDexWithStringsAndMethods(sortedDescriptors: List<String>): ByteArray {
        val headerSize = 112
        val count = sortedDescriptors.size
        val stringIdsOff = headerSize
        val typeIdsOff = stringIdsOff + count * 4
        val methodIdsOff = typeIdsOff + count * 4
        val classDefsOff = methodIdsOff + count * 8
        val stringDataBase = classDefsOff + count * 32

        val stringDataOffsets = IntArray(count)
        val stringBlob = ByteArrayOutputStream(count * 48)
        sortedDescriptors.forEachIndexed { idx, desc ->
            stringDataOffsets[idx] = stringDataBase + stringBlob.size()
            writeUleb128(stringBlob, desc.length)
            stringBlob.write(desc.toByteArray(Charsets.UTF_8))
            stringBlob.write(0)
        }

        val totalSize = stringDataBase + stringBlob.size()
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(byteArrayOf(0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x35, 0x00))
        buf.putInt(32, totalSize)
        buf.putInt(36, headerSize)
        buf.putInt(56, count)
        buf.putInt(60, stringIdsOff)
        buf.putInt(64, count)
        buf.putInt(68, typeIdsOff)
        buf.putInt(88, count)
        buf.putInt(92, methodIdsOff)
        buf.putInt(96, count)
        buf.putInt(100, classDefsOff)

        buf.position(stringIdsOff)
        stringDataOffsets.forEach { buf.putInt(it) }

        buf.position(typeIdsOff)
        for (i in 0 until count) buf.putInt(i)

        buf.position(methodIdsOff)
        for (i in 0 until count) {
            buf.putShort(i.toShort())
            buf.putShort(0)
            buf.putInt(i)
        }

        buf.position(classDefsOff)
        for (i in 0 until count) {
            buf.putInt(i)
            repeat(7) { buf.putInt(0) }
        }

        buf.position(stringDataBase)
        buf.put(stringBlob.toByteArray())
        return buf.array()
    }

    private fun writeUleb128(out: ByteArrayOutputStream, value: Int) {
        var v = value
        while (true) {
            var b = v and 0x7F
            v = v ushr 7
            if (v != 0) b = b or 0x80
            out.write(b)
            if (v == 0) break
        }
    }
}
