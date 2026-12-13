package app.flixgoplxy.player

import app.flixgoplxy.FlixApp
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.data.MediaInfo
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.PlexClient

/** The audio track a title should play with, as picked on its details page. */
object AudioChoice {
    /**
     * [meta] with the audio track to play marked as chosen. For an episode, the language picked
     * for its show wins; the server is told too, so server conversion uses the same track.
     */
    suspend fun apply(app: FlixApp, server: PlexClient.Server?, meta: Metadata): Metadata {
        val showKey = meta.grandparentRatingKey ?: return meta
        val wanted = MediaInfo.preferLanguage(meta, app.settings.showAudioLanguage(showKey)) ?: return meta
        val part = meta.media.firstOrNull()?.parts?.firstOrNull()
        if (server != null && part != null) {
            runCatching { app.plex.selectAudio(server, part.id, wanted.id) }
                .onFailure { Diagnostics.record("Audio choice", it.message ?: "failed") }
        }
        return MediaInfo.withSelectedAudio(meta, wanted.id)
    }

    /** Where the chosen track sits among the file's audio tracks, or -1. */
    fun ordinal(meta: Metadata?): Int {
        meta ?: return -1
        val s = MediaInfo.chosenAudio(meta) ?: return -1
        return MediaInfo.audioOrdinal(meta, s)
    }
}
