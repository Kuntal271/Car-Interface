package dev.kuntal.cockpit.monkey

import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** PM #14: in Settings > Home, BACK closes the slot chooser first and leaves the page on screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeChooserBackTest {
    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(ApplicationProvider.getApplicationContext()).update { Settings(spokenAlerts = false) }
        dev.kuntal.cockpit.voice.android.Meg.get(ApplicationProvider.getApplicationContext()).cancel()
    }

    // the chooser card covers Settings' detail card
    private fun MonkeyHarness.detail() = region(400, 150, 1140, 640)

    @Test fun backClosesTheChooserBeforeLeavingSettings() {
        val m = MonkeyHarness(0)
        m.start("Home")
        m.tapDesign(644f, 640f); m.idle(SETTLE)              // Home > "Edit Home"
        val page = m.detail()
        m.tapDesign(522f, 230f); m.idle(SETTLE)              // big tile 1: the chooser opens
        assertNotEquals("the chooser is open", page, m.detail())
        m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE)
        assertEquals("BACK closed the chooser and left Settings > Home on screen", page, m.detail())
        m.finish()
    }

    private companion object { const val SETTLE = 400L }
}
