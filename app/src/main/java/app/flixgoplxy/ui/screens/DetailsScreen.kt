package app.flixgoplxy.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.MetadataCache
import app.flixgoplxy.data.NextUp
import app.flixgoplxy.data.Diagnostics
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.layout.size
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import app.flixgoplxy.player.PlayerActivity
import app.flixgoplxy.ui.components.FocusCard
import app.flixgoplxy.ui.components.LoadView
import app.flixgoplxy.ui.components.PlexImage
import app.flixgoplxy.ui.components.ImageSize
import app.flixgoplxy.ui.components.ProgressBar
import app.flixgoplxy.ui.components.SectionRow
import app.flixgoplxy.ui.components.app
import app.flixgoplxy.ui.components.formatDuration
import app.flixgoplxy.ui.components.rememberServerLoad
import app.flixgoplxy.ui.theme.Flix
import kotlinx.coroutines.launch

@Composable
fun DetailsScreen(ratingKey: String, onOpen: (Metadata) -> Unit, onBack: () -> Unit) {
    val app = app()
    // Show what the list already knew straight away; fill in the rest as it arrives.
    var item by remember(ratingKey) { mutableStateOf(MetadataCache.peek(ratingKey)) }
    var children by remember(ratingKey) { mutableStateOf(MetadataCache.childrenOf(ratingKey)) }
    var error by remember(ratingKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(ratingKey) {
        val server = app.server() ?: run { error = "No server selected"; return@LaunchedEffect }
        coroutineScope {
            // Full metadata and children load at the same time.
            val type = item?.type
            val kids = if (type == null || type == "show" || type == "season") async {
                runCatching { app.plex.children(server, ratingKey) }.getOrNull()
            } else null
            if (MetadataCache.fullOrNull(ratingKey) == null) {
                try {
                    app.plex.metadata(server, ratingKey)?.let { MetadataCache.putFull(it); item = it }
                        ?: run { if (item == null) error = "Not found" }
                } catch (e: Exception) {
                    if (item == null) error = e.message ?: "Couldn't load"
                }
            }
            val t = item?.type
            if (t == "show" || t == "season") {
                kids?.await()?.let { MetadataCache.putChildren(ratingKey, it); children = it }
            } else kids?.cancel()
        }
    }

    Box(Modifier.fillMaxSize()) {
        val current = item
        when {
            current != null -> LazyColumn(Modifier.fillMaxSize()) {
                item(key = "header") { Header(current) }
                val kids = children
                when (current.type) {
                    "show" -> item(key = "seasons") {
                        if (kids != null) SectionRow("Seasons", kids, wide = false, onOpen = onOpen) else SmallSpinner()
                    }
                    "season" -> if (kids != null) items(kids, key = { it.ratingKey }) { ep -> EpisodeRow(ep) { onOpen(ep) } }
                        else item(key = "loading") { SmallSpinner() }
                }
                item(key = "end") { Spacer(Modifier.height(32.dp)) }
            }
            error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Couldn't load: $error", color = Flix.TextSecondary)
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(color = Flix.Cyan)
            }
        }
        IconButton(onClick = onBack, modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.4f))) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
        }
    }
}

@Composable
private fun Header(item: Metadata) {
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 700.dp
        val fullW = maxWidth
        if (wide) {
            // Tablet / TV: artwork fills the top of the screen, details sit on top of it.
            val h = minOf(maxWidth * 9f / 16f, screenH * 0.85f)
            Box(Modifier.fillMaxWidth().height(h)) {
                PlexImage(item.backdropPath ?: item.posterPath, ImageSize.BACKDROP_W, ImageSize.BACKDROP_H, Modifier.fillMaxSize(), guid = item.backdropGuid, backdrop = true)
                Box(Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0f to Flix.Background, 0.55f to Flix.Background.copy(alpha = 0.6f), 1f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.6f to Color.Transparent, 1f to Flix.Background)))
                Row(Modifier.align(Alignment.BottomStart).padding(start = 32.dp, end = 32.dp, bottom = 24.dp)) {
                    PlexImage(item.posterPath, ImageSize.POSTER_W, ImageSize.POSTER_H, Modifier.width(170.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)), guid = item.posterGuid)
                    Column(Modifier.padding(start = 24.dp).widthIn(max = 640.dp)) {
                        TitleBlock(item)
                        Spacer(Modifier.height(14.dp))
                        PlayActions(item)
                        Spacer(Modifier.height(14.dp))
                        Summary(item, maxLines = 5)
                    }
                }
            }
            Column(Modifier.padding(horizontal = 32.dp)) { Extras(item) }
        } else {
            // Phone: artwork on top, details below.
            Column {
                Box(Modifier.fillMaxWidth().height(minOf(fullW * 9f / 16f, screenH * 0.45f))) {
                    PlexImage(item.backdropPath ?: item.posterPath, ImageSize.BACKDROP_W, ImageSize.BACKDROP_H, Modifier.fillMaxSize(), guid = item.backdropGuid, backdrop = true)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Flix.Background)))
                }
                Row(Modifier.padding(horizontal = 16.dp)) {
                    PlexImage(item.posterPath, ImageSize.POSTER_W, ImageSize.POSTER_H, Modifier.width(110.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)), guid = item.posterGuid)
                    Column(Modifier.padding(start = 14.dp)) { TitleBlock(item) }
                }
                Column(Modifier.padding(16.dp)) {
                    PlayActions(item)
                    Spacer(Modifier.height(14.dp))
                    Summary(item, maxLines = Int.MAX_VALUE)
                    Extras(item)
                }
            }
        }
    }
}

@Composable
private fun SmallSpinner() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        androidx.compose.material3.CircularProgressIndicator(color = Flix.Cyan, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

@Composable
private fun TitleBlock(item: Metadata) {
    Text(item.displayTitle, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (item.type == "episode") Text(item.subtitle ?: "", color = Flix.TextSecondary)
    val facts = listOfNotNull(
        item.year?.toString(),
        formatDuration(item.duration),
        item.contentRating,
        item.media.firstOrNull()?.videoResolution?.let { if (it.all(Char::isDigit)) "${it}p" else it.uppercase() },
        (item.audienceRating ?: item.rating)?.let { "★ %.1f".format(it) },
        item.leafCount?.takeIf { item.type == "show" || item.type == "season" }?.let { "$it episodes" },
    )
    if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
}

@Composable
private fun PlayActions(item: Metadata) {
    if (item.type == "show" || item.type == "season") ShowPlay(item) else Actions(item)
}

/**
 * Play button for a show or season: resumes the episode last played if it isn't finished,
 * otherwise plays the next one (see [NextUp]). Rechecked whenever the screen comes back,
 * so it moves on after watching.
 */
@Composable
private fun ShowPlay(item: Metadata) {
    val context = LocalContext.current
    val app = app()
    var pick by remember(item.ratingKey) { mutableStateOf<NextUp.Pick?>(null) }
    var loaded by remember(item.ratingKey) { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(item.ratingKey, refresh) {
        val server = app.server() ?: return@LaunchedEffect
        // Back from the player: give the server a moment to save where playback stopped.
        if (refresh > 1) kotlinx.coroutines.delay(1_500)
        runCatching { app.plex.allLeaves(server, item.ratingKey) }
            .onSuccess { pick = NextUp.pick(it) }
            .onFailure { Diagnostics.record("Next episode", it.message ?: "failed") }
        loaded = true
    }
    val play = remember { FocusRequester() }
    LaunchedEffect(pick != null) { if (pick != null) runCatching { play.requestFocus() } }

    val p = pick
    if (p == null) {
        if (!loaded) Button(onClick = {}, enabled = false) {
            Icon(Icons.Filled.PlayArrow, null); Text("Play")
        }
        return
    }
    val ep = p.episode
    val code = "S${ep.parentIndex ?: 0} · E${ep.index ?: 0}"
    if (p.resume) ep.progress?.let { ProgressBar(it, Modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(2.dp))); Spacer(Modifier.height(10.dp)) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = { context.startActivity(PlayerActivity.intent(context, ep.ratingKey, fromStart = !p.resume, localFile = app.downloads.completedFile(ep.ratingKey))) },
            colors = ButtonDefaults.buttonColors(containerColor = Flix.Cyan),
            modifier = Modifier.focusRequester(play),
        ) {
            Icon(Icons.Filled.PlayArrow, null)
            Text(if (p.resume) "Resume $code" else "Play $code")
        }
        if (p.resume) OutlinedButton(onClick = {
            context.startActivity(PlayerActivity.intent(context, ep.ratingKey, fromStart = true, localFile = app.downloads.completedFile(ep.ratingKey)))
        }) { Icon(Icons.Filled.Replay, "Play episode from start") }
        Text(ep.title, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Actions(item: Metadata) {
    if (!item.isPlayable) return
    val context = LocalContext.current
    val app = app()
    val scope = rememberCoroutineScope()
    var downloaded by remember(item.ratingKey) { mutableStateOf(app.downloads.completedFile(item.ratingKey) != null) }
    val play = remember { FocusRequester() }
    LaunchedEffect(item.ratingKey) { runCatching { play.requestFocus() } }

    item.progress?.let { ProgressBar(it, Modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(2.dp))); Spacer(Modifier.height(10.dp)) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = { context.startActivity(PlayerActivity.intent(context, item.ratingKey, localFile = app.downloads.completedFile(item.ratingKey))) },
            colors = ButtonDefaults.buttonColors(containerColor = Flix.Cyan),
            modifier = Modifier.focusRequester(play),
        ) {
            Icon(Icons.Filled.PlayArrow, null)
            Text(if (item.progress != null) "Resume" else "Play")
        }
        if (item.progress != null) OutlinedButton(onClick = {
            context.startActivity(PlayerActivity.intent(context, item.ratingKey, fromStart = true, localFile = app.downloads.completedFile(item.ratingKey)))
        }) { Icon(Icons.Filled.Replay, "Play from start") }
        OutlinedButton(enabled = !downloaded, onClick = {
            scope.launch {
                val server = app.server() ?: return@launch
                val part = item.media.firstOrNull()?.parts?.firstOrNull() ?: return@launch
                val settings = app.settings.current()
                app.downloads.enqueue(item, app.plex.directUrl(server, part), settings.connections)
                downloaded = true
                Toast.makeText(context, "Downloading with ${settings.connections} connections", Toast.LENGTH_SHORT).show()
            }
        }) {
            Icon(if (downloaded) Icons.Filled.DownloadDone else Icons.Filled.Download, "Download")
        }
    }
}

@Composable
private fun Summary(item: Metadata, maxLines: Int) {
    item.tagline?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Flix.Cyan); Spacer(Modifier.height(6.dp)) }
    item.summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Extras(item: Metadata) {
    if (item.genres.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item.genres.forEach { g ->
                Text(g.tag, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Flix.Surface).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
    if (item.directors.isNotEmpty() || item.roles.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        if (item.directors.isNotEmpty()) Text("Directed by " + item.directors.joinToString { it.tag }, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        if (item.roles.isNotEmpty()) Text("Starring " + item.roles.take(6).joinToString { it.tag }, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
    }
}

@Composable
private fun EpisodeRow(ep: Metadata, onClick: () -> Unit) {
    FocusCard(onClick, Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().background(Flix.Surface)) {
            Box(Modifier.width(150.dp).aspectRatio(16f / 9f)) {
                PlexImage(ep.thumb, 320, 180, Modifier.fillMaxSize(), guid = ep.guid)
                ep.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter)) }
            }
            Column(Modifier.padding(10.dp)) {
                Text("${ep.index ?: ""}. ${ep.title}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                formatDuration(ep.duration)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary) }
                ep.summary?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
