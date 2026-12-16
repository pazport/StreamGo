package app.flixgoplxy.data

import java.net.URLEncoder

/**
 * The choices above a library's grid (the same in the Roku app's Plex.brs): what to show
 * (movies, shows, seasons, episodes or folders), a filter, and the sort order.
 */
object LibraryBrowse {
    /** What the grid lists: a Plex item type, or folders when [type] is null. */
    data class Kind(val type: Int?, val title: String)

    fun kinds(sectionType: String): List<Kind> = when (sectionType) {
        "show" -> listOf(Kind(2, "Shows"), Kind(3, "Seasons"), Kind(4, "Episodes"), Kind(null, "Folders"))
        else -> listOf(Kind(1, "Movies"), Kind(null, "Folders"))
    }

    data class Sort(val key: String, val descKey: String, val title: String, val defaultDesc: Boolean)

    /** Used when the server doesn't list its sorts. */
    val fallbackSorts = listOf(
        Sort("titleSort", "titleSort:desc", "Title", false),
        Sort("year", "year:desc", "Year", true),
        Sort("originallyAvailableAt", "originallyAvailableAt:desc", "Release Date", true),
        Sort("rating", "rating:desc", "Critic Rating", true),
        Sort("audienceRating", "audienceRating:desc", "Audience Rating", true),
        Sort("contentRating", "contentRating:desc", "Content Rating", false),
        Sort("duration", "duration:desc", "Duration", true),
        Sort("viewCount", "viewCount:desc", "Plays", true),
        Sort("addedAt", "addedAt:desc", "Date Added", true),
        Sort("lastViewedAt", "lastViewedAt:desc", "Date Viewed", true),
        Sort("random", "random", "Randomly", false),
    )

    /** The server's sorts (/library/sections/N/sorts), or [fallbackSorts]. */
    fun sorts(dirs: List<Directory>): List<Sort> =
        dirs.filter { it.key.isNotBlank() && it.title.isNotBlank() }
            .map { Sort(it.key, it.descKey.ifBlank { "${it.key}:desc" }, it.title, it.defaultDirection == "desc") }
            .ifEmpty { fallbackSorts }

    fun sortParam(sort: Sort, desc: Boolean): String = if (desc) sort.descKey else sort.key

    /** A filter the server offers: on/off ([boolean]), or one with values to pick from. */
    data class Filter(val name: String, val title: String, val boolean: Boolean, val key: String)

    fun filters(dirs: List<Directory>): List<Filter> =
        dirs.filter { it.filter.isNotBlank() && it.title.isNotBlank() }
            .map { Filter(it.filter, it.title, it.filterType == "boolean", it.key) }

    /** The filter in use: [query] is added to the listing; null shows everything. */
    data class Applied(val label: String, val query: String?) {
        companion object { val All = Applied("All", null) }
    }

    fun applyBoolean(f: Filter) = Applied(f.title, "${f.name}=1")

    /** [value] from a filter's list (e.g. one genre): its own listing link's query when given. */
    fun applyValue(f: Filter, value: Directory): Applied {
        val q = value.fastKey.substringAfter('?', "").takeIf { it.isNotBlank() }
            ?: "${f.name}=${URLEncoder.encode(value.key, "UTF-8")}"
        return Applied("${f.title}: ${value.title}", q)
    }

    /** The listing for one page of the grid. [folder] is a folder's own key when inside one. */
    fun listPath(sectionKey: String, kind: Kind, sort: String, applied: Applied, folder: String? = null): String {
        if (kind.type == null) return folder ?: "/library/sections/$sectionKey/folder"
        val q = buildList {
            add("type=${kind.type}")
            add("sort=$sort")
            applied.query?.let { add(it) }
        }
        return "/library/sections/$sectionKey/all?" + q.joinToString("&")
    }

    fun countLabel(n: Int): String = "%,d".format(n)

    /** Category tile colours, by position, so neighbours differ. ARGB. */
    val categoryColors = longArrayOf(
        0xFF2E8B94, 0xFFB0465E, 0xFF3F8F45, 0xFF8E4A9E, 0xFF6A3A78, 0xFF3A5A8C, 0xFFB0602E,
        0xFF9C8A6A, 0xFFB08A2E, 0xFFB05A50, 0xFF8C2A22, 0xFF2E6B50, 0xFF4F9A6A, 0xFF7A7A20,
        0xFF6A4FA0, 0xFF2A6F8C,
    )

    fun categoryColor(index: Int): Long = categoryColors[Math.floorMod(index, categoryColors.size)]
}
