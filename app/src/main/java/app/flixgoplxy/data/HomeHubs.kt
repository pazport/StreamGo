package app.flixgoplxy.data

/**
 * The home screen's rows (the Roku channel does the same in Plex.brs): Continue watching, then
 * Recently added TV, Recently added movies, Popular, then the other rows chosen on the server
 * (Plex's Manage Recommendations, "Visible on Home") in the server's order.
 */
object HomeHubs {
    const val POPULAR_TITLE = "Popular in your libraries"

    /** 0 Continue watching, 1 Recently added TV, 2 Recently added movies, 3 Popular, 4 the rest. */
    fun rank(h: Hub): Int {
        if (isContinue(h)) return 0
        val s = "${h.title} ${h.hubIdentifier} ${h.type} ".lowercase()
        val added = "recently added" in s || "recentlyadded" in s || ".recent " in s
        if (added) {
            if (listOf("tv", "television", "show", "episode", "season").any { it in s }) return 1
            if ("movie" in s || "film" in s) return 2
        }
        if ("popular" in s) return 3
        return 4
    }

    fun isContinue(h: Hub): Boolean {
        val s = "${h.hubIdentifier} ${h.title}".lowercase()
        return "home.continue" in s || "continue watching" in s
    }

    /** Rows in home order, one per title, without empty ones (sortedBy keeps the server's order within a group). */
    fun order(hubs: List<Hub>): List<Hub> =
        hubs.filter { it.metadata.isNotEmpty() }
            .distinctBy { it.title.lowercase() }
            .sortedBy { rank(it) }

    /** The most played of [items], most first. */
    fun popular(items: List<Metadata>, limit: Int = 20): List<Metadata> =
        items.filter { (it.viewCount ?: 0) > 0 }
            .distinctBy { it.ratingKey }
            .sortedByDescending { it.viewCount ?: 0 }
            .take(limit)
}
