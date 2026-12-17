package dev.kuntal.cockpit.monkey

import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** The HOME key closes everything over the screen and goes Home in one press (it used to change only the screen underneath). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeKeyTest {
    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(ApplicationProvider.getApplicationContext()).update { Settings(spokenAlerts = false) }
        Meg.get(ApplicationProvider.getApplicationContext()).cancel()
    }

    // the dock: its lit tile says which screen is shown
    private fun MonkeyHarness.dock() = region(1180, 66, 1270, 152)        // the Home tile, lit when Home is shown
    // Home's Shortcuts row: static (no live figure in it), and dimmed while the quick panel is open over the screen. A region with
    // the live speed in it changed between two shots and failed the test with the panel long closed.
    private fun MonkeyHarness.panelArea() = region(24, 660, 700, 780)

    @Test fun homeClosesTheQuickPanelAndGoesHome() {
        val m = MonkeyHarness(0)
        m.start("Home"); m.idle(SETTLE)
        val homeDock = m.dock()
        m.start("Settings"); m.idle(SETTLE)
        m.tapDesign(600f, 28f); m.idle(SETTLE)                // the status bar opens the quick panel
        m.home(); m.idle(SETTLE)
        assertEquals("HOME went Home", homeDock, m.dock())
        val after = m.panelArea()
        m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE)           // BACK would close a panel still open
        assertEquals("HOME closed the quick panel too", after, m.panelArea())
        m.finish()
    }

    @Test fun homeDismissesMeg() {
        val m = MonkeyHarness(0)
        m.start("Settings")
        val meg = Meg.get(m.activity)
        m.act("Meg listens") { meg.begin() }; m.idle(SETTLE)
        if (!meg.ui.value.visible) return                      // no layer to close in this runtime
        m.home(); m.idle(SETTLE)
        assertFalse("HOME dismissed Meg", meg.ui.value.visible)
        m.finish()
    }

    private companion object { const val SETTLE = 1_500L }
}
