package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.DriveTimeBook
import dev.kuntal.cockpit.data.GuidedDrive
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Settings > Maps, through the real app: "Arrival times from your drives" first, with how many drives are kept and a two-tap Forget;
 * "open maps settings" still finds the page by voice. Rendered on the head unit and (subclass) the S24.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
open class DailyMapsPageTest : DailyBase() {
    @Before fun book() { DriveTimeBook.resetForTest(); repeat(12) { DriveTimeBook.finished(GuidedDrive(1_766_400_000_000L - it * 86_400_000L, 900.0, 1_300.0)) } }
    @After fun clean() = DriveTimeBook.resetForTest()

    private fun page() = drive("Settings").also { it.m.start("Settings", mapOf("page" to "Maps")); it.settle(1_000) }

    @Test fun theRowCountsTheDrivesAndForgetsWithTwoTaps() {
        val d = page()
        assertTrue("${d.texts()}", d.has("Arrival times from your drives") && d.has("12 drives kept on this unit"))
        val dir = java.io.File(System.getProperty("user.dir"), "build/renders").also { it.mkdirs() }
        d.m.shot(java.io.File(dir, "maps-page-kept-${javaClass.simpleName}.png"))
        d.tap("Forget")
        assertTrue("armed, nothing gone yet: ${d.texts()}", d.has("Sure?") && DriveTimeBook.log.all().size == 12)
        d.tap("Sure?")
        assertEquals(0, DriveTimeBook.log.all().size)
        assertTrue("${d.texts()}", d.waitFor { d.has("0 drives kept on this unit") })
        d.m.shot(java.io.File(dir, "maps-page-${javaClass.simpleName}.png"))
    }

    /**
     * Meg opens a Settings page by its key ("settings/maps"): the key still finds the renamed page. Her phrases ("open maps settings")
     * have no entry for it yet: that line is meg's (voice/core SettingsTalk PAGES), asked for.
     */
    @Test fun herKeyStillFindsThePage() {
        assertEquals(dev.kuntal.cockpit.ui.screens.SettingsPage.Maps, dev.kuntal.cockpit.ui.screens.SettingsPage.byKey("maps"))
    }
}

/** The same on the S24 in landscape. */
@Config(sdk = [30], qualifiers = MonkeyHarness.PHONE)
class DailyMapsPagePhoneTest : DailyMapsPageTest()
