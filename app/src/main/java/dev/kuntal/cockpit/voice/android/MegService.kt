package dev.kuntal.cockpit.voice.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Keeps "Hey Meg" hearing while another app (Google Maps, YouTube Music) is in front. Android only lets an app in the background
 * use the microphone from a foreground service of type microphone, started while the app was visible (MainActivity starts it).
 */
class MegService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    // Android restarts this sticky service on its own after the process was killed behind Maps: the car's state starts with it, so
    // the adapter is read and the trip recorded although no screen exists yet.
    override fun onCreate() { super.onCreate(); if (!dev.kuntal.cockpit.DebugHooks.snapshot) dev.kuntal.cockpit.CockpitCore.get(application) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Meg", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val n = notice(this, resting = false)
        // Started while the app is in the background (a restart, a late start), Android refuses a microphone foreground service:
        // without one the wake mic would record silence while Settings said "listening". It stops instead, and MainActivity starts
        // it again each time the app comes to the front.
        val promoted = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(ID, n)
            true
        } catch (_: IllegalStateException) {
            false                                     // ForegroundServiceStartNotAllowedException is one
        } catch (_: SecurityException) {
            false
        }
        if (!promoted) { stopSelf(); return START_NOT_STICKY }
        saysResting = false
        Meg.get(this).arm()
        // Not sticky: a restart from the background could not get the microphone anyway; the app's next start brings it back.
        return START_NOT_STICKY
    }

    override fun onDestroy() { saysResting = null; Meg.get(this).shutdown(); super.onDestroy() }

    companion object {
        private const val CHANNEL = "meg"
        private const val ID = 7
        /** What the notice says now; null with no service up. Main thread. */
        private var saysResting: Boolean? = null

        /** "Hey Meg" rests on a phone put away, or listens again: the notice says which. */
        fun resting(ctx: Context, on: Boolean) {
            if ((saysResting ?: return) == on) return
            saysResting = on
            ctx.getSystemService(NotificationManager::class.java)?.notify(ID, notice(ctx, on))
        }

        private fun notice(ctx: Context, resting: Boolean): Notification = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(if (resting) "Meg is resting" else "Meg is ready")
            .setContentText(if (resting) "Turn the screen on, then say “Hey Meg”" else "Say “Hey Meg”")
            .setOngoing(true)
            .build()

        /**
         * Called by MainActivity while it is in front, so a plain startService is allowed. startForegroundService would give the service
         * about ten seconds to reach startForeground; on a slow unit's cold start the main thread is still busy with the first frames, the
         * deadline passes and Android kills the whole app (seen on the emulator: a crash loop, since the launcher is relaunched as HOME).
         */
        fun start(ctx: Context) {
            val i = Intent(ctx, MegService::class.java)
            try { ctx.startService(i) } catch (_: IllegalStateException) { runCatching { ctx.startForegroundService(i) } }
        }
    }
}
