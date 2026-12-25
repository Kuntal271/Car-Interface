package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Everyday "Five days" 3: a drive joined over a short stop tells what came after the stop at its own time. */
class TripJoinStoodTest {
    private val t0 = 1_766_000_000_000L
    private val min = 60_000L

    /** 10 minutes at [kmh] from [startMin]; its top speed [topAtSec] in; [tail]: the parked minutes' points a standstill close keeps. */
    private fun part(id: Long, startMin: Long, kmh: Double, topAtSec: Int, tail: Int = 0) = TripRecord(
        id, t0 + startMin * min, t0 + (startMin + 10) * min, kmh / 6, kmh, kmh + 20, null, null,
        List(120) { TripPoint(kmh, null) } + List(tail) { TripPoint(0.0, null) },
        listOf(TripEvent(TripEventKind.TopSpeed, "Top speed ${(kmh + 20).toInt()} km/h", topAtSec)),
    )

    @Test fun `after seven minutes at the pump the top speed is at its own minute, and the stop is the longest`() {
        val first = part(1, 0, 40.0, 120, tail = 36)
        val second = part(2, 17, 60.0, 300)                          // set off again 7 minutes after the first part ended
        val joined = TripRejoin.after(first, second, MemoryTripStore())
        assertEquals("22 minutes after setting off, not 15", 17 * 60 + 300, joined.events.first { it.kind == TripEventKind.TopSpeed }.atSec)
        val stop = joined.events.first { it.kind == TripEventKind.LongestStop }
        assertEquals(600, stop.atSec)
        assertEquals("Longest stop \u00B7 7 min", stop.text)
        assertFalse("its speeds are in time with its clock", TripPlaces.gapped(joined))
        assertEquals(17 * 12 + 120, joined.points.size)
        assertEquals(60.0, joined.points[17 * 12].speedKmh, 0.0)
    }
}
