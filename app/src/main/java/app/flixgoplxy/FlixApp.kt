package app.flixgoplxy

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.data.SearchResults
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import app.flixgoplxy.data.SettingsStore
import app.flixgoplxy.download.DownloadRepository
import coil.ImageLoader
import coil.imageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class FlixApp : Application(), ImageLoaderFactory {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            // Room for several parallel connections per host.
            .connectionPool(ConnectionPool(32, 5, TimeUnit.MINUTES))
            .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 32 })
            .addInterceptor { chain -> viaLocal(chain) }
            .build()
    }

    /** Whether "Use your local network" is on; kept current from the settings. */
    @Volatile private var useLocal = true

    /** The local address to use in place of [main], or null to use [main] itself. */
    private fun localFor(main: PlexClient.Server?): okhttp3.HttpUrl? {
        if (!useLocal || main == null) return null
        val local = localAddress?.takeIf { it.first == main.id && it.second != main.uri }?.second ?: return null
        return local.toHttpUrlOrNull()
    }

    private val localRoute = app.flixgoplxy.data.LocalRoute(
        main = { _serverState.value },
        local = { localFor(_serverState.value) },
        onFailed = { host, why ->
            if (localAddress?.second?.toHttpUrlOrNull()?.host == host) {
                localAddress = null
                Diagnostics.record("Local network", "$host didn't answer ($why); using your usual address")
            }
        },
    )

    private fun viaLocal(chain: okhttp3.Interceptor.Chain) = localRoute.intercept(chain)

    /** When the phone changes network (left home, Wi-Fi back), looks for the local address again. */
    private fun watchNetwork() {
        if (android.os.Build.VERSION.SDK_INT < 24) return
        val cm = androidx.core.content.ContextCompat.getSystemService(this, android.net.ConnectivityManager::class.java) ?: return
        var current: android.net.Network? = null
        runCatching {
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    val before = current
                    current = network
                    if (before != null && before != network) {
                        localAddress = null
                        appScope.launch { kotlinx.coroutines.delay(1_500); refreshConnection() }
                    }
                }
                override fun onLost(network: android.net.Network) {
                    if (network == current) localAddress = null
                }
            })
        }
    }

    val plex by lazy { PlexClient(http).also { it.onWatchChanged = { watchChanged() } } }

    /**
     * Goes up whenever watched states may have changed (a video stopped, something marked
     * watched, the app came back to the screen): lists and pages showing them reload.
     */
    private val _watchVersion = MutableStateFlow(0)
    val watchVersion: StateFlow<Int> = _watchVersion

    fun watchChanged() {
        app.flixgoplxy.data.MetadataCache.clear()
        _watchVersion.value++
    }
    val settings by lazy { SettingsStore(this) }
    val downloads by lazy { DownloadRepository(this) }
    val updates by lazy { app.flixgoplxy.update.UpdateManager(this) }

    /** Installed from a store (Amazon Appstore), which looks after updates and other apps. */
    val isStoreBuild: Boolean get() = BuildConfig.STORE.isNotEmpty()

    /** Disk cache for streamed media (seek-back without re-downloading). */
    val mediaCache: SimpleCache by lazy {
        SimpleCache(
            File(cacheDir, "media"),
            LeastRecentlyUsedCacheEvictor(2L * 1024 * 1024 * 1024),
            StandaloneDatabaseProvider(this),
        )
    }

    private val _serverState = MutableStateFlow<PlexClient.Server?>(null)
    /** The selected server, available without suspending (for images). */
    val serverState: StateFlow<PlexClient.Server?> = _serverState
    @Volatile var userToken: String? = null
        private set

    private val _account = MutableStateFlow<app.flixgoplxy.data.PlexUser?>(null)
    /** Signed-in user's name and avatar, for the top bar. */
    val account: StateFlow<app.flixgoplxy.data.PlexUser?> = _account

    /**
     * Switches the whole app to another user token: reconnects to the same server as that user,
     * or returns false if they can't reach it (then the user picks a server).
     */
    suspend fun switchToToken(newToken: String): Boolean {
        val s = settings.current()
        settings.setUserToken(newToken)
        app.flixgoplxy.data.MetadataCache.clear()
        clearSaved()
        val servers = runCatching { plex.servers(s.clientId, newToken) }.getOrDefault(emptyList())
        val same = servers.firstOrNull { it.clientIdentifier == s.serverId }
            ?: servers.firstOrNull { it.name == s.serverName }
        val uri = same?.let { plex.pickConnection(s.clientId, it) }
        return if (same != null && uri != null && same.accessToken != null) {
            settings.setServer(same.name, uri, same.accessToken, same.clientIdentifier)
            true
        } else {
            settings.setServer("", "", "")
            false
        }
    }

    /**
     * On start, checks the saved server's addresses again and switches to a better one that
     * answers: HTTPS when the server has it, or a new address after the server's IP changed.
     * Keeps the saved address if nothing better answers (or there's no network).
     */
    private suspend fun refreshConnection() {
        val s = settings.current()
        val token = s.userToken ?: return
        if (s.serverUri.isNullOrBlank() || s.isJellyfin) return
        val servers = runCatching { plex.servers(s.clientId, token) }.getOrNull() ?: return
        val same = servers.firstOrNull { it.clientIdentifier == s.serverId } ?: return
        val uri = runCatching { plex.pickConnection(s.clientId, same) }.getOrNull() ?: return
        val local = runCatching { plex.findLocal(s.clientId, same) }.getOrNull()
        localAddress = local?.let { same.clientIdentifier to it }
        if (uri != s.serverUri && same.accessToken != null) {
            Diagnostics.record("Connection", "${s.serverUri} -> $uri")
            settings.setServer(same.name, uri, same.accessToken, same.clientIdentifier)
        }
    }

    private var serversCache: Pair<Long, List<Triple<app.flixgoplxy.data.PlexResource, String, PlexClient.Server>>>? = null
    private val serversLock = kotlinx.coroutines.sync.Mutex()
    private var serversLoad: kotlinx.coroutines.Deferred<List<Triple<app.flixgoplxy.data.PlexResource, String, PlexClient.Server>>>? = null

    /** Per server, the Plex search that answered there last time; asked alone next time. */
    private val searchModes = java.util.concurrent.ConcurrentHashMap<String, SearchResults.Mode>()

    /**
     * Every server on the account that answers, as (server, name, address), the selected one
     * first. Kept for 10 minutes so searching again doesn't reconnect to each one; callers
     * arriving while it's being worked out share the one lookup.
     */
    private suspend fun reachableServers(): List<Triple<app.flixgoplxy.data.PlexResource, String, PlexClient.Server>> {
        serversCache?.let { (at, list) -> if (System.currentTimeMillis() - at < 10 * 60_000) return list }
        val load = serversLock.withLock {
            serversLoad?.takeIf { it.isActive } ?: appScope.async { findServers() }.also { serversLoad = it }
        }
        return load.await()
    }

    private suspend fun findServers(): List<Triple<app.flixgoplxy.data.PlexResource, String, PlexClient.Server>> {
        val s = settings.current()
        val token = s.userToken ?: return emptyList()
        // Jellyfin and Emby: just the one server (there's no account listing others).
        if (s.isJellyfin) return emptyList()
        val resources = runCatching { plex.servers(s.clientId, token) }.getOrDefault(emptyList())
        val list = kotlinx.coroutines.coroutineScope {
            resources.map { res ->
                async {
                    val tok = res.accessToken ?: return@async null
                    val uri = if (res.clientIdentifier == s.serverId && !s.serverUri.isNullOrBlank()) s.serverUri
                        else runCatching { plex.pickConnection(s.clientId, res) }.getOrNull()
                    uri?.let { Triple(res, res.name, PlexClient.Server(it, tok, s.clientId, res.clientIdentifier)) }
                }
            }.awaitAll().filterNotNull()
        }.sortedBy { it.first.clientIdentifier != s.serverId }
        if (list.isNotEmpty()) serversCache = System.currentTimeMillis() to list
        return list
    }

    /** Where a screen's saved answer is kept: per server and per user, so they never mix. */
    suspend fun savedKey(name: String): String {
        val s = settings.current()
        return "${s.serverId ?: s.serverUri}|${s.userToken?.hashCode()}|$name"
    }

    /** Forgets saved lists and artwork: on sign-out and when switching user. */
    fun clearSaved() {
        app.flixgoplxy.data.SavedLists.clear()
        runCatching { imageLoader.memoryCache?.clear() }
        runCatching { imageLoader.diskCache?.clear() }
    }

    /** Starts finding the account's servers, so the first search doesn't wait for it. */
    fun warmUpSearch() {
        appScope.launch { runCatching { reachableServers() } }
    }

    /**
     * Searches every server on the account at once, giving the results so far each time a
     * server answers: the selected server straight away, the others as they're found. Servers
     * still searching are listed with loading set. Results from servers other than the
     * selected one carry full artwork addresses; open them with [openOn].
     */
    fun searchAll(query: String): Flow<List<SearchResults.ServerHits>> = channelFlow {
        val s = settings.current()
        val currentId = s.serverId ?: ""
        val hits = LinkedHashMap<String, SearchResults.ServerHits>()
        val lock = kotlinx.coroutines.sync.Mutex()
        suspend fun put(h: SearchResults.ServerHits) = lock.withLock {
            hits[h.id] = h
            send(hits.values.toList())
        }
        suspend fun searchOn(id: String, name: String, srv: PlexClient.Server, current: Boolean) {
            try {
                val answer = plex.search(srv, query, searchModes[id])
                answer.mode?.let { searchModes[id] = it }
                put(SearchResults.ServerHits(id, name, srv, current,
                    if (current) answer.items else answer.items.map { SearchResults.withServerArt(it, srv) }))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Diagnostics.record("Search $name", e.message ?: e.javaClass.simpleName)
                put(SearchResults.ServerHits(id, name, srv, current, emptyList(), e.message ?: "error"))
            }
        }
        fun start(id: String, name: String, srv: PlexClient.Server, current: Boolean) {
            hits[id] = SearchResults.ServerHits(id, name, srv, current, emptyList(), loading = true)
            launch { searchOn(id, name, srv, current) }
        }
        val current = server()
        if (current != null) start(currentId, s.serverName ?: "", current, true)
        val others = reachableServers().filter { current == null || it.first.clientIdentifier != currentId }
        if (current == null && others.isEmpty()) error("No server")
        lock.withLock {
            for ((res, name, srv) in others) start(res.clientIdentifier, name, srv, false)
            send(hits.values.toList())
        }
    }

    /** Makes [hits]' server the selected one (if it isn't already), so its titles open there. */
    suspend fun openOn(hits: SearchResults.ServerHits) {
        val srv = hits.server ?: return
        if (hits.current) return
        settings.setServer(hits.name, srv.uri, srv.token, hits.id)
    }

    override fun onCreate() {
        super.onCreate()
        app.flixgoplxy.ui.theme.Flix.lowEnd = isLowEndDevice()
        appScope.launch { refreshConnection() }
        watchNetwork()
        plex.attachArtCache(java.io.File(filesDir, "online-artwork.json"))
        plex.attachConnectionStore(java.io.File(filesDir, "custom-connections.json"))
        appScope.launch { app.flixgoplxy.data.SavedLists.attach(java.io.File(cacheDir, "lists")) }
        // Store builds are updated by the store.
        if (!isStoreBuild) updates.startPolling()
        appScope.launch {
            settings.flow.collect { s ->
                if (s.userToken != userToken) {
                    _account.value = null
                    s.userToken?.takeIf { !s.isJellyfin }?.let { tok ->
                        launch { _account.value = runCatching { plex.account(s.clientId, tok) }.getOrNull() }
                    }
                }
                userToken = s.userToken
                useLocal = s.localStreaming
                if (s.serverUri != _serverState.value?.uri) app.flixgoplxy.data.MetadataCache.clear()
                _serverState.value = if (!s.serverUri.isNullOrBlank() && !s.serverToken.isNullOrBlank())
                    PlexClient.Server(s.serverUri!!, s.serverToken!!, s.clientId, s.serverId ?: "", s.serverKind ?: PlexClient.KIND_PLEX, s.serverUserId ?: "") else null
            }
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient {
                // Same connection setup as the rest of the app, plus the Plex headers some
                // servers expect on image requests.
                // A picture that takes longer than this is given up on, so the next source
                // (the original, or online artwork) gets its turn.
                http.newBuilder().readTimeout(10, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS).addInterceptor { chain ->
                    val req = chain.request()
                    val server = _serverState.value
                    val sameHost = server != null && (req.url.host == server.uri.toHttpUrlOrNull()?.host ||
                        req.url.host == localFor(server)?.host)
                    chain.proceed(
                        if (sameHost) req.newBuilder().apply {
                            plex.plexHeaders(server!!.clientId, server.token).forEach { (k, v) -> header(k, v) }
                            header("Accept", "image/webp,image/*,*/*")
                        }.build() else req
                    )
                }.build()
            }
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(if (isLowEndDevice()) 0.15 else 0.2).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(256L * 1024 * 1024).build() }
            .respectCacheHeaders(false)
            // Slower devices: no fade-in, and posters in 16-bit colour (half the memory, faster to draw).
            .crossfade(!isLowEndDevice())
            .allowRgb565(isLowEndDevice())
            .build()

    /** Under about 1.8 GB of memory, or Android's own low-memory flag: see [app.flixgoplxy.ui.theme.Flix.lowEnd]. */
    fun isLowEndDevice(): Boolean = runCatching {
        val am = getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        am.isLowRamDevice || info.totalMem < 1_800L * 1024 * 1024
    }.getOrDefault(false)

    /**
     * Signs in to a Jellyfin or Emby server ([kind]) with a user name and password, and makes it
     * the selected server. Returns the server's name.
     */
    suspend fun signInJellyfin(kind: String, address: String, user: String, password: String): String {
        val s = settings.current()
        val base = plex.jf.base(address)
        val info = plex.jf.publicInfo(base)
        val auth = plex.jf.signIn(base, s.clientId, BuildConfig.VERSION_NAME, android.os.Build.MODEL ?: "Android", user, password)
        if (auth.accessToken.isBlank()) throw java.io.IOException("The server didn't accept the sign-in")
        clearSaved()
        settings.setUserToken(auth.accessToken)
        settings.setServer(info.serverName.ifBlank { base }, base, auth.accessToken, auth.serverId.ifBlank { info.id }, kind, auth.user.id)
        return info.serverName.ifBlank { base }
    }

    /** (server id, its local-network address), found on start; see [streamServer]. */
    @Volatile var localAddress: Pair<String, String>? = null

    /**
     * Where videos stream from: the server's local-network address when it has one and
     * "Use your local network" is on; otherwise the same as [server].
     */
    suspend fun streamServer(): PlexClient.Server? {
        val srv = server() ?: return null
        val local = localAddress?.takeIf { it.first == srv.id && it.second != srv.uri }?.second ?: return srv
        return if (settings.current().localStreaming) srv.copy(uri = local) else srv
    }

    suspend fun server(): PlexClient.Server? {
        val s = settings.current()
        val uri = s.serverUri ?: return null
        val token = s.serverToken ?: return null
        return PlexClient.Server(uri, token, s.clientId, s.serverId ?: "", s.serverKind ?: PlexClient.KIND_PLEX, s.serverUserId ?: "")
    }
}
