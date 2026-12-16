package app.flixgoplxy

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.flixgoplxy.player.Choice
import app.flixgoplxy.player.ControlsHost
import app.flixgoplxy.player.ControlsState
import app.flixgoplxy.player.Panel
import app.flixgoplxy.player.PlayerControls
import app.flixgoplxy.ui.theme.FlixTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The player's controls over a stand-in picture, with and without a menu. Runs only with -PpreviewDir=… */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class PlayerControlsPreview {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val host = object : ControlsHost {
        override fun togglePause() {}
        override fun seekBy(ms: Long) {}
        override fun seekTo(ms: Long) {}
        override fun stop() {}
        override fun previous() {}
        override fun next() {}
        override fun audioChoices() = listOf(Choice("1", "English · TrueHD Atmos 7.1", true), Choice("2", "French · Dolby Digital 5.1"), Choice("3", "English · AAC Stereo · Commentary"))
        override fun subtitleChoices() = listOf(Choice("0", "Off", true), Choice("5", "English · SRT"), Choice("6", "English · PGS · Forced"))
        override fun pickAudio(id: String) {}
        override fun pickSubtitle(id: String) {}
        override fun pickQuality(kbps: Int) {}
        override fun pickSpeed(speed: Float) {}
        override fun setAutoPlay(on: Boolean) {}
        override fun toggleInfo() {}
        override fun back() {}
    }

    /**
     * The same icons for the Roku channel's player (roku/images/player): white on black here;
     * roku/tools/icons_to_alpha.py turns black into see-through.
     */
    @Test fun exportRokuIcons() {
        val dir = System.getProperty("preview.dir")
        assumeTrue(dir != null)
        val icons = listOf(
            "prev" to Icons.Filled.SkipPrevious, "back10" to Icons.Filled.Replay10, "play" to Icons.Filled.PlayArrow,
            "pause" to Icons.Filled.Pause, "fwd30" to Icons.Filled.Forward30, "next" to Icons.Filled.SkipNext,
            "stop" to Icons.Filled.Stop, "audio" to Icons.Filled.Audiotrack, "subtitles" to Icons.Filled.Subtitles,
            "settings" to Icons.Filled.Tune, "info" to Icons.Filled.Info,
        )
        rule.setContent {
            Row(Modifier.fillMaxSize().background(Color.Black)) {
                icons.forEach { (name, icon) ->
                    Icon(icon, null, tint = Color.White, modifier = Modifier.testTag(name).size(64.dp))
                }
            }
        }
        rule.waitForIdle()
        val root = rule.activity.window.decorView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(full))
        val out = File(dir, "roku-icons").apply { mkdirs() }
        icons.forEach { (name, _) ->
            val b = rule.onNodeWithTag(name).fetchSemanticsNode().boundsInWindow
            val bmp = Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt())
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun render() {
        val dir = System.getProperty("preview.dir")
        assumeTrue(dir != null)
        File(dir!!).mkdirs()
        val state = ControlsState().apply {
            title = "Northern Lights"; subtitle = "S3 E7 · The Signal"
            positionMs = 1_520_000; durationMs = 3_300_000; bufferedMs = 1_900_000
            playing = false; hasPrevious = true; hasNext = true; audioLabel = "English · TrueHD Atmos 7.1"
            loadingPercent = null
            netSpeed = "48.6 Mbps"; connections = 6
            videoHow = "Direct play · HEVC · 4K"; audioHow = "Transcode (TRUEHD → EAC3)"
        }
        rule.setContent {
            FlixTheme("glass") {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0B3B5C), Color(0xFF6B4F2A), Color(0xFF1B1B1B))))) {
                    PlayerControls(state, host)
                }
            }
        }
        fun shot(name: String) {
            rule.mainClock.advanceTimeBy(1000)
            rule.waitForIdle()
            val root = rule.activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bmp))
            File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        shot("player-controls.png")
        rule.runOnIdle { state.panel = Panel.SETTINGS }
        shot("player-settings.png")
        rule.runOnIdle { state.panel = Panel.AUDIO }
        shot("player-audio.png")
        // The spinner never settles, so the clock is stepped by hand from here.
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { state.panel = null; state.hide(); state.loadingPercent = 42 }
        shot("player-loading.png")
    }
}
