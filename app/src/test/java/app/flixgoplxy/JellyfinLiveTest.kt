package app.flixgoplxy

import app.flixgoplxy.data.PlexClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The Jellyfin/Emby support against a real server, when JF_URL (and JF_USER, JF_PASSWORD,
 * JF_KIND) are set: signing in, then every call the screens and player make, through
 * PlexClient as the app does. Skipped otherwise.
 */
class JellyfinLiveTest {
    private val url = System.getenv("JF_URL")
    private val http = OkHttpClient()
    private val plex = PlexClient(http)

    private fun server(): PlexClient.Server = runBlocking {
        assumeTrue("JF_URL not set", url != null)
        val info = plex.jf.publicInfo(url!!)
        val auth = plex.jf.signIn(url, "test-client", "1.0", "Test", System.getenv("JF_USER") ?: "tester", System.getenv("JF_PASSWORD") ?: "testpass")
        assertTrue(auth.accessToken.isNotBlank())
        PlexClient.Server(url, auth.accessToken, "test-client", info.id, System.getenv("JF_KIND") ?: PlexClient.KIND_JELLYFIN, auth.user.id)
    }

    private fun status(u: String, range: Boolean = false): Pair<Int, String> =
        http.newCall(Request.Builder().url(u).apply { if (range) header("Range", "bytes=0-99") }.build()).execute().use { it.code to (it.header("Content-Type") ?: "") }

    @Test
    fun browseAndPlay() = runBlocking {
        val s = server()
        val sections = plex.sections(s)
        assertEquals(setOf("movie", "show"), sections.map { it.type }.toSet())
        val movies = sections.first { it.type == "movie" }
        val tv = sections.first { it.type == "show" }

        // A library page, sorted, as LibraryBrowse asks for it.
        val (total, page) = plex.libraryPage(s, "/library/sections/${movies.key}/all?type=1&sort=titleSort", 0, 50)
        assertEquals(2, total)
        assertEquals(listOf("Test Movie One", "Test Movie Two"), page.map { it.title })
        val (_, desc) = plex.libraryPage(s, "/library/sections/${movies.key}/all?type=1&sort=titleSort:desc", 0, 50)
        assertEquals("Test Movie Two", desc.first().title)

        // Home rows.
        val hubs = plex.hubs(s)
        assertTrue(hubs.any { it.title.startsWith("Recently Added") && it.metadata.isNotEmpty() })

        // Details: the file, its tracks, and where to play it from.
        val movie = plex.metadata(s, page.first().ratingKey)!!
        assertEquals("movie", movie.type)
        val media = movie.media.first()
        assertEquals("h264", media.videoCodec)
        assertEquals("aac", media.audioCodec)
        assertEquals(360, media.height)
        assertTrue(media.parts.first().streams.any { it.streamType == 1 } && media.parts.first().streams.any { it.streamType == 2 })
        assertEquals(206 to "video/mp4", status(plex.directUrl(s, media.parts.first()), range = true))
        val hls = plex.transcodeUrl(s, movie, 20_000, 0, copyVideo = true)
        assertTrue(status(hls).second.contains("mpegurl"))
        val poster = plex.imageUrl(s, movie.thumb, 300, 450)
        assertNotNull(poster)
        assertEquals(200, status(poster!!).first)

        // A show's seasons and episodes.
        val (_, shows) = plex.libraryPage(s, "/library/sections/${tv.key}/all?type=2&sort=titleSort", 0, 50)
        val show = shows.first()
        assertEquals("show", show.type)
        val seasons = plex.children(s, show.ratingKey)
        assertEquals("season", seasons.first().type)
        val episodes = plex.children(s, seasons.first().ratingKey)
        assertEquals(3, episodes.size)
        assertEquals(listOf(1, 2, 3), episodes.map { it.index })
        assertEquals("episode", episodes.first().type)
        assertEquals(3, plex.allLeaves(s, show.ratingKey).size)

        // Search.
        assertEquals(listOf("Test Movie Two"), plex.search(s, "two").items.map { it.title })

        // Progress, then watched and unwatched.
        val ep = episodes[1]
        plex.reportTimeline(s, ep, "playing", 5_000, 30_000)
        plex.reportTimeline(s, ep, "playing", 12_000, 30_000)
        plex.reportTimeline(s, ep, "stopped", 12_000, 30_000)
        val resumed = plex.metadata(s, ep.ratingKey)!!
        assertTrue("resume point kept: ${resumed.viewOffset}", (resumed.viewOffset ?: 0) in 10_000..14_000)
        plex.scrobble(s, ep.ratingKey, true)
        assertTrue(plex.metadata(s, ep.ratingKey)!!.isWatched)
        plex.scrobble(s, ep.ratingKey, false)
        assertTrue(!plex.metadata(s, ep.ratingKey)!!.isWatched)
    }
}
