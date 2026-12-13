package app.flixgoplxy

import app.flixgoplxy.data.Media
import app.flixgoplxy.data.MediaInfo
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.Part
import app.flixgoplxy.data.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaInfoTest {
    private fun movie(res: String, vararg streams: Stream, grandparent: String? = null) = Metadata(
        ratingKey = "1", type = if (grandparent != null) "episode" else "movie", grandparentRatingKey = grandparent,
        media = listOf(Media(videoResolution = res, audioCodec = "aac", audioChannels = 2, parts = listOf(Part(id = 9, streams = streams.toList())))),
    )

    private val video = Stream(id = 1, streamType = 1, codec = "hevc", displayTitle = "4K DoVi/HDR10 (HEVC Main 10)", doviPresent = true)
    private val eng = Stream(id = 2, streamType = 2, codec = "truehd", channels = 8, language = "English", languageCode = "eng",
        displayTitle = "English (TRUEHD 7.1)", extendedDisplayTitle = "English (TrueHD Atmos 7.1)", default = true)
    private val fre = Stream(id = 3, streamType = 2, codec = "ac3", channels = 6, language = "Français", languageCode = "fre")
    private val comm = Stream(id = 4, streamType = 2, codec = "aac", channels = 2, language = "English", languageCode = "eng", title = "Commentary")

    @Test fun quality() {
        assertEquals("4K Dolby Vision", MediaInfo.quality(movie("4k", video)))
        assertEquals("1080p", MediaInfo.quality(movie("1080")))
        assertEquals("1080p HDR", MediaInfo.quality(movie("1080", Stream(streamType = 1, colorTrc = "smpte2084"))))
    }

    @Test fun audioLabels() {
        assertEquals("TrueHD Atmos 7.1", MediaInfo.audioFormat(eng))
        assertEquals("Dolby Digital 5.1", MediaInfo.audioFormat(fre))
        assertEquals("AAC Stereo", MediaInfo.audioFormat(movie("1080").media.first()))
        assertEquals("English · AAC Stereo · Commentary", MediaInfo.trackLabel(comm))
        assertEquals(listOf("English", "Français"), MediaInfo.languages(movie("4k", video, eng, fre, comm)))
        assertEquals("German", MediaInfo.language(Stream(streamType = 2, languageCode = "ger", languageTag = "de")))
    }

    @Test fun chosenTrack() {
        val m = movie("4k", video, eng, fre, comm)
        assertEquals(2L, MediaInfo.chosenAudio(m)?.id)
        val picked = MediaInfo.withSelectedAudio(m, 3)
        assertEquals(3L, MediaInfo.chosenAudio(picked)?.id)
        assertEquals(1, MediaInfo.audioOrdinal(picked, fre))
    }

    @Test fun showLanguageCarriesToOtherEpisodes() {
        val ep = movie("1080", comm.copy(id = 10, title = null, channels = 2), fre.copy(id = 11), comm.copy(id = 12), grandparent = "300")
        // Picked French on another episode: French here too.
        assertEquals(11L, MediaInfo.preferLanguage(ep, "fra")?.id)
        // Picked English: already English, keep it.
        assertNull(MediaInfo.preferLanguage(ep, "eng"))
        // A language this episode doesn't have: keep what it has.
        assertNull(MediaInfo.preferLanguage(ep, "spa"))
        assertEquals("fra", MediaInfo.iso3("fre"))
        assertEquals("fra", MediaInfo.iso3("fr"))
        assertEquals("eng", MediaInfo.iso3("en-GB"))
    }
}
