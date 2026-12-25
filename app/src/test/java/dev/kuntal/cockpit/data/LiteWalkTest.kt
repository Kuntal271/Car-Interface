package dev.kuntal.cockpit.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Night C14, S16: Cockpit Lite on the phone, the walk after parking. The hub, Lite's recorder, the GPS source and the parking rule
 * as CockpitCore joins them, on a virtual clock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiteWalkTest {
    private val car = LatLon(12.9716, 77.5946)
    private val wall = 1_800_000_000_000L

    @Test fun `a drive, then a 500 m walk to the chai stall - one trip, and the spot is still the car`() = runTest {
        val store = MemoryParkedStore()
        val trips = MemoryTripStore()
        val driving = DrivingFix()
        val min = 60_000L
        fun at(t: Long): Pair<LatLon, Double> = when {
            t < 10 * min -> car to 40.0
            t < 14 * min -> car to 0.0                                           // parked, four minutes
            t < 20 * min -> LatLon(car.lat + 0.0045 * (t - 14 * min) / (6 * min), car.lon) to 5.0     // 500 m at 5 km/h
            else -> LatLon(car.lat + 0.0045, car.lon) to 0.0                    // at the stall
        }
        var last: Pair<Pair<LatLon, Double>, Long>? = null
        val now = { at(currentTime).also { last = it to currentTime; driving.note(it.second, it.first) }; currentTime }
        val gps = GpsSpeed(start = { true }, stop = { }, speed = { now(); last?.let { (f, t) -> f.second / 3.6 to currentTime - t } }, now = { currentTime })
        val hub = VehicleHub(
            backgroundScope, MutableStateFlow(Settings(carData = false).sanitized()), { _, _ -> VehicleRepository(gps, simulated = false).states() },
            trips, StandardTestDispatcher(testScheduler),
            recorder = TripRecorder(wallNow = { wall + currentTime }, nextId = { currentTime }, awayMs = GpsSpeed.LOST_MS, minTopKmh = DrivingFix.DRIVE_KMH),
            onTripSaved = { t ->
                val fresh = last?.takeIf { currentTime - it.second <= Parking.MAX_FIX_AGE_MS }?.first?.first
                Parking.saved(store, Parking.spot(driving.take(), fresh, null), t, wall + currentTime)
            },
        )
        backgroundScope.launch { hub.states.collect { } }
        advanceTimeBy(26 * min); runCurrent()
        assertEquals("the walk is no trip", 1, trips.all().size)
        assertEquals("the spot is the car", car, store.get()?.at)
    }

    @Test fun `a recorder with an adapter keeps a slow crawl, as before`() {
        val r = TripRecorder()
        for (t in 0L..400_000L step 1_000) r.accept(dev.kuntal.cockpit.vehicle.VehicleSample(tsMs = t, speedKmh = 8.0))
        assertEquals(0.89, r.flush()!!.distanceKm, 0.05)
        val lite = TripRecorder(minTopKmh = DrivingFix.DRIVE_KMH)
        for (t in 0L..400_000L step 1_000) lite.accept(dev.kuntal.cockpit.vehicle.VehicleSample(tsMs = t, speedKmh = 8.0))
        assertNull(lite.flush())
    }
}
