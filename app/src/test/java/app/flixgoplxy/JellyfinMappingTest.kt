package app.flixgoplxy

import app.flixgoplxy.data.JellyfinApi
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.ui.screens.ServerKind
import app.flixgoplxy.ui.screens.signInProblem
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Jellyfin/Emby answers (saved from a real Jellyfin server) turned into the app's shapes. */
class JellyfinMappingTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private val jf = JellyfinApi(OkHttpClient(), json)
    private val server = PlexClient.Server("http://192.168.1.20:8096/", "tok", "client", "sid", PlexClient.KIND_JELLYFIN, "uid")

    private fun item(name: String) =
        jf.toMetadata(json.decodeFromString<JellyfinApi.Item>(javaClass.getResource("/jellyfin/$name.json")!!.readText()))

    @Test
    fun movie() {
        val m = item("movie")
        assertEquals("movie", m.type)
        assertEquals("Test Movie One", m.title)
        assertEquals(2020, m.year)
        assertEquals("5ef2cc29c0fa2ffb1ebcb7fcfd385479", m.ratingKey)
        assertTrue("duration ${m.duration}", m.duration!! in 29_000L..76_000L)
        val media = m.media.single()
        assertEquals("h264", media.videoCodec)
        assertEquals("aac", media.audioCodec)
        assertEquals("mp4", media.container)
        assertEquals(640, media.width)
        assertEquals("sd", media.videoResolution)
        val part = media.parts.single()
        assertTrue(part.key.startsWith("/Videos/${m.ratingKey}/stream?static=true&MediaSourceId="))
        assertEquals(listOf(1, 2), part.streams.map { it.streamType })
        assertFalse(m.isWatched)
        assertNull(m.progress)
        // Addresses carry the token both ways Jellyfin and Emby read it.
        val direct = PlexClient(OkHttpClient()).directUrl(server, part)
        assertTrue(direct, direct.startsWith("http://192.168.1.20:8096/Videos/") && "api_key=tok" in direct && "ApiKey=tok" in direct)
        // A slow or failed resized poster falls back to the original; cached without the token.
        val candidates = PlexClient(OkHttpClient()).imageCandidates(server, m.thumb, 300, 450)
        assertEquals(2, candidates.size)
        assertTrue("maxWidth=300" in candidates[0] && "maxWidth" !in candidates[1] && "ApiKey=tok" in candidates[1])
        val key = PlexClient.imageCacheKey(candidates[0], server)
        assertTrue(key, "tok" !in key && key.startsWith("plex-image:sid/Items/"))
        val poster = jf.imageUrl(server, m.thumb!!, 300, 450)
        assertTrue(poster, poster.startsWith("http://192.168.1.20:8096/Items/${m.ratingKey}/Images/Primary?tag=") && "maxWidth=300" in poster)
    }

    @Test
    fun episodeAndShow() {
        val e = item("episode")
        assertEquals("episode", e.type)
        assertEquals(1, e.parentIndex)
        assertEquals(1, e.index)
        assertTrue(e.grandparentTitle!!.isNotBlank())
        assertTrue(e.subtitle!!.startsWith("S1 · E1"))
        assertTrue(e.grandparentRatingKey!!.isNotBlank())
        val s = item("show")
        assertEquals("show", s.type)
        assertEquals(3, s.leafCount)
        assertEquals(0, s.viewedLeafCount)
        assertFalse(s.isWatched)
    }

    @Test
    fun watchedAndProgress() {
        val played = jf.toMetadata(JellyfinApi.Item(id = "a", name = "A", type = "Movie", runTimeTicks = 60_000_000_000,
            userData = JellyfinApi.UserData(played = true, playCount = 1)))
        assertTrue(played.isWatched)
        val partWay = jf.toMetadata(JellyfinApi.Item(id = "b", name = "B", type = "Episode", runTimeTicks = 60_000_000_000,
            userData = JellyfinApi.UserData(position = 15_000_000_000)))
        assertEquals(1_500_000L, partWay.viewOffset)
        assertEquals(0.25f, partWay.progress!!, 0.001f)
        val season = jf.toMetadata(JellyfinApi.Item(id = "c", name = "Season 1", type = "Season", childCount = 10,
            userData = JellyfinApi.UserData(unplayed = 0, played = true)))
        assertTrue(season.isWatched)
    }

    @Test
    fun sortsAndAddresses() {
        assertEquals("SortName" to "Ascending", jf.sortBy("titleSort"))
        assertEquals("DateCreated,SortName" to "Descending", jf.sortBy("addedAt:desc"))
        assertEquals("ProductionYear,SortName" to "Descending", jf.sortBy("year:desc"))
        assertEquals("http://192.168.1.20:8096", jf.base("192.168.1.20:8096/"))
        assertEquals("https://media.example.com", jf.base(" https://media.example.com/ "))
        val auth = jf.authValue("dev1", "1.0.96", "Fire TV", "tok")
        assertTrue(auth.startsWith("MediaBrowser Client=\"StreamGo\"") && "DeviceId=\"dev1\"" in auth && "Token=\"tok\"" in auth)
    }

    @Test
    fun serverKinds() {
        assertEquals(listOf("Emby", "Plex", "Jellyfin"), ServerKind.entries.map { it.label })
        assertEquals(ServerKind.Jellyfin, ServerKind.of("jellyfin"))
        assertEquals(ServerKind.Plex, ServerKind.of(null))
        assertTrue(server.isJellyfin)
        assertTrue(server.copy(kind = PlexClient.KIND_EMBY).isJellyfin)
        assertFalse(PlexClient.Server("http://x", "t", "c").isJellyfin)
        assertEquals("The user name or password wasn't accepted.", signInProblem(ServerKind.Emby, java.io.IOException("HTTP 401 for /Users/AuthenticateByName")))
        assertTrue(signInProblem(ServerKind.Jellyfin, java.net.ConnectException()).startsWith("Couldn't reach the server"))
    }
}
