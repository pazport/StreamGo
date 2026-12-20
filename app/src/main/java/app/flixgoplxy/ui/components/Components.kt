package app.flixgoplxy.ui.components

import app.flixgoplxy.data.SavedLists
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Check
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
import kotlinx.coroutines.launch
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.flixgoplxy.FlixApp
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.data.ImageRoutes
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
    val watch by app.watchVersion.collectAsState()
    LaunchedEffect(*keys, watch) {
        state = try {
            val server = app.server() ?: throw IllegalStateException("No server selected")
            Load.Ready(block(app, server))
        } catch (e: Exception) {
            Load.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
    return state
}

/**
 * Like [rememberServerLoad], but shows the answer saved last time straight away (see
 * [SavedLists]) while it asks the server, then the fresh answer. If the
 * server can't be reached, the saved answer stays. [seed] runs on both.
 */
@Composable
fun <T> rememberSavedLoad(
    name: String,
    serializer: kotlinx.serialization.KSerializer<T>,
    vararg keys: Any?,
    seed: (T) -> Unit = {},
    block: suspend (FlixApp, PlexClient.Server) -> T,
): Load<T> {
    val app = app()
    var state by remember(*keys) { mutableStateOf<Load<T>>(Load.Loading) }
    // Reloaded when watched states change; what's shown stays until the new answer is in.
    val watch by app.watchVersion.collectAsState()
    LaunchedEffect(*keys, watch) {
        val key = app.savedKey(name)
        // The saved copy only on first showing; on a reload, what's on screen is newer.
        val saved = if (state !is Load.Loading) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            SavedLists.read(key, serializer)
        }
        if (saved != null) { seed(saved); state = Load.Ready(saved) }
        try {
            val server = app.server() ?: throw IllegalStateException("No server selected")
            val fresh = block(app, server)
            seed(fresh)
            state = Load.Ready(fresh)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                SavedLists.write(key, serializer, fresh)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (state is Load.Loading) state = Load.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
    return state
}

@Composable
fun <T> LoadView(state: Load<T>, content: @Composable (T) -> Unit) {
    when (state) {
        Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Flix.Primary)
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
/** Whether "Descriptions on posters" is on. */
val LocalPosterInfo = androidx.compose.runtime.compositionLocalOf { true }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shine: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onFocus: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    if (onFocus != null) LaunchedEffect(focused) { onFocus(focused) }
    // Focused tiles lift slightly, so TV-remote focus is easy to follow.
    val scale by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.04f else 1f, label = "focus")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (shine) Modifier.cardFinish(focused) else Modifier
                .clip(RoundedCornerShape(Flix.palette.cardRadius))
                .then(if (focused) Modifier.border(2.dp, Flix.Accent, RoundedCornerShape(Flix.palette.cardRadius)) else Modifier))
            .then(
                if (onLongClick == null) Modifier.clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onClick)
                else Modifier.combinedClickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onClick, onLongClick = onLongClick)
            )
    ) { content() }
}

/** Standard sizes, so the same artwork is fetched once and reused from cache everywhere. */
object ImageSize {
    const val POSTER_W = 300; const val POSTER_H = 450
    const val BACKDROP_W = 1280; const val BACKDROP_H = 720
}

/**
 * Loads Plex artwork, fast:
 *  1. A URL that worked before for this image (memory), or cached online artwork.
 *  2. The server's resized copy, then its original.
 *  3. Plex's online artwork, found by the item's Plex ID [guid].
 * If the server keeps answering 404, step 3 is tried first (looked up in parallel), so images
 * don't wait on requests that are going to fail.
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
    val host = server?.uri?.substringAfter("://")?.substringBefore('/') ?: ""
    val key = "$path|$width|$height|$guid|$backdrop"

    fun pickOnline(p: Pair<String?, String?>?) = p?.let { if (backdrop) it.second ?: it.first else it.first ?: it.second }

    val serverUrls = remember(server, path) {
        server?.let { app.plex.imageCandidates(it, path, width, height) } ?: emptyList()
    }
    val skipServer = remember(server, key) { guid != null && ImageRoutes.serverLacksImages(host) }
    var candidates by remember(server, key) {
        val cachedOnline = guid?.let { pickOnline(app.plex.cachedOnlineArtwork(it)) }
        val first = listOfNotNull(ImageRoutes.known(key))
        val rest = if (skipServer) listOfNotNull(cachedOnline) + serverUrls else serverUrls + listOfNotNull(cachedOnline)
        mutableStateOf((first + rest).distinct())
    }
    var index by remember(server, key) { mutableIntStateOf(0) }
    var onlineTried by remember(server, key) { mutableStateOf(guid != null && app.plex.cachedOnlineArtwork(guid) != null) }
    var lastError by remember(server, key) { mutableStateOf<String?>(null) }

    suspend fun lookupOnline(): String? {
        val token = app.userToken ?: return null
        val srv = server ?: return null
        if (guid == null) return null
        return runCatching { pickOnline(app.plex.onlineArtwork(guid, token, srv.clientId)) }.getOrNull()
    }

    var loaded by remember(server, key) { mutableStateOf(false) }

    // The server's copy hasn't appeared after a moment (slow, or not answering): look it up
    // online meanwhile and show whichever comes first, rather than waiting for it to give up.
    LaunchedEffect(server, key) {
        kotlinx.coroutines.delay(2500)
        if (loaded || onlineTried || guid == null) return@LaunchedEffect
        onlineTried = true
        val url = lookupOnline() ?: return@LaunchedEffect
        if (!loaded && url !in candidates) {
            candidates = candidates.take(index) + url + candidates.drop(index)
        }
    }

    // Server known to lack artwork: look it up online right away instead of after two 404s.
    LaunchedEffect(server, key) {
        if (skipServer && !onlineTried) {
            onlineTried = true
            lookupOnline()?.let { url ->
                if (url !in candidates) candidates = candidates.take(index) + url + candidates.drop(index)
            }
        }
    }

    // Ran out of URLs: try online artwork once; if that fails too, record why.
    val exhausted = index >= candidates.size
    LaunchedEffect(exhausted, server, key) {
        if (!exhausted || server == null) return@LaunchedEffect
        val online = if (!onlineTried) { onlineTried = true; lookupOnline() } else null
        if (online != null && online !in candidates) {
            candidates = candidates + online
        } else if (serverUrls.isNotEmpty()) {
            val rk = path?.let { Regex("/library/metadata/(\\d+)/").find(it)?.groupValues?.get(1) }
            val itemCode = rk?.let { app.plex.itemStatus(server!!, it) }
            Diagnostics.record(
                "Image $path",
                "${lastError ?: "failed"}; server says item " +
                    (when (itemCode) { null -> "?"; 200 -> "exists (image missing on server)"; else -> "HTTP $itemCode" }) +
                    "; online artwork " + (if (guid == null) "unavailable (no Plex ID)" else "not found") +
                    "; server $host"
            )
        }
    }

    Box(modifier.background(Flix.SurfaceHigh)) {
        val url = candidates.getOrNull(index)
        val context = LocalContext.current
        if (url != null) AsyncImage(
            model = remember(url, server) {
                val cacheKey = PlexClient.imageCacheKey(url, server)
                coil.request.ImageRequest.Builder(context).data(url)
                    .memoryCacheKey(cacheKey).diskCacheKey(cacheKey).build()
            },
            contentDescription = null,
            contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            onSuccess = {
                loaded = true
                ImageRoutes.remember(key, url)
                if (url in serverUrls) ImageRoutes.serverHit(host)
            },
            onError = { state ->
                lastError = state.result.throwable.message ?: state.result.throwable.javaClass.simpleName
                if (url in serverUrls && lastError?.contains("404") == true) ImageRoutes.serverMiss(host)
                index++
            },
        )
    }
}

/**
 * Fetches the posters of [items] into the image cache in the background, a few at a time and in
 * list order, so they're already there when scrolled to. Stops when the screen goes.
 */
@Composable
fun PrefetchPosters(items: List<Metadata>) {
    val app = app()
    val context = LocalContext.current
    val server by app.serverState.collectAsState()
    LaunchedEffect(items, server) {
        val srv = server ?: return@LaunchedEffect
        // What's on screen loads first.
        kotlinx.coroutines.delay(1500)
        val loader = coil.Coil.imageLoader(context)
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        kotlinx.coroutines.coroutineScope {
            for (item in items.take(2000)) {
                val path = item.posterPath ?: continue
                val url = app.plex.imageUrl(srv, path, ImageSize.POSTER_W, ImageSize.POSTER_H) ?: continue
                val cacheKey = PlexClient.imageCacheKey(url, srv)
                gate.acquire()
                launch {
                    try {
                        val saved = loader.diskCache?.openSnapshot(cacheKey)?.use { true } ?: false
                        if (!saved) loader.execute(
                            coil.request.ImageRequest.Builder(context).data(url)
                                .diskCacheKey(cacheKey).memoryCacheKey(cacheKey)
                                .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                                .build()
                        )
                    } finally { gate.release() }
                }
            }
        }
    }
}

@Composable
fun PosterCard(item: Metadata, onClick: () -> Unit, width: Dp? = 116.dp, modifier: Modifier = Modifier, subtitle: String? = item.subtitle, library: String? = null) {
    Column(if (width != null) modifier.width(width) else modifier.fillMaxWidth()) {
        val info = rememberPosterInfo(item)
        FocusCard(onClick, onLongClick = info.onLongClick, onFocus = info.onFocus) {
            Box {
                PlexImage(item.posterPath, ImageSize.POSTER_W, ImageSize.POSTER_H, Modifier.fillMaxWidth().aspectRatio(2f / 3f), guid = item.posterGuid)
                item.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter)) }
                if (item.type == "show" && item.leafCount != null && item.viewedLeafCount != null) {
                    val left = item.leafCount - item.viewedLeafCount
                    if (left > 0) Badge("$left", Modifier.align(Alignment.TopEnd).padding(6.dp))
                }
                if (item.isWatched) WatchedTick(Modifier.align(Alignment.TopEnd).padding(6.dp))
                PosterInfoOverlay(item, info.shown, wide = false, modifier = Modifier.matchParentSize())
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(item.displayTitle, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        library?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = Flix.TextSecondary.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun WideCard(item: Metadata, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(240.dp)) {
        val info = rememberPosterInfo(item)
        FocusCard(onClick, onLongClick = info.onLongClick, onFocus = info.onFocus) {
            Box {
                PlexImage(item.backdropPath ?: item.thumb, ImageSize.BACKDROP_W, ImageSize.BACKDROP_H, Modifier.fillMaxWidth().aspectRatio(16f / 9f), guid = item.backdropGuid, backdrop = true)
                item.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter)) }
                if (item.isWatched) WatchedTick(Modifier.align(Alignment.TopEnd).padding(6.dp))
                PosterInfoOverlay(item, info.shown, wide = true, modifier = Modifier.matchParentSize())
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
        color = Flix.Primary,
        trackColor = Color.Black.copy(alpha = 0.6f),
        drawStopIndicator = {},
        gapSize = 0.dp,
    )

/** The tick on a watched movie, episode, season or show. */
@Composable
fun WatchedTick(modifier: Modifier = Modifier) =
    Box(
        modifier.size(26.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.65f)),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Filled.Check, "Watched",
            tint = Color.White, modifier = Modifier.size(18.dp),
        )
    }

@Composable
fun Badge(text: String, modifier: Modifier = Modifier) =
    Box(
        modifier.clip(RoundedCornerShape(50)).background(Flix.Accent).padding(horizontal = 8.dp, vertical = 2.dp)
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = Flix.OnPrimary) }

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

class PosterInfoState(val shown: Boolean, val onFocus: ((Boolean) -> Unit)?, val onLongClick: (() -> Unit)?)

/**
 * When the description shows over a poster: after it has been selected for a moment (TV
 * remote, keyboard), or on a long press (touch screens, where nothing is selected).
 */
@Composable
fun rememberPosterInfo(item: Metadata): PosterInfoState {
    if (!LocalPosterInfo.current || posterFacts(item) == null && item.summary.isNullOrBlank())
        return PosterInfoState(false, null, null)
    var focused by remember(item.ratingKey) { mutableStateOf(false) }
    var shown by remember(item.ratingKey) { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) { kotlinx.coroutines.delay(700); shown = true } else shown = false
    }
    return PosterInfoState(shown, { focused = it }, { shown = !shown })
}

/** "2019 · PG-13 · 2h 10m · ★ 7.8" for the description overlay. */
fun posterFacts(item: Metadata): String? {
    val score = (item.audienceRating ?: item.rating)?.takeIf { it > 0 }?.let { "★ " + String.format(java.util.Locale.US, "%.1f", it) }
    val parts = listOfNotNull(
        item.year?.toString().takeIf { item.type != "episode" },
        item.contentRating?.takeIf { it.isNotBlank() },
        formatDuration(item.duration).takeIf { item.type == "movie" || item.type == "episode" },
        score,
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
fun PosterInfoOverlay(item: Metadata, shown: Boolean, wide: Boolean, modifier: Modifier = Modifier) {
    androidx.compose.animation.AnimatedVisibility(
        shown, modifier,
        enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(),
    ) {
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.15f), 0.35f to Color.Black.copy(alpha = 0.7f), 1f to Color.Black.copy(alpha = 0.92f)
                )
            )
        ) {
            Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
                posterFacts(item)?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                item.summary?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        it.trim(), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f),
                        maxLines = if (wide) 3 else 7, overflow = TextOverflow.Ellipsis,
                    )
                }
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
