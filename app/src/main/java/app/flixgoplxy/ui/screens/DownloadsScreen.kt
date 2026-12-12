package app.flixgoplxy.ui.screens

import app.flixgoplxy.ui.components.ImageSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.flixgoplxy.player.PlayerActivity
import app.flixgoplxy.ui.components.PlexImage
import app.flixgoplxy.ui.components.app
import app.flixgoplxy.ui.theme.Flix

@Composable
fun DownloadsScreen() {
    val app = app()
    val context = LocalContext.current
    val flow = remember { app.downloads.observe() }
    val list by flow.collectAsState(initial = emptyList())
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No downloads yet. Use the download button on any movie or episode.", color = Flix.TextSecondary, modifier = Modifier.padding(32.dp))
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(list, key = { it.info.ratingKey }) { d ->
            ListItem(
                headlineContent = { Text(d.info.title) },
                supportingContent = {
                    when {
                        d.complete -> Text(listOfNotNull(d.info.subtitle, d.file.length().let { "%.1f GB".format(it / 1e9) }).joinToString(" · "))
                        d.failed -> Text("Failed — delete and try again")
                        else -> LinearProgressIndicator(progress = { d.progress ?: 0f }, color = Flix.Primary, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                },
                leadingContent = { PlexImage(d.info.thumb, ImageSize.POSTER_W, ImageSize.POSTER_H, Modifier.width(48.dp).padding(vertical = 2.dp)) },
                trailingContent = {
                    androidx.compose.foundation.layout.Row {
                        if (d.complete) IconButton(onClick = {
                            context.startActivity(PlayerActivity.intent(context, d.info.ratingKey, localFile = d.file))
                        }) { Icon(Icons.Filled.PlayArrow, "Play") }
                        IconButton(onClick = { app.downloads.delete(d.info) }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                },
                colors = ListItemDefaults.colors(containerColor = Flix.Background),
            )
        }
    }
}
