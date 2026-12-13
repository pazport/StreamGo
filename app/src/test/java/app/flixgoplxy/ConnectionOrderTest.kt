package app.flixgoplxy

import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.data.PlexConnection
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionOrderTest {
    private val localHttp = PlexConnection("http://192.168.1.10:32400", local = true, protocol = "http")
    private val localHttps = PlexConnection("https://192-168-1-10.abc.plex.direct:32400", local = true, protocol = "https")
    private val domain = PlexConnection("https://plex.example.co.uk", local = false, protocol = "https")
    private val remoteHttp = PlexConnection("http://81.2.3.4:32400", local = false, protocol = "http")
    private val relay = PlexConnection("https://1-2-3-4.abc.plex.direct:8443", relay = true, protocol = "https")

    private fun order(vararg c: PlexConnection) = PlexClient.preferred(c.toList()).map { it.uri }

    @Test
    fun httpsComesBeforeHttp() {
        assertEquals(
            listOf(localHttps.uri, domain.uri, localHttp.uri, remoteHttp.uri, relay.uri),
            order(relay, remoteHttp, localHttp, domain, localHttps),
        )
    }

    @Test
    fun ownDomainBeatsLocalHttp() {
        assertEquals(listOf(domain.uri, localHttp.uri), order(localHttp, domain))
    }

    @Test
    fun httpsFromTheAddressWhenProtocolIsMissing() {
        assertEquals(listOf(domain.uri, localHttp.uri), order(localHttp.copy(protocol = ""), domain.copy(protocol = "")))
    }

    @Test
    fun answersWithoutWaitingForSlowConnections() {
        // Best one answered: use it, whatever the others are doing.
        assertEquals(0, PlexClient.chooseConnection(listOf(true, null, null), graceOver = false))
        // A worse one answered while a better one is still trying: wait, until the grace is over.
        assertEquals(null, PlexClient.chooseConnection(listOf(null, true), graceOver = false))
        assertEquals(1, PlexClient.chooseConnection(listOf(null, true), graceOver = true))
        // Every better one failed: no need to wait.
        assertEquals(2, PlexClient.chooseConnection(listOf(false, false, true, null), graceOver = false))
        assertEquals(-1, PlexClient.chooseConnection(listOf(false, false), graceOver = false))
        assertEquals(null, PlexClient.chooseConnection(listOf(false, null), graceOver = true))
    }

    @Test
    fun readsCustomAccessUrls() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val body = """{"MediaContainer":{"size":2,"Setting":[
            {"id":"FriendlyName","value":"FLIXGO"},
            {"id":"customConnections","value":"https://plex.flixgo.co.uk:443, http://116.202.213.215:42400"}]}}"""
        assertEquals(listOf("https://plex.flixgo.co.uk:443", "http://116.202.213.215:42400"), PlexClient.parseCustomConnections(json, body))
        assertEquals(emptyList<String>(), PlexClient.parseCustomConnections(json, """{"MediaContainer":{"Setting":[{"id":"customConnections","value":""}]}}"""))
        assertEquals(emptyList<String>(), PlexClient.parseCustomConnections(json, "<html>401</html>"))
    }

    @Test
    fun ownDomainBeatsPlainAddressAndPlexDirect() {
        val ip = PlexConnection("http://116.202.213.215:42400", local = false, protocol = "http")
        val direct = PlexConnection("https://116-202-213-215.abc.plex.direct:42400", local = false, protocol = "https")
        val all = PlexClient.withExtra(listOf(ip, direct), listOf("https://plex.flixgo.co.uk:443", "http://116.202.213.215:42400/"))
        assertEquals(3, all.size) // the IP address isn't added twice
        assertEquals(listOf("https://plex.flixgo.co.uk:443", direct.uri, ip.uri), PlexClient.preferred(all).map { it.uri })
        assertEquals(true, PlexClient.sameAddress("https://Plex.FlixGo.co.uk:443/", "https://plex.flixgo.co.uk"))
    }

    @Test
    fun tokenGoesInTheAddressForServers() {
        assertEquals("https://plex.flixgo.co.uk/library/sections/19/all?sort=titleSort&X-Plex-Token=abc",
            PlexClient.withTokenInUrl("https://plex.flixgo.co.uk/library/sections/19/all?sort=titleSort", "abc"))
        assertEquals("https://plex.flixgo.co.uk/:/prefs?X-Plex-Token=abc", PlexClient.withTokenInUrl("https://plex.flixgo.co.uk/:/prefs", "abc"))
        // Already there, no token, or plex.tv: unchanged.
        assertEquals("https://x/a?X-Plex-Token=abc", PlexClient.withTokenInUrl("https://x/a?X-Plex-Token=abc", "abc"))
        assertEquals("https://x/a", PlexClient.withTokenInUrl("https://x/a", null))
        assertEquals("https://plex.tv/api/v2/resources?includeHttps=1", PlexClient.withTokenInUrl("https://plex.tv/api/v2/resources?includeHttps=1", "abc"))
        assertEquals("https://metadata.provider.plex.tv/library/metadata/1", PlexClient.withTokenInUrl("https://metadata.provider.plex.tv/library/metadata/1", "abc"))
    }

    @Test
    fun imageKeepsItsNameWhenTheAddressChanges() {
        val viaIp = PlexClient.Server("http://116.202.213.215:42400", "tok1", "c", "machine1")
        val viaDomain = PlexClient.Server("https://plex.flixgo.co.uk", "tok2", "c", "machine1")
        val path = "/photo/:/transcode?width=300&height=450&url=%2Flibrary%2Fmetadata%2F5%2Fthumb%2F1"
        val a = PlexClient.imageCacheKey(viaIp.uri + path + "&X-Plex-Token=tok1", viaIp)
        val b = PlexClient.imageCacheKey(viaDomain.uri + path + "&X-Plex-Token=tok2", viaDomain)
        assertEquals(a, b)
        assertEquals("plex-image:machine1$path", a)
        // Another server's picture at the same path is kept apart.
        val other = PlexClient.Server("https://plex.flixgo.co.uk", "tok2", "c", "machine2")
        assertEquals(false, a == PlexClient.imageCacheKey(other.uri + path + "&X-Plex-Token=tok2", other))
        assertEquals("https://image.tmdb.org/x.jpg", PlexClient.imageCacheKey("https://image.tmdb.org/x.jpg", viaIp))
    }

    @Test fun identityFromJsonOrXml() {
        assertEquals("abc", PlexClient.identityOf("""{"MediaContainer":{"size":0,"claimed":true,"machineIdentifier":"abc","version":"1"}}"""))
        assertEquals("282f", PlexClient.identityOf("""<MediaContainer size="0" claimed="1" machineIdentifier="282f" version="1.43"/>"""))
        assertEquals(null, PlexClient.identityOf("<html>401</html>"))
    }

    @Test fun addressSharedBetweenServersIsSkipped() {
        // A domain spreading requests over three servers, as seen on a real setup.
        assertEquals(false, PlexClient.sameServer(listOf("1edb", "282f", "1edb", "8388", "282f"), "1edb"))
        assertEquals(true, PlexClient.sameServer(listOf("1edb", "1edb", null, "1edb", "1edb"), "1edb"))
        assertEquals(false, PlexClient.sameServer(listOf(null, null), "1edb"))
        assertEquals(true, PlexClient.sameServer(listOf("anything"), ""))
        assertEquals(true, PlexClient.sameServer(listOf(""), "1edb"))
    }
}
