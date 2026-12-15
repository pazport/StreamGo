package app.flixgoplxy.data

import java.util.Locale

/** Short labels for a title's file: picture quality, audio format and audio languages. */
object MediaInfo {
    private fun part(item: Metadata) = item.media.firstOrNull()?.parts?.firstOrNull()

    fun audioStreams(item: Metadata): List<Stream> = part(item)?.streams.orEmpty().filter { it.streamType == 2 }

    /** The audio track that plays: the one picked for this user, else the file's default, else the first. */
    fun chosenAudio(item: Metadata): Stream? {
        val all = audioStreams(item)
        return all.firstOrNull { it.selected == true } ?: all.firstOrNull { it.default == true } ?: all.firstOrNull()
    }

    fun subtitleStreams(item: Metadata): List<Stream> = part(item)?.streams.orEmpty().filter { it.streamType == 3 }

    /** The subtitles this user has switched on for the file, if any. */
    fun chosenSubtitle(item: Metadata): Stream? = subtitleStreams(item).firstOrNull { it.selected == true }

    /** Subtitles inside the file, in file order (how players number them); kept-alongside files aren't. */
    fun embeddedSubtitleOrdinal(item: Metadata, s: Stream): Int =
        if (s.key != null) -1 else subtitleStreams(item).filter { it.key == null }.indexOfFirst { it.id == s.id }

    /** [item] with [streamId] as its subtitles (0: none). */
    fun withSelectedSubtitle(item: Metadata, streamId: Long): Metadata = item.copy(media = item.media.mapIndexed { mi, m ->
        if (mi != 0) m else m.copy(parts = m.parts.mapIndexed { pi, p ->
            if (pi != 0) p else p.copy(streams = p.streams.map { s ->
                if (s.streamType == 3) s.copy(selected = s.id == streamId) else s
            })
        })
    })

    /** "English · SRT · Forced". */
    fun subtitleLabel(s: Stream): String = listOfNotNull(
        language(s) ?: "Unknown",
        s.title?.takeIf { it.isNotBlank() && !it.equals(language(s), true) },
        s.codec?.uppercase(),
        if (s.forced == true) "Forced" else null,
    ).joinToString(" · ")

    /** "4K Dolby Vision", "1080p HDR", "720p". */
    fun quality(item: Metadata): String? {
        val media = item.media.firstOrNull() ?: return null
        val res = media.videoResolution?.let {
            when {
                it.equals("4k", true) || it == "2160" -> "4K"
                it.all(Char::isDigit) -> "${it}p"
                else -> it.uppercase()
            }
        }
        val video = part(item)?.streams.orEmpty().firstOrNull { it.streamType == 1 }
        val range = when {
            video == null -> null
            video.doviPresent == true || video.displayTitle?.contains("DoVi", true) == true -> "Dolby Vision"
            video.colorTrc == "smpte2084" || video.displayTitle?.contains("HDR", true) == true -> "HDR"
            video.colorTrc == "arib-std-b67" -> "HLG"
            else -> null
        }
        return listOfNotNull(res, range).joinToString(" ").ifEmpty { null }
    }

    /** "AAC 5.1", "TrueHD Atmos 7.1", "DTS-HD MA 5.1". */
    fun audioFormat(s: Stream): String {
        val text = listOfNotNull(s.displayTitle, s.extendedDisplayTitle, s.title).joinToString(" ")
        val name = codecName(s.codec, text)
        val atmos = if (text.contains("Atmos", true) && !name.contains("Atmos")) " Atmos" else ""
        return listOfNotNull(name + atmos, channels(s.channels)).joinToString(" ")
    }

    /** The same for a file without track details (lists only give the file's main audio). */
    fun audioFormat(media: Media?): String? =
        media?.audioCodec?.let { listOfNotNull(codecName(it, ""), channels(media.audioChannels)).joinToString(" ") }

    fun codecName(codec: String?, text: String = ""): String = when (codec?.lowercase()) {
        null, "" -> "Audio"
        "aac" -> "AAC"
        "ac3" -> "Dolby Digital"
        "eac3" -> "Dolby Digital+"
        "truehd" -> "TrueHD"
        "dca", "dts" -> if (text.contains("DTS-HD MA", true) || text.contains("DTS-HD Master", true)) "DTS-HD MA"
            else if (text.contains("DTS:X", true)) "DTS:X" else "DTS"
        "dca-ma", "dts-hd ma" -> "DTS-HD MA"
        "flac" -> "FLAC"
        "opus" -> "Opus"
        "mp3" -> "MP3"
        "vorbis" -> "Vorbis"
        "alac" -> "ALAC"
        else -> if (codec.startsWith("pcm")) "PCM" else codec.uppercase()
    }

    fun channels(n: Int?): String? = when (n) {
        null, 0 -> null; 1 -> "Mono"; 2 -> "Stereo"; 3 -> "2.1"; 6 -> "5.1"; 7 -> "6.1"; 8 -> "7.1"; else -> "${n}ch"
    }

    /** "English", from the stream's name for its language, or its code. */
    fun language(s: Stream): String? {
        s.language?.takeIf { it.isNotBlank() && !it.equals("unknown", true) }?.let { return it }
        val code = s.languageTag ?: s.languageCode ?: return null
        return runCatching { Locale.forLanguageTag(code).getDisplayLanguage(Locale.UK) }.getOrNull()
            ?.takeIf { it.isNotBlank() && !it.equals(code, true) }
            ?: code.uppercase()
    }

    /** Each audio language once, in file order: "English", "French". */
    fun languages(item: Metadata): List<String> = audioStreams(item).mapNotNull(::language).distinct()

    /** One line per track in the audio picker: "English · Dolby Digital 5.1 · Commentary". */
    fun trackLabel(s: Stream): String {
        val name = s.title?.takeIf { t -> t.isNotBlank() && language(s)?.equals(t, true) != true }
        return listOfNotNull(language(s) ?: "Unknown language", audioFormat(s), name).joinToString(" · ")
    }

    /** Same-language key for remembering a choice across a show's episodes. */
    fun languageKey(s: Stream): String? = iso3(s.languageCode ?: s.languageTag) ?: s.language?.lowercase()

    /** The track in [languageKey] to use instead of [current], or null to keep [current]. */
    fun preferLanguage(item: Metadata, languageKey: String?): Stream? {
        if (languageKey.isNullOrEmpty()) return null
        val current = chosenAudio(item)
        if (current != null && languageKey(current) == languageKey) return null
        val same = audioStreams(item).filter { languageKey(it) == languageKey }
        // The main track in that language: most channels, not a commentary.
        return same.sortedWith(compareBy<Stream>({ it.title?.contains("comment", true) == true }, { -(it.channels ?: 0) })).firstOrNull()
    }

    /** Position of [s] among the file's audio tracks (players number them in file order). */
    fun audioOrdinal(item: Metadata, s: Stream): Int = audioStreams(item).indexOfFirst { it.id == s.id }

    /** [item] with [streamId] marked as its chosen audio track. */
    fun withSelectedAudio(item: Metadata, streamId: Long): Metadata = item.copy(media = item.media.mapIndexed { mi, m ->
        if (mi != 0) m else m.copy(parts = m.parts.mapIndexed { pi, p ->
            if (pi != 0) p else p.copy(streams = p.streams.map { st ->
                if (st.streamType == 2) st.copy(selected = st.id == streamId) else st
            })
        })
    })

    private val BIBLIOGRAPHIC = mapOf(
        "fre" to "fra", "ger" to "deu", "dut" to "nld", "chi" to "zho", "cze" to "ces", "gre" to "ell",
        "per" to "fas", "rum" to "ron", "slo" to "slk", "ice" to "isl", "arm" to "hye", "baq" to "eus",
        "mac" to "mkd", "may" to "msa", "alb" to "sqi", "bur" to "mya", "geo" to "kat", "tib" to "bod", "wel" to "cym",
    )

    /** A language code as three letters, the same whichever form it came in ("en", "eng", "fre", "fr"). */
    fun iso3(code: String?): String? {
        val c = code?.lowercase()?.substringBefore('-')?.takeIf { it.isNotBlank() } ?: return null
        BIBLIOGRAPHIC[c]?.let { return it }
        return runCatching { Locale.forLanguageTag(c).isO3Language }.getOrNull()?.takeIf { it.isNotEmpty() } ?: c
    }
}
