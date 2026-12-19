package app.flixgoplxy

import app.flixgoplxy.player.ExternalPlayers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalPlayersTest {
    private val arm64 = listOf("arm64-v8a", "armeabi-v7a", "armeabi")

    @Test fun picksTheDevicesProcessor() {
        val names = listOf("app-default-armeabi-v7a-release.apk", "app-default-arm64-v8a-release.apk",
            "app-default-x86_64-release.apk", "app-default-universal-release.apk")
        assertEquals("app-default-arm64-v8a-release.apk", ExternalPlayers.pickApk(names, arm64))
        assertEquals("app-default-armeabi-v7a-release.apk", ExternalPlayers.pickApk(names, listOf("armeabi-v7a")))
    }

    @Test fun x86IsNotX86_64() {
        val names = listOf("VLC-Android-3.7.1-x86_64.apk", "VLC-Android-3.7.1-x86.apk")
        assertEquals("VLC-Android-3.7.1-x86.apk", ExternalPlayers.pickApk(names, listOf("x86")))
    }

    @Test fun universalThenPlain() {
        assertEquals("a-universal.apk", ExternalPlayers.pickApk(listOf("a-x86.apk", "a-universal.apk"), arm64))
        assertEquals("Just.Player.v0.190.apk", ExternalPlayers.pickApk(listOf("Just.Player.v0.190.apk", "notes.txt"), arm64))
        assertNull(ExternalPlayers.pickApk(listOf("a-x86.apk", "source.zip"), arm64))
    }

    @Test fun readsVideoLansListing() {
        val html = """<a href="VLC-Android-3.7.1-arm64-v8a.apk">x</a> <a href="VLC-Android-3.7.1-arm64-v8a.apk.sha256">y</a>
            <a href="VLC-Android-3.7.1-armeabi-v7a.apk">z</a> <a href="../">up</a>"""
        assertEquals(listOf("VLC-Android-3.7.1-arm64-v8a.apk", "VLC-Android-3.7.1-armeabi-v7a.apk"), ExternalPlayers.vlcApks(html))
        assertEquals("VLC-Android-3.7.1-arm64-v8a.apk", ExternalPlayers.pickApk(ExternalPlayers.vlcApks(html), arm64))
    }
}
