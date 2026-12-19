package app.flixgoplxy.ui

import app.flixgoplxy.data.Metadata
import app.flixgoplxy.ui.components.posterFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PosterFactsTest {
    @Test fun movie() = assertEquals(
        "2019 · PG-13 · 2h 10m · ★ 7.8",
        posterFacts(Metadata(type = "movie", year = 2019, contentRating = "PG-13", duration = 7_800_000, audienceRating = 7.84)),
    )

    @Test fun episodeLeavesOutTheShowsYear() =
        assertEquals("45m", posterFacts(Metadata(type = "episode", year = 2005, duration = 2_700_000)))

    @Test fun showUsesCriticScoreWhenNoAudienceScore() =
        assertEquals("2005 · ★ 8.0", posterFacts(Metadata(type = "show", year = 2005, rating = 8.0)))

    @Test fun nothingToShow() = assertNull(posterFacts(Metadata(type = "folder")))
}
