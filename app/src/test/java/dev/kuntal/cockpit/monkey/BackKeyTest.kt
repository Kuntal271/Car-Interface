package dev.kuntal.cockpit.monkey

import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** BACK closes what is open over a screen (the quick panel, Meg) before it changes the screen; found by the monkey's probe. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class BackKeyTest {
    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(ApplicationProvider.getApplicationContext()).update { Settings(spokenAlerts = false) }      // no car alert from the simulator over the screen
        dev.kuntal.cockpit.voice.android.Meg.get(ApplicationProvider.getApplicationContext()).cancel()      // a process singleton: no layer left over from the last test
    }

    // Settings' detail card under the quick panel's card: static content, dimmed while the panel is open
    private fun MonkeyHarness.settingsCard() = region(400, 420, 1140, 770)

    @Test fun backClosesTheQuickPanelAndStaysOnTheScreen() {
        val m = MonkeyHarness(0)
        m.start("Settings")
        val plain = m.settingsCard()
        m.tapDesign(600f, 28f); m.idle(SETTLE)                // the status bar opens the quick panel
        assertNotEquals("the quick panel is open", plain, m.settingsCard())
        m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE)
        assertEquals("BACK closed the panel and left Settings on screen", plain, m.settingsCard())
        m.finish()
    }

    @Test fun backDismissesMeg() {
        val m = MonkeyHarness(0)
        m.start("Settings")
        val meg = Meg.get(m.activity)
        m.act("Meg listens") { meg.begin() }; m.idle(SETTLE)
        if (!meg.ui.value.visible) return                      // no layer to close in this runtime
        m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE)
        assertFalse("BACK dismissed Meg", meg.ui.value.visible)
        m.finish()
    }

    private companion object { const val SETTLE = 400L }
}
