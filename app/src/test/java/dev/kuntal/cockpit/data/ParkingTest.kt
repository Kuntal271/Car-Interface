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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Item 10, the data: the spot is noted when a finished trip is saved, from a fresh fix only, one spot kept, never from the simulator. */
@OptIn(ExperimentalCoroutinesApi::class)
class ParkingTest {
    @get:Rule val dir = TemporaryFolder()
    private val spot = LatLon(12.9716, 77.5946)

    @Test fun `one spot in the app's own file, replaced by the next, cleared on forget, damage is no spot`() {
        val f = dir.newFile(Parking.FILE)
        val s = FileParkedStore(f)
        assertNull(s.get())
        s.put(ParkedSpot(spot, 1_000)); s.put(ParkedSpot(LatLon(13.0, 77.6), 2_000))
        assertEquals(ParkedSpot(LatLon(13.0, 77.6), 2_000), FileParkedStore(f).get())
        assertEquals(1, f.readLines().size)
        s.clear(); assertNull(FileParkedStore(f).get())
        f.writeText("NaN\tabc\t5\n"); assertNull(FileParkedStore(f).get())
        f.writeText("95.0\t77.0\t5\n"); assertNull("a latitude no place has", FileParkedStore(f).get())
    }

    @Test fun `a trip that ended with no fresh fix forgets the old spot instead of keeping a wrong one`() {
        val s = MemoryParkedStore(ParkedSpot(spot, 1_000))
        Parking.tripEnded(s, null, 9_000)
        assertNull(s.get())
        Parking.tripEnded(s, spot, 9_000)
        assertEquals(ParkedSpot(spot, 9_000), s.get())
    }

    private val adapter = Settings(source = SourceKind.ObdTcp, tcpHost = "192.168.0.10")

    private fun TestScope.hub(source: FakeVehicleSource, settings: Settings, saved: MutableList<TripRecord>) = VehicleHub(
        backgroundScope, MutableStateFlow(settings), { s, _ -> VehicleRepository(source, simulated = s.source == SourceKind.Simulator).states() },
        MemoryTripStore(), StandardTestDispatcher(testScheduler),
        recorder = TripRecorder(wallNow = { 1_800_000_000_000L }, nextId = { currentTime }), onTripSaved = { saved += it },
    )

    @Test fun `the spot is noted once, when the finished trip is saved, not at each checkpoint of the trip`() = runTest {
        val saved = mutableListOf<TripRecord>()
        val src = FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { t -> if (t < 12 * 60_000L) 40.0 else 0.0 })
        val h = hub(src, adapter, saved)
        backgroundScope.launch { h.states.collect { } }
        advanceTimeBy(17 * 60_000L); runCurrent()                          // 12 min of driving (two checkpoints), then parked 5 min
        assertEquals(1, saved.size)
        assertTrue(saved.single().distanceKm > 7.5)
    }

    @Test fun `a simulator drive never notes a spot`() = runTest {
        val saved = mutableListOf<TripRecord>()
        val src = FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { t -> if (t < 12 * 60_000L) 40.0 else 0.0 })
        val h = hub(src, Settings(source = SourceKind.Simulator), saved)
        backgroundScope.launch { h.states.collect { } }
        advanceTimeBy(17 * 60_000L); runCurrent()
        assertTrue(saved.isEmpty())
    }
}
