package dev.kuntal.cockpit.lifecycle

import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.TripRecorder
import dev.kuntal.cockpit.data.VehicleHub
import dev.kuntal.cockpit.data.VehicleRepository
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.throttleLatest
import dev.kuntal.cockpit.perf.PerfMode
import dev.kuntal.cockpit.testing.FakeVehicleSource
import dev.kuntal.cockpit.testing.kmCovered
import dev.kuntal.cockpit.testing.virtualClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the vehicle state does when the launcher activity is stopped because the owner opened Maps, Radio or any other app
 * (finding ARCH-01, docs/reviews/architecture.md). These tests were first written as a characterisation of the defect (polling
 * stopped 10 s after onStop, Trip A restarted from zero, the first frame back was a stale reading labelled Connected) and are now
 * inverted against [VehicleHub], the process-scoped owner of the car's state.
 *
 * [screenState] is the ViewModel's chain on top of the hub (rate limit, stateIn with WhileSubscribed). The "screen" is a collector,
 * because `collectAsStateWithLifecycle` cancels its collection in onStop and restarts it in onStart.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LauncherBackgroundingTest {

    private val adapter = Settings(source = SourceKind.ObdTcp, tcpHost = "192.168.0.10")

    private class Rig(val hub: VehicleHub, val settings: MutableStateFlow<Settings>, val trips: MemoryTripStore)

    private fun TestScope.rig(source: FakeVehicleSource, start: Settings = adapter): Rig {
        val settings = MutableStateFlow(start)
        val trips = MemoryTripStore()
        val hub = VehicleHub(
            backgroundScope, settings, { s -> VehicleRepository(source, simulated = s.source == SourceKind.Simulator).states() }, trips,
            StandardTestDispatcher(testScheduler), recorder = TripRecorder(wallNow = { 1_800_000_000_000L }, nextId = { currentTime }),
        )
        return Rig(hub, settings, trips)
    }

    /** The ViewModel's view of the hub. */
    private fun screenState(scope: CoroutineScope, hub: VehicleHub): StateFlow<VehicleUiState> =
        MutableStateFlow(PerfMode.Full).flatMapLatest { m -> hub.states.throttleLatest(m.telemetryPeriodMs) }
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), VehicleUiState())

    private suspend fun TestScope.passTime(ms: Long) { advanceTimeBy(ms); runCurrent() }

    @Test fun aRealAdapterIsStillReadLongAfterTheLauncherIsStopped() = runTest {
        val src = FakeVehicleSource(virtualClock(), speedKmh = { 100.0 })
        val state = screenState(backgroundScope, rig(src).hub)

        val screen = launch { state.collect { } }                       // onStart
        passTime(10_000)
        screen.cancel()                                                 // onStop: the owner opened Maps
        passTime(120_000)
        assertEquals("two minutes in Maps: the adapter is still read", 1, src.active)
        assertEquals("and never reconnected", 1, src.starts)
    }

    @Test fun tripACountsTheDrivingDoneWhileAnotherAppIsInFront() = runTest {
        val src = FakeVehicleSource(virtualClock(), speedKmh = { 100.0 })      // the car cruises at 100 km/h the whole time
        val state = screenState(backgroundScope, rig(src).hub)

        val screen = launch { state.collect { } }
        passTime(10_000)
        screen.cancel()
        passTime(30_000)                                                // 30 s in Maps

        val back = launch { state.collect { } }
        passTime(10_000)
        back.cancel()

        val driven = kmCovered(100.0, currentTime)
        val counted = state.value.trip.distanceKm
        assertEquals("one session", 1, src.starts)
        assertTrue("counted $counted km of the $driven km driven", counted > 0.95 * driven)
    }

    @Test fun aTripDrivenWithNoScreenWatchingIsRecorded() = runTest {
        var kmh = 60.0
        val src = FakeVehicleSource(virtualClock(), speedKmh = { kmh })
        val rig = rig(src)
        passTime(60_000)                                                // a minute at 60 km/h with the launcher in the background
        kmh = 0.0
        passTime((TripRecorder.STOP_END_SEC + 5) * 1_000L)              // parked: the trip ends
        val trips = rig.trips.all()
        assertEquals("the trip was saved with no screen at all", 1, trips.size)
        assertTrue("about a kilometre: ${trips[0].distanceKm}", trips[0].distanceKm in 0.9..1.1)
    }

    @Test fun theSimulatorStopsWhenNobodyWatchesAndRestartsFresh() = runTest {
        val src = FakeVehicleSource(virtualClock(), speedKmh = { 100.0 })
        val state = screenState(backgroundScope, rig(src, start = Settings()).hub)

        val first = launch { state.collect { } }
        passTime(5_000)
        first.cancel()
        passTime(60_000)
        assertEquals("nobody watches the simulator: it is stopped (PERF-17)", 0, src.active)

        val seen = mutableListOf<VehicleUiState>()
        val back = launch { state.collect { seen += it } }
        runCurrent()
        passTime(1_000)
        back.cancel()
        // The screen's own last value comes first (it is what was on screen when the owner left); every value after it is fresh,
        // because the hub's replay was dropped with the stopped source.
        val stale = seen.drop(1).filter { s -> s.sample != null && s.sample!!.tsMs < currentTime - 30_000 }
        assertTrue("stale frames shown: $stale", stale.isEmpty())
        assertEquals(2, src.starts)
    }

    @Test fun comingBackShowsTheLiveReadingAtOnce() = runTest {
        val src = FakeVehicleSource(virtualClock(), speedKmh = { 100.0 }, connectDelayMs = 1_500)      // a real handshake takes seconds
        val state = screenState(backgroundScope, rig(src).hub)

        val first = launch { state.collect { } }
        passTime(5_000)
        first.cancel()
        passTime(60_000)

        val seen = mutableListOf<VehicleUiState>()
        val back = launch { state.collect { seen += it } }
        runCurrent()
        passTime(1_000)
        back.cancel()
        val firstLive = seen.drop(1).first { it.sample != null }       // [0] is the screen's own last value, as on screen when it left
        assertEquals(Link.Connected, firstLive.link)
        assertTrue("the first reading back is fresh: ${currentTime - firstLive.sample!!.tsMs} ms old", firstLive.sample!!.tsMs >= currentTime - 1_200)
        assertTrue("no reconnect in front of the owner: ${seen.map { it.link }.distinct()}", seen.none { it.link == Link.Connecting })
    }

    @Test fun aThemeChangeKeepsTheSessionAndASourceChangeStartsANewOne() = runTest {
        val src = FakeVehicleSource(virtualClock(), speedKmh = { 100.0 })
        val rig = rig(src)
        passTime(5_000)
        rig.settings.value = rig.settings.value.copy(theme = dev.kuntal.cockpit.data.ThemeId.Midnight)
        passTime(5_000)
        assertEquals("a theme never reconnects", 1, src.starts)
        rig.settings.value = rig.settings.value.copy(tcpHost = "192.168.0.11")
        passTime(5_000)
        assertEquals("a new adapter address is a new session", 2, src.starts)
        assertNotEquals(0, src.active)
    }
}
