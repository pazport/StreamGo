package app.flixgoplxy

import app.flixgoplxy.data.PlexClient
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test

class ChildrenParseTest {
    private val json = PlexClient(OkHttpClient()).json

    @Test fun seasonsAsMetadata() {
        val body = """{"MediaContainer":{"size":2,"Metadata":[
            {"ratingKey":"11","type":"season","title":"Season 1","index":1},
            {"ratingKey":"12","type":"season","title":"Season 2","index":2}]}}"""
        assertEquals(listOf("11", "12"), PlexClient.parseItems(json, body).map { it.ratingKey })
    }

    @Test fun seasonsAsDirectoryAndAllEpisodesLeftOut() {
        val body = """{"MediaContainer":{"size":3,"Directory":[
            {"key":"/library/metadata/10/allLeaves","title":"All episodes","leafCount":20},
            {"ratingKey":"11","key":"/library/metadata/11/children","type":"season","title":"Season 1"},
            {"ratingKey":"12","key":"/library/metadata/12/children","type":"season","title":"Season 2"}]}}"""
        val items = PlexClient.parseItems(json, body)
        assertEquals(listOf("11", "12"), items.map { it.ratingKey })
        assertEquals("season", items[0].type)
    }

    @Test fun oneOddEntryDoesNotLoseTheRest() {
        val body = """{"MediaContainer":{"Metadata":[
            {"ratingKey":"21","type":"episode","title":"Pilot","index":1},
            {"ratingKey":"22","type":"episode","title":"Two","index":"not a number"},
            {"ratingKey":"23","type":"episode","title":"Three"}]}}"""
        assertEquals(listOf("21", "23"), PlexClient.parseItems(json, body).map { it.ratingKey })
    }

    @Test fun emptyAnswer() {
        assertEquals(0, PlexClient.parseItems(json, """{"MediaContainer":{"size":0}}""").size)
    }
}
