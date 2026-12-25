package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.GoodStartWatch
import dev.kuntal.cockpit.data.GoodStart
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** "One good start" in the demo app: Home on the day's first drive shows her hello as a caption, once; another screen holds it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = dev.kuntal.cockpit.monkey.MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyGoodStartTest : DailyBase() {
    @org.junit.Before fun untouched() { GoodStartWatch.touchedAt = Long.MIN_VALUE }     // a touch from an earlier test in this JVM
    @After fun quiet() = Meg.get(app).cancel()

    private fun HomeDriver.hello() = texts().firstOrNull { t -> GoodStart.lines(en = true).any { t.startsWith(it) } }

    @Test fun theDemoSaysHelloOnHomeAsACaption() {
        val d = drive("Home")
        d.settle(GoodStartWatch.AFTER_ALERTS_MS + 2_000)
        assertTrue("${d.texts()} ${Meg.get(app).ui.value}", d.waitFor { d.hello() != null })
        val ui = Meg.get(app).ui.value
        assertTrue("$ui", ui is MegUi.Speaking)
        assertEquals("a caption of hers, no microphone", false, ui is MegUi.Listening)
        d.tap("Trips")
        assertTrue("a shortcut under where her band stands works while she greets: ${d.texts()}", "Trips" in d.texts() && "Nothing playing" !in d.texts())
        Meg.get(app).cancel(); d.settle(70_000)
        assertEquals("once", null, d.hello())
    }

    @Test fun notForADriverAlreadyUsingTheScreen() {
        val d = drive("Home")
        d.tap("Climate"); d.tap("Home", inDock = true)
        d.settle(30_000)
        assertEquals("${d.texts()}", null, d.hello())
    }

    @Test fun notOverAnotherScreen() {
        val d = drive("Settings")
        d.settle(30_000)
        assertEquals("${d.texts()}", null, d.hello())
    }
}
