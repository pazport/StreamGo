package app.flixgoplxy.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import app.flixgoplxy.data.AppSettings
import app.flixgoplxy.data.Diagnostics
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.flixgoplxy.FlixApp
import app.flixgoplxy.data.MediaInfo
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.PlexClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_RATING_KEY = "ratingKey"
        private const val EXTRA_LOCAL_FILE = "localFile"
        private const val EXTRA_FROM_START = "fromStart"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_POSITION = "positionMs"
        private const val EXTRA_REASON = "reason"

        fun intent(context: Context, ratingKey: String, fromStart: Boolean = false, localFile: File? = null) =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_RATING_KEY, ratingKey)
                .putExtra(EXTRA_FROM_START, fromStart)
                .putExtra(EXTRA_LOCAL_FILE, localFile?.absolutePath)

        /** Start straight in [mode] at [positionMs], e.g. when mpv hands a file back. */
        fun withMode(intent: Intent, mode: PlaybackMode, positionMs: Long, reason: String): Intent =
            intent.putExtra(EXTRA_MODE, mode.name).putExtra(EXTRA_POSITION, positionMs).putExtra(EXTRA_REASON, reason)
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var stats: TextView
    private lateinit var topBar: android.widget.LinearLayout
    private lateinit var titleView: TextView
    private var item: Metadata? = null
    private var server: PlexClient.Server? = null
    private var tickerJob: Job? = null
    private var settings: AppSettings? = null
    private var sources: androidx.media3.datasource.cache.CacheDataSource.Factory? = null
    private var mode = PlaybackMode.DIRECT
    private var readAhead: DiskReadAhead? = null
    private var fallbackNote: String? = null
    private var audioTarget = "aac"
    @Volatile private var audioDecoder: String? = null
    private var handedToMpv = false
    @Volatile private var videoDecoder: String? = null
    private val stall = StallDetector()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        playerView = PlayerView(this).apply {
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            keepScreenOn = true
        }
        stats = TextView(this).apply {
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 12f
            setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt())
            setPadding(24, 24, 24, 24)
        }
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val back = android.widget.ImageButton(this).apply {
            setImageResource(app.flixgoplxy.R.drawable.ic_arrow_back)
            setBackgroundResource(app.flixgoplxy.R.drawable.bg_round_button)
            contentDescription = "Back"
            isFocusable = true
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { finish() }
        }
        titleView = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 18f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt())
            setPadding(dp(14), 0, 0, 0)
        }
        topBar = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(back, android.widget.LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(titleView, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val root = FrameLayout(this).apply {
            addView(playerView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(stats, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END
            ))
            // Leave room on the right for the buffer stats.
            addView(topBar, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START
            ).apply { rightMargin = dp(260) })
        }
        setContentView(root)
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            stats.visibility = v
            topBar.visibility = v
        })

        lifecycleScope.launch { start() }
    }

    private suspend fun start() {
        val app = application as FlixApp
        val settings = app.settings.current()
        this.settings = settings
        val ratingKey = intent.getStringExtra(EXTRA_RATING_KEY) ?: return finish()
        val localFile = intent.getStringExtra(EXTRA_LOCAL_FILE)?.let(::File)?.takeIf { it.exists() }
        val fromStart = intent.getBooleanExtra(EXTRA_FROM_START, false)

        val srv = app.server()
        server = srv
        val meta = (if (srv != null) runCatching { app.plex.metadata(srv, ratingKey) }.getOrNull() else null)
            ?.let { AudioChoice.apply(app, srv, it) }
        item = meta
        titleView.text = when {
            meta == null -> ""
            meta.type == "episode" -> "${meta.grandparentTitle ?: ""} · S${meta.parentIndex ?: 0} E${meta.index ?: 0} · ${meta.title}"
            else -> meta.title
        }

        val headers = srv?.let { app.plex.plexHeaders(it.clientId, it.token) } ?: emptyMap()
        val sources = PlaybackEngine.dataSourceFactory(this, app.http, app.mediaCache, settings, headers)
        this.sources = sources
        val p = PlaybackEngine.build(this, settings, sources)
        player = p
        playerView.player = p
        audioTarget = AudioOutput.conversionTarget(this, settings.audioPassthrough)

        val forcedMode = intent.getStringExtra(EXTRA_MODE)?.let { n -> PlaybackMode.entries.firstOrNull { it.name == n } }
        val resumeMs = when {
            forcedMode != null -> intent.getLongExtra(EXTRA_POSITION, 0L)
            fromStart -> 0L
            else -> meta?.viewOffset ?: 0L
        }
        val mediaItem = when {
            localFile != null -> MediaItem.fromUri(android.net.Uri.fromFile(localFile))
            srv == null || meta == null -> {
                stats.text = "Can't reach the server."
                return
            }
            else -> {
                mode = forcedMode ?: if (settings.maxBitrateKbps > 0) PlaybackMode.USER_QUALITY else PlaybackMode.DIRECT
                if (forcedMode != null) fallbackNote = "${forcedMode.label} (${intent.getStringExtra(EXTRA_REASON) ?: ""})"
                if (mode == PlaybackMode.DIRECT && meta.media.firstOrNull()?.parts?.firstOrNull() == null) {
                    stats.text = "No playable file."; return
                }
                mediaItemFor(mode, srv, meta)
            }
        }
        if (localFile == null && mode == PlaybackMode.DIRECT) startReadAhead(resumeMs)

        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    report("stopped")
                    finish()
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) = report(if (isPlaying) "playing" else "paused")
            override fun onTracksChanged(tracks: Tracks) {
                pickAudioTrack(tracks)
                val next = Fallback.fromTracks(mode, tracks) ?: return
                playerView.post {
                    // Video this device can't decode: mpv first, then the server.
                    if (next.first == PlaybackMode.CONVERT_ALL && tryMpv(next.second)) return@post
                    fallBack(next)
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                val next = Fallback.fromError(mode, error)
                if (next != null && mode == PlaybackMode.DIRECT && next.first == PlaybackMode.CONVERT_ALL && tryMpv(next.second)) return
                if (next != null && settings.autoFallback && localFile == null) {
                    switchTo(next.first, next.second)
                    return
                }
                stats.visibility = android.view.View.VISIBLE
                stats.text = "Playback error: ${error.errorCodeName}\n${error.cause?.message ?: ""}"
            }
        })
        p.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
                audioDecoder = null
            }
            override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                videoDecoder = decoderName
            }
            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                audioDecoder = decoderName
            }
        })
        p.setMediaItem(mediaItem, resumeMs)
        p.prepare()
        p.playWhenReady = true

        tickerJob = lifecycleScope.launch {
            var n = 0
            while (isActive) {
                readAhead?.onPlayhead(p.currentPosition)
                checkStall(p)
                updateStats(settings.bufferAheadSeconds, settings.connections)
                if (++n % 10 == 0 && p.isPlaying) report("playing")
                delay(1000)
            }
        }
    }

    private fun mediaItemFor(mode: PlaybackMode, srv: PlexClient.Server, meta: Metadata): MediaItem {
        val plex = (application as FlixApp).plex
        val s = settings ?: return MediaItem.EMPTY
        fun hls(url: String) = MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build()
        return when (mode) {
            PlaybackMode.DIRECT -> {
                val part = meta.media.first().parts.first()
                MediaItem.Builder()
                    .setUri(plex.directUrl(srv, part))
                    .setCustomCacheKey(cacheKey(part.id))
                    .build()
            }
            // Keep the 4K/HDR video exactly as it is; only the audio is converted.
            PlaybackMode.CONVERT_AUDIO -> hls(plex.transcodeUrl(srv, meta, maxKbps = 200_000, offsetMs = 0,
                copyVideo = true, copyAudio = false, audioCodec = audioTarget))
            // This device can't decode the video: ask for 1080p, which every device can.
            PlaybackMode.CONVERT_ALL -> hls(plex.transcodeUrl(srv, meta,
                maxKbps = if (s.maxBitrateKbps > 0) s.maxBitrateKbps else 20_000, offsetMs = 0,
                copyVideo = false, copyAudio = false, maxResolution = "1920x1080", audioCodec = audioTarget))
            PlaybackMode.USER_QUALITY -> hls(plex.transcodeUrl(srv, meta, s.maxBitrateKbps, 0, audioCodec = audioTarget))
        }
    }

    private var audioPicked = false

    /**
     * Plays the audio track picked on the details page. Only the original file has several;
     * a server-converted stream already carries the picked one.
     */
    private fun pickAudioTrack(tracks: Tracks) {
        if (audioPicked) return
        val p = player ?: return
        val meta = item ?: return
        val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (groups.isEmpty()) return
        audioPicked = true
        if (groups.size < 2) return
        val streams = MediaInfo.audioStreams(meta)
        val chosen = MediaInfo.chosenAudio(meta) ?: return
        val ord = MediaInfo.audioOrdinal(meta, chosen)
        fun lang(g: Tracks.Group) = MediaInfo.iso3(g.getTrackFormat(0).language)
        val wantLang = MediaInfo.iso3(chosen.languageCode ?: chosen.languageTag)
        val group = groups.getOrNull(ord)?.takeIf { groups.size == streams.size && (wantLang == null || lang(it) == null || lang(it) == wantLang) }
            ?: groups.firstOrNull { wantLang != null && lang(it) == wantLang }
            ?: return
        if (group.isSelected) return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
            .build()
    }

    private fun cacheKey(partId: Long) = "plex-part-$partId"

    /** Starts filling the disk cache ahead of the playhead, for direct play. */
    private fun startReadAhead(positionMs: Long) {
        val s = settings ?: return
        val srv = server ?: return
        val meta = item ?: return
        val src = sources ?: return
        if (!s.diskBuffer) return
        val media = meta.media.firstOrNull() ?: return
        val part = media.parts.firstOrNull() ?: return
        val size = part.size ?: return
        val duration = media.duration ?: meta.duration ?: return
        val app = application as FlixApp
        // The cache holds 2 GB; leave room for what's behind the playhead and for low storage.
        val free = File(cacheDir, "media").let { if (it.exists()) it.usableSpace else cacheDir.usableSpace }
        val maxBytes = minOf(1_536L * 1024 * 1024, free / 2)
        readAhead = DiskReadAhead(
            cache = app.mediaCache,
            sourceFactory = src,
            uri = android.net.Uri.parse(app.plex.directUrl(srv, part)),
            key = cacheKey(part.id),
            fileSize = size,
            durationMs = duration,
            aheadSeconds = s.bufferAheadSeconds,
            maxBytes = maxBytes,
        ).also {
            it.playheadMs = positionMs
            it.start(lifecycleScope)
        }
    }

    /**
     * Playback that should be running but isn't (plenty buffered, picture not moving) gets
     * handed on: to mpv if allowed, else to the server converting everything.
     */
    private fun checkStall(p: ExoPlayer) {
        val why = stall.update(
            wantsToPlay = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE,
            isPlaying = p.isPlaying,
            positionMs = p.currentPosition,
            bufferedAheadMs = p.bufferedPosition - p.currentPosition,
        ) ?: return
        val reason = "$why; video decoder ${videoDecoder ?: "never started"}"
        Diagnostics.record("Playback stalled", reason)
        // The codec has a decoder here (it was picked); it just didn't keep up, so mpv uses the
        // hardware one directly.
        if (tryMpv(reason, direct = true)) return
        val s = settings ?: return
        if (s.autoFallback && intent.getStringExtra(EXTRA_LOCAL_FILE) == null && mode.ordinal < PlaybackMode.CONVERT_ALL.ordinal) {
            stall.reset()
            switchTo(PlaybackMode.CONVERT_ALL, reason)
        }
    }

    private fun fallBack(next: Pair<PlaybackMode, String>) {
        val s = settings ?: return
        if (s.autoFallback && intent.getStringExtra(EXTRA_LOCAL_FILE) == null) switchTo(next.first, next.second)
    }

    /**
     * Hands the file to mpv at the current position when the setting allows it and this is
     * still the original file. Returns false when mpv isn't an option.
     */
    private fun tryMpv(reason: String, direct: Boolean = false): Boolean {
        val s = settings ?: return false
        if (!s.useMpv || !MpvConfig.isSupported() || mode != PlaybackMode.DIRECT || isFinishing) return false
        val ratingKey = intent.getStringExtra(EXTRA_RATING_KEY) ?: return false
        val p = player ?: return false
        val localFile = intent.getStringExtra(EXTRA_LOCAL_FILE)?.let(::File)
        val video = p.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.takeIf { it.length > 0 }?.getTrackFormat(0)
        val dolbyVision = video?.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION
        val pos = p.currentPosition.takeIf { it > 0 }
            ?: if (intent.getBooleanExtra(EXTRA_FROM_START, false)) 0L else item?.viewOffset ?: 0L
        Diagnostics.record("Playback in mpv", reason)
        p.stop()
        startActivity(MpvPlayerActivity.intent(this, ratingKey, pos, reason, localFile, dolbyVision, direct))
        handedToMpv = true
        finish()
        return true
    }

    /** Moves to server conversion, carrying on from the same position. */
    private fun switchTo(next: PlaybackMode, reason: String) {
        val p = player ?: return
        val srv = server ?: return
        val meta = item ?: return
        if (next == mode || next.ordinal < mode.ordinal) return
        mode = next
        fallbackNote = "${next.label} ($reason)"
        Diagnostics.record("Playback fallback", fallbackNote!!)
        readAhead?.stop()
        readAhead = null
        val pos = p.currentPosition
        videoDecoder = null
        p.setMediaItem(mediaItemFor(next, srv, meta), pos)
        p.prepare()
        p.playWhenReady = true
    }

    private fun updateStats(targetS: Int, connections: Int) {
        val p = player ?: return
        val memS = ((p.bufferedPosition - p.currentPosition).coerceAtLeast(0)) / 1000
        val diskS = readAhead?.secondsOnDisk()
        val ahead = if (diskS != null) "${maxOf(memS, diskS)}s / ${targetS}s  (memory ${memS}s · disk ${diskS}s)"
        else "${memS}s / ${targetS}s"
        val format = p.videoFormat
        val res = format?.let { "${it.width}×${it.height}" } ?: "—"
        // The file's own video format: the renderer reports Dolby Vision as its base layer.
        val trackFormat = p.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
            ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let(g::getTrackFormat) }
        val kbps = (format?.bitrate?.takeIf { it > 0 }?.let { " · ${it / 1000} kbps" } ?: "") +
            (DolbyVision.describe(trackFormat)?.let { "\n$it" } ?: "")
        val audio = p.audioFormat?.let { f ->
            val how = when {
                audioDecoder?.contains("ffmpeg", ignoreCase = true) == true -> "decoded (FFmpeg)"
                audioDecoder != null -> "decoded"
                p.isPlaying -> "passthrough"
                else -> "waiting"
            }
            "\nAudio: ${AudioOutput.describe(f)} · $how"
        } ?: ""
        val how = fallbackNote ?: mode.label
        val state = when {
            p.isPlaying -> "Playing"
            p.playbackState == Player.STATE_BUFFERING -> "Buffering"
            p.playbackState == Player.STATE_READY && p.playWhenReady -> "Ready, not moving (suppressed: ${p.playbackSuppressionReason})"
            p.playbackState == Player.STATE_READY -> "Paused"
            p.playbackState == Player.STATE_ENDED -> "Ended"
            else -> "Idle"
        }
        val counters = p.videoDecoderCounters
        val frames = counters?.let { " · frames ${it.renderedOutputBufferCount} shown, ${it.droppedBufferCount} dropped" } ?: ""
        val decoder = videoDecoder?.let { "\nVideo decoder: $it (${if (VideoDecoders.isSoftware(it)) "software" else "hardware"})" } ?: "\nVideo decoder: not started"
        stats.text = "Buffered ahead: $ahead\nConnections: $connections\n$res$kbps$audio$decoder\n$state$frames\n$how"
    }

    private fun report(state: String) {
        val p = player ?: return
        val srv = server ?: return
        val meta = item ?: return
        val pos = p.currentPosition
        val dur = p.duration.takeIf { it > 0 } ?: meta.duration ?: 0
        val app = application as FlixApp
        app.appScope.launch { app.plex.reportTimeline(srv, meta, state, pos, dur) }
    }

    override fun onStart() {
        super.onStart()
        (application as FlixApp).updates.playbackActive = true
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
        (application as FlixApp).updates.playbackActive = false
    }

    override fun onDestroy() {
        // mpv carries on with the same session, so don't tell the server playback stopped.
        if (!handedToMpv) report("stopped")
        tickerJob?.cancel()
        readAhead?.stop()
        player?.release()
        player = null
        super.onDestroy()
    }
}
