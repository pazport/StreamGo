package app.flixgoplxy

import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.data.PlexConnection
import app.flixgoplxy.data.PlexResource
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** An address shared by several servers is passed over for one that is only this server. */
class MixedAddressTest {
    private val servers = mutableListOf<MockWebServer>()

    private fun serve(vararg ids: String): String {
        val n = AtomicInteger()
        val s = MockWebServer()
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path?.startsWith("/identity") == true)
                    MockResponse().setBody("""{"MediaContainer":{"machineIdentifier":"${ids[n.getAndIncrement() % ids.size]}"}}""")
                else MockResponse().setResponseCode(404)
        }
        s.start(); servers += s
        return s.url("/").toString().trimEnd('/')
    }

    @After fun stop() = servers.forEach { it.shutdown() }

    private fun pick(vararg uris: String) = runBlocking {
        PlexClient(OkHttpClient()).pickConnection("c", PlexResource(name = "S", clientIdentifier = "mine", accessToken = "t",
            connections = uris.map { PlexConnection(it, local = false, protocol = "http") }))
    }

    @Test fun sharedAddressSkipped() {
        val shared = serve("mine", "other", "mine", "third")
        val own = serve("mine")
        assertEquals(own, pick(shared, own))
    }

    @Test fun sharedAddressStillUsedWhenNothingElseAnswers() {
        val shared = serve("mine", "other")
        assertEquals(shared, pick(shared, "http://127.0.0.1:1"))
    }

    @Test fun consistentAddressKeepsItsPlace() {
        val first = serve("mine")
        val second = serve("mine")
        assertEquals(first, pick(first, second))
    }
}
