package dev.kuntal.cockpit.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

/**
 * A day of a head unit that loses power with the engine at every stop, with trips named as CockpitCore names them (the hub, the
 * recorder, Lite's GPS, the checkpoint file and the naming rule, on a virtual clock). Everything lies on one road north from Home:
 * a school at 4 km, Work at 10 km, a petrol pump at 13 km, beyond Work.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TripNamesDayTest {
    private val home = LatLon(12.9716, 77.5946)
    private val places = SavedPlaces(Destination("Home", "", home), Destination("Work", "", north(WORK_KM)))
    private val base = 1_800_000_000_000L
    private val trips = MemoryTripStore()
    private val file = Files.createTempDirectory("day").resolve("trip-open.txt").toFile()

    /** One part of the road driven at a steady speed: from [fromKm] at [startMs] to [toKm] at [endMs] (the test's clock). */
    private data class Leg(val startMs: Long, val endMs: Long, val fromKm: Double, val toKm: Double)
    private val legs = mutableListOf<Leg>()

    private fun north(km: Double) = LatLon(home.lat + km / KM_PER_DEG, home.lon)

    /** Where on the road the car is at [t], and how fast it goes: standing where the last leg ended between legs. */
    private fun road(t: Long): Pair<Double, Double> {
        legs.firstOrNull { t in it.startMs until it.endMs }?.let { l ->
            val f = (t - l.startMs).toDouble() / (l.endMs - l.startMs)
            return l.fromKm + (l.toKm - l.fromKm) * f to Math.abs(l.toKm - l.fromKm) / ((l.endMs - l.startMs) / HOUR_MS)
        }
        return (legs.lastOrNull { it.endMs <= t }?.toKm ?: 0.0) to 0.0
    }

    /** Drive from where the car stands to [toKm] at 40 km/h, starting at [startMs]; returns when it arrives. */
    private fun drive(startMs: Long, toKm: Double): Long {
        val from = road(startMs).first
        val end = startMs + (Math.abs(toKm - from) / KMH * HOUR_MS).toLong()
        legs += Leg(startMs, end, from, toKm)
        return end
    }

    /** The unit on: Cockpit with Lite's GPS once a second, until the returned job is cancelled (the power goes). */
    private fun TestScope.unitOn(): Job {
        val job = Job(backgroundScope.coroutineContext[Job])
        val scope = CoroutineScope(backgroundScope.coroutineContext + job)
        val fixes = TripFixes()
        var lastFix: Pair<Double, Long>? = null
        var hub: VehicleHub? = null
        scope.launch {
            while (true) {
                val (km, kmh) = road(currentTime)
                lastFix = kmh / KMH_PER_MPS to currentTime
                fixes.fix(TimedFix(north(km), base + currentTime), hub?.tripOpen?.value == true)
                delay(1_000)
            }
        }
        val source = GpsSpeed(start = { true }, stop = { }, speed = { lastFix?.let { (v, t) -> v to currentTime - t } }, now = { currentTime })
        hub = VehicleHub(
            scope, MutableStateFlow(Settings(carData = false).sanitized()),
            { _, a -> VehicleRepository(source, simulated = false, startTrip = a ?: TripState()).states() },
            trips, StandardTestDispatcher(testScheduler),
            recorder = TripRecorder(wallNow = { base + currentTime }, nextId = { base + currentTime }, awayMs = GpsSpeed.LOST_MS),
            checkpoints = TripCheckpointStore(file), wallNow = { base + currentTime },
            nameTrip = { t -> fixes.take().let { (s, e) -> TripPlaces.name(t, s, e, places) } },
        )
        return job
    }

    private fun TestScope.until(ms: Long) { advanceTimeBy(ms - currentTime); runCurrent() }
    private fun TestScope.powerCut(unit: Job) { unit.cancel(); runCurrent() }

    @Test fun `a day with the power gone at every stop - every trip named, the one only passing Work not called to Work`() = runTest {
        // Morning: Home, the school on the way (the unit off for four minutes: the same drive goes on), Work.
        val atSchool = drive(10_000, SCHOOL_KM)
        val leaveSchool = atSchool + 4 * MIN + 30_000
        val atWork = drive(leaveSchool + 20_000, WORK_KM)
        var unit = unitOn()
        until(atSchool + 30_000); powerCut(unit)
        until(leaveSchool); unit = unitOn()
        until(atWork + 30_000); powerCut(unit)
        // Evening: on to the pump, beyond Work; off there for a quarter of an hour (a new trip after it), then Home past Work.
        val evening = 10 * HOUR_MS.toLong()
        val atPump = drive(evening + 20_000, PUMP_KM)
        val leavePump = atPump + 15 * MIN
        val atHome = drive(leavePump + 20_000, 0.0)
        until(evening); unit = unitOn()
        until(atPump + 30_000); powerCut(unit)
        until(leavePump); unit = unitOn()
        until(atHome + 30_000); powerCut(unit)
        // Next morning the unit is on again, at Home, and the last trip is filed.
        until(atHome + 12 * HOUR_MS.toLong()); unit = unitOn()
        until(currentTime + MIN)
        powerCut(unit)

        val day = trips.all().sortedBy { it.startMs }
        assertEquals("the morning is one drive", 3, day.size)
        assertEquals(listOf("Home to Work", "From Work", "To Home"), day.map { it.ends?.label() })
    }

    private companion object {
        const val MIN = 60_000L
        const val HOUR_MS = 3_600_000.0
        const val KMH = 40.0
        const val KMH_PER_MPS = 3.6
        const val KM_PER_DEG = 111.32
        const val SCHOOL_KM = 4.0
        const val WORK_KM = 10.0
        const val PUMP_KM = 13.0
    }
}
