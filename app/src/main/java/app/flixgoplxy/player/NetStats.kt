package app.flixgoplxy.player

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * What the player's network is doing right now, for the controls: bytes downloaded (to work
 * out the speed) and how many connections are open. Counted in [ParallelHttpDataSource].
 */
object NetStats {
    val bytes = AtomicLong()
    val connections = AtomicInteger()

    private var lastBytes = 0L
    private var lastAt = 0L
    private var lastBps = 0L

    /** Download speed in bits per second since the last call (call about once a second). */
    @Synchronized
    fun bitsPerSecond(nowMs: Long = System.currentTimeMillis()): Long {
        val b = bytes.get()
        if (lastAt > 0 && nowMs - lastAt >= 500) {
            lastBps = (b - lastBytes) * 8 * 1000 / (nowMs - lastAt)
            lastBytes = b; lastAt = nowMs
        } else if (lastAt == 0L) {
            lastBytes = b; lastAt = nowMs
        }
        return lastBps
    }

    /** "24.3 Mbps", "850 kbps". */
    fun speedLabel(bps: Long): String = when {
        bps >= 1_000_000 -> "%.1f Mbps".format(java.util.Locale.US, bps / 1_000_000.0)
        else -> "${bps / 1000} kbps"
    }
}
