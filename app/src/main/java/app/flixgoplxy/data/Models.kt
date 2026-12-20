package app.flixgoplxy.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Pin(
    val id: Long,
    val code: String,
    val authToken: String? = null,
)

@Serializable
data class PlexResource(
    val name: String = "",
    val provides: String = "",
    val clientIdentifier: String = "",
    val accessToken: String? = null,
    val owned: Boolean = false,
    val connections: List<PlexConnection> = emptyList(),
)

@Serializable
data class PlexConnection(
    val uri: String,
    val local: Boolean = false,
    val relay: Boolean = false,
    val protocol: String = "",
)

@Serializable
data class ContainerResponse(
    @SerialName("MediaContainer") val container: MediaContainer = MediaContainer(),
)

@Serializable
data class MediaContainer(
    val size: Int = 0,
    val totalSize: Int? = null,
    @SerialName("Hub") val hubs: List<Hub> = emptyList(),
    @SerialName("Directory") val directories: List<Directory> = emptyList(),
    @SerialName("Metadata") val metadata: List<Metadata> = emptyList(),
)

@Serializable
data class Hub(
    val title: String = "",
    val hubIdentifier: String = "",
    val type: String = "",
    /** Where the row's items can be asked for, when the list leaves them out. */
    val key: String = "",
    @SerialName("Metadata") val metadata: List<Metadata> = emptyList(),
)

@Serializable
data class Directory(
    val key: String = "",
    val title: String = "",
    val type: String = "",
    /** A library filter (/filters): its name, e.g. "genre" or "unwatched", and kind ("boolean", "string", …). */
    val filter: String = "",
    val filterType: String = "",
    /** A filter's value (/genre etc.): the library listing with it applied. */
    val fastKey: String = "",
    /** A library sort (/sorts): the key for the other direction, and which comes first. */
    val descKey: String = "",
    val defaultDirection: String = "",
    val thumb: String? = null,
    val art: String? = null,
)

@Serializable
data class Metadata(
    val ratingKey: String = "",
    val key: String = "",
    /** Plex's own ID, e.g. plex://movie/5d77..., used to find artwork online. */
    val guid: String? = null,
    val parentGuid: String? = null,
    val grandparentGuid: String? = null,
    /** For an episode: its show. For a season: [parentRatingKey] is its show. */
    val grandparentRatingKey: String? = null,
    val parentRatingKey: String? = null,
    val type: String = "",
    val title: String = "",
    val grandparentTitle: String? = null,
    val parentTitle: String? = null,
    val summary: String? = null,
    val tagline: String? = null,
    val year: Int? = null,
    val thumb: String? = null,
    val art: String? = null,
    val parentThumb: String? = null,
    val grandparentThumb: String? = null,
    val grandparentArt: String? = null,
    val duration: Long? = null,
    val viewOffset: Long? = null,
    val viewCount: Int? = null,
    /** When this was last played (seconds since 1970). */
    val lastViewedAt: Long? = null,
    val index: Int? = null,
    val parentIndex: Int? = null,
    val leafCount: Int? = null,
    val childCount: Int? = null,
    val viewedLeafCount: Int? = null,
    val contentRating: String? = null,
    val rating: Double? = null,
    val audienceRating: Double? = null,
    val studio: String? = null,
    /** Release date, "1975-12-17". */
    val originallyAvailableAt: String? = null,
    val librarySectionID: Int? = null,
    /** The library it's in, e.g. "Movies" (search results fill it in when the server leaves it out). */
    val librarySectionTitle: String? = null,
    /** Where [rating] / [audienceRating] come from, e.g. "rottentomatoes://image.rating.ripe". */
    val ratingImage: String? = null,
    val audienceRatingImage: String? = null,
    @SerialName("Media") val media: List<Media> = emptyList(),
    @SerialName("Genre") val genres: List<Tag> = emptyList(),
    @SerialName("Director") val directors: List<Tag> = emptyList(),
    @SerialName("Writer") val writers: List<Tag> = emptyList(),
    @SerialName("Producer") val producers: List<Tag> = emptyList(),
    @SerialName("Country") val countries: List<Tag> = emptyList(),
    @SerialName("Collection") val collections: List<Tag> = emptyList(),
    @SerialName("Role") val roles: List<Tag> = emptyList(),
) {
    val isPlayable get() = type == "movie" || type == "episode" || type == "clip"

    /** Poster to use in rows: episodes fall back to their show poster. */
    val posterPath get() = if (type == "episode") grandparentThumb ?: parentThumb ?: thumb else thumb ?: parentThumb

    val backdropPath get() = art ?: grandparentArt

    /** Plex ID of whatever [posterPath] shows. */
    val posterGuid get() = when (type) {
        "episode" -> grandparentGuid ?: parentGuid ?: guid
        "season" -> parentGuid ?: guid
        else -> guid
    }

    val backdropGuid get() = if (type == "episode" || type == "season") grandparentGuid ?: parentGuid ?: guid else guid

    val displayTitle get() = if (type == "episode") grandparentTitle ?: title else title

    val subtitle: String?
        get() = when (type) {
            "episode" -> "S${parentIndex ?: 0} · E${index ?: 0} — $title"
            "season" -> parentTitle
            "collection" -> when (val n = childCount ?: 0) {
                0 -> "Collection"
                1 -> "Collection · 1 title"
                else -> "Collection · $n titles"
            }
            "playlist" -> when (val n = leafCount ?: 0) {
                0 -> "Playlist"
                1 -> "Playlist · 1 item"
                else -> "Playlist · $n items"
            }
            "folder" -> "Folder"
            else -> year?.toString()
        }

    val progress: Float?
        get() {
            val d = duration ?: return null
            val o = viewOffset ?: return null
            return if (d > 0 && o > 0) (o.toFloat() / d).coerceIn(0f, 1f) else null
        }

    /**
     * Watched, for the tick on its card: a movie or episode played to the end (and not part-way
     * through again), or a show or season with every episode watched.
     */
    val isWatched: Boolean
        get() = when (type) {
            "show", "season" -> (leafCount ?: 0) > 0 && viewedLeafCount == leafCount
            "movie", "episode", "clip", "video" -> (viewCount ?: 0) > 0 && progress == null
            else -> false
        }
}

@Serializable
data class Media(
    val id: Long = 0,
    val duration: Long? = null,
    val bitrate: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val videoResolution: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
    val container: String? = null,
    @SerialName("Part") val parts: List<Part> = emptyList(),
)

@Serializable
data class Part(
    val id: Long = 0,
    val key: String = "",
    val file: String? = null,
    val size: Long? = null,
    val container: String? = null,
    @SerialName("Stream") val streams: List<Stream> = emptyList(),
)

/** A video, audio or subtitle track in a file. */
@Serializable
data class Stream(
    val id: Long = 0,
    /** 1 video, 2 audio, 3 subtitles. */
    val streamType: Int = 0,
    val codec: String? = null,
    val index: Int? = null,
    val channels: Int? = null,
    /** "eng", "fre" and so on. */
    val languageCode: String? = null,
    /** "en", "fr" and so on. */
    val languageTag: String? = null,
    /** The track's own name, e.g. "Commentary". */
    val title: String? = null,
    /** The track this user plays by default (set with [PlexClient.selectAudio]). */
    val selected: Boolean? = null,
    val audioChannelLayout: String? = null,
    @SerialName("DOVIPresent") val doviPresent: Boolean? = null,
    val colorTrc: String? = null,
    /** Short description, e.g. "4K DoVi/HDR10 (HEVC Main 10)" or "English (TRUEHD 7.1)". */
    val displayTitle: String? = null,
    val extendedDisplayTitle: String? = null,
    val language: String? = null,
    val default: Boolean? = null,
    val forced: Boolean? = null,
    /** A subtitle kept next to the file (not inside it): where to download it. */
    val key: String? = null,
)

/**
 * A person, genre, collection and so on. People have [id] (for filtering the library),
 * [role] (character played, for cast) and [thumb] (a photo address).
 */
@Serializable
data class Tag(
    val tag: String = "",
    val id: Long? = null,
    val role: String? = null,
    val thumb: String? = null,
)

/** Artwork entry from Plex's online metadata service. */
@Serializable
data class ImageRef(val type: String = "", val url: String = "")

@Serializable
data class OnlineMetadata(
    val thumb: String? = null,
    val art: String? = null,
    @SerialName("Image") val images: List<ImageRef> = emptyList(),
)

@Serializable
data class OnlineContainer(@SerialName("Metadata") val metadata: List<OnlineMetadata> = emptyList())

@Serializable
data class OnlineResponse(@SerialName("MediaContainer") val container: OnlineContainer = OnlineContainer())
