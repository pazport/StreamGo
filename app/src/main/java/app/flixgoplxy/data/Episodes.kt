package app.flixgoplxy.data

/** The episodes either side of one, for the player's previous and next buttons. */
object Episodes {
    data class Around(val previous: Metadata?, val next: Metadata?)

    /**
     * In season and episode order. Specials (season 0) only count when the current episode is
     * one, so the last episode of a season leads on to the next season, not to a special.
     */
    fun around(all: List<Metadata>, ratingKey: String): Around {
        val episodes = all.filter { it.type == "episode" }
        val current = episodes.firstOrNull { it.ratingKey == ratingKey } ?: return Around(null, null)
        val list = (if ((current.parentIndex ?: 1) == 0) episodes else episodes.filter { (it.parentIndex ?: 1) != 0 })
            .sortedWith(compareBy({ it.parentIndex ?: 0 }, { it.index ?: 0 }))
        val i = list.indexOfFirst { it.ratingKey == ratingKey }
        return Around(list.getOrNull(i - 1), list.getOrNull(i + 1))
    }
}
