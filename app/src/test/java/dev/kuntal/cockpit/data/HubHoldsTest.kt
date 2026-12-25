package dev.kuntal.cockpit.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** When the process is held for the car (ADR-0008 part 3): a real adapter, or a trip open; never the simulator. */
@OptIn(ExperimentalCoroutinesApi::class)
class HubHoldsTest {
    private val settings = MutableStateFlow(Settings())
    private val link = MutableStateFlow(VehicleUiState(link = Link.Connecting))
    private val open = MutableStateFlow(false)
    private var watching = 0
    private val states = link.onStart { watching++ }.onCompletion { watching-- }

    private fun real() = settings.value.copy(source = SourceKind.ObdBluetooth)

    @Test fun theSimulatorIsNeverHeldAndItsStatesAreNotEvenWatched() = runTest {
        val seen = mutableListOf<HubHold>()
        val job = launch { HubHolds.of(settings, states, open).collect { seen += it } }
        link.value = VehicleUiState(link = Link.Simulated); open.value = true
        advanceTimeBy(HubHolds.LOST_FOR_GOOD_MS * 2); runCurrent()
        assertEquals(listOf(HubHold.None), seen)
        assertEquals("watching the simulator would keep it running on the phone", 0, watching)
        job.cancel()
    }

    /** Night C25: our own map's route is held behind another app, the simulator too, and let go when it ends. */
    @Test fun aRouteIsHeldWithNothingElseAndLetGoWhenItEnds() = runTest {
        val routed = MutableStateFlow(false)
        val seen = mutableListOf<HubHold>()
        val job = launch { HubHolds.of(settings, states, open, routed = routed).collect { seen += it } }
        runCurrent()
        routed.value = true; runCurrent()
        assertEquals(HubHold.Guiding, seen.last())
        settings.value = real(); runCurrent()
        assertEquals("the adapter's own hold, the route with it", HubHold.Looking, seen.last())
        settings.value = settings.value.copy(source = SourceKind.Simulator); runCurrent()
        assertEquals(HubHold.Guiding, seen.last())
        routed.value = false; runCurrent()
        assertEquals(HubHold.None, seen.last())
        assertEquals("the simulator's states are still not watched", 0, watching)
        job.cancel()
    }

    @Test fun aRealAdapterIsHeldAndLetGoWhenTheSimulatorIsChosen() = runTest {
        val seen = mutableListOf<HubHold>()
        val job = launch { HubHolds.of(settings, states, open).collect { seen += it } }
        runCurrent()
        settings.value = real(); runCurrent()
        assertEquals(HubHold.Looking, seen.last())
        link.value = VehicleUiState(link = Link.Connected); runCurrent()
        assertEquals(HubHold.Connected, seen.last())
        settings.value = settings.value.copy(source = SourceKind.Simulator); runCurrent()
        assertEquals(listOf(HubHold.None, HubHold.Looking, HubHold.Connected, HubHold.None), seen)
        assertEquals(0, watching)
        job.cancel()
    }

    @Test fun aLinkLostForGoodWithNoTripOpenLetsGoAndTheCarComingBackHoldsAgain() = runTest {
        settings.value = real()
        val seen = mutableListOf<HubHold>()
        val job = launch { HubHolds.of(settings, states, open).collect { seen += it } }
        link.value = VehicleUiState(link = Link.Connected); runCurrent()
        link.value = VehicleUiState(link = Link.Lost); runCurrent()
        // the repository's retries go Connecting / Lost: still the same loss, the clock is not restarted
        advanceTimeBy(HubHolds.LOST_FOR_GOOD_MS / 2); link.value = VehicleUiState(link = Link.Connecting); runCurrent()
        advanceTimeBy(HubHolds.LOST_FOR_GOOD_MS / 2 - 1); runCurrent()
        assertEquals(HubHold.Looking, seen.last())
        advanceTimeBy(2); runCurrent()
        assertEquals(HubHold.None, seen.last())
        link.value = VehicleUiState(link = Link.Connected); runCurrent()
        assertEquals(HubHold.Connected, seen.last())
        job.cancel()
    }

    @Test fun anOpenTripKeepsTheHoldAfterTheLinkWasLostForGood() = runTest {
        settings.value = real(); open.value = true
        val seen = mutableListOf<HubHold>()
        val job = launch { HubHolds.of(settings, states, open).collect { seen += it } }
        link.value = VehicleUiState(link = Link.Lost); runCurrent()
        advanceTimeBy(HubHolds.LOST_FOR_GOOD_MS * 3); runCurrent()
        assertEquals(HubHold.Looking, seen.last())
        open.value = false; runCurrent()                          // the carried trip expired into the history
        assertEquals(HubHold.None, seen.last())
        job.cancel()
    }

    // ---- the GPS (Cockpit Lite)

    private val front = MutableStateFlow(false)
    private val lite = Settings(carData = false).sanitized()

    @Test fun theGpsIsHeldInFrontAndForTheTimeItTakesToSetOff() = runTest {
        settings.value = lite
        val seen = mutableListOf<HubHold>()
        val job = launch { HubHolds.of(settings, states, open, inFront = front).collect { seen += it } }
        runCurrent()
        assertEquals("a start behind other apps holds nothing", listOf(HubHold.None), seen)
        front.value = true; runCurrent()
        advanceTimeBy(HubHolds.GPS_IDLE_MS * 5); runCurrent()
        assertEquals("on screen however long", HubHold.Gps, seen.last())
        front.value = false; runCurrent()                         // Maps over it, still in the basement
        advanceTimeBy(HubHolds.GPS_IDLE_MS - 1); runCurrent()
        assertEquals(HubHold.Gps, seen.last())
        advanceTimeBy(2); runCurrent()
        assertEquals("a phone put away rests its GPS", listOf(HubHold.None, HubHold.Gps, HubHold.None), seen)
        job.cancel()
    }

    @Test fun aGpsTripBehindMapsIsHeldToItsEndAndThroughAPetrolStop() = runTest {
        settings.value = lite; front.value = true
        val seen = mutableListOf<HubHold>()
        val job = launch { HubHolds.of(settings, states, open, inFront = front).collect { seen += it } }
        runCurrent()
        front.value = false; advanceTimeBy(60_000); open.value = true; runCurrent()
        advanceTimeBy(3 * 3_600_000L); runCurrent()
        assertEquals(HubHold.Gps, seen.last())
        open.value = false; advanceTimeBy(HubHolds.GPS_IDLE_MS / 2); open.value = true; runCurrent()      // filled up, driving on
        advanceTimeBy(3_600_000L); open.value = false; runCurrent()
        assertEquals("one hold all the way", listOf(HubHold.Gps), seen)
        advanceTimeBy(HubHolds.GPS_IDLE_MS + 1); runCurrent()
        assertEquals(HubHold.None, seen.last())
        job.cancel()
    }
}
