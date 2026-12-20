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
        // "OMX.ffmpeg.*" / "c2.ffmpeg.*": FFmpeg on the CPU, which some TV boxes list among
        // their system decoders (and may even flag as hardware).
        return n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw.") ||
            n.contains("ffmpeg") || n.startsWith("libvpx") || n.startsWith("libgav1") ||
            n.startsWith("omx.sw.") || n.contains("avcodec")
    }
}

/**
 * Spots a connection too slow for the video: playback keeps running dry (say, buffering every
 * few seconds on a Fire TV Stick's Wi-Fi with a large 4K file). After [times] stops within
 * [windowMs], [update] returns, once, a quality the measured download speed can keep up with.
 * Call it about once a second.
 */
class RebufferWatch(private val times: Int = 3, private val windowMs: Long = 120_000) {
    private val stops = ArrayDeque<Long>()
    private val samples = ArrayDeque<Pair<Long, Long>>()
    private var wasBuffering = false
    private var reported = false

    /**
     * [buffering]: playback started and has now run dry. [bytes]: all bytes downloaded so far.
     * [currentKbps]: the quality now (0 = the original file). Returns the quality to switch to.
     */
    fun update(nowMs: Long, buffering: Boolean, bytes: Long, currentKbps: Int): Int? {
        samples.addLast(nowMs to bytes)
        while (samples.size > 1 && nowMs - samples.first().first > windowMs) samples.removeFirst()
        if (buffering && !wasBuffering) stops.addLast(nowMs)
        wasBuffering = buffering
        while (stops.isNotEmpty() && nowMs - stops.first() > windowMs) stops.removeFirst()
        if (reported || stops.size < times) return null
        val first = samples.first()
        val ms = nowMs - first.first
        if (ms < 10_000) return null
        val kbps = (bytes - first.second) * 8 / ms // bits per millisecond = kbps
        val pick = qualityFor(kbps, currentKbps) ?: return null
        reported = true
        return pick
    }

    fun reset() {
        // Loading straight after (a skip, a restart) is not counted as running dry.
        stops.clear(); samples.clear(); wasBuffering = true; reported = false
    }

    companion object {
        private val LADDER = listOf(20_000, 12_000, 8_000, 4_000, 2_000)

        /**
         * The highest quality that fits in 60% of [speedKbps] (room for Wi-Fi dips), below
         * [currentKbps] when that's set; null when already at the lowest.
         */
        fun qualityFor(speedKbps: Long, currentKbps: Int): Int? {
            val lower = LADDER.filter { currentKbps <= 0 || it < currentKbps }
            if (lower.isEmpty()) return null
            return lower.firstOrNull { it <= speedKbps * 6 / 10 } ?: lower.last()
        }
    }
}
