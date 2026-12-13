package app.flixgoplxy.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Keeps the last few errors so they can be shown in Settings, without needing logcat. */
object Diagnostics {
    data class Entry(val time: String, val what: String, val detail: String)

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries

    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun record(what: String, detail: String) {
        val e = Entry(fmt.format(Date()), what, redact(detail))
        _entries.update { (listOf(e) + it).take(40) }
        runCatching { android.util.Log.w("FlixGoPlxy", "$what: ${e.detail}") } // not there in plain unit tests
    }

    fun clear() { _entries.value = emptyList() }

    /** Never show tokens on screen. */
    fun redact(s: String): String =
        s.replace(Regex("(X-Plex-Token=)[^&\\s]+"), "$1•••")
}
