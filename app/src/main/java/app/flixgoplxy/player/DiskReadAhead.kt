package app.flixgoplxy.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import app.flixgoplxy.data.Diagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InterruptedIOException

/**
 * Keeps the next [aheadSeconds] of a direct-play file in the disk cache.
 *
 * ExoPlayer's own buffer lives in RAM, which a 4K remux (50–80 Mbps) fills long before 120 s.
 * This downloads ahead of the playhead into the same [Cache] the player reads through, over
 * the parallel connections, so the player finds the bytes on disk when it gets there.
 *
 * The byte offset of the playhead is estimated from its time (size × position / duration),
 * which is close enough for a constant-ish bitrate file; a small margin covers the rest.
 */
@OptIn(UnstableApi::class)
class DiskReadAhead(
    private val cache: Cache,
    private val sourceFactory: CacheDataSource.Factory,
    private val uri: Uri,
    private val key: String,
    private val fileSize: Long,
    private val durationMs: Long,
    private val aheadSeconds: Int,
    /** Most bytes to hold ahead, whatever the bitrate. */
    private val maxBytes: Long,
    /** Size of each download step; smaller steps follow seeks sooner. */
    private val stepBytes: Long = 16L * 1024 * 1024,
) {
    @Volatile var playheadMs: Long = 0
    @Volatile private var writer: CacheWriter? = null
    @Volatile private var writingFrom: Long = -1
    private var job: Job? = null

    val bytesPerSecond: Long = if (durationMs > 0) fileSize * 1000 / durationMs else 0

    val enabled get() = fileSize > 0 && durationMs > 0 && bytesPerSecond > 0

    private fun playheadByte(): Long =
        (fileSize.toDouble() * playheadMs / durationMs).toLong().coerceIn(0, fileSize)

    /** The range that should be on disk now: a little behind the playhead to the target ahead. */
    fun targetRange(): LongRange {
        val start = (playheadByte() - MARGIN_BYTES).coerceAtLeast(0)
        val want = minOf(maxBytes, bytesPerSecond * aheadSeconds) + MARGIN_BYTES
        val end = (start + want).coerceAtMost(fileSize)
        return start until end
    }

    /** Seconds of the file stored on disk, without a gap, from the playhead on. */
    fun secondsOnDisk(): Long {
        if (!enabled) return 0
        val from = playheadByte()
        val cached = cache.getCachedBytes(key, from, fileSize - from)
        return if (cached > 0) cached / bytesPerSecond else 0
    }

    fun start(scope: CoroutineScope) {
        if (!enabled || job != null) return
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val step = runCatching { fillOnce() }.getOrElse { e ->
                    if (isActive && e !is InterruptedException) {
                        Diagnostics.record("Disk buffer", e.message ?: e.javaClass.simpleName)
                    }
                    delay(3_000); null
                }
                if (step == null || step == 0L) delay(1_000)
            }
        }
    }

    /** Called often (every second); stops a download that a seek has made pointless. */
    fun onPlayhead(ms: Long) {
        playheadMs = ms
        val w = writer ?: return
        val range = targetRange()
        if (writingFrom >= 0 && writingFrom !in range) w.cancel()
    }

    /**
     * Downloads the first gap in [targetRange], up to [stepBytes]. Returns the number of
     * bytes asked for, or 0 when the target range is already on disk.
     */
    fun fillOnce(): Long {
        val range = targetRange()
        if (range.isEmpty()) return 0
        val length = range.last + 1 - range.first
        val cached = cache.getCachedBytes(key, range.first, length)
        if (cached >= length) return 0
        val gapStart = range.first + cached.coerceAtLeast(0)
        val gapLength = minOf(stepBytes, range.last + 1 - gapStart)
        val spec = DataSpec.Builder()
            .setUri(uri)
            .setPosition(gapStart)
            .setLength(gapLength)
            .setKey(key)
            .build()
        val w = CacheWriter(sourceFactory.createDataSource(), spec, null, null)
        writer = w
        writingFrom = gapStart
        try {
            w.cache()
        } catch (e: InterruptedIOException) {
            // Cancelled by a seek: start again from the new position.
        } catch (e: IOException) {
            if (e.cause !is InterruptedException) throw e
        } finally {
            writer = null
            writingFrom = -1
        }
        return gapLength
    }

    fun stop() {
        job?.cancel()
        job = null
        writer?.cancel()
    }

    private companion object {
        const val MARGIN_BYTES = 4L * 1024 * 1024
    }
}
