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

class WatchedTickTest {
    @Test fun ticks() {
        val m = app.flixgoplxy.data.Metadata(type = "movie", viewCount = 1)
        assertTrue(m.isWatched)
        assertFalse(m.copy(viewOffset = 5_000, duration = 6_000_000).isWatched)
        assertFalse(app.flixgoplxy.data.Metadata(type = "movie").isWatched)
        assertTrue(app.flixgoplxy.data.Metadata(type = "show", leafCount = 8, viewedLeafCount = 8).isWatched)
        assertFalse(app.flixgoplxy.data.Metadata(type = "season", leafCount = 8, viewedLeafCount = 3).isWatched)
    }
}
