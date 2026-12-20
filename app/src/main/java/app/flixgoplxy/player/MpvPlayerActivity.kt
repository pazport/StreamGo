package app.flixgoplxy.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import app.flixgoplxy.FlixApp
import app.flixgoplxy.R
import app.flixgoplxy.data.AppSettings
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.data.MediaInfo
import app.flixgoplxy.data.Metadata
import app.flixgoplxy.ui.theme.Flix
import app.flixgoplxy.ui.theme.Themes
import app.flixgoplxy.data.PlexClient
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * The second player, built on mpv (FFmpeg decoders, libplacebo rendering). Used for files the
 * main player can't decode. If mpv can't play the file either, it hands over to the main
 * player in server-conversion mode at the same position.
 */
class MpvPlayerActivity : ComponentActivity(), SurfaceHolder.Callback, MPVLib.EventObserver, ControlsHost {

    companion object {
        private const val EXTRA_RATING_KEY = "ratingKey"
        private const val EXTRA_POSITION = "positionMs"
        private const val EXTRA_REASON = "reason"
        private const val EXTRA_LOCAL_FILE = "localFile"
        private const val EXTRA_DOLBY_VISION = "dolbyVision"
        private const val EXTRA_DIRECT = "direct"
        private const val EXTRA_SOFTWARE_OK = "softwareOk"

        /** [direct]: the video has a hardware decoder; see [MpvConfig.videoOutput]. */
        /** [softwareOk]: false when the video is too big for mpv to decode smoothly on the CPU. */
        fun intent(context: Context, ratingKey: String, positionMs: Long, reason: String, localFile: File?, dolbyVision: Boolean, direct: Boolean, softwareOk: Boolean = true) =
            Intent(context, MpvPlayerActivity::class.java)
                .putExtra(EXTRA_RATING_KEY, ratingKey)
                .putExtra(EXTRA_POSITION, positionMs)
                .putExtra(EXTRA_REASON, reason)
                .putExtra(EXTRA_LOCAL_FILE, localFile?.absolutePath)
                .putExtra(EXTRA_DOLBY_VISION, dolbyVision)
                .putExtra(EXTRA_DIRECT, direct)
                .putExtra(EXTRA_SOFTWARE_OK, softwareOk)
    }

    private var mpv: MPVLib? = null
    private lateinit var surface: SurfaceView
    private lateinit var stats: TextView
    private val controls = ControlsState()
    private var around = app.flixgoplxy.data.Episodes.Around(null, null)
    private var uiJob: Job? = null
    /** Moved on to another player (or episode): that one reports from here on. */
    private var handedOn = false

    private var settings: AppSettings? = null
    private var server: PlexClient.Server? = null
    private var item: Metadata? = null
    private var url: String? = null
    private var loaded = false
    @Volatile private var fileLoaded = false
    private var finishing = false
    private var tickerJob: Job? = null
    private var hideJob: Job? = null
    private var reason = ""

    // Last values mpv reported (written on mpv's thread, read on the main thread).
    @Volatile private var timePos = 0.0
    @Volatile private var duration = 0.0
    @Volatile private var paused = false
    @Volatile private var buffering = false
    /** mpv is waiting for data (not paused by the user). */
    @Volatile private var coreIdle = true
    /** mpv's own count, 0–100, of how full the cache is before it carries on. */
    @Volatile private var cacheState = 0L
    /** mpv's download speed, bytes per second. */
    @Volatile private var cacheSpeed = 0L
    /** Playback got going at least once. */
    @Volatile private var started = false
    /** Playback has given up with a message; no loading circle any more. */
    private var gaveUp = false
    @Volatile private var cacheSecs = 0.0
    @Volatile private var videoW = 0L
    @Volatile private var videoH = 0L
    @Volatile private var videoCodec = ""
    @Volatile private var hwdec = ""
    @Volatile private var audioCodec = ""
    @Volatile private var audioChannels = 0L
    @Volatile private var seekingByUser = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        buildViews()
        reason = intent.getStringExtra(EXTRA_REASON) ?: ""
        lifecycleScope.launch { start() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildViews() {
        surface = SurfaceView(this).apply {
            holder.addCallback(this@MpvPlayerActivity)
        }
        stats = TextView(this).apply {
            setTextColor(0xCCFFFFFF.toInt()); textSize = 12f
            setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt())
            setPadding(24, 24, 24, 24)
        }
        stats.visibility = View.GONE
        val overlay = androidx.compose.ui.platform.ComposeView(this).apply {
            setContent { PlayerControls(controls, this@MpvPlayerActivity) }
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
            addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(stats, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
                .apply { topMargin = dp(72) })
        }
        setContentView(root)
    }

    private suspend fun start() {
        val app = application as FlixApp
        val s = app.settings.current()
        settings = s
        val ratingKey = intent.getStringExtra(EXTRA_RATING_KEY) ?: return finish()
        val localFile = intent.getStringExtra(EXTRA_LOCAL_FILE)?.let(::File)?.takeIf { it.exists() }
        val srv = app.server()
        server = srv
        val meta = (if (srv != null) runCatching { app.plex.metadata(srv, ratingKey) }.getOrNull() else null)
            ?.let { AudioChoice.apply(app, srv, it) }
        item = meta
        Flix.palette = Themes.byId(s.theme)
        PlayerMenus.titles(meta).let { (t, sub) -> controls.title = t; controls.subtitle = sub }
        controls.autoPlay = app.settings.autoPlayNext()
        controls.qualityKbps = 0
        controls.qualityLabel = PlayerChoices.qualityLabel(0)
        refreshLabels()
        lifecycleScope.launch {
            around = PlayerMenus.around(app, srv, meta)
            controls.hasPrevious = around.previous != null
            controls.hasNext = around.next != null
        }
        val part = meta?.media?.firstOrNull()?.parts?.firstOrNull()
        url = when {
            localFile != null -> localFile.absolutePath
            srv != null && part != null -> app.plex.directUrl(srv, part)
            else -> { stats.text = "Can't reach the server."; return }
        }
        val headers = srv?.let {
            app.plex.plexHeaders(it.clientId, it.token).filterKeys { k -> k != "Accept" }
        } ?: emptyMap()

        val m = try {
            MPVLib.create(this)
        } catch (t: Throwable) {
            null
        } ?: run { handOver("mpv couldn't start"); return }
        mpv = m
        val passthrough = if (s.audioPassthrough) MpvConfig.passthroughCodecs { AudioOutput.canPassThrough(this, it) } else emptyList()
        MpvConfig.options(
            dolbyVision = intent.getBooleanExtra(EXTRA_DOLBY_VISION, false),
            direct = intent.getBooleanExtra(EXTRA_DIRECT, false),
            bufferSeconds = s.bufferAheadSeconds,
            bufferMb = s.maxBufferMb,
            passthrough = passthrough,
            headers = headers,
        ).forEach { (k, v) -> m.setOptionString(k, v) }
        val startMs = intent.getLongExtra(EXTRA_POSITION, 0L)
        // The audio track picked on the details page (mpv counts audio tracks from 1).
        AudioChoice.ordinal(meta).takeIf { it >= 0 }?.let { m.setOptionString("aid", (it + 1).toString()) }
        // Subtitles chosen for this user that are inside the file; none chosen: off. (A file
        // kept next to the video is added once this one has loaded.)
        val sub = meta?.let { MediaInfo.chosenSubtitle(it) }
        val subOrd = if (sub != null && meta != null) MediaInfo.embeddedSubtitleOrdinal(meta, sub) else -1
        m.setOptionString("sid", if (subOrd >= 0) (subOrd + 1).toString() else "no")
        if (startMs > 0) m.setOptionString("start", "%.3f".format(java.util.Locale.US, startMs / 1000.0))
        m.init()
        m.addObserver(this)
        listOf(
            "time-pos" to MPVLib.MpvFormat.MPV_FORMAT_DOUBLE,
            "duration" to MPVLib.MpvFormat.MPV_FORMAT_DOUBLE,
            "container-fps" to MPVLib.MpvFormat.MPV_FORMAT_DOUBLE,
            "demuxer-cache-duration" to MPVLib.MpvFormat.MPV_FORMAT_DOUBLE,
            "pause" to MPVLib.MpvFormat.MPV_FORMAT_FLAG,
            "paused-for-cache" to MPVLib.MpvFormat.MPV_FORMAT_FLAG,
            "core-idle" to MPVLib.MpvFormat.MPV_FORMAT_FLAG,
            "cache-buffering-state" to MPVLib.MpvFormat.MPV_FORMAT_INT64,
            "cache-speed" to MPVLib.MpvFormat.MPV_FORMAT_INT64,
            "video-params/w" to MPVLib.MpvFormat.MPV_FORMAT_INT64,
            "video-params/h" to MPVLib.MpvFormat.MPV_FORMAT_INT64,
            "video-codec" to MPVLib.MpvFormat.MPV_FORMAT_STRING,
            "hwdec-current" to MPVLib.MpvFormat.MPV_FORMAT_STRING,
            "audio-codec-name" to MPVLib.MpvFormat.MPV_FORMAT_STRING,
            "audio-params/channel-count" to MPVLib.MpvFormat.MPV_FORMAT_INT64,
        ).forEach { (name, fmt) -> m.observeProperty(name, fmt) }
        Diagnostics.record("mpv player", reason)
        // The surface may already be there; otherwise surfaceCreated loads the file.
        if (surface.holder.surface?.isValid == true) attach(surface.holder)

        uiJob = lifecycleScope.launch {
            while (isActive) {
                controls.positionMs = (timePos * 1000).toLong()
                controls.durationMs = (duration * 1000).toLong().takeIf { it > 0 } ?: meta?.duration ?: 0
                controls.bufferedMs = ((timePos + cacheSecs) * 1000).toLong()
                controls.playing = loaded && !paused
                controls.loadingPercent = loadingPercent()
                // mpv reads the original file itself, over one connection.
                val local = intent.getStringExtra(EXTRA_LOCAL_FILE) != null
                controls.netSpeed = if (local) "Playing from download" else NetStats.speedLabel(cacheSpeed * 8)
                controls.connections = if (local) 0 else 1
                controls.videoHow = listOfNotNull("${StreamDecision.DIRECT_PLAY} (mpv)", videoCodec.takeIf { it.isNotEmpty() }?.uppercase()).joinToString(" · ")
                controls.audioHow = listOfNotNull(StreamDecision.DIRECT_PLAY, audioCodec.takeIf { it.isNotEmpty() }?.uppercase()).joinToString(" · ")
                delay(250)
            }
        }
        tickerJob = lifecycleScope.launch {
            var n = 0
            while (isActive) {
                updateUi()
                checkHardwareDecoder()
                if (++n % 10 == 0 && !paused && loaded) report("playing")
                delay(1000)
            }
        }
    }

    /**
     * In direct mode only the hardware decoder can draw the picture. If it didn't start (the
     * video is playing but mpv fell back to decoding it itself), open the file again with mpv
     * drawing it, from the same place.
     */
    private fun checkHardwareDecoder() {
        if (finishing || !intent.getBooleanExtra(EXTRA_DIRECT, false)) return
        if (!fileLoaded || videoCodec.isEmpty() || timePos < 2.0) return
        if (hwdec.isNotEmpty() && hwdec != "no") return
        val ratingKey = intent.getStringExtra(EXTRA_RATING_KEY) ?: return
        val s = settings
        val serverMayConvert = s != null && intent.getStringExtra(EXTRA_LOCAL_FILE) == null &&
            ((!s.forceOriginal && s.autoFallback) || s.convertTooBig)
        if (!intent.getBooleanExtra(EXTRA_SOFTWARE_OK, true) && serverMayConvert) {
            // Too big to decode on the processor without stuttering: let the server convert it.
            handOver("no hardware decoder for this 4K video", tooBig = true)
            return
        }
        // Otherwise (the original file is wanted, or it's small enough) mpv decodes it on the
        // processor: maybe not perfectly smooth for 4K, but the picture shows.
        finishing = true
        Diagnostics.record("mpv", "Hardware decoder didn't start for $videoCodec; mpv decodes it instead")
        report("stopped")
        handedOn = true
        startActivity(intent(this, ratingKey, (timePos * 1000).toLong(), reason,
            intent.getStringExtra(EXTRA_LOCAL_FILE)?.let(::File), intent.getBooleanExtra(EXTRA_DOLBY_VISION, false), direct = false))
        finish()
    }

    /** How far loading has got while mpv waits to start (or to carry on); null otherwise. */
    private fun loadingPercent(): Int? {
        if (gaveUp || finishing) return null
        if (started && !buffering) return null
        if (started && paused) return null
        if (!started && !coreIdle) return null
        // Before the first start mpv may not count yet: about 2 s of video in hand is enough.
        val pct = if (cacheState > 0) cacheState.toInt() else (cacheSecs * 50).toInt()
        return pct.coerceIn(0, 99)
    }

    private fun attach(holder: SurfaceHolder) {
        val m = mpv ?: return
        m.attachSurface(holder.surface)
        m.setOptionString("force-window", "yes")
        if (!loaded) {
            url?.let { m.command(arrayOf("loadfile", it)) }
            loaded = true
        } else {
            m.setPropertyString("vo", MpvConfig.videoOutput(
                intent.getBooleanExtra(EXTRA_DOLBY_VISION, false), intent.getBooleanExtra(EXTRA_DIRECT, false)))
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) = attach(holder)

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        mpv?.setPropertyString("android-surface-size", "${width}x$height")
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        val m = mpv ?: return
        m.setPropertyString("vo", "null")
        m.setOptionString("force-window", "no")
        m.detachSurface()
    }

    // ---- mpv events (on mpv's thread) ----

    override fun eventProperty(property: String) {}

    override fun eventProperty(property: String, value: Long) {
        when (property) {
            "video-params/w" -> videoW = value
            "video-params/h" -> videoH = value
            "audio-params/channel-count" -> audioChannels = value
            "cache-buffering-state" -> cacheState = value
            "cache-speed" -> cacheSpeed = value
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> timePos = value
            "duration" -> duration = value
            "demuxer-cache-duration" -> cacheSecs = value
            "container-fps" -> if (settings?.matchFrameRate == true && value > 0) {
                val fps = value.toFloat()
                runOnUiThread { FrameRateMatch.apply(this, fps) }
            }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> { paused = value; runOnUiThread { onPauseChanged() } }
            "paused-for-cache" -> buffering = value
            "core-idle" -> { coreIdle = value; if (!value) started = true }
        }
    }

    override fun eventProperty(property: String, value: String) {
        when (property) {
            "video-codec" -> videoCodec = value
            "hwdec-current" -> hwdec = value
            "audio-codec-name" -> audioCodec = value
        }
    }

    override fun event(eventId: Int) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> { fileLoaded = true; runOnUiThread { addExternalSubtitle() } }
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> runOnUiThread { onEndFile() }
        }
    }

    /**
     * mpv doesn't say why a file ended here, so: near the end means it finished; ending before
     * the file loaded, or well before its end, means mpv couldn't play it.
     */
    private fun onEndFile() {
        if (isFinishing || finishing) return
        val nearEnd = duration > 0 && timePos >= duration - 15
        when {
            fileLoaded && nearEnd -> {
                report("stopped")
                val next = around.next
                if (controls.autoPlay && next != null) openEpisode(next, fromStart = true) else finish()
            }
            !fileLoaded -> handOver("mpv couldn't open it")
            else -> handOver("mpv stopped at ${MpvConfig.clock(timePos)}")
        }
    }

    // ---- UI ----

    private fun onPauseChanged() {
        controls.playing = loaded && !paused
        controls.paused = paused
        report(if (paused) "paused" else "playing")
        if (paused) controls.show()
    }

    private fun updateUi() {
        val res = if (videoW > 0) "${videoW}×$videoH" else "—"
        val decode = when {
            videoCodec.isEmpty() -> ""
            hwdec.isNotEmpty() && hwdec != "no" -> " · $videoCodec (hardware)"
            else -> " · $videoCodec (software)"
        }
        val audio = if (audioCodec.isNotEmpty()) "\nAudio: ${audioCodec.uppercase()}${if (audioChannels > 0) " ${audioChannels}ch" else ""}" else ""
        val state = if (buffering) "\nBuffering…" else ""
        stats.text = "mpv player ($reason)\nBuffered ahead: ${cacheSecs.toInt()}s / ${settings?.bufferAheadSeconds ?: 0}s\n$res$decode$audio$state"
    }

    private fun refreshLabels() {
        controls.audioLabel = PlayerMenus.audioLabel(item)
        controls.subtitleLabel = PlayerMenus.subtitleLabel(item)
    }

    /** A chosen subtitle file kept next to the video: mpv downloads and shows it. */
    private fun addExternalSubtitle() {
        val meta = item ?: return
        val srv = server ?: return
        val sub = MediaInfo.chosenSubtitle(meta)?.takeIf { it.key != null } ?: return
        mpv?.command(arrayOf("sub-add", (application as FlixApp).plex.subtitleUrl(srv, sub.key!!), "select"))
    }

    private fun openEpisode(ep: Metadata, fromStart: Boolean) {
        report("stopped")
        handedOn = true
        startActivity(PlayerActivity.intent(this, ep.ratingKey, fromStart = fromStart))
        finish()
    }

    // ---- ControlsHost: the on-screen buttons ----

    override fun togglePause() {
        mpv?.command(arrayOf("cycle", "pause"))
    }

    override fun seekBy(ms: Long) {
        mpv?.command(arrayOf("seek", "%.3f".format(java.util.Locale.US, ms / 1000.0), "relative"))
        controls.positionMs = ((timePos * 1000).toLong() + ms).coerceAtLeast(0)
    }

    override fun seekTo(ms: Long) {
        mpv?.command(arrayOf("seek", "%.3f".format(java.util.Locale.US, ms / 1000.0), "absolute"))
    }

    override fun stop() { report("stopped"); handedOn = true; finish() }

    override fun back() = finish()

    override fun previous() { around.previous?.let { openEpisode(it, fromStart = false) } }

    override fun next() { around.next?.let { openEpisode(it, fromStart = false) } }

    override fun audioChoices() = PlayerMenus.audioChoices(item)

    override fun pickAudio(id: String) {
        val meta = item ?: return
        val streamId = id.toLongOrNull() ?: return
        val updated = MediaInfo.withSelectedAudio(meta, streamId)
        item = updated
        refreshLabels()
        AudioChoice.ordinal(updated).takeIf { it >= 0 }?.let { mpv?.setPropertyString("aid", (it + 1).toString()) }
        val app = application as FlixApp
        lifecycleScope.launch { PlayerMenus.saveAudio(app, server, meta, streamId) }
    }

    override fun subtitleChoices() = PlayerMenus.subtitleChoices(item)

    override fun pickSubtitle(id: String) {
        val meta = item ?: return
        val streamId = id.toLongOrNull() ?: return
        val updated = MediaInfo.withSelectedSubtitle(meta, streamId)
        item = updated
        refreshLabels()
        val sub = MediaInfo.chosenSubtitle(updated)
        when {
            sub == null -> mpv?.setPropertyString("sid", "no")
            sub.key != null -> addExternalSubtitle()
            else -> MediaInfo.embeddedSubtitleOrdinal(updated, sub).takeIf { it >= 0 }
                ?.let { mpv?.setPropertyString("sid", (it + 1).toString()) }
        }
        val app = application as FlixApp
        lifecycleScope.launch { PlayerMenus.saveSubtitle(app, server, meta, streamId) }
    }

    /** mpv always plays the original file; a lower quality means the server converting, in the main player. */
    override fun pickQuality(kbps: Int) {
        if (kbps <= 0) return
        val ratingKey = intent.getStringExtra(EXTRA_RATING_KEY) ?: return
        if (intent.getStringExtra(EXTRA_LOCAL_FILE) != null) return
        handedOn = true
        startActivity(PlayerActivity.withQuality(PlayerActivity.intent(this, ratingKey), kbps, (timePos * 1000).toLong()))
        finish()
    }

    override fun pickSpeed(speed: Float) {
        mpv?.setPropertyDouble("speed", speed.toDouble())
        controls.speed = speed
    }

    override fun setAutoPlay(on: Boolean) {
        controls.autoPlay = on
        val app = application as FlixApp
        lifecycleScope.launch { app.settings.setAutoPlayNext(on) }
    }

    override fun toggleInfo() {
        controls.infoShown = !controls.infoShown
        stats.visibility = if (controls.infoShown) View.VISIBLE else View.GONE
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> { togglePause(); controls.show(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { mpv?.setPropertyBoolean("pause", false); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { mpv?.setPropertyBoolean("pause", true); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(30_000); controls.show(); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-10_000); controls.show(); return true }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { next(); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { previous(); return true }
            KeyEvent.KEYCODE_MEDIA_STOP -> { stop(); return true }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                if (controls.panel != null) { controls.panel = null; controls.poke++; return true }
                if (controls.visible && !paused) { controls.hide(); return true }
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

    /** mpv can't play it: carry on in the main player with the server converting. */
    private fun handOver(why: String, tooBig: Boolean = false) {
        if (finishing) return
        finishing = true
        Diagnostics.record("mpv fallback", why)
        val ratingKey = intent.getStringExtra(EXTRA_RATING_KEY) ?: return finish()
        val pos = (timePos * 1000).toLong().takeIf { it > 0 } ?: intent.getLongExtra(EXTRA_POSITION, 0L)
        val s = settings
        if (s != null && (s.forceOriginal || !s.autoFallback) && !(tooBig && s.convertTooBig) && intent.getStringExtra(EXTRA_LOCAL_FILE) == null) {
            stats.visibility = View.VISIBLE
            controls.infoShown = true
            gaveUp = true
            stats.text = if (s.forceOriginal) "This device can't play the original file ($why).\nTurn off \"Always play the original file\" in Settings to let the server convert it."
                else "This file can't be played on this device ($why)."
            finishing = false
            return
        }
        if (intent.getStringExtra(EXTRA_LOCAL_FILE) == null) {
            startActivity(PlayerActivity.intent(this, ratingKey).let {
                PlayerActivity.withMode(it, PlaybackMode.CONVERT_ALL, pos, "$why; ${this.reason}")
            })
        } else {
            stats.visibility = View.VISIBLE
            controls.infoShown = true
            gaveUp = true
            stats.text = "This file can't be played on this device ($why)."
            finishing = false
            return
        }
        finish()
    }

    private fun report(state: String) {
        val srv = server ?: return
        val meta = item ?: return
        val pos = (timePos * 1000).toLong()
        val dur = (duration * 1000).toLong().takeIf { it > 0 } ?: meta.duration ?: 0
        val app = application as FlixApp
        app.appScope.launch { app.plex.reportTimeline(srv, meta, state, pos, dur) }
    }

    override fun onStart() {
        super.onStart()
        (application as FlixApp).updates.playbackActive = true
    }

    override fun onStop() {
        super.onStop()
        mpv?.setPropertyBoolean("pause", true)
        (application as FlixApp).updates.playbackActive = false
    }

    override fun onDestroy() {
        if (loaded && !handedOn) report("stopped")
        tickerJob?.cancel()
        uiJob?.cancel()
        mpv?.let {
            it.removeObserver(this)
            runCatching { it.destroy() }
        }
        mpv = null
        super.onDestroy()
    }
}
