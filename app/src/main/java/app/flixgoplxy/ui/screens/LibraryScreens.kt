package app.flixgoplxy.ui.screens

import app.flixgoplxy.data.LibraryOrder
import kotlinx.coroutines.flow.map

import app.flixgoplxy.data.Directory
import app.flixgoplxy.data.SavedLists
import androidx.compose.material3.MaterialTheme
import app.flixgoplxy.data.SearchResults
import kotlinx.coroutines.launch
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
import androidx.compose.runtime.produceState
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

/** One library: Recommended rows, the full Library with filter and sort, its Collections, and Categories (genres). */
@Composable
private fun LibrarySection(section: Directory, onOpen: (Metadata) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    // The Library tab's choices, kept while switching tabs.
    val kinds = remember(section.type) { LibraryBrowse.kinds(section.type) }
    var kindIndex by rememberSaveable { mutableStateOf(0) }
    var sortKey by rememberSaveable { mutableStateOf("titleSort") }
    var desc by rememberSaveable { mutableStateOf(false) }
    var applied by remember { mutableStateOf(LibraryBrowse.Applied.All) }
    Column(Modifier.fillMaxSize()) {
        LibraryTabs(tab) { tab = it }
        when (tab) {
            0 -> RecommendedTab(section, onOpen)
            1 -> LibraryTab(
                section, kinds, kindIndex, sortKey, desc, applied, onOpen,
                onKind = { kindIndex = it; applied = LibraryBrowse.Applied.All },
                onSort = { k, d -> sortKey = k; desc = d },
                onFilter = { applied = it },
            )
            2 -> CollectionsTab(section, onOpen)
            else -> CategoriesTab(section) { f, value ->
                kindIndex = 0
                applied = LibraryBrowse.applyValue(f, value)
                tab = 1
            }
        }
    }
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
private fun RecommendedTab(section: Directory, onOpen: (Metadata) -> Unit) {
    val hubs = rememberSavedLoad(
        "sechubs-${section.key}", kotlinx.serialization.builtins.ListSerializer(Hub.serializer()), section.key,
        seed = { list -> list.forEach { MetadataCache.seed(it.metadata) } },
    ) { app, server -> app.plex.sectionHubs(server, section.key) }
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
    kindIndex: Int,
    sortKey: String,
    desc: Boolean,
    applied: LibraryBrowse.Applied,
    onOpen: (Metadata) -> Unit,
    onKind: (Int) -> Unit,
    onSort: (String, Boolean) -> Unit,
    onFilter: (LibraryBrowse.Applied) -> Unit,
) {
    val app = app()
    val scope = rememberCoroutineScope()
    val kind = kinds.getOrElse(kindIndex) { kinds.first() }
    val sortDirs = rememberServerLoad("sorts", section.key, kind.type) { a, s -> a.plex.librarySorts(s, section.key, kind.type) }
    val filterDirs = rememberServerLoad("filters", section.key, kind.type) { a, s -> a.plex.libraryFilters(s, section.key, kind.type) }
    val sorts = LibraryBrowse.sorts((sortDirs as? Load.Ready)?.value.orEmpty())
    val filters = LibraryBrowse.filters((filterDirs as? Load.Ready)?.value.orEmpty())
    val sort = sorts.firstOrNull { it.key == sortKey } ?: sorts.first()
    val folders = remember(section.key) { mutableStateListOf<Pair<String, String>>() }
    val path = LibraryBrowse.listPath(section.key, kind, LibraryBrowse.sortParam(sort, desc), applied, folders.lastOrNull()?.first)

    // The grid, a page at a time as you scroll.
    val items = remember(path) { mutableStateListOf<Metadata>() }
    var total by remember(path) { mutableStateOf(-1) }
    var loading by remember(path) { mutableStateOf(false) }
    var error by remember(path) { mutableStateOf<String?>(null) }
    fun loadMore() {
        if (loading || (total >= 0 && items.size >= total)) return
        loading = true
        scope.launch {
            try {
                val server = app.server() ?: throw IllegalStateException("No server selected")
                val (t, page) = app.plex.libraryPage(server, path, items.size, 120)
                MetadataCache.seed(page.filter { it.ratingKey.isNotEmpty() })
                items.addAll(page)
                total = if (page.isEmpty()) items.size else t
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally { loading = false }
        }
    }
    LaunchedEffect(path) { loadMore() }
    androidx.activity.compose.BackHandler(enabled = folders.isNotEmpty()) { folders.removeAt(folders.lastIndex) }

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (kind.type != null) FilterMenu(section, applied, filters, onFilter)
        Choice(kind.title, kinds.map { it.title to (it == kind) }) { onKind(it); folders.clear() }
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
    val nearEnd by remember(path) { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > items.size - 30 } }
    LaunchedEffect(nearEnd, items.size) { if (nearEnd && items.isNotEmpty()) loadMore() }
    when {
        items.isEmpty() && error != null -> Text("Couldn't load this library: $error", color = Flix.TextSecondary, modifier = Modifier.padding(16.dp))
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
private fun CollectionsTab(section: Directory, onOpen: (Metadata) -> Unit) {
    val list = rememberSavedLoad(
        "seccollections-${section.key}", kotlinx.serialization.builtins.ListSerializer(Metadata.serializer()), section.key,
    ) { app, server -> app.plex.sectionCollections(server, section.key) }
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
private fun CategoriesTab(section: Directory, onPick: (LibraryBrowse.Filter, Directory) -> Unit) {
    val type = LibraryBrowse.kinds(section.type).first().type
    val genres = rememberSavedLoad(
        "secgenres-${section.key}", kotlinx.serialization.builtins.ListSerializer(Directory.serializer()), section.key,
    ) { app, server ->
        val path = app.plex.libraryFilters(server, section.key, type).firstOrNull { it.filter == "genre" }?.key
            ?: "/library/sections/${section.key}/genre"
        app.plex.filterValues(server, path).map { it.copy(type = path) }
    }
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
            itemsIndexed(list, key = { _, g -> g.key }) { i, g -> CategoryTile(section, g, i) { onPick(genre, g) } }
        }
    }
}

private val genreArtCache = java.util.concurrent.ConcurrentHashMap<String, String>()

@Composable
private fun CategoryTile(section: Directory, genre: Directory, index: Int, onClick: () -> Unit) {
    val app = app()
    val cacheKey = "${section.key}|${genre.key}"
    val art by produceState(genreArtCache[cacheKey], cacheKey) {
        if (value == null) runCatching {
            val server = app.server() ?: return@runCatching
            app.plex.genreArt(server, section.key, genre, "genre")?.let { genreArtCache[cacheKey] = it; value = it }
        }
    }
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
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            placeholder = { Text("Movies, shows, episodes, collections on all your servers") },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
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
            items(hits.items, key = { "${hits.id}-${it.ratingKey}" }) { m -> PosterCard(m, { onOpen(hits, m) }, width = null) }
        }
    }
}
