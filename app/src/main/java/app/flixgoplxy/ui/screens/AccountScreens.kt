package app.flixgoplxy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.flixgoplxy.data.HomeUser
import app.flixgoplxy.ui.components.FocusCard
import app.flixgoplxy.ui.components.app
import app.flixgoplxy.ui.theme.Flix
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/** Round avatar: the account picture, or the first letter of the name. */
@Composable
fun Avatar(name: String, thumb: String?, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Flix.Accent),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.firstOrNull()?.uppercase() ?: "?",
            color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp,
        )
        if (!thumb.isNullOrBlank()) AsyncImage(
            model = thumb, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Avatar at the top right; opens Switch user / Settings / Sign out. */
@Composable
fun AccountButton(onSwitchUser: () -> Unit, onSettings: () -> Unit, onSignOut: () -> Unit) {
    val app = app()
    val account by app.account.collectAsState()
    var open by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val name = account?.displayName ?: "Account"

    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(48.dp)) {
            Avatar(name, account?.thumb, 38.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Flix.SurfaceHigh) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(name, account?.thumb, 40.dp)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    account?.username?.takeIf { it != name }?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
                    }
                }
            }
            HorizontalDivider(color = Flix.Surface)
            DropdownMenuItem(
                text = { Text("Switch user") },
                leadingIcon = { Icon(Icons.Filled.People, null) },
                onClick = { open = false; onSwitchUser() },
            )
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { Icon(Icons.Filled.Settings, null) },
                onClick = { open = false; onSettings() },
            )
            DropdownMenuItem(
                text = { Text("Sign out") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, null) },
                onClick = { open = false; confirmSignOut = true },
            )
        }
    }

    if (confirmSignOut) AlertDialog(
        onDismissRequest = { confirmSignOut = false },
        title = { Text("Sign out?") },
        text = { Text("You'll need to sign in with your Plex account again. Downloads stay on this device.") },
        confirmButton = { TextButton(onClick = { confirmSignOut = false; onSignOut() }) { Text("Sign out") } },
        dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
        containerColor = Flix.SurfaceHigh,
    )
}

/**
 * Lists the Plex Home members to switch to (PIN asked where set), plus signing in with a
 * different Plex account.
 */
@Composable
fun SwitchUserScreen(onSwitched: (sameServer: Boolean) -> Unit, onOtherAccount: () -> Unit, onBack: () -> Unit) {
    val app = app()
    val scope = rememberCoroutineScope()
    val account by app.account.collectAsState()
    var users by remember { mutableStateOf<List<HomeUser>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pinFor by remember { mutableStateOf<HomeUser?>(null) }
    var switching by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val s = app.settings.current()
            users = app.plex.homeUsers(s.clientId, s.userToken ?: "")
        } catch (e: Exception) {
            users = emptyList()
            error = "Couldn't load users: ${e.message}"
        }
    }

    fun switchTo(user: HomeUser, pin: String?) {
        switching = user.uuid
        scope.launch {
            try {
                val s = app.settings.current()
                val token = app.plex.switchHomeUser(s.clientId, s.userToken ?: "", user, pin)
                onSwitched(app.switchToToken(token))
            } catch (e: Exception) {
                error = if (user.protected && e.message?.contains("401") == true) "Wrong PIN for ${user.title}."
                    else "Couldn't switch: ${e.message}"
            } finally {
                switching = null
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Flix.Background).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Who's watching?", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.height(16.dp))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error); Spacer(Modifier.height(8.dp)) }
        val list = users
        when {
            list == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Flix.Cyan)
            }
            list.size <= 1 -> Text(
                "There are no other users in your Plex Home. To add people, use Plex Home in your Plex account " +
                    "settings, or sign in with a different Plex account below.",
                color = Flix.TextSecondary,
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(130.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                items(list, key = { it.uuid.ifEmpty { it.id } }) { user ->
                    val current = account?.uuid == user.uuid
                    FocusCard(onClick = {
                        if (switching != null || current) return@FocusCard
                        if (user.protected) pinFor = user else switchTo(user, null)
                    }) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(contentAlignment = Alignment.Center) {
                                Avatar(user.title, user.thumb, 84.dp)
                                if (switching == user.uuid) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(40.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (user.protected) Icon(Icons.Filled.Lock, "PIN", Modifier.size(14.dp), tint = Flix.TextSecondary)
                                Text(user.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
                            }
                            if (current) Text("Current", style = MaterialTheme.typography.labelMedium, color = Flix.Cyan)
                            else if (user.admin) Text("Admin", style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onOtherAccount, modifier = Modifier.fillMaxWidth()) {
            Text("Sign in with a different Plex account")
        }
    }

    pinFor?.let { user ->
        var pin by remember(user) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pinFor = null },
            title = { Text("PIN for ${user.title}") },
            text = {
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(4) },
                    singleLine = true, placeholder = { Text("4-digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center, letterSpacing = 8.sp),
                    modifier = Modifier.width(200.dp),
                )
            },
            confirmButton = {
                TextButton(enabled = pin.length == 4, onClick = { pinFor = null; switchTo(user, pin) }) { Text("Switch") }
            },
            dismissButton = { TextButton(onClick = { pinFor = null }) { Text("Cancel") } },
            containerColor = Flix.SurfaceHigh,
        )
    }
}
