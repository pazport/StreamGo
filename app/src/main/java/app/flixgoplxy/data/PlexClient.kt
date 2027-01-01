package app.flixgoplxy.data

import android.net.Uri
import android.os.Build
import app.flixgoplxy.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Talks to plex.tv (account, PIN sign-in, server discovery) and to a Plex Media Server.
 */
class PlexClient(val http: OkHttpClient) {

    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    fun plexHeaders(clientId: String, token: String? = null): Map<String, String> = buildMap {
        put("Accept", "application/json")
        put("X-Plex-Product", "StreamGo")
        put("X-Plex-Version", BuildConfig.VERSION_NAME)
        put("X-Plex-Client-Identifier", clientId)
        put("X-Plex-Platform", "Android")
        put("X-Plex-Platform-Version", Build.VERSION.RELEASE ?: "")
        put("X-Plex-Device", Build.MODEL ?: "Android")
        put("X-Plex-Device-Name", "StreamGo (${Build.MODEL})")
        if (token != null) put("X-Plex-Token", token)
    }

    private suspend fun call(req: Request, client: OkHttpClient = http): String =
        try {
            client.newCall(req).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.record("API ${req.url.encodedPath}", e.message ?: e.javaClass.simpleName)
            throw e
        }

    /** Runs the request; stopping the coroutine stops the request too. */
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

    private fun request(url: String, headers: Map<String, String>) =
        Request.Builder().url(withTokenInUrl(url, headers["X-Plex-Token"])).apply { headers.forEach { (k, v) -> header(k, v) } }

    // ---- plex.tv ----------------------------------------------------------------------------

    /** Creates a short 4-character PIN the user enters at plex.tv/link. */
    suspend fun createPin(clientId: String): Pin {
        val body = call(
            request("https://plex.tv/api/v2/pins", plexHeaders(clientId))
                .post(ByteArray(0).toRequestBody()).build()
        )
        return json.decodeFromString(body)
    }

    suspend fun checkPin(clientId: String, pin: Pin): Pin {
        val body = call(request("https://plex.tv/api/v2/pins/${pin.id}", plexHeaders(clientId)).build())
        return json.decodeFromString(body)
    }

    fun authUrl(clientId: String, pin: Pin): String =
        "https://app.plex.tv/auth#?clientID=${Uri.encode(clientId)}&code=${Uri.encode(pin.code)}" +
            "&context%5Bdevice%5D%5Bproduct%5D=StreamGo"

    suspend fun servers(clientId: String, userToken: String): List<PlexResource> {
        val body = call(
            request(
                "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1",
                plexHeaders(clientId, userToken)
            ).build()
        )
        return json.decodeFromString<List<PlexResource>>(body).filter { "server" in it.provides }
    }

    /** The signed-in account: name and avatar. */
    suspend fun account(clientId: String, userToken: String): PlexUser =
        json.decodeFromString(call(request("https://plex.tv/api/v2/user", plexHeaders(clientId, userToken)).build()))

    /** Members of the account's Plex Home (empty if it isn't a Plex Home). */
    suspend fun homeUsers(clientId: String, userToken: String): List<HomeUser> {
        val body = call(
            request("https://plex.tv/api/home/users", plexHeaders(clientId, userToken))
                .header("Accept", "application/xml").build()
        )
        return xmlElements(body, "User").map { a ->
            HomeUser(
                id = a["id"] ?: "",
                uuid = a["uuid"] ?: "",
                title = a["title"]?.takeIf { it.isNotBlank() } ?: a["username"] ?: "User",
                thumb = a["thumb"],
                protected = a["protected"] == "1" || a["protected"] == "true",
                admin = a["admin"] == "1" || a["admin"] == "true",
            )
        }.filter { it.id.isNotEmpty() }
    }

    /** Switches to another Plex Home member; returns that member's token. */
    suspend fun switchHomeUser(clientId: String, userToken: String, user: HomeUser, pin: String?): String {
        val url = "https://plex.tv/api/home/users/${Uri.encode(user.id)}/switch" +
            (if (!pin.isNullOrBlank()) "?pin=${Uri.encode(pin)}" else "")
        val body = call(
            request(url, plexHeaders(clientId, userToken))
                .header("Accept", "application/xml")
                .post(ByteArray(0).toRequestBody()).build()
        )
        val attrs = xmlElements(body, "user").firstOrNull() ?: xmlElements(body, "User").firstOrNull()
        return attrs?.get("authenticationToken") ?: attrs?.get("authToken")
            ?: throw IOException("No token in switch response")
    }

    /** Attributes of every <[tag]> element in an XML document. */
    private fun xmlElements(xml: String, tag: String): List<Map<String, String>> {
        val parser = android.util.Xml.newPullParser()
        parser.setInput(java.io.StringReader(xml))
        val out = mutableListOf<Map<String, String>>()
        while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == tag) {
                out += (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) }
            }
        }
        return out
    }

    /**
     * Tries every connection of a server at once and returns the best one that answers, in
     * [preferred] order: HTTPS before HTTP, so plain HTTP is only used when no HTTPS address works.
     */
    /**
     * The best address for [server] that answers. Besides the addresses plex.tv lists, it tries
     * the server's own custom access URLs (Settings > Network on the server, e.g. a domain with
     * HTTPS), which plex.tv doesn't always list: they're read from the server once connected
     * and remembered, so later they're tried alongside the rest.
     */
    suspend fun pickConnection(clientId: String, server: PlexResource): String? {
        val known = customConnections[server.clientIdentifier].orEmpty()
        val uri = pickFrom(clientId, server, withExtra(server.connections, known)) ?: return null
        val token = server.accessToken ?: return uri
        // Only worth asking when a better address could exist: one with HTTPS, or your own
        // domain rather than Plex's automatic plex.direct one.
        val chosen = withExtra(server.connections, known).firstOrNull { it.uri == uri } ?: PlexConnection(uri)
        if (isHttps(chosen) && (chosen.local || !isPlexDirect(chosen))) {
            if (known.isEmpty()) launchRememberCustom(clientId, server.clientIdentifier, uri, token)
            return uri
        }
        val custom = runCatching { readCustomConnections(clientId, uri, token) }.getOrNull() ?: return uri
        rememberCustom(server.clientIdentifier, custom)
        val fresh = custom.filter { c -> server.connections.none { sameAddress(it.uri, c) } && c !in known }
        if (fresh.isEmpty()) return uri
        return pickFrom(clientId, server, withExtra(server.connections, custom)) ?: uri
    }

    /**
     * The server's address on the local network that answers as this server, if any (checked all
     * at once, for up to 2.5 s). Videos stream from it: much faster than going out to a domain
     * and back in, and Plex counts it as local, so no remote-streaming limits apply.
     */
    suspend fun findLocal(clientId: String, server: PlexResource): String? = coroutineScope {
        val quick = http.newBuilder().connectTimeout(2, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS).build()
        val locals = preferred(server.connections.filter { it.local && !it.relay })
        if (locals.isEmpty()) return@coroutineScope null
        val answers = locals.map { c -> async { runCatching { withTimeout(2_500) { answersAs(quick, clientId, server, c) } }.getOrNull() == true } }
        locals.indices.firstOrNull { answers[it].await() }?.let { locals[it].uri }
    }

    /** Reads the server's custom access URLs in the background, for next time. */
    private fun launchRememberCustom(clientId: String, serverId: String, uri: String, token: String) {
        saveScope.launch { runCatching { rememberCustom(serverId, readCustomConnections(clientId, uri, token)) } }
    }

    /** The "Custom server access URLs" setting, from the server itself (owner only). */
    suspend fun readCustomConnections(clientId: String, uri: String, token: String): List<String> {
        val quick = http.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()
        val body = call(request("$uri/:/prefs", plexHeaders(clientId, token)).build(), quick)
        return parseCustomConnections(json, body)
    }

    private val customConnections = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    private var customFile: java.io.File? = null

    fun attachConnectionStore(file: java.io.File) {
        customFile = file
        runCatching {
            if (file.exists()) customConnections.putAll(json.decodeFromString<Map<String, List<String>>>(file.readText()))
        }
    }

    private fun rememberCustom(serverId: String, urls: List<String>) {
        if (customConnections[serverId] == urls) return
        customConnections[serverId] = urls
        val file = customFile ?: return
        saveScope.launch {
            runCatching {
                val tmp = java.io.File(file.path + ".tmp")
                tmp.writeText(json.encodeToString(kotlinx.serialization.builtins.MapSerializer(
                    String.serializer(), kotlinx.serialization.builtins.ListSerializer(String.serializer())), HashMap(customConnections)))
                tmp.renameTo(file)
            }
        }
    }

    private suspend fun pickFrom(clientId: String, server: PlexResource, connections: List<PlexConnection>): String? = coroutineScope {
        val quick = http.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()
        val ordered = preferred(connections)
        val states = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()
        // Addresses that answered, but not always as this server.
        val mixed = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()
        val checks = ordered.mapIndexed { i, c ->
            launch {
                val answer = answersAs(quick, clientId, server, c)
                if (answer == null) mixed[i] = true
                states[i] = answer == true
            }
        }
        // Answer as soon as the best connection that works is known, or shortly after the
        // first one answers, rather than waiting for the slowest.
        var firstOkAt = 0L
        var pick: Int?
        while (true) {
            val now = ordered.indices.map { states[it] }
            if (firstOkAt == 0L && now.any { it == true }) firstOkAt = System.currentTimeMillis()
            pick = chooseConnection(now, firstOkAt != 0L && System.currentTimeMillis() - firstOkAt > 700)
            if (pick != null) break
            delay(50)
        }
        checks.forEach { it.cancel() }
        pick?.takeIf { it >= 0 }?.let { return@coroutineScope ordered[it].uri }
        // Nothing answers only as this server: rather than not connecting at all, use the best
        // of the others, as before.
        ordered.indices.firstOrNull { mixed[it] == true }?.let { ordered[it].uri }
    }

    /**
     * Whether [c] answers, and as this server. An address shared by several servers (a domain
     * that spreads requests between them) would send some requests to a server this sign-in
     * doesn't work on, so such an address is asked a few times at once and skipped if any
     * answer names another server.
     */
    private suspend fun answersAs(quick: OkHttpClient, clientId: String, server: PlexResource, c: PlexConnection): Boolean? = coroutineScope {
        val tries = if (c.local || isPlexDirect(c)) 1 else IDENTITY_CHECKS
        val ids = (1..tries).map {
            async {
                runCatching { quick.newCall(request("${c.uri}/identity", plexHeaders(clientId, server.accessToken)).build()).await() }
                    .map { identityOf(it) ?: "" }.getOrNull()
            }
        }.awaitAll()
        val ok = sameServer(ids, server.clientIdentifier)
        if (!ok && ids.any { it != null }) {
            Diagnostics.record("Connection", "Skipped ${c.uri}: it answers as ${ids.filterNotNull().filter { it.isNotEmpty() }.distinct().joinToString()} " +
                "instead of only ${server.clientIdentifier}")
        }
        when {
            ok -> true
            ids.any { it != null } -> null   // answers, but as other servers too
            else -> false
        }
    }

    companion object {
        const val KIND_PLEX = "plex"
        const val KIND_JELLYFIN = "jellyfin"
        const val KIND_EMBY = "emby"
        /** How many times an address that isn't local or plex.direct is asked which server it is. */
        const val IDENTITY_CHECKS = 5

        /** The machineIdentifier in an /identity answer (JSON or XML). */
        fun identityOf(body: String): String? =
            Regex("machineIdentifier\"?\\s*[:=]\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1)

        /**
         * Given what each /identity check said (null = no answer, "" = answered without an ID):
         * true when at least one check answered and none named a server other than [expected].
         */
        fun sameServer(ids: List<String?>, expected: String): Boolean =
            ids.any { it != null } && ids.all { it == null || expected.isEmpty() || it.isEmpty() || it == expected }

        /**
         * Best connection first: HTTPS (the server's own domain, or its plex.direct address) before
         * plain HTTP, the local network before the internet, and Plex's relay last of all.
         */
        fun preferred(connections: List<PlexConnection>): List<PlexConnection> =
            connections.sortedWith(compareBy({ it.relay }, { !isHttps(it) }, { !it.local }, { isPlexDirect(it) }))

        /** Plex's automatic HTTPS addresses (…plex.direct); your own domain comes first. */
        fun isPlexDirect(c: PlexConnection) = c.uri.contains(".plex.direct", ignoreCase = true)

        /**
         * Given each connection's check so far (best first; true = answered, false = failed,
         * null = still trying): the index to use, -1 when none works, or null to keep waiting.
         * Waits only while a better connection than the best working one is still trying, and
         * not once [graceOver].
         */
        fun chooseConnection(states: List<Boolean?>, graceOver: Boolean): Int? {
            val firstOk = states.indexOfFirst { it == true }
            if (firstOk >= 0 && (graceOver || states.take(firstOk).none { it == null })) return firstOk
            if (states.all { it == false }) return -1
            return null
        }

        /** Plex's own addresses plus custom ones not already among them (as remote addresses). */
        fun withExtra(connections: List<PlexConnection>, extra: List<String>): List<PlexConnection> =
            connections + extra.filter { e -> connections.none { sameAddress(it.uri, e) } }
                .map { PlexConnection(it, local = false, protocol = if (it.startsWith("https", true)) "https" else "http") }

        /** Same address, ignoring a default port, a trailing slash and letter case. */
        fun sameAddress(a: String, b: String): Boolean {
            fun norm(u: String) = u.trim().trimEnd('/').lowercase()
                .replace(Regex("^(https://[^/:]+):443"), "$1").replace(Regex("^(http://[^/:]+):80(?=$|/)"), "$1")
            return norm(a) == norm(b)
        }

        /**
         * The "Custom server access URLs" from a `/:/prefs` answer: comma-separated in the
         * customConnections setting. Only http(s) addresses.
         */
        fun parseCustomConnections(json: Json, body: String): List<String> {
            val mc = runCatching { json.parseToJsonElement(body).jsonObject["MediaContainer"]?.jsonObject }.getOrNull() ?: return emptyList()
            val setting = mc["Setting"]?.jsonArray?.firstOrNull { it.jsonObject["id"]?.jsonPrimitive?.content == "customConnections" }
            val value = setting?.jsonObject?.get("value")?.jsonPrimitive?.content ?: return emptyList()
            return value.split(',').map { it.trim().trimEnd('/') }
                .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
                .distinct()
        }

        /**
         * Puts the token in the address too (as Plex's own web app does) for requests to a Plex
         * server: a reverse proxy in front of the server (e.g. for your own domain) may drop
         * the X-Plex-Token header, and the server then answers 401. Not for plex.tv.
         */
        /**
         * Items in a list answer. Some servers list seasons as `Directory` entries rather than
         * `Metadata`, so both count; an entry that can't be read is skipped rather than losing
         * the whole list, and "All episodes" style entries without a ratingKey are left out.
         */
        fun parseItems(json: Json, body: String): List<Metadata> {
            val mc = json.parseToJsonElement(body).jsonObject["MediaContainer"] as? JsonObject
                ?: return emptyList()
            return listOf("Metadata", "Directory").flatMap { (mc[it] as? JsonArray).orEmpty() }
                .mapNotNull { runCatching { json.decodeFromJsonElement(Metadata.serializer(), it) }.getOrNull() }
                .filter { it.ratingKey.isNotEmpty() }
                .distinctBy { it.ratingKey }
        }

        fun withTokenInUrl(url: String, token: String?): String {
            if (token.isNullOrEmpty() || "X-Plex-Token=" in url) return url
            val parsed = url.toHttpUrlOrNull() ?: return url
            if (parsed.host == "plex.tv" || parsed.host.endsWith(".plex.tv")) return url
            return parsed.newBuilder().addQueryParameter("X-Plex-Token", token).build().toString()
        }

        /**
         * The name an image is saved under: the same whichever address or token reached it,
         * so switching address (say from the IP to your own domain) keeps saved artwork.
         */
        fun imageCacheKey(url: String, server: Server?): String {
            // Without the sign-in token (Plex's, or Jellyfin/Emby's api_key and ApiKey), so a new
            // sign-in doesn't fetch every picture again.
            var noToken = url
            for (name in listOf("X-Plex-Token", "api_key", "ApiKey")) noToken = noToken.replace(Regex("([?&])$name=[^&]*&?"), "$1")
            noToken = noToken.trimEnd('?', '&')
            val base = server?.uri?.trimEnd('/')
            if (server == null || base == null || !noToken.startsWith(base)) return noToken
            return "plex-image:" + server.id.ifEmpty { base } + noToken.removePrefix(base)
        }

        fun isHttps(c: PlexConnection) = c.uri.startsWith("https://", ignoreCase = true) || c.protocol.equals("https", true)
    }

    // ---- Plex Media Server ------------------------------------------------------------------

    /** [id]: the server's machine ID, when known (keeps saved artwork across address changes). */
    /**
     * A server and how to reach it. [kind] is "plex", "jellyfin" or "emby"; for the last two
     * [userId] is the signed-in user and calls go to [jf] (JellyfinApi).
     */
    data class Server(
        val uri: String,
        val token: String,
        val clientId: String,
        val id: String = "",
        val kind: String = KIND_PLEX,
        val userId: String = "",
    ) {
        val isJellyfin get() = kind == KIND_JELLYFIN || kind == KIND_EMBY
    }

    /** Jellyfin and Emby servers: the same calls, answered in Plex's shapes. */
    val jf by lazy { JellyfinApi(http, json) }

    private suspend fun get(server: Server, path: String): MediaContainer {
        val sep = if ('?' in path) '&' else '?'
        val body = call(
            request("${server.uri}$path${sep}X-Plex-Container-Size=200&X-Plex-Container-Start=0",
                plexHeaders(server.clientId, server.token)).build()
        )
        return try {
            json.decodeFromString<ContainerResponse>(body).container
        } catch (e: Exception) {
            Diagnostics.record("Parse $path", e.message?.take(300) ?: e.javaClass.simpleName)
            throw e
        }
    }

    /**
     * The home rows (see [HomeHubs]): Continue watching, the rows chosen on the server for the
     * home screen, the server's other home rows, and the most played titles when the server
     * has no Popular row. Rows the server lists without items are asked for on their own.
     */
    suspend fun hubs(server: Server): List<Hub> =
        if (server.isJellyfin) jf.hubs(server) else coroutineScope {
        val continueWatching = async { runCatching { get(server, "/hubs/continueWatching").hubs }.getOrDefault(emptyList()) }
        val home = async { get(server, "/hubs?count=20").hubs }
        val sections = runCatching { sections(server) }.getOrDefault(emptyList())
        val ids = sections.joinToString(",") { it.key }
        val promoted = async {
            if (ids.isEmpty()) emptyList()
            else runCatching {
                get(server, "/hubs/promoted?contentDirectoryID=$ids&pinnedContentDirectoryID=$ids&count=20&includeMeta=1&excludeContinueWatching=1").hubs
            }.getOrDefault(emptyList())
        }
        val played = sections.take(8).map { section ->
            async {
                runCatching {
                    get(server, "/library/sections/${section.key}/all?sort=viewCount:desc").metadata.take(20)
                }.getOrDefault(emptyList())
            }
        }
        val listed = (promoted.await() + home.await()).filterNot { HomeHubs.isContinue(it) }
        val filled = listed.map { hub ->
            async {
                if (hub.metadata.isNotEmpty() || hub.key.isBlank()) hub
                else runCatching {
                    val c = get(server, hub.key)
                    hub.copy(metadata = c.metadata.ifEmpty { c.hubs.firstOrNull { it.metadata.isNotEmpty() }?.metadata.orEmpty() }.take(20))
                }.getOrDefault(hub)
            }
        }.awaitAll()
        val rows = continueWatching.await() + filled
        val popular = if (filled.any { HomeHubs.rank(it) == 3 && it.metadata.isNotEmpty() }) emptyList()
            else HomeHubs.popular(played.awaitAll().flatten())
        HomeHubs.order(
            if (popular.isEmpty()) rows
            else rows + Hub(title = HomeHubs.POPULAR_TITLE, hubIdentifier = "flix.popular", metadata = popular)
        )
    }

    private val sectionsCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Directory>>>()

    suspend fun sections(server: Server): List<Directory> =
        if (server.isJellyfin) jf.sections(server) else
        get(server, "/library/sections").directories.filter { it.type == "movie" || it.type == "show" }

    suspend fun sectionItems(server: Server, key: String, sort: String = "titleSort"): List<Metadata> =
        if (server.isJellyfin) jf.libraryPage(server, "/library/sections/$key/all?sort=$sort", 0, 500).second
        else get(server, "/library/sections/$key/all?sort=$sort").metadata

    /** One page of a library listing ([LibraryBrowse.listPath]): the total, and the items. Folders come back as items of type "folder". */
    suspend fun libraryPage(server: Server, path: String, start: Int, size: Int): Pair<Int, List<Metadata>> {
        if (server.isJellyfin) return jf.libraryPage(server, path, start, size)
        val sep = if ('?' in path) '&' else '?'
        val body = call(
            request("${server.uri}$path${sep}X-Plex-Container-Start=$start&X-Plex-Container-Size=$size",
                plexHeaders(server.clientId, server.token)).build()
        )
        val c = json.decodeFromString<ContainerResponse>(body).container
        val folders = c.directories.map { Metadata(ratingKey = "", key = it.key, type = "folder", title = it.title, thumb = it.thumb) }
        val items = folders + c.metadata
        return (c.totalSize ?: (start + c.size)) to items
    }

    /** A library's sorts and filters as the server lists them (empty when it doesn't). */
    suspend fun librarySorts(server: Server, key: String, type: Int?): List<Directory> =
        if (server.isJellyfin) emptyList() else
        runCatching { get(server, "/library/sections/$key/sorts" + (type?.let { "?type=$it" } ?: "")).directories }.getOrDefault(emptyList())

    suspend fun libraryFilters(server: Server, key: String, type: Int?): List<Directory> =
        if (server.isJellyfin) jf.filters(key) else
        runCatching { get(server, "/library/sections/$key/filters" + (type?.let { "?type=$it" } ?: "")).directories }.getOrDefault(emptyList())

    /** A filter's values, e.g. every genre ([path] is the filter's key). */
    suspend fun filterValues(server: Server, path: String): List<Directory> {
        if (server.isJellyfin) return if (path.startsWith("jf:genres:")) jf.genres(server, path.removePrefix("jf:genres:")) else emptyList()
        val sep = if ('?' in path) '&' else '?'
        val body = call(request("${server.uri}$path${sep}X-Plex-Container-Start=0&X-Plex-Container-Size=2000", plexHeaders(server.clientId, server.token)).build())
        return json.decodeFromString<ContainerResponse>(body).container.directories
    }

    /** The rows Plex recommends for one library, with any it lists without items filled in. */
    suspend fun sectionHubs(server: Server, key: String): List<Hub> =
        if (server.isJellyfin) jf.sectionHubs(server, key) else coroutineScope {
        val listed = get(server, "/hubs/sections/$key?count=20&includeLibraryPlaylists=1").hubs
        listed.map { hub ->
            async {
                if (hub.metadata.isNotEmpty() || hub.key.isBlank()) hub
                else runCatching { hub.copy(metadata = get(server, hub.key).metadata.take(20)) }.getOrDefault(hub)
            }
        }.awaitAll().filter { it.metadata.isNotEmpty() }
    }

    suspend fun sectionCollections(server: Server, key: String): List<Metadata> =
        if (server.isJellyfin) jf.collections(server, key) else
        items(server, "/library/sections/$key/collections")

    /** A genre's picture for its Categories tile: the backdrop of its most played title. */
    suspend fun genreArt(server: Server, sectionKey: String, value: Directory, filter: String): String? {
        val q = value.fastKey.substringAfter('?', "").ifBlank { "$filter=${value.key}" }
        val (_, items) = libraryPage(server, "/library/sections/$sectionKey/all?$q&sort=viewCount:desc", 0, 1)
        return items.firstOrNull()?.let { it.art ?: it.thumb }
    }

    suspend fun playlistItems(server: Server, ratingKey: String): List<Metadata> =
        if (server.isJellyfin) jf.children(server, ratingKey) else
        items(server, "/playlists/$ratingKey/items")

    suspend fun metadata(server: Server, ratingKey: String): Metadata? =
        if (server.isJellyfin) jf.item(server, ratingKey) else
        get(server, "/library/metadata/$ratingKey").metadata.firstOrNull()

    suspend fun children(server: Server, ratingKey: String): List<Metadata> =
        if (server.isJellyfin) jf.children(server, ratingKey) else
        items(server, "/library/metadata/$ratingKey/children")

    /** Every episode of a show (or season), in order, with watch state. */
    suspend fun allLeaves(server: Server, ratingKey: String): List<Metadata> =
        if (server.isJellyfin) jf.allEpisodes(server, ratingKey) else
        items(server, "/library/metadata/$ratingKey/allLeaves")

    /** Seasons or episodes, however the server lists them (see [parseItems]). */
    private suspend fun items(server: Server, path: String): List<Metadata> {
        val sep = if ('?' in path) '&' else '?'
        val body = call(
            request("${server.uri}$path${sep}X-Plex-Container-Size=500&X-Plex-Container-Start=0",
                plexHeaders(server.clientId, server.token)).build()
        )
        return parseItems(json, body)
    }

    /** Plex's "related" rows for an item: similar titles, more from the director, and so on. */
    suspend fun related(server: Server, ratingKey: String): List<Hub> =
        if (server.isJellyfin) jf.similar(server, ratingKey) else
        get(server, "/library/metadata/$ratingKey/related").hubs.filter { it.metadata.isNotEmpty() }

    /**
     * Everything in the library a person is in: [kind] is "actor", "director", "writer" or
     * "producer", [id] the person's tag id. Searches every movie and TV library.
     */
    suspend fun withPerson(server: Server, kind: String, id: Long): List<Metadata> =
        if (server.isJellyfin) emptyList() else coroutineScope {
        sections(server).map { section ->
            async { runCatching { get(server, "/library/sections/${section.key}/all?$kind=$id").metadata }.getOrDefault(emptyList()) }
        }.flatMap { it.await() }
            .distinctBy { it.ratingKey }
            .sortedByDescending { it.year ?: 0 }
    }

    /**
     * The collection called [title] in library [sectionId] and the titles in it, in release
     * order. Null when there's no such collection.
     */
    suspend fun collection(server: Server, sectionId: Int, title: String): Pair<Metadata, List<Metadata>>? {
        if (server.isJellyfin) return null
        val all = get(server, "/library/sections/$sectionId/collections").metadata
        val c = all.firstOrNull { it.title.equals(title, ignoreCase = true) } ?: return null
        val items = get(server, "/library/collections/${c.ratingKey}/children").metadata
            .sortedWith(compareBy({ it.originallyAvailableAt ?: "" }, { it.year ?: 0 }))
        return c to items
    }

    /** Everything in a collection, in release order. */
    suspend fun collectionItems(server: Server, ratingKey: String): List<Metadata> =
        if (server.isJellyfin) jf.children(server, ratingKey) else
        get(server, "/library/collections/$ratingKey/children").metadata
            .sortedWith(compareBy({ it.originallyAvailableAt ?: "" }, { it.year ?: 0 }))

    /**
     * Movies, shows, episodes and collections matching [query] on one server. Servers differ
     * in which of Plex's two searches answers, so both are asked at once (or only [mode], the
     * one that worked here before). See [SearchResults.choose].
     */
    suspend fun search(server: Server, query: String, mode: SearchResults.Mode? = null): SearchResults.Answer =
        if (server.isJellyfin) SearchResults.Answer(jf.search(server, query), null) else coroutineScope {
        val q = Uri.encode(query)
        val headers = plexHeaders(server.clientId, server.token)
        val skipped = Result.failure<List<Metadata>>(IOException("not asked"))
        val collections = async { runCatching { searchCollections(server, query) }.getOrDefault(emptyList()) }
        val hub = if (mode == SearchResults.Mode.LIBRARY) null else async {
            runCatching { SearchResults.parse(json, call(request("${server.uri}/hubs/search?query=$q&limit=30&includeCollections=1", headers).build())) }
        }
        val library = if (mode == SearchResults.Mode.HUB) null else async {
            runCatching {
                SearchResults.parse(json, call(request("${server.uri}/library/search?query=$q&limit=50&searchTypes=movies,tv&includeCollections=1&includeMetadata=1", headers).build()))
            }
        }
        val hubResult = hub?.await() ?: skipped
        val answer = SearchResults.choose(hubResult, null)?.also { library?.cancel() }
            ?: SearchResults.choose(hubResult, library?.await() ?: skipped)!!
        val cols = collections.await()
        // A server whose searches both failed but whose collections answered still counts as found.
        val found = if (answer.isFailure && cols.isNotEmpty()) SearchResults.Answer(emptyList(), null) else answer.getOrThrow()
        val libs = runCatching { cachedSections(server) }.getOrDefault(emptyList())
        found.copy(items = SearchResults.withLibraryNames(SearchResults.merge(cols, found.items), libs))
    }

    /** The server's movie and TV libraries, remembered for 10 minutes. */
    private suspend fun cachedSections(server: Server): List<Directory> =
        sectionsCache[server.uri]?.takeIf { System.currentTimeMillis() - it.first < 10 * 60_000 }?.second
            ?: sections(server).also { sectionsCache[server.uri] = System.currentTimeMillis() to it }

    /**
     * Collections whose title contains [query], from every movie and TV library on [server]
     * (Plex's own searches leave them out on some servers).
     */
    suspend fun searchCollections(server: Server, query: String): List<Metadata> =
        if (server.isJellyfin) emptyList() else coroutineScope {
        val q = Uri.encode(query)
        val headers = plexHeaders(server.clientId, server.token)
        val libs = cachedSections(server)
        libs.map { section ->
            async {
                runCatching {
                    SearchResults.parse(json, call(request("${server.uri}/library/sections/${section.key}/all?type=18&title=$q", headers).build()))
                        .filter { it.type == "collection" }
                        .map { it.copy(librarySectionTitle = it.librarySectionTitle ?: section.title) }
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()
    }

    /**
     * Makes [streamId] the audio track this user plays for [partId]. The server remembers it,
     * so other Plex apps and server conversion use it too.
     */
    suspend fun selectAudio(server: Server, partId: Long, streamId: Long) {
        if (server.isJellyfin) return
        call(
            request("${server.uri}/library/parts/$partId?audioStreamID=$streamId&allParts=1",
                plexHeaders(server.clientId, server.token))
                .put(ByteArray(0).toRequestBody()).build()
        )
    }

    /** Switches subtitles for this user: [streamId] 0 turns them off. */
    suspend fun selectSubtitle(server: Server, partId: Long, streamId: Long) {
        if (server.isJellyfin) return
        call(
            request("${server.uri}/library/parts/$partId?subtitleStreamID=$streamId&allParts=1",
                plexHeaders(server.clientId, server.token))
                .put(ByteArray(0).toRequestBody()).build()
        )
    }

    /** Where a subtitle file kept next to the video ([Stream.key]) can be downloaded. */
    fun subtitleUrl(server: Server, key: String): String =
        if (server.isJellyfin) jf.withToken(server, key) else
        "${server.uri}$key".toHttpUrl().newBuilder().addQueryParameter("X-Plex-Token", server.token).build().toString()

    /** Reports playback position so "continue watching" stays in sync. */
    /** Told when something's watched state or progress changed on the server, so lists reload. */
    @Volatile var onWatchChanged: (() -> Unit)? = null

    suspend fun reportTimeline(server: Server, item: Metadata, state: String, timeMs: Long, durationMs: Long) {
        if (server.isJellyfin) {
            runCatching { jf.report(server, item.ratingKey, state, timeMs, "streamgo-${server.clientId}") }
            if (state == "stopped") {
                if (Watch.finished(timeMs, durationMs)) runCatching { jf.setWatched(server, item.ratingKey, true) }
                onWatchChanged?.invoke()
            }
            return
        }
        runCatching {
            call(
                request(
                    "${server.uri}/:/timeline?ratingKey=${item.ratingKey}&key=${Uri.encode("/library/metadata/${item.ratingKey}")}" +
                        "&state=$state&time=$timeMs&duration=$durationMs",
                    plexHeaders(server.clientId, server.token)
                ).build()
            )
        }
        if (state == "stopped") {
            // Stopped in the last 10%: make sure Plex counts it as watched (and in its history).
            if (Watch.finished(timeMs, durationMs)) runCatching { scrobble(server, item.ratingKey, true) }
            onWatchChanged?.invoke()
        }
    }

    /** Marks an item (a movie, episode, season or whole show) watched or unwatched on the server. */
    suspend fun scrobble(server: Server, ratingKey: String, watched: Boolean) {
        if (server.isJellyfin) { jf.setWatched(server, ratingKey, watched); onWatchChanged?.invoke(); return }
        val path = if (watched) "/:/scrobble" else "/:/unscrobble"
        call(
            request(
                "${server.uri}$path?identifier=com.plexapp.plugins.library&key=${Uri.encode(ratingKey)}",
                plexHeaders(server.clientId, server.token)
            ).build()
        )
        onWatchChanged?.invoke()
    }

    // ---- URLs -------------------------------------------------------------------------------

    /**
     * URLs to try for one image, best first: the server's resized copy, then the original
     * image from the server, then (for artwork stored as a web address) the address itself.
     */
    fun imageCandidates(server: Server, path: String?, width: Int, height: Int): List<String> {
        if (server.isJellyfin) return if (path.isNullOrBlank()) emptyList()
            // The server's resized copy, then (if that's slow or fails) the original, as with Plex.
            else listOfNotNull(jf.imageUrl(server, path, width, height), jf.withToken(server, path).takeIf { !path.startsWith("http") })
        if (path.isNullOrBlank()) return emptyList()
        val absolute = path.startsWith("http://") || path.startsWith("https://")
        return buildList {
            add(imageUrl(server, path, width, height)!!)
            if (absolute) add(path)
            else add("${server.uri}$path${if ('?' in path) '&' else '?'}X-Plex-Token=${Uri.encode(server.token)}")
        }
    }

    @kotlinx.serialization.Serializable
    private data class ArtEntry(val poster: String? = null, val backdrop: String? = null)

    private val onlineArt = java.util.concurrent.ConcurrentHashMap<String, ArtEntry>()
    private val inFlight = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<ArtEntry>>()
    private var artFile: java.io.File? = null
    private val saveScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private var saveJob: kotlinx.coroutines.Job? = null

    /** Keeps online artwork lookups on disk, so they're instant after a restart. */
    fun attachArtCache(file: java.io.File) {
        artFile = file
        runCatching {
            if (file.exists()) onlineArt.putAll(json.decodeFromString<Map<String, ArtEntry>>(file.readText()))
        }
    }

    private fun scheduleSave() {
        val file = artFile ?: return
        saveJob?.cancel()
        saveJob = saveScope.launch {
            kotlinx.coroutines.delay(2000)
            runCatching {
                val tmp = java.io.File(file.path + ".tmp")
                tmp.writeText(json.encodeToString(kotlinx.serialization.builtins.MapSerializer(
                    String.serializer(), ArtEntry.serializer()), HashMap(onlineArt)))
                tmp.renameTo(file)
            }
        }
    }

    /** Cached online artwork for a Plex ID, without any network call. */
    fun cachedOnlineArtwork(guid: String): Pair<String?, String?>? = onlineArt[guid]?.let { it.poster to it.backdrop }

    /**
     * Poster and backdrop for a Plex ID (plex://movie/…), from Plex's online metadata service.
     * Used when the server has no copy of an image. Cached in memory and on disk; parallel
     * requests for the same ID share one lookup.
     */
    suspend fun onlineArtwork(guid: String, userToken: String, clientId: String): Pair<String?, String?> {
        onlineArt[guid]?.let { return it.poster to it.backdrop }
        val id = guid.substringAfterLast('/')
        if (!guid.startsWith("plex://") || id.isBlank()) return null to null
        val entry = run {
            inFlight.getOrPut(guid) {
                saveScope.async {
                    try {
                        val body = call(request("https://metadata.provider.plex.tv/library/metadata/$id", plexHeaders(clientId, userToken)).build())
                        val m = json.decodeFromString<OnlineResponse>(body).container.metadata.firstOrNull()
                        val poster = m?.thumb?.takeIf { it.startsWith("http") }
                            ?: m?.images?.firstOrNull { it.type == "coverPoster" || it.type == "snapshot" }?.url
                        val backdrop = m?.art?.takeIf { it.startsWith("http") }
                            ?: m?.images?.firstOrNull { it.type == "background" }?.url
                        ArtEntry(poster, backdrop).also { onlineArt[guid] = it; scheduleSave() }
                    } finally {
                        inFlight.remove(guid)
                    }
                }
            }.await()
        }
        return entry.poster to entry.backdrop
    }

    /** HTTP status the server gives for an item: tells "image missing" from "item missing". */
    suspend fun itemStatus(server: Server, ratingKey: String): Int = if (server.isJellyfin) 200 else withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(request("${server.uri}/library/metadata/$ratingKey", plexHeaders(server.clientId, server.token)).build())
                .execute().use { it.code }
        }.getOrDefault(-1)
    }

    fun imageUrl(server: Server, path: String?, width: Int, height: Int): String? {
        if (server.isJellyfin) return if (path.isNullOrBlank()) null else jf.imageUrl(server, path, width, height)
        if (path.isNullOrBlank()) return null
        return "${server.uri}/photo/:/transcode".toHttpUrl().newBuilder()
            .addQueryParameter("width", width.toString())
            .addQueryParameter("height", height.toString())
            .addQueryParameter("minSize", "1")
            .addQueryParameter("upscale", "1")
            .addQueryParameter("url", path)
            .addQueryParameter("X-Plex-Token", server.token)
            .build().toString()
    }

    /** Original file, byte-range capable: used for direct play and for downloads. */
    fun directUrl(server: Server, part: Part): String =
        if (server.isJellyfin) jf.withToken(server, part.key) else
        "${server.uri}${part.key}?X-Plex-Token=${Uri.encode(server.token)}"

    /**
     * HLS stream converted by the server.
     *  - [copyVideo]: keep the original video (4K, HDR) and only convert what [copyAudio] doesn't keep.
     *  - [maxKbps]/[maxResolution]: limits for converted video.
     *  - [audioCodec]: what to convert audio to ("eac3", "ac3" or "aac").
     *  - [keepAudioCodec]: the file's own audio codec, to have the server copy it untouched.
     */
    fun transcodeUrl(
        server: Server,
        item: Metadata,
        maxKbps: Int,
        offsetMs: Long,
        copyVideo: Boolean = true,
        copyAudio: Boolean = true,
        maxResolution: String? = null,
        audioCodec: String = "aac",
        burnSubtitles: Boolean = false,
        keepAudioCodec: String? = null,
    ): String {
        if (server.isJellyfin) {
            return jf.streamUrl(server, item, maxKbps, copyVideo, maxResolution != null,
                keepAudioCodec?.takeIf { copyAudio || it.isNotBlank() } ?: audioCodec,
                MediaInfo.chosenAudio(item)?.index,
                if (burnSubtitles) MediaInfo.chosenSubtitle(item)?.index else null,
                "streamgo-${server.clientId}")
        }
        val surround = audioCodec != "aac"
        val kept = keepAudioCodec?.lowercase()?.takeIf { it.isNotBlank() && it != audioCodec }
        // Plex client profile additions: let HLS carry HEVC (4K/HDR) and surround audio, so the
        // server copies what it can instead of falling back to 1080p H.264 stereo.
        val profile = listOf(
            "add-transcode-target-codec(type=videoProfile&context=streaming&protocol=hls&videoCodec=hevc)",
            "add-transcode-target-audio-codec(type=videoProfile&context=streaming&protocol=hls&audioCodec=$audioCodec)",
            if (surround) "add-limitation(scope=videoAudioCodec&scopeName=$audioCodec&type=upperBound&name=audio.channels&value=8)" else null,
            kept?.let { "add-transcode-target-audio-codec(type=videoProfile&context=streaming&protocol=hls&audioCodec=$it)" },
            kept?.let { "add-limitation(scope=videoAudioCodec&scopeName=$it&type=upperBound&name=audio.channels&value=8)" },
        ).filterNotNull().joinToString("+")
        return "${server.uri}/video/:/transcode/universal/start.m3u8".toHttpUrl().newBuilder()
            .addQueryParameter("path", "/library/metadata/${item.ratingKey}")
            .addQueryParameter("mediaIndex", "0")
            .addQueryParameter("partIndex", "0")
            .addQueryParameter("protocol", "hls")
            .addQueryParameter("fastSeek", "1")
            .addQueryParameter("directPlay", "0")
            .addQueryParameter("directStream", if (copyVideo) "1" else "0")
            .addQueryParameter("directStreamAudio", if (copyAudio || keepAudioCodec != null) "1" else "0")
            .addQueryParameter("videoQuality", "100")
            .addQueryParameter("maxVideoBitrate", maxKbps.toString())
            .apply { if (maxResolution != null) addQueryParameter("videoResolution", maxResolution) }
            .addQueryParameter("audioBoost", "100")
            // The subtitles picked for this user, drawn into the picture (the stream can't carry them).
            .addQueryParameter("subtitles", if (burnSubtitles) "burn" else "none")
            .addQueryParameter("offset", (offsetMs / 1000).toString())
            .addQueryParameter("session", UUID.randomUUID().toString())
            .addQueryParameter("X-Plex-Client-Identifier", server.clientId)
            .addQueryParameter("X-Plex-Product", "StreamGo")
            .addQueryParameter("X-Plex-Platform", "Android")
            .addQueryParameter("X-Plex-Client-Profile-Extra", profile)
            .addQueryParameter("X-Plex-Token", server.token)
            .build().toString()
    }
}
