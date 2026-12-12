package app.flixgoplxy

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.flixgoplxy.ui.components.BarItem
import app.flixgoplxy.ui.components.CompactBottomBar
import app.flixgoplxy.ui.components.FocusCard
import app.flixgoplxy.ui.components.PrimaryButton
import app.flixgoplxy.ui.screens.Logo
import app.flixgoplxy.ui.screens.ThemePicker
import app.flixgoplxy.ui.theme.Flix
import app.flixgoplxy.ui.theme.FlixTheme
import app.flixgoplxy.ui.theme.Themes
import app.flixgoplxy.ui.theme.flixBackdrop
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the real theme components, one image per theme. Runs only with -PpreviewDir=… */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h760dp-mdpi")
class ThemePreview {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val tabs = listOf(
        "Home" to Icons.Filled.Home, "Library" to Icons.Filled.VideoLibrary, "Search" to Icons.Filled.Search,
        "Downloads" to Icons.Filled.Download, "Settings" to Icons.Filled.Settings,
    )
    private val posters = listOf(0xFFF97316 to 0xFF7C2D12, 0xFF22D3EE to 0xFF1E3A8A, 0xFFA3E635 to 0xFF14532D,
        0xFFF472B6 to 0xFF581C87, 0xFFFDE047 to 0xFFA16207, 0xFF94A3B8 to 0xFF1E293B, 0xFF60A5FA to 0xFF312E81)

    @Test fun renderAll() {
        val dir = System.getProperty("preview.dir")
        assumeTrue(dir != null)
        var theme by mutableStateOf(Themes.DEFAULT_ID)
        rule.setContent { FlixTheme(theme) { Screen() } }
        File(dir!!).mkdirs()
        Themes.all.forEach { t ->
            rule.runOnIdle { theme = t.id }
            rule.waitForIdle()
            val root = rule.activity.window.decorView
            val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(full))
            val b = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInWindow
            val bmp = Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt())
            File(dir, "app-theme-${t.id}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Composable
    private fun Screen() {
        Column(Modifier.testTag("root").fillMaxSize().flixBackdrop()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(); Spacer(Modifier.weight(1f))
                Box(Modifier.size(34.dp).clip(CircleShape).background(Flix.Accent), contentAlignment = Alignment.Center) { Text("J", color = Color.White) }
            }
            // Hero stand-in (artwork is a gradient here).
            Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(190.dp)
                .clip(RoundedCornerShape(Flix.palette.cardRadius * 1.5f))
                .background(Brush.linearGradient(listOf(Color(0xFF0B1020), Color(0xFF3B82F6), Color(0xFFA855F7))))) {
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Flix.Background.copy(alpha = 0.92f), 0.5f to Flix.Background.copy(alpha = 0.45f), 1f to Color.Transparent)))
                Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                    Text("Northern Lights", style = MaterialTheme.typography.headlineMedium)
                    Text("S3 · E7 — The Signal", color = Flix.TextSecondary)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(onClick = {}) { Icon(Icons.Filled.PlayArrow, null); Text("Resume S3 · E7") }
                        OutlinedButton(onClick = {}) { Text("Details") }
                    }
                }
            }
            Text("Recently added", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                posters.forEach { (a, b) ->
                    FocusCard(onClick = {}, modifier = Modifier.width(96.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(Brush.linearGradient(listOf(Color(a), Color(b)))))
                    }
                }
            }
            Text("Theme", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp))
            Box(Modifier.padding(horizontal = 16.dp)) { ThemePicker(Flix.palette.id) {} }
            Spacer(Modifier.weight(1f))
            CompactBottomBar(tabs.mapIndexed { i, (label, icon) -> BarItem(label, icon, i == 0) {} })
        }
    }
}
