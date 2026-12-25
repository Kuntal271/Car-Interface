package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Test

/** A unit whose clock is wrong when the drive begins and set while it goes on: the trip has its true date, name and parked spot. */
class TripClockTest {
    private var boot = 50_000L                         // the unit has been on for 50 s
    private var ahead = 0L                             // what the wall clock is ahead of that
    private var asleep = 0L                            // the samples' clock stands still while the unit sleeps
    private val real = 1_766_000_000_000L
    private fun recorder() = TripRecorder(wallNow = { boot + ahead }, nextId = { 7 }, bootNow = { boot })

    private fun TripRecorder.drive(sec: Int, kmh: Double = 60.0): TripRecord? {
        var done: TripRecord? = null
        repeat(sec) { boot += 1_000; accept(VehicleSample(tsMs = boot - asleep, speedKmh = kmh))?.let { done = it } }
        return done
    }

    @Test fun `the clock set a minute into the drive dates the whole drive`() {
        for (wrong in listOf(0L, 1_719_000_000_000L)) {              // 1970, and the day the unit's software was built
            boot = 50_000L; ahead = wrong
            val r = recorder()
            r.drive(60)
            ahead = real                                             // the network's time arrives
            r.drive(540)
            val t = r.flush()!!
            assertEquals("it began ten minutes before now", boot + real - 599_000L, t.startMs)
            assertEquals(boot + real, t.endMs)
            assertEquals(10.0, t.distanceKm, 0.05)
            assertEquals(7L, t.id)

            val spot = LatLon(12.97, 77.59)
            val parked = MemoryParkedStore()
            Parking.saved(parked, spot, t, boot + ahead + 180_000L)
            assertEquals("and where it was left is known", spot, parked.get()?.at)
        }
    }

    @Test fun `a clock that falls back, or is put right by minutes, changes no date`() {
        ahead = real
        val r = recorder()
        r.drive(60)
        val began = boot + real - 59_000L
        ahead = real + 5 * 60_000L; r.drive(60)
        ahead = 0L; r.drive(60)
        assertEquals(began, r.flush()!!.startMs)
    }

    @Test fun `a night asleep with the trip open is no clock put right`() {
        ahead = real
        val r = recorder()
        r.drive(300)
        val began = boot + real - 299_000L
        boot += 9 * 3_600_000L; asleep = 9 * 3_600_000L
        r.drive(5, kmh = 0.0)
        assertEquals(began, r.flush()!!.startMs)
    }

    @Test fun `the fixes from before the clock was set still name the trip`() {
        val home = LatLon(12.97, 77.59)
        val fixes = TripFixes()
        fixes.fix(TimedFix(home, 51_000L), tripOpen = true)          // stamped with the time since the unit started
        val t = TripRecord(1, real + 50_000L, real + 650_000L, 10.0, 60.0, 60.0, null, null, List(120) { TripPoint(60.0, null) }, emptyList())
        val (start, end) = fixes.take(ahead = real)
        val places = SavedPlaces(home = Destination("Home", "", home))
        assertEquals(SavedKind.Home, TripPlaces.name(t, start, end, places).ends?.from)
    }

    /** Both ways, by less than the hour that redates the trip: the first fix stays with the start it was taken at. */
    @Test fun `a clock moved by minutes during the drive keeps the name of the start`() {
        val home = LatLon(12.97, 77.59)
        val places = SavedPlaces(home = Destination("Home", "", home))
        for (moved in listOf(40 * 60_000L, -40 * 60_000L)) {
            ahead = real
            val r = recorder()
            val fixes = TripFixes()
            r.drive(3)
            fixes.fix(TimedFix(home, boot), tripOpen = true)
            r.drive(60)
            ahead = real + moved
            r.drive(540)
            for (t in listOf(r.soFar!!, r.flush()!!)) {              // a checkpoint, and the save
                val (start, end) = fixes.take(ahead = r.aheadMs)
                assertEquals("moved by $moved", SavedKind.Home, TripPlaces.name(t, start, end, places).ends?.from)
            }
        }
    }
}
