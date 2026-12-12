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

/** Choosing between hardware and software video decoders. */
object VideoDecoders {

    /**
     * Hardware decoders first, keeping the order within each group. Android ranks decoders by
     * the limits they report, and many TV boxes report their hardware decoder as smaller than
     * it is (say, 1080p only), so the software decoder, which claims 4K but can't keep up,
     * would win. A hardware decoder that really can't play the file fails to start, and the
     * player then moves on to the next decoder in the list.
     */
    fun hardwareFirst(decoders: List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo>) =
        decoders.sortedBy { if (it.softwareOnly || isSoftware(it.name)) 1 else 0 }

    /** Names Android gives its software (CPU) video decoders. */
    fun isSoftware(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.") ||
            n.startsWith("ffmpeg") || n.startsWith("libvpx") || n.startsWith("libgav1")
    }
}
