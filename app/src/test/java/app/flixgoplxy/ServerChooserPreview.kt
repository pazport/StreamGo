package app.flixgoplxy

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import app.flixgoplxy.ui.screens.JellyfinSignInScreen
import app.flixgoplxy.ui.screens.ServerChooserScreen
import app.flixgoplxy.ui.screens.ServerKind
import app.flixgoplxy.ui.theme.FlixTheme
import app.flixgoplxy.ui.theme.Themes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The beta build's first screen: three tiles with names underneath, each opening its
 * sign-in. (Robolectric can't give focus, so the remote's starting tile isn't checked here.) Saves pictures when preview.dir is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-mdpi")
class ServerChooserPreview {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun save(name: String) {
        val dir = System.getProperty("preview.dir") ?: return
        File(dir).mkdirs()
        rule.waitForIdle()
        val root = rule.activity.window.decorView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(full))
        val b = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInWindow
        val bmp = Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt())
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun chooser() {
        var picked by mutableStateOf<ServerKind?>(null)
        rule.setContent {
            FlixTheme(Themes.DEFAULT_ID) { Box(Modifier.testTag("root").fillMaxSize()) { ServerChooserScreen(onPick = { picked = it }) } }
        }
        listOf("Emby", "Plex", "Jellyfin").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        save("beta-chooser")
        rule.onNodeWithContentDescription("Jellyfin").performClick()
        rule.runOnIdle { assertEquals(ServerKind.Jellyfin, picked) }
        rule.onNodeWithContentDescription("Emby").performClick()
        rule.runOnIdle { assertEquals(ServerKind.Emby, picked) }
    }

    @Test fun signIn() {
        rule.setContent {
            FlixTheme(Themes.DEFAULT_ID) { Box(Modifier.testTag("root").fillMaxSize()) { JellyfinSignInScreen(ServerKind.Jellyfin, onSignedIn = {}, onBack = {}) } }
        }
        rule.onNodeWithText("Sign in to your Jellyfin server").assertIsDisplayed()
        save("beta-signin")
    }
}
