package app.flixgoplxy.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.flixgoplxy.ui.theme.Flix
import kotlinx.coroutines.delay

/** One line in a player menu. */
data class Choice(val id: String, val label: String, val selected: Boolean = false, val detail: String? = null)

/** The menus the player's buttons open. */
enum class Panel(val title: String) {
    AUDIO("Audio"), SUBTITLES("Subtitles"), SETTINGS("Playback settings"), QUALITY("Quality"), SPEED("Playback speed")
}

/** What the controls show; the player activity keeps it up to date. */
class ControlsState {
    var visible by mutableStateOf(true)
    /** Paused by the user (not just waiting for data): the controls stay up. */
    var paused by mutableStateOf(false)
    var title by mutableStateOf("")
    var subtitle by mutableStateOf("")
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
    var hasPrevious by mutableStateOf(false)
    var hasNext by mutableStateOf(false)
    var panel by mutableStateOf<Panel?>(null)
    var infoShown by mutableStateOf(false)
    var autoPlay by mutableStateOf(true)
    var speed by mutableFloatStateOf(1f)
    var qualityKbps by mutableIntStateOf(0)
    var qualityLabel by mutableStateOf("Original")
    var audioLabel by mutableStateOf<String?>(null)
    var subtitleLabel by mutableStateOf("Off")
    /** Bumped on every key press or touch, to keep the controls up for a while. */
    var poke by mutableIntStateOf(0)
    /** Bumped to move focus to Play/Pause (when the controls come up). */
    var focusPlay by mutableIntStateOf(0)
    /** 0–100 while the video is loading (before it starts, or when it stops to buffer); null otherwise. */
    var loadingPercent by mutableStateOf<Int?>(0)
    /** Download speed ("24.3 Mbps"); empty when not known (e.g. playing a download). */
    var netSpeed by mutableStateOf("")
    /** Connections open to the server right now. */
    var connections by mutableIntStateOf(0)
    /** How the video and audio arrive: Direct play, Direct stream or Transcode (see StreamDecision). */
    var videoHow by mutableStateOf("")
    var audioHow by mutableStateOf("")

    fun show() {
        if (!visible) { visible = true; focusPlay++ }
        poke++
    }

    fun hide() { visible = false; panel = null }
}

/** What the buttons do; each player implements it. */
interface ControlsHost {
    fun togglePause()
    fun seekBy(ms: Long)
    fun seekTo(ms: Long)
    fun stop()
    fun previous()
    fun next()
    fun audioChoices(): List<Choice>
    fun pickAudio(id: String)
    fun subtitleChoices(): List<Choice>
    fun pickSubtitle(id: String)
    fun pickQuality(kbps: Int)
    fun pickSpeed(speed: Float)
    fun setAutoPlay(on: Boolean)
    fun toggleInfo()
    fun back()
}

object PlayerChoices {
    val qualities = listOf(0 to "Original", 20_000 to "20 Mbps", 12_000 to "12 Mbps", 8_000 to "8 Mbps", 4_000 to "4 Mbps", 2_000 to "2 Mbps")
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    fun speedLabel(s: Float) = if (s == 1f) "Normal" else "${s.toString().removeSuffix(".0")}×"
    /** "1×", "1.25×". */
    fun speedName(s: Float) = "${s.toString().removeSuffix(".0")}×"
    fun qualityLabel(kbps: Int) = qualities.firstOrNull { it.first == kbps }?.second ?: "${kbps / 1000} Mbps"

    /** "1:02:03" or "4:05". */
    fun clock(ms: Long): String {
        val s = (ms.coerceAtLeast(0) / 1000)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}

private val White = Color.White
private val Dim = Color.White.copy(alpha = 0.7f)

@Composable
fun PlayerControls(state: ControlsState, host: ControlsHost, speedSupported: Boolean = true) {
    val playFocus = remember { FocusRequester() }
    // Hide 3 seconds after the last touch or button press, unless paused or a menu is open.
    // (Also while the video loads or buffers.)
    LaunchedEffect(state.poke, state.paused, state.panel, state.visible) {
        if (state.visible && !state.paused && state.panel == null) {
            delay(3000)
            state.hide()
        }
    }
    LaunchedEffect(state.focusPlay, state.visible, state.panel) {
        if (state.visible && state.panel == null) runCatching { delay(50); playFocus.requestFocus() }
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        detectTapGestures { if (state.visible) state.hide() else state.show() }
    }) {
        AnimatedVisibility(state.visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                // Top: back and title.
                Row(
                    Modifier.fillMaxWidth().align(Alignment.TopStart)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                        .padding(start = 20.dp, end = 280.dp, top = 18.dp, bottom = 36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ControlButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = host::back, state = state)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(state.title, color = White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (state.subtitle.isNotEmpty()) Text(state.subtitle, color = Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // Top right: what the network and the server are doing.
                Column(
                    Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 24.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    val net = listOfNotNull(
                        state.netSpeed.takeIf { it.isNotEmpty() }?.let { "↓ $it" },
                        if (state.connections > 0) "${state.connections} connection${if (state.connections == 1) "" else "s"}" else null,
                    ).joinToString("  ·  ")
                    if (net.isNotEmpty()) Text(net, color = White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (state.videoHow.isNotEmpty()) Text("Video: ${state.videoHow}", color = Dim, fontSize = 13.sp)
                    if (state.audioHow.isNotEmpty()) Text("Audio: ${state.audioHow}", color = Dim, fontSize = 13.sp)
                }
                // Bottom: progress, then the buttons.
                Column(
                    Modifier.fillMaxWidth().align(Alignment.BottomStart)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                        .padding(start = 24.dp, end = 24.dp, top = 48.dp, bottom = 16.dp)
                ) {
                    SeekBar(state, host)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ControlButton(Icons.Filled.SkipPrevious, "Previous episode", enabled = state.hasPrevious, onClick = host::previous, state = state)
                        ControlButton(Icons.Filled.Replay10, "Back 10 seconds", onClick = { host.seekBy(-10_000) }, state = state)
                        ControlButton(
                            if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (state.playing) "Pause" else "Play",
                            big = true, onClick = host::togglePause, state = state, modifier = Modifier.focusRequester(playFocus),
                        )
                        ControlButton(Icons.Filled.Forward30, "Forward 30 seconds", onClick = { host.seekBy(30_000) }, state = state)
                        ControlButton(Icons.Filled.SkipNext, "Next episode", enabled = state.hasNext, onClick = host::next, state = state)
                        ControlButton(Icons.Filled.Stop, "Stop", onClick = host::stop, state = state)
                        Spacer(Modifier.weight(1f))
                        ControlButton(Icons.Filled.Audiotrack, "Audio", onClick = { state.panel = Panel.AUDIO }, state = state)
                        ControlButton(Icons.Filled.Subtitles, "Subtitles", onClick = { state.panel = Panel.SUBTITLES }, state = state)
                        ControlButton(Icons.Filled.Tune, "Playback settings", onClick = { state.panel = Panel.SETTINGS }, state = state)
                        ControlButton(Icons.Filled.Info, "Playback info", selected = state.infoShown, onClick = host::toggleInfo, state = state)
                    }
                }
            }
        }
        AnimatedVisibility(state.loadingPercent != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            LoadingCircle(state.loadingPercent ?: 0)
        }
        AnimatedVisibility(
            state.panel != null, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        ) {
            val panel = state.panel ?: return@AnimatedVisibility
            PanelView(panel, menuFor(panel, state, host, speedSupported), state) { choice -> pick(panel, choice, state, host) }
        }
    }
}

private fun menuFor(panel: Panel, state: ControlsState, host: ControlsHost, speedSupported: Boolean): List<Choice> = when (panel) {
    Panel.AUDIO -> host.audioChoices()
    Panel.SUBTITLES -> host.subtitleChoices()
    Panel.SETTINGS -> listOfNotNull(
        Choice("quality", "Quality", detail = state.qualityLabel),
        if (speedSupported) Choice("speed", "Playback speed", detail = PlayerChoices.speedLabel(state.speed)) else null,
        Choice("audio", "Audio", detail = state.audioLabel ?: "—"),
        Choice("subtitles", "Subtitles", detail = state.subtitleLabel),
        Choice("autoplay", "Auto play next episode", selected = state.autoPlay, detail = if (state.autoPlay) "On" else "Off"),
    )
    Panel.QUALITY -> PlayerChoices.qualities.map { (k, l) -> Choice(k.toString(), l, selected = k == state.qualityKbps) }
    Panel.SPEED -> PlayerChoices.speeds.map { Choice(it.toString(), PlayerChoices.speedLabel(it), selected = it == state.speed) }
}

private fun pick(panel: Panel, c: Choice, state: ControlsState, host: ControlsHost) {
    when (panel) {
        Panel.AUDIO -> { host.pickAudio(c.id); state.panel = null }
        Panel.SUBTITLES -> { host.pickSubtitle(c.id); state.panel = null }
        Panel.QUALITY -> { host.pickQuality(c.id.toInt()); state.panel = null }
        Panel.SPEED -> { host.pickSpeed(c.id.toFloat()); state.panel = null }
        Panel.SETTINGS -> when (c.id) {
            "quality" -> state.panel = Panel.QUALITY
            "speed" -> state.panel = Panel.SPEED
            "audio" -> state.panel = Panel.AUDIO
            "subtitles" -> state.panel = Panel.SUBTITLES
            "autoplay" -> host.setAutoPlay(!state.autoPlay)
        }
    }
    state.poke++
}

/** A spinning ring with how much of the video has loaded, in the middle of the screen. */
@Composable
fun LoadingCircle(percent: Int) {
    Box(Modifier.size(120.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier.size(104.dp),
            color = Flix.Primary,
            strokeWidth = 6.dp,
            trackColor = Color.White.copy(alpha = 0.15f),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${percent.coerceIn(0, 100)}%", color = White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text("Loading", color = Dim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PanelView(panel: Panel, items: List<Choice>, state: ControlsState, onPick: (Choice) -> Unit) {
    val first = remember(panel) { FocusRequester() }
    LaunchedEffect(panel) { runCatching { delay(80); first.requestFocus() } }
    Column(
        Modifier.width(360.dp).fillMaxHeight()
            .background(Color(0xF0101318))
            .padding(vertical = 24.dp)
    ) {
        Text(panel.title, color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        if (items.isEmpty()) Text("Nothing to choose here.", color = Dim, modifier = Modifier.padding(24.dp))
        LazyColumn {
            itemsIndexed(items, key = { _, c -> c.id }) { i, c ->
                val source = remember { MutableInteractionSource() }
                val focused by source.collectIsFocusedAsState()
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (focused) Flix.Primary.copy(alpha = 0.85f) else Color.Transparent)
                        .clickable(interactionSource = source, indication = null) { onPick(c) }
                        .onKeyEvent { state.poke++; false }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(28.dp)) {
                        if (c.selected && panel != Panel.SETTINGS) Icon(Icons.Filled.Check, null, tint = White, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(c.label, color = White, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (c.detail != null) Text(c.detail, color = if (focused) White else Dim, fontSize = 14.sp, maxLines = 1)
                    if (panel == Panel.SETTINGS && c.id != "autoplay")
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Dim, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    state: ControlsState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    big: Boolean = false,
    selected: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val size = if (big) 56.dp else 46.dp
    Box(
        modifier
            .padding(horizontal = 4.dp)
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    focused -> Flix.Primary
                    big -> White.copy(alpha = 0.16f)
                    selected -> White.copy(alpha = 0.12f)
                    else -> Color.Transparent
                }
            )
            .then(if (focused) Modifier.border(2.dp, White.copy(alpha = 0.8f), CircleShape) else Modifier)
            .clickable(enabled = enabled, interactionSource = source, indication = null) { state.poke++; onClick() }
            .onKeyEvent { state.poke++; false },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = when {
            !enabled -> White.copy(alpha = 0.3f)
            selected && !focused -> Flix.Primary
            else -> White
        }, modifier = Modifier.size(if (big) 34.dp else 26.dp))
    }
}

/** The progress line: Left and Right step back 10 s and on 30 s while it has focus; tap to jump. */
@Composable
private fun SeekBar(state: ControlsState, host: ControlsHost) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val dur = state.durationMs
    val frac = if (dur > 0) (state.positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val buf = if (dur > 0) (state.bufferedMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Column {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(24.dp)
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    state.poke++
                    when (e.key) {
                        Key.DirectionLeft -> { host.seekBy(-10_000); true }
                        Key.DirectionRight -> { host.seekBy(30_000); true }
                        else -> false
                    }
                }
                .focusable(interactionSource = source)
                .pointerInput(dur) {
                    detectTapGestures { o -> if (dur > 0) { state.poke++; host.seekTo((o.x / size.width * dur).toLong()) } }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val w = maxWidth
            val h = if (focused) 8.dp else 5.dp
            Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(4.dp)).background(White.copy(alpha = 0.18f)))
            // Loaded ahead of the playhead.
            Box(Modifier.width(w * buf).height(h).clip(RoundedCornerShape(4.dp)).background(White.copy(alpha = 0.6f)))
            Box(Modifier.width(w * frac).height(h).clip(RoundedCornerShape(4.dp)).background(Flix.Accent))
            Box(
                Modifier.padding(start = (w * frac - 8.dp).coerceAtLeast(0.dp)).size(if (focused) 18.dp else 14.dp)
                    .clip(CircleShape).background(White)
            )
        }
        Row(Modifier.fillMaxWidth()) {
            Text(PlayerChoices.clock(state.positionMs), color = White, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            // Playback speed and how much is loaded ahead.
            val ahead = (state.bufferedMs - state.positionMs).coerceAtLeast(0)
            Text("Speed ${PlayerChoices.speedName(state.speed)}  ·  ${PlayerChoices.clock(ahead)} loaded ahead", color = Dim, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(if (dur > 0) "-" + PlayerChoices.clock(dur - state.positionMs) else "", color = Dim, fontSize = 13.sp)
        }
    }
}
