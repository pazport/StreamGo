package app.flixgoplxy.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.flixgoplxy.BuildConfig
import app.flixgoplxy.FlixApp
import app.flixgoplxy.data.Diagnostics
import app.flixgoplxy.download.ParallelDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** Contents of version.json, published next to each release's APK. */
@Serializable
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String? = null,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    /** Downloaded, waiting for playback to finish before installing. */
    data class WaitingForPlayback(val info: UpdateInfo) : UpdateState
    data class NeedsPermission(val info: UpdateInfo) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Checks for a newer release every [POLL_SECONDS] while the app is open, downloads it,
 * checks its SHA-256, and installs it with PackageInstaller.
 *
 * On Android 12+ updates install with no prompt once FlixGoPlxy installed the current
 * version itself. The first in-app update (and every update on Android 11 and older)
 * shows Android's "Update" confirmation.
 */
class UpdateManager(private val app: FlixApp) {

    companion object {
        const val POLL_SECONDS = 20L
    }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private val lock = Mutex()

    /** Versions the user already saw a prompt for; don't re-prompt every 20 s. */
    private val promptedVersions = mutableSetOf<Int>()

    /** Set by the player so updates never interrupt something you're watching. */
    @Volatile var playbackActive = false

    private val dir get() = File(app.cacheDir, "updates").apply { mkdirs() }

    fun startPolling() {
        app.appScope.launch {
            ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                withContext(Dispatchers.IO) {
                    while (true) {
                        if (app.settings.current().autoUpdate) checkAndInstall(manual = false)
                        delay(POLL_SECONDS * 1000)
                    }
                }
            }
        }
    }

    fun checkNow() {
        app.appScope.launch { checkAndInstall(manual = true) }
    }

    private suspend fun checkAndInstall(manual: Boolean) = lock.withLock {
        val current = _state.value
        if (current is UpdateState.Installing) return@withLock
        if (manual) _state.value = UpdateState.Checking

        val info = try {
            fetchInfo()
        } catch (e: Exception) {
            // Background checks fail quietly (offline, releases repo not set up yet).
            if (manual) _state.value = UpdateState.Failed("Couldn't check: ${e.message}")
            return@withLock
        }
        if (info.versionCode <= BuildConfig.VERSION_CODE) {
            _state.value = UpdateState.UpToDate(System.currentTimeMillis())
            return@withLock
        }
        if (!manual && info.versionCode in promptedVersions) return@withLock

        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(info)
            return@withLock
        }

        val apk = try {
            download(info)
        } catch (e: Exception) {
            Diagnostics.record("Update download", e.message ?: e.javaClass.simpleName)
            _state.value = UpdateState.Failed("Download failed: ${e.message}")
            return@withLock
        }

        while (playbackActive) {
            _state.value = UpdateState.WaitingForPlayback(info)
            delay(5_000)
        }

        promptedVersions += info.versionCode
        _state.value = UpdateState.Installing(info)
        try {
            install(apk)
        } catch (e: Exception) {
            Diagnostics.record("Update install", e.message ?: e.javaClass.simpleName)
            _state.value = UpdateState.Failed("Install failed: ${e.message}")
        }
    }

    private suspend fun fetchInfo(): UpdateInfo = withContext(Dispatchers.IO) {
        // Cache-buster so a CDN never hides a fresh release.
        val req = Request.Builder().url("${BuildConfig.UPDATE_URL}?t=${System.currentTimeMillis() / 10_000}")
            .header("Cache-Control", "no-cache").build()
        app.http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
            app.plex.json.decodeFromString(UpdateInfo.serializer(), resp.body!!.string())
        }
    }

    private suspend fun download(info: UpdateInfo): File {
        val target = File(dir, "FlixGoPlxy-${info.versionCode}.apk")
        if (target.exists() && sha256(target).equals(info.sha256, ignoreCase = true)) return target
        dir.listFiles()?.filter { it != target }?.forEach { it.delete() }
        _state.value = UpdateState.Downloading(info, 0f)
        ParallelDownloader(app.http).download(info.apkUrl, target, connections = 4) { done, total ->
            if (total > 0) _state.value = UpdateState.Downloading(info, done.toFloat() / total)
        }
        val actual = sha256(target)
        if (!actual.equals(info.sha256, ignoreCase = true)) {
            target.delete()
            throw SecurityException("Checksum mismatch, update discarded")
        }
        return target
    }

    private suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(app, InstallResultReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(app, sessionId, intent, flags)
            session.commit(pending.intentSender)
        }
    }

    /** Called by [InstallResultReceiver]. Success never arrives here: the app is replaced. */
    internal fun onInstallResult(status: Int, message: String?) {
        if (status != PackageInstaller.STATUS_SUCCESS) {
            val hint = if (status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)
                " (the new version may be signed with a different key)" else ""
            Diagnostics.record("Update install", "status $status: ${message ?: ""}$hint")
            _state.value = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) UpdateState.Idle
                else UpdateState.Failed("Install failed: ${message ?: status}$hint")
        }
    }

    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
