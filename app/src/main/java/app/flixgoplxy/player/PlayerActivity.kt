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
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.flixgoplxy.FlixApp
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

        fun intent(context: Context, ratingKey: String, fromStart: Boolean = false, localFile: File? = null) =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_RATING_KEY, ratingKey)
                .putExtra(EXTRA_FROM_START, fromStart)
                .putExtra(EXTRA_LOCAL_FILE, localFile?.absolutePath)
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var stats: TextView
    private lateinit var topBar: android.widget.LinearLayout
    private lateinit var titleView: TextView
    private var item: Metadata? = null
    private var server: PlexClient.Server? = null
    private var tickerJob: Job? = null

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
        val ratingKey = intent.getStringExtra(EXTRA_RATING_KEY) ?: return finish()
        val localFile = intent.getStringExtra(EXTRA_LOCAL_FILE)?.let(::File)?.takeIf { it.exists() }
        val fromStart = intent.getBooleanExtra(EXTRA_FROM_START, false)

        val srv = app.server()
        server = srv
        val meta = if (srv != null) runCatching { app.plex.metadata(srv, ratingKey) }.getOrNull() else null
        item = meta
        titleView.text = when {
            meta == null -> ""
            meta.type == "episode" -> "${meta.grandparentTitle ?: ""} · S${meta.parentIndex ?: 0} E${meta.index ?: 0} · ${meta.title}"
            else -> meta.title
        }

        val headers = srv?.let { app.plex.plexHeaders(it.clientId, it.token) } ?: emptyMap()
        val p = PlaybackEngine.build(this, app.http, app.mediaCache, settings, headers)
        player = p
        playerView.player = p

        val resumeMs = if (fromStart) 0L else meta?.viewOffset ?: 0L
        val mediaItem = when {
            localFile != null -> MediaItem.fromUri(android.net.Uri.fromFile(localFile))
            srv == null || meta == null -> {
                stats.text = "Can't reach the server."
                return
            }
            settings.maxBitrateKbps > 0 -> MediaItem.Builder()
                .setUri(app.plex.transcodeUrl(srv, meta, settings.maxBitrateKbps, 0))
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .build()
            else -> {
                val part = meta.media.firstOrNull()?.parts?.firstOrNull()
                if (part == null) { stats.text = "No playable file."; return }
                MediaItem.Builder()
                    .setUri(app.plex.directUrl(srv, part))
                    .setCustomCacheKey("plex-part-${part.id}")
                    .build()
            }
        }

        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    report("stopped")
                    finish()
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) = report(if (isPlaying) "playing" else "paused")
            override fun onPlayerError(error: PlaybackException) {
                stats.visibility = android.view.View.VISIBLE
                stats.text = "Playback error: ${error.errorCodeName}\n${error.cause?.message ?: ""}"
            }
        })
        p.setMediaItem(mediaItem, resumeMs)
        p.prepare()
        p.playWhenReady = true

        tickerJob = lifecycleScope.launch {
            var n = 0
            while (isActive) {
                updateStats(settings.bufferAheadSeconds, settings.connections)
                if (++n % 10 == 0 && p.isPlaying) report("playing")
                delay(1000)
            }
        }
    }

    private fun updateStats(targetS: Int, connections: Int) {
        val p = player ?: return
        val aheadS = ((p.bufferedPosition - p.currentPosition).coerceAtLeast(0)) / 1000
        val format = p.videoFormat
        val res = format?.let { "${it.width}×${it.height}" } ?: "—"
        val kbps = format?.bitrate?.takeIf { it > 0 }?.let { " · ${it / 1000} kbps" } ?: ""
        stats.text = "Buffered ahead: ${aheadS}s / ${targetS}s\nConnections: $connections\n$res$kbps"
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
        report("stopped")
        tickerJob?.cancel()
        player?.release()
        player = null
        super.onDestroy()
    }
}
