package app.flixgoplxy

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
}
