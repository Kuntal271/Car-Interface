package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.testing.FakeVehicleSource
import dev.kuntal.cockpit.testing.virtualClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The trip in progress through a killed process (ADR-0008 part 4): the real hub, recorder, trips file and checkpoint file, a fake
 * adapter and a virtual clock. A "process" is a scope that is cancelled without any goodbye (no flush, no "trip ended"), and the
 * next one is a new hub over the same two files, as Android starting the app again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TripCheckpointTest {
    @get:Rule val dir = TemporaryFolder()
    private val adapter = Settings(source = SourceKind.ObdTcp, tcpHost = "192.168.0.10")
    private val tripsFile by lazy { dir.newFile("trips.tsv") }
    private val openFile by lazy { java.io.File(dir.root, "trip-open.txt") }
    private val bad = mutableListOf<String>()
    private var written = 0L

    /** The wall clock: a real date, plus the virtual time, plus [jump] (a night, a clock not yet set). */
    private var jump = 0L
    private fun TestScope.wall() = DAY + testScheduler.currentTime + jump

    private val alive = mutableListOf<Job>()

    /** runTest, and every process still running killed at the end: an endless adapter left running kept the virtual clock busy. */
    private fun drive(body: suspend TestScope.() -> Unit) = runTest {
        try { body() } finally { alive.forEach { it.cancel() } }
    }

    private inner class Process(val hub: VehicleHub, val job: Job, val trips: FileTripStore) {
        fun kill() = job.cancel()
        val tripA: TripState get() = hub.states.replayCache.last().trip
    }

    /** One run of the app: a new hub over the same files, driven by [src]. */
    private fun TestScope.start(
        src: dev.kuntal.cockpit.vehicle.VehicleSource, settings: Settings = adapter, history: java.io.File = tripsFile, name: (TripRecord) -> TripRecord = { it },
        look: () -> String? = { null },
    ): Process {
        val job = Job().also { alive += it }
        val life = CoroutineScope(coroutineContext + job)
        val trips = FileTripStore(history)
        val hub = VehicleHub(
            life, MutableStateFlow(settings),
            { s, a -> VehicleRepository(src, simulated = s.source == SourceKind.Simulator, startTrip = a).states() }, trips,
            StandardTestDispatcher(testScheduler),
            recorder = TripRecorder(wallNow = { wall() }, nextId = { wall() }),
            checkpoints = TripCheckpointStore(openFile, { bad += it }) { written += it }, wallNow = { wall() }, nameTrip = name, look = look,
        )
        life.launch { hub.states.collect { } }                     // a screen watching
        return Process(hub, job, trips)
    }

    private suspend fun TestScope.pass(ms: Long) { advanceTimeBy(ms); runCurrent() }

    private fun history() = FileTripStore(tripsFile).all()

    @Test fun `killed mid-drive and reopened within a minute - the trip shows the same distance and keeps counting, one trip in the history`() = drive {
        var kmh = 60.0
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }))
        pass(10 * 60_000L)
        val before = first.tripA.distanceKm
        assertTrue("10 min at 60: $before km", before in 9.8..10.1)
        val firstId = history().single().id                         // the car team's few-minute checkpoint is in the history already
        first.kill()

        pass(45_000)                                                 // Android restarts the app 45 s later
        val second = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }))
        pass(3_000)
        assertEquals("Trip A goes on from where it was, nothing lost or doubled", before, second.tripA.distanceKm, 0.1)
        pass(5 * 60_000L)
        assertEquals("and keeps counting", before + 5.0, second.tripA.distanceKm, 0.1)

        kmh = 0.0
        pass((TripRecorder.STOP_END_SEC + 10) * 1_000L)              // parked: the trip ends
        val trips = history()
        assertEquals("one drive, one trip: $trips", 1, trips.size)
        assertEquals("under the first part's id", firstId, trips.single().id)
        assertEquals("both parts' distance, once each", before + 5.0, trips.single().distanceKm, 0.15)
        assertNull("nothing left open", TripCheckpointStore(openFile).read()?.open)
    }

    @Test fun `reopened next morning - yesterday's trip is in the history once, ending at its last checkpoint, and Trip A goes on`() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        pass(12 * 60_000L)
        val driven = first.tripA.distanceKm
        first.kill()

        jump = 11 * 3_600_000L                                       // the next morning
        val morning = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 0.0 }, connectDelayMs = 2_000))
        pass(500)
        val trips = history()
        assertEquals(1, trips.size)
        assertEquals("all of it up to the last checkpoint (15 s at most is lost)", driven, trips.single().distanceKm, 0.3)
        pass(5_000)
        assertEquals("Trip A resets only when the owner resets it", driven, morning.tripA.distanceKm, 0.3)
        morning.kill()

        start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 0.0 }))
        pass(5_000)
        assertEquals("another restart does not add it again", 1, history().size)
    }

    @Test fun `with the clock not yet set at the restart, the open trip is taken as over, never joined to a later drive`() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 50.0 }))
        pass(8 * 60_000L)
        first.kill()
        jump = -DAY                                                  // a head unit that booted with its clock in 1970
        start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 50.0 }))
        pass(1_000)
        assertEquals(1, history().size)
        assertEquals(50.0 * 8 / 60, history().single().distanceKm, 0.3)
    }

    @Test fun `the engine goes off - the trip is saved once and nothing is left open`() = drive {
        // the car stands half a minute before the ignition goes: a link lost at a standstill closes at once
        val p = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { if (it < 6 * 60_000L - 30_000) 40.0 else 0.0 }, dropAfterMs = 6 * 60_000L))
        pass(6 * 60_000L + 5_000)                                    // the adapter stops answering: Lost
        assertEquals(1, history().size)
        val c = TripCheckpointStore(openFile).read()
        assertNotNull(c)
        assertNull("the trip is closed", c!!.open)
        assertEquals("Trip A is kept", 3.67, c.tripA.distanceKm, 0.1)
        p.kill()
    }

    /** Night C34: [stopMin] standing in the middle of a drive (a level crossing, a jam); five minutes at 40 km/h either side. */
    private fun TestScope.crossing(stopMin: Long, name: (TripRecord) -> TripRecord = { it }) {
        val clock = virtualClock()
        val min = 60_000L
        start(FakeVehicleSource(clock, periodMs = 1_000, speedKmh = {
            val t = clock()
            if (t < 5 * min || t in (5 + stopMin) * min until (10 + stopMin) * min) 40.0 else 0.0
        }), name = name)
    }

    @Test fun `six minutes at a level crossing leave one trip`() = drive {
        crossing(6)
        pass(22 * 60_000L)
        val trips = history()
        assertEquals("one drive", 1, trips.size)
        assertEquals(6.67, trips.single().distanceKm, 0.2)
    }

    @Test fun `a quarter of an hour stopped leaves two trips`() = drive {
        crossing(15)
        pass(31 * 60_000L)
        assertEquals(2, history().size)
    }

    @Test fun `a stop at Work is the end of the drive however short`() = drive {
        crossing(6, name = { it.copy(ends = TripEnds(null, SavedKind.Work)) })
        pass(22 * 60_000L)
        assertEquals(2, history().size)
    }

    /** Night C48: the trip saved keeps the look on screen when it ended. */
    @Test fun `a saved trip keeps the look it was driven in`() = drive {
        start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { if (it < 5 * 60_000L) 40.0 else 0.0 }, dropAfterMs = 6 * 60_000L),
            look = { "Konkan" })
        pass(6 * 60_000L + 5_000)
        assertEquals("Konkan", history().single().look)
    }

    /** Night C3, C10: the adapter misses a few replies at 60 km/h, once and again: one drive, not three. */
    @Test fun `a blip of the adapter at speed, once and twice, leaves one trip`() = drive {
        val clock = virtualClock()
        start(FakeVehicleSource(clock, periodMs = 1_000, speedKmh = { if (clock() < 8 * 60_000L) 60.0 else 0.0 }, dropAfterMs = 3 * 60_000L))
        pass(7 * 60_000L)
        assertNotNull("still open after two blips", TripCheckpointStore(openFile).read()?.open)
        pass(5 * 60_000L)                                            // stopped at 8 min; the third drop comes at a standstill
        val trips = history()
        assertEquals("one drive", 1, trips.size)
        assertEquals("8 km at 60 km/h", 8.0, trips[0].distanceKm, 0.3)
    }

    /** The adapter gone for good at 40 km/h: the drive is closed once the wait is over, not at the first missed reply. */
    @Test fun `an adapter gone at speed and never back closes the trip after the wait`() = drive {
        val clock = virtualClock()
        var starts = 0
        val src = object : dev.kuntal.cockpit.vehicle.VehicleSource {
            override fun samples() = kotlinx.coroutines.flow.flow {
                if (starts++ > 0) throw java.io.IOException("not there")
                while (clock() < 6 * 60_000L) { emit(dev.kuntal.cockpit.vehicle.VehicleSample(tsMs = clock(), speedKmh = 40.0)); kotlinx.coroutines.delay(1_000) }
                throw java.io.IOException("gone")
            }
        }
        start(src)
        pass(6 * 60_000L + 30_000)
        assertNotNull("half a minute after: still open", TripCheckpointStore(openFile).read()?.open)
        pass(2 * 60_000L)
        assertNull("closed after the wait", TripCheckpointStore(openFile).read()?.open)
        assertEquals(1, history().size)
    }

    @Test fun `a damaged or newer checkpoint is ignored, deleted and reported, never a crash`() = drive {
        for (text in listOf("garbage\n\u0000", "cockpit-trip-checkpoint\t2\nsaved\t1\n", "cockpit-trip-checkpoint\t1\nsaved\tNaN\n",
            "cockpit-trip-checkpoint\t1\nsaved\t1\nsource\ttcp\ntripA\tNaN\t0\t-\t-\t0\n")) {
            openFile.writeText(text)
            bad.clear()
            val p = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 0.0 }))
            pass(3_000)
            assertEquals(text, 1, bad.size)
            assertFalse("deleted", openFile.exists() && openFile.readText() == text)
            assertEquals("Trip A from zero", 0.0, p.tripA.distanceKm, 0.0)
            p.kill()
        }
        assertTrue(history().isEmpty())
    }

    @Test fun `the simulator is never checkpointed, and a real adapter's Trip A never shows on the simulator`() = drive {
        val real = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        pass(3 * 60_000L)
        real.kill()
        val saved = TripCheckpointStore(openFile).read()!!

        val sim = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 80.0 }), Settings())
        pass(2_000)
        assertTrue("the demo drive starts at zero: ${sim.tripA.distanceKm}", sim.tripA.distanceKm < 0.1)
        pass(5 * 60_000L)
        sim.kill()
        val after = TripCheckpointStore(openFile).read()
        assertEquals("the real adapter's Trip A is untouched by the demo drive", saved.tripA.distanceKm, after?.tripA?.distanceKm ?: -1.0, 0.0)
        assertTrue("no demo trip in the history: ${history()}", history().all { it.distanceKm < 3.1 })
    }

    @Test fun `a long drive writes about the same each hour, not more and more (guard G-11)`() = drive {
        start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        val perHour = (1..3).map { written.also { pass(3_600_000L) }.let { before -> written - before } }
        println("checkpoint characters per hour: $perHour")
        // every 15 s the whole trip so far was 11 MB over three hours; the third hour now writes about what the first did
        assertTrue("$perHour", perHour.last() < perHour.first() * 2)
        assertTrue("$perHour", perHour.sum() < 5_000_000)
        assertEquals(HUB_MIN, VehicleHub.checkpointEvery(0))
        assertEquals(3 * HUB_MIN, VehicleHub.checkpointEvery(2 * 3_600_000L + 1))
    }

    @Test fun `a finished trip is saved with the names its ends were given, and kept through the history file`() = drive {
        val ends = TripEnds(SavedKind.Home, SavedKind.Work)
        val p = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 40.0 }, dropAfterMs = 6 * 60_000L), name = { it.copy(ends = ends) })
        pass(6 * 60_000L + 5_000)
        assertEquals("Home to Work", history().single().ends?.label())
        p.kill()
    }

    @Test fun `the hub says a trip is open while driving, after a restart that may drive on, and not once it is over`() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 40.0 }))
        assertFalse("nothing open before the first reading", first.hub.tripOpen.value)
        pass(3 * 60_000L)
        assertTrue("driving", first.hub.tripOpen.value)
        first.kill()
        // killed at the lights: the restart carries the trip until the car drives on or ten minutes pass
        val second = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 0.0 }, dropAfterMs = 1_000))
        pass(500)
        assertTrue("the carried trip may still go on", second.hub.tripOpen.value)
        pass(VehicleHub.RESUME_MS + 60_000L)
        assertFalse("ten minutes with no drive: it went into the history", second.hub.tripOpen.value)
        assertEquals(1, history().size)
    }

    @Test fun `a restart that does not drive on within ten minutes keeps the open trip as it was`() = drive {
        var kmh = 60.0
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }))
        pass(6 * 60_000L)
        val driven = first.tripA.distanceKm
        first.kill()
        kmh = 0.0
        start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }))       // parked, engine on, app reopened
        pass(11 * 60_000L)
        kmh = 50.0
        pass(5 * 60_000L)                                            // a new drive much later
        kmh = 0.0
        pass((TripRecorder.STOP_END_SEC + 10) * 1_000L)              // and parked: it ends
        val trips = history().sortedBy { it.startMs }
        assertEquals("the old trip and the new one, apart: $trips", 2, trips.size)
        assertEquals(driven, trips[0].distanceKm, 0.3)
        assertEquals(50.0 * 5 / 60, trips[1].distanceKm, 0.2)
    }

    @Test fun `the first attempt to reach the adapter fails after the restart - still one drive, one trip`() = drive {
        var kmh = 60.0
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }))
        pass(8 * 60_000L)
        val before = first.tripA.distanceKm
        first.kill()
        pass(30_000)
        // the adapter still holds the dead process's connection: the first attempt fails (Lost), the second connects
        val second = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }, failFirst = 1))
        pass(4 * 60_000L)
        assertEquals(before + 60.0 * (4 * 60 - 1) / 3_600, second.tripA.distanceKm, 0.2)
        kmh = 0.0
        pass((TripRecorder.STOP_END_SEC + 10) * 1_000L)
        assertEquals("one trip: ${history()}", 1, history().size)
        assertEquals(before + 4.0, history().single().distanceKm, 0.2)
    }

    @Test fun `the owner resets Trip A and the app is killed seconds later - the reset stays`() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        pass(5 * 60_000L)
        TripResets.a.set(true)
        pass(3_000)                                                  // well inside the 15 s between checkpoints
        assertTrue(first.tripA.distanceKm < 0.1)
        first.kill()
        val second = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        pass(2_000)
        assertTrue("the reset was undone: ${second.tripA.distanceKm}", second.tripA.distanceKm < 0.2)
        TripResets.a.set(false)
    }

    @Test fun `power cut straight after the engine went off - the trip is put back from the checkpoint`() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { if (it < 6 * 60_000L - 30_000) 40.0 else 0.0 }, dropAfterMs = 6 * 60_000L))
        pass(6 * 60_000L + 3_000)                                    // parked, engine off: the trip is saved, its history write in flight
        first.kill()
        val lost = dir.newFile("trips-after-power-cut.tsv")          // the history write never reached the disk
        start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 0.0 }), history = lost)
        pass(1_000)
        assertEquals(1, FileTripStore(lost).all().size)
        assertEquals(3.67, FileTripStore(lost).all().single().distanceKm, 0.1)
    }

    @Test fun `started again and again while parked, the ten minutes are counted from the drive, not from each restart`() = drive {
        var kmh = 60.0
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }))
        pass(6 * 60_000L)
        first.kill()
        kmh = 0.0
        repeat(3) {                                                  // the app killed and started every 6 min, the car parked
            val p = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }))
            pass(6 * 60_000L)
            p.kill()
        }
        kmh = 50.0
        val later = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { kmh }))
        pass(5 * 60_000L)
        kmh = 0.0
        pass((TripRecorder.STOP_END_SEC + 10) * 1_000L)
        assertEquals("the parked-over trip and the new drive, apart: ${history()}", 2, history().size)
        later.kill()
    }

    // ---- the pieces ---------------------------------------------------------------------------------------------------------------

    @Test fun `joining two parts adds distance, fuel and habits once and keeps the first part's id`() {
        val a = TripRecord(7, 1_000, 601_000, 10.0, 60.0, 90.0, 0.8, 0.7, List(3) { TripPoint(60.0, null) },
            listOf(TripEvent(TripEventKind.TopSpeed, "Top speed 90 km/h", 100)), habits = DriveHabits(1, 2, 30, 0))
        val b = TripRecord(9, 700_000, 1_000_000, 5.0, 60.0, 110.0, 0.6, 0.3, List(2) { TripPoint(80.0, null) },
            listOf(TripEvent(TripEventKind.TopSpeed, "Top speed 110 km/h", 50)), habits = DriveHabits(0, 1, 0, 20))
        val j = TripJoin.join(a, b)
        assertEquals(7, j.id); assertEquals(1_000, j.startMs); assertEquals(1_000_000, j.endMs)
        assertEquals(15.0, j.distanceKm, 1e-9)
        assertEquals("over the driving time only (15 km in 15 min)", 60.0, j.avgKmh, 1e-6)
        assertEquals(110.0, j.topKmh, 0.0); assertEquals(0.8, j.maxBoostBar!!, 0.0); assertEquals(1.0, j.fuelL!!, 1e-9)
        assertEquals(5, j.points.size)
        assertEquals("the top speed event is the second part's, on the joined chart", 600 + 50, j.events.single { it.kind == TripEventKind.TopSpeed }.atSec)
        assertEquals(DriveHabits(1, 3, 30, 20), j.habits)
    }

    @Test fun `a checkpoint reads back as written, and a damaged one is never half applied`() {
        val open = TripRecord(3, 10, 20, 1.5, 30.0, 70.0, null, null, emptyList(), emptyList())
        val c = TripCheckpoint(1_765_800_000_000L, "tcp:192.168.0.10:35000", TripState(12.5, 40.0, 120.0, 9.8, 150.0, 1_125), open)
        val back = TripCheckpointStore.decode(TripCheckpointStore.encode(c).lines())!!
        assertEquals(c.copy(tripA = c.tripA.copy(avgKmh = back.tripA.avgKmh)), back)
        assertEquals(40.0, back.tripA.avgKmh, 0.01)
        val cut = TripCheckpointStore.encode(c).lines().dropLast(2)  // a power cut half way through (the rename makes it impossible, still)
        assertEquals("without its open trip line it is a checkpoint without an open trip", null, TripCheckpointStore.decode(cut)?.open)
        assertNull(TripCheckpointStore.decode(TripCheckpointStore.encode(c).replace("12.5", "-1").lines()))
    }

    /** Backlog 7: the driving time at which the break line was said goes with the open drive through a restart. */
    @Test fun theBreakSaidGoesWithTheDriveThroughARestart() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        pass(12 * 60_000L)
        first.hub.breakSaidMs = 7_200_000L; pass(1_000)
        first.kill()
        jump = 3 * 60_000L                                                     // a petrol stop
        val second = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        pass(5_000)
        assertEquals(7_200_000L, second.hub.resumedBreakSaidMs)
        assertTrue("and the drive's own time: ${second.hub.resumedDriveMs}", (second.hub.resumedDriveMs ?: 0) >= 11 * 60_000L)
        assertEquals("an older file without the row reads as not said", 0L,
            TripCheckpointStore.decode(TripCheckpointStore.encode(TripCheckpointStore(openFile).read()!!.copy(breakSaidMs = 0)).lines())!!.breakSaidMs)
    }

    /** The head unit loses power with the ignition: no trip there ends any other way than at the next start (night architecture 6). */
    @Test fun `a trip closed at the next start keeps the look it was driven in`() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }), look = { "Konkan" })
        pass(12 * 60_000L)
        assertEquals("written every few minutes already", "Konkan", history().single().look)
        first.kill()
        jump = 11 * 3_600_000L                                       // the next morning, in another look
        start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 0.0 }, connectDelayMs = 2_000), look = { "Ford" })
        pass(60_000)
        assertEquals("Konkan", history().single().look)
    }

    // ---- the architect's review of parking (docs/teams/plans/review-car-guard.md on claude/team-arch) ----
    /** The unit loses power with the ignition: the trip is closed at the next start, from its checkpoint. */
    @Test fun aTripClosedAtTheNextStartDoesNotLeaveTheSpotOfTheTripBefore() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        pass(12 * 60_000L)
        first.kill()
        jump = 11 * 3_600_000L                                       // the next morning
        val yesterday = ParkedSpot(LatLon(12.9, 77.5), 1_000)        // where it was left before that drive
        val store = MemoryParkedStore(yesterday)
        val life = CoroutineScope(coroutineContext + Job().also { alive += it })
        val trips = FileTripStore(tripsFile)
        val src = FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 0.0 }, connectDelayMs = 2_000)
        var told = 0
        val hub = VehicleHub(
            life, MutableStateFlow(adapter), { s, a -> VehicleRepository(src, simulated = false, startTrip = a).states() }, trips,
            StandardTestDispatcher(testScheduler), recorder = TripRecorder(wallNow = { wall() }, nextId = { wall() }),
            checkpoints = TripCheckpointStore(openFile, onBad = { bad += it }), wallNow = { wall() },
            onTripSaved = { told++; Parking.tripEnded(store, null, wall()) },          // no fresh fix: the old spot must go
        )
        life.launch { hub.states.collect { } }
        pass(60_000)
        assertEquals("control: the drive is in the history", 1, history().size)
        assertNull("the car has moved since: 12 km", store.get())
    }

    private companion object {
        const val DAY = 1_765_800_000_000L
        const val HUB_MIN = VehicleHub.CHECKPOINT_MS
    }

    // ---- production audit ----

    /** Five minutes at 40, [stopMin] standing, five more; the engine goes off half a minute after the second stop, for good. */
    private fun TestScope.crossingThenOff(stopMin: Long, name: (TripRecord) -> TripRecord = { it }) {
        val clock = virtualClock()
        val min = 60_000L
        var starts = 0
        start(object : dev.kuntal.cockpit.vehicle.VehicleSource {
            override fun samples() = kotlinx.coroutines.flow.flow {
                if (starts++ > 0) throw java.io.IOException("ignition off")
                while (clock() < (10 + stopMin) * min + 30_000) {
                    val t = clock()
                    val kmh = if (t < 5 * min || t in (5 + stopMin) * min until (10 + stopMin) * min) 40.0 else 0.0
                    emit(dev.kuntal.cockpit.vehicle.VehicleSample(tsMs = t, speedKmh = kmh)); kotlinx.coroutines.delay(1_000)
                }
                throw java.io.IOException("ignition off")
            }
        }, name = name)
    }

    @Test fun `a level crossing leaves one trip when the drive ends by switching the engine off`() = drive {
        crossingThenOff(6)
        pass(20 * 60_000L)
        val trips = history()
        assertEquals("one drive: $trips", 1, trips.size)
        assertEquals(6.67, trips.single().distanceKm, 0.2)
    }

    @Test fun `a stop at Work ends the drive then too`() = drive {
        crossingThenOff(6, name = { it.copy(ends = TripEnds(null, SavedKind.Work)) })
        pass(20 * 60_000L)
        assertEquals(2, history().size)
    }

    /** The unit loses power with the ignition: the second part is closed at the next start, and still belongs to the first. */
    @Test fun `a level crossing leaves one trip when the unit loses power with the ignition`() = drive {
        for (back in listOf(30_000L, 11 * 3_600_000L)) {             // started again at once and left standing, and the next morning
            tripsFile.writeText(""); openFile.delete(); jump = 0
            val clock = virtualClock()
            val t0 = clock()
            val min = 60_000L
            val p = start(FakeVehicleSource(clock, periodMs = 1_000, speedKmh = {
                val t = clock() - t0
                if (t < 5 * min || t in 11 * min until 16 * min) 40.0 else 0.0
            }))
            pass(16 * min + 30_000)
            p.kill()
            jump = back
            val q = start(FakeVehicleSource(clock, periodMs = 1_000, speedKmh = { 0.0 }))
            pass(12 * min)
            val trips = history()
            assertEquals("back after $back ms, one drive: $trips", 1, trips.size)
            assertEquals(6.67, trips.single().distanceKm, 0.3)
            q.kill()
        }
    }

    @Test fun `an adapter that never answers writes the same checkpoint once, not at every try`() = drive {
        start(FakeVehicleSource(virtualClock(), periodMs = 1_000, failFirst = Int.MAX_VALUE))
        pass(5 * 60_000L)
        val early = written
        assertTrue("Trip A is kept", early > 0)
        pass(3_600_000L)
        assertEquals("an hour of tries later nothing more is written", early, written)
        TripResets.a.set(false)
    }

    @Test fun `an hour's drive writes the history file three times at most, and Trips has the drive so far`() = drive {
        var writes = 0
        val job = Job().also { alive += it }
        val life = CoroutineScope(coroutineContext + job)
        val trips = FileTripStore(tripsFile, writer = { writes++; it.run() })
        val clock = virtualClock()
        val src = FakeVehicleSource(clock, periodMs = 1_000, speedKmh = { if (clock() < 3_600_000L) 60.0 else 0.0 })
        val hub = VehicleHub(
            life, MutableStateFlow(adapter), { _, a -> VehicleRepository(src, simulated = false, startTrip = a).states() }, trips,
            StandardTestDispatcher(testScheduler), recorder = TripRecorder(wallNow = { wall() }, nextId = { wall() }),
            checkpoints = TripCheckpointStore(openFile), wallNow = { wall() },
        )
        life.launch { hub.states.collect { } }
        pass(31 * 60_000L)
        assertEquals("the open drive in the list", 30.0, trips.all().single().distanceKm, 0.5)
        assertEquals("and in the file, from its first minutes", 1, history().size)
        pass(34 * 60_000L)
        assertEquals("the finished drive", 60.0, history().single().distanceKm, 0.3)
        assertTrue("$writes writes", writes <= 3)
    }

    /** Part A, a stand, part C, a kill, a creep too short to be a trip, a stand, part D within ten minutes of A's end. */
    @Test fun `a part carried over a restart in a long jam is not lost when the car drives on`() = drive {
        for (killedAgain in listOf(false, true)) {                   // and killed once more, straight after the carried part was saved
            tripsFile.writeText(""); openFile.delete()
            val clock = virtualClock()
            val t0 = clock()
            var creep = false
            val src = {
                FakeVehicleSource(clock, periodMs = 1_000, speedKmh = {
                    when (clock() - t0) {
                        in 0 until 300_000L, in 500_000L until 590_000L, in 840_000L until 1_140_000L -> 40.0
                        else -> if (creep) 5.0 else 0.0
                    }
                })
            }
            val first = start(src())
            pass(590_000L)
            first.kill()
            pass(10_000)
            creep = true
            var p = start(src())
            pass(30_000)
            creep = false
            while (clock() - t0 < 830_000L && history().sumOf { it.distanceKm } < 4.0) pass(1_000)
            assertEquals("A and C, one line: ${history()}", 4.33, history().single().distanceKm, 0.3)
            if (killedAgain) { p.kill(); p = start(src()) }
            pass(1_140_000L + (TripRecorder.STOP_END_SEC + 10) * 1_000L - (clock() - t0))
            val trips = history()
            assertEquals("killed again $killedAgain, one drive: $trips", 1, trips.size)
            assertEquals("A, C and D", 7.67, trips.single().distanceKm, 0.3)
            p.kill()
        }
    }
}
