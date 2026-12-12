package app.flixgoplxy.ui.screens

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
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.update.UpdateManager
import app.flixgoplxy.update.UpdateState
import app.flixgoplxy.ui.components.app
import app.flixgoplxy.ui.theme.Flix
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onChangeServer: () -> Unit, onSignOut: () -> Unit) {
    val app = app()
    val scope = rememberCoroutineScope()
    val s by app.settings.flow.collectAsState(initial = null)
    val settings: AppSettings = s ?: return

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Playback", style = MaterialTheme.typography.titleLarge)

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
        SwitchRow("Audio passthrough", settings.audioPassthrough) { scope.launch { app.settings.setAudioPassthrough(it) } }
        Text("Sends Dolby (incl. Atmos, TrueHD) and DTS undecoded to a TV, soundbar or receiver that supports them.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        SwitchRow("Automatic fallback", settings.autoFallback) { scope.launch { app.settings.setAutoFallback(it) } }
        Text("If this device can't play a file, the server converts the audio, or the video too, and playback carries on.",
            style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)

        Spacer(Modifier.height(8.dp))
        Text("Quality", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Original", 20000 to "20 Mbps", 12000 to "12 Mbps", 8000 to "8 Mbps", 4000 to "4 Mbps", 2000 to "2 Mbps").forEach { (kbps, label) ->
                FilterChip(selected = settings.maxBitrateKbps == kbps, onClick = { scope.launch { app.settings.setMaxBitrate(kbps) } }, label = { Text(label) })
            }
        }
        Text("Original plays the file directly. Lower settings ask the server to transcode.", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)

        Spacer(Modifier.height(16.dp))
        Text("Server", style = MaterialTheme.typography.titleLarge)
        Text(settings.serverName ?: "—")
        Text(settings.serverUri ?: "", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
        OutlinedButton(onClick = onChangeServer, modifier = Modifier.fillMaxWidth()) { Text("Change server") }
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
        Text("FlixGoPlxy ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
    }
}

private enum class IntervalUnit(val label: String, val seconds: Long) {
    Seconds("Seconds", 1), Minutes("Minutes", 60), Hours("Hours", 3600), Days("Days", 86400)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdatesSection(settings: AppSettings) {
    val app = app()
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
}

fun updateStatusText(state: UpdateState): String = when (state) {
    UpdateState.Idle -> "Version ${BuildConfig.VERSION_NAME}"
    UpdateState.Checking -> "Checking…"
    is UpdateState.UpToDate -> "Up to date (${BuildConfig.VERSION_NAME})"
    is UpdateState.Available -> "Version ${state.info.versionName} is available."
    is UpdateState.SignedDifferently -> "Version ${state.info.versionName} is available but signed with a different key, so it can't update this install. Uninstall, then install it from the release page."
    is UpdateState.Downloading -> "Downloading ${state.info.versionName}… ${(state.progress * 100).toInt()}%"
    is UpdateState.WaitingForPlayback -> "${state.info.versionName} is ready and installs when playback stops."
    is UpdateState.NeedsPermission -> "${state.info.versionName} is available. Allow FlixGoPlxy to install apps to update."
    is UpdateState.Installing -> "Installing ${state.info.versionName}…"
    is UpdateState.Failed -> state.message
}

/** The button that matches the update state, if one is needed. */
@Composable
fun UpdateActions(state: UpdateState, modifier: Modifier = Modifier) {
    val app = app()
    val context = androidx.compose.ui.platform.LocalContext.current
    when (state) {
        is UpdateState.Available -> androidx.compose.material3.Button(
            onClick = { app.updates.installNow() }, modifier = modifier,
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Flix.Cyan),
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
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Flix.Cyan),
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
    Column(Modifier.padding(vertical = 6.dp)) {
        Text("$title: ${valueLabel(local)}", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = local, onValueChange = { local = it }, onValueChangeFinished = { onCommit(local) },
            valueRange = range, steps = steps,
            colors = SliderDefaults.colors(thumbColor = Flix.Cyan, activeTrackColor = Flix.Cyan),
        )
        Text(help, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
    }
}
