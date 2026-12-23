package dev.kuntal.cockpit.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.ZoneId

/**
 * The owner's week, round six, the rules (docs/teams/findings/drive.md): the names of trips, joined to the hub, the recorder, the GPS
 * source and the checkpoint as CockpitCore joins them, on a virtual clock; and the odometer with a typing mistake in it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DriveWeekSixRulesTest {
    private val home = LatLon(12.9716, 77.5946)
    private val work = LatLon(12.9716 + 0.09, 77.5946)                 // 10 km north
    private val places = SavedPlaces(Destination("Home", "", home), Destination("Work", "", work))
    private val base = 1_800_000_000_000L
    private val drive = 15 * MIN                                       // Home to Work at 40 km/h
    private val trips = MemoryTripStore()
    private val file = Files.createTempDirectory("week6").resolve("trip-open.txt").toFile()

    /** Where the car is [t] ms into the way to Work; standing at either end. */
    private fun way(t: Long) = (t.toDouble() / drive).coerceIn(0.0, 1.0).let { LatLon(home.lat + (work.lat - home.lat) * it, home.lon) }
    private fun kmh(t: Long) = if (t in 0 until drive) 40.0 else 0.0

    /** Cockpit running (Lite: the GPS once a second), from now until [Job] is cancelled. [at]: the way driven, by the test's clock. */
    private fun TestScope.cockpit(at: (Long) -> Long, sky: (Long) -> Boolean = { true }): Job {
        val job = Job(backgroundScope.coroutineContext[Job])
        val scope = CoroutineScope(backgroundScope.coroutineContext + job)
        val fixes = TripFixes()
        var lastFix: Pair<Double, Long>? = null
        var hub: VehicleHub? = null
        scope.launch {
            while (true) {
                if (sky(currentTime)) {
                    val t = at(currentTime)
                    lastFix = kmh(t) / 3.6 to currentTime
                    fixes.fix(TimedFix(way(t), base + currentTime), hub?.tripOpen?.value == true)
                }
                kotlinx.coroutines.delay(1_000)
            }
        }
        val source = GpsSpeed(start = { true }, stop = { }, speed = { lastFix?.let { (v, t) -> v to currentTime - t } }, now = { currentTime })
        hub = VehicleHub(
            scope, MutableStateFlow(Settings(carData = false).sanitized()), { _, a -> VehicleRepository(source, simulated = false, startTrip = a ?: TripState()).states() },
            trips, StandardTestDispatcher(testScheduler),
            recorder = TripRecorder(wallNow = { base + currentTime }, nextId = { base + currentTime }, awayMs = GpsSpeed.LOST_MS),
            checkpoints = TripCheckpointStore(file), wallNow = { base + currentTime },
            nameTrip = { t -> fixes.take().let { (s, e) -> TripPlaces.name(t, s, e, places) } },
        )
        return job
    }

    private fun TestScope.run(ms: Long) { advanceTimeBy(ms); runCurrent() }
    private fun names() = trips.all().map { it.ends?.label() }

    /** The plainest day there is: Home, 15 minutes, parked at Work with Cockpit still on. */
    @Test fun `parked at Work with the app still on the trip is Home to Work`() = runTest {
        cockpit({ it - 10_000 })
        run(25 * MIN)
        assertEquals(listOf("Home to Work"), names())
    }

    /** The control: the GPS goes with the engine a minute after parking. */
    @Test fun `parked at Work and the GPS gone the trip is Home to Work`() = runTest {
        cockpit({ it - 10_000 }, sky = { it < drive + 70_000 })
        run(25 * MIN)
        assertEquals(listOf("Home to Work"), names())
    }

    /** The head unit goes off with the engine at Work; it starts again in the evening. */
    @Test fun `the unit off with the engine at Work the trip is named in the evening`() = runTest {
        val morning = cockpit({ it - 10_000 })
        run(drive + 40_000)
        morning.cancel(); runCurrent()
        run(9 * 60 * MIN)
        cockpit({ drive })
        run(2 * MIN)
        assertEquals("one trip", 1, trips.all().size)
        assertEquals(listOf("Home to Work"), names())
    }

    /** Killed and started again half-way: one drive, and where it began was seen. */
    @Test fun `a drive joined over a restart keeps where it began`() = runTest {
        val first = cockpit({ it - 10_000 })
        run(7 * MIN)
        first.cancel(); runCurrent()
        run(20_000)
        cockpit({ it - 10_000 }, sky = { it < drive + 70_000 })
        run(20 * MIN)
        assertEquals("one drive", 1, trips.all().size)
        assertEquals(listOf("Home to Work"), names())
    }

    /** Petrol for eight minutes with the unit off, then on past Work with the GPS lost there: the end of the drive was not seen. */
    @Test fun `after a petrol stop a drive past Work is not called to Work`() {
        fun part(from: Long, to: Long) = TripRecord(base + from, base + from, base + to, (to - from) / 3_600_000.0 * 40, 40.0, 45.0, null, null,
            List(((to - from) / 1000 / TripRecord.STEP_SEC).toInt()) { TripPoint(40.0, null) }, emptyList())
        val joined = TripJoin.join(part(0, 10 * MIN), part(18 * MIN, 24 * MIN))
        val passing = TimedFix(work, base + 20 * MIN)                  // four minutes, 2.7 km, before the end
        assertNull("named after a place it only passed", TripPlaces.name(joined, null, passing, places).ends?.to)
    }

    // ---- the odometer -------------------------------------------------------------------------------------------------------------

    private fun fill(day: Int, odo: Int?) = FuelFill(day.toLong() + 1, base + day * 24 * 60 * MIN, 30.0, 3_200, odo)
    private fun stats(vararg f: FuelFill) = FuelStats.of(f.toList(), emptyList(), base + 40L * 24 * 60 * MIN, ZoneId.of("Asia/Kolkata"))

    @Test fun `with a drive Cockpit missed the odometer gives the mileage`() {
        val s = stats(fill(0, 52_840), fill(7, 53_290))
        assertEquals(15.0, s.kmPerL!!, 0.01)
        assertEquals(MileageFrom.Odometer, s.from)
    }

    /** 5,284 for 52,840 in the first fill-up, "Save again" at the question about the jump, and then three right ones. */
    @Test fun `one mistyped reading does not take the mileage away for months`() {
        val s = stats(fill(0, 5_284), fill(7, 53_290), fill(14, 53_740), fill(21, 54_190), fill(28, 54_640))
        assertEquals("the last four fills say 15 km/L", 15.0, s.kmPerL ?: 0.0, 0.01)
    }

    private companion object { const val MIN = 60_000L }
}
