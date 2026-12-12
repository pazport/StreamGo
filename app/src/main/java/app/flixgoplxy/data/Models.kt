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
    @SerialName("Metadata") val metadata: List<Metadata> = emptyList(),
)

@Serializable
data class Directory(
    val key: String = "",
    val title: String = "",
    val type: String = "",
)

@Serializable
data class Metadata(
    val ratingKey: String = "",
    val key: String = "",
    /** Plex's own ID, e.g. plex://movie/5d77..., used to find artwork online. */
    val guid: String? = null,
    val parentGuid: String? = null,
    val grandparentGuid: String? = null,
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
    val viewedLeafCount: Int? = null,
    val contentRating: String? = null,
    val rating: Double? = null,
    val audienceRating: Double? = null,
    val studio: String? = null,
    @SerialName("Media") val media: List<Media> = emptyList(),
    @SerialName("Genre") val genres: List<Tag> = emptyList(),
    @SerialName("Director") val directors: List<Tag> = emptyList(),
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
            else -> year?.toString()
        }

    val progress: Float?
        get() {
            val d = duration ?: return null
            val o = viewOffset ?: return null
            return if (d > 0 && o > 0) (o.toFloat() / d).coerceIn(0f, 1f) else null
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
)

@Serializable
data class Tag(val tag: String = "")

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
