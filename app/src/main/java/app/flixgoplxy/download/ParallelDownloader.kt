package app.flixgoplxy.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

/**
 * Downloads a file over several HTTP connections at once.
 *
 * The file is split into [chunkSize] pieces; [connections] workers pull pieces from a shared
 * queue (so one slow connection never holds up the rest) and write them straight into place.
 * Finished pieces are recorded in a sidecar file, so an interrupted download resumes where
 * it stopped.
 */
class ParallelDownloader(
    private val http: OkHttpClient,
    private val headers: Map<String, String> = emptyMap(),
    private val chunkSize: Long = 8L * 1024 * 1024,
) {
    suspend fun download(
        url: String,
        target: File,
        connections: Int,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val partial = File(target.path + ".part")
        val journal = File(target.path + ".chunks")

        val total = probeLength(url)
        if (total == null) {
            // No range support: one plain connection.
            singleStream(url, partial, onProgress)
            partial.renameTo(target)
            return@withContext
        }

        val chunkCount = ((total + chunkSize - 1) / chunkSize).toInt()
        val done = if (journal.exists() && partial.exists() && partial.length() == total)
            journal.readLines().mapNotNull { it.toIntOrNull() }.toMutableSet() else mutableSetOf()
        if (done.isEmpty()) {
            journal.delete()
            RandomAccessFile(partial, "rw").use { it.setLength(total) }
        }

        val queue = ConcurrentLinkedQueue((0 until chunkCount).filter { it !in done })
        val downloaded = AtomicLong(done.sumOf { chunkBytes(it, total) })
        onProgress(downloaded.get(), total)

        RandomAccessFile(partial, "rw").use { raf ->
            val channel = raf.channel
            coroutineScope {
                (1..connections.coerceIn(1, 16)).map {
                    async(Dispatchers.IO) {
                        while (true) {
                            coroutineContext.ensureActive()
                            val index = queue.poll() ?: break
                            fetchChunk(url, index, total) { offset, buf, len ->
                                channel.write(ByteBuffer.wrap(buf, 0, len), offset)
                                onProgress(downloaded.addAndGet(len.toLong()), total)
                            }
                            synchronized(journal) { journal.appendText("$index\n") }
                        }
                    }
                }.awaitAll()
            }
            channel.force(false)
        }

        journal.delete()
        if (!partial.renameTo(target)) throw IOException("Couldn't move download into place")
    }

    private fun chunkBytes(index: Int, total: Long): Long {
        val start = index * chunkSize
        return minOf(chunkSize, total - start)
    }

    private suspend fun fetchChunk(url: String, index: Int, total: Long, write: (Long, ByteArray, Int) -> Unit) {
        val start = index * chunkSize
        val end = minOf(total, start + chunkSize) - 1
        var attempt = 0
        var written = 0L
        while (true) {
            try {
                val from = start + written
                http.newCall(request(url, "bytes=$from-$end")).execute().use { resp ->
                    if (resp.code != 206) throw IOException("Expected 206, got ${resp.code}")
                    val input = resp.body!!.byteStream()
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n == -1) break
                        write(start + written, buf, n)
                        written += n
                    }
                }
                if (written < end - start + 1) throw IOException("Connection closed early")
                return
            } catch (e: IOException) {
                if (++attempt >= 5) throw e
                kotlinx.coroutines.delay(1000L * attempt)
            }
        }
    }

    private fun probeLength(url: String): Long? =
        http.newCall(request(url, "bytes=0-0")).execute().use { resp ->
            if (resp.code != 206) null
            else resp.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
        }

    private suspend fun singleStream(url: String, out: File, onProgress: (Long, Long) -> Unit) {
        http.newCall(Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build())
            .execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val body = resp.body!!
                val total = body.contentLength()
                var done = 0L
                out.outputStream().use { os ->
                    val input = body.byteStream()
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n == -1) break
                        os.write(buf, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
    }

    private fun request(url: String, range: String) = Request.Builder().url(url)
        .apply { headers.forEach { (k, v) -> header(k, v) } }
        .header("Range", range)
        .header("Accept-Encoding", "identity")
        .build()
}
