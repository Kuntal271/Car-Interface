package dev.kuntal.cockpit.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The guard's finding G-14 (docs/teams/findings/guard.md): Cockpit Lite lets its service go ten minutes after it left the screen ("a
 * phone put away must not keep its GPS on"), and the hub, which went on reading the speed and held the GPS listener, lets go with it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GuardLiteGpsTest {
    @Test fun `the GPS listener goes with the service's hold`() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        val settings = MutableStateFlow(Settings(source = SourceKind.Gps))
        var gps = false
        val reading = MutableStateFlow(true)                 // wired as CockpitCore wires it
        val hub = VehicleHub(
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), settings,
            { _, _ -> VehicleRepository(GpsSpeed({ gps = true; true }, { gps = false }, { null }, { testScheduler.currentTime }), simulated = false).states() },
            MemoryTripStore(), d, reading = reading,
        )
        var hold: HubHold? = null
        val front = MutableStateFlow(true)
        backgroundScope.launch(d) { HubHolds.of(settings, hub.states, hub.tripOpen, inFront = front).collect { hold = it; reading.value = HubHolds.reads(settings.value.source, it) } }
        runCurrent()
        assertTrue("on screen: the GPS is on", gps)
        front.value = false
        advanceTimeBy(HubHolds.GPS_IDLE_MS - 10_000); runCurrent()
        assertTrue("a stop for petrol does not end it", gps)
        advanceTimeBy(8 * 3_600_000L); runCurrent()
        println("guard: Lite, 8 h behind other apps, no trip: service hold=$hold, GPS listener held=$gps")
        assertEquals(HubHold.None, hold)
        assertFalse(gps)
        front.value = true
        advanceTimeBy(2_000); runCurrent()
        assertTrue("back on screen: on again", gps)
    }
}
