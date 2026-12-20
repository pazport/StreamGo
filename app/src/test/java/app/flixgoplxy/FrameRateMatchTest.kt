package app.flixgoplxy

import app.flixgoplxy.player.FrameRateMatch
import app.flixgoplxy.player.FrameRateMatch.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameRateMatchTest {
    private val modes = listOf(
        Mode(1, 1920, 1080, 60f), Mode(2, 1920, 1080, 59.94f), Mode(3, 1920, 1080, 50f),
        Mode(4, 1920, 1080, 24f), Mode(5, 1920, 1080, 23.976f), Mode(6, 3840, 2160, 23.976f),
    )
    private val at60 = modes[0]

    @Test fun films() {
        assertEquals(5, FrameRateMatch.pick(modes, at60, 23.976f)?.id)
        assertEquals(4, FrameRateMatch.pick(modes, at60, 24f)?.id)
    }

    @Test fun pal() = assertEquals(3, FrameRateMatch.pick(modes, at60, 25f)?.id)

    @Test fun tvFrameRates() {
        assertEquals(2, FrameRateMatch.pick(modes, at60, 29.97f)?.id)
        assertNull(FrameRateMatch.pick(modes, at60, 30f)) // 60 Hz already fits
        assertNull(FrameRateMatch.pick(modes, modes[1], 59.94f))
    }

    @Test fun nothingFits() = assertNull(FrameRateMatch.pick(listOf(at60), at60, 23.976f))

    @Test fun alreadyRight() = assertNull(FrameRateMatch.pick(modes, modes[4], 23.976f))
}
