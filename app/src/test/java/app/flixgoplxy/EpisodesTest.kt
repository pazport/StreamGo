package app.flixgoplxy

import app.flixgoplxy.data.Episodes
import app.flixgoplxy.data.MediaInfo
import app.flixgoplxy.data.Media
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.Part
import app.flixgoplxy.data.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodesTest {
    private fun ep(rk: String, s: Int, e: Int) = Metadata(ratingKey = rk, type = "episode", parentIndex = s, index = e)
    private val all = listOf(ep("s1e2", 1, 2), ep("sp1", 0, 1), ep("s2e1", 2, 1), ep("s1e1", 1, 1))

    @Test fun acrossSeasons() {
        val a = Episodes.around(all, "s1e2")
        assertEquals("s1e1", a.previous?.ratingKey)
        assertEquals("s2e1", a.next?.ratingKey)
    }

    @Test fun ends() {
        assertNull(Episodes.around(all, "s1e1").previous)
        assertNull(Episodes.around(all, "s2e1").next)
        assertNull(Episodes.around(all, "missing").next)
    }

    @Test fun subtitles() {
        val item = Metadata(ratingKey = "1", media = listOf(Media(parts = listOf(Part(id = 9, streams = listOf(
            Stream(id = 1, streamType = 3, languageCode = "eng", codec = "srt", key = "/library/streams/1"),
            Stream(id = 2, streamType = 3, languageCode = "fre", codec = "pgs"),
            Stream(id = 3, streamType = 3, languageCode = "eng", codec = "ass", forced = true),
        ))))))
        assertNull(MediaInfo.chosenSubtitle(item))
        val picked = MediaInfo.withSelectedSubtitle(item, 3)
        assertEquals(3L, MediaInfo.chosenSubtitle(picked)?.id)
        assertEquals(1, MediaInfo.embeddedSubtitleOrdinal(picked, MediaInfo.chosenSubtitle(picked)!!))
        assertEquals(-1, MediaInfo.embeddedSubtitleOrdinal(item, MediaInfo.subtitleStreams(item)[0]))
        assertNull(MediaInfo.chosenSubtitle(MediaInfo.withSelectedSubtitle(picked, 0)))
    }
}
