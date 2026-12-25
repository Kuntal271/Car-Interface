package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** S12: on the way to Toit, leave the map for Drive: the next turn stays in the status bar, and a tap on it goes back to the map. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyTurnEverywhereTest : DriveWeekRig() {
    @Test fun theNextTurnStaysInTheStatusBar() {
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f); d.settle(1_000)
        d.tap("Drive", inDock = true)
        assertTrue("on Drive, the turn: ${d.texts()}", d.waitFor { fix(40f); d.has("Turn left onto 100 Feet Road") })
        d.tap("Turn left onto 100 Feet Road")
        assertTrue("back on the map: ${d.texts()}", d.waitFor { d.has("End") })
    }

    @Test fun nothingWithoutARoute() {
        val d = drive("Drive")
        d.settle(1_000)
        assertFalse(d.texts().any { it.startsWith("Turn ") })
    }

    /** Into a tunnel with Drive, then Home, on screen: the old distance does not stand there as if it were live. */
    @Test fun inATunnelTheBarAndHomeSayTheGpsIsLost() {
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f); d.settle(1_000)
        d.tap("Drive", inDock = true)
        assertTrue("on Drive, the turn: ${d.texts()}", d.waitFor { fix(40f); d.has("Turn left onto 100 Feet Road") })
        assertFalse(d.has("GPS lost"))
        d.settle(13_000)
        // the look at the GPS is a delay inside Compose: on the real clock in the test runtime
        assertTrue("${d.texts()}", d.waitReal(LOOK_REAL_MS) { d.has("GPS lost") && d.has("Turn left onto 100 Feet Road") })
        d.tap("Home", inDock = true)
        assertTrue("the bar and Home's tile: ${d.texts()}", d.waitReal(LOOK_REAL_MS) { d.texts().count { it == "GPS lost" } == 2 })
        assertTrue("back with a fix: ${d.texts()}", d.waitReal(LOOK_REAL_MS) { fix(40f); !d.has("GPS lost") })
    }

    /** A passing word of Meg's ("didn't start") was a solid pill over the turn's arrow and distance, for as long as she spoke. */
    @Test fun herPassingWordNeverCoversTheTurn() {
        gpsOn()
        val d = drive("Split")
        d.tap("Drive", inDock = true)
        say(d)
        assertTrue("no route: the line shows: ${d.texts()}", d.waitFor { d.has(LATE) })
        Meg.get(app).cancel(); d.settle(1_000)
        d.tap("Maps", inDock = true)
        fix(40f); startGuiding(); fix(40f); d.settle(1_000)
        d.tap("Drive", inDock = true)
        assertTrue("on Drive, the turn: ${d.texts()}", d.waitFor { fix(40f); d.has("Turn left onto 100 Feet Road") })
        say(d)
        assertTrue("she is saying it", (Meg.get(app).ui.value as? MegUi.Speaking)?.light == true)
        assertTrue("the turn stays: ${d.texts()}", d.has("Turn left onto 100 Feet Road"))
        assertFalse("and nothing over it: ${d.texts()}", d.has(LATE))
    }

    private fun say(d: HomeDriver) { Meg.get(app).announce("Music", LATE, Mood.Warm, light = true); d.settle(100) }

    private companion object {
        const val LATE = "YouTube Music didn't start. Say it again, or open it"
        const val LOOK_REAL_MS = 10_000L
    }
}
