package app.flixgoplxy

import app.flixgoplxy.download.ParallelDownloader
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ParallelDownloaderTest {
    private val client = OkHttpClient()

    @Test fun download_isByteExact_andParallel() = runBlocking {
        val srv = RangeServer(7 * 1024 * 1024 + 5)
        val dir = Files.createTempDirectory("dl").toFile()
        try {
            val target = File(dir, "movie.mkv")
            var lastProgress = 0L
            ParallelDownloader(client, chunkSize = 512 * 1024).download(srv.url(), target, 6) { done, _ -> lastProgress = done }
            assertArrayEquals(srv.data, target.readBytes())
            assertEquals(srv.data.size.toLong(), lastProgress)
            assertTrue("max concurrent ${srv.maxConcurrent.get()}", srv.maxConcurrent.get() >= 4)
            assertFalse(File(target.path + ".part").exists())
            assertFalse(File(target.path + ".chunks").exists())
        } finally { srv.close(); dir.deleteRecursively() }
    }

    @Test fun resume_skipsChunksAlreadyDone() = runBlocking {
        val srv = RangeServer(4 * 1024 * 1024)
        val dir = Files.createTempDirectory("dl").toFile()
        try {
            val chunk = 512 * 1024
            val target = File(dir, "movie.mkv")
            // Simulate an interrupted download: chunks 0-3 already written and journaled.
            File(target.path + ".part").writeBytes(srv.data.copyOf(4 * chunk) + ByteArray(srv.data.size - 4 * chunk))
            File(target.path + ".chunks").writeText("0\n1\n2\n3\n")
            ParallelDownloader(client, chunkSize = chunk.toLong()).download(srv.url(), target, 4) { _, _ -> }
            assertArrayEquals(srv.data, target.readBytes())
            // 1 probe + 4 remaining chunks
            assertEquals(5, srv.requests.get())
        } finally { srv.close(); dir.deleteRecursively() }
    }

    @Test fun serverWithoutRanges_stillDownloads() = runBlocking {
        val srv = RangeServer(1024 * 1024, supportRanges = false)
        val dir = Files.createTempDirectory("dl").toFile()
        try {
            val target = File(dir, "movie.mkv")
            ParallelDownloader(client).download(srv.url(), target, 4) { _, _ -> }
            assertArrayEquals(srv.data, target.readBytes())
        } finally { srv.close(); dir.deleteRecursively() }
    }
}
