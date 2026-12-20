package app.flixgoplxy

import app.flixgoplxy.player.MpvConfig
import app.flixgoplxy.player.RebufferWatch
import app.flixgoplxy.player.StallDetector
import app.flixgoplxy.player.VideoDecoders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StallDetectorTest {

    @Test fun notStartingWithPlentyBufferedIsReportedOnceAfterTenSeconds() {
        val d = StallDetector()
        repeat(9) { assertNull(d.update(true, false, 25_000, 78_000)) }
        val why = d.update(true, false, 25_000, 78_000)
        assertNotNull(why)
        assertTrue(why!!.contains("78s buffered"))
        assertNull(d.update(true, false, 25_000, 78_000))
    }

    @Test fun ordinaryBufferingIsNotAStall() {
        val d = StallDetector()
        // Little buffered: the network is the problem, not the player.
        repeat(30) { assertNull(d.update(true, false, 25_000, 3_000)) }
        // Paused by the user.
        repeat(30) { assertNull(d.update(false, false, 25_000, 78_000)) }
    }

    @Test fun movingPlaybackIsFineButAFrozenPositionIsNot() {
        val d = StallDetector()
        repeat(30) { i -> assertNull(d.update(true, true, 25_000L + i * 1000, 60_000)) }
        var why: String? = null
        repeat(11) { why = why ?: d.update(true, true, 60_000, 60_000) }
        assertEquals("picture frozen for 10s", why)
    }

    @Test fun progressResetsTheCount() {
        val d = StallDetector()
        repeat(9) { assertNull(d.update(true, false, 0, 20_000)) }
        assertNull(d.update(true, true, 1_000, 20_000))
        repeat(9) { assertNull(d.update(true, false, 1_000, 20_000)) }
    }

    @Test fun softwareDecoderNames() {
        assertTrue(VideoDecoders.isSoftware("c2.android.hevc.decoder"))
        assertTrue(VideoDecoders.isSoftware("OMX.google.h264.decoder"))
        assertFalse(VideoDecoders.isSoftware("c2.amlogic.hevc.decoder"))
        assertTrue(VideoDecoders.isSoftware("OMX.ffmpeg.hevc.decoder"))
        assertTrue(VideoDecoders.isSoftware("c2.ffmpeg.hevc.decoder"))
        assertFalse(VideoDecoders.isSoftware("OMX.MTK.VIDEO.DECODER.HEVC"))
        assertFalse(VideoDecoders.isSoftware("OMX.amlogic.hevc.decoder.awesome2"))
        assertFalse(VideoDecoders.isSoftware("OMX.MTK.VIDEO.DECODER.HEVC"))
    }

    @Test
    fun rebufferingLowersQuality() {
        val w = RebufferWatch()
        var bytes = 0L
        var got: Int? = null
        // 15 Mbps download; runs dry for a second every 10 s.
        for (sec in 0 until 60) {
            bytes += 15_000_000L / 8
            val r = w.update(sec * 1000L, buffering = sec % 10 == 9, bytes = bytes, currentKbps = 0)
            if (r != null) { assertNull(got); got = r }
        }
        // 60% of 15 Mbps = 9 Mbps: 8 Mbps fits.
        assertEquals(8_000, got)
    }

    @Test
    fun rebufferingNeedsSeveralStops() {
        val w = RebufferWatch()
        var bytes = 0L
        for (sec in 0 until 120) {
            bytes += 1_000_000
            assertNull(w.update(sec * 1000L, buffering = sec == 30 || sec == 80, bytes = bytes, currentKbps = 0))
        }
    }

    @Test
    fun qualityLadder() {
        assertEquals(20_000, RebufferWatch.qualityFor(50_000, 0))
        assertEquals(12_000, RebufferWatch.qualityFor(50_000, 20_000))
        assertEquals(2_000, RebufferWatch.qualityFor(1_000, 0))
        assertNull(RebufferWatch.qualityFor(50_000, 2_000))
    }

    @Test
    fun mpvOnlyWhenItCanKeepUp() {
        assertTrue(MpvConfig.worthTrying(hardwareDecoder = false, width = 1920, height = 1080))
        assertFalse(MpvConfig.worthTrying(hardwareDecoder = false, width = 3840, height = 2160))
        assertTrue(MpvConfig.worthTrying(hardwareDecoder = true, width = 3840, height = 2160))
        assertTrue(MpvConfig.worthTrying(hardwareDecoder = false, width = 0, height = 0))
    }
}
