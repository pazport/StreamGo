package app.flixgoplxy.data

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Remembers where images actually load from, so each image is fetched once from the right place.
 *
 * Some servers answer 404 for artwork they list. After a few of those in a row, the app stops
 * asking that server first and goes straight to Plex's online artwork for items that have a Plex ID.
 * Any image that loads from the server switches it back.
 */
object ImageRoutes {
    private const val MISSES_BEFORE_SKIPPING = 3

    /** Image key -> URL that worked. */
    private val resolved = ConcurrentHashMap<String, String>()
    private val serverMisses = ConcurrentHashMap<String, AtomicInteger>()

    fun known(key: String): String? = resolved[key]
    fun remember(key: String, url: String) {
        if (resolved.size > 5000) resolved.clear()
        resolved[key] = url
    }

    fun serverMiss(host: String) { serverMisses.getOrPut(host) { AtomicInteger() }.incrementAndGet() }
    fun serverHit(host: String) { serverMisses[host]?.set(0) }
    fun serverLacksImages(host: String): Boolean = (serverMisses[host]?.get() ?: 0) >= MISSES_BEFORE_SKIPPING
}
