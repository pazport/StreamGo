package app.flixgoplxy.data

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class LocalRouteTest {
    private val usual = MockWebServer()
    private val home = MockWebServer()
    private var localUrl: HttpUrl? = null
    private var failed: String? = null

    @Before fun start() {
        usual.start(); home.start()
        localUrl = home.url("/")
    }

    @After fun stop() {
        usual.shutdown(); runCatching { home.shutdown() }
    }

    private fun client(): OkHttpClient {
        // The two fake servers differ by port.
        val main = PlexClient.Server(usual.url("/").newBuilder().host("localhost").build().toString().trimEnd('/'), "t", "c", "srv")
        return OkHttpClient.Builder()
            .addInterceptor(LocalRoute({ main }, { localUrl }, { host, _ -> failed = host; localUrl = null }))
            .build()
    }

    private fun get(c: OkHttpClient, path: String) =
        c.newCall(Request.Builder().url(usual.url(path).newBuilder().host("localhost").build()).build()).execute().use { it.body!!.string() }

    @Test fun usesHomeAddressWhenItAnswers() {
        home.enqueue(MockResponse().setBody("home"))
        assertEquals("home", get(client(), "/library/sections"))
        assertEquals("/library/sections", home.takeRequest().path)
        assertEquals(0, usual.requestCount)
        assertNull(failed)
    }

    @Test fun fallsBackWhenHomeAddressIsDown() {
        home.shutdown()
        usual.enqueue(MockResponse().setBody("usual"))
        usual.enqueue(MockResponse().setBody("usual again"))
        val c = client()
        assertEquals("usual", get(c, "/photo"))
        assertEquals(home.hostName, failed)
        assertEquals("usual again", get(c, "/photo"))
    }

    @Test fun fallsBackOnGatewayError() {
        home.enqueue(MockResponse().setResponseCode(503))
        usual.enqueue(MockResponse().setBody("usual"))
        assertEquals("usual", get(client(), "/x"))
        assertEquals(1, usual.requestCount)
    }

    @Test fun leavesOtherHostsAlone() {
        val other = MockWebServer().apply { start(); enqueue(MockResponse().setBody("other")) }
        val body = client().newCall(Request.Builder().url(other.url("/a")).build()).execute().use { it.body!!.string() }
        assertEquals("other", body)
        assertEquals(0, home.requestCount)
        other.shutdown()
    }
}
