package dev.kuntal.cockpit.source

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * The split screen's map, GPS and navigation, one of each for the whole process: a drive under way survives the activity being
 * recreated (a locale or font change), and the GPS listener and the navigation's coroutines are never left running twice.
 */
class OpenMaps private constructor(private val app: Context) {
    val gps = LocationFeed(app)
    val nav = OpenNav(OpenRoute(), app.getSharedPreferences("opennav", Context.MODE_PRIVATE), gps.fix, gps = { on ->
        if (on) gps.hold(NAV) else gps.release(NAV)
    })
    val surface = MapLibreSurface(app).also { it.warm() }

    companion object {
        private const val NAV = "nav"
        const val SCREEN = "map"
        @Volatile private var one: OpenMaps? = null

        /**
         * The one for this process. A different Application (a new Robolectric test) gets a fresh one and the old one is closed, so
         * no navigation or GPS state leaks from one to the next.
         */
        fun of(ctx: Context): OpenMaps = synchronized(this) {
            val app = ctx.applicationContext
            one?.takeIf { it.app === app } ?: OpenMaps(app).also { one?.nav?.close(); one = it }
        }

        /** Android's location switch, for when the owner turned location off for the whole unit. */
        fun locationSettings(ctx: Context) = runCatching {
            ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess

        /** This app's own page in Settings: the only way back after location was denied for good. */
        fun appSettings(ctx: Context) = runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
    }
}
