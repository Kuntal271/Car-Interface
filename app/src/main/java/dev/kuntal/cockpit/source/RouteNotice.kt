package dev.kuntal.cockpit.source

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import dev.kuntal.cockpit.MainActivity

/**
 * "Route to Airport is ready: tap to see it", for a route the cockpit's map started while Android kept Cockpit behind another app
 * (Android 10+ lets a background app come to the front only with "Display over other apps", or as the home app). Tapping it opens
 * Cockpit on the split screen. Taken down when the route ends or Cockpit comes to the front ([clear]).
 */
object RouteNotice {
    private const val CHANNEL = "routes"
    private const val ID = 4_201

    /**
     * Shows the notice for [place]; false when notifications are off for Cockpit, so nothing could be shown. [again]: the drive goes on
     * after Cockpit was stopped behind another app.
     */
    fun show(ctx: Context, place: String, again: Boolean = false): Boolean {
        val app = ctx.applicationContext
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return false
        val nm = app.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Routes", NotificationManager.IMPORTANCE_HIGH))
            val open = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            val tap = PendingIntent.getActivity(app, ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = Notification.Builder(app, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle(if (again) "Carrying on to $place" else "Route to $place is ready")
                .setContentText("Tap to see it in Cockpit")
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            nm.notify(ID, n)
        }.isSuccess
    }

    fun clear(ctx: Context) { runCatching { ctx.applicationContext.getSystemService(NotificationManager::class.java)?.cancel(ID) } }
}
