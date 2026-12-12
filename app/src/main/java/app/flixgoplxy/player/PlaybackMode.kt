package app.flixgoplxy.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException

/** How a server item is being played, from least to most work for the server. */
enum class PlaybackMode(val label: String) {
    /** The original file, untouched. */
    DIRECT("Original file"),
    /** Video copied as-is, audio converted by the server. */
    CONVERT_AUDIO("Server converting audio"),
    /** Video and audio converted by the server. */
    CONVERT_ALL("Server converting video"),
    /** A lower quality the user picked in Settings. */
    USER_QUALITY("Server converting (quality setting)"),
}

/** Decides when to move from direct play to server conversion, and how far. */
@OptIn(UnstableApi::class)
object Fallback {

    /** What the tracks say, before any error: null when the file looks playable as it is. */
    fun fromTracks(mode: PlaybackMode, tracks: Tracks): Pair<PlaybackMode, String>? {
        if (mode != PlaybackMode.DIRECT) return null
        val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        // "Exceeds capabilities" often still plays, so only give up on video with no decoder at all;
        // if it does fail, the error path below takes over.
        if (video.isNotEmpty() && video.none { g -> (0 until g.length).any { g.isTrackSupported(it, true) } }) {
            return PlaybackMode.CONVERT_ALL to "no decoder for ${mimeOf(video)}"
        }
        if (audio.isNotEmpty() && audio.none { g -> (0 until g.length).any { g.isTrackSupported(it, false) } }) {
            return PlaybackMode.CONVERT_AUDIO to "${mimeOf(audio)} can't be decoded or passed through"
        }
        return null
    }

    /** The next mode to try after [error], or null when another mode won't help. */
    fun fromError(mode: PlaybackMode, error: PlaybackException): Pair<PlaybackMode, String>? {
        if (!isFormatProblem(error)) return null
        val mime = (error as? ExoPlaybackException)
            ?.takeIf { it.type == ExoPlaybackException.TYPE_RENDERER }
            ?.rendererFormat?.sampleMimeType
        val audioProblem = (mime != null && MimeTypes.isAudio(mime)) || error.errorCode in AUDIO_OUTPUT_ERRORS
        val reason = "${error.errorCodeName}${mime?.let { " ($it)" } ?: ""}"
        return when (mode) {
            PlaybackMode.DIRECT -> (if (audioProblem) PlaybackMode.CONVERT_AUDIO else PlaybackMode.CONVERT_ALL) to reason
            PlaybackMode.CONVERT_AUDIO -> PlaybackMode.CONVERT_ALL to reason
            PlaybackMode.CONVERT_ALL, PlaybackMode.USER_QUALITY -> null
        }
    }

    private fun isFormatProblem(e: PlaybackException) = e.errorCode in FORMAT_ERRORS || e.errorCode in AUDIO_OUTPUT_ERRORS

    private fun mimeOf(groups: List<Tracks.Group>) =
        groups.firstOrNull()?.takeIf { it.length > 0 }?.getTrackFormat(0)?.let { it.sampleMimeType ?: it.codecs } ?: "unknown"

    private val FORMAT_ERRORS = setOf(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    )
    private val AUDIO_OUTPUT_ERRORS = setOf(
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
    )
}
