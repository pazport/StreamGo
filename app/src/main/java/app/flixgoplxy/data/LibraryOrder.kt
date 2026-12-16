package app.flixgoplxy.data

/** The order the user picked for their libraries (Settings > Library order). */
object LibraryOrder {
    /** [items] in the saved [order]: those in it first, then any others in the server's order. */
    fun <T> apply(items: List<T>, order: List<String>, key: (T) -> String): List<T> {
        if (order.isEmpty()) return items
        val byKey = items.associateBy(key)
        val first = order.distinct().mapNotNull { byKey[it] }
        val placed = first.map(key).toSet()
        return first + items.filter { key(it) !in placed }
    }

    /** A copy of [list] with item [from] moved to [to]; unchanged when either is out of range. */
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun parse(text: String?): List<String> = text?.split(',')?.filter { it.isNotEmpty() }.orEmpty()
}
