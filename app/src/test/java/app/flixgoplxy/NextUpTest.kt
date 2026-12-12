package app.flixgoplxy

import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.NextUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextUpTest {
    private fun ep(s: Int, e: Int, watched: Boolean = false, offset: Long? = null, at: Long? = null) = Metadata(
        ratingKey = "s${s}e$e", type = "episode", title = "Ep $e", parentIndex = s, index = e, duration = 3_600_000,
        viewCount = if (watched) 1 else null, viewOffset = offset, lastViewedAt = at)

    private fun show(vararg eps: Metadata) = eps.toList()

    @Test fun nothingWatched_playsFirstEpisode() {
        val p = NextUp.pick(show(ep(1, 2), ep(1, 1), ep(2, 1)))!!
        assertEquals("s1e1", p.episode.ratingKey); assertEquals(false, p.resume)
    }

    @Test fun lastPlayedUnfinished_isResumed() {
        val p = NextUp.pick(show(ep(1, 1, watched = true, at = 100), ep(1, 2, offset = 600_000, at = 200), ep(1, 3)))!!
        assertEquals("s1e2", p.episode.ratingKey); assertEquals(true, p.resume)
    }

    @Test fun lastPlayedFinished_playsNextEpisode_acrossSeasons() {
        val p = NextUp.pick(show(ep(1, 1, watched = true, at = 100), ep(1, 2, watched = true, at = 300), ep(2, 1)))!!
        assertEquals("s2e1", p.episode.ratingKey); assertEquals(false, p.resume)
    }

    @Test fun markedWatchedLater_winsOverOlderUnfinishedEpisode() {
        // S1E3 half watched long ago; S2E4 marked watched since: carry on from S2E5.
        val p = NextUp.pick(show(ep(1, 3, offset = 100_000, at = 50), ep(2, 4, watched = true, at = 900), ep(2, 5)))!!
        assertEquals("s2e5", p.episode.ratingKey)
    }

    @Test fun rewatchInProgress_isResumed() {
        val p = NextUp.pick(show(ep(1, 1, watched = true, offset = 300_000, at = 500), ep(1, 2, watched = true, at = 100)))!!
        assertEquals("s1e1", p.episode.ratingKey); assertEquals(true, p.resume)
    }

    @Test fun noTimes_usesFurthestPlayedEpisode() {
        val p = NextUp.pick(show(ep(1, 1, watched = true), ep(1, 2, watched = true), ep(1, 3), ep(1, 4)))!!
        assertEquals("s1e3", p.episode.ratingKey)
    }

    @Test fun finishedLastEpisode_goesToFirstUnwatched_elseStartsOver() {
        val gap = NextUp.pick(show(ep(1, 1, watched = true, at = 1), ep(1, 2), ep(1, 3, watched = true, at = 9)))!!
        assertEquals("s1e2", gap.episode.ratingKey)
        val all = NextUp.pick(show(ep(1, 1, watched = true, at = 1), ep(1, 2, watched = true, at = 9)))!!
        assertEquals("s1e1", all.episode.ratingKey); assertEquals(false, all.resume)
    }

    @Test fun specials_onlyWhenResumingOne() {
        assertEquals("s1e1", NextUp.pick(show(ep(0, 1), ep(1, 1), ep(1, 2)))!!.episode.ratingKey)
        assertEquals("s0e1", NextUp.pick(show(ep(0, 1, offset = 5_000, at = 9), ep(1, 1)))!!.episode.ratingKey)
        // Finished a special: carry on with the regular episodes.
        assertEquals("s1e2", NextUp.pick(show(ep(1, 1, watched = true, at = 1), ep(0, 1, watched = true, at = 9), ep(1, 2)))!!.episode.ratingKey)
    }

    @Test fun noEpisodes_noPick() = assertNull(NextUp.pick(emptyList()))
}
