package app.flixgoplxy.data

import kotlinx.serialization.Serializable

/** The signed-in Plex account (plex.tv/api/v2/user). */
@Serializable
data class PlexUser(
    val id: Long = 0,
    val uuid: String = "",
    val username: String? = null,
    val title: String? = null,
    val thumb: String? = null,
) {
    val displayName get() = title?.takeIf { it.isNotBlank() } ?: username ?: "Plex user"
}

/** A member of the account's Plex Home. */
data class HomeUser(
    val id: String,
    val uuid: String,
    val title: String,
    val thumb: String?,
    /** Needs a PIN to switch to. */
    val protected: Boolean,
    val admin: Boolean,
)
