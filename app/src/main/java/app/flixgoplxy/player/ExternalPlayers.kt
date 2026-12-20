package app.flixgoplxy.player

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

/**
 * Other video player apps StreamGo can hand a video to (Settings > Video player), and where
 * each one is installed from when it isn't on this device yet.
 */
object ExternalPlayers {

    sealed interface Source {
        /** VideoLAN's own download site. */
        data object VideoLan : Source
        /** The newest release of an open-source project on GitHub. */
        data class GitHub(val repo: String) : Source
        /** Only on Google Play. */
        data object PlayStore : Source
    }

    data class App(val id: String, val name: String, val pkg: String, val source: Source, val about: String)

    /** "auto": StreamGo's own player, with mpv and the server for files it can't play. */
    const val AUTO = "auto"
    /** The mpv player built into StreamGo, for every video. */
    const val BUILT_IN_MPV = "mpv"

    val APPS = listOf(
        App("vlc", "VLC", "org.videolan.vlc", Source.VideoLan, "Plays almost anything. Free and open source."),
        App("mpvapp", "mpv", "is.xyz.mpv", Source.GitHub("mpv-android/mpv-android"), "The mpv app. Free and open source."),
        App("just", "Just Player", "com.brouken.player", Source.GitHub("moneytoo/Player"), "A simple player with good HDR and audio support. Free and open source."),
        App("mx", "MX Player", "com.mxtech.videoplayer.ad", Source.PlayStore, "A popular player, from Google Play."),
    )

    fun byId(id: String?): App? = APPS.firstOrNull { it.id == id }

    /** Store builds: opens [app]'s page in the Amazon Appstore (its website if the app store isn't there). */
    fun openStorePage(context: Context, app: App) {
        val store = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("amzn://apps/android?p=${app.pkg}"))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.amazon.com/gp/mas/dl/android?p=${app.pkg}"))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(store) }.recoverCatching { context.startActivity(web) }
    }

    fun isInstalled(context: Context, pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") context.packageManager.getPackageInfo(pkg, 0)
        true
    }.getOrDefault(false)

    /** Opens [url] in [app] at [positionMs], asking it to say where playback got to when it closes. */
    fun playIntent(app: App, url: String, title: String, positionMs: Long): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setPackage(app.pkg)
            setDataAndType(Uri.parse(url), "video/*")
            putExtra("title", title)
            putExtra("return_result", true)
            putExtra("secure_uri", true)
            if (app.id == "vlc") {
                putExtra("position", positionMs)
                putExtra("from_start", positionMs <= 0)
            } else {
                // MX Player's extras, which mpv and Just Player read too.
                putExtra("position", positionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
        }

    /** Where playback got to and how long the video is, from the player's reply; null when it didn't say. */
    fun resultPosition(extras: android.os.Bundle?): Pair<Long, Long?>? {
        if (extras == null) return null
        fun num(key: String): Long? = when (val v = @Suppress("DEPRECATION") extras.get(key)) {
            is Long -> v
            is Int -> v.toLong()
            else -> null
        }
        val pos = num("extra_position") ?: num("position") ?: return null
        val dur = num("extra_duration") ?: num("duration")
        return pos to dur
    }

    /** Whether the player said the video played to the end. */
    fun finished(extras: android.os.Bundle?): Boolean =
        extras?.getString("end_by") == "playback_completion"

    /**
     * The APK for this device from a list of download names: one built for its processor
     * ([abis], best first), else a universal one, else one not built for a particular processor.
     */
    fun pickApk(names: List<String>, abis: List<String>): String? {
        val apks = names.filter { it.endsWith(".apk", ignoreCase = true) }
        val known = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        for (abi in abis) {
            apks.firstOrNull { n -> n.contains(abi, ignoreCase = true) && !(abi == "x86" && n.contains("x86_64", true)) }?.let { return it }
        }
        apks.firstOrNull { it.contains("universal", ignoreCase = true) }?.let { return it }
        return apks.firstOrNull { n -> known.none { n.contains(it, ignoreCase = true) } }
    }

    /** The APK names in VideoLAN's download folder listing. */
    fun vlcApks(listing: String): List<String> =
        Regex("href=\"(VLC-Android-[^\"/]+\\.apk)\"").findAll(listing).map { it.groupValues[1] }.distinct().toList()
}
