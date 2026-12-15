package app.flixgoplxy

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.test.core.app.ApplicationProvider
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.player.DiskReadAhead
import app.flixgoplxy.player.Fallback
import app.flixgoplxy.player.ParallelHttpDataSource
import app.flixgoplxy.player.PlaybackMode
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FourKPlaybackTest {

    // ---- Disk buffer ----

    private fun cacheIn(dir: File) = SimpleCache(dir, NoOpCacheEvictor(),
        StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext()))

    private fun readFromCacheOnly(cache: SimpleCache, key: String, uri: String, pos: Long, len: Int): ByteArray {
        // No upstream: this fails if the bytes aren't on disk.
        val ds = CacheDataSource(cache, null)
        ds.open(DataSpec.Builder().setUri(uri).setKey(key).setPosition(pos).setLength(len.toLong()).build())
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < len) {
            val n = ds.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, n)
        }
        ds.close()
        return out.toByteArray()
    }

    @Test fun diskBuffer_fillsTargetAheadOfPlayhead_andFollowsSeeks() {
        val mb = 1024 * 1024
        val srv = RangeServer(20 * mb, delayMs = 0)
        val dir = Files.createTempDirectory("cache").toFile()
        val cache = cacheIn(dir)
        try {
            val factory = CacheDataSource.Factory().setCache(cache)
                .setUpstreamDataSourceFactory(ParallelHttpDataSource.Factory(OkHttpClient(), { 4 }))
            // 20 MB over 100 s = 200 KB/s; 30 s ahead = 6 MB (+ 4 MB margin).
            val ra = DiskReadAhead(cache, factory, Uri.parse(srv.url()), "k", 20L * mb, 100_000, 30,
                maxBytes = 1024L * mb, stepBytes = 3L * mb)
            val first = ra.targetRange()
            assertEquals(0L, first.first)
            assertEquals(ra.bytesPerSecond * 30 + 4L * mb, first.last + 1) // ≈ 10 MB
            var steps = 0
            while (ra.fillOnce() > 0) steps++
            assertTrue("expected several steps, got $steps", steps >= 3)
            val n1 = (first.last + 1).toInt()
            assertEquals(n1.toLong(), cache.getCachedBytes("k", 0, n1.toLong()))
            assertArrayEquals(srv.data.copyOfRange(0, n1), readFromCacheOnly(cache, "k", srv.url(), 0, n1))
            val end = cache.getCachedSpans("k").maxOf { it.position + it.length }
            assertEquals("nothing past the target should be fetched", n1.toLong(), end)
            assertEquals(n1 / ra.bytesPerSecond, ra.secondsOnDisk()) // ≈ 50 s

            // Seek to 60 s (≈12 MB): the target moves to ≈8–18 MB and is fetched from there.
            ra.onPlayhead(60_000)
            val second = ra.targetRange()
            assertTrue(second.first > 7L * mb && second.last < 19L * mb)
            while (ra.fillOnce() > 0) Unit
            val end2 = second.last + 1
            assertEquals(end2, cache.getCachedBytes("k", 0, end2))
            assertArrayEquals(srv.data.copyOfRange(second.first.toInt(), end2.toInt()),
                readFromCacheOnly(cache, "k", srv.url(), second.first, (end2 - second.first).toInt()))
        } finally {
            cache.release(); dir.deleteRecursively(); srv.close()
        }
    }

    @Test fun diskBuffer_capsBytesForVeryHighBitrates() {
        val mb = 1024L * 1024
        val dir = Files.createTempDirectory("cache").toFile()
        val cache = cacheIn(dir)
        try {
            // 80 GB over 2 h ≈ 11 MB/s; 120 s would be 1.3 GB, capped to 500 MB.
            val ra = DiskReadAhead(cache, CacheDataSource.Factory().setCache(cache), Uri.parse("http://x/y"), "k",
                80_000 * mb, 7_200_000, 120, maxBytes = 500 * mb)
            ra.playheadMs = 3_600_000
            val r = ra.targetRange()
            assertEquals(500 * mb + 4 * mb, r.last + 1 - r.first)
        } finally {
            cache.release(); dir.deleteRecursively()
        }
    }

    // ---- Automatic fallback ----

    private fun group(mime: String, support: Int) = Tracks.Group(
        TrackGroup(Format.Builder().setSampleMimeType(mime).build()), false, intArrayOf(support), booleanArrayOf(false))

    @Test fun tracks_unplayableAudio_convertsAudioOnly() {
        val tracks = Tracks(listOf(
            group(MimeTypes.VIDEO_H265, C.FORMAT_HANDLED),
            group(MimeTypes.AUDIO_TRUEHD, C.FORMAT_UNSUPPORTED_SUBTYPE),
        ))
        assertEquals(PlaybackMode.CONVERT_AUDIO, Fallback.fromTracks(PlaybackMode.DIRECT, tracks)?.first)
    }

    @Test fun tracks_noVideoDecoder_convertsAll() {
        val tracks = Tracks(listOf(
            group(MimeTypes.VIDEO_AV1, C.FORMAT_UNSUPPORTED_SUBTYPE),
            group(MimeTypes.AUDIO_AAC, C.FORMAT_HANDLED),
        ))
        assertEquals(PlaybackMode.CONVERT_ALL, Fallback.fromTracks(PlaybackMode.DIRECT, tracks)?.first)
    }

    @Test fun tracks_videoExceedingCapabilities_stillTriesDirect() {
        val tracks = Tracks(listOf(
            group(MimeTypes.VIDEO_H265, C.FORMAT_EXCEEDS_CAPABILITIES),
            group(MimeTypes.AUDIO_E_AC3, C.FORMAT_HANDLED),
        ))
        assertNull(Fallback.fromTracks(PlaybackMode.DIRECT, tracks))
        assertNull("only direct play is judged by tracks", Fallback.fromTracks(PlaybackMode.CONVERT_AUDIO, Tracks(listOf(
            group(MimeTypes.VIDEO_AV1, C.FORMAT_UNSUPPORTED_SUBTYPE)))))
    }

    @Test fun errors_stepUpOneLevelAtATime() {
        val videoFail = ExoPlaybackException.createForRenderer(RuntimeException("x"), "video", 0,
            Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).build(), C.FORMAT_EXCEEDS_CAPABILITIES, false,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)
        val audioFail = ExoPlaybackException.createForRenderer(RuntimeException("x"), "audio", 1,
            Format.Builder().setSampleMimeType(MimeTypes.AUDIO_DTS_HD).build(), C.FORMAT_HANDLED, false,
            PlaybackException.ERROR_CODE_DECODING_FAILED)
        val sinkFail = PlaybackException("sink", null, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)
        val network = PlaybackException("net", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)

        assertEquals(PlaybackMode.CONVERT_ALL, Fallback.fromError(PlaybackMode.DIRECT, videoFail)?.first)
        assertEquals(PlaybackMode.CONVERT_AUDIO, Fallback.fromError(PlaybackMode.DIRECT, audioFail)?.first)
        assertEquals(PlaybackMode.CONVERT_AUDIO, Fallback.fromError(PlaybackMode.DIRECT, sinkFail)?.first)
        assertEquals(PlaybackMode.CONVERT_ALL, Fallback.fromError(PlaybackMode.CONVERT_AUDIO, videoFail)?.first)
        assertNull(Fallback.fromError(PlaybackMode.CONVERT_ALL, videoFail))
        assertNull(Fallback.fromError(PlaybackMode.USER_QUALITY, videoFail))
        assertNull("network errors aren't a format problem", Fallback.fromError(PlaybackMode.DIRECT, network))
    }

    // ---- Server conversion URLs ----

    @Test fun conversionUrls_keepVideoOrConvertIt() {
        val plex = PlexClient(OkHttpClient())
        val srv = PlexClient.Server("http://10.0.0.2:32400", "tok", "cid")
        val item = Metadata(ratingKey = "42")
        val audioOnly = plex.transcodeUrl(srv, item, 200_000, 0, copyVideo = true, copyAudio = false, audioCodec = "eac3").toHttpUrl()
        assertEquals("1", audioOnly.queryParameter("directStream"))
        assertEquals("0", audioOnly.queryParameter("directStreamAudio"))
        assertNull(audioOnly.queryParameter("videoResolution"))
        val extra = audioOnly.queryParameter("X-Plex-Client-Profile-Extra")!!
        assertTrue(extra, "videoCodec=hevc" in extra && "audioCodec=eac3" in extra && "audio.channels" in extra)

        val all = plex.transcodeUrl(srv, item, 20_000, 0, copyVideo = false, copyAudio = false,
            maxResolution = "1920x1080", audioCodec = "aac").toHttpUrl()
        assertEquals("0", all.queryParameter("directStream"))
        assertEquals("1920x1080", all.queryParameter("videoResolution"))
        assertEquals("20000", all.queryParameter("maxVideoBitrate"))
        assertEquals("/library/metadata/42", all.queryParameter("path"))
    }

    @Test fun keepOriginalAudio_copiesTheFilesCodec() {
        val plex = PlexClient(OkHttpClient())
        val srv = PlexClient.Server("http://10.0.0.2:32400", "tok", "cid")
        val item = Metadata(ratingKey = "42")
        val url = plex.transcodeUrl(srv, item, 8_000, 0, copyVideo = false, copyAudio = false,
            audioCodec = "aac", keepAudioCodec = "TrueHD").toHttpUrl()
        assertEquals("1", url.queryParameter("directStreamAudio"))
        val extra = url.queryParameter("X-Plex-Client-Profile-Extra")!!
        assertTrue(extra, "audioCodec=truehd" in extra && "scopeName=truehd" in extra)
    }
}
