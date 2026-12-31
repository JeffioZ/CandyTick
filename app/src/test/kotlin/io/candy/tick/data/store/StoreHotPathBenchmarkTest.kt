package io.candy.tick.data.store

import io.candy.tick.data.download.SignatureVerdict
import io.candy.tick.data.model.StoreReleaseInfo
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreHotPathBenchmarkTest {

    @Test
    fun benchmarkStoreHotPaths() {
        val enabled = listOf("xiaomi", "huawei", "oppo", "vivo", "tencent", "fdroid")
        val candidateLists = (0 until 500).map {
            enabled.mapIndexed { idx, sid ->
                StoreReleaseInfo(
                    storeId = sid,
                    versionName = "2.0.$idx",
                    versionCode = 200L + idx,
                    sizeBytes = 10_000_000L,
                )
            }
        }
        repeat(5) {
            for (cands in candidateLists) {
                StoreCatalog.selectBestCandidate(cands, enabled) { SignatureVerdict.UNKNOWN }
            }
        }
        val selectIters = 100
        val t1 = System.nanoTime()
        var picked = 0
        repeat(selectIters) {
            for (cands in candidateLists) {
                if (StoreCatalog.selectBestCandidate(cands, enabled) { SignatureVerdict.UNKNOWN } != null) picked++
            }
        }
        val selectMs = (System.nanoTime() - t1) / 1_000_000.0 / selectIters

        repeat(5) {
            repeat(6000) { StoreSystemAppPolicy.deviceOemStoreId("Xiaomi", "Xiaomi") }
        }
        val oemIters = 50
        val t2 = System.nanoTime()
        var oemHits = 0
        repeat(oemIters) {
            repeat(6000) {
                if (StoreSystemAppPolicy.deviceOemStoreId("Xiaomi", "Xiaomi") != null) oemHits++
            }
        }
        val oemMs = (System.nanoTime() - t2) / 1_000_000.0 / oemIters

        println("BENCH_STORE_SELECT_500_MS=%.3f picked=%d".format(selectMs, picked))
        println("BENCH_OEM_RESOLVE_6000_MS=%.3f hits=%d".format(oemMs, oemHits))
        assertTrue(picked == 500 * selectIters)
        assertTrue(oemHits == 6000 * oemIters)
    }
}
