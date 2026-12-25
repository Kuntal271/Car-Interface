package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.ThemePlan
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** Everyday tester's findings 1, 2 and 4: a theme asked for by voice is the one on screen, also after sunset. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ThemeByVoiceAtNightTest : DriveWeekRig() {
    private val host get() = Meg.get(app).host!!

    @Test fun afterSunsetTheLookOnScreenChanges() {
        settings { it.copy(theme = ThemeId("Highway"), themePlan = ThemePlan(night = ThemeId("NeonRain")), nightLook = NightLook.Always) }
        val d = drive("Home")
        assertEquals("Neon Rain", host.themeName)
        assertTrue(host.setTheme("Starlite")); d.settle(500)
        assertEquals("Starlite", host.themeName)
        assertEquals("the day keeps its own", "Highway", stored.theme.id)
        assertFalse("no picture was chosen: ${host.themeRound}", "My picture" in host.themeRound)
        assertTrue("My picture" in host.themeNames)
    }

    @Test fun withOneLookForDayAndNightThatOneChanges() {
        settings { it.copy(theme = ThemeId("Highway"), themePlan = ThemePlan(), nightLook = NightLook.Always) }
        drive("Home")
        assertTrue(host.setTheme("Natsu"))
        assertEquals("Natsu", stored.theme.id)
        assertEquals(null, stored.themePlan.night)
    }
}
