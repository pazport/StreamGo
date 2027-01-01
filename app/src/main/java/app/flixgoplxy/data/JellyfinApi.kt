package app.flixgoplxy.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Jellyfin and Emby servers (Jellyfin grew out of Emby; their APIs are nearly the same).
 * Answers are turned into the same shapes Plex's are (Metadata, Hub, Directory…), so every
 * screen and the player work unchanged; PlexClient hands calls for these servers to here.
 *
 * A server's [PlexClient.Server.token] is its access token and [PlexClient.Server.userId] the
 * signed-in user. Item ids go in [Metadata.ratingKey]; artwork paths are the server's own
 * (/Items/…/Images/…), made into full addresses by [imageUrl].
 */
class JellyfinApi(private val http: OkHttpClient, private val json: Json) {

    // ---- Signing in -------------------------------------------------------------------------

    /** The client description both servers want, in the header [authHeader] names. */
    fun authValue(clientId: String, version: String, device: String, token: String? = null): String =
        "MediaBrowser Client=\"StreamGo\", Device=\"${device.replace("\"", "")}\", DeviceId=\"$clientId\", Version=\"$version\"" +
            (token?.let { ", Token=\"$it\"" } ?: "")

    /** Jellyfin reads "Authorization"; Emby "X-Emby-Authorization". Both are sent. */
    private fun Request.Builder.auth(server: PlexClient.Server, version: String = "1.0", device: String = "Android"): Request.Builder {
        val value = authValue(server.clientId, version, device, server.token.ifBlank { null })
        header("Authorization", value)
        header("X-Emby-Authorization", value)
        if (server.token.isNotBlank()) header("X-Emby-Token", server.token)
        header("Accept", "application/json")
        return this
    }

    @Serializable
    data class PublicInfo(
        @SerialName("ServerName") val serverName: String = "",
        @SerialName("Id") val id: String = "",
        @SerialName("ProductName") val productName: String = "",
        @SerialName("Version") val version: String = "",
    )

    @Serializable
    data class AuthUser(@SerialName("Id") val id: String = "", @SerialName("Name") val name: String = "")

    @Serializable
    data class AuthAnswer(
        @SerialName("AccessToken") val accessToken: String = "",
        @SerialName("ServerId") val serverId: String = "",
        @SerialName("User") val user: AuthUser = AuthUser(),
    )

    /** What kind of server answers at [uri] ("jellyfin" or "emby"), and its name and id. */
    suspend fun publicInfo(uri: String): PublicInfo =
        json.decodeFromString(call(Request.Builder().url("${base(uri)}/System/Info/Public").header("Accept", "application/json").build()))

    /** Signs in with a user name and password; the answer holds the token and the user's id. */
    suspend fun signIn(uri: String, clientId: String, version: String, device: String, user: String, password: String): AuthAnswer {
        val body = """{"Username":${json.encodeToString(kotlinx.serialization.serializer(), user)},"Pw":${json.encodeToString(kotlinx.serialization.serializer(), password)}}"""
        val value = authValue(clientId, version, device)
        val req = Request.Builder().url("${base(uri)}/Users/AuthenticateByName")
            .header("Authorization", value).header("X-Emby-Authorization", value).header("Accept", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        return json.decodeFromString(call(req))
    }

    /** The address without a trailing slash (and with http:// when none was typed). */
    fun base(uri: String): String {
        var u = uri.trim().trimEnd('/')
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) u = "http://$u"
        return u
    }

    // ---- Answers ----------------------------------------------------------------------------

    @Serializable
    data class Items(@SerialName("Items") val items: List<Item> = emptyList(), @SerialName("TotalRecordCount") val total: Int = 0)

    @Serializable
    data class UserData(
        @SerialName("PlaybackPositionTicks") val position: Long = 0,
        @SerialName("PlayCount") val playCount: Int = 0,
        @SerialName("Played") val played: Boolean = false,
        @SerialName("UnplayedItemCount") val unplayed: Int? = null,
    )

    @Serializable
    data class Named(@SerialName("Name") val name: String = "", @SerialName("Id") val id: String? = null)

    @Serializable
    data class Person(
        @SerialName("Name") val name: String = "",
        @SerialName("Id") val id: String? = null,
        @SerialName("Role") val role: String? = null,
        @SerialName("Type") val type: String? = null,
        @SerialName("PrimaryImageTag") val imageTag: String? = null,
    )

    @Serializable
    data class MediaStreamInfo(
        @SerialName("Type") val type: String = "",
        @SerialName("Codec") val codec: String? = null,
        @SerialName("Index") val index: Int = 0,
        @SerialName("Language") val language: String? = null,
        @SerialName("DisplayTitle") val displayTitle: String? = null,
        @SerialName("Title") val title: String? = null,
        @SerialName("Channels") val channels: Int? = null,
        @SerialName("ChannelLayout") val channelLayout: String? = null,
        @SerialName("Width") val width: Int? = null,
        @SerialName("Height") val height: Int? = null,
        @SerialName("IsDefault") val isDefault: Boolean = false,
        @SerialName("IsForced") val isForced: Boolean = false,
        @SerialName("IsExternal") val isExternal: Boolean = false,
        @SerialName("VideoRangeType") val videoRangeType: String? = null,
        @SerialName("BitRate") val bitRate: Int? = null,
    )

    @Serializable
    data class Source(
        @SerialName("Id") val id: String = "",
        @SerialName("Container") val container: String? = null,
        @SerialName("Size") val size: Long? = null,
        @SerialName("Bitrate") val bitrate: Int? = null,
        @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
        @SerialName("MediaStreams") val streams: List<MediaStreamInfo> = emptyList(),
    )

    @Serializable
    data class Item(
        @SerialName("Id") val id: String = "",
        @SerialName("Name") val name: String = "",
        @SerialName("Type") val type: String = "",
        @SerialName("CollectionType") val collectionType: String? = null,
        @SerialName("SeriesName") val seriesName: String? = null,
        @SerialName("SeriesId") val seriesId: String? = null,
        @SerialName("SeasonId") val seasonId: String? = null,
        @SerialName("SeasonName") val seasonName: String? = null,
        @SerialName("ParentId") val parentId: String? = null,
        @SerialName("IndexNumber") val indexNumber: Int? = null,
        @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
        @SerialName("ProductionYear") val year: Int? = null,
        @SerialName("Overview") val overview: String? = null,
        @SerialName("Taglines") val taglines: List<String> = emptyList(),
        @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
        @SerialName("OfficialRating") val officialRating: String? = null,
        @SerialName("CommunityRating") val communityRating: Double? = null,
        @SerialName("CriticRating") val criticRating: Double? = null,
        @SerialName("PremiereDate") val premiereDate: String? = null,
        @SerialName("ChildCount") val childCount: Int? = null,
        @SerialName("RecursiveItemCount") val recursiveItemCount: Int? = null,
        @SerialName("UserData") val userData: UserData? = null,
        @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
        @SerialName("BackdropImageTags") val backdropTags: List<String> = emptyList(),
        @SerialName("ParentBackdropItemId") val parentBackdropItemId: String? = null,
        @SerialName("ParentBackdropImageTags") val parentBackdropTags: List<String> = emptyList(),
        @SerialName("SeriesPrimaryImageTag") val seriesPrimaryImageTag: String? = null,
        @SerialName("MediaSources") val sources: List<Source> = emptyList(),
        @SerialName("Genres") val genres: List<String> = emptyList(),
        @SerialName("Studios") val studios: List<Named> = emptyList(),
        @SerialName("People") val people: List<Person> = emptyList(),
    )

    /** What a Jellyfin/Emby item looks like in Plex's shapes. */
    fun toMetadata(i: Item): Metadata {
        val type = when (i.type) {
            "Movie", "Video", "MusicVideo" -> "movie"
            "Series" -> "show"
            "Season" -> "season"
            "Episode" -> "episode"
            "BoxSet" -> "collection"
            "Playlist" -> "playlist"
            "Folder", "CollectionFolder", "UserView" -> "folder"
            else -> i.type.lowercase()
        }
        val ud = i.userData
        val unplayed = ud?.unplayed
        val leaves = when (type) {
            "show", "season" -> (if (type == "season") i.childCount else i.recursiveItemCount)?.let { maxOf(it, unplayed ?: 0) } ?: unplayed?.let { if (ud.played) it else null }
            else -> null
        }
        val poster = i.imageTags["Primary"]?.let { "/Items/${i.id}/Images/Primary?tag=$it" }
        val seriesPoster = i.seriesId?.let { sid -> i.seriesPrimaryImageTag?.let { "/Items/$sid/Images/Primary?tag=$it" } ?: "/Items/$sid/Images/Primary" }
        val backdrop = i.backdropTags.firstOrNull()?.let { "/Items/${i.id}/Images/Backdrop/0?tag=$it" }
            ?: i.parentBackdropItemId?.let { pid -> "/Items/$pid/Images/Backdrop/0" + (i.parentBackdropTags.firstOrNull()?.let { "?tag=$it" } ?: "") }
        val source = i.sources.firstOrNull()
        val video = source?.streams?.firstOrNull { it.type == "Video" }
        val audio = source?.streams?.filter { it.type == "Audio" }.orEmpty()
        val mainAudio = audio.firstOrNull { it.isDefault } ?: audio.firstOrNull()
        val media = source?.let { s ->
            val streams = s.streams.mapNotNull { st ->
                val kind = when (st.type) { "Video" -> 1; "Audio" -> 2; "Subtitle" -> 3; else -> return@mapNotNull null }
                Stream(
                    id = st.index.toLong(), streamType = kind, codec = st.codec?.lowercase(), index = st.index,
                    channels = st.channels, languageCode = st.language, title = st.title,
                    selected = if (kind == 2) st == mainAudio else null,
                    audioChannelLayout = st.channelLayout,
                    doviPresent = st.videoRangeType?.startsWith("DOVI", true),
                    colorTrc = when {
                        st.videoRangeType?.contains("HDR10", true) == true || st.videoRangeType?.startsWith("DOVI", true) == true -> "smpte2084"
                        st.videoRangeType?.contains("HLG", true) == true -> "arib-std-b67"
                        else -> null
                    },
                    displayTitle = st.displayTitle, extendedDisplayTitle = st.displayTitle, language = st.language,
                    default = st.isDefault, forced = st.isForced,
                    key = if (kind == 3 && st.isExternal) "/Videos/${i.id}/${s.id}/Subtitles/${st.index}/0/Stream.${subtitleExt(st.codec)}" else null,
                )
            }
            Media(
                id = 0, duration = (s.runTimeTicks ?: i.runTimeTicks)?.div(10_000), bitrate = s.bitrate?.div(1000),
                width = video?.width, height = video?.height,
                videoResolution = video?.height?.let { h -> if (h >= 1600) "4k" else if (h >= 1000) "1080" else if (h >= 700) "720" else "sd" },
                videoCodec = video?.codec?.lowercase(), audioCodec = mainAudio?.codec?.lowercase(), audioChannels = mainAudio?.channels,
                container = s.container?.substringBefore(',')?.lowercase(),
                parts = listOf(Part(id = 0, key = "/Videos/${i.id}/stream?static=true&MediaSourceId=${s.id}", size = s.size,
                    container = s.container?.substringBefore(',')?.lowercase(), streams = streams)),
            )
        }
        return Metadata(
            ratingKey = i.id,
            key = if (type == "folder") "jf:folder:${i.id}" else i.id,
            type = type,
            title = i.name,
            grandparentTitle = if (type == "episode") i.seriesName else null,
            parentTitle = when (type) { "episode" -> i.seasonName; "season" -> i.seriesName; else -> null },
            grandparentRatingKey = if (type == "episode") i.seriesId else null,
            parentRatingKey = when (type) { "episode" -> i.seasonId; "season" -> i.seriesId ?: i.parentId; else -> null },
            summary = i.overview,
            tagline = i.taglines.firstOrNull(),
            year = i.year,
            thumb = poster ?: if (type == "episode" || type == "season") seriesPoster else null,
            art = backdrop,
            parentThumb = if (type == "season" || type == "episode") seriesPoster else null,
            grandparentThumb = if (type == "episode") seriesPoster else null,
            grandparentArt = if (type == "episode" || type == "season") backdrop else null,
            duration = i.runTimeTicks?.div(10_000),
            viewOffset = ud?.position?.takeIf { it > 0 }?.div(10_000),
            viewCount = if (ud == null) null else maxOf(ud.playCount, if (ud.played) 1 else 0),
            index = i.indexNumber,
            parentIndex = i.parentIndexNumber,
            leafCount = leaves,
            viewedLeafCount = if (leaves != null && unplayed != null) leaves - unplayed else if (leaves != null && ud?.played == true) leaves else null,
            childCount = i.childCount,
            contentRating = i.officialRating,
            rating = i.criticRating?.div(10.0),
            audienceRating = i.communityRating,
            studio = i.studios.firstOrNull()?.name,
            originallyAvailableAt = i.premiereDate?.take(10),
            media = listOfNotNull(media),
            genres = i.genres.map { Tag(tag = it) },
            directors = i.people.filter { it.type == "Director" }.map { Tag(tag = it.name) },
            writers = i.people.filter { it.type == "Writer" }.map { Tag(tag = it.name) },
            roles = i.people.filter { it.type == "Actor" || it.type == "GuestStar" }.map { p ->
                Tag(tag = p.name, role = p.role, thumb = p.id?.let { id -> p.imageTag?.let { "/Items/$id/Images/Primary?tag=$it" } })
            },
        )
    }

    private fun subtitleExt(codec: String?) = when (codec?.lowercase()) {
        "subrip", "srt" -> "srt"
        "webvtt", "vtt" -> "vtt"
        "ass" -> "ass"
        "ssa" -> "ssa"
        else -> "srt"
    }

    // ---- Requests ---------------------------------------------------------------------------

    private val fields = "Overview,Genres,People,Studios,Taglines,MediaSources,MediaStreams,ChildCount,RecursiveItemCount,PremiereDate,ParentId"

    /**
     * For lists (library pages, home rows, search): only what a poster and its description need.
     * The file's tracks and the cast come with the details page, so a page of 120 titles in a big
     * library is a fraction of the size, and quicker for the server to put together.
     */
    private val listFields = "Overview,ChildCount,RecursiveItemCount,PremiereDate,ParentId"

    /** One picture of each kind per item (not every backdrop), and no logos or banners. */
    private val imageLimits = listOf("ImageTypeLimit" to "1", "EnableImageTypes" to "Primary,Backdrop,Thumb")

    private fun url(server: PlexClient.Server, path: String, params: List<Pair<String, String>> = emptyList()): HttpUrl =
        "${base(server.uri)}$path".toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()

    private suspend fun getItems(server: PlexClient.Server, path: String, params: List<Pair<String, String>>): Items =
        json.decodeFromString(call(Request.Builder().url(url(server, path, params + imageLimits)).auth(server).build()))

    private suspend fun items(server: PlexClient.Server, path: String, params: List<Pair<String, String>>): List<Metadata> =
        getItems(server, path, params).items.map(::toMetadata)

    private fun u(server: PlexClient.Server) = "/Users/${server.userId}"

    /** Movie and TV libraries, as Plex-style sections (key = the library's id). */
    suspend fun sections(server: PlexClient.Server): List<Directory> =
        getItems(server, "${u(server)}/Views", emptyList()).items
            .filter { it.collectionType == "movies" || it.collectionType == "tvshows" || it.collectionType == null && it.type == "CollectionFolder" }
            .map { Directory(key = it.id, title = it.name, type = if (it.collectionType == "tvshows") "show" else "movie") }

    suspend fun resume(server: PlexClient.Server): List<Metadata> =
        items(server, "${u(server)}/Items/Resume", listOf("MediaTypes" to "Video", "Limit" to "24", "Fields" to listFields))

    suspend fun nextUp(server: PlexClient.Server, seriesId: String? = null): List<Metadata> =
        items(server, "/Shows/NextUp", listOfNotNull("UserId" to server.userId, "Limit" to "24", "Fields" to listFields, seriesId?.let { "SeriesId" to it }))

    suspend fun latest(server: PlexClient.Server, parentId: String): List<Metadata> {
        val body = call(Request.Builder().url(url(server, "${u(server)}/Items/Latest", listOf("ParentId" to parentId, "Limit" to "24", "Fields" to listFields) + imageLimits)).auth(server).build())
        return json.decodeFromString<List<Item>>(body).map(::toMetadata)
    }

    /** Home: Continue Watching, Next Up, then Recently Added for each library. */
    suspend fun hubs(server: PlexClient.Server): List<Hub> = coroutineScope {
        val resume = async { runCatching { resume(server) }.getOrDefault(emptyList()) }
        val next = async { runCatching { nextUp(server) }.getOrDefault(emptyList()) }
        val libs = runCatching { sections(server) }.getOrDefault(emptyList())
        val added = libs.map { lib ->
            async {
                val latest = runCatching { latest(server, lib.key) }.getOrDefault(emptyList())
                Hub(title = "Recently Added ${lib.title}", hubIdentifier = (if (lib.type == "show") "tv" else "movie") + ".recentlyadded.${lib.key}", metadata = latest)
            }
        }.awaitAll()
        HomeHubs.order(listOf(
            Hub(title = "Continue Watching", hubIdentifier = "home.continue", metadata = resume.await()),
            Hub(title = "Next Up", hubIdentifier = "tv.nextup", metadata = next.await()),
        ) + added)
    }

    /** Rows for one library: Continue Watching in it, Next Up (TV), Recently Added, Top Rated. */
    suspend fun sectionHubs(server: PlexClient.Server, key: String): List<Hub> = coroutineScope {
        val lib = runCatching { sections(server).firstOrNull { it.key == key } }.getOrNull()
        val show = lib?.type == "show"
        val resume = async { runCatching { items(server, "${u(server)}/Items/Resume", listOf("ParentId" to key, "MediaTypes" to "Video", "Limit" to "24", "Fields" to listFields)) }.getOrDefault(emptyList()) }
        val added = async { runCatching { latest(server, key) }.getOrDefault(emptyList()) }
        val next = async { if (show) runCatching { items(server, "/Shows/NextUp", listOf("UserId" to server.userId, "ParentId" to key, "Limit" to "24", "Fields" to listFields)) }.getOrDefault(emptyList()) else emptyList() }
        val top = async {
            runCatching {
                items(server, "${u(server)}/Items", listOf("ParentId" to key, "Recursive" to "true", "IncludeItemTypes" to if (show) "Series" else "Movie",
                    "SortBy" to "CommunityRating,SortName", "SortOrder" to "Descending", "Limit" to "24", "Fields" to listFields))
            }.getOrDefault(emptyList())
        }
        listOf(
            Hub(title = "Continue Watching", hubIdentifier = "home.continue", metadata = resume.await()),
            Hub(title = "Next Up", hubIdentifier = "tv.nextup", metadata = next.await()),
            Hub(title = "Recently Added", hubIdentifier = "recentlyadded", metadata = added.await()),
            Hub(title = "Top Rated", hubIdentifier = "toprated", metadata = top.await()),
        ).filter { it.metadata.isNotEmpty() }
    }

    suspend fun collections(server: PlexClient.Server, key: String): List<Metadata> =
        items(server, "${u(server)}/Items", listOf("ParentId" to key, "Recursive" to "true", "IncludeItemTypes" to "BoxSet", "Fields" to listFields))

    /** Plex-style sort names, as Jellyfin/Emby sorts. */
    fun sortBy(plexSort: String): Pair<String, String> {
        val desc = plexSort.endsWith(":desc")
        val field = when (plexSort.substringBefore(':')) {
            "year" -> "ProductionYear,SortName"
            "originallyAvailableAt" -> "PremiereDate,SortName"
            "rating", "audienceRating" -> "CommunityRating,SortName"
            "contentRating" -> "OfficialRating,SortName"
            "duration" -> "Runtime,SortName"
            "viewCount" -> "PlayCount,SortName"
            "addedAt" -> "DateCreated,SortName"
            "lastViewedAt" -> "DatePlayed,SortName"
            "random" -> "Random"
            else -> "SortName"
        }
        return field to if (desc) "Descending" else "Ascending"
    }

    /**
     * One page of a library, from the Plex-style listing address LibraryBrowse makes
     * (/library/sections/ID/all?type=…&sort=…&unwatched=1&genre=…) or a folder's key.
     */
    suspend fun libraryPage(server: PlexClient.Server, path: String, start: Int, size: Int): Pair<Int, List<Metadata>> {
        val page = listOf("StartIndex" to start.toString(), "Limit" to size.toString(), "Fields" to listFields)
        if (path.startsWith("jf:folder:")) {
            val r = getItems(server, "${u(server)}/Items", listOf("ParentId" to path.removePrefix("jf:folder:"), "SortBy" to "IsFolder,SortName") + page)
            return r.total to r.items.map(::toMetadata)
        }
        val section = Regex("/library/sections/([^/?]+)").find(path)?.groupValues?.get(1) ?: return 0 to emptyList()
        if (path.contains("/folder")) {
            val r = getItems(server, "${u(server)}/Items", listOf("ParentId" to section, "SortBy" to "IsFolder,SortName") + page)
            return r.total to r.items.map(::toMetadata)
        }
        val q = path.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        val types = when (q["type"]) { "1" -> "Movie"; "2" -> "Series"; "3" -> "Season"; "4" -> "Episode"; else -> "Movie,Series" }
        val (sort, order) = sortBy(q["sort"] ?: "titleSort")
        val params = buildList {
            add("ParentId" to section); add("Recursive" to "true"); add("IncludeItemTypes" to types)
            add("SortBy" to sort); add("SortOrder" to order)
            if (q["unwatched"] == "1") add("Filters" to "IsUnplayed")
            q["genre"]?.let { add("Genres" to it) }
            q["year"]?.let { add("Years" to it) }
        } + page
        val r = getItems(server, "${u(server)}/Items", params)
        return r.total to r.items.map(::toMetadata)
    }

    /** The filters offered above a library: Unwatched, and Genre (values from [genres]). */
    fun filters(key: String): List<Directory> = listOf(
        Directory(filter = "unwatched", filterType = "boolean", title = "Unwatched", key = "jf:unwatched:$key"),
        Directory(filter = "genre", filterType = "string", title = "Genre", key = "jf:genres:$key"),
    )

    suspend fun genres(server: PlexClient.Server, key: String): List<Directory> =
        getItems(server, "/Genres", listOf("ParentId" to key, "UserId" to server.userId, "SortBy" to "SortName")).items
            .map { Directory(key = it.name, title = it.name, fastKey = "/library/sections/$key/all?genre=${java.net.URLEncoder.encode(it.name, "UTF-8")}") }

    suspend fun item(server: PlexClient.Server, id: String): Metadata? =
        runCatching { toMetadata(json.decodeFromString<Item>(call(Request.Builder().url(url(server, "${u(server)}/Items/$id", listOf("Fields" to fields))).auth(server).build()))) }
            .getOrElse { if (it is CancellationException) throw it; null }

    /** A show's seasons, a season's episodes, a collection's or folder's titles. */
    suspend fun children(server: PlexClient.Server, id: String): List<Metadata> =
        items(server, "${u(server)}/Items", listOf("ParentId" to id, "SortBy" to "ParentIndexNumber,IndexNumber,SortName", "Fields" to fields))

    /** Every episode of a show (or season), in order. */
    suspend fun allEpisodes(server: PlexClient.Server, id: String): List<Metadata> {
        val show = runCatching { items(server, "/Shows/$id/Episodes", listOf("UserId" to server.userId, "Fields" to fields)) }.getOrDefault(emptyList())
        if (show.isNotEmpty()) return show
        return items(server, "${u(server)}/Items", listOf("ParentId" to id, "Recursive" to "true", "IncludeItemTypes" to "Episode",
            "SortBy" to "ParentIndexNumber,IndexNumber", "Fields" to fields))
    }

    suspend fun similar(server: PlexClient.Server, id: String): List<Hub> {
        val list = runCatching { items(server, "/Items/$id/Similar", listOf("UserId" to server.userId, "Limit" to "16", "Fields" to listFields)) }.getOrDefault(emptyList())
        return if (list.isEmpty()) emptyList() else listOf(Hub(title = "More Like This", hubIdentifier = "similar", metadata = list))
    }

    suspend fun search(server: PlexClient.Server, query: String): List<Metadata> =
        items(server, "${u(server)}/Items", listOf("SearchTerm" to query, "Recursive" to "true",
            "IncludeItemTypes" to "Movie,Series,Episode,BoxSet", "Limit" to "50", "Fields" to listFields))

    // ---- Watching ---------------------------------------------------------------------------

    /** Items whose playback has been announced, so the first report says "started". */
    private val started = ConcurrentHashMap.newKeySet<String>()

    /** Tells the server where playback is (Plex-style states: playing, paused, stopped). */
    suspend fun report(server: PlexClient.Server, itemId: String, state: String, timeMs: Long, session: String) {
        val ticks = timeMs * 10_000
        val path = when {
            state == "stopped" -> "/Sessions/Playing/Stopped"
            started.add(itemId) -> "/Sessions/Playing"
            else -> "/Sessions/Playing/Progress"
        }
        if (state == "stopped") started.remove(itemId)
        val body = """{"ItemId":"$itemId","PositionTicks":$ticks,"IsPaused":${state == "paused"},"PlaySessionId":"$session","CanSeek":true}"""
        call(Request.Builder().url(url(server, path)).auth(server).post(body.toRequestBody("application/json".toMediaType())).build())
    }

    suspend fun setWatched(server: PlexClient.Server, id: String, watched: Boolean) {
        val req = Request.Builder().url(url(server, "${u(server)}/PlayedItems/$id")).auth(server)
        call((if (watched) req.post(ByteArray(0).toRequestBody()) else req.delete()).build())
    }

    // ---- Addresses --------------------------------------------------------------------------

    fun imageUrl(server: PlexClient.Server, path: String, width: Int, height: Int): String {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        return "${base(server.uri)}$path".toHttpUrl().newBuilder()
            .addQueryParameter("maxWidth", width.toString())
            .addQueryParameter("maxHeight", height.toString())
            .addQueryParameter("quality", "85")
            // Emby reads "api_key", newer Jellyfin only "ApiKey": both are sent.
            .addQueryParameter("api_key", server.token).addQueryParameter("ApiKey", server.token)
            .build().toString()
    }

    /** A Plex-style path ([Part.key], a subtitle key) on this server, with the token. */
    fun withToken(server: PlexClient.Server, path: String): String =
        "${base(server.uri)}$path".toHttpUrl().newBuilder().addQueryParameter("api_key", server.token).addQueryParameter("ApiKey", server.token).build().toString()

    /**
     * The server's HLS stream: video copied when [copyVideo] and allowed (H.264/HEVC), audio
     * converted to [audioCodec] unless kept, at most [maxKbps] and 1080p when [limit1080].
     */
    fun streamUrl(server: PlexClient.Server, item: Metadata, maxKbps: Int, copyVideo: Boolean, limit1080: Boolean,
                  audioCodec: String, audioIndex: Int?, subtitleIndex: Int?, session: String): String {
        val source = item.media.firstOrNull()?.parts?.firstOrNull()?.key
            ?.substringAfter("MediaSourceId=", "")?.substringBefore('&')?.ifBlank { null } ?: item.ratingKey
        return "${base(server.uri)}/Videos/${item.ratingKey}/master.m3u8".toHttpUrl().newBuilder().apply {
            addQueryParameter("MediaSourceId", source)
            addQueryParameter("PlaySessionId", session)
            addQueryParameter("api_key", server.token)
            addQueryParameter("ApiKey", server.token)
            addQueryParameter("VideoCodec", if (copyVideo) "hevc,h264" else "h264")
            addQueryParameter("AudioCodec", listOf(audioCodec, "aac", "ac3", "eac3").distinct().joinToString(","))
            addQueryParameter("MaxStreamingBitrate", (maxKbps.toLong() * 1000).toString())
            addQueryParameter("TranscodingMaxAudioChannels", "8")
            addQueryParameter("SegmentContainer", "ts")
            addQueryParameter("BreakOnNonKeyFrames", "true")
            if (!copyVideo) {
                addQueryParameter("EnableDirectStream", "false")
                addQueryParameter("AllowVideoStreamCopy", "false")
                // The bitrate to aim for too, or Jellyfin shrinks the picture to suit the file's own.
                addQueryParameter("VideoBitrate", (maxKbps.toLong() * 1000).toString())
            }
            if (limit1080) { addQueryParameter("MaxWidth", "1920"); addQueryParameter("MaxHeight", "1080") }
            audioIndex?.let { addQueryParameter("AudioStreamIndex", it.toString()) }
            subtitleIndex?.let { addQueryParameter("SubtitleStreamIndex", it.toString()); addQueryParameter("SubtitleMethod", "Encode") }
        }.build().toString()
    }

    // ---- Plumbing ---------------------------------------------------------------------------

    private suspend fun call(req: Request): String =
        try {
            http.newCall(req).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.record("Server ${req.url.encodedPath}", e.message ?: e.javaClass.simpleName)
            throw e
        }

    private suspend fun Call.await(): String = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val body = runCatching {
                    response.use { r ->
                        if (!r.isSuccessful) throw IOException("HTTP ${r.code} for ${r.request.url.encodedPath}")
                        r.body?.string() ?: ""
                    }
                }
                if (cont.isActive) body.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
            }
        })
    }
}
