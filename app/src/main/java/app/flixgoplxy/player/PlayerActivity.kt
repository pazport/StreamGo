package app.flixgoplxy.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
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
import app.flixgoplxy.ui.theme.Flix
import app.flixgoplxy.ui.theme.Themes
import app.flixgoplxy.data.MediaInfo
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.PlexClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity(), ControlsHost {

    companion object {
        private const val EXTRA_RATING_KEY = "ratingKey"
        private const val EXTRA_LOCAL_FILE = "localFile"
        private const val EXTRA_FROM_START = "fromStart"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_POSITION = "positionMs"
        private const val EXTRA_REASON = "reason"
        private const val EXTRA_KBPS = "kbps"

        fun intent(context: Context, ratingKey: String, fromStart: Boolean = false, localFile: File? = null) =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_RATING_KEY, ratingKey)
                .putExtra(EXTRA_FROM_START, fromStart)
                .putExtra(EXTRA_LOCAL_FILE, localFile?.absolutePath)

        /** Start straight in [mode] at [positionMs], e.g. when mpv hands a file back. */
        fun withMode(intent: Intent, mode: PlaybackMode, positionMs: Long, reason: String): Intent =
            intent.putExtra(EXTRA_MODE, mode.name).putExtra(EXTRA_POSITION, positionMs).putExtra(EXTRA_REASON, reason)

        /** Start at [positionMs] with the server converting to [kbps] (0: the original file). */
        fun withQuality(intent: Intent, kbps: Int, positionMs: Long): Intent =
            intent.putExtra(EXTRA_KBPS, kbps).putExtra(EXTRA_POSITION, positionMs)
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var stats: TextView
    private val controls = ControlsState()
    private var around = app.flixgoplxy.data.Episodes.Around(null, null)
    /** This session's quality: 0 plays the original file. */
    private var sessionKbps = 0
    private var subtitlePicked = false
    private var uiJob: Job? = null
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
    /** The first picture has been shown; until then the loading circle counts up to the start. */
    private var started = false
    /** How far ahead the disk read-ahead has the file (direct play). */
    private var diskAheadMs = 0L
    @Volatile private var videoDecoder: String? = null
    private val stall = StallDetector()
    private val rebuffers = RebufferWatch()
    /** The video is above 1080p and this device has no hardware decoder for it. */
    private var tooBig = false
    /** Where to start the disk buffer from once the first frame shows; null when not waiting. */
    private var readAheadFrom: Long? = null

    /** The other player app this video was handed to (Settings > Video player), while it plays. */
    private var external: ExternalPlayers.App? = null
    private val externalResult = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        onExternalResult(r.data?.extras)
    }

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
        stats.visibility = android.view.View.GONE
        playerView.useController = false
        val overlay = androidx.compose.ui.platform.ComposeView(this).apply {
            setContent { PlayerControls(controls, this@PlayerActivity) }
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            addView(playerView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(stats, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END
            ).apply { topMargin = (72 * resources.displayMetrics.density).toInt() })
        }
        setContentView(root)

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
        localStream = app.streamServer()?.takeIf { srv != null && it.uri != srv.uri }
        val meta = (if (srv != null) runCatching { app.plex.metadata(srv, ratingKey) }.getOrNull() else null)
            ?.let { AudioChoice.apply(app, srv, it) }
        item = meta
        Flix.palette = Themes.byId(settings.theme)
        PlayerMenus.titles(meta).let { (t, sub) -> controls.title = t; controls.subtitle = sub }
        // A quality picked in the player wins; otherwise "Always play the original file" beats the quality setting.
        sessionKbps = when {
            intent.hasExtra(EXTRA_KBPS) -> intent.getIntExtra(EXTRA_KBPS, 0)
            settings.forceOriginal -> 0
            else -> settings.maxBitrateKbps
        }
        controls.qualityKbps = sessionKbps
        controls.qualityLabel = PlayerChoices.qualityLabel(sessionKbps)
        controls.autoPlay = app.settings.autoPlayNext()
        refreshLabels()
        // Settings > Video player: another player for this video, when this is a fresh start.
        if (localFile == null && srv != null && meta != null && !intent.hasExtra(EXTRA_MODE) && !intent.hasExtra(EXTRA_KBPS)) {
            val startMs = if (fromStart) 0L else meta.viewOffset ?: 0L
            if (handToChosenPlayer(app, settings, srv, meta, ratingKey, startMs)) return
        }
        lifecycleScope.launch {
            around = PlayerMenus.around(app, srv, meta)
            controls.hasPrevious = around.previous != null
            controls.hasNext = around.next != null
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
            forcedMode != null || intent.hasExtra(EXTRA_KBPS) -> intent.getLongExtra(EXTRA_POSITION, 0L)
            fromStart -> 0L
            else -> meta?.viewOffset ?: 0L
        }
        val mediaItem = when {
            localFile != null -> MediaItem.fromUri(android.net.Uri.fromFile(localFile))
            srv == null || meta == null -> {
                stats.text = "Can't reach the server."
                controls.loadingPercent = null
                return
            }
            else -> {
                mode = forcedMode ?: if (sessionKbps > 0) PlaybackMode.USER_QUALITY else PlaybackMode.DIRECT
                if (forcedMode != null) fallbackNote = "${forcedMode.label} (${intent.getStringExtra(EXTRA_REASON) ?: ""})"
                if (mode == PlaybackMode.DIRECT && meta.media.firstOrNull()?.parts?.firstOrNull() == null) {
                    stats.text = "No playable file."; controls.loadingPercent = null; return
                }
                mediaItemFor(mode, srv, meta)
            }
        }
        // The disk buffer starts once the picture is up: before that, every connection goes to
        // getting the first seconds, so playback starts sooner on slow Wi-Fi.
        if (localFile == null && mode == PlaybackMode.DIRECT) readAheadFrom = resumeMs

        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    report("stopped")
                    onEnded()
                }
            }
            override fun onRenderedFirstFrame() {
                started = true
                readAheadFrom?.let { readAheadFrom = null; if (mode == PlaybackMode.DIRECT && readAhead == null) startReadAhead(p.currentPosition) }
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                // Loading after a skip is expected: it doesn't count as the connection falling behind.
                if (reason == Player.DISCONTINUITY_REASON_SEEK) rebuffers.reset()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) started = true
                controls.playing = isPlaying
                report(if (isPlaying) "playing" else "paused")
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // Paused: the controls come up and stay. (Waiting for data doesn't count.)
                controls.paused = !playWhenReady
                if (!playWhenReady) controls.show()
            }
            override fun onTracksChanged(tracks: Tracks) {
                pickAudioTrack(tracks)
                pickSubtitleTrack(tracks)
                val next = Fallback.fromTracks(mode, tracks) ?: return
                playerView.post {
                    // Video this device can't decode: mpv first, then the server.
                    if (next.first == PlaybackMode.CONVERT_ALL && tryMpv(next.second)) return@post
                    fallBack(next)
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                // The local address didn't work (e.g. away from home): the usual one, same mode.
                if (localStream != null && error.errorCode in 2000..2999) {
                    localStream = null
                    (application as FlixApp).localAddress = null
                    val srv = server
                    val meta = item
                    if (srv != null && meta != null) {
                        val pos = p.currentPosition
                        p.setMediaItem(mediaItemFor(mode, srv, meta), pos)
                        p.prepare()
                        return
                    }
                }
                val next = Fallback.fromError(mode, error)
                if (next != null && mode == PlaybackMode.DIRECT && next.first == PlaybackMode.CONVERT_ALL && tryMpv(next.second)) return
                if (next != null && fallBack(next)) return
                stats.visibility = android.view.View.VISIBLE
                stats.text = "Playback error: ${error.errorCodeName}\n${error.cause?.message ?: ""}"
            }
        })
        p.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
                if (settings?.matchFrameRate == true && format.frameRate > 0f) FrameRateMatch.apply(this@PlayerActivity, format.frameRate)
            }
            override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
                audioDecoder = null
            }
            override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                videoDecoder = decoderName
                // Video above 1080p on a software decoder can't keep up on a TV device: the
                // server's 1080p version plays smoothly instead.
                val v = p.videoFormat
                if (VideoDecoders.isSoftware(decoderName) && v != null && mode == PlaybackMode.DIRECT &&
                    !MpvConfig.worthTrying(hardwareDecoder = false, width = v.width, height = v.height)) {
                    val why = "no hardware decoder for ${v.width}x${v.height} here ($decoderName decodes on the processor)"
                    tooBig = true
                    playerView.post { if (mode == PlaybackMode.DIRECT) fallBack(PlaybackMode.CONVERT_ALL to why) }
                }
            }
            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                audioDecoder = decoderName
            }
        })
        p.setMediaItem(mediaItem, resumeMs)
        p.prepare()
        p.playWhenReady = true

        uiJob = lifecycleScope.launch {
            while (isActive) {
                controls.positionMs = p.currentPosition
                controls.durationMs = p.duration.takeIf { it > 0 } ?: meta?.duration ?: 0
                controls.bufferedMs = maxOf(p.bufferedPosition, p.currentPosition + diskAheadMs)
                controls.loadingPercent = loadingPercent(p)
                delay(250)
            }
        }
        tickerJob = lifecycleScope.launch {
            var n = 0
            while (isActive) {
                readAhead?.onPlayhead(p.currentPosition)
                checkStall(p)
                checkRebuffering(p)
                updateStats(settings.bufferAheadSeconds, settings.connections)
                updateNetAndDecision()
                if (++n % 10 == 0 && p.isPlaying) report("playing")
                delay(1000)
            }
        }
    }

    /** The server's local-network address, while streaming from it works (see FlixApp.streamServer). */
    private var localStream: PlexClient.Server? = null

    private fun mediaItemFor(mode: PlaybackMode, server: PlexClient.Server, meta: Metadata): MediaItem {
        val srv = localStream ?: server
        val plex = (application as FlixApp).plex
        val s = settings ?: return MediaItem.EMPTY
        val burn = MediaInfo.chosenSubtitle(meta) != null
        // "Keep original audio": the server copies the file's audio instead of converting it.
        val keep = if (s.keepAudio) MediaInfo.chosenAudio(meta)?.codec else null
        fun hls(url: String) = MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build()
        return when (mode) {
            PlaybackMode.DIRECT -> {
                val part = meta.media.first().parts.first()
                // Subtitles kept next to the file come in separately.
                val external = MediaInfo.chosenSubtitle(meta)?.takeIf { it.key != null }
                val subs = external?.let { sub ->
                    val mime = PlayerMenus.subtitleMime(sub.codec) ?: return@let null
                    listOf(MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(plex.subtitleUrl(srv, sub.key!!)))
                        .setMimeType(mime)
                        .setLanguage(sub.languageTag ?: sub.languageCode)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .setId("plex-sub-${sub.id}")
                        .build())
                }.orEmpty()
                MediaItem.Builder()
                    .setUri(plex.directUrl(srv, part))
                    .setCustomCacheKey(cacheKey(part.id))
                    .setSubtitleConfigurations(subs)
                    .build()
            }
            // Keep the 4K/HDR video exactly as it is; only the audio is converted.
            PlaybackMode.CONVERT_AUDIO -> hls(plex.transcodeUrl(srv, meta, maxKbps = 200_000, offsetMs = 0,
                copyVideo = true, copyAudio = false, audioCodec = audioTarget, burnSubtitles = burn))
            // This device can't decode the video: ask for 1080p, which every device can.
            PlaybackMode.CONVERT_ALL -> hls(plex.transcodeUrl(srv, meta,
                maxKbps = if (sessionKbps > 0) sessionKbps else 20_000, offsetMs = 0,
                copyVideo = false, copyAudio = keep != null, maxResolution = "1920x1080", audioCodec = audioTarget,
                burnSubtitles = burn, keepAudioCodec = keep))
            PlaybackMode.USER_QUALITY -> hls(plex.transcodeUrl(srv, meta, if (sessionKbps > 0) sessionKbps else 20_000, 0,
                audioCodec = audioTarget, burnSubtitles = burn, keepAudioCodec = keep))
        }
    }

    /**
     * How far loading has got, while the player waits for enough video to start (or to carry
     * on after running dry); null while playing, paused or stopped.
     */
    private fun loadingPercent(p: Player): Int? {
        if (p.playerError != null || !p.playWhenReady) return null
        val waiting = when (p.playbackState) {
            Player.STATE_BUFFERING -> true
            Player.STATE_IDLE -> !started
            else -> false
        }
        if (!waiting) return null
        // What the player needs before it plays (see PlaybackEngine): 2.5 s to start, 5 s after running dry.
        val needMs = if (started) 5_000L else 2_500L
        val haveMs = (p.bufferedPosition - p.currentPosition).coerceAtLeast(0)
        return (haveMs * 100 / needMs).toInt().coerceIn(0, 99)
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

    /**
     * Shows the subtitles chosen for this user in the original file: ones inside the file by
     * their place among its subtitle tracks (or language); a kept-alongside file is already
     * marked default in the media item. Nothing chosen: subtitles stay off.
     */
    private fun pickSubtitleTrack(tracks: Tracks) {
        if (subtitlePicked) return
        val p = player ?: return
        val meta = item ?: return
        if (mode != PlaybackMode.DIRECT) { subtitlePicked = true; return }
        val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val chosen = MediaInfo.chosenSubtitle(meta)
        val params = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (chosen == null) {
            subtitlePicked = true
            p.trackSelectionParameters = params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            return
        }
        if (groups.isEmpty()) return
        subtitlePicked = true
        params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        val group = if (chosen.key != null) groups.firstOrNull { g -> g.getTrackFormat(0).id?.contains("plex-sub-${chosen.id}") == true }
        else {
            val ord = MediaInfo.embeddedSubtitleOrdinal(meta, chosen)
            val embedded = groups.filter { g -> g.getTrackFormat(0).id?.contains("plex-sub-") != true }
            val want = MediaInfo.iso3(chosen.languageCode ?: chosen.languageTag)
            fun lang(g: Tracks.Group) = MediaInfo.iso3(g.getTrackFormat(0).language)
            embedded.getOrNull(ord)?.takeIf { want == null || lang(it) == null || lang(it) == want }
                ?: embedded.firstOrNull { want != null && lang(it) == want }
        }
        if (group != null) params.setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
        p.trackSelectionParameters = params.build()
    }

    private fun refreshLabels() {
        controls.audioLabel = PlayerMenus.audioLabel(item)
        controls.subtitleLabel = PlayerMenus.subtitleLabel(item)
    }

    /** Plays the same title again from where it is, in [newMode] (after a quality, audio or subtitle change). */
    private fun restart(newMode: PlaybackMode) {
        val p = player ?: return
        val srv = server ?: return
        val meta = item ?: return
        if (intent.getStringExtra(EXTRA_LOCAL_FILE) != null) return
        val pos = p.currentPosition
        mode = newMode
        fallbackNote = null
        readAhead?.stop()
        readAhead = null
        audioPicked = false
        subtitlePicked = false
        videoDecoder = null
        started = false
        rebuffers.reset()
        p.setMediaItem(mediaItemFor(newMode, srv, meta), pos)
        p.prepare()
        p.playWhenReady = true
        readAheadFrom = if (newMode == PlaybackMode.DIRECT) pos else null
    }

    /** The end of the title: the next episode when auto play is on, else back to where we were. */
    private fun onEnded() {
        val next = around.next
        if (controls.autoPlay && next != null) openEpisode(next, fromStart = true) else finish()
    }

    private fun openEpisode(ep: Metadata, fromStart: Boolean) {
        report("stopped")
        startActivity(Companion.intent(this, ep.ratingKey, fromStart = fromStart))
        finish()
    }

    // ---- ControlsHost: the on-screen buttons ----

    override fun togglePause() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            p.play()
        }
    }

    override fun seekBy(ms: Long) {
        val p = player ?: return
        val dur = p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        p.seekTo((p.currentPosition + ms).coerceIn(0, dur))
        controls.positionMs = p.currentPosition
    }

    override fun seekTo(ms: Long) { player?.seekTo(ms.coerceAtLeast(0)) }

    override fun stop() { report("stopped"); finish() }

    override fun back() = finish()

    override fun previous() { around.previous?.let { openEpisode(it, fromStart = false) } }

    override fun next() { around.next?.let { openEpisode(it, fromStart = false) } }

    override fun audioChoices() = PlayerMenus.audioChoices(item)

    override fun pickAudio(id: String) {
        val meta = item ?: return
        val streamId = id.toLongOrNull() ?: return
        if (MediaInfo.chosenAudio(meta)?.id == streamId) return
        item = MediaInfo.withSelectedAudio(meta, streamId)
        refreshLabels()
        val app = application as FlixApp
        lifecycleScope.launch {
            PlayerMenus.saveAudio(app, server, meta, streamId)
            // The original file has every track: switch here. A converted stream has only one,
            // so the server starts again with the new one.
            if (mode == PlaybackMode.DIRECT) { audioPicked = false; player?.currentTracks?.let(::pickAudioTrack) }
            else restart(mode)
        }
    }

    override fun subtitleChoices() = PlayerMenus.subtitleChoices(item)

    override fun pickSubtitle(id: String) {
        val meta = item ?: return
        val streamId = id.toLongOrNull() ?: return
        val before = MediaInfo.chosenSubtitle(meta)
        if ((before?.id ?: 0L) == streamId) return
        val updated = MediaInfo.withSelectedSubtitle(meta, streamId)
        item = updated
        refreshLabels()
        val app = application as FlixApp
        lifecycleScope.launch {
            PlayerMenus.saveSubtitle(app, server, meta, streamId)
            val now = MediaInfo.chosenSubtitle(updated)
            when {
                // Converted: the server draws them into the picture, so it starts again.
                mode != PlaybackMode.DIRECT -> restart(mode)
                // A file kept next to the video is added to the playback.
                now?.key != null || before?.key != null -> restart(mode)
                else -> { subtitlePicked = false; player?.currentTracks?.let(::pickSubtitleTrack) }
            }
        }
    }

    override fun pickQuality(kbps: Int) {
        if (kbps == sessionKbps) return
        sessionKbps = kbps
        controls.qualityKbps = kbps
        controls.qualityLabel = PlayerChoices.qualityLabel(kbps)
        restart(if (kbps > 0) PlaybackMode.USER_QUALITY else PlaybackMode.DIRECT)
    }

    override fun pickSpeed(speed: Float) {
        player?.setPlaybackSpeed(speed)
        controls.speed = speed
    }

    override fun setAutoPlay(on: Boolean) {
        controls.autoPlay = on
        val app = application as FlixApp
        lifecycleScope.launch { app.settings.setAutoPlayNext(on) }
    }

    override fun toggleInfo() {
        controls.infoShown = !controls.infoShown
        stats.visibility = if (controls.infoShown) android.view.View.VISIBLE else android.view.View.GONE
    }

    /**
     * Remote and keyboard: with the controls hidden, OK or Up/Down bring them up, Left/Right
     * skip back 10 s and on 30 s. Back closes a menu, then the controls, then the player.
     * Media keys work either way.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> { togglePause(); controls.show(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { player?.play(); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { player?.pause(); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(30_000); controls.show(); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-10_000); controls.show(); return true }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { next(); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { previous(); return true }
            KeyEvent.KEYCODE_MEDIA_STOP -> { stop(); return true }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                if (controls.panel != null) { controls.panel = null; controls.poke++; return true }
                if (controls.visible && player?.isPlaying == true) { controls.hide(); return true }
            }
        }
        if (!controls.visible) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { seekBy(-10_000); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { seekBy(30_000); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { controls.show(); return true }
            }
        } else controls.poke++
        return super.dispatchKeyEvent(event)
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
        if (canConvert(PlaybackMode.CONVERT_ALL) && mode.ordinal < PlaybackMode.CONVERT_ALL.ordinal) {
            stall.reset()
            switchTo(PlaybackMode.CONVERT_ALL, reason)
        }
    }

    /**
     * Playback that keeps running dry: the connection is slower than the video, so the server
     * sends a lower quality that fits, carrying on from the same place.
     */
    private fun checkRebuffering(p: ExoPlayer) {
        val buffering = started && p.playWhenReady && p.playbackState == Player.STATE_BUFFERING
        val kbps = rebuffers.update(System.currentTimeMillis(), buffering, NetStats.bytes.get(), sessionKbps) ?: return
        val why = "kept buffering; lowered to ${PlayerChoices.qualityLabel(kbps)}"
        Diagnostics.record("Playback", why)
        if (!canConvert(PlaybackMode.USER_QUALITY)) return
        sessionKbps = kbps
        controls.qualityKbps = kbps
        controls.qualityLabel = PlayerChoices.qualityLabel(kbps)
        restart(PlaybackMode.USER_QUALITY)
        fallbackNote = "Lower quality (the connection $why)"
    }

    /** Moves on from a file this device can't play; false when nothing was done or said. */
    private fun fallBack(next: Pair<PlaybackMode, String>): Boolean {
        val s = settings ?: return false
        when {
            canConvert(next.first) -> switchTo(next.first, next.second)
            // The audio has to stay as it is: mpv may decode it here; otherwise say why it can't play.
            next.first == PlaybackMode.CONVERT_AUDIO && s.keepAudio -> if (!tryMpv(next.second))
                showError("This device can't play the original audio (${next.second}).\nTurn off \"Keep original audio\" in Settings to let the server convert it.")
            s.forceOriginal -> showError("This device can't play the original file (${next.second}).\nTurn off \"Always play the original file\" in Settings to let the server convert it.")
            else -> return false
        }
        return true
    }

    /**
     * Whether the server may take over as [next]: automatic fallback is on, the original file
     * isn't forced, this isn't a download, and "Keep original audio" doesn't rule out converting it.
     */
    private fun canConvert(next: PlaybackMode): Boolean {
        val s = settings ?: return false
        // 4K this device can't decode: converting to 1080p is allowed even with the original forced.
        if (tooBig && s.convertTooBig && next == PlaybackMode.CONVERT_ALL && intent.getStringExtra(EXTRA_LOCAL_FILE) == null) return true
        if (!s.autoFallback || s.forceOriginal || intent.getStringExtra(EXTRA_LOCAL_FILE) != null) return false
        return !(next == PlaybackMode.CONVERT_AUDIO && s.keepAudio)
    }

    private fun showError(text: String) {
        stats.visibility = android.view.View.VISIBLE
        stats.text = text
    }

    /**
     * Plays the video in the player chosen in Settings, when that isn't StreamGo's own.
     * Returns false to play it here (the chosen app was uninstalled, or mpv can't run here).
     */
    private fun handToChosenPlayer(app: FlixApp, s: AppSettings, srv: PlexClient.Server, meta: Metadata, ratingKey: String, startMs: Long): Boolean {
        if (s.player == ExternalPlayers.AUTO) return false
        val part = meta.media.firstOrNull()?.parts?.firstOrNull() ?: return false
        if (s.player == ExternalPlayers.BUILT_IN_MPV) {
            if (!MpvConfig.isSupported()) return false
            val video = part.streams.firstOrNull { it.streamType == 1 }
            val dolbyVision = video?.doviPresent == true
            val mime = when (video?.codec?.lowercase()) {
                "hevc", "h265" -> MimeTypes.VIDEO_H265
                "h264", "avc" -> MimeTypes.VIDEO_H264
                "av1" -> MimeTypes.VIDEO_AV1
                "vp9" -> MimeTypes.VIDEO_VP9
                "mpeg2video" -> MimeTypes.VIDEO_MPEG2
                else -> null
            }
            val w = meta.media.firstOrNull()?.width ?: 0
            val h = meta.media.firstOrNull()?.height ?: 0
            // A hardware decoder that can take this size (many only go up to 1080p).
            val direct = !dolbyVision && mime != null && MpvConfig.hasHardwareDecoder(mime, w, h)
            if (!direct && !MpvConfig.worthTrying(false, w, h)) tooBig = true
            if (!direct && !MpvConfig.worthTrying(false, w, h) && canConvert(PlaybackMode.CONVERT_ALL)) {
                // mpv would decode 4K on the processor (slow): the built-in player and the server do better.
                Diagnostics.record("Video player", "mpv has no hardware decoder for ${w}x$h here; playing in StreamGo")
                return false
            }
            handedToMpv = true
            startActivity(MpvPlayerActivity.intent(this, ratingKey, startMs, "chosen in Settings", null, dolbyVision, direct,
                softwareOk = MpvConfig.worthTrying(false, w, h)))
            finish()
            return true
        }
        val other = ExternalPlayers.byId(s.player) ?: return false
        if (!ExternalPlayers.isInstalled(this, other.pkg)) {
            Diagnostics.record("Video player", "${other.name} isn't installed; playing in StreamGo")
            return false
        }
        // The other app can't send StreamGo's headers, so the address carries the token.
        val base = localStream ?: srv
        val url = app.plex.directUrl(base, part)
        val title = PlayerMenus.titles(meta).let { (t, sub) -> listOfNotNull(t, sub?.takeIf { it.isNotBlank() }).joinToString(" – ") }
        external = other
        controls.loadingPercent = null
        stats.visibility = android.view.View.VISIBLE
        stats.text = "Playing in ${other.name}"
        try {
            externalResult.launch(ExternalPlayers.playIntent(other, url, title, startMs))
        } catch (e: Exception) {
            external = null
            stats.visibility = android.view.View.GONE
            Diagnostics.record("Video player", "${other.name} didn't open: ${e.message}")
            return false
        }
        app.appScope.launch { runCatching { app.plex.reportTimeline(srv, meta, "playing", startMs, meta.duration ?: 0) } }
        return true
    }

    /** Back from the other player: tell the server where it got to, for resume and watched. */
    private fun onExternalResult(extras: android.os.Bundle?) {
        val srv = server
        val meta = item
        val got = ExternalPlayers.resultPosition(extras)
        if (srv != null && meta != null && got != null) {
            val dur = got.second?.takeIf { it > 0 } ?: meta.duration ?: 0L
            val pos = if (ExternalPlayers.finished(extras) && dur > 0) dur else got.first
            val app = application as FlixApp
            app.appScope.launch { runCatching { app.plex.reportTimeline(srv, meta, "stopped", pos, dur) } }
        }
        handedToMpv = true // nothing more to report from here
        finish()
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
        // A video the hardware decoder can handle is drawn by it straight to the screen, which keeps
        // the colours right (and HDR) whatever made the main player give up.
        val w = video?.width ?: 0
        val h = video?.height ?: 0
        val hardware = video?.sampleMimeType?.let { MpvConfig.hasHardwareDecoder(it, w, h) } == true
        if (!direct && !MpvConfig.worthTrying(hardware, w, h)) {
            tooBig = true
            // e.g. 4K on a 1080p-only Fire TV Stick: the server's 1080p version plays smoothly.
            Diagnostics.record("Playback", "No hardware decoder for ${w}x$h here; the server converts it instead of mpv")
            return false
        }
        val useDirect = direct || (!dolbyVision && hardware)
        Diagnostics.record("Playback in mpv", reason + if (useDirect) " (hardware decoder)" else " (mpv decodes)")
        p.stop()
        startActivity(MpvPlayerActivity.intent(this, ratingKey, pos, reason, localFile, dolbyVision, useDirect,
            softwareOk = MpvConfig.worthTrying(false, w, h)))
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
        started = false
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

    /** The top right of the controls: download speed, connections, and how video and audio arrive. */
    private fun updateNetAndDecision() {
        val p = player ?: return
        val local = intent.getStringExtra(EXTRA_LOCAL_FILE) != null
        val bps = NetStats.bitsPerSecond()
        controls.netSpeed = if (local) "Playing from download" else NetStats.speedLabel(bps)
        controls.connections = if (local) 0 else NetStats.connections.get()
        val meta = item
        val media = meta?.media?.firstOrNull()
        controls.videoHow = StreamDecision.video(mode, media?.videoCodec, p.videoFormat?.sampleMimeType, media?.bitrate, sessionKbps)
            .let { how -> listOfNotNull(how, media?.videoCodec?.uppercase(), media?.videoResolution?.let { r -> if (r.all(Char::isDigit)) "${r}p" else r.uppercase() }).joinToString(" · ") }
        val srcAudio = meta?.let { MediaInfo.chosenAudio(it)?.codec } ?: media?.audioCodec
        controls.audioHow = StreamDecision.audio(mode, srcAudio, p.audioFormat?.sampleMimeType)
            .let { how -> if (how.startsWith(StreamDecision.TRANSCODE) || srcAudio == null) how else "$how · ${srcAudio.uppercase()}" }
        // The disk read-ahead counts as loaded too.
        diskAheadMs = (readAhead?.secondsOnDisk() ?: 0L) * 1000L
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
        stats.text = "Buffered ahead: $ahead\nConnections: $connections\n$res$kbps$audio$decoder\n$state$frames\n$how\n" +
            (if (localStream != null) "Streaming over your local network" else "Streaming from ${server?.uri ?: ""}")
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
        uiJob?.cancel()
        readAhead?.stop()
        player?.release()
        player = null
        super.onDestroy()
    }
}
