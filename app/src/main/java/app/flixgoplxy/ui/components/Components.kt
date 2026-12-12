package app.flixgoplxy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.flixgoplxy.FlixApp
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.ui.theme.Flix
import coil.compose.AsyncImage

/** Shared app objects for composables. */
@Composable
fun app(): FlixApp = LocalContext.current.applicationContext as FlixApp

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

/** Runs [block] against the current server and exposes the result as state. */
@Composable
fun <T> rememberServerLoad(vararg keys: Any?, block: suspend (FlixApp, PlexClient.Server) -> T): Load<T> {
    val app = app()
    var state by remember(*keys) { mutableStateOf<Load<T>>(Load.Loading) }
    LaunchedEffect(*keys) {
        state = try {
            val server = app.server() ?: throw IllegalStateException("No server selected")
            Load.Ready(block(app, server))
        } catch (e: Exception) {
            Load.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
    return state
}

@Composable
fun <T> LoadView(state: Load<T>, content: @Composable (T) -> Unit) {
    when (state) {
        Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Flix.Cyan)
        }
        is Load.Failed -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text("Couldn't load: ${state.message}", color = Flix.TextSecondary)
        }
        is Load.Ready -> content(state.value)
    }
}

@Composable
fun rememberServer(): PlexClient.Server? {
    val app = app()
    var s by remember { mutableStateOf<PlexClient.Server?>(null) }
    LaunchedEffect(Unit) { s = app.server() }
    return s
}

/** Focus-aware card so D-pad navigation on TV shows where you are. */
@Composable
fun FocusCard(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .then(if (focused) Modifier.border(2.dp, Flix.Accent, RoundedCornerShape(10.dp)) else Modifier)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onClick)
    ) { content() }
}

/**
 * Loads Plex artwork. Tries, in order: the server's resized copy, the server's original,
 * then (if the server has no copy) the same artwork from Plex's online metadata service,
 * found by the item's Plex ID [guid]. [backdrop] picks background art over a poster online.
 */
@Composable
fun PlexImage(
    path: String?,
    width: Int,
    height: Int,
    modifier: Modifier = Modifier,
    crop: Boolean = true,
    guid: String? = null,
    backdrop: Boolean = false,
) {
    val app = app()
    val server by app.serverState.collectAsState()
    val serverUrls = remember(server, path) {
        server?.let { app.plex.imageCandidates(it, path, width, height) } ?: emptyList()
    }
    var attempt by remember(serverUrls, guid) { mutableIntStateOf(0) }
    var onlineUrl by remember(guid) { mutableStateOf<String?>(null) }
    var onlineTried by remember(guid) { mutableStateOf(false) }
    var lastError by remember(serverUrls) { mutableStateOf<String?>(null) }

    val serverExhausted = attempt >= serverUrls.size
    // Server had nothing usable: look the artwork up online by Plex ID.
    LaunchedEffect(serverExhausted, guid, server) {
        if (!serverExhausted || onlineTried || server == null) return@LaunchedEffect
        onlineTried = true
        val token = app.userToken
        val online = if (guid != null && token != null) runCatching {
            val (poster, art) = app.plex.onlineArtwork(guid, token, server!!.clientId)
            if (backdrop) art ?: poster else poster ?: art
        }.getOrNull() else null
        if (online != null) {
            onlineUrl = online
        } else if (serverUrls.isNotEmpty()) {
            val key = path?.let { Regex("/library/metadata/(\\d+)/").find(it)?.groupValues?.get(1) }
            val itemCode = key?.let { app.plex.itemStatus(server!!, it) }
            Diagnostics.record(
                "Image $path",
                "${lastError ?: "failed"}; server says item " +
                    (when (itemCode) { null -> "?"; 200 -> "exists (image missing on server)"; else -> "HTTP $itemCode" }) +
                    "; online artwork " + (if (guid == null) "unavailable (no Plex ID)" else "not found") +
                    "; server ${server!!.uri.substringAfter("://").substringBefore('/')}"
            )
        }
    }

    Box(modifier.background(Flix.SurfaceHigh)) {
        val url = serverUrls.getOrNull(attempt) ?: onlineUrl
        if (url != null) AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            onError = { state ->
                lastError = state.result.throwable.message ?: state.result.throwable.javaClass.simpleName
                if (url == onlineUrl) {
                    Diagnostics.record("Online image $guid", lastError ?: "")
                    onlineUrl = null
                } else attempt++
            },
        )
    }
}

@Composable
fun PosterCard(item: Metadata, onClick: () -> Unit, width: Dp? = 116.dp, modifier: Modifier = Modifier) {
    Column(if (width != null) modifier.width(width) else modifier.fillMaxWidth()) {
        FocusCard(onClick) {
            Box {
                PlexImage(item.posterPath, 300, 450, Modifier.fillMaxWidth().aspectRatio(2f / 3f), guid = item.posterGuid)
                item.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter)) }
                if (item.type == "show" && item.leafCount != null && item.viewedLeafCount != null) {
                    val left = item.leafCount - item.viewedLeafCount
                    if (left > 0) Badge("$left", Modifier.align(Alignment.TopEnd).padding(6.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(item.displayTitle, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        item.subtitle?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun WideCard(item: Metadata, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(240.dp)) {
        FocusCard(onClick) {
            Box {
                PlexImage(item.backdropPath ?: item.thumb, 480, 270, Modifier.fillMaxWidth().aspectRatio(16f / 9f), guid = item.backdropGuid, backdrop = true)
                item.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(item.displayTitle, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        item.subtitle?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ProgressBar(value: Float, modifier: Modifier = Modifier) =
    LinearProgressIndicator(
        progress = { value },
        modifier = modifier.fillMaxWidth().height(4.dp),
        color = Flix.Cyan,
        trackColor = Color.Black.copy(alpha = 0.6f),
        drawStopIndicator = {},
        gapSize = 0.dp,
    )

@Composable
fun Badge(text: String, modifier: Modifier = Modifier) =
    Box(
        modifier.clip(RoundedCornerShape(50)).background(Flix.Accent).padding(horizontal = 8.dp, vertical = 2.dp)
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White) }

@Composable
fun SectionRow(title: String, items: List<Metadata>, wide: Boolean, onOpen: (Metadata) -> Unit) {
    Column(Modifier.padding(vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.ratingKey + it.key }) { m ->
                if (wide) WideCard(m, { onOpen(m) }) else PosterCard(m, { onOpen(m) })
            }
        }
    }
}

fun formatDuration(ms: Long?): String? {
    if (ms == null || ms <= 0) return null
    val totalMin = ms / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}
