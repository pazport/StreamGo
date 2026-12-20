package app.flixgoplxy.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Reading Plex search answers, and the results of searching every server. */
object SearchResults {
    val TYPES = setOf("movie", "show", "episode", "collection")

    /**
     * Titles in a Plex search answer, whichever form it takes:
     * `/hubs/search` (MediaContainer.Hub[].Metadata[]) or `/library/search`
     * (MediaContainer.SearchResult[].Metadata, one item each). Only movies, shows, episodes and
     * collections, each once.
     */
    fun parse(json: Json, body: String): List<Metadata> {
        val mc = runCatching { json.parseToJsonElement(body).jsonObject["MediaContainer"] as? JsonObject }.getOrNull()
            ?: return emptyList()
        val found = mutableListOf<JsonElement>()
        fun collect(e: JsonElement?) {
            when (e) {
                is JsonArray -> found.addAll(e)
                is JsonObject -> found.add(e)
                else -> {}
            }
        }
        // Collections can come as Directory entries rather than Metadata.
        (mc["Hub"] as? JsonArray)?.forEach { h -> collect((h as? JsonObject)?.get("Metadata")); collect((h as? JsonObject)?.get("Directory")) }
        (mc["SearchResult"] as? JsonArray)?.forEach { r -> collect((r as? JsonObject)?.get("Metadata")); collect((r as? JsonObject)?.get("Directory")) }
        collect(mc["Metadata"])
        collect(mc["Directory"])
        return found.mapNotNull { runCatching { json.decodeFromJsonElement(Metadata.serializer(), it) }.getOrNull() }
            .filter { it.type in TYPES && it.ratingKey.isNotEmpty() }
            .distinctBy { it.ratingKey }
    }

    /**
     * The same item with its artwork as full addresses on [server], so it shows while another
     * server is the selected one.
     */
    fun withServerArt(m: Metadata, server: PlexClient.Server): Metadata {
        fun abs(p: String?) = p?.let {
            if (it.startsWith("/")) "${server.uri}$it${if ('?' in it) '&' else '?'}X-Plex-Token=${server.token}" else it
        }
        return m.copy(thumb = abs(m.thumb), art = abs(m.art), parentThumb = abs(m.parentThumb),
            grandparentThumb = abs(m.grandparentThumb), grandparentArt = abs(m.grandparentArt))
    }

    /** One server's answer: its titles, or why it couldn't be searched; [loading] until it answers. */
    data class ServerHits(
        val id: String,
        val name: String,
        val server: PlexClient.Server?,
        val current: Boolean,
        val items: List<Metadata>,
        val error: String? = null,
        val loading: Boolean = false,
    )

    /** Collections first (they're few and easy to miss among episodes), then the rest, each once. */
    fun merge(collections: List<Metadata>, items: List<Metadata>): List<Metadata> =
        (collections + items.sortedBy { it.type != "collection" }).distinctBy { it.ratingKey }

    /**
     * Gives each title the name of the library it's in, from [libraries] by its section ID,
     * when the server's answer didn't include the name.
     */
    fun withLibraryNames(items: List<Metadata>, libraries: List<Directory>): List<Metadata> {
        val names = libraries.associate { it.key to it.title }
        return items.map { m ->
            if (!m.librarySectionTitle.isNullOrBlank()) m
            else names[m.librarySectionID?.toString()]?.let { m.copy(librarySectionTitle = it) } ?: m
        }
    }

    /** Which of Plex's two searches gave a server's answer; asked first next time. */
    enum class Mode { HUB, LIBRARY }

    /** A server's titles and the search that found them (null when neither found anything). */
    data class Answer(val items: List<Metadata>, val mode: Mode?)

    /**
     * Picks a server's answer once one or both searches are in (null = still waiting for one):
     * hub search's as soon as it finds something, otherwise library search's.
     */
    fun choose(hub: Result<List<Metadata>>?, library: Result<List<Metadata>>?): Result<Answer>? {
        hub?.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return Result.success(Answer(it, Mode.HUB)) }
        if (hub == null || library == null) return null
        library.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return Result.success(Answer(it, Mode.LIBRARY)) }
        if (hub.isSuccess || library.isSuccess) return Result.success(Answer(emptyList(), null))
        return Result.failure(hub.exceptionOrNull() ?: library.exceptionOrNull() ?: java.io.IOException("Search failed"))
    }
}
