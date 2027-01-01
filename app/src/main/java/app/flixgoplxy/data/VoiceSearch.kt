package app.flixgoplxy.data

import android.content.Context
import android.content.Intent

/** Speech to text for search: whether this device can, and the words to search for. */
object VoiceSearch {
    /** True when an app on this device answers "turn speech into text" (Google's, or the maker's). */
    fun available(context: Context, intent: Intent): Boolean = runCatching {
        context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
    }.getOrDefault(false)

    /** The best match heard, tidied: "" and blanks count as nothing heard. */
    fun bestOf(heard: List<String>?): String? =
        heard?.firstOrNull { it.isNotBlank() }?.trim()?.replace(Regex("\\s+"), " ")
}
