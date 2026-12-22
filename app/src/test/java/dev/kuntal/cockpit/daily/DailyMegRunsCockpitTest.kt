package dev.kuntal.cockpit.daily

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

/** Everyday: the driver runs the cockpit itself by voice. Through the real app and the real Meg; the words come in as text. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyMegRunsCockpitTest : DailyBase() {
    private fun HomeDriver.say(words: String) { Meg.get(app).inject(words); settle() }

    @Test fun brightnessGoesToTheFigureSheWasGiven() {
        val d = drive()
        d.say("brightness 40")
        assertEquals(0.4f, d.m.activity.window.attributes.screenBrightness, 0.001f)
        d.say("brightness badhao")
        assertEquals(0.6f, d.m.activity.window.attributes.screenBrightness, 0.001f)
    }

    @Test fun theQuickPanelOpensAndCloses() {
        val d = drive()
        d.say("open quick panel")
        assertTrue("${d.texts()}", d.waitFor { d.quickOpen() })
        d.say("close the panel")
        assertTrue("${d.texts()}", d.waitFor { !d.quickOpen() })
    }

    @Test fun goBackAndCloseReturnToHome() {
        val d = drive("Settings")
        d.say("go back")
        assertTrue(d.screen(), d.waitFor { d.screen() == "Home" })
        d.say("open settings")
        assertTrue(d.screen(), d.waitFor { d.screen() != "Home" })
        d.say("close settings")
        assertTrue(d.screen(), d.waitFor { d.screen() == "Home" })
    }

    @Test fun driveShowsTheFaceSheWasAskedFor() {
        val d = drive()
        d.say("show boost view")
        assertTrue("${d.texts()}", d.waitFor { d.screen() == "Drive" || d.selected("Boost") })
    }

    @Test fun theScreenGoesDarkAndComesBack() {
        val d = drive()
        val home = d.texts().toSet()
        d.say("turn off the screen")
        assertTrue("${d.texts()}", d.waitFor { d.texts().toSet() != home && d.screen() != "Home" })
        d.say("turn on the screen")
        assertTrue("${d.texts()}", d.waitFor { d.screen() == "Home" })
    }

    @Test fun deletingATripAsksFirst() {
        val d = drive("Trips")
        val before = d.texts()
        d.say("delete my last trip")
        assertFalse("asked, not done: ${d.texts()}", d.texts().none { it in before })
        assertTrue("${d.texts()}", d.waitFor { d.texts().any { "for good" in it } })
    }
}
