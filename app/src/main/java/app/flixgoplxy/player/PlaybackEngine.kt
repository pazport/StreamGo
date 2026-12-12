package app.flixgoplxy.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.flixgoplxy.data.AppSettings
import okhttp3.OkHttpClient

/**
 * Builds an ExoPlayer that:
 *  - keeps [AppSettings.bufferAheadSeconds] (120 s by default) of media loaded ahead of the playhead,
 *  - fetches over [AppSettings.connections] parallel HTTP connections,
 *  - writes everything it downloads to a disk cache, so seeking back is instant
 *    (and [DiskReadAhead] fills that cache ahead of the playhead),
 *  - passes Dolby/DTS audio through to the output when it supports them ([AudioOutput]).
 */
@OptIn(UnstableApi::class)
object PlaybackEngine {

    fun loadControl(settings: AppSettings): LoadControl {
        val aheadMs = settings.bufferAheadSeconds * 1000
        // The buffer lives in RAM. A 120 s buffer of a high-bitrate 4K file can exceed a
        // gigabyte, so cap it by bytes: the cap wins over the time target when they conflict.
        val heapCap = (Runtime.getRuntime().maxMemory() * 0.6).toLong()
        val bytesCap = minOf(settings.maxBufferMb.toLong() * 1024 * 1024, heapCap).toInt()
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ aheadMs,
                /* maxBufferMs = */ aheadMs + 15_000,
                /* bufferForPlaybackMs = */ 2_500,
                /* bufferForPlaybackAfterRebufferMs = */ 5_000,
            )
            .setTargetBufferBytes(bytesCap)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }

    fun dataSourceFactory(
        context: Context,
        http: OkHttpClient,
        cache: SimpleCache,
        settings: AppSettings,
        headers: Map<String, String>,
    ): CacheDataSource.Factory {
        val network = ParallelHttpDataSource.Factory(http, { settings.connections }, headers)
        val upstream = DefaultDataSource.Factory(context, network) // handles file:// for downloads too
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun build(
        context: Context,
        settings: AppSettings,
        dataSources: DataSource.Factory,
    ): ExoPlayer =
        ExoPlayer.Builder(context, AudioOutput.renderersFactory(context, settings.audioPassthrough))
            .setLoadControl(loadControl(settings))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSources))
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(30_000)
            .build()
}
