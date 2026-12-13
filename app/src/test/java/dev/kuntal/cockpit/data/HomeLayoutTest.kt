package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Settings > Home: what is stored, what a damaged value turns into, and the words on the new tiles. */
class HomeLayoutTest {
    @Test fun aChosenLayoutSurvivesTheRoundTrip() {
        val home = HomeLayout()
            .withTile(0, HomeTile.Service).withTile(2, HomeTile.SideBySide)
            .withLink(4, "app:com.spotify.music").withVital(1, HomeVital.Battery)
        val back = Settings.fromMap(Settings(home = home).toMap()).home
        assertEquals(home, back)
        assertEquals(listOf(HomeTile.Service, HomeTile.Radio, HomeTile.SideBySide), back.tiles)
    }

    @Test fun anythingDamagedFallsBackSlotBySlot() {
        val h = HomeLayout.parse("Service,Nope", "Trips,app:not a package,,Sound,Phone,Extra", "Battery")
        assertEquals(listOf(HomeTile.Service, HomeTile.Radio, HomeTile.Climate), h.tiles)
        assertEquals(listOf("Trips", "Parking", "Diagnose", "Sound", "Phone"), h.links)
        assertEquals(listOf(HomeVital.Battery, HomeVital.EngineLoad), h.vitals)
        assertEquals(HomeLayout(), HomeLayout.parse(null, null, null))
    }

    @Test fun onlyRealScreensOrWellFormedPackagesAreShortcuts() {
        assertTrue(HomeLayout.validLink("Trips"))
        assertTrue(HomeLayout.validLink("app:com.google.android.apps.maps"))
        assertFalse(HomeLayout.validLink("app:"))
        assertFalse(HomeLayout.validLink("app:../../etc"))
        assertFalse(HomeLayout.validLink("app:com.a," + "b"))         // a comma would split the stored list
        assertFalse(HomeLayout.validLink("app:" + "a.b".repeat(200)))
    }

    @Test fun serviceTileSaysWhatIsDue() {
        assertEquals("Not set", HomeTiles.service(emptyList()).value)
        val ok = listOf(ServiceLine(ServiceItems.OIL, DueState.Ok, 4000, 200))
        assertEquals("OK", HomeTiles.service(ok).value)
        val due = ok + ServiceLine(ServiceItems.PUC, DueState.Due, null, -28) + ServiceLine(ServiceItems.INSURANCE, DueState.Soon, null, 14)
        val t = HomeTiles.service(due)
        assertEquals("2", t.value)
        assertEquals("PUC certificate", t.title)
        assertTrue(t.accent)
    }

    @Test fun mileageLastTripAndSplitTiles() {
        assertEquals(Fmt.DASH, HomeTiles.mileage(null).value)
        val stats = FuelStats(14.24, 7.1, 14.0, 3200, 30.0, 106.0, 200.0, 2)
        assertEquals("14.2", HomeTiles.mileage(stats).value)
        val trip = TripRecord(1, 1_765_000_000_000L, 1_765_000_000_000L + 1_800_000, 12.34, 25.0, 60.0, null, null, emptyList(), emptyList())
        val last = HomeTiles.lastTrip(trip, trip.endMs, ZoneId.of("Asia/Kolkata"), SpeedUnit.KMH)
        assertEquals("12.3", last.value)
        assertTrue(last.subtitle, last.subtitle.startsWith("30 min"))
        assertEquals("Maps + Spotify", HomeTiles.sideBySide("Maps", "Spotify").title)
        assertEquals("Pick two apps in Apps", HomeTiles.sideBySide(null, "Spotify").subtitle)
    }

    @Test fun homeContentServesEveryTile() {
        val c = HomeContent.EMPTY.copy(extra = mapOf(HomeTile.Mileage to HomeTiles.mileage(null)))
        for (t in HomeTile.entries) assertTrue(t.name, c.tile(t).title.isNotEmpty())
        assertEquals("No fill-ups yet", c.tile(HomeTile.Mileage).title)
    }
}
