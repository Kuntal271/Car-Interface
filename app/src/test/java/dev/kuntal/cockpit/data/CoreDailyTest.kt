package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Screens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a driver does with the shell every day, by voice, through the real chain as far as the JVM goes: the words as speech
 * recognition hands them over -> LocalGrammar -> Planner -> the effect -> ShellNav (what the shell's MegHost and the dock call) ->
 * where the driver really ends up. The Android end (MegEffects, the activity) is walked in lifecycle/ShellDailyTest.
 */
class CoreDailyTest {
    private val dests = Dest.entries.map { it.name }

    /** The planner's effects and reply for [said], with the unit's volume scale [max]. */
    private fun plan(said: String, max: Int = 15): Outcome.Done {
        val parsed = assertNotNullAndGet(said, LocalGrammar.parse(said))
        val out = Planner.plan(parsed.command, PlanContext(parsed.lang, volumeMax = max))
        return out as? Outcome.Done ?: error("'$said' planned $out")
    }

    private fun <T> assertNotNullAndGet(said: String, v: T?): T { assertNotNull("'$said' fell through to the chat model, which can claim without acting", v); return v!! }

    /** Where the screen effect of [said] takes the driver. */
    private fun destination(said: String, phone: Boolean = false): ShellNav.Route {
        val effect = plan(said).effects.filterIsInstance<Effect.OpenScreen>().single()
        return ShellNav.route(effect.screen, dests, phone) { false }
    }

    @Test fun `every screen Meg can name is a real place in the shell`() {
        for (key in Screens.SYNONYMS.keys) {
            val r = ShellNav.route(key, dests, phone = true) { false }
            if (key == "radio") assertEquals("the unit's own app, or the truth", ShellNav.Route.Missing("radio"), r)
            else assertTrue("'$key' routes to $r", r is ShellNav.Route.Show && r.dest in dests)
        }
    }

    @Test fun `open drive, drive kholo, dashboard dikhao and switch to drive all show Drive`() {
        for (said in listOf("open drive", "drive kholo", "dashboard dikhao", "switch to drive", "go to the drive screen", "open speedometer")) {
            assertEquals(said, ShellNav.Route.Show("Drive"), destination(said))
        }
    }

    @Test fun `fillers and politeness from speech recognition still open the screen`() {
        // "umm" and "uh" are what recognition writes before a command; they sent it to the chat model, which can claim without acting
        for (said in listOf("umm open the settings please", "uh open settings", "hey meg can you open settings", "okay so settings kholo")) {
            assertEquals(said, ShellNav.Route.Show("Settings"), destination(said))
        }
    }

    @Test fun `show me the dashboard and open up settings are understood`() {
        assertEquals(ShellNav.Route.Show("Drive"), destination("show me the dashboard"))
        assertEquals(ShellNav.Route.Show("Settings"), destination("open up settings"))
    }

    @Test fun `open music shows the Media screen and maps shows the cockpit's own map`() {
        assertEquals(ShellNav.Route.Show("Media"), destination("open music"))
        assertEquals(ShellNav.Route.Show("Split"), destination("open maps"))
        assertEquals(ShellNav.Route.Show("Split"), destination("open the map"))
    }

    @Test fun `go home and home pe jao show Home, take me home navigates there`() {
        assertEquals(ShellNav.Route.Show("Home"), destination("go home"))
        assertEquals(ShellNav.Route.Show("Home"), destination("home pe jao"))
        assertTrue("take me home is a route, not a screen", plan("take me home").effects.none { it is Effect.OpenScreen })
    }

    @Test fun `trips, parking, diagnostics and the equaliser open from Home's shortcuts words`() {
        assertEquals(ShellNav.Route.Show("Trips"), destination("open my trips"))
        assertEquals(ShellNav.Route.Show("Parking"), destination("open parking"))
        assertEquals(ShellNav.Route.Show("Diagnostics"), destination("open diagnostics"))
        assertEquals(ShellNav.Route.Show("Sound"), destination("open equalizer"))
    }

    @Test fun `the phone is Cockpit's own screen where the device can call, and nothing stands in where it can't`() {
        assertEquals(ShellNav.Route.Show("Phone"), destination("open phone", phone = true))
        assertEquals(ShellNav.Route.Missing("phone"), destination("open the dialer"))
    }

    /** The owner had the invented radio, phone and projection screens removed: no name leads to one, whatever the device has. */
    @Test fun `no way leads to a removed stand-in screen`() {
        for (gone in listOf("RadioDemo", "PhoneDemo", "Projection", "phone-call", "radiodemo")) {
            assertTrue(gone, dests.none { it.equals(gone, ignoreCase = true) })
            assertEquals(gone, ShellNav.Route.Unknown, ShellNav.route(gone, dests, phone = true) { true })
        }
        assertEquals("a radio app that opens is used", ShellNav.Route.App("radio"), ShellNav.route("radio", dests) { true })
    }

    @Test fun `open radio on a unit with no radio app opens nothing and says so`() {
        val out = plan("open radio")
        val r = ShellNav.route(out.effects.filterIsInstance<Effect.OpenScreen>().single().screen, dests) { false }
        assertEquals(ShellNav.Route.Missing("radio"), r)
        // MegEffects then says this instead of the planned "Opening Radio." (walked on Android in ShellDailyTest)
        assertEquals("The radio didn't open on this unit; Apps on Home has everything that's here.", dev.kuntal.cockpit.voice.core.Replies(Lang.En).failed("the radio"))
    }

    @Test fun `open boot or open standby is not a screen anyone asks for`() {
        assertEquals(ShellNav.Route.Unknown, ShellNav.route("boot", dests) { false })
        assertEquals(ShellNav.Route.Unknown, ShellNav.route("standby", dests) { false })
        assertEquals(ShellNav.Route.Unknown, ShellNav.route("nonsense", dests) { false })
    }

    @Test fun `volume 15 on the phone's 15 step scale says the number the bar shows`() {
        val out = plan("set volume to 15", max = 15)
        assertEquals(listOf(Effect.SetVolume(15)), out.effects)
        assertEquals("Volume 15.", out.says)
    }

    @Test fun `volume 50 is half on any scale, not full blast`() {
        for ((max, half) in listOf(15 to 7, 30 to 15)) {
            val out = plan("volume 50", max = max)
            assertEquals(listOf(Effect.SetVolume(half)), out.effects)
            assertEquals("Volume $half.", out.says)
        }
        assertEquals("just above the scale is quiet, never silent", listOf(Effect.SetVolume(1)), plan("volume 6", max = 5).effects)
    }

    @Test fun `volume 100 on a 15 step phone sets the top and says 15, not 100`() {
        val out = plan("volume 100", max = 15)
        assertEquals(listOf(Effect.SetVolume(15)), out.effects)
        assertEquals("Volume 15.", out.says)
    }

    @Test fun `louder and awaaz badhao move at least one notch and never past the top`() {
        for (said in listOf("louder", "awaaz badhao", "turn up the volume", "increase volume")) {
            val step = plan(said).effects.filterIsInstance<Effect.StepVolume>().single().step
            assertTrue(said, ShellNav.stepped(7, step, 15) > 7)
            assertEquals(said, 15, ShellNav.stepped(15, step, 15))
        }
        val down = plan("volume kam karo").effects.filterIsInstance<Effect.StepVolume>().single().step
        assertEquals(0, ShellNav.stepped(0, down, 15))
        assertTrue(ShellNav.stepped(1, down, 15) < 1)
    }

    @Test fun `a head unit with a 30 step scale moves two notches for louder`() {
        val step = plan("louder").effects.filterIsInstance<Effect.StepVolume>().single().step
        assertEquals(12, ShellNav.stepped(10, step, 30))
        assertEquals(0, ShellNav.stepped(5, step, 0))           // a unit that reports no scale at all: nothing to set
    }

    @Test fun `mute and awaaz band karo mute, unmute brings it back`() {
        assertEquals(listOf(Effect.Mute(true)), plan("awaaz band karo").effects)
        assertEquals(listOf(Effect.Mute(true)), plan("mute the sound").effects)
        assertEquals(listOf(Effect.Mute(false)), plan("unmute").effects)
    }
}
