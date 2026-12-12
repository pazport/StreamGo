package app.flixgoplxy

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
        assertFalse(VideoDecoders.isSoftware("OMX.MTK.VIDEO.DECODER.HEVC"))
    }
}
