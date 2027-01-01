package app.flixgoplxy.ui.screens

import app.flixgoplxy.data.MetadataCache
import app.flixgoplxy.player.ExternalPlayers
import app.flixgoplxy.player.PlayerInstaller
import app.flixgoplxy.player.MpvConfig
import kotlinx.coroutines.launch
import app.flixgoplxy.ui.components.WhatsNewDialog
import app.flixgoplxy.data.WhatsNew
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.flixgoplxy.BuildConfig
import app.flixgoplxy.data.AppSettings
import app.flixgoplxy.data.Directory
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import app.flixgoplxy.data.LibraryOrder
import app.flixgoplxy.ui.components.Load
import app.flixgoplxy.ui.components.rememberSavedLoad
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.update.UpdateManager
import app.flixgoplxy.update.UpdateState
import app.flixgoplxy.ui.components.app
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import app.flixgoplxy.ui.theme.Flix
import app.flixgoplxy.ui.components.PrimaryButton
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onChangeServer: () -> Unit, onSignOut: () -> Unit, onSwitchService: () -> Unit = onSignOut) {
    val app = app()
    val scope = rememberCoroutineScope()
    val s by app.settings.flow.collectAsState(initial = null)
    val settings: AppSettings = s ?: return

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Appearance", style = MaterialTheme.typography.titleLarge)
        ThemePicker(settings.theme) { id -> scope.launch { app.settings.setTheme(id) } }
        SwitchRow("Descriptions on posters", settings.posterInfo) { scope.launch { app.settings.setPosterInfo(it) } }
        Text("Shows the year, age rating, length, score and plot over a poster when you stay on it for a moment. On a touch screen, press and hold a poster.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)

        Spacer(Modifier.height(16.dp))
        Text("Playback", style = MaterialTheme.typography.titleLarge)
        PlayerPicker(settings.player)

        SettingSlider(
            title = "Buffer ahead",
            valueLabel = { "${it.toInt()} s" },
            help = "How much video to load ahead of what you're watching. More = smoother on shaky connections.",
            value = settings.bufferAheadSeconds.toFloat(), range = 30f..300f, steps = 26,
        ) { scope.launch { app.settings.setBufferAhead(it.toInt()) } }

        SettingSlider(
            title = "Parallel connections",
            valueLabel = { "${it.toInt()}" },
            help = "Connections used at once for streaming and downloads. Helps on remote or throttled links; 4–8 is a good range.",
            value = settings.connections.toFloat(), range = 1f..16f, steps = 14,
        ) { scope.launch { app.settings.setConnections(it.toInt()) } }

        SettingSlider(
            title = "Buffer memory limit",
            valueLabel = { "${it.toInt()} MB" },
            help = "Caps RAM used by the buffer. With the disk buffer on, the rest of the target is kept on storage instead.",
            value = settings.maxBufferMb.toFloat(), range = 64f..1024f, steps = 14,
        ) { scope.launch { app.settings.setMaxBufferMb(it.toInt()) } }

        SwitchRow("Disk buffer for 4K", settings.diskBuffer) { scope.launch { app.settings.setDiskBuffer(it) } }
        Text("Downloads the buffer-ahead target to storage, so high-bitrate 4K still gets the full time ahead.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        SwitchRow("Match frame rate", settings.matchFrameRate) { scope.launch { app.settings.setMatchFrameRate(it) } }
        Text("Switches the TV to the video's frame rate while playing (films at 24 Hz), so motion is smooth instead of juddering. On Fire TV, also turn on Settings → Display & Sounds → Display → Match Original Frame Rate. The screen may go dark for a moment as it switches.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        SwitchRow("Audio passthrough", settings.audioPassthrough) { scope.launch { app.settings.setAudioPassthrough(it) } }
        Text("Sends Dolby (incl. Atmos, TrueHD) and DTS undecoded to a TV, soundbar or receiver that supports them.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        SwitchRow("Automatic fallback", settings.autoFallback) { scope.launch { app.settings.setAutoFallback(it) } }
        Text("If this device can't play a file, the server converts the audio, or the video too, and playback carries on.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        SwitchRow("mpv for difficult files", settings.useMpv) { scope.launch { app.settings.setUseMpv(it) } }
        Text("Files the main player can't decode (such as Dolby Vision profile 5, VC-1 or old DivX) open in the built-in mpv player before asking the server to convert them.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)

        Spacer(Modifier.height(8.dp))
        Text("Quality", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Original", 20000 to "20 Mbps", 12000 to "12 Mbps", 8000 to "8 Mbps", 4000 to "4 Mbps", 2000 to "2 Mbps").forEach { (kbps, label) ->
                FilterChip(selected = if (settings.forceOriginal) kbps == 0 else settings.maxBitrateKbps == kbps,
                    enabled = !settings.forceOriginal,
                    onClick = { scope.launch { app.settings.setMaxBitrate(kbps) } }, label = { Text(label) })
            }
        }
        Text("Original plays the file directly. Lower settings ask the server to convert it to that bitrate. You can still change it for one video from the player's settings.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        SwitchRow("Always play the original file", settings.forceOriginal) { scope.launch { app.settings.setForceOriginal(it) } }
        Text("Never ask the server to convert, even if this device has trouble with the file. If it can't be played here (and mpv can't either), you get a message instead.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        SwitchRow("4K this device can't play: convert to 1080p", settings.convertTooBig) { scope.launch { app.settings.setConvertTooBig(it) } }
        Text("When this device has no hardware decoder for a 4K file, the server sends it in 1080p so it plays smoothly, even with \"Always play the original file\" on. Everything else still plays as the original.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        SwitchRow("Keep original audio", settings.keepAudio) { scope.launch { app.settings.setKeepAudio(it) } }
        Text("When the server converts the video (a lower quality, or a file this device can't play), the audio is copied exactly as it is, so Dolby, DTS and Atmos stay intact. Audio this device can't play goes to mpv instead of being converted.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)

        SwitchRow("Use your local network", settings.localStreaming) { scope.launch { app.settings.setLocalStreaming(it) } }
        Text("When this device is on the same network as the server, videos, pictures and library information come straight from the server's local address instead of going out to your domain and back, so 4K starts and pages load much faster. If that address doesn't answer, the usual one is used.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)

        Spacer(Modifier.height(16.dp))
        LibraryOrderSection(settings.serverId)

        Spacer(Modifier.height(16.dp))
        Text("Server", style = MaterialTheme.typography.titleLarge)
        if (BuildConfig.MULTI_SERVER) Text("${ServerKind.of(settings.serverKind).label} server", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        Text(settings.serverName ?: "—")
        Text(settings.serverUri ?: "", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        OutlinedButton(onClick = onChangeServer, modifier = Modifier.fillMaxWidth()) { Text("Change server") }
        // Beta: back to the first screen, to open Plex, Jellyfin or Emby (each stays signed in).
        if (BuildConfig.MULTI_SERVER) OutlinedButton(
            onClick = { MetadataCache.clear(); onSwitchService() },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Switch servers (Plex, Emby, Jellyfin)") }
        OutlinedButton(onClick = { scope.launch { app.settings.signOut(); onSignOut() } }, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }

        Spacer(Modifier.height(16.dp))
        UpdatesSection(settings)

        Spacer(Modifier.height(16.dp))
        val errors by Diagnostics.entries.collectAsState()
        Text("Recent errors", style = MaterialTheme.typography.titleLarge)
        if (errors.isEmpty()) {
            Text("None", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        } else {
            Text("If something isn't loading, these say why. Screenshot this if you need help.",
                style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
            errors.forEach { e ->
                Text("${e.time}  ${e.what}", style = MaterialTheme.typography.labelMedium)
                Text(e.detail, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
            }
            OutlinedButton(onClick = { Diagnostics.clear() }) { Text("Clear") }
        }

        Spacer(Modifier.height(16.dp))
        Text("StreamGo ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
    }
}

private enum class IntervalUnit(val label: String, val seconds: Long) {
    Seconds("Seconds", 1), Minutes("Minutes", 60), Hours("Hours", 3600), Days("Days", 86400)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdatesSection(settings: AppSettings) {
    val app = app()
    if (app.isStoreBuild) {
        Text("Updates", style = MaterialTheme.typography.titleLarge)
        Text("Version ${BuildConfig.VERSION_NAME}. Updates come from the Amazon Appstore.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val state by app.updates.state.collectAsState()

    Text("Updates", style = MaterialTheme.typography.titleLarge)

    SwitchRow("Check for updates automatically", settings.autoUpdate) { on ->
        scope.launch { app.settings.setAutoUpdate(on) }
    }

    if (settings.autoUpdate) {
        // Show the stored interval in the largest unit that fits exactly (e.g. 7200 s -> 2 hours).
        val stored = settings.updateIntervalSeconds
        val initialUnit = IntervalUnit.entries.last { stored % it.seconds == 0L }
        var unit by remember(stored) { mutableStateOf(initialUnit) }
        var text by remember(stored) { mutableStateOf((stored / initialUnit.seconds).toString()) }
        val amount = text.toLongOrNull()
        val total = amount?.times(unit.seconds)
        val valid = total != null && total >= UpdateManager.MIN_INTERVAL_SECONDS

        Text("Check every", style = MaterialTheme.typography.titleMedium)
        androidx.compose.foundation.layout.Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = text,
                onValueChange = { v ->
                    text = v.filter(Char::isDigit).take(6)
                    val t = text.toLongOrNull()?.times(unit.seconds)
                    if (t != null && t >= UpdateManager.MIN_INTERVAL_SECONDS) scope.launch { app.settings.setUpdateInterval(t) }
                },
                singleLine = true,
                isError = !valid,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                modifier = Modifier.width(110.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IntervalUnit.entries.forEach { u ->
                    FilterChip(selected = unit == u, onClick = {
                        unit = u
                        val t = text.toLongOrNull()?.times(u.seconds)
                        if (t != null && t >= UpdateManager.MIN_INTERVAL_SECONDS) scope.launch { app.settings.setUpdateInterval(t) }
                    }, label = { Text(u.label) })
                }
            }
        }
        Text(
            if (valid) "Checks while the app is open. Never interrupts playback." else "Minimum is ${UpdateManager.MIN_INTERVAL_SECONDS} seconds.",
            style = MaterialTheme.typography.labelMedium,
            color = if (valid) Flix.TextSecondary else MaterialTheme.colorScheme.error,
        )
    }

    SwitchRow("Install updates automatically", settings.autoInstall) { on ->
        scope.launch { app.settings.setAutoInstall(on) }
    }
    Text(
        if (settings.autoInstall) "New versions download and install on their own."
        else "You'll see an Install update button when a new version is out.",
        style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary,
    )

    Spacer(Modifier.height(8.dp))
    Text(updateStatusText(state), style = MaterialTheme.typography.bodyMedium)
    UpdateActions(state, Modifier.fillMaxWidth())
    OutlinedButton(onClick = { app.updates.checkNow() }, modifier = Modifier.fillMaxWidth()) { Text("Check for updates now") }
    val notes = androidx.compose.runtime.remember { WhatsNew.bundled(context).filter { it.changes.isNotEmpty() } }
    var showNotes by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (notes.isNotEmpty()) {
        OutlinedButton(onClick = { showNotes = true }, modifier = Modifier.fillMaxWidth()) { Text("What's new") }
    }
    if (showNotes) WhatsNewDialog(notes, onDismiss = { showNotes = false }, title = "Recent updates")
}

fun updateStatusText(state: UpdateState): String = when (state) {
    UpdateState.Idle -> "Version ${BuildConfig.VERSION_NAME}"
    UpdateState.Checking -> "Checking…"
    is UpdateState.UpToDate -> "Up to date (${BuildConfig.VERSION_NAME})"
    is UpdateState.Available -> "Version ${state.info.versionName} is available."
    is UpdateState.SignedDifferently -> "Version ${state.info.versionName} is available but signed with a different key, so it can't update this install. Uninstall, then install it from the release page."
    is UpdateState.Downloading -> "Downloading ${state.info.versionName}… ${(state.progress * 100).toInt()}%"
    is UpdateState.WaitingForPlayback -> "${state.info.versionName} is ready and installs when playback stops."
    is UpdateState.NeedsPermission -> "${state.info.versionName} is available. Allow StreamGo to install apps to update."
    is UpdateState.Installing -> "Installing ${state.info.versionName}…"
    is UpdateState.Failed -> state.message
}

/** The button that matches the update state, if one is needed. */
@Composable
fun UpdateActions(state: UpdateState, modifier: Modifier = Modifier) {
    val app = app()
    val context = androidx.compose.ui.platform.LocalContext.current
    when (state) {
        is UpdateState.Available -> PrimaryButton(
            onClick = { app.updates.installNow() }, modifier = modifier,
        ) { Text("Install update ${state.info.versionName}") }
        is UpdateState.NeedsPermission -> OutlinedButton(onClick = { context.startActivity(app.updates.permissionIntent()) }, modifier = modifier) {
            Text("Allow installing updates")
        }
        is UpdateState.SignedDifferently -> OutlinedButton(onClick = { context.startActivity(app.updates.releasePageIntent(state.info)) }, modifier = modifier) {
            Text("Open release page")
        }
        else -> {}
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(
            checked = checked, onCheckedChange = onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Flix.Primary),
        )
    }
}

@Composable
private fun SettingSlider(
    title: String,
    valueLabel: (Float) -> String,
    help: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onCommit: (Float) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value) }
    // TV remotes: the whole row takes focus (with a highlight), and left/right move it a step.
    // The slider itself only handles touch, so focus never gets stuck inside it.
    val step = (range.endInclusive - range.start) / (steps + 1)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    Column(
        Modifier
            .padding(vertical = 4.dp)
            .clip(shape)
            .then(if (focused) Modifier.border(2.dp, Flix.Accent, shape).background(Flix.Primary.copy(alpha = 0.08f)) else Modifier)
            .onPreviewKeyEvent { e ->
                val dir = when (e.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> 0
                }
                if (dir == 0) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    val next = (local + dir * step).coerceIn(range.start, range.endInclusive)
                    if (next != local) {
                        local = next
                        onCommit(next)
                    }
                }
                true
            }
            .focusable(interactionSource = interaction)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text("$title: ${valueLabel(local)}", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = local, onValueChange = { local = it }, onValueChangeFinished = { onCommit(local) },
            valueRange = range, steps = steps,
            colors = SliderDefaults.colors(thumbColor = Flix.Primary, activeTrackColor = Flix.Primary),
            modifier = Modifier.focusProperties { canFocus = false },
        )
        Text(
            if (focused) "$help  ◀ ▶ to change" else help,
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary,
        )
    }
}


/** A swatch per theme: its background, accent and gloss, so you can see it before picking. */
@Composable
fun ThemePicker(selected: String, onPick: (String) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(app.flixgoplxy.ui.theme.Themes.all.size) { i ->
            val t = app.flixgoplxy.ui.theme.Themes.all[i]
            val on = t.id == selected
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
            val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            Column(
                Modifier
                    .width(150.dp)
                    .androidx_selectable(on, interaction) { onPick(t.id) }
                    .semantics { contentDescription = "${t.name} theme" + if (on) ", selected" else "" },
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(86.dp)
                        .clip(shape)
                        .background(t.background)
                        .background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(t.glowA, androidx.compose.ui.graphics.Color.Transparent)))
                        .border(if (on || focused) 2.5.dp else 1.dp,
                            if (on || focused) androidx.compose.ui.graphics.Brush.linearGradient(listOf(t.primary, t.secondary))
                            else androidx.compose.ui.graphics.SolidColor(t.outline), shape),
                ) {
                    // Mini card and button in the theme's own colours.
                    Box(Modifier.padding(10.dp).size(30.dp, 42.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(t.cardRadius / 3))
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFF60A5FA), androidx.compose.ui.graphics.Color(0xFF312E81)))))
                    Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).size(64.dp, 22.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(minOf(t.buttonRadius, 11.dp)))
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(t.primary, t.secondary)))
                        .then(if (t.glossy) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to androidx.compose.ui.graphics.Color.White.copy(alpha = t.gloss), 0.5f to androidx.compose.ui.graphics.Color.Transparent)) else Modifier))
                    if (on) Icon(Icons.Filled.Check, null, tint = t.primary, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp))
                }
                Text(t.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                Text(t.description, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary, maxLines = 2)
            }
        }
    }
}

private fun Modifier.androidx_selectable(selected: Boolean, interaction: androidx.compose.foundation.interaction.MutableInteractionSource, onClick: () -> Unit) =
    this.selectable(selected = selected, interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)

/**
 * Settings > Video player: StreamGo's own player, the built-in mpv, or another player app.
 * Choosing an app that isn't on this device downloads it and asks Android to install it.
 */
@Composable
private fun PlayerPicker(chosen: String) {
    val app = app()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val installing by PlayerInstaller.status.collectAsState()
    // Checked again whenever this screen comes back (e.g. from Android's install screen).
    var checks by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    val installed = remember(checks, installing) {
        ExternalPlayers.APPS.associate { it.id to ExternalPlayers.isInstalled(context, it.pkg) }
    }
    Spacer(Modifier.height(8.dp))
    Text("Video player", style = MaterialTheme.typography.titleMedium)
    Text(if (app.isStoreBuild) "Which player plays your videos. If you choose an app that isn't on this device, its Appstore page opens so you can get it."
        else "Which player plays your videos. If you choose an app that isn't on this device, StreamGo downloads it from its makers and Android asks you to confirm the install.",
        style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
    val options = buildList {
        add(Triple(ExternalPlayers.AUTO, "StreamGo (recommended)",
            "StreamGo's own player. Files it can't play go to mpv or are converted by the server, and you get its controls, quality and audio choices."))
        if (MpvConfig.isSupported())
            add(Triple(ExternalPlayers.BUILT_IN_MPV, "mpv (built in)", "Every video plays in the mpv player inside StreamGo. Nothing to install."))
        ExternalPlayers.APPS.forEach { p ->
            val state = installing[p.id] ?: if (installed[p.id] == true) "Installed"
                else if (app.isStoreBuild) "Not installed. Choose it to get it from the Appstore." else "Not installed. Choose it to install."
            add(Triple(p.id, p.name, "${p.about} $state"))
        }
    }
    options.forEach { (id, name, about) ->
        val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .androidx_selectable(chosen == id, interaction) {
                    scope.launch { app.settings.setPlayer(id) }
                    val ext = ExternalPlayers.byId(id)
                    if (ext != null && installed[id] != true) {
                        if (app.isStoreBuild) ExternalPlayers.openStorePage(context, ext) else PlayerInstaller.install(context, ext)
                    }
                }
                .padding(vertical = 6.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            androidx.compose.material3.RadioButton(selected = chosen == id, onClick = null)
            Column(Modifier.padding(start = 8.dp).weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(about, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
            }
        }
    }
    val ext = ExternalPlayers.byId(chosen)
    if (ext != null) {
        Text(
            "Videos open in ${ext.name}, starting where you left off, and StreamGo saves where you stop when you come back. " +
                "StreamGo's player settings below (quality, buffering, mpv, conversion) don't apply, and downloaded videos still play in StreamGo." +
                if (installed[ext.id] != true) " Until ${ext.name} is installed, videos play in StreamGo." else "",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary,
        )
    }
    Spacer(Modifier.height(8.dp))
}

/** Settings > Library order: move libraries up and down; the Library tab follows it. */
@Composable
private fun LibraryOrderSection(serverId: String?) {
    val app = app()
    val scope = rememberCoroutineScope()
    val sections = rememberSavedLoad(
        "sections", kotlinx.serialization.builtins.ListSerializer(Directory.serializer()), Unit,
    ) { a, server -> a.plex.sections(server) }
    val order by remember(serverId) { app.settings.libraryOrder(serverId) }.collectAsState(initial = emptyList())
    Text("Library order", style = MaterialTheme.typography.titleLarge)
    val list = (sections as? Load.Ready<List<Directory>>)?.value
    if (list == null) {
        Text(if (sections is Load.Failed) "Couldn't load your libraries." else "Loading…",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        return
    }
    val ordered = LibraryOrder.apply(list, order) { it.key }
    Text("The order of your libraries in the Library tab. Use the arrows to move one up or down.",
        style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
    fun move(from: Int, to: Int) = scope.launch {
        app.settings.setLibraryOrder(serverId, LibraryOrder.move(ordered, from, to).map { it.key })
    }
    ordered.forEachIndexed { i, d ->
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("${i + 1}.  ${d.title}", modifier = Modifier.weight(1f))
            androidx.compose.material3.IconButton(onClick = { move(i, i - 1) }, enabled = i > 0) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowUp, "Move ${d.title} up")
            }
            androidx.compose.material3.IconButton(onClick = { move(i, i + 1) }, enabled = i < ordered.lastIndex) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, "Move ${d.title} down")
            }
        }
    }
    if (order.isNotEmpty()) {
        OutlinedButton(onClick = { scope.launch { app.settings.resetLibraryOrder(serverId) } }) { Text("Reset to the server's order") }
    }
}
