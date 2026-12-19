package app.flixgoplxy.data

object Watch {
    /** Stopped in the last 10% of the video: counts as watched, as Plex itself does. */
    fun finished(timeMs: Long, durationMs: Long): Boolean = durationMs > 0 && timeMs >= durationMs * 9 / 10
}
