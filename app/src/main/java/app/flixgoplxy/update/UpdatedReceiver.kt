package app.flixgoplxy.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import app.flixgoplxy.MainActivity

/**
 * Runs once Android has replaced the app with a new version. If the update was installed while
 * StreamGo was on screen, open it again. Android 10+ may not allow an app to open itself from the
 * background, so a "tap to open" notification is shown as well; MainActivity clears it on start.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!consumeReopenRequest(context)) return
        val launch = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        notifyUpdated(context, launch)
        runCatching { context.startActivity(launch) }
    }

    private fun notifyUpdated(context: Context, launch: Intent) {
        val nm = androidx.core.content.ContextCompat.getSystemService(context, NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_HIGH))
        }
        val tap = PendingIntent.getActivity(context, 0, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val name = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("StreamGo updated" + (name?.let { " to $it" } ?: ""))
            .setContentText("Tap to open")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }

    companion object {
        private const val CHANNEL = "updates"
        private const val NOTIFICATION_ID = 7301
        private const val PREFS = "update_reopen"
        private const val KEY = "requested_at"

        /** Called just before installing, while the app is on screen. */
        fun requestReopen(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY, System.currentTimeMillis()).commit()
        }

        /** Forget the request (install failed or was cancelled). */
        fun cancelReopen(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
        }

        private fun consumeReopenRequest(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val at = prefs.getLong(KEY, 0L)
            prefs.edit().remove(KEY).commit()
            return at > 0 && System.currentTimeMillis() - at < 30 * 60_000L
        }

        /** The app has opened: the "tap to open" notification is no longer needed. */
        fun clearNotification(context: Context) {
            runCatching { androidx.core.content.ContextCompat.getSystemService(context, NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
        }
    }
}
