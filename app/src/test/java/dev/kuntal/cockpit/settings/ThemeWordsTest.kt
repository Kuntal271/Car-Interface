package dev.kuntal.cockpit.settings

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import org.junit.Assert.assertEquals
import org.junit.Test

/** Night round S13 and S26 by voice, in English and Hinglish: the look after sunset, and a new one each day. */
class ThemeWordsTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun theLookAfterSunsetByName() {
        val night = mapOf(
            "use natsu at night" to "natsu", "use the konkan theme after sunset" to "konkan", "switch to midnight look after dark" to "midnight",
            "raat ko konkan lagao" to "konkan", "raat mein natsu theme laga do" to "natsu", "after sunset use ukiyo" to "ukiyo",
        )
        for ((said, name) in night) assertEquals(said, MegCommand.SetTheme(name, night = true), cmd(said))
        assertEquals("by day, as before", MegCommand.SetTheme("midnight"), cmd("switch to midnight theme"))
    }

    @Test fun aNewThemeEachDayIsASwitch() {
        for (said in listOf("turn on a new theme every day", "roz naya theme on karo", "daily theme off")) {
            val c = cmd(said)
            assertEquals("$said -> $c", true, c is MegCommand.SetPref && c.key == "dailyTheme")
        }
    }
}
