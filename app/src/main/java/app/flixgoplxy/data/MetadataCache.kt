package app.flixgoplxy.data

import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory cache so the details screen can show something instantly.
 *
 * Items seen in lists (Home, Library, Search) are stored as "partial" entries: they already have
 * the title, year, summary and artwork. Full entries come from /library/metadata and carry
 * media info, cast and genres. Children (seasons, episodes) are cached too.
 */
object MetadataCache {
    private val partial = ConcurrentHashMap<String, Metadata>()
    private val full = ConcurrentHashMap<String, Metadata>()
    private val children = ConcurrentHashMap<String, List<Metadata>>()

    fun seed(items: List<Metadata>) = items.forEach { if (it.ratingKey.isNotEmpty()) partial.putIfAbsent(it.ratingKey, it) }
    fun seed(item: Metadata) { if (item.ratingKey.isNotEmpty()) partial[item.ratingKey] = item }

    /** Best thing we have right now: full if loaded, otherwise what the list showed. */
    fun peek(ratingKey: String): Metadata? = full[ratingKey] ?: partial[ratingKey]
    fun fullOrNull(ratingKey: String): Metadata? = full[ratingKey]
    fun putFull(item: Metadata) { full[item.ratingKey] = item }

    fun childrenOf(ratingKey: String): List<Metadata>? = children[ratingKey]
    fun putChildren(ratingKey: String, list: List<Metadata>) {
        children[ratingKey] = list
        seed(list)
    }

    fun clear() { partial.clear(); full.clear(); children.clear() }
}
