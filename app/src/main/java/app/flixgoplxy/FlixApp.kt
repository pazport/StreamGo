package app.flixgoplxy

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.data.SettingsStore
import app.flixgoplxy.download.DownloadRepository
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.flow.MutableStateFlow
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
            .build()
    }

    val plex by lazy { PlexClient(http) }
    val settings by lazy { SettingsStore(this) }
    val downloads by lazy { DownloadRepository(this) }
    val updates by lazy { app.flixgoplxy.update.UpdateManager(this) }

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
        if (s.serverUri.isNullOrBlank()) return
        val servers = runCatching { plex.servers(s.clientId, token) }.getOrNull() ?: return
        val same = servers.firstOrNull { it.clientIdentifier == s.serverId } ?: return
        val uri = runCatching { plex.pickConnection(s.clientId, same) }.getOrNull() ?: return
        if (uri != s.serverUri && same.accessToken != null) {
            Diagnostics.record("Connection", "${s.serverUri} -> $uri")
            settings.setServer(same.name, uri, same.accessToken, same.clientIdentifier)
        }
    }

    override fun onCreate() {
        super.onCreate()
        appScope.launch { refreshConnection() }
        plex.attachArtCache(java.io.File(filesDir, "online-artwork.json"))
        updates.startPolling()
        appScope.launch {
            settings.flow.collect { s ->
                if (s.userToken != userToken) {
                    _account.value = null
                    s.userToken?.let { tok ->
                        launch { _account.value = runCatching { plex.account(s.clientId, tok) }.getOrNull() }
                    }
                }
                userToken = s.userToken
                if (s.serverUri != _serverState.value?.uri) app.flixgoplxy.data.MetadataCache.clear()
                _serverState.value = if (!s.serverUri.isNullOrBlank() && !s.serverToken.isNullOrBlank())
                    PlexClient.Server(s.serverUri!!, s.serverToken!!, s.clientId) else null
            }
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient {
                // Same connection setup as the rest of the app, plus the Plex headers some
                // servers expect on image requests.
                http.newBuilder().addInterceptor { chain ->
                    val req = chain.request()
                    val server = _serverState.value
                    val sameHost = server != null && req.url.host == server.uri.toHttpUrlOrNull()?.host
                    chain.proceed(
                        if (sameHost) req.newBuilder().apply {
                            plex.plexHeaders(server!!.clientId, server.token).forEach { (k, v) -> header(k, v) }
                            header("Accept", "image/webp,image/*,*/*")
                        }.build() else req
                    )
                }.build()
            }
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.2).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(256L * 1024 * 1024).build() }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()

    suspend fun server(): PlexClient.Server? {
        val s = settings.current()
        val uri = s.serverUri ?: return null
        val token = s.serverToken ?: return null
        return PlexClient.Server(uri, token, s.clientId)
    }
}
