package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.testing.FakeVehicleSource
import dev.kuntal.cockpit.testing.virtualClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Everyday drive, round three, the rules without a screen: where the car was left, and a usual trip begun just before midnight
 * (docs/teams/findings/drive.md). The hub, the recorder, the GPS source and the parking rule are the app's own, on a virtual clock,
 * joined as CockpitCore joins them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DriveWeekThreeRulesTest {
    private val lite = Settings(carData = false).sanitized()
    private val car = LatLon(12.9716, 77.5946)

    /** One GPS fix a second: where the unit (or the phone) is and how fast, or null with no sky. */
    private class Fix(val at: LatLon, val kmh: Double)

    /** Drives [fixAt] through the app's own GPS source and hub; the spot is noted as CockpitCore notes it. */
    private fun TestScope.drive(store: ParkedStore, fixAt: (Long) -> Fix?, minutes: Int) {
        var last: Pair<Fix, Long>? = null
        val driving = DrivingFix()                                     // as CockpitCore: each fix noted with the car's speed
        val now = { fixAt(currentTime)?.let { last = it to currentTime; driving.note(it.kmh, it.at) }; currentTime }
        val source = GpsSpeed(start = { true }, stop = { }, speed = { now(); last?.let { (f, t) -> f.kmh / 3.6 to currentTime - t } }, now = { currentTime })
        val hub = VehicleHub(
            backgroundScope, MutableStateFlow(lite), { _, _ -> VehicleRepository(source, simulated = false).states() },
            MemoryTripStore(), StandardTestDispatcher(testScheduler),
            recorder = TripRecorder(wallNow = { 1_800_000_000_000L }, nextId = { currentTime }, awayMs = GpsSpeed.LOST_MS),
            onTripSaved = {
                val fresh = last?.takeIf { currentTime - it.second <= Parking.MAX_FIX_AGE_MS }?.first?.at
                Parking.tripEnded(store, Parking.spot(driving.take(), fresh, null), 1_800_000_000_000L)       // the app's rule
            },
        )
        backgroundScope.launch { hub.states.collect { } }
        advanceTimeBy(minutes * 60_000L); runCurrent()
    }

    @Test fun `parked in the open the spot is where the car stands`() = runTest {
        val store = MemoryParkedStore()
        drive(store, { t -> Fix(car, if (t < 10 * 60_000L) 40.0 else 0.0) }, minutes = 16)
        assertEquals(car, store.get()?.at)
    }

    /** The mall's basement, where the question is asked most: the last fix is at the ramp, then nothing. */
    @Test fun `parked in a basement the spot is the ramp, not forgotten`() = runTest {
        val store = MemoryParkedStore()
        drive(store, { t -> if (t < 10 * 60_000L) Fix(car, 20.0) else null }, minutes = 20)
        assertNotNull("the trip ended with the GPS gone, and the spot with it", store.get())
    }

    /** Cockpit Lite on the phone: it leaves the car with the driver. */
    @Test fun `the phone walked to the office does not move the car`() = runTest {
        val store = MemoryParkedStore()
        val office = LatLon(car.lat + 0.004, car.lon)                 // about 440 m away
        drive(store, { t ->
            when {
                t < 10 * 60_000L -> Fix(car, 40.0)
                t < 11 * 60_000L -> Fix(car, 0.0)                     // stopped, out of the car
                t < 16 * 60_000L -> Fix(LatLon(car.lat + 0.004 * (t - 11 * 60_000L) / (5 * 60_000.0), car.lon), 5.3)
                else -> Fix(office, 0.0)
            }
        }, minutes = 22)
        val spot = checkNotNull(store.get()) { "no spot at all" }
        val off = MapMath.distanceM(spot.at, car)
        assertTrue("the car is said to be ${off.toInt()} m from where it stands", off < 50)
    }

    // ---- just before midnight ------------------------------------------------------------------------------------------------

    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: LocalDate, h: Int, m: Int) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val tonight = LocalDate.of(2026, 12, 23)                   // a Wednesday
    private val shifts = listOf(1L, 2, 7, 8).map { NavStart(at(tonight.minusDays(it), 23, 57), "home", "Home") }

    @Test fun `the late shift is offered its way home before midnight`() {
        assertEquals("Home", RoutineFinder.suggest(shifts, at(tonight, 23, 57), zone)?.label)
    }

    /** She offered, the driver said yes at 23:58 and drives; the first five minutes are not over when the date changes. */
    @Test fun `a trip begun at 23 58 is not offered again at 00 01`() {
        val log = shifts + NavStart(at(tonight, 23, 58), "home", "Home")
        assertNull(RoutineFinder.suggest(log, at(tonight.plusDays(1), 0, 1), zone))
    }
}
