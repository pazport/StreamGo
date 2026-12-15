package app.flixgoplxy

import app.flixgoplxy.data.HomeHubs
import app.flixgoplxy.data.Hub
import app.flixgoplxy.data.Metadata
import org.junit.Assert.assertEquals
import app.flixgoplxy.data.PlexClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Test

class HomeHubsTest {
    private fun hub(title: String, id: String) = Hub(title = title, hubIdentifier = id, metadata = listOf(Metadata(ratingKey = title)))

    @Test fun rowsInHomeOrder() {
        val rows = HomeHubs.order(listOf(
            hub("Recently Released Movies", "movie.recentlyreleased"),
            hub("Popular in Movies", "movie.popular"),
            hub("Recently Added Movies", "home.movies.recent"),
            Hub(title = "Empty", hubIdentifier = "x"),
            hub("Continue Watching", "home.continue"),
            hub("Top Rated", "movie.toprated"),
            hub("Recently Added TV", "home.television.recent"),
            hub("Recently Added Movies", "movie.recentlyadded"),
        ))
        assertEquals(
            listOf("Continue Watching", "Recently Added TV", "Recently Added Movies", "Popular in Movies", "Recently Released Movies", "Top Rated"),
            rows.map { it.title })
    }

    @Test fun tvByIdentifier() = assertEquals(1, HomeHubs.rank(hub("New episodes", "tv.recentlyadded")))

    @Test fun mostPlayedFirst() {
        val items = listOf(Metadata(ratingKey = "a", viewCount = 2), Metadata(ratingKey = "b"), Metadata(ratingKey = "c", viewCount = 9), Metadata(ratingKey = "d", viewCount = 0))
        assertEquals(listOf("c", "a"), HomeHubs.popular(items).map { it.ratingKey })
    }

    /** The whole home load: chosen rows, a row listed without items, and Popular from play counts. */
    @Test fun loadsHomeRows() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = when {
                    path.startsWith("/library/sections?") -> """{"MediaContainer":{"Directory":[{"key":"1","type":"movie","title":"Movies"},{"key":"2","type":"show","title":"TV"}]}}"""
                    path.startsWith("/hubs/continueWatching") -> """{"MediaContainer":{"Hub":[{"title":"Continue Watching","hubIdentifier":"home.continue","Metadata":[{"ratingKey":"9","type":"movie","title":"Half"}]}]}}"""
                    path.startsWith("/hubs/promoted?contentDirectoryID=1,2") -> """{"MediaContainer":{"Hub":[{"title":"Recently Added Movies","hubIdentifier":"home.movies.recent","Metadata":[{"ratingKey":"1","type":"movie","title":"New"}]},{"title":"Recently Added TV","hubIdentifier":"home.television.recent","key":"/hubs/home/recentlyAdded?type=2","size":0}]}}"""
                    path.startsWith("/hubs/home/recentlyAdded") -> """{"MediaContainer":{"Metadata":[{"ratingKey":"3","type":"show","title":"Show"}]}}"""
                    path.startsWith("/hubs?") -> """{"MediaContainer":{"Hub":[{"title":"Recently Added Movies","Metadata":[{"ratingKey":"1","type":"movie","title":"New"}]},{"title":"Top Rated","hubIdentifier":"movie.toprated","Metadata":[{"ratingKey":"4","type":"movie","title":"Best"}]}]}}"""
                    path.startsWith("/library/sections/1/all") -> """{"MediaContainer":{"Metadata":[{"ratingKey":"5","type":"movie","title":"Most","viewCount":7},{"ratingKey":"6","type":"movie","title":"Never"}]}}"""
                    path.startsWith("/library/sections/2/all") -> """{"MediaContainer":{"Metadata":[{"ratingKey":"3","type":"show","title":"Show","viewCount":2}]}}"""
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setBody(body)
            }
        }
        server.start()
        try {
            val rows = runBlocking {
                PlexClient(OkHttpClient()).hubs(PlexClient.Server(server.url("/").toString().trimEnd('/'), "t", "c"))
            }
            assertEquals(listOf("Continue Watching", "Recently Added TV", "Recently Added Movies", HomeHubs.POPULAR_TITLE, "Top Rated"), rows.map { it.title })
            assertEquals(listOf("3"), rows[1].metadata.map { it.ratingKey })
            assertEquals(listOf("5", "3"), rows[3].metadata.map { it.ratingKey })
        } finally {
            server.shutdown()
        }
    }
}
