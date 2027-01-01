package app.flixgoplxy.ui.screens

import app.flixgoplxy.data.VoiceSearch
import app.flixgoplxy.FlixApp
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.ui.components.ImageSize
import app.flixgoplxy.data.LibraryOrder
import kotlinx.coroutines.flow.map

import app.flixgoplxy.data.Directory
import app.flixgoplxy.data.SavedLists
import androidx.compose.material3.MaterialTheme
import app.flixgoplxy.data.SearchResults
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Mic
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.sync.withPermit
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import app.flixgoplxy.data.MetadataCache
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.ui.components.Load
import app.flixgoplxy.ui.components.LoadView
import app.flixgoplxy.ui.components.PosterCard
import app.flixgoplxy.ui.components.app
import app.flixgoplxy.ui.components.rememberServerLoad
import app.flixgoplxy.ui.components.rememberSavedLoad
import app.flixgoplxy.ui.components.PrefetchPosters
import app.flixgoplxy.ui.theme.Flix
import kotlinx.coroutines.delay
import app.flixgoplxy.data.Hub
import app.flixgoplxy.data.LibraryBrowse
import app.flixgoplxy.ui.components.FocusCard
import app.flixgoplxy.ui.components.PlexImage
import app.flixgoplxy.ui.components.SectionRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign

@Composable
fun LibraryScreen(onOpen: (Metadata) -> Unit) {
    val sections = rememberSavedLoad("sections", kotlinx.serialization.builtins.ListSerializer(Directory.serializer()), Unit) { app, server -> app.plex.sections(server) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val app = app()
    val serverId by app.settings.flow.map { it.serverId }.collectAsState(initial = null)
    val order by remember(serverId) { app.settings.libraryOrder(serverId) }.collectAsState(initial = emptyList())
    LoadView(sections) { unordered ->
        // In the order picked in Settings > Library order.
        val list = LibraryOrder.apply(unordered, order) { it.key }
        val section = list.firstOrNull { it.key == selected } ?: list.firstOrNull()
        Column(Modifier.fillMaxSize()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.key }) { s ->
                    FilterChip(
                        selected = s.key == section?.key, onClick = { selected = s.key }, label = { Text(s.title) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Flix.Primary.copy(alpha = 0.25f)),
                    )
                }
            }
            if (section != null) key(section.key) { LibrarySection(section, onOpen) }
        }
    }
}

private val libraryTabs = listOf("Recommended", "Library", "Collections", "Categories")

/**
 * One library: Recommended rows, the full Library with filter and sort, its Collections, and
 * Categories (genres). All four start loading as soon as it opens, each showing what was saved
 * last time straight away, so switching tabs finds them ready.
 */
@Composable
private fun LibrarySection(section: Directory, onOpen: (Metadata) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    // The Library tab's choices, kept while switching tabs.
    val kinds = remember(section.type) { LibraryBrowse.kinds(section.type) }
    var kindIndex by rememberSaveable { mutableStateOf(0) }
    var sortKey by rememberSaveable { mutableStateOf("titleSort") }
    var desc by rememberSaveable { mutableStateOf(false) }
    var applied by remember { mutableStateOf(LibraryBrowse.Applied.All) }
    val folders = remember(section.key) { mutableStateListOf<Pair<String, String>>() }

    val hubs = rememberSavedLoad(
        "sechubs-${section.key}", kotlinx.serialization.builtins.ListSerializer(Hub.serializer()), section.key,
        seed = { list -> list.forEach { MetadataCache.seed(it.metadata) } },
    ) { app, server -> app.plex.sectionHubs(server, section.key) }
    val collections = rememberSavedLoad(
        "seccollections-${section.key}", kotlinx.serialization.builtins.ListSerializer(Metadata.serializer()), section.key,
    ) { app, server -> app.plex.sectionCollections(server, section.key) }
    val genres = rememberSavedLoad(
        "secgenres-${section.key}", kotlinx.serialization.builtins.ListSerializer(Directory.serializer()), section.key,
    ) { app, server ->
        val path = app.plex.libraryFilters(server, section.key, kinds.first().type).firstOrNull { it.filter == "genre" }?.key
            ?: "/library/sections/${section.key}/genre"
        app.plex.filterValues(server, path).map { it.copy(type = path) }
    }
    val genreArt = rememberGenreArt(section, (genres as? Load.Ready)?.value)

    val kind = kinds.getOrElse(kindIndex) { kinds.first() }
    val sortDirs = rememberServerLoad("sorts", section.key, kind.type) { a, s -> a.plex.librarySorts(s, section.key, kind.type) }
    val sorts = LibraryBrowse.sorts((sortDirs as? Load.Ready)?.value.orEmpty())
    val sort = sorts.firstOrNull { it.key == sortKey } ?: sorts.first()
    val path = LibraryBrowse.listPath(section.key, kind, LibraryBrowse.sortParam(sort, desc), applied, folders.lastOrNull()?.first)
    val pager = rememberLibraryPager(path)

    Column(Modifier.fillMaxSize()) {
        LibraryTabs(tab) { tab = it }
        when (tab) {
            0 -> RecommendedTab(hubs, onOpen)
            1 -> LibraryTab(
                section, kinds, kind, sorts, sort, desc, applied, folders, pager, onOpen,
                onKind = { kindIndex = it; applied = LibraryBrowse.Applied.All; folders.clear() },
                onSort = { k, d -> sortKey = k; desc = d },
                onFilter = { applied = it },
            )
            2 -> CollectionsTab(collections, onOpen)
            else -> CategoriesTab(genres, genreArt) { f, value ->
                kindIndex = 0
                folders.clear()
                applied = LibraryBrowse.applyValue(f, value)
                tab = 1
            }
        }
    }
}

/** A library listing, a page at a time: a quick first page (saved for next time), then bigger ones. */
private class LibraryPager(val path: String) {
    val items = mutableStateListOf<Metadata>()
    var total by mutableStateOf(-1)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var showingSaved = false
}

private val pagePlaceholder = kotlinx.serialization.builtins.ListSerializer(Metadata.serializer())

@Composable
private fun rememberLibraryPager(path: String): LibraryPager {
    val app = app()
    val pager = remember(path) { LibraryPager(path) }
    LaunchedEffect(path) {
        val key = app.savedKey("libpage-$path")
        val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SavedLists.read(key, pagePlaceholder) }
        if (!saved.isNullOrEmpty() && pager.items.isEmpty()) {
            MetadataCache.seed(saved.filter { it.ratingKey.isNotEmpty() })
            pager.items.addAll(saved)
            pager.showingSaved = true
        }
        pager.loadMore(app)
        // The quick first page is in: the next straight away.
        pager.loadMore(app)
    }
    return pager
}

/** Only a few at once, so the posters on screen aren't kept waiting behind these. */
private val posterPrefetch = kotlinx.coroutines.sync.Semaphore(4)

/**
 * Downloads [items]' posters into the picture cache on disk (not memory), at the size the grid
 * shows them, so scrolling to them shows them straight away. The same as the Roku channel does.
 */
private fun prefetchPosters(app: FlixApp, server: PlexClient.Server, items: List<Metadata>) {
    val loader = coil.Coil.imageLoader(app)
    for (m in items) {
        val url = app.plex.imageCandidates(server, m.posterPath, ImageSize.POSTER_W, ImageSize.POSTER_H).firstOrNull() ?: continue
        val key = PlexClient.imageCacheKey(url, server)
        if (loader.diskCache?.openSnapshot(key)?.use { true } == true) continue
        app.appScope.launch {
            posterPrefetch.withPermit {
                loader.execute(coil.request.ImageRequest.Builder(app).data(url)
                    .memoryCacheKey(key).diskCacheKey(key)
                    .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                    .build())
            }
        }
    }
}

private suspend fun LibraryPager.loadMore(app: app.flixgoplxy.FlixApp) {
    val have = if (showingSaved) 0 else items.size
    if (loading || (total >= 0 && have >= total)) return
    loading = true
    try {
        val server = app.server() ?: throw IllegalStateException("No server selected")
        val (t, page) = app.plex.libraryPage(server, path, have, if (have == 0) 35 else 120)
        MetadataCache.seed(page.filter { it.ratingKey.isNotEmpty() })
        if (have == 0) {
            items.clear()
            showingSaved = false
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SavedLists.write(app.savedKey("libpage-$path"), pagePlaceholder, page) }
        }
        items.addAll(page)
        total = if (page.isEmpty()) items.size else t
        // Pages after the first: their posters fetched now, so they're there when scrolled to.
        if (have > 0) prefetchPosters(app, server, page)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        if (!showingSaved) error = e.message ?: e.javaClass.simpleName
    } finally { loading = false }
}

/** A picture per genre for its tile (saved for next time), a few asked for at once. */
@Composable
private fun rememberGenreArt(section: Directory, genres: List<Directory>?): Map<String, String> {
    val app = app()
    val art = remember(section.key) { mutableStateMapOf<String, String>() }
    val serializer = kotlinx.serialization.serializer<Map<String, String>>()
    LaunchedEffect(section.key) {
        val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SavedLists.read(app.savedKey("genreart-${section.key}"), serializer) }
        saved?.forEach { (k, v) -> if (k !in art) art[k] = v }
    }
    LaunchedEffect(section.key, genres) {
        val list = genres ?: return@LaunchedEffect
        val server = app.server() ?: return@LaunchedEffect
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        kotlinx.coroutines.coroutineScope {
            list.take(80).forEach { g ->
                launch {
                    gate.acquire()
                    try {
                        runCatching { app.plex.genreArt(server, section.key, g, "genre") }.getOrNull()?.let { art[g.key] = it }
                    } finally { gate.release() }
                }
            }
        }
        val snapshot = art.toMap()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SavedLists.write(app.savedKey("genreart-${section.key}"), serializer, snapshot) }
    }
    return art
}

@Composable
private fun LibraryTabs(selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        libraryTabs.forEachIndexed { i, title ->
            val on = i == selected
            Column(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { onPick(i) }.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = if (on) Flix.Primary else Flix.TextSecondary,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(36.dp).height(2.dp).background(if (on) Flix.Primary else Color.Transparent))
            }
        }
    }
}

@Composable
private fun RecommendedTab(hubs: Load<List<Hub>>, onOpen: (Metadata) -> Unit) {
    LoadView(hubs) { list ->
        if (list.isEmpty()) {
            Text("Nothing recommended here yet.", color = Flix.TextSecondary, modifier = Modifier.padding(16.dp))
        } else LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.hubIdentifier.ifEmpty { it.title } }) { hub ->
                val wide = hub.hubIdentifier.contains("continue", true) || hub.hubIdentifier.contains("ondeck", true)
                SectionRow(hub.title, hub.metadata, wide, onOpen)
            }
        }
    }
}

@Composable
private fun LibraryTab(
    section: Directory,
    kinds: List<LibraryBrowse.Kind>,
    kind: LibraryBrowse.Kind,
    sorts: List<LibraryBrowse.Sort>,
    sort: LibraryBrowse.Sort,
    desc: Boolean,
    applied: LibraryBrowse.Applied,
    folders: MutableList<Pair<String, String>>,
    pager: LibraryPager,
    onOpen: (Metadata) -> Unit,
    onKind: (Int) -> Unit,
    onSort: (String, Boolean) -> Unit,
    onFilter: (LibraryBrowse.Applied) -> Unit,
) {
    val app = app()
    val scope = rememberCoroutineScope()
    val filterDirs = rememberServerLoad("filters", section.key, kind.type) { a, s -> a.plex.libraryFilters(s, section.key, kind.type) }
    val filters = LibraryBrowse.filters((filterDirs as? Load.Ready)?.value.orEmpty())
    val items = pager.items
    val total = pager.total
    androidx.activity.compose.BackHandler(enabled = folders.isNotEmpty()) { folders.removeAt(folders.lastIndex) }

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (kind.type != null) FilterMenu(section, applied, filters, onFilter)
        Choice(kind.title, kinds.map { it.title to (it == kind) }) { onKind(it) }
        if (kind.type != null) Choice(
            "By ${sort.title}",
            sorts.map { s -> (s.title + if (s == sort) (if (desc) "  ↓" else "  ↑") else "") to (s == sort) },
        ) { i ->
            val s = sorts[i]
            // The current sort again: the other direction.
            if (s == sort) onSort(s.key, !desc) else onSort(s.key, s.defaultDesc)
        }
        if (total >= 0) Text(
            LibraryBrowse.countLabel(total), style = MaterialTheme.typography.labelLarge, color = Flix.TextPrimary,
            modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(6.dp)).background(Flix.SurfaceHigh).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
    if (folders.isNotEmpty()) {
        Text(
            "‹ " + folders.joinToString(" / ") { it.second }, color = Flix.Primary, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clickable { folders.removeAt(folders.lastIndex) }.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
    val grid = rememberLazyGridState()
    val nearEnd by remember(pager) { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > items.size - 30 } }
    LaunchedEffect(pager, nearEnd, items.size) { if (nearEnd && items.isNotEmpty()) pager.loadMore(app) }
    when {
        items.isEmpty() && pager.error != null -> Text("Couldn't load this library: ${pager.error}", color = Flix.TextSecondary, modifier = Modifier.padding(16.dp))
        items.isEmpty() && total == 0 -> Text(if (applied.query != null) "Nothing matches this filter." else "Nothing here yet.", color = Flix.TextSecondary, modifier = Modifier.padding(16.dp))
        items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Flix.Primary) }
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(112.dp), state = grid,
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(items, key = { it.ratingKey.ifEmpty { it.key } }) { m ->
                PosterCard(m, {
                    if (m.type == "folder") folders.add(m.key to m.title) else onOpen(m)
                }, width = null)
            }
        }
    }
}

/** A drop-down: [label] with an arrow, and [options] (title, ticked). */
@Composable
private fun Choice(label: String, options: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ChoiceButton(label, open) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Flix.Surface) {
            options.forEachIndexed { i, (title, on) ->
                MenuItem(title, on) { open = false; onPick(i) }
            }
        }
    }
}

@Composable
private fun ChoiceButton(label: String, open: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Flix.TextPrimary, maxLines = 1)
        Icon(if (open) Icons.Filled.ArrowDropUp else Icons.Filled.ArrowDropDown, null, tint = Flix.TextPrimary)
    }
}

@Composable
private fun MenuItem(title: String, on: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(title, color = if (on) Flix.Primary else Flix.TextPrimary) },
        trailingIcon = if (on) { { Icon(Icons.Filled.Check, null, tint = Flix.Primary) } } else null,
        onClick = onClick,
    )
}

/**
 * All / the server's on-off filters (Unwatched, HDR, …), then the ones with values (Genre,
 * Year, Actor, …), which open their list in the same menu.
 */
@Composable
private fun FilterMenu(section: Directory, applied: LibraryBrowse.Applied, filters: List<LibraryBrowse.Filter>, onFilter: (LibraryBrowse.Applied) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var drill by remember { mutableStateOf<LibraryBrowse.Filter?>(null) }
    Box {
        ChoiceButton(applied.label, open) { open = true; drill = null }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Flix.Surface, modifier = Modifier.heightIn(max = 480.dp)) {
            val d = drill
            if (d == null) {
                MenuItem("All", applied.query == null) { open = false; onFilter(LibraryBrowse.Applied.All) }
                filters.filter { it.boolean }.forEach { f ->
                    val a = LibraryBrowse.applyBoolean(f)
                    MenuItem(f.title, applied.query == a.query) { open = false; onFilter(a) }
                }
                val more = filters.filterNot { it.boolean }
                if (more.isNotEmpty()) HorizontalDivider(color = Flix.SurfaceHigh)
                more.forEach { f ->
                    DropdownMenuItem(
                        text = { Text(f.title, color = if (applied.label.startsWith(f.title + ":")) Flix.Primary else Flix.TextPrimary) },
                        trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Flix.TextSecondary) },
                        onClick = { drill = f },
                    )
                }
            } else {
                DropdownMenuItem(
                    text = { Text(d.title, color = Flix.TextSecondary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = Flix.TextSecondary) },
                    onClick = { drill = null },
                )
                val values = rememberServerLoad("values", section.key, d.key) { a, s -> a.plex.filterValues(s, d.key) }
                when (values) {
                    is Load.Ready -> values.value.forEach { v ->
                        val a = LibraryBrowse.applyValue(d, v)
                        MenuItem(v.title, applied.query == a.query) { open = false; onFilter(a) }
                    }
                    is Load.Failed -> DropdownMenuItem(text = { Text("Couldn't load: ${values.message}", color = Flix.TextSecondary) }, onClick = {})
                    else -> DropdownMenuItem(text = { Text("Loading…", color = Flix.TextSecondary) }, onClick = {})
                }
            }
        }
    }
}

@Composable
private fun CollectionsTab(list: Load<List<Metadata>>, onOpen: (Metadata) -> Unit) {
    LoadView(list) { cols ->
        if (cols.isEmpty()) {
            Text("No collections in this library.", color = Flix.TextSecondary, modifier = Modifier.padding(16.dp))
            return@LoadView
        }
        PrefetchPosters(cols)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(112.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(cols, key = { it.ratingKey }) { c ->
                val n = c.childCount ?: 0
                PosterCard(c, { onOpen(c) }, width = null, subtitle = if (n == 1) "1 item" else "$n items")
            }
        }
    }
}

/** Genres as coloured tiles, each over a picture from one of its titles. */
@Composable
private fun CategoriesTab(genres: Load<List<Directory>>, art: Map<String, String>, onPick: (LibraryBrowse.Filter, Directory) -> Unit) {
    LoadView(genres) { list ->
        if (list.isEmpty()) {
            Text("No categories in this library.", color = Flix.TextSecondary, modifier = Modifier.padding(16.dp))
            return@LoadView
        }
        val genre = LibraryBrowse.Filter("genre", "Genre", false, list.first().type)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(list, key = { _, g -> g.key }) { i, g -> CategoryTile(g, art[g.key], i) { onPick(genre, g) } }
        }
    }
}

@Composable
private fun CategoryTile(genre: Directory, art: String?, index: Int, onClick: () -> Unit) {
    val color = Color(LibraryBrowse.categoryColor(index))
    FocusCard(onClick) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(color), contentAlignment = Alignment.Center) {
            if (art != null) PlexImage(art, 480, 270, Modifier.fillMaxSize(), backdrop = true)
            Box(Modifier.fillMaxSize().background(color.copy(alpha = 0.78f)))
            Text(
                genre.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White,
                textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp),
            )
        }
    }
}

@Composable
fun PosterGrid(items: List<Metadata>, onOpen: (Metadata) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(112.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(items, key = { it.ratingKey }) { m -> PosterCard(m, { onOpen(m) }, width = null) }
    }
}

@Composable
fun SearchScreen(onOpen: (Metadata) -> Unit) {
    val app = app()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<Load<List<SearchResults.ServerHits>>?>(null) }
    // Find the servers while the user is still typing.
    LaunchedEffect(Unit) { app.warmUpSearch() }
    LaunchedEffect(query) {
        if (query.length < 2) { results = null; return@LaunchedEffect }
        delay(250)
        results = Load.Loading
        try {
            app.searchAll(query).collect { results = Load.Ready(it) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { results = Load.Failed(e.message ?: "error") }
    }
    Column(Modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text("Movies, shows, episodes, collections on all your servers") },
                modifier = Modifier.weight(1f),
            )
            // Say it instead: what's heard goes into the box and is searched straight away.
            VoiceSearchButton(onHeard = { query = it })
        }
        results?.let { r ->
            LoadView(r) { all ->
                SearchHits(all, query) { hits, item ->
                    scope.launch {
                        app.openOn(hits)
                        onOpen(item)
                    }
                }
            }
        }
    }
}

/**
 * A microphone button, on devices that can turn speech into text (phones, Android TV and Google
 * TV, and Fire TV models that offer it to apps). Press it, speak, and [onHeard] gets the words.
 * Not shown where the device has no speech recognition.
 */
@Composable
fun VoiceSearchButton(onHeard: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val intent = remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say a title to search for")
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }
    val available = remember { VoiceSearch.available(context, intent) }
    if (!available) return
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val heard = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
        VoiceSearch.bestOf(heard)?.let(onHeard)
    }
    androidx.compose.material3.IconButton(
        onClick = { runCatching { launcher.launch(intent) } },
        modifier = Modifier.padding(start = 8.dp).size(56.dp)
            .semantics { contentDescription = "Search by voice" },
    ) { Icon(Icons.Filled.Mic, null, tint = Flix.Primary) }
}

/** Results by server: a heading per server when there's more than one, then its posters. */
@Composable
private fun SearchHits(all: List<SearchResults.ServerHits>, query: String, onOpen: (SearchResults.ServerHits, Metadata) -> Unit) {
    val total = all.sumOf { it.items.size }
    val searching = all.any { it.loading }
    val headings = all.size > 1
    LazyVerticalGrid(
        columns = GridCells.Adaptive(112.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (total == 0 && !searching) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Nothing found for \"$query\"" + if (headings) " on your ${all.size} servers." else ".", color = Flix.TextSecondary)
            }
        }
        for (hits in all) {
            if (!headings && hits.loading) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "l-${hits.id}") {
                    Text("Searching…", color = Flix.TextSecondary)
                }
            }
            if (headings && (hits.items.isNotEmpty() || hits.error != null || hits.loading)) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "h-${hits.id}") {
                    Column(Modifier.padding(top = 8.dp)) {
                        Text(hits.name, style = MaterialTheme.typography.titleMedium, color = Flix.TextPrimary)
                        Text(
                            if (hits.loading) "Searching…" else hits.error?.let { "Couldn't search this server: $it" }
                                ?: "${hits.items.size} result${if (hits.items.size == 1) "" else "s"}" + if (hits.current) "" else " · opens on this server",
                            style = MaterialTheme.typography.bodySmall, color = Flix.TextSecondary,
                        )
                    }
                }
            }
            items(hits.items, key = { "${hits.id}-${it.ratingKey}" }) { m -> PosterCard(m, { onOpen(hits, m) }, width = null, library = m.librarySectionTitle) }
        }
    }
}
