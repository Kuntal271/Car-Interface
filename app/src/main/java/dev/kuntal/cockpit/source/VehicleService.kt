package dev.kuntal.cockpit.source

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.data.HubHold

/**
 * Holds the process for the car link (ADR-0008 part 3): while a real adapter is selected, or a trip is open, Android keeps Cockpit
 * running behind Maps or YouTube Music, so the adapter is read, the trip recorded and car alerts said. It holds no logic: CockpitCore
 * decides when it runs ([dev.kuntal.cockpit.data.HubHolds]) and starts and stops it. Independent of [dev.kuntal.cockpit.voice.android
 * .MegService] (the microphone): either runs without the other.
 *
 * targetSdk 30: Android 14 asks a foreground service type and its permission only of apps that target 34 or later, and stops
 * background starts only for apps that target 31 or later; the type is still declared (connectedDevice), so the unit (Android 11)
 * and the S24 (Android 14) treat it as the car link it is. In Cockpit Lite it holds the GPS instead ([HubHold.Gps], type location).
 */
class VehicleService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    // Android restarts this sticky service by itself after it killed the process behind another app: the core comes back with it,
    // reconnects the adapter and goes on with the open trip (part 4). If nothing is to be held any more, the core stops it at once.
    override fun onCreate() { super.onCreate(); if (!DebugHooks.snapshot) CockpitCore.get(application) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hold = intent?.getStringExtra(EXTRA_HOLD)?.let { n -> HubHold.entries.firstOrNull { it.name == n } } ?: HubHold.Looking
        val route = intent?.getBooleanExtra(EXTRA_ROUTE, false) == true
        val promoted = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(ID, notice(this, hold), type(hold, route))
            else startForeground(ID, notice(this, hold))
            true
        } catch (e: IllegalStateException) {
            Log.w("Cockpit", "car link service not promoted", e); false       // ForegroundServiceStartNotAllowedException is one
        } catch (e: SecurityException) {
            Log.w("Cockpit", "car link service not promoted", e); false
        }
        if (!promoted) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    companion object {
        /**
         * The GPS goes on behind another app only for a service of the location type (Android 10 and later): Lite's GPS, and our own
         * map's route ([route], with any hold: night C25). Both types are declared in the manifest; no new permission.
         */
        @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
        internal fun type(hold: HubHold, route: Boolean): Int = when {
            hold == HubHold.Gps || hold == HubHold.Guiding -> ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            route -> ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        }

        /** The notice's title and line for [hold]. */
        private fun words(hold: HubHold) = when (hold) {
            HubHold.Gps -> GPS_ON to "Speed and trips from the GPS, also behind other apps"
            HubHold.Guiding -> GUIDING to "Directions go on behind other apps"
            HubHold.Connected -> TITLE to "Recording the trip and watching the readings"
            else -> LOOKING to "Waiting for the adapter to answer"
        }

        const val CHANNEL = "car_link"
        const val ID = 8
        const val TITLE = "Cockpit: connected to the car"
        const val LOOKING = "Cockpit: looking for the car"
        const val GPS_ON = "Cockpit: ready to record your drive"
        const val GUIDING = "Cockpit: guiding your route"
        private const val EXTRA_HOLD = "hold"
        private const val EXTRA_ROUTE = "route"

        /** The quiet notice: no sound, no badge, low in the shade; a tap opens Cockpit. Its line says whether the car answers. */
        fun notice(ctx: Context, hold: HubHold): Notification {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Car link", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false); setSound(null, null); enableVibration(false)
            })
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            return Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(
                    if (hold == HubHold.Gps || hold == HubHold.Guiding) android.R.drawable.ic_menu_mylocation else android.R.drawable.stat_sys_data_bluetooth,
                )
                .setContentTitle(words(hold).first)
                .setContentText(words(hold).second)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        }

        /**
         * Holds the process (or updates the notice). A plain start while Cockpit is in front; from the background the foreground start
         * (allowed for targetSdk 30), which must reach startForeground within seconds: onStartCommand does that first.
         */
        fun hold(ctx: Context, hold: HubHold, route: Boolean = false) {
            val i = Intent(ctx, VehicleService::class.java).putExtra(EXTRA_HOLD, hold.name).putExtra(EXTRA_ROUTE, route)
            try { ctx.startService(i) } catch (_: IllegalStateException) {
                try { ctx.startForegroundService(i) } catch (e: IllegalStateException) { Log.w("Cockpit", "car link service not started", e) }
                catch (e: SecurityException) { Log.w("Cockpit", "car link service not started", e) }
            }
        }

        /** Lets the process go: the simulator was chosen, or the car was gone for good with no trip open. */
        fun release(ctx: Context) { ctx.stopService(Intent(ctx, VehicleService::class.java)) }
    }
}
