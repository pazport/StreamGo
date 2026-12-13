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
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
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
import app.flixgoplxy.data.Metadata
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
class MpvPlayerActivity : ComponentActivity(), SurfaceHolder.Callback, MPVLib.EventObserver {

    companion object {
        private const val EXTRA_RATING_KEY = "ratingKey"
        private const val EXTRA_POSITION = "positionMs"
        private const val EXTRA_REASON = "reason"
        private const val EXTRA_LOCAL_FILE = "localFile"
        private const val EXTRA_DOLBY_VISION = "dolbyVision"
        private const val EXTRA_DIRECT = "direct"

        /** [direct]: the video has a hardware decoder; see [MpvConfig.videoOutput]. */
        fun intent(context: Context, ratingKey: String, positionMs: Long, reason: String, localFile: File?, dolbyVision: Boolean, direct: Boolean) =
            Intent(context, MpvPlayerActivity::class.java)
                .putExtra(EXTRA_RATING_KEY, ratingKey)
                .putExtra(EXTRA_POSITION, positionMs)
                .putExtra(EXTRA_REASON, reason)
                .putExtra(EXTRA_LOCAL_FILE, localFile?.absolutePath)
                .putExtra(EXTRA_DOLBY_VISION, dolbyVision)
                .putExtra(EXTRA_DIRECT, direct)
    }

    private var mpv: MPVLib? = null
    private lateinit var surface: SurfaceView
    private lateinit var stats: TextView
    private lateinit var titleView: TextView
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var playPause: ImageButton
    private lateinit var seek: SeekBar
    private lateinit var timeLabel: TextView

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
            setOnClickListener { toggleControls() }
        }
        stats = TextView(this).apply {
            setTextColor(0xCCFFFFFF.toInt()); textSize = 12f
            setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt())
            setPadding(24, 24, 24, 24)
        }
        val back = ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            setBackgroundResource(R.drawable.bg_round_button)
            contentDescription = "Back"
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { finish() }
        }
        titleView = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt()); textSize = 18f; maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt())
            setPadding(dp(14), 0, 0, 0)
        }
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        playPause = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_media_pause)
            setBackgroundResource(R.drawable.bg_round_button)
            contentDescription = "Play or pause"
            setOnClickListener { togglePause() }
        }
        seek = SeekBar(this).apply {
            max = 1000
            isFocusable = true
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) timeLabel.text = "${MpvConfig.clock(duration * progress / 1000)} / ${MpvConfig.clock(duration)}"
                }
                override fun onStartTrackingTouch(bar: SeekBar) { seekingByUser = true }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    seekingByUser = false
                    if (duration > 0) mpv?.command(arrayOf("seek", "%.3f".format(java.util.Locale.US, duration * bar.progress / 1000), "absolute"))
                }
            })
        }
        timeLabel = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt()); textSize = 14f
            setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt())
        }
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(24), dp(20))
            setBackgroundColor(0x66000000)
            addView(playPause, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(seek, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(timeLabel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
            addView(stats, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
            addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START)
                .apply { rightMargin = dp(260) })
            addView(bottomBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        }
        setContentView(root)
        showControls()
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
        titleView.text = when {
            meta == null -> ""
            meta.type == "episode" -> "${meta.grandparentTitle ?: ""} · S${meta.parentIndex ?: 0} E${meta.index ?: 0} · ${meta.title}"
            else -> meta.title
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
        if (startMs > 0) m.setOptionString("start", "%.3f".format(java.util.Locale.US, startMs / 1000.0))
        m.init()
        m.addObserver(this)
        listOf(
            "time-pos" to MPVLib.MpvFormat.MPV_FORMAT_DOUBLE,
            "duration" to MPVLib.MpvFormat.MPV_FORMAT_DOUBLE,
            "demuxer-cache-duration" to MPVLib.MpvFormat.MPV_FORMAT_DOUBLE,
            "pause" to MPVLib.MpvFormat.MPV_FORMAT_FLAG,
            "paused-for-cache" to MPVLib.MpvFormat.MPV_FORMAT_FLAG,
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

        tickerJob = lifecycleScope.launch {
            var n = 0
            while (isActive) {
                updateUi()
                if (++n % 10 == 0 && !paused && loaded) report("playing")
                delay(1000)
            }
        }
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
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> timePos = value
            "duration" -> duration = value
            "demuxer-cache-duration" -> cacheSecs = value
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> { paused = value; runOnUiThread { onPauseChanged() } }
            "paused-for-cache" -> buffering = value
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
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> fileLoaded = true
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
            fileLoaded && nearEnd -> { report("stopped"); finish() }
            !fileLoaded -> handOver("mpv couldn't open it")
            else -> handOver("mpv stopped at ${MpvConfig.clock(timePos)}")
        }
    }

    // ---- UI ----

    private fun onPauseChanged() {
        playPause.setImageResource(if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause)
        report(if (paused) "paused" else "playing")
        if (paused) showControls()
    }

    private fun updateUi() {
        if (!seekingByUser && duration > 0) {
            seek.progress = (timePos / duration * 1000).toInt().coerceIn(0, 1000)
            timeLabel.text = "${MpvConfig.clock(timePos)} / ${MpvConfig.clock(duration)}"
        }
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

    private fun showControls() {
        topBar.visibility = View.VISIBLE
        bottomBar.visibility = View.VISIBLE
        stats.visibility = View.VISIBLE
        hideJob?.cancel()
        hideJob = lifecycleScope.launch {
            delay(4000)
            if (!paused) {
                topBar.visibility = View.GONE
                bottomBar.visibility = View.GONE
                stats.visibility = View.GONE
            }
        }
    }

    private fun toggleControls() {
        if (bottomBar.visibility == View.VISIBLE) {
            hideJob?.cancel()
            topBar.visibility = View.GONE; bottomBar.visibility = View.GONE; stats.visibility = View.GONE
        } else showControls()
    }

    private fun togglePause() {
        mpv?.command(arrayOf("cycle", "pause"))
        showControls()
    }

    private fun seekBy(seconds: Int) {
        mpv?.command(arrayOf("seek", seconds.toString(), "relative"))
        showControls()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val controlsShown = bottomBar.visibility == View.VISIBLE
        when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> { togglePause(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { mpv?.setPropertyBoolean("pause", false); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { mpv?.setPropertyBoolean("pause", true); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(30); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-10); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                // With the controls up, let a focused button (such as Back) take the press.
                if (!controlsShown || currentFocus == null || currentFocus === seek) { togglePause(); return true }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> if (!controlsShown || currentFocus == null || currentFocus === seek) { seekBy(-10); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (!controlsShown || currentFocus == null || currentFocus === seek) { seekBy(30); return true }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (!controlsShown) { showControls(); return true } else showControls()
        }
        return super.dispatchKeyEvent(event)
    }

    /** mpv can't play it: carry on in the main player with the server converting. */
    private fun handOver(why: String) {
        if (finishing) return
        finishing = true
        Diagnostics.record("mpv fallback", why)
        val ratingKey = intent.getStringExtra(EXTRA_RATING_KEY) ?: return finish()
        val pos = (timePos * 1000).toLong().takeIf { it > 0 } ?: intent.getLongExtra(EXTRA_POSITION, 0L)
        if (intent.getStringExtra(EXTRA_LOCAL_FILE) == null) {
            startActivity(PlayerActivity.intent(this, ratingKey).let {
                PlayerActivity.withMode(it, PlaybackMode.CONVERT_ALL, pos, "$why; ${this.reason}")
            })
        } else {
            stats.visibility = View.VISIBLE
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
        if (loaded) report("stopped")
        tickerJob?.cancel()
        mpv?.let {
            it.removeObserver(this)
            runCatching { it.destroy() }
        }
        mpv = null
        super.onDestroy()
    }
}
