package app.flixgoplxy.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.flixgoplxy.data.PlexClient
import app.flixgoplxy.ui.components.FocusCard
import app.flixgoplxy.ui.components.PrimaryButton
import app.flixgoplxy.ui.components.app
import app.flixgoplxy.ui.theme.Flix
import kotlinx.coroutines.launch

/** The kinds of server the beta build can sign in to, in the order the first screen shows them. */
enum class ServerKind(val id: String, val label: String) {
    Emby(PlexClient.KIND_EMBY, "Emby"),
    Plex(PlexClient.KIND_PLEX, "Plex"),
    Jellyfin(PlexClient.KIND_JELLYFIN, "Jellyfin");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: Plex
    }
}

/**
 * The beta build's first screen, every time it starts: a tile for each kind of server (a
 * picture with its name underneath, and whether it's signed in: [signedIn] is kind -> server
 * name). Starts on [start], the one used last. The pictures are StreamGo's own, in each
 * service's colours, not their logos.
 */
@Composable
fun ServerChooserScreen(onPick: (ServerKind) -> Unit, signedIn: Map<String, String> = emptyMap(), start: ServerKind = ServerKind.Plex) {
    val startFocus = remember { FocusRequester() }
    LaunchedEffect(start) { runCatching { startFocus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Flix.Background), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 720.dp).padding(24.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Logo()
            Text("Which would you like to open?", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Top) {
                ServerKind.entries.forEach { kind ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FocusCard(
                            onClick = { onPick(kind) },
                            modifier = Modifier
                                .size(120.dp)
                                .semantics { contentDescription = kind.label }
                                .then(if (kind == start) Modifier.focusRequester(startFocus) else Modifier),
                        ) { ServerIcon(kind, Modifier.fillMaxSize()) }
                        Text(kind.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
                        Text(chooserNote(kind, signedIn), style = MaterialTheme.typography.bodySmall, color = Flix.TextSecondary,
                            textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.widthIn(max = 140.dp))
                    }
                }
            }
            Text("You can switch later from Settings.", color = Flix.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Under a tile: the server it's signed in to, or how to sign in. */
fun chooserNote(kind: ServerKind, signedIn: Map<String, String>): String {
    val name = signedIn[kind.id] ?: return if (kind == ServerKind.Plex) "Sign in with a code" else "Sign in with your server"
    return name.ifBlank { "Signed in" }
}

/** StreamGo's own picture for each kind of server. */
@Composable
fun ServerIcon(kind: ServerKind, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        when (kind) {
            ServerKind.Plex -> {
                drawRect(Brush.linearGradient(listOf(Color(0xFFF5B82E), Color(0xFFD98A00)), Offset.Zero, Offset(size.width, size.height)))
                playTriangle(Color.White, 0.36f)
            }
            ServerKind.Jellyfin -> {
                drawRect(Brush.linearGradient(listOf(Color(0xFFAA5CC3), Color(0xFF00A4DC)), Offset.Zero, Offset(size.width, size.height)))
                // Three nested arches.
                val c = Offset(size.width / 2, size.height * 0.68f)
                listOf(0.34f, 0.24f, 0.14f).forEach { r ->
                    val rad = size.minDimension * r
                    drawArc(Color.White, 180f, 180f, false, Offset(c.x - rad, c.y - rad), Size(rad * 2, rad * 2),
                        style = Stroke(size.minDimension * 0.055f, cap = StrokeCap.Round))
                }
                drawCircle(Color.White, size.minDimension * 0.045f, c)
            }
            ServerKind.Emby -> {
                drawRect(Brush.linearGradient(listOf(Color(0xFF6CCB5F), Color(0xFF2E8B3A)), Offset.Zero, Offset(size.width, size.height)))
                drawCircle(Color.White, size.minDimension * 0.30f, style = Stroke(size.minDimension * 0.06f))
                playTriangle(Color.White, 0.22f)
            }
        }
    }
}

private fun DrawScope.playTriangle(color: Color, scale: Float) {
    val s = size.minDimension * scale
    val cx = size.width / 2 + s * 0.12f
    val cy = size.height / 2
    drawPath(Path().apply {
        moveTo(cx - s * 0.5f, cy - s * 0.6f)
        lineTo(cx + s * 0.6f, cy)
        lineTo(cx - s * 0.5f, cy + s * 0.6f)
        close()
    }, color)
}

/** Sign-in for a Jellyfin or Emby server: its address, a user name and a password. */
@Composable
fun JellyfinSignInScreen(kind: ServerKind, onSignedIn: () -> Unit, onBack: () -> Unit) {
    val app = app()
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy || address.isBlank() || user.isBlank()) return
        busy = true; error = null
        scope.launch {
            try {
                app.signInJellyfin(kind.id, address, user.trim(), password)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { onSignedIn() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = signInProblem(kind, e)
            } finally {
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Flix.Background), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).padding(28.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ServerIcon(kind, Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)))
            Text("Sign in to your ${kind.label} server", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            OutlinedTextField(
                value = address, onValueChange = { address = it.trim() }, singleLine = true,
                label = { Text("Server address") },
                placeholder = { Text("192.168.1.20:8096") },
                supportingText = { Text("As you'd type it in a browser, e.g. http://192.168.1.20:8096 or https://media.example.com") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = user, onValueChange = { user = it }, singleLine = true,
                label = { Text("User name") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it }, singleLine = true,
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, color = Flix.TextSecondary, textAlign = TextAlign.Center) }
            if (busy) CircularProgressIndicator(color = Flix.Primary)
            else PrimaryButton(onClick = { submit() }, enabled = address.isNotBlank() && user.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text("Sign in")
            }
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Choose another kind of server") }
        }
    }
}

/** A plain description of why signing in didn't work. */
fun signInProblem(kind: ServerKind, e: Exception): String {
    val m = e.message.orEmpty()
    return when {
        "HTTP 401" in m || "HTTP 403" in m -> "The user name or password wasn't accepted."
        "HTTP 404" in m -> "That address didn't answer like a ${kind.label} server. Check the address and port."
        e is java.net.UnknownHostException -> "Couldn't find that address. Check it's typed correctly."
        e is java.net.ConnectException || e is java.net.SocketTimeoutException -> "Couldn't reach the server. Check the address and port, and that it's switched on."
        e is javax.net.ssl.SSLException -> "The secure connection failed. Try http:// instead of https://, or check the certificate."
        e is kotlinx.serialization.SerializationException || e is IllegalArgumentException -> "That address didn't answer like a ${kind.label} server."
        else -> "Couldn't sign in: ${m.ifBlank { e.javaClass.simpleName }}"
    }
}
