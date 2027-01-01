package app.flixgoplxy

import android.graphics.Bitmap
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import androidx.compose.ui.semantics.getOrNull

/**
 * The real app, signed in to a Jellyfin (or Emby) server at JF_URL: home rows, a library,
 * a show's episodes and search show the server's titles. Skipped when JF_URL isn't set.
 * Saves pictures of each screen when preview.dir is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [34], qualifiers = "w960dp-h1000dp-mdpi")
class JellyfinAppTest {
    companion object {
        private val url: String? = System.getenv("JF_URL")
        @BeforeClass @JvmStatic fun needsServer() = assumeTrue("JF_URL not set", url != null)
    }

    init {
        // Signed in before the activity starts, so it opens on Home.
        if (url != null) runBlocking {
            val app = ApplicationProvider.getApplicationContext<FlixApp>()
            // A speech-to-text app, so the search microphone shows (Robolectric has none).
            val speech = android.content.pm.ResolveInfo().apply {
                activityInfo = android.content.pm.ActivityInfo().apply { packageName = "test.speech"; name = "Speech" }
            }
            org.robolectric.Shadows.shadowOf(app.packageManager).addResolveInfoForIntent(
                android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH), speech)
            app.signInJellyfin(System.getenv("JF_KIND") ?: "jellyfin", url, System.getenv("JF_USER") ?: "tester", System.getenv("JF_PASSWORD") ?: "testpass")
        }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String, timeoutMs: Long = 20_000) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
            if (rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(100)
        }
        save("failed")
        throw AssertionError("\"$text\" didn't appear; screen: " + rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().joinToString { dump(it) }.take(1500))
    }

    private fun save(name: String) {
        val dir = System.getProperty("preview.dir") ?: return
        File(dir).mkdirs()
        rule.waitForIdle()
        val root = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dump(n: androidx.compose.ui.semantics.SemanticsNode): String {
        val t = n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }
        val d = n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString()
        return listOfNotNull(t, d).joinToString("/") + " " + n.children.joinToString(" ") { dump(it) }
    }

    /** Taps the card whose title is [title] (the clickable tile, or the title itself). */
    private fun tapCard(title: String) {
        val card = rule.onAllNodes(androidx.compose.ui.test.hasClickAction() and
            (hasText(title, substring = true) or androidx.compose.ui.test.hasAnyDescendant(hasText(title, substring = true))))
        val found = card.fetchSemanticsNodes()
        if (found.isNotEmpty()) card.onFirst().performClick()
        else {
            // The title sits under the tile: tap the tile just above it (the visible copy).
            val n = rule.onAllNodesWithText(title).fetchSemanticsNodes().first { it.boundsInRoot.width > 0f }
            val b = n.boundsInRoot
            rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(b.center.x, b.top - 60f)) }
        }
        ShadowLooper.idleMainLooper(); rule.waitForIdle()
    }

    @Test fun browse() {
        // Already signed in: straight to Home, without the Plex / Emby / Jellyfin choice.
        waitFor("Recently Added")
        check(rule.onAllNodesWithText("Which would you like to open?").fetchSemanticsNodes().isEmpty())
        waitFor("Test Movie One")
        save("jf-home")

        tapCard("Test Movie One")
        waitFor("Play")
        save("jf-details")
        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("Recently Added TV")

        // A show, then its season's episodes.
        tapCard("Dette er en test show")
        waitFor("3 episodes")
        waitFor("Play S1 · E1")
        save("jf-show")
        tapCard("Season 1")
        waitFor("S01E03")
        save("jf-season")
        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("3 episodes")
        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("Recently Added TV")

        rule.onAllNodesWithText("Library").onFirst().performClick()
        waitFor("Movies")
        waitFor("Test Movie Two")
        save("jf-library")

        rule.onAllNodesWithText("Search").onFirst().performClick()
        waitFor("Search")
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("two")
        waitFor("Test Movie Two")
        save("jf-search")

        // Search by voice: what's "heard" goes into the box and is searched.
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Search by voice")).performClick()
        ShadowLooper.idleMainLooper(); rule.waitForIdle()
        val asked = org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivityForResult
        check(asked.intent.action == android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        org.robolectric.Shadows.shadowOf(rule.activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK,
            android.content.Intent().putStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS, arrayListOf("  test movie   one ")))
        waitFor("test movie one")
        waitFor("Test Movie One")
        save("jf-voice-search")

        // Beta: account picture > Switch servers > Jellyfin opens straight away, still signed in.
        if (BuildConfig.MULTI_SERVER) {
            rule.onNode(androidx.compose.ui.test.hasContentDescription("Account menu")).performClick()
            waitFor("Switch servers")
            waitFor("Jellyfin · vm")
            save("jf-account-menu")
            rule.onAllNodesWithText("Switch servers").onFirst().performClick()
            waitFor("Which would you like to open?")
            waitFor("vm")
            save("jf-chooser")
            rule.onNode(androidx.compose.ui.test.hasContentDescription("Jellyfin")).performClick()
            waitFor("Recently Added")
        }
    }
}
