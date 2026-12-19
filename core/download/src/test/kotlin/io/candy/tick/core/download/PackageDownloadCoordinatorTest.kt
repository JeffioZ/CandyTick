package io.candy.tick.core.download

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageDownloadCoordinatorTest {

    @Test
    fun preventsDuplicateLaunchAndTracksLifecycle() = runBlocking {
        val coordinator = PackageDownloadCoordinator<String>(this)
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()

        val first = coordinator.launch("pkg.a") { emit ->
            emit(PackageTaskPhase.Resolving)
            started.complete(Unit)
            gate.await()
            emit(PackageTaskPhase.Ready("1.2.0"))
        }
        assertTrue(first)
        started.await()
        assertTrue(coordinator.hasActiveTasks())
        assertEquals(setOf("pkg.a"), coordinator.activeKeys())

        // 防重入
        val duplicate = coordinator.launch("pkg.a") { _ -> }
        assertFalse(duplicate)

        gate.complete(Unit)
        // 等待协程收尾
        while (coordinator.phaseOf("pkg.a") != PackageTaskPhase.Ready("1.2.0")) {
            kotlinx.coroutines.yield()
        }
        assertFalse(coordinator.hasActiveTasks())
    }

    @Test
    fun cancelClearsActivePhase() = runBlocking {
        val coordinator = PackageDownloadCoordinator<String>(this)
        val started = CompletableDeferred<Unit>()
        coordinator.launch("pkg.b") { emit ->
            emit(PackageTaskPhase.Downloading(100, 1000, 0.1f))
            started.complete(Unit)
            kotlinx.coroutines.awaitCancellation()
        }
        started.await()
        assertTrue(coordinator.hasActiveTasks())

        coordinator.cancel("pkg.b")
        assertFalse(coordinator.hasActiveTasks())
        assertEquals(PackageTaskPhase.Idle, coordinator.phaseOf("pkg.b"))
    }
}
