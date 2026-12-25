package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

/** Everyday "Five days" 1: 10 km, seven minutes at the pump with the fill logged, 8 km more, joined as one drive. */
class FuelSplitTest {
    private val t0 = 1_766_000_000_000L
    private val min = 60_000L
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun part(id: Long, startMin: Long, km: Double, tail: Int = 0) = TripRecord(
        id, t0 + startMin * min, t0 + (startMin + 15) * min, km, km * 4, 60.0, null, null,
        List(180) { TripPoint(km * 4, null) } + List(tail) { TripPoint(0.0, null) }, emptyList(),
    )

    @Test fun `the kilometres after the fill count since it, not on the tank before`() {
        val trips = MemoryTripStore()
        val first = part(1, 0, 10.0, tail = 36)
        trips.add(first)
        val joined = TripRejoin.after(first, part(2, 22, 8.0), trips)  // seven minutes at the pump
        trips.add(joined)
        val fill = FuelFill(1, t0 + 18 * min, 30.0, 3_000, null)
        val s = FuelStats.of(listOf(fill), trips.all(), t0 + 60 * min, zone)
        assertEquals(8.0, s.kmSinceLast!!, 0.1)
    }

    @Test fun `a drive joined over a restart cannot be split and counts where it started, as before`() {
        val joined = TripJoin.join(part(1, 0, 10.0), part(2, 22, 8.0))
        val fill = FuelFill(1, t0 + 18 * min, 30.0, 3_000, null)
        assertEquals(0.0, FuelStats.of(listOf(fill), listOf(joined), t0 + 60 * min, zone).kmSinceLast!!, 1e-9)
    }

    @Test fun `trips wholly after the fill count whole`() {
        val fill = FuelFill(1, t0 - min, 30.0, 3_000, null)
        assertEquals(18.0, FuelStats.of(listOf(fill), listOf(part(1, 0, 10.0), part(2, 30, 8.0)), t0 + 60 * min, zone).kmSinceLast!!, 1e-6)
    }
}
