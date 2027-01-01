package app.flixgoplxy

import androidx.test.core.app.ApplicationProvider
import app.flixgoplxy.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Each service (Plex, Jellyfin, Emby) keeps its own sign-in while another is in use. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServiceSwitchTest {
    @Test fun eachServiceKeepsItsSignIn() = runBlocking {
        val settings = SettingsStore(ApplicationProvider.getApplicationContext())
        settings.signOut()
        settings.switchService("plex")
        settings.switchService("jellyfin")
        settings.signOut()
        settings.switchService("plex")

        // Signed in to Plex, with a server.
        settings.setUserToken("plex-account")
        settings.setServer("Home Plex", "https://plex.example:32400", "plex-server", "pid")
        assertEquals(mapOf("plex" to "Home Plex"), settings.signedInServices())

        // Jellyfin: not signed in yet, and Plex put aside.
        settings.switchService("jellyfin")
        var s = settings.current()
        assertFalse(s.isSignedIn)
        assertEquals("jellyfin", s.serverKind)
        settings.setUserToken("jf-token")
        settings.setServer("Jelly", "http://192.168.1.20:8096", "jf-token", "jid", "jellyfin", "uid")
        assertEquals(mapOf("plex" to "Home Plex", "jellyfin" to "Jelly"), settings.signedInServices())

        // Back to Plex: its sign-in as it was.
        settings.switchService("plex")
        s = settings.current()
        assertEquals("plex-account", s.userToken)
        assertEquals("https://plex.example:32400", s.serverUri)
        assertEquals("plex-server", s.serverToken)
        assertFalse(s.isJellyfin)
        assertEquals("plex", settings.lastService())

        // And Jellyfin's.
        settings.switchService("jellyfin")
        s = settings.current()
        assertTrue(s.isJellyfin && s.hasServer)
        assertEquals("uid", s.serverUserId)
        assertEquals("http://192.168.1.20:8096", s.serverUri)

        // Signing out of Jellyfin leaves Plex signed in.
        settings.signOut()
        assertEquals(mapOf("plex" to "Home Plex"), settings.signedInServices())
        settings.switchService("jellyfin")
        assertNull(settings.current().userToken)
        settings.switchService("plex")
        assertEquals("plex-account", settings.current().userToken)
    }
}
