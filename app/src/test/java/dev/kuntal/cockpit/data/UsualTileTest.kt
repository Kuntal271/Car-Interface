package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** PM item 4: at the usual hour Home's Maps tile offers the usual place, and one tap starts it (third round). */
class UsualTileTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private val work = Destination("Work", "Cyber City", LatLon(28.49, 77.08))
    private val home = Destination("Home", "Sector 45", LatLon(28.44, 77.06))
    private val saved = SavedPlaces(home = home, work = work)
    // Monday 21 Dec 2026, 08:40: the last three weekdays the driver left for work about 08:30
    private val now = at(21, 8, 40)
    private fun toWork(day: Int, min: Int = 34) =
        TripRecord(day.toLong(), at(day, 8, 30), at(day, 8, 30) + min * 60_000L, 14.0, 25.0, 60.0, null, null, emptyList(), emptyList(),
            ends = TripEnds(SavedKind.Home, SavedKind.Work))
    private val week = listOf(toWork(16, 30), toWork(17, 34), toWork(18, 38))

    @Test fun workAndItsLearnedTimeAtTheUsualHour() {
        val u = UsualTile.find(emptyList(), week, saved, emptyList(), now, zone)!!
        assertEquals(UsualTile.Usual("Work", UsualTile.Go.Saved(SavedKind.Work), 34), u)
        val t = UsualTile.tile(u)
        assertEquals("34", t.value); assertEquals("min", t.unit); assertEquals("Work", t.title)
        assertEquals("Work, 34 min", UsualTile.words(t))
    }

    @Test fun meGsOwnLogCountsAndOfficeIsWork() {
        val log = listOf(16, 17, 18).map { NavStart(at(it, 8, 25), "office", "Office") }
        val u = UsualTile.find(log, emptyList(), saved, emptyList(), now, zone)!!
        assertEquals(UsualTile.Go.Saved(SavedKind.Work), u.go)
        assertNull("no trip there was timed: only the name", u.minutes)
        assertEquals("Work", UsualTile.words(UsualTile.tile(u)))
    }

    @Test fun aRecentPlaceIsStartedFromTheMapsOwnList() {
        val gym = Destination("Gold's Gym", "Golf Course Road", LatLon(28.45, 77.1))
        val log = listOf(16, 17, 18).map { NavStart(at(it, 8, 30), "gold's gym", "Gold's Gym") }
        val u = UsualTile.find(log, emptyList(), saved, listOf(gym), now, zone)!!
        assertEquals(UsualTile.Usual("Gold's Gym", UsualTile.Go.Place(gym), null), u)
        // known only by name, never searched for: a place not in the map's own list is not offered (no place leaves the unit)
        assertNull(UsualTile.find(log, emptyList(), saved, emptyList(), now, zone))
    }

    @Test fun nothingWhenNeitherIsKnownOrTheHourDoesNotFit() {
        assertNull(UsualTile.find(emptyList(), emptyList(), saved, emptyList(), now, zone))
        assertNull("noon is not the usual hour", UsualTile.find(emptyList(), week, saved, emptyList(), at(21, 12, 0), zone))
        assertNull("Work not saved: nothing to start", UsualTile.find(emptyList(), week, SavedPlaces(home = home), emptyList(), now, zone))
        assertNull("already driven there today", UsualTile.find(emptyList(), week + toWork(21).copy(startMs = at(21, 7, 0)), saved, emptyList(), now, zone))
        assertNull("demo trips are not the driver's", UsualTile.find(emptyList(), week.map { it.copy(demo = true) }, saved, emptyList(), now, zone))
    }

    @Test fun theTileWithoutARouteOrUsualTripIsExactlyAsToday() {
        val base = HomeContent.EMPTY
        assertEquals(base, base.withMaps(route = null, usual = null))
        val route = Shortcut("12", "min", "Work", "On the way", accent = true)
        assertEquals("guiding: the route wins", route, base.withMaps(route, UsualTile.Usual("Work", UsualTile.Go.Saved(SavedKind.Work), 34)).maps)
        assertNull(base.withMaps(route, UsualTile.Usual("Work", UsualTile.Go.Saved(SavedKind.Work), 34)).usualGo)
        val u = base.withMaps(null, UsualTile.Usual("Work", UsualTile.Go.Saved(SavedKind.Work), 34))
        assertEquals(UsualTile.Go.Saved(SavedKind.Work), u.usualGo)
        assertTrue(u.maps.usual)
    }

    @Test fun theLongestNameIsKeptWholeInTheData() {
        val long = "A".repeat(SharedPin.MAX_NAME)
        val t = UsualTile.tile(UsualTile.Usual(long, UsualTile.Go.Place(work.copy(name = long)), 20))
        assertEquals("$long, 20 min", UsualTile.words(t))
    }
}
