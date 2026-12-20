package app.flixgoplxy.ui.screens

import androidx.compose.runtime.collectAsState
import app.flixgoplxy.data.MediaInfo
import app.flixgoplxy.data.Stream
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import app.flixgoplxy.data.SavedLists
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
import app.flixgoplxy.data.DetailsInfo
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import app.flixgoplxy.data.MetadataCache
import app.flixgoplxy.data.NextUp
import app.flixgoplxy.data.Diagnostics
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.layout.size
import app.flixgoplxy.ui.components.WatchedTick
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
import app.flixgoplxy.ui.components.PrimaryButton
import kotlinx.coroutines.launch

@Composable
fun DetailsScreen(
    ratingKey: String,
    onOpen: (Metadata) -> Unit,
    onPerson: (DetailsInfo.Person) -> Unit,
    onBack: () -> Unit,
) {
    val app = app()
    // Show what the list already knew straight away; fill in the rest as it arrives.
    var item by remember(ratingKey) { mutableStateOf(MetadataCache.peek(ratingKey)) }
    var children by remember(ratingKey) { mutableStateOf(MetadataCache.childrenOf(ratingKey)) }
    var error by remember(ratingKey) { mutableStateOf<String?>(null) }
    var full by remember(ratingKey) { mutableStateOf(MetadataCache.fullOrNull(ratingKey) != null) }
    var more by remember(ratingKey) { mutableStateOf<MoreRows?>(null) }
    var kidsError by remember(ratingKey) { mutableStateOf<String?>(null) }
    var kidsTry by remember(ratingKey) { mutableStateOf(0) }
    // Watched states changed (back from the player, marked watched): load the page again.
    val watch by app.watchVersion.collectAsState()

    LaunchedEffect(ratingKey, watch) {
        // Not loaded yet this session: show the page as saved last time while it loads.
        val savedKey = app.savedKey("details-$ratingKey")
        val savedKidsKey = app.savedKey("children-$ratingKey")
        val kidsSerializer = kotlinx.serialization.builtins.ListSerializer(Metadata.serializer())
        if (MetadataCache.fullOrNull(ratingKey) == null) {
            val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                SavedLists.read(savedKey, Metadata.serializer()) to
                    SavedLists.read(savedKidsKey, kidsSerializer)
            }
            saved.first?.let { item = it; full = true }
            if (children == null) saved.second?.let { children = it }
        }
        val server = app.server() ?: run { if (item == null) error = "No server selected"; return@LaunchedEffect }
        if (MetadataCache.fullOrNull(ratingKey) == null) {
            try {
                app.plex.metadata(server, ratingKey)?.let {
                    MetadataCache.putFull(it); item = it; full = true
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SavedLists.write(savedKey, Metadata.serializer(), it) }
                }
                    ?: run { if (item == null) error = "Not found" }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (item == null) error = e.message ?: "Couldn't load"
            }
        }
    }

    // Seasons (for a show) or episodes (for a season): as soon as we know which this is, so
    // they load alongside the rest. A show without seasons lists its episodes instead.
    val itemType = item?.type
    LaunchedEffect(ratingKey, itemType, kidsTry, watch) {
        if (itemType != "show" && itemType != "season") return@LaunchedEffect
        val server = app.server() ?: return@LaunchedEffect
        kidsError = null
        try {
            var list = app.plex.children(server, ratingKey)
            if (list.isEmpty()) list = app.plex.allLeaves(server, ratingKey)
            MetadataCache.putChildren(ratingKey, list); children = list
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                SavedLists.write(app.savedKey("children-$ratingKey"), kotlinx.serialization.builtins.ListSerializer(Metadata.serializer()), list)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.record("Seasons/episodes of $ratingKey", e.message ?: e.javaClass.simpleName)
            if (children.isNullOrEmpty()) kidsError = e.message ?: "Couldn't load"
        }
    }

    // Collection, "More with", related: once the full metadata (cast, collections) is in.
    LaunchedEffect(ratingKey, full) {
        val current = item ?: return@LaunchedEffect
        if (!full || current.type !in setOf("movie", "show")) return@LaunchedEffect
        val server = app.server() ?: return@LaunchedEffect
        more = loadMoreRows(app.plex, server, current)
    }

    Box(Modifier.fillMaxSize()) {
        val current = item
        when {
            current != null -> LazyColumn(Modifier.fillMaxSize()) {
                item(key = "header") { Header(current) }
                val kids = children
                if (current.type == "show" || current.type == "season") when {
                    kids.isNullOrEmpty() && kidsError != null -> item(key = "kids-error") {
                        KidsProblem("Couldn't load ${if (current.type == "show") "seasons" else "episodes"}: $kidsError") { kidsTry++ }
                    }
                    kids == null -> item(key = "loading") { SmallSpinner() }
                    kids.isEmpty() -> item(key = "kids-none") {
                        KidsProblem(if (current.type == "show") "No seasons found for this show." else "No episodes found in this season.") { kidsTry++ }
                    }
                    // Seasons as a row of posters; episodes as a list.
                    kids.any { it.type == "season" } -> item(key = "seasons") {
                        SectionRow("Seasons", kids.filter { it.type == "season" }, wide = false, onOpen = onOpen)
                    }
                    else -> {
                        if (current.type == "show") item(key = "episodes-title") {
                            Text("Episodes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        }
                        items(kids, key = { it.ratingKey }) { ep -> EpisodeRow(ep) { onOpen(ep) } }
                    }
                }
                val people = DetailsInfo.people(current)
                if (people.isNotEmpty() && current.type != "season") item(key = "cast") { CastRow(people, onPerson) }
                more?.let { rows ->
                    rows.collection?.let { (title, list) ->
                        item(key = "collection") { SectionRow(title, list, wide = false, onOpen = onOpen) }
                    }
                    rows.moreWith?.let { (title, list) ->
                        item(key = "more-with") { SectionRow(title, list, wide = false, onOpen = onOpen) }
                    }
                    rows.related.forEachIndexed { i, hub ->
                        item(key = "related-$i") { SectionRow(hub.title, hub.metadata, wide = false, onOpen = onOpen) }
                    }
                }
                val facts = DetailsInfo.facts(current)
                if (facts.isNotEmpty() && current.type != "season") item(key = "facts") { Facts(facts) }
                item(key = "end") { Spacer(Modifier.height(32.dp)) }
            }
            error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Couldn't load: $error", color = Flix.TextSecondary)
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(color = Flix.Primary)
            }
        }
        IconButton(onClick = onBack, modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.4f))) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
        }
    }
}

@Composable
private fun Header(item: Metadata) {
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 700.dp
        val fullW = maxWidth
        val heroH = minOf(maxWidth * 9f / 16f, screenH * 0.85f)
        if (wide) Column {
            // Tablet / TV: artwork fills the top of the screen, details sit on top of it.
            val h = heroH
            Box(Modifier.fillMaxWidth().height(h)) {
                PlexImage(item.backdropPath ?: item.posterPath, ImageSize.BACKDROP_W, ImageSize.BACKDROP_H, Modifier.fillMaxSize(), guid = item.backdropGuid, backdrop = true)
                // Dimmed all over, and more where the text sits, so it reads on any picture.
                Box(Modifier.fillMaxSize().background(Flix.Background.copy(alpha = 0.45f)))
                Box(Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0f to Flix.Background.copy(alpha = 0.95f), 0.6f to Flix.Background.copy(alpha = 0.6f), 1f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.4f to Color.Transparent, 1f to Flix.Background)))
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
            Column(Modifier.padding(horizontal = 16.dp)) { Extras(item) }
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

/** Seasons or episodes didn't come: say so, with a way to try again. */
@Composable
private fun KidsProblem(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(message, color = Flix.TextSecondary)
        PrimaryButton(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) { Text("Try again") }
    }
}

@Composable
private fun SmallSpinner() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        androidx.compose.material3.CircularProgressIndicator(color = Flix.Primary, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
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
        // Ratings with a known source get their own chips under the summary.
        (item.audienceRating ?: item.rating)?.takeIf { DetailsInfo.ratings(item).isEmpty() }?.let { "★ %.1f".format(it) },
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
@OptIn(ExperimentalLayoutApi::class)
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
        if (!loaded) PrimaryButton(onClick = {}, enabled = false) {
            Icon(Icons.Filled.PlayArrow, null); Text("Play")
        }
        return
    }
    val ep = p.episode
    // The next episode's file details (track list) for the quality, audio and language labels.
    var epFull by remember(ep.ratingKey) { mutableStateOf<Metadata?>(MetadataCache.fullOrNull(ep.ratingKey)) }
    LaunchedEffect(ep.ratingKey) {
        if (epFull != null) return@LaunchedEffect
        val server = app.server() ?: return@LaunchedEffect
        runCatching { app.plex.metadata(server, ep.ratingKey) }.getOrNull()?.let { MetadataCache.putFull(it); epFull = it }
    }
    val code = "S${ep.parentIndex ?: 0} · E${ep.index ?: 0}"
    if (p.resume) ep.progress?.let { ProgressBar(it, Modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(2.dp))); Spacer(Modifier.height(10.dp)) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton(
            onClick = { context.startActivity(PlayerActivity.intent(context, ep.ratingKey, fromStart = !p.resume, localFile = app.downloads.completedFile(ep.ratingKey))) },
            modifier = Modifier.focusRequester(play),
        ) {
            Icon(Icons.Filled.PlayArrow, null)
            Text(if (p.resume) "Resume $code" else "Play $code")
        }
        if (p.resume) OutlinedButton(onClick = {
            context.startActivity(PlayerActivity.intent(context, ep.ratingKey, fromStart = true, localFile = app.downloads.completedFile(ep.ratingKey)))
        }) { Icon(Icons.Filled.Replay, "Play episode from start") }
        WatchedButton(ep.ratingKey, watched = false, label = "episode ")
        FileInfo(epFull ?: ep, showKey = if (item.type == "show") item.ratingKey else item.parentRatingKey ?: ep.grandparentRatingKey)
    }
    Spacer(Modifier.height(6.dp))
    Text(ep.title, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun Actions(item: Metadata) {
    if (!item.isPlayable) return
    val context = LocalContext.current
    val app = app()
    val scope = rememberCoroutineScope()
    var downloaded by remember(item.ratingKey) { mutableStateOf(app.downloads.completedFile(item.ratingKey) != null) }
    val play = remember { FocusRequester() }
    LaunchedEffect(item.ratingKey) { runCatching { play.requestFocus() } }

    item.progress?.let { ProgressBar(it, Modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(2.dp))); Spacer(Modifier.height(10.dp)) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton(
            onClick = { context.startActivity(PlayerActivity.intent(context, item.ratingKey, localFile = app.downloads.completedFile(item.ratingKey))) },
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
        WatchedButton(item.ratingKey, watched = (item.viewCount ?: 0) > 0 && item.progress == null)
        FileInfo(item, showKey = item.grandparentRatingKey)
    }
}

/** Marks the item watched (or, when it is, unwatched) on the server; the page then reloads. */
@Composable
private fun WatchedButton(ratingKey: String, watched: Boolean, label: String = "") {
    val app = app()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(ratingKey) { mutableStateOf(false) }
    OutlinedButton(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            val server = app.server()
            val ok = server != null && runCatching { app.plex.scrobble(server, ratingKey, !watched) }.isSuccess
            busy = false
            Toast.makeText(context, when {
                !ok -> "Couldn't reach the server"
                watched -> "Marked ${label}unwatched"
                else -> "Marked ${label}watched"
            }, Toast.LENGTH_SHORT).show()
        }
    }) {
        Icon(if (watched) Icons.Filled.RemoveDone else Icons.Filled.DoneAll, if (watched) "Mark ${label}unwatched" else "Mark ${label}watched")
    }
}

/** A small label next to the buttons: "1080p", "AAC 5.1", "English". */
@Composable
private fun InfoChip(text: String) {
    Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Flix.TextSecondary.copy(alpha = 0.4f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/**
 * Picture quality, audio format and language of [item]'s file. With more than one audio track,
 * the language is a button that picks which one plays: the server remembers it for this title,
 * and for an episode it's remembered for the whole show ([showKey]).
 */
@Composable
private fun FileInfo(item: Metadata, showKey: String?) {
    val app = app()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var remembered by remember(showKey) { mutableStateOf<String?>(null) }
    LaunchedEffect(showKey) { if (showKey != null) remembered = app.settings.showAudioLanguage(showKey) }
    var picked by remember(item.ratingKey) { mutableStateOf<Stream?>(null) }
    var open by remember { mutableStateOf(false) }
    val tracks = MediaInfo.audioStreams(item)
    val current = picked ?: MediaInfo.preferLanguage(item, remembered) ?: MediaInfo.chosenAudio(item)

    MediaInfo.quality(item)?.let { InfoChip(it) }
    (current?.let(MediaInfo::audioFormat) ?: MediaInfo.audioFormat(item.media.firstOrNull()))?.let { InfoChip(it) }
    if (tracks.size > 1) {
        OutlinedButton(onClick = { open = true }) {
            Icon(Icons.Filled.Translate, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(current?.let(MediaInfo::language) ?: "Audio")
            Icon(Icons.Filled.ArrowDropDown, "Choose audio")
        }
    } else current?.let(MediaInfo::language)?.let { InfoChip(it) }

    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Audio") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                tracks.forEach { t ->
                    val on = t.id == current?.id
                    TextButton(onClick = {
                        open = false
                        picked = t
                        scope.launch {
                            val server = app.server() ?: return@launch
                            val part = item.media.firstOrNull()?.parts?.firstOrNull() ?: return@launch
                            runCatching { app.plex.selectAudio(server, part.id, t.id) }.onFailure {
                                Diagnostics.record("Audio choice", it.message ?: "failed")
                                Toast.makeText(context, "Couldn't save the audio choice on the server", Toast.LENGTH_SHORT).show()
                            }
                            MetadataCache.fullOrNull(item.ratingKey)?.let { MetadataCache.putFull(MediaInfo.withSelectedAudio(it, t.id)) }
                            if (showKey != null) MediaInfo.languageKey(t)?.let { app.settings.setShowAudioLanguage(showKey, it); remembered = it }
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(if (on) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(MediaInfo.trackLabel(t), modifier = Modifier.weight(1f))
                    }
                }
                if (showKey != null) Text("Used for every episode of this show.", style = MaterialTheme.typography.labelMedium,
                    color = Flix.TextSecondary, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
    )
}

@Composable
private fun Summary(item: Metadata, maxLines: Int) {
    item.tagline?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Flix.Primary); Spacer(Modifier.height(6.dp)) }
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
    val ratings = DetailsInfo.ratings(item)
    if (ratings.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ratings.forEach { r ->
                Text(r, style = MaterialTheme.typography.labelMedium, color = Flix.Primary,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Flix.Primary.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}

/** The rows under the cast, loaded after the main details. */
private data class MoreRows(
    val collection: Pair<String, List<Metadata>>?,
    val moreWith: Pair<String, List<Metadata>>?,
    val related: List<app.flixgoplxy.data.Hub>,
)

private suspend fun loadMoreRows(plex: app.flixgoplxy.data.PlexClient, server: app.flixgoplxy.data.PlexClient.Server, item: Metadata): MoreRows = coroutineScope {
    val collection = async {
        val section = item.librarySectionID ?: return@async null
        val name = item.collections.firstOrNull()?.tag ?: return@async null
        runCatching { plex.collection(server, section, name) }
            .onFailure { Diagnostics.record("Collection", it.message ?: "failed") }
            .getOrNull()?.let { (c, list) -> c.title to list }?.takeIf { it.second.size > 1 }
    }
    val lead = item.roles.firstOrNull { it.id != null }
    val moreWith = async {
        lead ?: return@async null
        runCatching { plex.withPerson(server, "actor", lead.id!!) }.getOrNull()
            ?.filter { it.ratingKey != item.ratingKey }
            ?.takeIf { it.isNotEmpty() }
            ?.let { "More with ${lead.tag}" to it }
    }
    val related = async {
        runCatching { plex.related(server, item.ratingKey) }
            .onFailure { Diagnostics.record("Related", it.message ?: "failed") }
            .getOrDefault(emptyList())
            // Our own "More with" row already covers the lead actor.
            .filterNot { lead != null && it.title.contains(lead.tag, ignoreCase = true) }
            .map { hub -> hub.copy(metadata = hub.metadata.filter { it.ratingKey != item.ratingKey }) }
            .filter { it.metadata.isNotEmpty() }
    }
    MoreRows(collection.await(), moreWith.await(), related.await())
}

@Composable
private fun CastRow(people: List<DetailsInfo.Person>, onPerson: (DetailsInfo.Person) -> Unit) {
    Column(Modifier.padding(vertical = 10.dp)) {
        Text("Cast & Crew", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(people, key = { it.name }) { p -> PersonCard(p) { onPerson(p) } }
        }
    }
}

/** Round photo (or initials), name, and the character or job underneath. */
@Composable
private fun PersonCard(person: DetailsInfo.Person, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        Modifier.width(112.dp).clickable(interactionSource = interaction, indication = null, enabled = person.id != null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(100.dp).clip(CircleShape).background(Flix.SurfaceHigh)
                .then(if (focused) Modifier.border(3.dp, Flix.Accent, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(DetailsInfo.initials(person.name), style = MaterialTheme.typography.headlineSmall, color = Flix.TextSecondary)
            if (person.thumb != null) PlexImage(person.thumb, 200, 200, Modifier.fillMaxSize().clip(CircleShape))
        }
        Spacer(Modifier.height(8.dp))
        Text(person.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        person.label?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

/** "Details": release date, studio, writers, the file's video, audio and subtitles. */
@Composable
private fun Facts(facts: List<Pair<String, String>>) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("Details", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 6.dp))
        facts.forEach { (label, value) ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = Flix.TextSecondary, modifier = Modifier.width(110.dp))
                Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(max = 820.dp))
            }
        }
    }
}

@Composable
private fun EpisodeRow(ep: Metadata, onClick: () -> Unit) {
    FocusCard(onClick, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), shine = false) {
        Row(Modifier.fillMaxWidth().background(Flix.Surface)) {
            Box(Modifier.width(150.dp).aspectRatio(16f / 9f)) {
                PlexImage(ep.thumb, 320, 180, Modifier.fillMaxSize(), guid = ep.guid)
                ep.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomCenter)) }
                if (ep.isWatched) WatchedTick(Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
            Column(Modifier.padding(10.dp)) {
                Text("${ep.index ?: ""}. ${ep.title}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                formatDuration(ep.duration)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary) }
                ep.summary?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
