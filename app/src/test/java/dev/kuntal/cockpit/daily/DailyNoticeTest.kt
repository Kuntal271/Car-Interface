package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.CrashRecord
import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.OverlayBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Everyday journey 9 (docs/teams/home-daily.md): notices. Raised the way the app raises them (a launch nobody answers, a tile with no
 * system page, the restart after a crash) or posted on the overlay bus as any part of the app posts them. In their band, readable, a
 * tap closes the notice and presses nothing under it, two in a row both show, none over the boot splash.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyNoticeTest : DailyBase() {

    @Test fun aFailedLaunchSaysSoInTheNoticeBandAndATapClosesItWithoutPressingTheTileUnder() {
        val d = drive("Home")
        shadowOf(app).checkActivities(true)                     // nothing on this unit answers the dash cam intent
        d.tapAndSee("Dash cam", DASHCAM)
        val n = d.find(DASHCAM) ?: error("no notice after a dash cam launch nobody answered: ${d.texts()}")
        assertInBand(n)
        assertEquals("Home", d.screen())
        while (shadowOf(app).nextStartedActivity != null) Unit
        d.tapAt(n.cx, n.cy)                                     // over the Climate tile
        assertFalse("the tap closed the notice", d.has(DASHCAM))
        assertEquals("the tap did not fall through to the Climate tile under the notice", "Home", d.screen())
        assertFalse("nor to anything else", d.has("Odometer"))
        assertNull("nothing was launched by the tap", shadowOf(app).nextStartedActivity)
    }

    @Test fun aNoticeIsInItsBandAndClosesByATapOverEveryEverydayScreen() {
        for (screen in listOf("Home", "Settings", "Trips", "Parking", "Media", "Sound", "Car")) {
            val d = drive(screen)
            val before = d.texts().filter { it !in LIVE }.toSet()
            OverlayBus.post(Overlay.Notice("Saved on $screen")); d.settle()
            val n = d.find("Saved on $screen") ?: error("$screen: no notice shown: ${d.texts()}")
            assertInBand(n, screen)
            d.tapAt(n.cx, n.cy)
            assertFalse("$screen: a tap closes the notice", d.has("Saved on $screen"))
            val after = d.texts().filter { it !in LIVE }.toSet()
            assertTrue("$screen: the tap pressed nothing under the notice (lost ${before - after})", after.containsAll(before.filter { it in STATIC_PROBES }))
            assertEquals("$screen: same screen after the tap", screen, screenOf(after))
            d.m.finish()
        }
    }

    @Test fun aLongNoticeWrapsInsideItsBand() {
        val d = drive("Home")
        val long = "The system wouldn't open them side by side. The install guide shows how to switch on windows."
        OverlayBus.post(Overlay.Notice(long)); d.settle()
        val n = d.find(long) ?: error("no notice: ${d.texts()}")
        assertInBand(n, "two lines:")
    }

    @Test fun twoNoticesInARowFromTheQuickPanelBothShowInTurn() {
        val d = drive("Home")
        shadowOf(app).checkActivities(true)                     // no system pages on this unit
        d.openQuick()
        assertTrue("the first notice shows: ${d.texts()}", d.tapAndSee("Wi-Fi", WIFI))
        assertInBand(d.find(WIFI)!!, "over the quick panel")
        assertTrue("the second notice shows after the first: ${d.texts()}", d.tapAndSee("Bluetooth", BT))
        assertTrue("the quick panel is still open under the notices", d.quickOpen())
        val n = d.find(BT)!!
        d.tapAt(n.cx, n.cy)
        assertFalse("a tap closed the notice", d.has(BT))
        assertTrue("and did not reach the panel's backdrop under it: the panel is still open", d.quickOpen())
    }

    @Test fun theNoticeAfterACrashWaitsForTheEndOfTheBootSplash() {
        java.io.File(app.filesDir, CrashRecord.FILE).writeText("time 0\nthread main\nboom")
        val m = MonkeyHarness(0)
        val d = HomeDriver(m)
        m.start(null)                                            // a plain start: the boot splash plays
        try {
            assertFalse("the boot splash is showing", d.has("Edit Home ›") || d.has("Settings"))
            assertFalse("no notice over the boot splash", d.has(CockpitViewModel.RESTARTED))
            d.tapAt(640f, 400f)                                  // a touch skips the splash
            assertEquals("Home", d.screen())
            assertTrue("after the splash the notice shows: ${d.texts()}", d.waitFor(MonkeyHarness.WAIT_MS) { d.has(CockpitViewModel.RESTARTED) })
            assertInBand(d.find(CockpitViewModel.RESTARTED)!!)
        } finally { m.finish() }
    }

    // ------------------------------------------------------------------ helpers

    private fun assertInBand(n: HomeDriver.Seen, where: String = "") {
        assertTrue("$where notice top ${n.y0} is in the band (from 480)", n.y0 >= BAND_TOP)
        assertTrue("$where notice bottom ${n.y1} is in the band (to about 560)", n.y1 <= BAND_BOTTOM)
        assertTrue("$where notice is inside the content area: ${n.x0}..${n.x1}", n.x0 >= 24f && n.x1 <= 1144f)
    }

    private fun screenOf(t: Set<String>) = when {
        "Edit Home ›" in t -> "Home"
        "Night colours" in t -> "Settings"
        "Export CSV" in t -> "Trips"
        "Exit" in t -> "Parking"
        "Sound is set on the unit" in t -> "Sound"
        "Odometer" in t -> "Car"
        "Get YouTube Music" in t -> "Media"
        else -> "unknown"
    }

    private companion object {
        const val DASHCAM = "No dash cam app found on this unit"
        const val WIFI = "Wi-Fi settings aren't available"
        const val BT = "Bluetooth settings aren't available"
        const val BAND_TOP = 480f
        const val BAND_BOTTOM = 562f
        /** Words that tell the screens apart and never change by themselves. */
        val STATIC_PROBES = setOf("Edit Home ›", "Night colours", "Export CSV", "Exit", "Sound is set on the unit", "Odometer", "Get YouTube Music")
        /** Texts that change with the live demo data. */
        val LIVE = emptySet<String>()
    }
}
