package dev.kuntal.cockpit.ui.components

import dev.kuntal.cockpit.ui.theme.Themes
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review L7: Boost wore the battery badge in every drawn look. */
class BadgesTest {
    private val drawn = Themes.all.mapNotNull { t -> t.palette.skin?.art?.let { t.name to it } }

    @Test fun boostIsNeverTheBattery() {
        assertTrue("some looks have drawings", drawn.isNotEmpty())
        for ((name, art) in drawn) {
            assertNull("$name: Boost (Turbo) badge", art.badgeOf(Ic.Turbo))
            assertNull("$name: Bolt badge", art.badgeOf(Ic.Bolt))
            assertNotEquals("$name: the battery keeps its badge", null, art.badgeOf(Ic.Batt))
        }
    }
}
