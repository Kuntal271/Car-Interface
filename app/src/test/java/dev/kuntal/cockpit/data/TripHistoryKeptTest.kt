package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneId

/** Night C9, C26: a thousand trips later the kilometres since a service are all there; only old charts are let go. */
class TripHistoryKeptTest {
    @get:Rule val dir = TemporaryFolder()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = 24 * 3_600_000L
    private val start = 1_700_000_000_000L

    private fun trip(i: Int) = TripRecord(
        start + i * day / 4, start + i * day / 4, start + i * day / 4 + 1_200_000, 12.0, 36.0, 60.0, null, 0.9,
        List(240) { TripPoint(36.0, null) }, listOf(TripEvent(TripEventKind.TopSpeed, "Top speed 60 km/h", 300)),
        habits = DriveHabits(1, 0, 30, 0), ends = TripEnds(SavedKind.Home, null), look = "Konkan",
    )

    @Test fun `a thousand trips of 12 km since an oil change - 12,000 km, and the oil is due without an odometer`() {
        val file = dir.newFile("trips.tsv")
        val store = FileTripStore(file)
        for (i in 0 until 1_000) store.add(trip(i))
        val all = store.all()
        assertEquals(1_000, all.size)
        assertEquals(12_000.0, all.sumOf { it.distanceKm }, 1e-6)
        val now = start + 1_000 * day / 4 + day
        val oil = ServiceDue.line(ServiceRecord(ServiceItems.OIL, start - day), null, all, now, zone)
        assertEquals(DueState.Due, oil.state)

        assertTrue("the newest keep their charts", all.take(FileTripStore.CHART_TRIPS).all { it.points.size == 240 })
        val old = all.drop(FileTripStore.CHART_TRIPS)
        assertTrue("older ones the record alone", old.all { it.points.isEmpty() && it.events.isEmpty() })
        assertTrue("score, places and look stay", old.all { it.habits != null && it.ends != null && it.look == "Konkan" })
        assertTrue(TripCharts.dropped(old.first()))

        assertTrue("the file stays small: ${file.length()} bytes", file.length() < 2_000_000)
        assertEquals("read back as written", all, FileTripStore(file).all())
    }

    @Test fun `the trip just saved keeps its chart, even sorted last, and a copy brings a thousand trips in whole`() {
        val store = FileTripStore(dir.newFile("trips.tsv"))
        for (i in 1..300) store.add(trip(i))
        val late = trip(0).copy(id = 1L)                             // a drive dated 1970-ish, older than all
        store.add(late)
        assertEquals(240, store.all().first { it.id == 1L }.points.size)
        val incoming = (1_000 until 2_000).map(::trip)
        assertEquals(1_000, CopyMerge.trips(emptyList(), incoming, FileTripStore.MAX_TRIPS).size)
    }
}
