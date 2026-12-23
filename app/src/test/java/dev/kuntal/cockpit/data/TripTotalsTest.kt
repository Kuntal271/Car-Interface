package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** PM item 11: Trips' Week and Month add up what they list, and the trip times follow the chosen clock. */
class TripTotalsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.of(2026, 12, 22, 20, 0).atZone(zone).toInstant().toEpochMilli()
    private val day = 86_400_000L
    private fun trip(id: Long, daysAgo: Int, km: Double, min: Int, demo: Boolean = false, habits: DriveHabits? = DriveHabits()) =
        TripRecord(id, now - daysAgo * day, now - daysAgo * day + min * 60_000L, km, 30.0, 80.0, null, null, emptyList(), emptyList(), demo, habits)
    private fun fill(id: Long, daysAgo: Int, rupees: Int?, demo: Boolean = false) = FuelFill(id, now - daysAgo * day, 20.0, rupees, demo = demo)

    @Test fun totalsAreTheSumOfTheListedTrips() {
        val listed = listOf(trip(1, 0, 12.5, 30), trip(2, 3, 40.0, 75))
        val t = TripTotals.of(listed, emptyList(), now, zone, TripFmt.WEEK_DAYS)
        assertEquals(2, t.drives); assertEquals(52.5, t.km, 1e-9); assertEquals((30 + 75) * 60L, t.seconds)
        assertEquals(100, t.score)                 // no hard stops or idling: a perfect score each
        assertNull("no priced fill, no spend", t.rupees); assertFalse(t.demo)
    }

    @Test fun onlyPricedFillsInThePeriodCount() {
        val fills = listOf(fill(1, 1, 2000), fill(2, 5, null), fill(3, 12, 3000), fill(4, 29, 1500))
        assertEquals(2000, TripTotals.of(emptyList(), fills, now, zone, TripFmt.WEEK_DAYS).rupees)
        assertEquals(6500, TripTotals.of(emptyList(), fills, now, zone, TripFmt.MONTH_DAYS).rupees)
        assertNull(TripTotals.of(emptyList(), listOf(fill(5, 40, 999)), now, zone, TripFmt.MONTH_DAYS).rupees)
    }

    @Test fun demoDataIsMarkedAndTripsWithoutAScoreAreLeftOutOfTheAverage() {
        val t = TripTotals.of(listOf(trip(1, 0, 5.0, 10, demo = true), trip(2, 1, 5.0, 10, habits = null)), emptyList(), now, zone, 7)
        assertTrue(t.demo); assertEquals(100, t.score)
        assertNull(TripTotals.of(listOf(trip(3, 0, 5.0, 10, habits = null)), emptyList(), now, zone, 7).score)
        assertTrue(TripTotals.of(emptyList(), listOf(fill(1, 0, 100, demo = true)), now, zone, 7).demo)
    }

    @Test fun anEmptyPeriodIsZeroNotAnError() {
        val t = TripTotals.of(emptyList(), emptyList(), now, zone, TripFmt.MONTH_DAYS)
        assertEquals(0, t.drives); assertEquals(0.0, t.km, 0.0); assertEquals(0L, t.seconds); assertNull(t.score); assertNull(t.rupees)
    }

    @Test fun aDamagedDistanceCountsAsNothing() {
        val t = TripTotals.of(listOf(trip(1, 0, Double.NaN, 10), trip(2, 0, -4.0, 10), trip(3, 0, 3.0, 10)), emptyList(), now, zone, 7)
        assertEquals(3.0, t.km, 1e-9)
    }

    @Test fun monthIsTheLastThirtyDaysAndWeekTheLastSeven() {
        assertTrue(TripFmt.within(trip(1, 29, 1.0, 1).startMs, now, zone, TripFmt.MONTH_DAYS)); assertFalse(TripFmt.within(trip(1, 30, 1.0, 1).startMs, now, zone, TripFmt.MONTH_DAYS))
        assertTrue(TripFmt.isWeek(trip(1, 6, 1.0, 1), now, zone)); assertFalse(TripFmt.isWeek(trip(1, 7, 1.0, 1), now, zone))
    }

    @Test fun tripTimesFollowTheChosenClock() {
        val evening = LocalDateTime.of(2026, 12, 22, 19, 5).atZone(zone).toInstant().toEpochMilli()
        assertEquals("Today \u00B7 19:05", TripFmt.title(evening, now, zone))
        assertEquals("Today \u00B7 7:05 PM", TripFmt.title(evening, now, zone, ClockFormat.H12))
        assertEquals("7:05 \u2013 7:35 PM", TripFmt.range(evening, evening + 30 * 60_000L, zone, ClockFormat.H12))
        val t = trip(9, 0, 1.0, 1).copy(startMs = evening)
        assertEquals("12:05", TripFmt.clockAt(t, 5 * 3600, zone, ClockFormat.H12))       // 00:05 past midnight reads 12:05
    }
}
