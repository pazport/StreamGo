package app.flixgoplxy.data

/**
 * Which episode the Play button on a show or season starts:
 *  - the episode watched most recently, resumed, if it isn't finished;
 *  - otherwise the episode after it;
 *  - nothing watched yet: the first episode;
 *  - finished the last one: the first unwatched episode, else from the start.
 * Specials (season 0) are only picked when resuming one, or when there's nothing else.
 */
object NextUp {
    data class Pick(val episode: Metadata, val resume: Boolean)

    private fun Metadata.inProgress() = (viewOffset ?: 0) > 0
    private fun Metadata.watched() = (viewCount ?: 0) > 0

    fun pick(all: List<Metadata>): Pick? {
        val episodes = all.filter { it.type == "episode" }
        if (episodes.isEmpty()) return null
        val order = compareBy<Metadata>({ it.parentIndex ?: 0 }, { it.index ?: 0 })
        val regular = episodes.filter { (it.parentIndex ?: 1) != 0 }.ifEmpty { episodes }.sortedWith(order)

        val played = episodes.filter { it.inProgress() || it.watched() }
        // Most recently played; when the server gives no times, the furthest one along.
        val last = played.maxWithOrNull(compareBy<Metadata> { it.lastViewedAt ?: 0 }.then(order))
            ?: return Pick(regular.first(), resume = false)
        if (last.inProgress()) return Pick(last, resume = true)

        val i = regular.indexOfFirst { it.ratingKey == last.ratingKey }
        regular.getOrNull(i + 1)?.takeIf { i >= 0 }?.let { return Pick(it, it.inProgress()) }

        val unwatched = regular.firstOrNull { !it.watched() }
        return if (unwatched != null) Pick(unwatched, unwatched.inProgress()) else Pick(regular.first(), resume = false)
    }
}
