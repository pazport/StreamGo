package app.flixgoplxy.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.flixgoplxy.FlixApp
import java.io.File

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_URL = "url"
        const val KEY_FILE = "file"
        const val KEY_TITLE = "title"
        const val KEY_CONNECTIONS = "connections"
        const val KEY_PROGRESS = "progress"
        private const val CHANNEL = "downloads"
    }

    private val title get() = inputData.getString(KEY_TITLE) ?: "Download"
    private val notificationId get() = id.hashCode()

    override suspend fun doWork(): Result {
        val app = applicationContext as FlixApp
        val url = inputData.getString(KEY_URL) ?: return Result.failure()
        val target = File(inputData.getString(KEY_FILE) ?: return Result.failure())
        val connections = inputData.getInt(KEY_CONNECTIONS, 4)
        val server = app.server()
        val headers = server?.let { app.plex.plexHeaders(it.clientId, it.token) } ?: emptyMap()

        runCatching { setForeground(foregroundInfo(0f)) }
        var lastReported = -1
        return try {
            ParallelDownloader(app.http, headers).download(url, target, connections) { done, total ->
                if (total > 0) {
                    val pct = (done * 1000 / total).toInt()
                    if (pct != lastReported) {
                        lastReported = pct
                        setProgressAsync(workDataOf(KEY_PROGRESS to pct / 1000f))
                        if (pct % 10 == 0) notify(pct / 1000f)
                    }
                }
            }
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0f)

    private fun notify(progress: Float) {
        val nm = androidx.core.content.ContextCompat.getSystemService(applicationContext, NotificationManager::class.java)!!
        runCatching { nm.notify(notificationId, notification(progress)) }
    }

    private fun foregroundInfo(progress: Float): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= 29)
            ForegroundInfo(notificationId, notification(progress), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(notificationId, notification(progress))

    private fun notification(progress: Float): android.app.Notification {
        val nm = androidx.core.content.ContextCompat.getSystemService(applicationContext, NotificationManager::class.java)!!
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
        return NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText("Downloading · ${(progress * 100).toInt()}%")
            .setProgress(1000, (progress * 1000).toInt(), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }
}
