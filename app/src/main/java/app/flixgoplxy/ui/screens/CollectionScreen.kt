package app.flixgoplxy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.MetadataCache
import app.flixgoplxy.ui.components.LoadView
import app.flixgoplxy.ui.components.rememberServerLoad

/** A collection (everything in it, in release order) or a playlist (in its own order). */
@Composable
fun CollectionScreen(title: String, ratingKey: String, playlist: Boolean = false, onOpen: (Metadata) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.4f))) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Text(title.ifBlank { if (playlist) "Playlist" else "Collection" }, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 12.dp))
        }
        val items = rememberServerLoad("collection-$ratingKey", ratingKey) { app, server ->
            (if (playlist) app.plex.playlistItems(server, ratingKey) else app.plex.collectionItems(server, ratingKey)).also { MetadataCache.seed(it) }
        }
        LoadView(items) { PosterGrid(it, onOpen) }
    }
}
