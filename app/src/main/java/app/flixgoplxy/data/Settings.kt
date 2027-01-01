package app.flixgoplxy.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore("flixgoplxy")

data class AppSettings(
    val clientId: String,
    val userToken: String?,
    val serverName: String?,
    /** Plex machine ID of the chosen server, used to reconnect after switching user. */
    val serverId: String?,
    val serverUri: String?,
    val serverToken: String?,
    /** "plex" (or none), "jellyfin" or "emby"; for the last two, the signed-in user's id. */
    val serverKind: String? = null,
    val serverUserId: String? = null,
    /** Seconds of video to keep buffered ahead of the playhead. */
    val bufferAheadSeconds: Int,
    /** Parallel HTTP connections used for streaming and downloads. */
    val connections: Int,
    /** Upper bound for the in-memory playback buffer, in MB. */
    val maxBufferMb: Int,
    /** 0 = original quality (direct play), otherwise transcode to this many kbps. */
    val maxBitrateKbps: Int,
    /** Check for new versions automatically. */
    val autoUpdate: Boolean,
    /** How often to check, in seconds (minimum 10). */
    val updateIntervalSeconds: Long,
    /** Install found updates by itself; otherwise show an "Install update" button. */
    val autoInstall: Boolean,
    /** Keep the buffer-ahead target on disk too, so high-bitrate 4K reaches it. */
    val diskBuffer: Boolean = true,
    /** Switch the TV's refresh rate to the video's frame rate while playing (no judder). */
    val matchFrameRate: Boolean = true,
    /** Send Dolby/DTS audio undecoded to a TV, soundbar or receiver that accepts it. */
    val audioPassthrough: Boolean = true,
    /** Switch to server conversion when this device can't play a file. */
    val autoFallback: Boolean = true,
    /** Open files the main player can't decode in mpv, before asking the server to convert. */
    val useMpv: Boolean = true,
    /** Always play the original file: the server never converts, whatever the quality setting. */
    val forceOriginal: Boolean = false,
    /** 4K (above 1080p) this device can't decode in hardware: the server sends 1080p, even with [forceOriginal]. */
    val convertTooBig: Boolean = true,
    /** When the server converts the video, copy the audio exactly as it is (Dolby, DTS, Atmos). */
    val keepAudio: Boolean = false,
    /** Stream videos from the server's local-network address when it has one that answers. */
    val localStreaming: Boolean = true,
    /** Show the year, rating, length and plot over a poster while it's selected. */
    val posterInfo: Boolean = true,
    /** The app version whose "What's new" was last shown (or that was freshly installed). */
    val lastSeenVersion: String? = null,
    /** Look of the app: one of [app.flixgoplxy.ui.theme.Themes]. */
    val theme: String = "glass",
    /** Which player plays videos: [app.flixgoplxy.player.ExternalPlayers.AUTO], built-in mpv, or another app's id. */
    val player: String = "auto",
) {
    val isSignedIn get() = !userToken.isNullOrBlank()
    /** Signed in to a Jellyfin or Emby server (not Plex). */
    val isJellyfin get() = serverKind == "jellyfin" || serverKind == "emby"
    val hasServer get() = !serverUri.isNullOrBlank() && !serverToken.isNullOrBlank()
}

class SettingsStore(private val context: Context) {
    private object Keys {
        val clientId = stringPreferencesKey("client_id")
        val userToken = stringPreferencesKey("user_token")
        val serverName = stringPreferencesKey("server_name")
        val serverId = stringPreferencesKey("server_id")
        val serverUri = stringPreferencesKey("server_uri")
        val serverToken = stringPreferencesKey("server_token")
        val serverKind = stringPreferencesKey("server_kind")
        val serverUserId = stringPreferencesKey("server_user_id")
        val lastService = stringPreferencesKey("last_service")
        fun savedSignIn(kind: String) = stringPreferencesKey("signin_$kind")
        val bufferAhead = intPreferencesKey("buffer_ahead_s")
        val connections = intPreferencesKey("connections")
        val maxBufferMb = intPreferencesKey("max_buffer_mb")
        val maxBitrate = intPreferencesKey("max_bitrate_kbps")
        val autoUpdate = androidx.datastore.preferences.core.booleanPreferencesKey("auto_update")
        val updateInterval = androidx.datastore.preferences.core.longPreferencesKey("update_interval_s")
        val autoInstall = androidx.datastore.preferences.core.booleanPreferencesKey("auto_install")
        val diskBuffer = androidx.datastore.preferences.core.booleanPreferencesKey("disk_buffer")
        val matchFrameRate = androidx.datastore.preferences.core.booleanPreferencesKey("match_frame_rate")
        val audioPassthrough = androidx.datastore.preferences.core.booleanPreferencesKey("audio_passthrough")
        val autoFallback = androidx.datastore.preferences.core.booleanPreferencesKey("auto_fallback")
        val forceOriginal = androidx.datastore.preferences.core.booleanPreferencesKey("force_original")
        val convertTooBig = androidx.datastore.preferences.core.booleanPreferencesKey("convert_too_big")
        val keepAudio = androidx.datastore.preferences.core.booleanPreferencesKey("keep_original_audio")
        val localStreaming = androidx.datastore.preferences.core.booleanPreferencesKey("local_streaming")
        val posterInfo = androidx.datastore.preferences.core.booleanPreferencesKey("poster_info")
        val theme = stringPreferencesKey("theme")
        val player = stringPreferencesKey("player")
        val useMpv = androidx.datastore.preferences.core.booleanPreferencesKey("use_mpv")
        val lastSeenVersion = stringPreferencesKey("last_seen_version")
    }

    companion object {
        const val DEFAULT_BUFFER_AHEAD_S = 120
        const val DEFAULT_CONNECTIONS = 4
        const val DEFAULT_MAX_BUFFER_MB = 512
        const val DEFAULT_UPDATE_INTERVAL_S = 10L
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            clientId = p[Keys.clientId] ?: "",
            userToken = p[Keys.userToken],
            serverName = p[Keys.serverName],
            serverId = p[Keys.serverId],
            serverUri = p[Keys.serverUri],
            serverToken = p[Keys.serverToken],
            serverKind = p[Keys.serverKind],
            serverUserId = p[Keys.serverUserId],
            bufferAheadSeconds = p[Keys.bufferAhead] ?: DEFAULT_BUFFER_AHEAD_S,
            connections = p[Keys.connections] ?: DEFAULT_CONNECTIONS,
            maxBufferMb = p[Keys.maxBufferMb] ?: DEFAULT_MAX_BUFFER_MB,
            maxBitrateKbps = p[Keys.maxBitrate] ?: 0,
            autoUpdate = p[Keys.autoUpdate] ?: true,
            updateIntervalSeconds = p[Keys.updateInterval] ?: DEFAULT_UPDATE_INTERVAL_S,
            autoInstall = p[Keys.autoInstall] ?: true,
            diskBuffer = p[Keys.diskBuffer] ?: true,
            matchFrameRate = p[Keys.matchFrameRate] ?: true,
            audioPassthrough = p[Keys.audioPassthrough] ?: true,
            autoFallback = p[Keys.autoFallback] ?: true,
            theme = p[Keys.theme] ?: "glass",
            player = p[Keys.player] ?: "auto",
            useMpv = p[Keys.useMpv] ?: true,
            forceOriginal = p[Keys.forceOriginal] ?: false,
            convertTooBig = p[Keys.convertTooBig] ?: true,
            keepAudio = p[Keys.keepAudio] ?: false,
            localStreaming = p[Keys.localStreaming] ?: true,
            posterInfo = p[Keys.posterInfo] ?: true,
            lastSeenVersion = p[Keys.lastSeenVersion],
        )
    }

    suspend fun current(): AppSettings {
        val s = flow.first()
        if (s.clientId.isNotEmpty()) return s
        val id = UUID.randomUUID().toString()
        context.dataStore.edit { it[Keys.clientId] = id }
        return s.copy(clientId = id)
    }

    suspend fun setUserToken(token: String?) = context.dataStore.edit {
        if (token == null) it.remove(Keys.userToken) else it[Keys.userToken] = token
    }

    suspend fun setServer(name: String, uri: String, token: String, id: String? = null, kind: String? = null, userId: String? = null) = context.dataStore.edit {
        it[Keys.serverName] = name
        if (id != null) it[Keys.serverId] = id
        it[Keys.serverUri] = uri
        it[Keys.serverToken] = token
        // Kept unless given: a Plex address refresh leaves a Plex server Plex.
        if (kind != null) it[Keys.serverKind] = kind
        if (userId != null) it[Keys.serverUserId] = userId
    }

    suspend fun signOut() = context.dataStore.edit {
        // Only the service in use: the others stay signed in.
        it.remove(Keys.savedSignIn(it[Keys.serverKind] ?: "plex"))
        clearActive(it)
    }

    private fun clearActive(p: androidx.datastore.preferences.core.MutablePreferences) {
        p.remove(Keys.userToken); p.remove(Keys.serverName); p.remove(Keys.serverUri); p.remove(Keys.serverToken); p.remove(Keys.serverId)
        p.remove(Keys.serverKind); p.remove(Keys.serverUserId)
    }

    /** One service's sign-in (Plex, Jellyfin or Emby), kept while another is in use. */
    @kotlinx.serialization.Serializable
    data class SavedSignIn(
        val userToken: String? = null,
        val serverName: String? = null,
        val serverId: String? = null,
        val serverUri: String? = null,
        val serverToken: String? = null,
        val userId: String? = null,
    )

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    /** The service used last ("plex", "jellyfin" or "emby"), for the first screen's starting tile. */
    suspend fun lastService(): String = context.dataStore.data.first()[Keys.lastService] ?: "plex"

    /** What each service is signed in to: kind -> server name ("" when signed in but no server chosen yet). */
    suspend fun signedInServices(): Map<String, String> {
        val p = context.dataStore.data.first()
        val out = mutableMapOf<String, String>()
        for (kind in listOf("plex", "jellyfin", "emby")) {
            val saved = p[Keys.savedSignIn(kind)]?.let { runCatching { json.decodeFromString<SavedSignIn>(it) }.getOrNull() }
            if (saved?.userToken != null) out[kind] = saved.serverName ?: ""
        }
        val active = p[Keys.serverKind] ?: "plex"
        if (p[Keys.userToken] != null) out[active] = p[Keys.serverName] ?: ""
        return out
    }

    /**
     * Makes [kind] the service in use: the current sign-in is put aside, and [kind]'s own
     * (from last time) brought back, if it has one.
     */
    suspend fun switchService(kind: String) = context.dataStore.edit { p ->
        val current = p[Keys.serverKind] ?: "plex"
        if (p[Keys.userToken] != null) {
            p[Keys.savedSignIn(current)] = json.encodeToString(SavedSignIn.serializer(), SavedSignIn(
                p[Keys.userToken], p[Keys.serverName], p[Keys.serverId], p[Keys.serverUri], p[Keys.serverToken], p[Keys.serverUserId]))
        }
        val saved = p[Keys.savedSignIn(kind)]?.let { runCatching { json.decodeFromString<SavedSignIn>(it) }.getOrNull() }
        clearActive(p)
        p[Keys.serverKind] = kind
        p[Keys.lastService] = kind
        if (saved != null) {
            saved.userToken?.let { p[Keys.userToken] = it }
            saved.serverName?.let { p[Keys.serverName] = it }
            saved.serverId?.let { p[Keys.serverId] = it }
            saved.serverUri?.let { p[Keys.serverUri] = it }
            saved.serverToken?.let { p[Keys.serverToken] = it }
            saved.userId?.let { p[Keys.serverUserId] = it }
        }
    }

    suspend fun setBufferAhead(seconds: Int) = context.dataStore.edit { it[Keys.bufferAhead] = seconds.coerceIn(10, 600) }
    suspend fun setConnections(n: Int) = context.dataStore.edit { it[Keys.connections] = n.coerceIn(1, 16) }
    suspend fun setMaxBufferMb(mb: Int) = context.dataStore.edit { it[Keys.maxBufferMb] = mb.coerceIn(64, 2048) }
    suspend fun setAutoUpdate(on: Boolean) = context.dataStore.edit { it[Keys.autoUpdate] = on }
    suspend fun setUpdateInterval(seconds: Long) = context.dataStore.edit { it[Keys.updateInterval] = seconds.coerceAtLeast(10) }
    suspend fun setAutoInstall(on: Boolean) = context.dataStore.edit { it[Keys.autoInstall] = on }
    suspend fun setDiskBuffer(on: Boolean) = context.dataStore.edit { it[Keys.diskBuffer] = on }
    suspend fun setMatchFrameRate(on: Boolean) = context.dataStore.edit { it[Keys.matchFrameRate] = on }
    suspend fun setAudioPassthrough(on: Boolean) = context.dataStore.edit { it[Keys.audioPassthrough] = on }
    suspend fun setAutoFallback(on: Boolean) = context.dataStore.edit { it[Keys.autoFallback] = on }
    private fun libraryOrderKey(serverId: String?) = stringPreferencesKey("library_order_${serverId ?: ""}")

    /** The library order picked for [serverId] (section keys; empty for the server's own order). */
    fun libraryOrder(serverId: String?): Flow<List<String>> =
        context.dataStore.data.map { LibraryOrder.parse(it[libraryOrderKey(serverId)]) }

    suspend fun setLibraryOrder(serverId: String?, keys: List<String>) =
        context.dataStore.edit { it[libraryOrderKey(serverId)] = keys.joinToString(",") }

    suspend fun resetLibraryOrder(serverId: String?) = context.dataStore.edit { it.remove(libraryOrderKey(serverId)) }

    suspend fun setForceOriginal(on: Boolean) = context.dataStore.edit { it[Keys.forceOriginal] = on }
    suspend fun setConvertTooBig(on: Boolean) = context.dataStore.edit { it[Keys.convertTooBig] = on }
    suspend fun setKeepAudio(on: Boolean) = context.dataStore.edit { it[Keys.keepAudio] = on }
    suspend fun setLocalStreaming(on: Boolean) = context.dataStore.edit { it[Keys.localStreaming] = on }
    suspend fun setPosterInfo(on: Boolean) = context.dataStore.edit { it[Keys.posterInfo] = on }
    /** The audio language picked for a show (by its ratingKey), used for all its episodes. */
    suspend fun showAudioLanguage(showKey: String): String? =
        context.dataStore.data.first()[stringPreferencesKey("audio_lang_$showKey")]
    suspend fun setShowAudioLanguage(showKey: String, language: String) =
        context.dataStore.edit { it[stringPreferencesKey("audio_lang_$showKey")] = language }

    suspend fun setLastSeenVersion(v: String) = context.dataStore.edit { it[Keys.lastSeenVersion] = v }
    /** Whether the next episode starts by itself when one finishes (on unless switched off). */
    suspend fun autoPlayNext(): Boolean =
        context.dataStore.data.first()[androidx.datastore.preferences.core.booleanPreferencesKey("auto_play_next")] ?: true
    suspend fun setAutoPlayNext(on: Boolean) =
        context.dataStore.edit { it[androidx.datastore.preferences.core.booleanPreferencesKey("auto_play_next")] = on }

    suspend fun setUseMpv(on: Boolean) = context.dataStore.edit { it[Keys.useMpv] = on }
    suspend fun setTheme(id: String) = context.dataStore.edit { it[Keys.theme] = id }
    suspend fun setPlayer(id: String) = context.dataStore.edit { it[Keys.player] = id }
    suspend fun setMaxBitrate(kbps: Int) = context.dataStore.edit { it[Keys.maxBitrate] = kbps.coerceAtLeast(0) }
}
