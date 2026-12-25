package dev.kuntal.cockpit.seams

import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.ThemePlan
import dev.kuntal.cockpit.data.VehicleHub
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The look on screen is chosen by hand, by sunset, by the day and by voice: whoever names it must name the one that is drawn. Night
 * review, architecture (docs/teams/findings/night/architecture.md, 1 to 3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeSeamsTest : DailyBase() {
    private val day = ThemeChoices.all[0]
    private val night = ThemeChoices.all[1]
    private val other = ThemeChoices.all[2]

    private fun host(): MegHost { drive("Home").settle(); return Meg.get(app).host!! }
    private fun drawn(dark: Boolean) = ThemeChoices.now(stored, dark, LocalDate.now()).name

    @Test fun afterSunsetMegNamesTheNightLookThatIsOn() {
        settings { it.copy(theme = day.id, nightLook = NightLook.Always, themePlan = ThemePlan(night = night.id)) }
        val h = host()
        assertEquals(night.name, drawn(true))
        assertEquals("which theme is this", night.name, h.themeName)
        assertTrue("the chat is told: ${h.cockpitSettings}", h.cockpitSettings!!.startsWith("theme ${night.name};"))
    }

    @Test fun withEachDayOnTheChatIsToldTheDaysLook() {
        settings { it.copy(theme = day.id, nightLook = NightLook.Never, themePlan = ThemePlan(daily = true, days = setOf(other.id.id))) }
        val h = host()
        assertEquals(other.name, drawn(false))
        assertTrue("the chat is told: ${h.cockpitSettings}", h.cockpitSettings!!.startsWith("theme ${other.name};"))
    }

    /** She answers "Switched to the X theme": X must be what is on. */
    @Test fun aThemeAskedForAfterSunsetIsTheOneShown() {
        settings { it.copy(theme = day.id, nightLook = NightLook.Always, themePlan = ThemePlan(night = night.id)) }
        val h = host()
        assertTrue(h.setTheme(other.name))
        assertEquals(other.name, drawn(true))
        assertEquals("the day keeps its own", day.id, stored.theme)
    }

    @Test fun aTripKeepsTheLookThatWasOnScreen() {
        val field = VehicleHub::class.java.getDeclaredField("look").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        fun kept() = (field.get(CockpitCore.get(app).hub) as () -> String?)()
        settings { it.copy(theme = day.id, nightLook = NightLook.Always, themePlan = ThemePlan(night = night.id)) }
        assertEquals("after sunset", night.id.id, kept())
        settings { it.copy(nightLook = NightLook.Never, themePlan = ThemePlan(daily = true, days = setOf(other.id.id))) }
        assertEquals("each day", other.id.id, kept())
        settings { it.copy(themePlan = ThemePlan()) }
        assertEquals("by hand", day.id, ThemeId(kept()!!))
    }
}
