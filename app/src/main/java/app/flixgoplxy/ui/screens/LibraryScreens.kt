package app.flixgoplxy.ui.screens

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
import app.flixgoplxy.ui.theme.Flix
import kotlinx.coroutines.delay

@Composable
fun LibraryScreen(onOpen: (Metadata) -> Unit) {
    val sections = rememberServerLoad(Unit) { app, server -> app.plex.sections(server) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf("titleSort") }
    LoadView(sections) { list ->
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
                val items = rememberServerLoad(key, sort) { app, server -> app.plex.sectionItems(server, key, sort).also { MetadataCache.seed(it) } }
                LoadView(items) { PosterGrid(it, onOpen) }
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
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<Load<List<Metadata>>?>(null) }
    LaunchedEffect(query) {
        if (query.length < 2) { results = null; return@LaunchedEffect }
        delay(350)
        results = Load.Loading
        results = try {
            val server = app.server() ?: error("No server")
            Load.Ready(app.plex.search(server, query).also { MetadataCache.seed(it) })
        } catch (e: Exception) { Load.Failed(e.message ?: "error") }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            placeholder = { Text("Movies, shows, episodes") },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        results?.let { r -> LoadView(r) { PosterGrid(it, onOpen) } }
    }
}
