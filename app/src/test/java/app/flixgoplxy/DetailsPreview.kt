package app.flixgoplxy

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.flixgoplxy.data.ContainerResponse
import app.flixgoplxy.data.MetadataCache
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.ui.screens.DetailsScreen
import app.flixgoplxy.ui.theme.FlixTheme
import app.flixgoplxy.ui.theme.Themes
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the details screen with sample data. Runs only with -PpreviewDir=… */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h1500dp-mdpi")
class DetailsPreview {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val json = """
    {"MediaContainer":{"size":1,"Metadata":[{
      "ratingKey":"4211","key":"/library/metadata/4211","type":"movie","title":"The Man Who Would Be King",
      "librarySectionID":1,"studio":"Allied Artists","year":1975,"originallyAvailableAt":"1975-12-17",
      "contentRating":"PG","rating":9.7,"ratingImage":"rottentomatoes://image.rating.ripe",
      "audienceRating":8.9,"audienceRatingImage":"rottentomatoes://image.rating.upright",
      "Media":[{"id":1,"bitrate":62000,"videoResolution":"4k","container":"mkv",
        "Part":[{"id":9,"key":"/library/parts/9/file.mkv","size":58300000000,"container":"mkv",
          "Stream":[
            {"streamType":1,"codec":"hevc","displayTitle":"4K DoVi/HDR10 (HEVC Main 10)","DOVIPresent":true},
            {"id":21,"streamType":2,"codec":"truehd","channels":8,"displayTitle":"English (TRUEHD 7.1)","extendedDisplayTitle":"English (TrueHD Atmos 7.1)","language":"English","languageCode":"eng","default":true},
            {"id":22,"streamType":2,"codec":"ac3","channels":6,"displayTitle":"French (AC3 5.1)","language":"Français","languageCode":"fre"},
            {"id":23,"streamType":2,"codec":"aac","channels":2,"displayTitle":"English (AAC Stereo)","language":"English","languageCode":"eng","title":"Commentary"},
            {"streamType":3,"codec":"srt","displayTitle":"English (SRT)","language":"English"},
            {"streamType":3,"codec":"pgs","displayTitle":"French (PGS)","language":"French"}
          ]}]}],
      "Genre":[{"id":5,"tag":"Adventure"}],
      "Country":[{"id":7,"tag":"United Kingdom"}],
      "Collection":[{"id":31,"tag":"John Huston Collection"}],
      "Director":[{"id":101,"tag":"John Huston","thumb":"https://metadata-static.plex.tv/a/people/huston.jpg"}],
      "Writer":[{"id":102,"tag":"Gladys Hill"},{"id":101,"tag":"John Huston"}],
      "Role":[
        {"id":201,"tag":"Sean Connery","role":"Daniel Dravot","thumb":"https://metadata-static.plex.tv/b/people/connery.jpg"},
        {"id":202,"tag":"Michael Caine","role":"Peachy Carnehan"},
        {"id":101,"tag":"John Huston","role":"Ootah"}
      ]
    }]}}
    """.trimIndent()


    @Test fun renderWhatsNew() {
        val dir = System.getProperty("preview.dir")
        assumeTrue(dir != null)
        val notes = app.flixgoplxy.data.WhatsNew.parse(File(System.getProperty("whatsnew.json") ?: return).readText())
            .filter { it.changes.isNotEmpty() }.take(3)
        rule.mainClock.autoAdvance = false
        rule.setContent { FlixTheme(Themes.DEFAULT_ID) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().then(androidx.compose.ui.Modifier)) {
                app.flixgoplxy.ui.components.WhatsNewDialog(notes, onDismiss = {})
            }
        } }
        rule.mainClock.advanceTimeBy(1_000)
        val bmp = Bitmap.createBitmap(1280, 1000, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(0xFF0B1020.toInt())
        // The dialog is its own window: draw every window's views.
        val roots = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null).let { wmg ->
            @Suppress("UNCHECKED_CAST")
            (wmg.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(wmg) as List<android.view.View>)
        }
        roots.last().draw(canvas)
        File(dir!!).mkdirs()
        File(dir, "whatsnew.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun render() {
        val dir = System.getProperty("preview.dir")
        assumeTrue(dir != null)
        val item = PlexClient(okhttp3.OkHttpClient()).json.decodeFromString<ContainerResponse>(json).container.metadata.single()
        MetadataCache.putFull(item)
        rule.mainClock.autoAdvance = false
        rule.setContent { FlixTheme(Themes.DEFAULT_ID) { DetailsScreen(item.ratingKey, onOpen = {}, onPerson = {}, onBack = {}) } }
        rule.mainClock.advanceTimeBy(3_000)
        val root = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(dir!!).mkdirs()
        File(dir, "details.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
