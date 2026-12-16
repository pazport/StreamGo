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

@Composable
fun LibraryScreen(onOpen: (Metadata) -> Unit) {
    val sections = rememberSavedLoad("sections", kotlinx.serialization.builtins.ListSerializer(Directory.serializer()), Unit) { app, server -> app.plex.sections(server) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf("titleSort") }
    val app = app()
    val serverId by app.settings.flow.map { it.serverId }.collectAsState(initial = null)
    val order by remember(serverId) { app.settings.libraryOrder(serverId) }.collectAsState(initial = emptyList())
    LoadView(sections) { unordered ->
        // In the order picked in Settings > Library order.
        val list = LibraryOrder.apply(unordered, order) { it.key }
        val key = selected ?: list.firstOrNull()?.key
        Column(Modifier.fillMaxSize()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.key }) { s ->
                    FilterChip(
                        selected = s.key == key, onClick = { selected = s.key }, label = { Text(s.title) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Flix.Primary.copy(alpha = 0.25f)),
                    )
                }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val sorts = listOf("titleSort" to "A–Z", "addedAt:desc" to "Recently added", "originallyAvailableAt:desc" to "Release date", "rating:desc" to "Rating")
                items(sorts) { (v, label) ->
                    FilterChip(selected = sort == v, onClick = { sort = v }, label = { Text(label) })
                }
            }
            if (key != null) {
                val items = rememberSavedLoad(
                    "section-$key-$sort", kotlinx.serialization.builtins.ListSerializer(Metadata.serializer()), key, sort,
                    seed = { MetadataCache.seed(it) },
                ) { app, server -> app.plex.sectionItems(server, key, sort) }
                LoadView(items) {
                    PrefetchPosters(it)
                    PosterGrid(it, onOpen)
                }
            }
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
