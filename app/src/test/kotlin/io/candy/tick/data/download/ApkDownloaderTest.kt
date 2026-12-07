package io.candy.tick.data.download

import io.candy.tick.data.SourceError
import io.candy.tick.data.SourceException
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okio.source
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `streamToFile writes bytes and reports monotonic progress`() {
        val payload = ByteArray(256 * 1024) { (it % 251).toByte() }
        val dest = tempFolder.newFile("out.part")
        val seen = mutableListOf<Float>()
        val written = ApkDownloader.streamToFile(
            input = ByteArrayInputStream(payload),
            dest = dest,
            expectedTotal = payload.size.toLong(),
            context = Job(),
            onProgress = { progress -> progress.fraction?.let(seen::add) },
        )
        assertEquals(payload.size.toLong(), written)
        assertArrayEquals(payload, dest.readBytes())
        assertTrue(seen.isNotEmpty())
        assertTrue(seen.zipWithNext().all { (a, b) -> a <= b })
        assertEquals(1f, seen.last(), 0.0001f)
    }

    @Test
    fun `streamToFile stops when exceeding maxBytes`() {
        val payload = ByteArray(1024)
        val dest = tempFolder.newFile("capped.part")
        try {
            ApkDownloader.streamToFile(
                input = ByteArrayInputStream(payload),
                dest = dest,
                expectedTotal = 0L,
                context = Job(),
                maxBytes = 512L,
            )
            fail("Expected IOException for size limit")
        } catch (_: IOException) {
            // expected
        }
    }

    @Test
    fun `streamToFile respects cancelled coroutine context`() {
        val job = Job().apply { cancel() }
        val dest = tempFolder.newFile("cancelled.part")
        try {
            ApkDownloader.streamToFile(
                input = ByteArrayInputStream(ByteArray(128)),
                dest = dest,
                expectedTotal = 128L,
                context = job,
            )
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // expected
        }
    }

    @Test
    fun `DownloadKey maps repo ids and store packages distinctly`() {
        assertEquals(DownloadKey.SelfUpdate, DownloadKey.fromRepoId(null))
        assertEquals(DownloadKey.Repo(42L), DownloadKey.fromRepoId(42L))
        assertEquals(DownloadKey.Store("com.example.app"), DownloadKey.Store("com.example.app"))
    }

    @Test
    fun `download maps ENOSPC IOException during streaming to StorageFull`() = runBlocking {
        val failingStream = object : InputStream() {
            override fun read(): Int = throw IOException("write failed: ENOSPC (No space left on device)")
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                throw IOException("write failed: ENOSPC (No space left on device)")
        }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(
                        failingStream.source().buffer()
                            .asResponseBody("application/octet-stream".toMediaType(), -1L),
                    )
                    .build()
            }
            .build()
        val downloader = ApkDownloader(client)
        val dest = tempFolder.newFile("enospc.apk")
        try {
            downloader.download("https://example.test/app.apk", dest)
            fail("Expected StorageFull")
        } catch (e: SourceException) {
            assertEquals(SourceError.StorageFull, e.error)
        }
    }
}
