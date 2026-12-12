package app.flixgoplxy.data

import android.content.Context
import android.os.Build
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * "What's new" notes. CI writes them into the APK (assets/whats_new.json) from the commit
 * history: one entry per release, newest first, each with its changes.
 */
object WhatsNew {

    @Serializable
    data class Change(val title: String = "", val details: String = "")

    @Serializable
    data class Release(val version: String = "", val changes: List<Change> = emptyList())

    private val json = Json { ignoreUnknownKeys = true }

    /** Everything bundled in this APK. Empty for local builds, which have no notes. */
    fun bundled(context: Context): List<Release> = runCatching {
        context.assets.open("whats_new.json").bufferedReader().use { parse(it.readText()) }
    }.getOrDefault(emptyList())

    fun parse(text: String): List<Release> = json.decodeFromString<List<Release>>(text)

    /** 1.0.9 < 1.0.10. Anything unparseable sorts first. */
    fun compare(a: String, b: String): Int {
        fun parts(v: String) = v.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: -1 }
        val pa = parts(a); val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /**
     * Releases to show after updating from [lastSeen] to [current]: every release after
     * [lastSeen] up to [current] that changed something in the app. With no [lastSeen]
     * (updated from a version before this feature), just [current].
     */
    fun since(all: List<Release>, lastSeen: String?, current: String): List<Release> =
        all.filter { r ->
            r.changes.isNotEmpty() &&
                compare(r.version, current) <= 0 &&
                (if (lastSeen == null) compare(r.version, current) == 0 else compare(r.version, lastSeen) > 0)
        }

    /** What to do on start: the notes to show (possibly none), given what was seen before. */
    fun onStart(all: List<Release>, lastSeen: String?, current: String, isUpdate: Boolean): List<Release> = when {
        lastSeen == current -> emptyList()
        // A fresh install: nothing "new" to announce.
        lastSeen == null && !isUpdate -> emptyList()
        else -> since(all, lastSeen, current)
    }

    /** True when this install replaced an older version (not a fresh install). */
    fun isUpdate(context: Context): Boolean = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") pm.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)
}
