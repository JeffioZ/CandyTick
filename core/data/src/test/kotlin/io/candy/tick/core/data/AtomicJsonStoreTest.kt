package io.candy.tick.core.data

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AtomicJsonStoreTest {

    @Serializable
    private data class SampleConfig(val count: Int = 0, val label: String = "default")

    @Test
    fun persistsAndReloadsAtomically() = runBlocking {
        val dir = Files.createTempDirectory("atomic_store_test").toFile()
        try {
            val file = File(dir, "sample.json")
            val store = AtomicJsonStore(file, SampleConfig.serializer(), ::SampleConfig)
            assertTrue(store.update { it.copy(count = 42, label = "updated") })
            assertEquals(AtomicJsonStore.SaveStatus.SAVED, store.saveStatus.value)

            val reloaded = AtomicJsonStore(file, SampleConfig.serializer(), ::SampleConfig)
            assertEquals(SampleConfig(42, "updated"), reloaded.current)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun archivesCorruptFileAndFallsBackToDefault() {
        val dir = Files.createTempDirectory("atomic_store_corrupt").toFile()
        try {
            val file = File(dir, "sample.json")
            file.writeText("{not valid json")
            val store = AtomicJsonStore(file, SampleConfig.serializer(), ::SampleConfig)
            assertEquals(SampleConfig(), store.current)
            val backups = dir.listFiles()?.filter { it.name.endsWith(".corrupt") }.orEmpty()
            assertEquals(1, backups.size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
