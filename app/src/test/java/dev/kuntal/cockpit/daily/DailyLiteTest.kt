package dev.kuntal.cockpit.daily

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.VehicleService
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/**
 * Cockpit Lite (Settings.carData off, ADR-0017) in the real MainActivity: no screen names the adapter, the engine or a demo, the GPS
 * moves the speed and Trip A, and the shell offers only what works.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyLiteTest : DailyBase() {
    private val gps get() = shadowOf(app.getSystemService(LocationManager::class.java))

    @Before fun lite() {
        listOf("trips.tsv", "fuel.tsv", "service.tsv", "trip-open.txt").forEach { File(app.filesDir, it).delete() }
        settings { Settings.fromMap(mapOf("spokenAlerts" to "false"), carData = false) }      // as the Lite build loads it
        gps.setLocationEnabled(true)
        gps.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    private fun allowLocation() = shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    /** One GPS fix at [kmh]. */
    private fun fix(kmh: Float) = gps.simulateLocation(
        Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 12.97; longitude = 77.6; accuracy = 5f; speed = kmh / 3.6f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        },
    )

    private fun HomeDriver.state() = ViewModelProvider(m.activity)[CockpitViewModel::class.java].state.value

    /** No word on screen that only the car, the adapter or the simulator could be behind. */
    private fun HomeDriver.assertNothingFromTheCar(where: String) {
        // "Coolant change" is a job on the Service page, recorded by hand, not a reading
        val bad = (texts() - ServiceItems.name(ServiceItems.COOLANT)).filter { t -> CAR_WORDS.any { it.containsMatchIn(t) } }
        assertEquals("$where names what this build does not have", emptyList<String>(), bad)
    }

    @Test fun noScreenNamesTheAdapterTheEngineOrADemo() {
        allowLocation()
        val d = drive("Home")
        d.settle(1_000)
        d.assertNothingFromTheCar("Home")
        assertTrue("${d.texts()}", listOf("Trip A", "Mileage", "Service", "Drive score", "GPS").all { d.has(it) })
        d.openQuick()
        d.assertNothingFromTheCar("the quick panel")
        assertFalse("${d.texts()}", d.has("Simulator") || d.has("Dash cam"))
        d.tap("All settings")
        for (page in listOf("Units", "Meg", "Screen control", "About")) {
            if (!d.has(page)) continue
            d.tap(page)
            d.assertNothingFromTheCar("Settings > $page")
        }
        assertFalse("nothing to connect", d.has("Connections"))
    }

    @Test fun tripsStandbyAndTheServiceDatesStandOnTheirOwn() {
        allowLocation()
        val trips = drive("Trips")
        assertTrue("${trips.texts()}", trips.waitFor { trips.texts().any { "Drives are recorded by the GPS" in it } })
        trips.assertNothingFromTheCar("Trips")
        val service = drive("Diagnostics")
        assertTrue("${service.texts()}", service.has("Service"))
        service.assertNothingFromTheCar("Service")
        val standby = drive("Standby")
        standby.assertNothingFromTheCar("Standby")
        assertTrue("${standby.texts()}", standby.has("Trip A") && standby.has("Last trip"))
    }

    @Test fun theGpsMovesTheSpeedAndTripA() {
        allowLocation()
        val d = drive("Home")
        assertEquals(SourceKind.Gps, stored.source)
        assertTrue("looking first: ${d.texts()}", d.waitFor { d.has("Finding GPS") })
        val up = d.waitReal(20_000) { fix(54f); d.state().link == Link.Connected && d.has("54") }
        assertTrue("54 km/h on the Speed card: ${d.texts()}", up)
        val moved = d.waitReal(30_000) { fix(54f); d.state().trip.distanceKm > 0.0 }
        assertTrue("Trip A counts: ${d.state().trip}", moved)
        assertFalse("nothing made up", d.state().link == Link.Simulated)
    }

    @Test fun onScreenItHoldsTheGpsSoADriveBehindMapsIsRecorded() {
        allowLocation()
        val d = drive("Home")
        val held = { generateSequence { shadowOf(app).nextStartedService }.any { it.component?.className == VehicleService::class.java.name } }
        assertTrue("the notice that keeps the GPS on is asked for while Cockpit is in front", d.waitFor { held() })
    }

    @Test fun withoutLocationNothingIsHeld() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val d = drive("Home")
        d.settle(1_500)
        assertFalse(generateSequence { shadowOf(app).nextStartedService }.any { it.component?.className == VehicleService::class.java.name })
    }

    @Test fun withoutLocationTheSpeedCardSaysSoAndAsks() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Tap to allow location") })
        d.tap("Tap to allow location")
        val asked = shadowOf(d.m.activity).lastRequestedPermission?.requestedPermissions?.toList().orEmpty()
        assertTrue("Android's question comes up, asked $asked", Manifest.permission.ACCESS_FINE_LOCATION in asked)
    }

    @Test fun theDockHasTripsWhereTheGaugesWere() {
        val d = drive("Home")
        assertFalse(d.has("Drive") || d.has("Car"))
        d.tap("Trips", inDock = true)
        assertTrue("${d.texts()}", d.waitFor { d.texts().any { "Drives are recorded by the GPS" in it } })
    }

    private companion object {
        val CAR_WORDS = listOf("OBD", "ELM327", "adapter", "Canbox", "[Ss]imulat", "\\b[Ee]ngine\\b", "\\b[Bb]oost\\b", "[Cc]oolant", "\\bdemo\\b", "12 V", "Doors", "rpm")
            .map(::Regex)
    }
}
