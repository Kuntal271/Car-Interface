package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.ui.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each theme's own line (night M36). */
class ThemeWordsTest {

    @Test fun everyThemeHasALineOfItsOwn() {
        for (lang in listOf(Lang.En, Lang.Hinglish)) {
            val lines = Themes.all.associate { it.name to SettingsReplies(lang).themeSet(it.name) }
            for ((name, line) in lines) {
                assertTrue("$name: $line", line.split(' ').size <= 8)
                assertNotEquals(name, SettingsReplies(lang).themeSet("X").replace("X", name), line)
                assertTrue("$name is not named: $line", name == "My picture" || line.startsWith(name))
            }
            assertEquals("one line each", lines.size, lines.values.toSet().size)
        }
        assertEquals("a theme with no line yet", "Switched to the Plum theme.", SettingsReplies(Lang.En).themeSet("Plum"))
    }
}
