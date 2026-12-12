package app.flixgoplxy.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Reading Plex search answers, and the results of searching every server. */
object SearchResults {
    val TYPES = setOf("movie", "show", "episode")

    /**
     * Titles in a Plex search answer, whichever form it takes:
     * `/hubs/search` (MediaContainer.Hub[].Metadata[]) or `/library/search`
     * (MediaContainer.SearchResult[].Metadata, one item each). Only movies, shows and episodes,
     * each once.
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
        (mc["Hub"] as? JsonArray)?.forEach { h -> collect((h as? JsonObject)?.get("Metadata")) }
        (mc["SearchResult"] as? JsonArray)?.forEach { r -> collect((r as? JsonObject)?.get("Metadata")) }
        collect(mc["Metadata"])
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

    /** One server's answer: its titles, or why it couldn't be searched. */
    data class ServerHits(
        val id: String,
        val name: String,
        val server: PlexClient.Server?,
        val current: Boolean,
        val items: List<Metadata>,
        val error: String? = null,
    )
}
