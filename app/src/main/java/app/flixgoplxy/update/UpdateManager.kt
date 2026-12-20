package app.flixgoplxy.update

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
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
    /** SHA-256 of the signing certificate. Android only accepts updates signed with the same key. */
    val signerSha256: String? = null,
    val releaseUrl: String? = null,
    val notes: String? = null,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    /** A newer version exists; auto-install is off, so it waits for the user. */
    data class Available(val info: UpdateInfo) : UpdateState
    /** Signed with a different key: Android won't install it over this app. */
    data class SignedDifferently(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class WaitingForPlayback(val info: UpdateInfo) : UpdateState
    data class NeedsPermission(val info: UpdateInfo) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Checks for a newer release on the user's schedule (every 10 s by default) while the app is
 * open. With auto-install on it downloads, verifies and installs the update by itself; with it
 * off it shows an "Install update" button.
 *
 * On Android 12+ installs need no prompt once StreamGo installed the current version itself.
 * The first in-app update (and every update on Android 11 and older) shows Android's prompt.
 */
class UpdateManager(private val app: FlixApp) {

    companion object {
        const val MIN_INTERVAL_SECONDS = 10L
    }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private val lock = Mutex()

    /** Versions already offered automatically; never re-prompt on every check. */
    private val autoPrompted = mutableSetOf<Int>()

    /** Set by the player so updates never interrupt something you're watching. */
    @Volatile var playbackActive = false

    private val dir get() = File(app.cacheDir, "updates").apply { mkdirs() }

    fun startPolling() {
        app.appScope.launch {
            ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                withContext(Dispatchers.IO) {
                    while (true) {
                        val s = app.settings.current()
                        if (s.autoUpdate) check(manual = false, install = s.autoInstall)
                        delay(s.updateIntervalSeconds.coerceAtLeast(MIN_INTERVAL_SECONDS) * 1000)
                    }
                }
            }
        }
    }

    /** "Check for updates" button. Installs too if auto-install is on. */
    fun checkNow() {
        app.appScope.launch { check(manual = true, install = app.settings.current().autoInstall) }
    }

    /** "Install update" button. */
    fun installNow() {
        app.appScope.launch { check(manual = true, install = true) }
    }

    private suspend fun check(manual: Boolean, install: Boolean) = lock.withLock {
        val current = _state.value
        if (current is UpdateState.Installing || current is UpdateState.Downloading) return@withLock
        if (manual) _state.value = UpdateState.Checking

        val info = try {
            fetchInfo()
        } catch (e: Exception) {
            if (manual) _state.value = UpdateState.Failed("Couldn't check: ${e.message}")
            return@withLock
        }
        if (info.versionCode <= BuildConfig.VERSION_CODE) {
            _state.value = UpdateState.UpToDate(System.currentTimeMillis())
            return@withLock
        }

        val mine = ownSignerSha256()
        // A blank fingerprint means "unknown" (older version.json): try the install and let Android decide.
        val theirs = info.signerSha256?.takeIf { it.isNotBlank() }
        if (theirs != null && mine != null && !theirs.equals(mine, ignoreCase = true)) {
            _state.value = UpdateState.SignedDifferently(info)
            return@withLock
        }

        // Automatic checks offer each version once; after that the user installs it from the button.
        if (!install || (!manual && info.versionCode in autoPrompted)) {
            _state.value = UpdateState.Available(info)
            return@withLock
        }

        if (Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {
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

        autoPrompted += info.versionCode
        _state.value = UpdateState.Installing(info)
        try {
            install(apk)
        } catch (e: Exception) {
            Diagnostics.record("Update install", e.message ?: e.javaClass.simpleName)
            _state.value = UpdateState.Failed("Install failed: ${e.message}")
        }
    }

    private suspend fun fetchInfo(): UpdateInfo = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${BuildConfig.UPDATE_URL}?t=${System.currentTimeMillis() / 10_000}")
            .header("Cache-Control", "no-cache").build()
        app.http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
            app.plex.json.decodeFromString(UpdateInfo.serializer(), resp.body!!.string())
        }
    }

    private suspend fun download(info: UpdateInfo): File {
        val target = File(dir, "StreamGo-${info.versionCode}.apk")
        if (target.exists() && sha256(target).equals(info.sha256, ignoreCase = true)) return target
        dir.listFiles()?.filter { it != target }?.forEach { it.delete() }
        _state.value = UpdateState.Downloading(info, 0f)
        ParallelDownloader(app.http).download(info.apkUrl, target, connections = 4) { done, total ->
            if (total > 0) _state.value = UpdateState.Downloading(info, done.toFloat() / total)
        }
        if (!sha256(target).equals(info.sha256, ignoreCase = true)) {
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
            // Installed while StreamGo is on screen: open it again once the new version is in.
            if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                UpdatedReceiver.requestReopen(app)
            }
            val intent = Intent(app, InstallResultReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(app, sessionId, intent, flags).intentSender)
        }
    }

    /** Called by [InstallResultReceiver]. Success never arrives here: the app is replaced. */
    internal fun onInstallResult(status: Int, message: String?) {
        if (status == PackageInstaller.STATUS_SUCCESS) return
        UpdatedReceiver.cancelReopen(app)
        val hint = if (status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)
            " (the new version may be signed with a different key)" else ""
        Diagnostics.record("Update install", "status $status: ${message ?: ""}$hint")
        val info = (_state.value as? UpdateState.Installing)?.info
        _state.value = when {
            // User cancelled Android's prompt: keep the update one tap away.
            status == PackageInstaller.STATUS_FAILURE_ABORTED && info != null -> UpdateState.Available(info)
            else -> UpdateState.Failed("Install failed: ${message ?: status}$hint")
        }
    }

    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun releasePageIntent(info: UpdateInfo): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl ?: info.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** SHA-256 of this app's signing certificate, in the same form as apksigner prints. */
    private fun ownSignerSha256(): String? = runCatching {
        val pm = app.packageManager
        val cert = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        } ?: return null
        MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).joinToString("") { "%02x".format(it) }
    }.getOrNull()

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
