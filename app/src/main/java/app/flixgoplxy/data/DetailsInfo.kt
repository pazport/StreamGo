package app.flixgoplxy.data

import java.util.Locale

/** Turns an item's metadata into what the details screen shows. */
object DetailsInfo {

    /** Someone in the cast or crew. [kind] is the library filter: actor, director, writer or producer. */
    data class Person(val name: String, val id: Long?, val kind: String, val label: String?, val thumb: String?)

    /** Cast first (with the character they play), then director, writers and producers. */
    fun people(item: Metadata): List<Person> {
        val out = LinkedHashMap<String, Person>()
        fun add(tags: List<Tag>, kind: String, label: (Tag) -> String?) {
            for (t in tags) {
                val name = t.tag.trim()
                if (name.isEmpty()) continue
                val existing = out[name]
                if (existing == null) out[name] = Person(name, t.id, kind, label(t), t.thumb)
                else if (existing.thumb == null && t.thumb != null) out[name] = existing.copy(thumb = t.thumb)
            }
        }
        add(item.roles, "actor") { it.role?.takeIf(String::isNotBlank) }
        add(item.directors, "director") { "Director" }
        add(item.writers, "writer") { "Writer" }
        add(item.producers, "producer") { "Producer" }
        return out.values.toList()
    }

    /** "SR" for Sam Rockwell, "M" for Madonna. */
    fun initials(name: String): String =
        name.split(' ', '-').filter { it.isNotBlank() && it[0].isLetter() }
            .let { if (it.size >= 2) listOf(it.first(), it.last()) else it }
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { name.take(1).uppercase() }

    /** Ratings with their source, e.g. "Rotten Tomatoes 94%", "Audience 89%", "IMDb 7.8". */
    fun ratings(item: Metadata): List<String> = buildList {
        fun describe(value: Double?, image: String?, audience: Boolean): String? {
            if (value == null || value <= 0) return null
            val src = image ?: return if (audience) null else "★ %.1f".format(Locale.US, value)
            return when {
                src.startsWith("rottentomatoes") ->
                    "${if (audience) "Audience" else "Rotten Tomatoes"} ${(value * 10).toInt()}%"
                src.startsWith("imdb") -> "IMDb %.1f".format(Locale.US, value)
                src.startsWith("themoviedb") -> "TMDB %.1f".format(Locale.US, value)
                else -> "★ %.1f".format(Locale.US, value)
            }
        }
        describe(item.rating, item.ratingImage, audience = false)?.let(::add)
        describe(item.audienceRating, item.audienceRatingImage, audience = true)?.let { if (it !in this) add(it) }
    }

    /** Label and value rows for the "Details" section, skipping anything not known. */
    fun facts(item: Metadata): List<Pair<String, String>> = buildList {
        releaseDate(item.originallyAvailableAt)?.let { add("Released" to it) }
        item.studio?.takeIf(String::isNotBlank)?.let { add("Studio" to it) }
        if (item.countries.isNotEmpty()) add("Country" to item.countries.joinToString { it.tag })
        if (item.directors.isNotEmpty()) add((if (item.directors.size > 1) "Directors" else "Director") to item.directors.joinToString { it.tag })
        if (item.writers.isNotEmpty()) add((if (item.writers.size > 1) "Writers" else "Writer") to item.writers.take(4).joinToString { it.tag })
        val media = item.media.firstOrNull()
        val streams = media?.parts?.firstOrNull()?.streams.orEmpty()
        streams.firstOrNull { it.streamType == 1 }?.let { v -> (v.displayTitle ?: v.codec?.uppercase())?.let { add("Video" to it) } }
        val audio = streams.filter { it.streamType == 2 }.mapNotNull { it.displayTitle ?: it.extendedDisplayTitle }
        if (audio.isNotEmpty()) add("Audio" to listing(audio, 3))
        val subs = streams.filter { it.streamType == 3 }.mapNotNull { it.language ?: it.displayTitle }.distinct()
        if (subs.isNotEmpty()) add("Subtitles" to listing(subs, 6))
        if (streams.isEmpty() && media != null) {
            listOfNotNull(media.videoResolution?.let { if (it.all(Char::isDigit)) "${it}p" else it.uppercase() }, media.videoCodec?.uppercase())
                .takeIf { it.isNotEmpty() }?.let { add("Video" to it.joinToString(" ")) }
            media.audioCodec?.let { add("Audio" to listOfNotNull(it.uppercase(), channels(media.audioChannels)).joinToString(" ")) }
        }
        fileLine(media)?.let { add("File" to it) }
    }

    private fun listing(values: List<String>, max: Int) =
        values.take(max).joinToString(", ") + if (values.size > max) " +${values.size - max} more" else ""

    private fun channels(n: Int?) = when (n) {
        null -> null; 1 -> "mono"; 2 -> "stereo"; 6 -> "5.1"; 8 -> "7.1"; else -> "${n}ch"
    }

    /** "MKV · 58.3 GB · 62 Mbps". */
    fun fileLine(media: Media?): String? {
        media ?: return null
        val part = media.parts.firstOrNull()
        val parts = listOfNotNull(
            (part?.container ?: media.container)?.uppercase(),
            part?.size?.takeIf { it > 0 }?.let { "%.1f GB".format(Locale.US, it / 1_000_000_000.0) },
            media.bitrate?.takeIf { it > 0 }?.let { if (it >= 1000) "${it / 1000} Mbps" else "$it kbps" },
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** "17 December 1975" from "1975-12-17". */
    fun releaseDate(iso: String?): String? = iso?.let {
        // SimpleDateFormat rather than java.time, which older Fire OS (Android 7 and earlier) lacks.
        runCatching {
            val parse = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.UK).apply { isLenient = false }
            java.text.SimpleDateFormat("d MMMM yyyy", Locale.UK).format(parse.parse(it.take(10))!!)
        }.getOrNull()
    }
}
