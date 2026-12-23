package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.ui.shell.ScreenRunWindow
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.theme.night
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Night colours at the car's real sunset (PM): one time zone covers Bengaluru and Guwahati, whose sunsets are over an hour apart.
 * With the location allowed, the last known position decides; without it, the time zone, as before. Lights, Always and Never are
 * not about the sun and do not change.
 */
class NightPlaceTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val at = ZonedDateTime.of(2026, 12, 22, 17, 15, 0, 0, zone)           // 5:15 pm, the same evening in both cities
    private val bengaluru = LatLon(12.97, 77.59)                                    // sunset about 5:55 pm
    private val guwahati = LatLon(26.14, 91.74)                                     // sunset about 4:30 pm

    @After fun clean() { NightPlace.known = null }

    private fun night(look: NightLook, known: LatLon?, lights: Headlights? = null) = DayNight.night(look, lights, at, Place.of(known, zone, at))

    @Test fun bengaluruAndGuwahatiDifferOnTheSameEvening() {
        assertFalse("Bengaluru: the sun is still up", night(NightLook.Sunset, bengaluru))
        assertTrue("Guwahati: it set three quarters of an hour ago", night(NightLook.Sunset, guwahati))
    }

    @Test fun withoutTheLocationItIsTheTimeZoneAsBefore() {
        assertEquals(Place.of(zone, at), Place.of(null, zone, at))
        assertEquals("a position off the earth counts as none", Place.of(zone, at), Place.of(LatLon(Double.NaN, 0.0), zone, at))
    }

    @Test fun lightsAlwaysAndNeverAreNotAboutThePlace() {
        for (p in listOf(bengaluru, guwahati, null)) {
            assertTrue(night(NightLook.Always, p)); assertFalse(night(NightLook.Never, p))
            assertEquals(night(NightLook.Headlights, null, Headlights.Low), night(NightLook.Headlights, p, Headlights.Low))
        }
    }

    @Test fun herRunOverlayOverOtherAppsChangesAtTheSameSunset() {
        val s = Settings(nightLook = NightLook.Sunset)
        val day = ThemeChoices.resolve(s.theme).palette
        NightPlace.known = bengaluru
        assertEquals("day colours in Bengaluru", day.bg, ScreenRunWindow.paletteOf(s, at).bg)
        NightPlace.known = guwahati
        assertEquals("night colours in Guwahati", day.night().bg, ScreenRunWindow.paletteOf(s, at).bg)
    }
}
