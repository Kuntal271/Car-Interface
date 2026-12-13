package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Sun times against published tables, and the night rule for each setting. */
class DayNightTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private val delhi = Place(28.61, 77.21)

    private fun near(expected: String, actual: LocalTime, minutes: Long = 4) =
        assertTrue("$expected vs $actual", Duration.between(LocalTime.parse(expected), actual).abs().toMinutes() <= minutes)

    @Test fun delhiAndLondonMatchTheTables() {
        val (rise, set) = requireNotNull(SunTimes.of(LocalDate.of(2026, 6, 21), delhi, ist))
        near("05:24", rise); near("19:22", set)
        val london = requireNotNull(SunTimes.of(LocalDate.of(2026, 12, 21), Place(51.51, -0.13), ZoneId.of("Europe/London")))
        near("08:04", london.first); near("15:54", london.second)
        // summer time is the zone's business: London in June is in BST
        val june = requireNotNull(SunTimes.of(LocalDate.of(2026, 6, 21), Place(51.51, -0.13), ZoneId.of("Europe/London")))
        near("04:43", june.first); near("21:21", june.second)
    }

    @Test fun aPolarNightHasNoSunTimes() {
        assertNull(SunTimes.of(LocalDate.of(2026, 12, 21), Place(69.65, 18.96), ZoneId.of("Europe/Oslo")))
    }

    @Test fun eachSettingDecidesAsLabelled() {
        val evening = ZonedDateTime.of(2026, 6, 21, 20, 0, 0, 0, ist)
        val noon = ZonedDateTime.of(2026, 6, 21, 12, 0, 0, 0, ist)
        assertTrue(DayNight.night(NightLook.Sunset, null, evening, delhi))
        assertFalse(DayNight.night(NightLook.Sunset, Headlights.Low, noon, delhi))
        assertTrue(DayNight.night(NightLook.Headlights, Headlights.Low, noon, delhi))
        assertFalse(DayNight.night(NightLook.Headlights, Headlights.Parking, noon, delhi))   // parking lights are not night
        assertTrue(DayNight.night(NightLook.Headlights, null, evening, delhi))               // no light data: the sun decides
        assertTrue(DayNight.night(NightLook.Always, null, noon, delhi))
        assertFalse(DayNight.night(NightLook.Never, Headlights.High, evening, delhi))
    }

    @Test fun theZoneStandsInForThePosition() {
        assertEquals(Place(21.0, 78.0), Place.of(ist, ZonedDateTime.now(ist)))
        val tokyoLike = Place.of(ZoneId.of("Asia/Seoul"), ZonedDateTime.now(ist))         // not listed: UTC+9 -> 135 degrees east
        assertEquals(135.0, tokyoLike.lon, 0.01)
    }

    @Test fun theSettingIsStored() {
        val s = Settings(nightLook = NightLook.Headlights)
        assertEquals(NightLook.Headlights, Settings.fromMap(s.toMap()).nightLook)
        assertEquals(NightLook.Sunset, Settings.fromMap(mapOf("nightLook" to "Sometimes")).nightLook)
    }
}
