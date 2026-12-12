package app.flixgoplxy.player

/**
 * Spots playback that should be running but isn't: the player wants to play and has plenty
 * buffered, yet hasn't started, or the position hasn't moved, for [limitSeconds] in a row.
 * Call [update] once a second; it returns a reason once, when the limit is reached.
 */
class StallDetector(private val limitSeconds: Int = 10, private val minBufferedMs: Long = 8_000) {
    private var seconds = 0
    private var lastPosition = -1L
    private var reported = false

    fun update(wantsToPlay: Boolean, isPlaying: Boolean, positionMs: Long, bufferedAheadMs: Long): String? {
        val notStarting = wantsToPlay && !isPlaying && bufferedAheadMs >= minBufferedMs
        val frozen = isPlaying && lastPosition >= 0 && positionMs == lastPosition
        lastPosition = positionMs
        seconds = if (notStarting || frozen) seconds + 1 else 0
        if (seconds < limitSeconds || reported) return null
        reported = true
        return if (frozen) "picture frozen for ${seconds}s" else "not starting after ${seconds}s with ${bufferedAheadMs / 1000}s buffered"
    }

    fun reset() {
        seconds = 0
        lastPosition = -1L
        reported = false
    }
}

/** Names Android gives its software (CPU) video decoders. */
object VideoDecoders {
    fun isSoftware(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.") ||
            n.startsWith("ffmpeg") || n.startsWith("libvpx") || n.startsWith("libgav1")
    }
}
