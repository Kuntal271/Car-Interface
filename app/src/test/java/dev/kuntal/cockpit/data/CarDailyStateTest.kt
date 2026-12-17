package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.testing.FakeVehicleSource
import dev.kuntal.cockpit.testing.virtualClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The car's everyday state across what a phone does to an app: killed mid-drive and started again. The real vehicle hub, the real
 * trip recorder and the real trips file. docs/teams/car-daily.md.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CarDailyStateTest {
    @get:Rule val dir = TemporaryFolder()
    private val adapter = Settings(source = SourceKind.ObdTcp, tcpHost = "192.168.0.10")

    private fun TestScope.hub(trips: TripStore, scope: kotlinx.coroutines.CoroutineScope, source: FakeVehicleSource) = VehicleHub(
        scope, MutableStateFlow(adapter), { _, _ -> VehicleRepository(source, simulated = false).states() }, trips,
        StandardTestDispatcher(testScheduler), recorder = TripRecorder(wallNow = { 1_765_800_000_000L + currentTimeMs() }, nextId = { currentTimeMs() }),
    )
    private fun TestScope.currentTimeMs() = testScheduler.currentTime

    @Test fun `the app killed twenty minutes into a drive keeps the trip so far, and the drive after the restart is its own trip`() = runTest {
        val file = dir.newFile("trips.tsv")
        val first = FileTripStore(file)
        val src = FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 })
        val life = kotlinx.coroutines.CoroutineScope(coroutineContext + kotlinx.coroutines.Job())
        val h = hub(first, life, src)
        val watch = backgroundScope.launchCollect(h)
        advanceTimeBy(20 * 60_000L); runCurrent()
        life.coroutineContext[kotlinx.coroutines.Job]!!.cancel()             // process death: no flush, no "trip ended"
        watch.cancel()

        val reopened = FileTripStore(file).all()                             // the app started again: the history read from the file
        assertEquals("the drive so far is in the history", 1, reopened.size)
        assertTrue("about 15-20 km of the 20 km driven: ${reopened.single().distanceKm}", reopened.single().distanceKm in 14.0..20.5)
    }

    @Test fun `a checkpoint is replaced by the finished trip, never listed twice`() {
        val store = MemoryTripStore()
        val r = TripRecorder(wallNow = { 1_765_800_000_000L }, nextId = { 7L })
        var t = 0L
        repeat(12 * 60) { t += 1_000; r.accept(dev.kuntal.cockpit.vehicle.VehicleSample(t, speedKmh = 50.0)); r.checkpoint()?.let(store::add) }
        r.flush()?.let(store::add)
        assertEquals(1, store.all().size)
        assertEquals(10.0, store.all().single().distanceKm, 0.2)
    }

    private fun kotlinx.coroutines.CoroutineScope.launchCollect(h: VehicleHub) = launch { h.states.collect { } }
}
