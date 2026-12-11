package app.flixgoplxy

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/** A test HTTP server that serves one file and honours Range requests (or ignores them). */
class RangeServer(size: Int, private val supportRanges: Boolean = true, private val delayMs: Long = 30) {
    val data = Random(42).nextBytes(size)
    val server = MockWebServer()
    private val active = AtomicInteger()
    val maxConcurrent = AtomicInteger()
    val requests = AtomicInteger()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests.incrementAndGet()
                val now = active.incrementAndGet()
                maxConcurrent.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                try {
                    Thread.sleep(delayMs) // simulate latency so overlap is observable
                    val range = request.getHeader("Range")
                    if (!supportRanges || range == null) {
                        return MockResponse().setResponseCode(200).setBody(Buffer().write(data))
                    }
                    val spec = range.removePrefix("bytes=")
                    val start = spec.substringBefore('-').toLong()
                    val endStr = spec.substringAfter('-')
                    val end = if (endStr.isEmpty()) data.size - 1L else minOf(endStr.toLong(), data.size - 1L)
                    if (start >= data.size) return MockResponse().setResponseCode(416)
                    return MockResponse().setResponseCode(206)
                        .setHeader("Content-Range", "bytes $start-$end/${data.size}")
                        .setBody(Buffer().write(data, start.toInt(), (end - start + 1).toInt()))
                } finally {
                    active.decrementAndGet()
                }
            }
        }
        server.start()
    }

    fun url(): String = server.url("/library/parts/1/file.mkv").toString()
    fun close() = server.shutdown()
}
