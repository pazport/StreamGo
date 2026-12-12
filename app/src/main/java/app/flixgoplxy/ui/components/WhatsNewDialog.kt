package app.flixgoplxy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.flixgoplxy.data.WhatsNew
import app.flixgoplxy.ui.theme.Flix

/**
 * The changes in [releases] (newest first). [title] defaults to "What's new in vX" for the
 * newest one. "Got it" has focus, so one press of the remote's OK closes it.
 */
@Composable
fun WhatsNewDialog(releases: List<WhatsNew.Release>, onDismiss: () -> Unit, title: String? = null) {
    if (releases.isEmpty()) return
    val ok = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { ok.requestFocus() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = Flix.SurfaceHigh,
            contentColor = Flix.TextPrimary,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.padding(24.dp).widthIn(max = 620.dp),
        ) {
            Column(Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AutoAwesome, null, tint = Flix.Primary)
                    Text(
                        title ?: "What's new in v${releases.first().version}",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                if (releases.size > 1 && title == null) {
                    Text("Including ${releases.size - 1} earlier update${if (releases.size > 2) "s" else ""} you skipped",
                        style = MaterialTheme.typography.labelMedium, color = Flix.TextSecondary,
                        modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(16.dp))
                LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    releases.forEachIndexed { i, r ->
                        if (releases.size > 1) item(key = "v${r.version}") {
                            Text("v${r.version}", style = MaterialTheme.typography.labelLarge, color = Flix.Primary,
                                modifier = Modifier.padding(top = if (i == 0) 0.dp else 6.dp))
                        }
                        items(r.changes, key = { "${r.version}-${it.title}" }) { c -> ChangeItem(c) }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    PrimaryButton(onClick = onDismiss, modifier = Modifier.focusRequester(ok)) { Text("Got it") }
                }
            }
        }
    }
}

@Composable
private fun ChangeItem(c: WhatsNew.Change) {
    Row {
        Box(Modifier.padding(top = 8.dp, end = 12.dp).size(6.dp).background(Flix.Primary, CircleShape))
        Column {
            Text(c.title, style = MaterialTheme.typography.titleMedium)
            if (c.details.isNotBlank()) {
                Text(c.details, style = MaterialTheme.typography.bodyMedium, color = Flix.TextSecondary,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}
