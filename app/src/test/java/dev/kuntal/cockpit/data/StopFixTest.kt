package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The architect's question on item 10: with an OBD adapter nothing held the GPS, so the spot at a trip's end was often missing. */
@OptIn(ExperimentalCoroutinesApi::class)
class StopFixTest {
    private val here = LatLon(12.9716, 77.5946)
    private fun at(kmh: Double, link: Link = Link.Connected) = VehicleUiState(sample = VehicleSample(tsMs = 0, speedKmh = kmh), link = link)

    @Test fun theCarStandsWithATripOpenOrTheAdapterFellSilent() {
        assertTrue(StopFix.standing(at(0.0), tripOpen = true))
        assertTrue("the ignition went off with the adapter", StopFix.standing(at(50.0, Link.Lost), tripOpen = true))
        assertFalse("driving", StopFix.standing(at(50.0), tripOpen = true))
        assertFalse("no trip: nothing to note", StopFix.standing(at(0.0), tripOpen = false))
        assertFalse("the simulator is never recorded", StopFix.standing(at(0.0, Link.Simulated), tripOpen = true))
    }

    @Test fun oneFixIsAskedForAtTheStopAndKeptUntilTheCarMoves() = runTest {
        val stop = StopFix()
        val standing = MutableStateFlow(false)
        var asked = 0
        val gps = CompletableDeferred<LatLon?>()
        val job = launch { stop.watch(standing) { asked++; gps.await() } }
        runCurrent()
        assertEquals("driving: the GPS is left alone", 0, asked)
        standing.value = true; runCurrent()
        assertEquals("the car stopped: one fix asked for", 1, asked)
        gps.complete(here); runCurrent()
        assertEquals("the trip that ends here is noted here", here, stop.spot())
        standing.value = false; runCurrent()
        assertNull("it moved on: that fix is no longer where it is", stop.spot())
        job.cancel()
    }

    @Test fun movingOnBeforeAFixCameCancelsTheAsk() = runTest {
        val stop = StopFix()
        val standing = MutableStateFlow(true)
        var released = false
        val job = launch { stop.watch(standing) { try { CompletableDeferred<LatLon?>().await() } finally { released = true } } }
        runCurrent()
        standing.value = false; runCurrent()
        assertTrue("the GPS is let go when the car moves on", released)
        assertNull(stop.spot())
        job.cancel()
    }
}
