package app.flixgoplxy.player

/**
 * How the video and the audio reach the player, in Plex's terms:
 *  - Direct play: the original file, untouched.
 *  - Direct stream: the server copies the track as it is into a new stream.
 *  - Transcode: the server converts it.
 */
object StreamDecision {
    const val DIRECT_PLAY = "Direct play"
    const val DIRECT_STREAM = "Direct stream"
    const val TRANSCODE = "Transcode"

    /** Plex's codec name for a player MIME type ("audio/eac3" -> "eac3"); null when unknown. */
    fun codecOf(mime: String?): String? = when (mime?.lowercase()) {
        null -> null
        "video/hevc", "video/dolby-vision" -> "hevc"
        "video/avc" -> "h264"
        "video/av01" -> "av1"
        "video/x-vnd.on2.vp9" -> "vp9"
        "video/mpeg2" -> "mpeg2video"
        "video/wvc1" -> "vc1"
        "audio/eac3", "audio/eac3-joc" -> "eac3"
        "audio/ac3" -> "ac3"
        "audio/mp4a-latm" -> "aac"
        "audio/vnd.dts", "audio/vnd.dts.hd", "audio/vnd.dts.uhd" -> "dts"
        "audio/true-hd" -> "truehd"
        "audio/flac" -> "flac"
        "audio/mpeg" -> "mp3"
        "audio/opus" -> "opus"
        "audio/vorbis" -> "vorbis"
        else -> mime.substringAfter('/')
    }

    /** "dca" is how Plex sometimes names DTS. */
    private fun norm(codec: String?) = codec?.lowercase()?.let { if (it == "dca") "dts" else it }

    /**
     * The video: [sourceKbps] is the file's bitrate, [limitKbps] the quality picked (0: original),
     * [streamMime] what the player is actually getting.
     */
    fun video(mode: PlaybackMode, sourceCodec: String?, streamMime: String?, sourceKbps: Int?, limitKbps: Int): String = when (mode) {
        PlaybackMode.DIRECT -> DIRECT_PLAY
        PlaybackMode.CONVERT_AUDIO -> DIRECT_STREAM
        PlaybackMode.CONVERT_ALL -> TRANSCODE
        PlaybackMode.USER_QUALITY -> {
            val sameCodec = codecOf(streamMime)?.let { it == norm(sourceCodec) } ?: false
            val overLimit = limitKbps > 0 && (sourceKbps ?: Int.MAX_VALUE) > limitKbps
            if (sameCodec && !overLimit) DIRECT_STREAM else TRANSCODE
        }
    }

    /** The audio: copied when the stream carries the file's own codec. */
    fun audio(mode: PlaybackMode, sourceCodec: String?, streamMime: String?): String {
        if (mode == PlaybackMode.DIRECT) return DIRECT_PLAY
        val got = codecOf(streamMime) ?: return if (mode == PlaybackMode.CONVERT_AUDIO) TRANSCODE else "…"
        val src = norm(sourceCodec)
        return if (src == null || got == src) DIRECT_STREAM else "$TRANSCODE (${src.uppercase()} → ${got.uppercase()})"
    }
}
