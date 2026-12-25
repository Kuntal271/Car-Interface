package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Trips named by the saved places at their ends ("Home to Work"): matched on the unit, never a guess. */
class TripPlacesTest {
    private val home = LatLon(12.9716, 77.5946)
    private val work = LatLon(12.9352, 77.6245)                     // about 5 km away
    private val places = SavedPlaces(Destination("Home", "", home), Destination("Work", "", work))
    private val start = 1_766_000_000_000L

    /** A 20-minute drive at a steady 30 km/h: 10 km, one point every 5 s. */
    private fun trip(min: Int = 20, kmh: Double = 30.0) = TripRecord(
        1, start, start + min * 60_000L, kmh * min / 60, kmh, kmh, null, null,
        List(min * 60 / TripRecord.STEP_SEC) { TripPoint(kmh, null) }, emptyList(),
    )
    private fun at(p: LatLon, ms: Long) = TimedFix(p, ms)
    private fun off(p: LatLon, m: Double) = LatLon(p.lat + m / 111_320.0, p.lon)

    @Test fun `a drive from Home to Work is called so`() {
        val t = TripPlaces.name(trip(), at(off(home, 40.0), start + 5_000), at(off(work, 60.0), start + 20 * 60_000L - 10_000), places)
        assertEquals(TripEnds(SavedKind.Home, SavedKind.Work), t.ends)
        assertEquals("Home to Work", t.ends!!.label())
    }

    @Test fun `the car standing at Home before it moved counts, a fix from yesterday does not`() {
        assertEquals(SavedKind.Home, TripPlaces.name(trip(), at(home, start - 60_000), null, places).ends?.from)
        assertNull(TripPlaces.name(trip(), at(home, start - 3_600_000), null, places).ends)
    }

    @Test fun `a cold start in a basement - the first fix only after a kilometre - names nothing, even if that fix is near Home`() {
        // two minutes at 30 km/h before the GPS saw the sky: a kilometre from wherever it began
        assertNull(TripPlaces.name(trip(), at(off(home, 200.0), start + 120_000), null, places).ends)
    }

    @Test fun `the GPS lost in the office car park before the end names no end`() {
        // the last fix a kilometre before the trip ended: where it ended is not known
        assertNull(TripPlaces.name(trip(), null, at(work, start + 18 * 60_000L), places).ends)
    }

    @Test fun `parked with the app on - a fix in the minutes the car stood after the end names it, one beyond its speeds does not`() {
        // closed after three minutes standing: dated back to the stop, its speeds go on (at 0) to when it closed
        val parked = trip().let { it.copy(points = it.points + List(36) { TripPoint(0.0, null) }) }
        assertEquals(SavedKind.Work, TripPlaces.name(parked, null, at(work, start + 23 * 60_000L), places).ends?.to)
        // closed when the adapter went: nothing says what the car did after, and a fix then names nothing
        assertNull(TripPlaces.name(trip(), null, at(work, start + 23 * 60_000L), places).ends)
    }

    @Test fun `two parts joined over a restart get no end from a fix - the minutes between are not in their speeds`() {
        val a = trip(10); val b = trip(10).copy(id = 2, startMs = start + 18 * 60_000L, endMs = start + 28 * 60_000L)
        val joined = TripJoin.join(a, b)
        assertTrue(TripPlaces.gapped(joined))
        assertNull(TripPlaces.name(joined, null, at(work, start + 27 * 60_000L), places).ends)
        assertEquals("named before the join, as the hub does", SavedKind.Work,
            TripJoin.join(a, TripPlaces.name(b, null, at(work, start + 28 * 60_000L - 5_000), places)).ends?.to)
    }

    @Test fun `the chart has the drive's own points - the top speed under its own minute, the parked minutes left out`() {
        // 20 minutes, its top speed at minute 15, and 3 minutes parked after it (closed by standstill), as stored now and before
        val drive = List(240) { i -> TripPoint(if (i == 180) 90.0 else 30.0, null) }
        val parked = trip().copy(points = drive + List(36) { TripPoint(0.0, null) })
        val shown = TripPlaces.drivenPoints(parked)
        assertEquals("nothing of the parking: 20 minutes of 5 s points, and the one at the stop", 241, shown.size)
        assertEquals("the top at three quarters of the chart", 0.75, shown.indexOfFirst { it.speedKmh == 90.0 }.toDouble() / (shown.size - 1), 0.01)
        assertEquals("a trip without parked minutes is drawn whole", 240, TripPlaces.drivenPoints(trip()).size)
    }

    @Test fun `a place farther than the radius, or no saved places, names nothing`() {
        assertNull(TripPlaces.name(trip(), at(off(home, 400.0), start), null, places).ends)
        assertNull(TripPlaces.name(trip(), at(home, start), null, SavedPlaces()).ends)
    }

    @Test fun `the nearer of two close places is the one`() {
        val near = SavedPlaces(Destination("Home", "", home), Destination("Work", "", off(home, 200.0)))
        assertEquals(SavedKind.Work, TripPlaces.near(off(home, 180.0), near))
    }

    @Test fun `one end alone, and a round trip, read as the driver would say them`() {
        assertEquals("From Home", TripEnds(SavedKind.Home, null).label())
        assertEquals("To Work", TripEnds(null, SavedKind.Work).label())
        assertEquals("Home and back", TripEnds(SavedKind.Home, SavedKind.Home).label())
    }

    @Test fun `Home moved later - old trips keep their names, nothing is matched again`() {
        val t = TripPlaces.name(trip(), at(home, start), at(work, start + 20 * 60_000L), places)
        val line = FileTripStore.encode(t)
        assertTrue("no coordinates are kept: $line", "12.97" !in line && "77.59" !in line)
        // Home saved somewhere else now: the trip read back still says where it went then
        val back = FileTripStore.decode(line)!!
        assertEquals("Home to Work", back.ends?.label())
    }

    @Test fun `old trips files and copies read as before, and a trip with no names is written as before`() {
        val plain = trip()
        val line = FileTripStore.encode(plain)
        assertEquals("no new cell when there are no names", 11, line.split('\t').size)
        assertNull(FileTripStore.decode(line)!!.ends)
        val older = line.split('\t').take(10).joinToString("\t")           // a line from before scores
        assertNull(FileTripStore.decode(older)!!.ends)
        assertNull(TripEnds.decode("x"))
        assertEquals("a place a newer build knows reads as unnamed here", TripEnds(null, SavedKind.Work), TripEnds.decode("Garden>Work"))
        assertEquals(TripEnds(null, SavedKind.Work), TripEnds.decode("->Work"))
    }

    @Test fun `a drive cut by a restart keeps where its first part began and its last part ended`() {
        val a = trip(10).copy(ends = TripEnds(SavedKind.Home, null))
        val b = trip(10).copy(startMs = start + 11 * 60_000L, endMs = start + 21 * 60_000L, ends = TripEnds(null, SavedKind.Work))
        assertEquals(TripEnds(SavedKind.Home, SavedKind.Work), TripJoin.join(a, b).ends)
    }

    @Test fun `the export has the name in its own last column`() {
        val csv = TripCsv.build(listOf(trip().copy(ends = TripEnds(SavedKind.Home, SavedKind.Work))), ZoneId.of("Asia/Kolkata"))
        assertTrue(csv, csv.lines()[0].endsWith(",route") && csv.lines()[1].endsWith(",Home to Work"))
    }

    @Test fun `the fixes - the first after it began, else the one just before, the last while open - forgotten once none is open`() {
        val f = TripFixes()
        f.fix(at(home, start - 30_000), tripOpen = false)
        f.fix(at(off(home, 300.0), start + 60_000), tripOpen = true)
        f.fix(at(work, start + 600_000), tripOpen = true)
        assertEquals(at(off(home, 300.0), start + 60_000) to at(work, start + 600_000), f.take())
        assertEquals("read again at every checkpoint", at(off(home, 300.0), start + 60_000) to at(work, start + 600_000), f.take())
        f.fix(at(home, start), tripOpen = false)
        assertEquals("the trip's own are gone", null, f.take().second)
        assertEquals("standing before it moved", at(home, start), f.take().first)
    }
}
