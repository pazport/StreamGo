package app.flixgoplxy

import app.flixgoplxy.data.Directory
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.SearchResults
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchResultsTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    @Test
    fun hubSearch() {
        val body = """{"MediaContainer":{"Hub":[
            {"type":"movie","Metadata":[{"ratingKey":"1","type":"movie","title":"Alien"}]},
            {"type":"show","Metadata":[{"ratingKey":"2","type":"show","title":"Alien Worlds"}]},
            {"type":"actor","Directory":[{"tag":"Sigourney Weaver"}]},
            {"type":"episode","Metadata":[{"ratingKey":"3","type":"episode","title":"Pilot"},{"ratingKey":"1","type":"movie","title":"Alien"}]}]}}"""
        assertEquals(listOf("1", "2", "3"), SearchResults.parse(json, body).map { it.ratingKey })
    }

    @Test
    fun librarySearch() {
        val body = """{"MediaContainer":{"size":3,"SearchResult":[
            {"score":0.9,"Metadata":{"ratingKey":"7","type":"movie","title":"Alien"}},
            {"score":0.5,"Metadata":{"ratingKey":"8","type":"show","title":"Aliens in the Attic"}},
            {"score":0.4,"Directory":{"tag":"Alien","type":"tag"}},
            {"score":0.3,"Metadata":{"ratingKey":"9","type":"artist","title":"Alien Ant Farm"}}]}}"""
        assertEquals(listOf("7", "8"), SearchResults.parse(json, body).map { it.ratingKey })
    }

    @Test
    fun emptyOrBroken() {
        assertEquals(0, SearchResults.parse(json, """{"MediaContainer":{"size":0}}""").size)
        assertEquals(0, SearchResults.parse(json, "<html>").size)
    }

    @Test
    fun artFromAnotherServer() {
        val m = Metadata(ratingKey = "1", thumb = "/library/metadata/1/thumb/9", art = "https://x/y.jpg")
        val out = SearchResults.withServerArt(m, PlexClient.Server("https://plex.example.co.uk", "tok", "c"))
        assertEquals("https://plex.example.co.uk/library/metadata/1/thumb/9?X-Plex-Token=tok", out.thumb)
        assertEquals("https://x/y.jpg", out.art)
    }

    @Test
    fun collectionsAreFound() {
        val body = """{"MediaContainer":{"Hub":[
            {"type":"collection","Metadata":[{"ratingKey":"40","type":"collection","title":"Alien Collection","childCount":4}]}]}}"""
        val got = SearchResults.parse(json, body)
        assertEquals(listOf("40"), got.map { it.ratingKey })
        assertEquals("Collection · 4 titles", got[0].subtitle)
    }

    @Test
    fun choosingAnAnswer() {
        val one = Result.success(listOf(Metadata(ratingKey = "1", type = "movie")))
        val none = Result.success(emptyList<Metadata>())
        val bad = Result.failure<List<Metadata>>(java.io.IOException("x"))
        assertEquals(SearchResults.Mode.HUB, SearchResults.choose(one, null)?.getOrNull()?.mode)
        assertEquals(null, SearchResults.choose(none, null))
        assertEquals(null, SearchResults.choose(null, one))
        assertEquals(SearchResults.Mode.LIBRARY, SearchResults.choose(none, one)?.getOrNull()?.mode)
        assertEquals(SearchResults.Mode.LIBRARY, SearchResults.choose(bad, one)?.getOrNull()?.mode)
        assertEquals(SearchResults.Answer(emptyList(), null), SearchResults.choose(none, bad)?.getOrNull())
        assertEquals(true, SearchResults.choose(bad, bad)?.isFailure)
    }

    @Test
    fun collectionsAsDirectories() {
        val body = """{"MediaContainer":{"Hub":[
            {"type":"movie","Metadata":[{"ratingKey":"1","type":"movie","title":"The Santa Clause"}]},
            {"type":"collection","Directory":[{"ratingKey":"41","key":"/library/collections/41/children","type":"collection","title":"The Santa Clause Collection"}]},
            {"type":"genre","Directory":[{"tag":"Comedy","type":"genre"}]}]}}"""
        assertEquals(listOf("1", "41"), SearchResults.parse(json, body).map { it.ratingKey })
    }

    @Test
    fun collectionsComeFirst() {
        val movie = Metadata(ratingKey = "1", type = "movie")
        val col = Metadata(ratingKey = "41", type = "collection")
        val other = Metadata(ratingKey = "42", type = "collection")
        assertEquals(listOf("41", "42", "1"), SearchResults.merge(listOf(col), listOf(movie, other, col)).map { it.ratingKey })
    }

    @Test
    fun libraryNames() {
        val body = """{"MediaContainer":{"Hub":[{"type":"movie","Metadata":[
            {"ratingKey":"1","type":"movie","title":"The Grinch","librarySectionID":1,"librarySectionTitle":"Kids Movies"},
            {"ratingKey":"2","type":"movie","title":"How the Grinch Stole Christmas","librarySectionID":2}]}]}}"""
        val libs = listOf(Directory(key = "1", title = "Movies"), Directory(key = "2", title = "4K Movies"))
        val named = SearchResults.withLibraryNames(SearchResults.parse(json, body) + Metadata(ratingKey = "3", type = "episode"), libs)
        // The server's own name wins; a missing one comes from the section ID; none stays none.
        assertEquals(listOf("Kids Movies", "4K Movies", null), named.map { it.librarySectionTitle })
    }
}
