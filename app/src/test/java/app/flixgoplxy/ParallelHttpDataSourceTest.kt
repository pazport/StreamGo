package app.flixgoplxy

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import app.flixgoplxy.player.ParallelHttpDataSource
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ParallelHttpDataSourceTest {
    private val client = OkHttpClient()

    private fun readAll(source: ParallelHttpDataSource, spec: DataSpec): Pair<Long, ByteArray> {
        val len = source.open(spec)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(37 * 1024) // odd size to cross chunk boundaries
        while (true) {
            val n = source.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, n)
        }
        source.close()
        return len to out.toByteArray()
    }

    @Test fun wholeFile_isByteExact_andUsesParallelConnections() {
        val srv = RangeServer(9 * 1024 * 1024 + 123)
        try {
            val ds = ParallelHttpDataSource(client, connections = 4, headers = emptyMap(), chunkSize = 512 * 1024)
            val (len, bytes) = readAll(ds, DataSpec(Uri.parse(srv.url())))
            assertEquals(srv.data.size.toLong(), len)
            assertArrayEquals(srv.data, bytes)
            assertTrue("expected overlapping requests, max was ${srv.maxConcurrent.get()}", srv.maxConcurrent.get() >= 3)
        } finally { srv.close() }
    }

    @Test fun seekWithLength_returnsExactSlice() {
        val srv = RangeServer(5 * 1024 * 1024)
        try {
            val ds = ParallelHttpDataSource(client, 3, emptyMap(), chunkSize = 300 * 1024)
            val spec = DataSpec.Builder().setUri(srv.url()).setPosition(1_234_567).setLength(2_000_001).build()
            val (len, bytes) = readAll(ds, spec)
            assertEquals(2_000_001L, len)
            assertArrayEquals(srv.data.copyOfRange(1_234_567, 1_234_567 + 2_000_001), bytes)
        } finally { srv.close() }
    }

    @Test fun seekNearEnd_isByteExact() {
        val srv = RangeServer(3 * 1024 * 1024)
        try {
            val ds = ParallelHttpDataSource(client, 4, emptyMap(), chunkSize = 256 * 1024)
            val pos = srv.data.size - 1000L
            val (len, bytes) = readAll(ds, DataSpec.Builder().setUri(srv.url()).setPosition(pos).build())
            assertEquals(1000L, len)
            assertArrayEquals(srv.data.copyOfRange(pos.toInt(), srv.data.size), bytes)
        } finally { srv.close() }
    }

    @Test fun serverWithoutRanges_fallsBackToSingleConnection() {
        val srv = RangeServer(2 * 1024 * 1024, supportRanges = false)
        try {
            val ds = ParallelHttpDataSource(client, 4, emptyMap())
            val pos = 777_777L
            val (_, bytes) = readAll(ds, DataSpec.Builder().setUri(srv.url()).setPosition(pos).build())
            assertArrayEquals(srv.data.copyOfRange(pos.toInt(), srv.data.size), bytes)
            assertEquals(1, srv.maxConcurrent.get())
        } finally { srv.close() }
    }
}
