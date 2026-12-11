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
            help = "Caps RAM used by the buffer. Very high-bitrate files may buffer less than the target time to stay under this.",
            value = settings.maxBufferMb.toFloat(), range = 64f..1024f, steps = 14,
        ) { scope.launch { app.settings.setMaxBufferMb(it.toInt()) } }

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
        UpdatesSection(settings.autoUpdate)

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

@Composable
private fun UpdatesSection(autoUpdate: Boolean) {
    val app = app()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val state by app.updates.state.collectAsState()
    Text("Updates", style = MaterialTheme.typography.titleLarge)
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text("Install updates automatically", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(
            checked = autoUpdate,
            onCheckedChange = { scope.launch { app.settings.setAutoUpdate(it) } },
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Flix.Cyan),
        )
    }
    Text("Checks every ${UpdateManager.POLL_SECONDS} s while the app is open. Never interrupts playback.",
        style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
    val status = when (val s = state) {
        UpdateState.Idle -> "Version ${BuildConfig.VERSION_NAME}"
        UpdateState.Checking -> "Checking…"
        is UpdateState.UpToDate -> "Up to date (${BuildConfig.VERSION_NAME})"
        is UpdateState.Downloading -> "Downloading ${s.info.versionName}… ${(s.progress * 100).toInt()}%"
        is UpdateState.WaitingForPlayback -> "${s.info.versionName} ready, installs when playback stops"
        is UpdateState.NeedsPermission -> "${s.info.versionName} available. Allow FlixGoPlxy to install apps to update."
        is UpdateState.Installing -> "Installing ${s.info.versionName}…"
        is UpdateState.Failed -> s.message
    }
    Text(status, style = MaterialTheme.typography.bodyMedium)
    if (state is UpdateState.NeedsPermission) {
        OutlinedButton(onClick = { context.startActivity(app.updates.permissionIntent()) }, modifier = Modifier.fillMaxWidth()) {
            Text("Allow installing updates")
        }
    }
    OutlinedButton(onClick = { app.updates.checkNow() }, modifier = Modifier.fillMaxWidth()) { Text("Check for updates") }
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
