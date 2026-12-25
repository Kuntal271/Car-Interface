package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /** Speed points that count how often one is read. */
    private class Counted(private val n: Int, private val kmh: Double) : AbstractList<TripPoint>() {
        var reads = 0
        override val size get() = n
        override fun get(index: Int): TripPoint { reads++; return TripPoint(kmh, null) }
    }

    @Test fun `only a trip that runs across a fill-up has its points walked`() {
        val clear = List(3) { Counted(180, 40.0) }
        val across = Counted(180, 40.0)
        val trips = listOf(0L to clear[0], 30L to clear[1], 60L to across, 120L to clear[2])
            .mapIndexed { i, (at, p) -> part(i + 1L, at, 10.0).copy(points = p) }
        val fills = listOf(-10L, 20L, 67L, 200L).mapIndexed { i, m -> FuelFill(i + 1L, t0 + m * min, 1.0, 100, null) }
        val s = FuelStats.of(fills, trips, t0 + 300 * min, zone)
        assertEquals("no trip clear of the fills is read", listOf(0, 0, 0), clear.map { it.reads })
        assertTrue("the one across is", across.reads > 0)
        assertEquals("all four trips, once each", 40.0 / 3, s.kmPerL!!, 0.01)
        assertEquals(0.0, s.kmSinceLast!!, 1e-9)
    }
}
