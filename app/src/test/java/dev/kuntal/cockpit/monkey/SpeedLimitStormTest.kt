package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.data.DrivingChoices
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The speed reminder at every limit it offers, in both units, said, stored, read back and shown; and at the numbers it does not. */
class SpeedLimitStormTest {
    @Test fun everyLimitIsStoredShownAndSurvivesAChangeOfUnits() {
        for (u in SpeedUnit.entries) for (kmh in DrivingChoices.speedLimits(u)) {
            val s = Settings(speedUnit = u, speedReminderKmh = kmh).sanitized()
            assertEquals("$kmh km/h kept", kmh, Settings.fromMap(s.toMap()).speedReminderKmh)
            for (shown in SpeedUnit.entries) {
                val chips = DrivingChoices.speedChips(shown, kmh)
                assertTrue("$kmh is on the page in $shown: $chips", kmh in chips && chips.first() == DrivingChoices.OFF && chips.size == DrivingChoices.speedChoices(shown).size)
                assertEquals("no two chips read the same: ${chips.map { DrivingChoices.speedLabel(it, shown) }}", chips.size, chips.map { DrivingChoices.speedLabel(it, shown) }.distinct().size)
                assertEquals(kmh, s.copy(speedUnit = shown).sanitized().speedReminderKmh)
            }
        }
        val labels = DrivingChoices.speedLimits(SpeedUnit.MPH).map { DrivingChoices.speedLabel(it, SpeedUnit.MPH) }
        assertEquals("mph reads back as said", (25..85 step 5).map { "$it" }, labels)
    }

    @Test fun nonsenseLimitsAreOffAndSentencesThatSayNoChangeNothing() {
        for (v in listOf(-10, 1, 39, 141, 150, 999, Int.MAX_VALUE, Int.MIN_VALUE)) assertEquals("$v", DrivingChoices.OFF, Settings(speedReminderKmh = v).sanitized().speedReminderKmh)
        val no = listOf("don't warn me at 90", "do not warn me above 100", "never warn me at 80", "why did you warn me at 90", "did you warn me at 90", "warn me at 90 rupees")
        assertEquals(emptyMap<String, MegCommand?>(), no.associateWith { LocalGrammar.parse(it)?.command }.filterValues { it is MegCommand.SetPref })
    }
}
