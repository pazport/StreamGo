package app.flixgoplxy

import app.flixgoplxy.data.Watch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTest {
    @Test fun lastTenPercentCountsAsWatched() {
        assertTrue(Watch.finished(5_400_000, 6_000_000))
        assertFalse(Watch.finished(5_300_000, 6_000_000))
        assertFalse(Watch.finished(100, 0))
    }
}
