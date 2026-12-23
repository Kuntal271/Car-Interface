package dev.kuntal.cockpit.daily

import android.Manifest
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.source.OpenMaps
import dev.kuntal.cockpit.source.OpenNav
import dev.kuntal.cockpit.ui.screens.SplitHost
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.Shadows.shadowOf
import java.io.File

/**
 * The owner's week, for the everyday-drive tester (docs/teams/findings/drive.md): the car's position as the unit's GPS would send it,
 * and a drive already under way on the open map (its route is put in place, as the router's answer would; everything after that, the
 * following, the notes and the screens, is the app's own).
 */
abstract class DriveWeekRig : DailyBase() {
    protected val gps get() = shadowOf(app.getSystemService(LocationManager::class.java))

    protected fun lite() = settings { Settings.fromMap(mapOf("alerts" to "false"), carData = false) }

    protected fun cleanRecords() = listOf("trips.tsv", "fuel.tsv", "service.tsv", "trip-open.txt").forEach { File(app.filesDir, it).delete() }

    protected fun gpsOn() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        gps.setLocationEnabled(true)
        gps.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    /** One GPS fix at [kmh], on the test route by default. A second fix within a second of the test's clock is dropped, as on a device. */
    protected fun fix(kmh: Float, lat: Double = SplitHost.CAR.lat, lon: Double = SplitHost.CAR.lon) = gps.simulateLocation(
        Location(LocationManager.GPS_PROVIDER).apply {
            latitude = lat; longitude = lon; accuracy = 5f; speed = kmh / KMH_PER_MPS; bearing = 92f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        },
    )

    protected val maps get() = OpenMaps.of(app as Context)

    @Suppress("UNCHECKED_CAST")
    private fun nav(state: NavState) {
        val f = OpenNav::class.java.getDeclaredField("_state").apply { isAccessible = true }
        (f.get(maps.nav) as MutableStateFlow<NavState>).value = state
    }

    /** The router's answer: the drive to Toit starts from where the car is. */
    protected fun startGuiding() = SplitHost.route().let { nav(NavState.Guiding(it, RouteProgress.of(it, SplitHost.CAR.at))) }

    /** The last fix of the drive was at the destination. */
    protected fun arrive() = nav(NavState.Arrived(SplitHost.TO))

    private companion object { const val KMH_PER_MPS = 3.6f }
}
