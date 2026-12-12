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
}
