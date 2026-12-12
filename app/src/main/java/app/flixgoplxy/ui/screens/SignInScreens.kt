package app.flixgoplxy.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.flixgoplxy.data.Pin
import app.flixgoplxy.data.PlexResource
import app.flixgoplxy.ui.components.app
import app.flixgoplxy.ui.components.FocusCard
import app.flixgoplxy.ui.theme.Flix
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Logo(modifier: Modifier = Modifier) {
    Text(
        "FlixGo",
        modifier = modifier,
        style = MaterialTheme.typography.headlineLarge.copy(brush = Flix.Accent),
    )
}

@Composable
fun SignInScreen(onSignedIn: () -> Unit) {
    val app = app()
    val context = LocalContext.current
    var pin by remember { mutableStateOf<Pin?>(null) }
    var clientId by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            clientId = app.settings.current().clientId
            var p = app.plex.createPin(clientId)
            pin = p
            val created = System.currentTimeMillis()
            while (true) {
                delay(2000)
                if (System.currentTimeMillis() - created > 14 * 60_000) {
                    p = app.plex.createPin(clientId); pin = p
                }
                val checked = app.plex.checkPin(clientId, p)
                if (!checked.authToken.isNullOrBlank()) {
                    app.settings.setUserToken(checked.authToken)
                    onSignedIn()
                    break
                }
            }
        } catch (e: Exception) {
            error = e.message
        }
    }

    Box(Modifier.fillMaxSize().background(Flix.Background), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 420.dp).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Logo()
            Text("Sign in with your Plex account", style = MaterialTheme.typography.titleMedium)
            val p = pin
            when {
                error != null -> Text("Couldn't reach plex.tv: $error", color = Flix.TextSecondary, textAlign = TextAlign.Center)
                p == null -> CircularProgressIndicator(color = Flix.Cyan)
                else -> {
                    Text("On any device, go to plex.tv/link and enter:", color = Flix.TextSecondary, textAlign = TextAlign.Center)
                    Box(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(Flix.Surface).padding(horizontal = 28.dp, vertical = 14.dp)
                    ) {
                        Text(p.code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 40.sp, letterSpacing = 8.sp)
                    }
                    Text("or", color = Flix.TextSecondary)
                    Button(
                        onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.plex.authUrl(clientId, p)))) },
                        colors = ButtonDefaults.buttonColors(containerColor = Flix.Cyan),
                    ) { Text("Sign in with browser") }
                    Row3Dots()
                }
            }
        }
    }
}

@Composable
private fun Row3Dots() {
    Text("Waiting for sign-in…", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
}

@Composable
fun ServerPickerScreen(onPicked: () -> Unit, onSignOut: () -> Unit) {
    val app = app()
    val scope = rememberCoroutineScope()
    var servers by remember { mutableStateOf<List<PlexResource>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var connecting by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val s = app.settings.current()
            servers = app.plex.servers(s.clientId, s.userToken ?: "")
        } catch (e: Exception) { error = e.message }
    }

    Column(Modifier.fillMaxSize().background(Flix.Background).padding(24.dp)) {
        Logo()
        Spacer(Modifier.height(8.dp))
        Text("Choose a server", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        when {
            error != null -> Text("Couldn't load servers: $error", color = Flix.TextSecondary)
            servers == null -> CircularProgressIndicator(color = Flix.Cyan)
            servers!!.isEmpty() -> Text("No servers on this account.", color = Flix.TextSecondary)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weightFill()) {
                items(servers!!, key = { it.clientIdentifier }) { srv ->
                    FocusCard(onClick = {
                        if (connecting != null) return@FocusCard
                        connecting = srv.clientIdentifier
                        scope.launch {
                            val clientId = app.settings.current().clientId
                            val uri = app.plex.pickConnection(clientId, srv)
                            if (uri != null && srv.accessToken != null) {
                                app.settings.setServer(srv.name, uri, srv.accessToken, srv.clientIdentifier)
                                onPicked()
                            } else {
                                error = "${srv.name} isn't reachable right now."
                            }
                            connecting = null
                        }
                    }) {
                        ListItem(
                            headlineContent = { Text(srv.name) },
                            supportingContent = { Text(if (srv.owned) "Your server" else "Shared with you") },
                            leadingContent = { Icon(Icons.Filled.Dns, null, tint = Flix.Cyan) },
                            trailingContent = {
                                if (connecting == srv.clientIdentifier) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            },
                            colors = ListItemDefaults.colors(containerColor = Flix.Surface),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { scope.launch { app.settings.signOut(); onSignOut() } }, modifier = Modifier.fillMaxWidth()) {
            Text("Sign out")
        }
    }
}

private fun Modifier.weightFill() = this.fillMaxWidth()
