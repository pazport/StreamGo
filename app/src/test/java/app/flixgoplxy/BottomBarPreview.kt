package app.flixgoplxy

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.flixgoplxy.ui.components.BarItem
import app.flixgoplxy.ui.components.CompactBottomBar
import app.flixgoplxy.ui.theme.Flix
import app.flixgoplxy.ui.theme.FlixTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the old and new bottom bars side by side. Runs only with -PpreviewDir=… */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w904dp-h560dp-xhdpi")
class BottomBarPreview {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val tabs = listOf(
        "Home" to Icons.Filled.Home, "Library" to Icons.Filled.VideoLibrary, "Search" to Icons.Filled.Search,
        "Downloads" to Icons.Filled.Download, "Settings" to Icons.Filled.Settings,
    )

    @Test fun renderComparison() {
        val dir = System.getProperty("preview.dir")
        assumeTrue(dir != null)
        rule.setContent {
            FlixTheme {
                Column(Modifier.testTag("root").background(Color(0xFF05070C)).fillMaxWidth()) {
                    Caption("Current: 80dp")
                    FakeRow()
                    NavigationBar(containerColor = Flix.Surface) {
                        tabs.forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(
                                selected = i == 0, onClick = {}, icon = { Icon(icon, null) }, label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = Flix.Cyan, selectedTextColor = Flix.Cyan, indicatorColor = Flix.SurfaceHigh),
                            )
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    Caption("New: 44dp (45% smaller)")
                    FakeRow()
                    CompactBottomBar(tabs.mapIndexed { i, (label, icon) -> BarItem(label, icon, i == 0) {} })
                }
            }
        }
        rule.waitForIdle()
        // Draw the view tree straight into a bitmap, then crop to the composable's bounds.
        val root = rule.activity.window.decorView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(full))
        val b = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInWindow
        val bmp = Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt())
        File(dir!!).mkdirs()
        File(dir, "bottom-bar-comparison.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @androidx.compose.runtime.Composable
    private fun Caption(text: String) =
        Text(text, color = Flix.TextPrimary, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp))

    /** A strip of poster-like cards so the bar is seen in context. */
    @androidx.compose.runtime.Composable
    private fun FakeRow() {
        val colors = listOf(0xFF3B2A1E, 0xFF1D2436, 0xFF1D2436, 0xFF7A3A12, 0xFF3A3A1E, 0xFF1D2436, 0xFF6B4A3A, 0xFF7CC96B)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(36.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            colors.forEach { c ->
                Box(Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).background(Color(c)))
            }
        }
    }
}
