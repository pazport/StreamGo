package app.flixgoplxy.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.ArrayDeque
import java.util.Collections
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * A DataSource that reads one HTTP resource over several connections at once.
 *
 * The requested byte range is cut into chunks. Up to [connections] chunks are fetched in
 * parallel with HTTP Range requests, and a window of chunks ahead of the reader is kept in
 * flight, so the player sees one sequential stream while the network sees N connections.
 * This helps when a single TCP connection can't fill the line (high latency, per-connection
 * throttling, remote/relay access); it can't exceed the server's own upload speed.
 *
 * Servers or responses that ignore Range (HTTP 200 instead of 206) fall back to one
 * ordinary connection.
 */
@OptIn(UnstableApi::class)
class ParallelHttpDataSource(
    private val client: OkHttpClient,
    private val connections: Int,
    private val headers: Map<String, String>,
    private val chunkSize: Int = DEFAULT_CHUNK_SIZE,
) : BaseDataSource(/* isNetwork = */ true) {

    companion object {
        const val DEFAULT_CHUNK_SIZE = 2 * 1024 * 1024
        /** Smaller first chunk so playback and seeks start quickly. */
        const val FIRST_CHUNK_SIZE = 256 * 1024
        private const val MAX_RETRIES = 3
    }

    class Factory(
        private val client: OkHttpClient,
        private val connections: () -> Int,
        private val headers: Map<String, String> = emptyMap(),
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ParallelHttpDataSource(client, connections().coerceIn(1, 16), headers)
    }

    private var dataSpec: DataSpec? = null
    private var uri: Uri? = null
    private var opened = false

    // Parallel mode state
    private var executor: ExecutorService? = null
    private val inFlight = ArrayDeque<Future<ByteArray>>()
    private val activeCalls = Collections.synchronizedSet(HashSet<Call>())
    private var nextScheduleStart = 0L
    private var end = 0L
    private var current: ByteArray? = null
    private var currentPos = 0

    // Single-connection fallback state
    private var singleResponse: Response? = null
    private var singleStream: InputStream? = null

    private var bytesRemaining = 0L

    override fun getUri(): Uri? = uri

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        this.uri = dataSpec.uri
        transferInitializing(dataSpec)

        val start = dataSpec.position
        val requestedEnd = if (dataSpec.length != C.LENGTH_UNSET.toLong()) start + dataSpec.length else -1L

        // Probe with the first chunk: tells us whether ranges work and the total size.
        val firstEnd = if (requestedEnd > 0) minOf(requestedEnd, start + FIRST_CHUNK_SIZE) - 1 else start + FIRST_CHUNK_SIZE - 1
        NetStats.connections.incrementAndGet()
        val probe = try { execute(dataSpec, start, firstEnd) } catch (e: Exception) { NetStats.connections.decrementAndGet(); throw e }
        var probeOpen = true
        fun probeDone() { if (probeOpen) { probeOpen = false; NetStats.connections.decrementAndGet() } }
        try {
        when (probe.code) {
            206 -> {
                val total = parseTotal(probe.header("Content-Range"))
                if (total == null) {
                    probe.close()
                    return openSingle(dataSpec, start, requestedEnd)
                }
                val firstLen = minOf(firstEnd - start + 1, total - start).toInt()
                val first = probe.use { readFully(it, firstLen) }
                end = if (requestedEnd > 0) minOf(requestedEnd, total) else total
                bytesRemaining = end - start
                current = first
                currentPos = 0
                nextScheduleStart = start + first.size
                if (nextScheduleStart < end) {
                    executor = Executors.newFixedThreadPool(connections) { r ->
                        Thread(r, "flix-parallel-http").apply { isDaemon = true }
                    }
                    repeat(connections * 2) { scheduleNext() }
                }
            }
            416 -> {
                probe.close()
                throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            }
            200 -> {
                probe.close()
                return openSingle(dataSpec, start, requestedEnd)
            }
            else -> {
                val code = probe.code
                val msg = probe.message
                probe.close()
                throw HttpDataSource.InvalidResponseCodeException(
                    code, msg, null, emptyMap(), dataSpec, ByteArray(0)
                )
            }
        }
        } finally { probeDone() }

        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    private fun openSingle(dataSpec: DataSpec, start: Long, requestedEnd: Long): Long {
        val resp = execute(dataSpec, start, if (requestedEnd > 0) requestedEnd - 1 else -1)
        if (!resp.isSuccessful) {
            val code = resp.code
            resp.close()
            throw HttpDataSource.InvalidResponseCodeException(code, null, null, emptyMap(), dataSpec, ByteArray(0))
        }
        val body = resp.body ?: throw IOException("Empty body")
        val stream = body.byteStream()
        // Server ignored the Range header: skip to the wanted position ourselves.
        if (resp.code == 200 && start > 0) skipFully(stream, start)
        singleResponse = resp
        singleStream = stream
        NetStats.connections.incrementAndGet()
        val len = body.contentLength()
        bytesRemaining = when {
            requestedEnd > 0 -> requestedEnd - start
            len >= 0 -> if (resp.code == 200) len - start else len
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    private fun scheduleNext() {
        val exec = executor ?: return
        if (nextScheduleStart >= end) return
        val s = nextScheduleStart
        val e = minOf(end, s + chunkSize) - 1
        nextScheduleStart = e + 1
        val spec = dataSpec!!
        inFlight.addLast(exec.submit<ByteArray> { fetchChunk(spec, s, e) })
    }

    private fun fetchChunk(spec: DataSpec, s: Long, e: Long): ByteArray {
        var last: IOException? = null
        repeat(MAX_RETRIES) { attempt ->
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            try {
                NetStats.connections.incrementAndGet()
                try {
                    execute(spec, s, e).use { resp ->
                        if (resp.code != 206) throw IOException("Expected 206 for chunk, got ${resp.code}")
                        return readFully(resp, (e - s + 1).toInt())
                    }
                } finally {
                    NetStats.connections.decrementAndGet()
                }
            } catch (ex: InterruptedIOException) {
                throw ex
            } catch (ex: IOException) {
                last = ex
                try { Thread.sleep(250L * (attempt + 1)) } catch (_: InterruptedException) { throw InterruptedIOException() }
            }
        }
        throw last ?: IOException("Chunk fetch failed")
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        singleStream?.let { stream ->
            val toRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), bytesRemaining).toInt()
            val n = stream.read(buffer, offset, toRead)
            if (n == -1) return C.RESULT_END_OF_INPUT
            NetStats.bytes.addAndGet(n.toLong())
            if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= n
            bytesTransferred(n)
            return n
        }

        var chunk = current
        if (chunk == null || currentPos >= chunk.size) {
            val next = inFlight.pollFirst() ?: return C.RESULT_END_OF_INPUT
            chunk = try {
                next.get()
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException()
            } catch (e: ExecutionException) {
                val cause = e.cause
                throw HttpDataSource.HttpDataSourceException(
                    cause as? IOException ?: IOException(cause), dataSpec!!,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    HttpDataSource.HttpDataSourceException.TYPE_READ
                )
            }
            current = chunk
            currentPos = 0
            scheduleNext()
        }

        val n = minOf(length, chunk!!.size - currentPos, minOf(bytesRemaining, Int.MAX_VALUE.toLong()).toInt())
        System.arraycopy(chunk, currentPos, buffer, offset, n)
        currentPos += n
        bytesRemaining -= n
        bytesTransferred(n)
        return n
    }

    override fun close() {
        inFlight.forEach { it.cancel(true) }
        inFlight.clear()
        synchronized(activeCalls) { activeCalls.forEach { it.cancel() }; activeCalls.clear() }
        executor?.shutdownNow()
        executor = null
        current = null
        singleResponse?.let { it.close(); NetStats.connections.decrementAndGet() }
        singleResponse = null
        singleStream = null
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    // ---- helpers ----------------------------------------------------------------------------

    private fun execute(spec: DataSpec, from: Long, to: Long): Response {
        val range = if (to >= 0) "bytes=$from-$to" else "bytes=$from-"
        val req = Request.Builder().url(spec.uri.toString())
            .apply {
                headers.forEach { (k, v) -> header(k, v) }
                spec.httpRequestHeaders.forEach { (k, v) -> header(k, v) }
            }
            .header("Range", range)
            .header("Accept-Encoding", "identity")
            .build()
        val call = client.newCall(req)
        activeCalls.add(call)
        try {
            return call.execute()
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException(
                e, spec, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        } finally {
            activeCalls.remove(call)
        }
    }

    private fun readFully(resp: Response, expected: Int): ByteArray {
        val stream = resp.body?.byteStream() ?: throw IOException("Empty body")
        val out = ByteArray(expected)
        var pos = 0
        while (pos < expected) {
            val n = stream.read(out, pos, expected - pos)
            if (n == -1) break
            pos += n
            NetStats.bytes.addAndGet(n.toLong())
        }
        if (pos < expected) throw IOException("Short read: $pos of $expected bytes")
        return out
    }

    private fun skipFully(stream: InputStream, count: Long) {
        var left = count
        val buf = ByteArray(64 * 1024)
        while (left > 0) {
            val n = stream.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n == -1) throw IOException("End of stream while skipping")
            left -= n
        }
    }

    /** "bytes 0-1023/146515" -> 146515 */
    private fun parseTotal(contentRange: String?): Long? =
        contentRange?.substringAfterLast('/', "")?.trim()?.toLongOrNull()
}
