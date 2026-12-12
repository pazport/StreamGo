package app.flixgoplxy.ui.screens

import app.flixgoplxy.data.Hub
import app.flixgoplxy.data.SavedLists
import app.flixgoplxy.data.MetadataCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.player.PlayerActivity
import app.flixgoplxy.ui.components.LoadView
import app.flixgoplxy.ui.components.PlexImage
import app.flixgoplxy.ui.components.ImageSize
import app.flixgoplxy.ui.components.SectionRow
import app.flixgoplxy.ui.components.rememberServerLoad
import app.flixgoplxy.ui.components.rememberSavedLoad
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import app.flixgoplxy.ui.theme.Flix
import app.flixgoplxy.ui.components.PrimaryButton

@Composable
fun HomeScreen(onOpen: (Metadata) -> Unit) {
    val hubs = rememberSavedLoad(
        "home", kotlinx.serialization.builtins.ListSerializer(Hub.serializer()), Unit,
        seed = { list -> list.forEach { MetadataCache.seed(it.metadata) } },
    ) { app, server -> app.plex.hubs(server) }
    val context = LocalContext.current
    LoadView(hubs) { list ->
        val hero = list.flatMap { it.metadata }.firstOrNull { it.backdropPath != null }
        LazyColumn(Modifier.fillMaxSize()) {
            if (hero != null) item {
                Hero(hero,
                    onPlay = { if (hero.isPlayable) context.startActivity(PlayerActivity.intent(context, hero.ratingKey)) else onOpen(hero) },
                    onInfo = { onOpen(hero) })
            }
            items(list, key = { it.hubIdentifier.ifEmpty { it.title } }) { hub ->
                val wide = hub.hubIdentifier.contains("continue", true) || hub.hubIdentifier.contains("ondeck", true)
                SectionRow(hub.title, hub.metadata, wide, onOpen)
            }
        }
    }
}

@Composable
private fun Hero(item: Metadata, onPlay: () -> Unit, onInfo: () -> Unit) {
    // 16:9, but never taller than ~60% of the screen (wide tablets and TVs).
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val h = minOf(maxWidth * 9f / 16f, screenH * 0.6f)
    val pal = Flix.palette
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(pal.cardRadius * 1.5f)
    // Inset, rounded hero with a hairline edge; fades into the background on the left and bottom.
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(h)
            .clip(shape)
            .then(if (pal.edge.alpha > 0f) Modifier.border(1.dp, pal.edge, shape) else Modifier)
    ) {
        PlexImage(item.backdropPath ?: item.posterPath, ImageSize.BACKDROP_W, ImageSize.BACKDROP_H, Modifier.fillMaxSize(), guid = item.backdropGuid, backdrop = true)
        Box(
            Modifier.fillMaxSize()
                .background(Brush.horizontalGradient(0f to Flix.Background.copy(alpha = 0.92f), 0.5f to Flix.Background.copy(alpha = 0.45f), 1f to Color.Transparent))
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.6f to Color.Transparent, 1f to Flix.Background.copy(alpha = 0.85f)))
        )
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text(item.displayTitle, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.subtitle?.let { Text(it, color = Flix.TextSecondary) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                PrimaryButton(onClick = onPlay) {
                    Icon(Icons.Filled.PlayArrow, null); Text(if (item.progress != null) "Resume" else "Play")
                }
                OutlinedButton(onClick = onInfo) { Icon(Icons.Filled.Info, null); Text(" Details") }
            }
        }
    }
    }
}
