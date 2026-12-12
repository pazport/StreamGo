package app.flixgoplxy

import app.flixgoplxy.data.ContainerResponse
import app.flixgoplxy.data.DetailsInfo
import app.flixgoplxy.data.PlexClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsInfoTest {

    /** Trimmed from a real /library/metadata/<id> answer. */
    private val json = """
    {"MediaContainer":{"size":1,"Metadata":[{
      "ratingKey":"4211","key":"/library/metadata/4211","type":"movie","title":"The Man Who Would Be King",
      "librarySectionID":1,"studio":"Allied Artists","year":1975,"originallyAvailableAt":"1975-12-17",
      "contentRating":"PG","rating":9.7,"ratingImage":"rottentomatoes://image.rating.ripe",
      "audienceRating":8.9,"audienceRatingImage":"rottentomatoes://image.rating.upright",
      "Media":[{"id":1,"bitrate":62000,"videoResolution":"4k","container":"mkv",
        "Part":[{"id":9,"key":"/library/parts/9/file.mkv","size":58300000000,"container":"mkv",
          "Stream":[
            {"streamType":1,"codec":"hevc","displayTitle":"4K DoVi/HDR10 (HEVC Main 10)"},
            {"streamType":2,"codec":"truehd","displayTitle":"English (TRUEHD 7.1)","language":"English"},
            {"streamType":2,"codec":"ac3","displayTitle":"English (AC3 5.1)","language":"English"},
            {"streamType":3,"codec":"srt","displayTitle":"English (SRT)","language":"English"},
            {"streamType":3,"codec":"pgs","displayTitle":"French (PGS)","language":"French"}
          ]}]}],
      "Genre":[{"id":5,"tag":"Adventure"}],
      "Country":[{"id":7,"tag":"United Kingdom"}],
      "Collection":[{"id":31,"tag":"John Huston Collection"}],
      "Director":[{"id":101,"tag":"John Huston","thumb":"https://metadata-static.plex.tv/a/people/huston.jpg"}],
      "Writer":[{"id":102,"tag":"Gladys Hill"},{"id":101,"tag":"John Huston"}],
      "Role":[
        {"id":201,"tag":"Sean Connery","role":"Daniel Dravot","thumb":"https://metadata-static.plex.tv/b/people/connery.jpg"},
        {"id":202,"tag":"Michael Caine","role":"Peachy Carnehan"},
        {"id":101,"tag":"John Huston","role":"Ootah"}
      ]
    }]}}
    """.trimIndent()

    private val item = PlexClient(okhttp3.OkHttpClient()).json.decodeFromString<ContainerResponse>(json).container.metadata.single()

    @Test fun parsesPeopleCollectionsAndTracks() {
        assertEquals(201L, item.roles.first().id)
        assertEquals("Daniel Dravot", item.roles.first().role)
        assertEquals("John Huston Collection", item.collections.single().tag)
        assertEquals(1, item.librarySectionID)
        assertEquals(5, item.media.single().parts.single().streams.size)
    }

    @Test fun castComesFirstThenCrewWithoutDuplicates() {
        val people = DetailsInfo.people(item)
        assertEquals(listOf("Sean Connery", "Michael Caine", "John Huston", "Gladys Hill"), people.map { it.name })
        assertEquals("Daniel Dravot", people[0].label)
        assertEquals("actor", people[0].kind)
        // John Huston acts here too: listed once, as cast, but picks up his photo from the crew entry.
        assertEquals("Ootah", people[2].label)
        assertTrue(people[2].thumb!!.endsWith("huston.jpg"))
        assertEquals("Writer", people[3].label)
        assertNull(people[1].thumb)
    }

    @Test fun ratingsNameTheirSource() {
        assertEquals(listOf("Rotten Tomatoes 97%", "Audience 89%"), DetailsInfo.ratings(item))
        val imdb = item.copy(rating = 7.8, ratingImage = "imdb://image.rating", audienceRating = null)
        assertEquals(listOf("IMDb 7.8"), DetailsInfo.ratings(imdb))
    }

    @Test fun factsDescribeReleaseAndFile() {
        val facts = DetailsInfo.facts(item).toMap()
        assertEquals("17 December 1975", facts["Released"])
        assertEquals("Allied Artists", facts["Studio"])
        assertEquals("United Kingdom", facts["Country"])
        assertEquals("John Huston", facts["Director"])
        assertEquals("Gladys Hill, John Huston", facts["Writers"])
        assertEquals("4K DoVi/HDR10 (HEVC Main 10)", facts["Video"])
        assertEquals("English (TRUEHD 7.1), English (AC3 5.1)", facts["Audio"])
        assertEquals("English, French", facts["Subtitles"])
        assertEquals("MKV · 58.3 GB · 62 Mbps", facts["File"])
    }

    @Test fun initials() {
        assertEquals("SR", DetailsInfo.initials("Sam Rockwell"))
        assertEquals("RD", DetailsInfo.initials("Rosemarie DeWitt"))
        assertEquals("JH", DetailsInfo.initials("John Paul Huston"))
        assertEquals("M", DetailsInfo.initials("Madonna"))
    }
}
