package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Test

class EngineSoundSettingsTest {
    @Test fun offAndSixtyByDefault() {
        assertEquals(EngineStyle.Off, Settings().engineStyle)
        assertEquals(60, Settings().engineVolume)
        assertEquals(Settings(), Settings.fromMap(emptyMap()))
    }

    @Test fun roundTripThroughTheStoredMap() {
        for (style in EngineStyle.entries) for (vol in listOf(0, 1, 37, 100)) {
            val s = Settings(engineStyle = style, engineVolume = vol)
            assertEquals(s, Settings.fromMap(s.toMap()))
        }
        assertEquals("Rally", Settings(engineStyle = EngineStyle.Rally).toMap()["engineStyle"])
    }

    @Test fun brokenValuesFallBackOrClamp() {
        val s = Settings.fromMap(mapOf("engineStyle" to "W16", "engineVol" to "loud"))
        assertEquals(EngineStyle.Off, s.engineStyle); assertEquals(60, s.engineVolume)
        assertEquals(100, Settings.fromMap(mapOf("engineVol" to "250")).engineVolume)
        assertEquals(0, Settings.fromMap(mapOf("engineVol" to "-3")).engineVolume)
        assertEquals(100, Settings(engineVolume = Int.MAX_VALUE).sanitized().engineVolume)
    }

    @Test fun styleNamesAreShortForTheChips() {
        for (s in EngineStyle.entries) assert(s.label.length <= 8) { s.label }
    }
}
