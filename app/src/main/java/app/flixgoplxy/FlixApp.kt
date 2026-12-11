package app.flixgoplxy

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.data.SettingsStore
import app.flixgoplxy.download.DownloadRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class FlixApp : Application() {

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

    /** Disk cache for streamed media (seek-back without re-downloading). */
    val mediaCache: SimpleCache by lazy {
        SimpleCache(
            File(cacheDir, "media"),
            LeastRecentlyUsedCacheEvictor(2L * 1024 * 1024 * 1024),
            StandaloneDatabaseProvider(this),
        )
    }

    suspend fun server(): PlexClient.Server? {
        val s = settings.current()
        val uri = s.serverUri ?: return null
        val token = s.serverToken ?: return null
        return PlexClient.Server(uri, token, s.clientId)
    }
}
