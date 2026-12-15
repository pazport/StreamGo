package app.flixgoplxy.player

import app.flixgoplxy.FlixApp
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.data.Episodes
import app.flixgoplxy.data.MediaInfo
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.PlexClient

/** The player menus' contents and what picking from them tells the server; shared by both players. */
object PlayerMenus {
    fun audioChoices(meta: Metadata?): List<Choice> {
        meta ?: return emptyList()
        val chosen = MediaInfo.chosenAudio(meta)?.id
        return MediaInfo.audioStreams(meta).map { Choice(it.id.toString(), MediaInfo.trackLabel(it), selected = it.id == chosen) }
    }

    fun subtitleChoices(meta: Metadata?): List<Choice> {
        meta ?: return emptyList()
        val chosen = MediaInfo.chosenSubtitle(meta)?.id
        return listOf(Choice("0", "Off", selected = chosen == null)) +
            MediaInfo.subtitleStreams(meta).map { Choice(it.id.toString(), MediaInfo.subtitleLabel(it), selected = it.id == chosen) }
    }

    fun audioLabel(meta: Metadata?): String? = meta?.let { MediaInfo.chosenAudio(it) }?.let { MediaInfo.trackLabel(it) }
    fun subtitleLabel(meta: Metadata?): String = meta?.let { MediaInfo.chosenSubtitle(it) }?.let { MediaInfo.language(it) ?: "On" } ?: "Off"

    /** "Doctor Who" and "S2 E3 · Title" for an episode; the title and year otherwise. */
    fun titles(meta: Metadata?): Pair<String, String> = when {
        meta == null -> "" to ""
        meta.type == "episode" -> (meta.grandparentTitle ?: meta.title) to "S${meta.parentIndex ?: 0} E${meta.index ?: 0} · ${meta.title}"
        else -> meta.title to (meta.year?.toString() ?: "")
    }

    /** The episodes before and after [meta] in its show. */
    suspend fun around(app: FlixApp, server: PlexClient.Server?, meta: Metadata?): Episodes.Around {
        val show = meta?.grandparentRatingKey
        if (server == null || meta?.type != "episode" || show == null) return Episodes.Around(null, null)
        val all = runCatching { app.plex.allLeaves(server, show) }.getOrDefault(emptyList())
        return Episodes.around(all, meta.ratingKey)
    }

    /** Tells the server the new audio track, and remembers its language for the rest of the show. */
    suspend fun saveAudio(app: FlixApp, server: PlexClient.Server?, meta: Metadata, streamId: Long) {
        val part = meta.media.firstOrNull()?.parts?.firstOrNull()
        if (server != null && part != null) runCatching { app.plex.selectAudio(server, part.id, streamId) }
            .onFailure { Diagnostics.record("Audio choice", it.message ?: "failed") }
        val stream = MediaInfo.audioStreams(meta).firstOrNull { it.id == streamId } ?: return
        val show = meta.grandparentRatingKey ?: return
        MediaInfo.languageKey(stream)?.let { app.settings.setShowAudioLanguage(show, it) }
    }

    /** Tells the server the new subtitles (0: off), so the next episode and other apps follow. */
    suspend fun saveSubtitle(app: FlixApp, server: PlexClient.Server?, meta: Metadata, streamId: Long) {
        val part = meta.media.firstOrNull()?.parts?.firstOrNull() ?: return
        server ?: return
        runCatching { app.plex.selectSubtitle(server, part.id, streamId) }
            .onFailure { Diagnostics.record("Subtitle choice", it.message ?: "failed") }
    }

    /** ExoPlayer's type for a kept-alongside subtitle file, from Plex's codec name. */
    fun subtitleMime(codec: String?): String? = when (codec?.lowercase()) {
        "srt", "subrip" -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
        "ass", "ssa" -> androidx.media3.common.MimeTypes.TEXT_SSA
        "vtt", "webvtt" -> androidx.media3.common.MimeTypes.TEXT_VTT
        "ttml" -> androidx.media3.common.MimeTypes.APPLICATION_TTML
        else -> null
    }
}
