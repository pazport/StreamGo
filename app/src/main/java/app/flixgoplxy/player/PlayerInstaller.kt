package app.flixgoplxy.player

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import app.flixgoplxy.FlixApp
import app.flixgoplxy.data.Diagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File

/** Downloads a player app from its makers and asks Android to install it. */
object PlayerInstaller {

    /** What's happening, per app id: "Downloading 40%", "Installing…", an error, or nothing. */
    private val _status = MutableStateFlow<Map<String, String>>(emptyMap())
    val status: StateFlow<Map<String, String>> = _status

    private fun say(id: String, text: String?) {
        _status.value = if (text == null) _status.value - id else _status.value + (id to text)
    }

    fun install(context: Context, player: ExternalPlayers.App) {
        val app = context.applicationContext as FlixApp
        if (player.source == ExternalPlayers.Source.PlayStore) {
            openStore(context, player.pkg)
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            say(player.id, "Allow StreamGo to install apps, then choose ${player.name} again.")
            context.startActivity(
                Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        if (_status.value[player.id]?.startsWith("Downloading") == true) return
        app.appScope.launch {
            try {
                say(player.id, "Downloading…")
                val apk = download(app, player)
                say(player.id, "Installing…")
                commit(app, player, apk)
            } catch (e: Exception) {
                Diagnostics.record("Installing ${player.name}", e.message ?: e.javaClass.simpleName)
                say(player.id, "Couldn't download ${player.name}: ${e.message ?: "no connection"}")
                // Google Play may still have it.
                if (hasPlayStore(context)) withContext(Dispatchers.Main) { openStore(context, player.pkg) }
            }
        }
    }

    private fun hasPlayStore(context: Context) = ExternalPlayers.isInstalled(context, "com.android.vending")

    private fun openStore(context: Context, pkg: String) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(market) }.onFailure {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Where this device's APK of [player] is. */
    private fun apkUrl(app: FlixApp, player: ExternalPlayers.App): String {
        val abis = Build.SUPPORTED_ABIS.toList()
        return when (val src = player.source) {
            ExternalPlayers.Source.VideoLan -> {
                val base = "https://get.videolan.org/vlc-android/last/"
                val listing = get(app, base)
                val name = ExternalPlayers.pickApk(ExternalPlayers.vlcApks(listing), abis) ?: error("no VLC download for this device")
                base + name
            }
            is ExternalPlayers.Source.GitHub -> {
                val body = get(app, "https://api.github.com/repos/${src.repo}/releases/latest")
                val assets = Json.parseToJsonElement(body).jsonObject["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
                val names = assets.mapNotNull { it["name"]?.jsonPrimitive?.content }
                val name = ExternalPlayers.pickApk(names, abis) ?: error("no download for this device")
                assets.first { it["name"]?.jsonPrimitive?.content == name }["browser_download_url"]!!.jsonPrimitive.content
            }
            ExternalPlayers.Source.PlayStore -> error("only on Google Play")
        }
    }

    private fun get(app: FlixApp, url: String): String =
        app.http.newCall(Request.Builder().url(url).header("Accept", "application/vnd.github+json, text/html").build()).execute().use {
            if (!it.isSuccessful) error("HTTP ${it.code}")
            it.body!!.string()
        }

    private suspend fun download(app: FlixApp, player: ExternalPlayers.App): File = withContext(Dispatchers.IO) {
        val url = apkUrl(app, player)
        val dir = File(app.cacheDir, "players").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "${player.id}.apk")
        app.http.newCall(Request.Builder().url(url).build()).execute().use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code}")
            val body = res.body!!
            val total = body.contentLength()
            body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != shown) { shown = pct; say(player.id, "Downloading $pct%") }
                        }
                    }
                }
            }
        }
        target
    }

    private suspend fun commit(app: FlixApp, player: ExternalPlayers.App, apk: File) = withContext(Dispatchers.IO) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(player.pkg)
            setSize(apk.length())
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(app, PlayerInstallReceiver::class.java).putExtra("player", player.id)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(app, 7400 + sessionId % 1000, intent, flags).intentSender)
        }
    }

    internal fun onResult(context: Context, id: String, status: Int, message: String?) {
        val name = ExternalPlayers.byId(id)?.name ?: id
        File(context.cacheDir, "players").listFiles()?.forEach { it.delete() }
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> say(id, null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> say(id, "$name wasn't installed.")
            else -> {
                Diagnostics.record("Installing $name", message ?: "status $status")
                say(id, "$name couldn't be installed${message?.let { ": $it" } ?: "."}")
            }
        }
    }
}

/** Android's answer to a player install: its confirmation screen, then the result. */
class PlayerInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
            confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        PlayerInstaller.onResult(context, intent.getStringExtra("player") ?: "", status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
