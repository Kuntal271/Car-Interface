package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The postcard of a drive tells only what was recorded, in the order it happened. */
class TripStoryTest {
    private fun trip(events: List<TripEvent> = emptyList(), ends: TripEnds? = null, speeds: List<Double> = List(120) { it % 60.0 }) = TripRecord(
        1, 0, 600_000, 9.0, 54.0, 88.0, null, null, speeds.map { TripPoint(it, null) }, events, ends = ends,
    )

    @Test fun theStopsComeInTheOrderTheyHappenedWithTheirPlaces() {
        val t = trip(
            listOf(TripEvent(TripEventKind.LongestStop, "Longest stop \u00B7 9 min", 400), TripEvent(TripEventKind.TopSpeed, "", 120)),
            TripEnds(SavedKind.Home, SavedKind.Work),
        )
        val s = TripStory.stops(t) { "$it km/h" }
        assertEquals(listOf("Left Home", "88.0 km/h", "Longest stop \u00B7 9 min", "Reached Work"), s.map { it.words })
        assertEquals(listOf(0, 120, 400, 600), s.map { it.atSec })
    }

    @Test fun whatWasNotRecordedIsLeftOut() {
        assertEquals(listOf("Set off", "Arrived"), TripStory.stops(trip()) { "" }.map { it.words })
        val outside = trip(listOf(TripEvent(TripEventKind.TopSpeed, "", 9_000)))          // an event after the end belongs to no road
        assertEquals(2, TripStory.stops(outside) { "" }.size)
    }

    @Test fun theRoadHasTheHeightsAskedForAndStaysInItsStrip() {
        val r = TripStory.road(trip(), 72)
        assertEquals(72, r.size)
        assertTrue(r.all { it in 0f..1f } && r.max() > .3f)
        assertEquals(List(72) { 0f }, TripStory.road(trip(speeds = emptyList()), 72))
        assertTrue(TripStory.road(trip(speeds = listOf(0.0, 0.0, 0.0)), 5).all { it == 0f })
    }
}
