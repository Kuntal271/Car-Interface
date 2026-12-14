package dev.kuntal.cockpit.monkey

import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * The adapter's host and port boxes (Settings > Connections) show what is stored once typing pauses: text that Settings refuses or
 * cleans away used to stay in the box while the app dialled something else (found typing the monkey's odd strings).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class AddressBoxTest {
    private val store get() = SettingsStore.get(ApplicationProvider.getApplicationContext())

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        store.update { Settings(source = SourceKind.ObdTcp, spokenAlerts = false) }
    }

    private fun typeInto(box: Pair<Float, Float>, text: String): String? {
        val m = MonkeyHarness(0)
        m.start("Settings", mapOf("page" to "Connections"))
        m.tapDesign(box.first, box.second); m.idle(SETTLE)
        m.deleteAll(); m.type(text)
        repeat(PAUSE_STEPS) { Thread.sleep(STEP_MS); m.idle(STEP_MS) }     // past the 800 ms commit pause (a Compose delay runs on real time here)
        return m.fieldText().also { m.finish() }
    }

    @Test fun anOutOfRangePortShowsTheStoredPortAgain() {
        assertEquals("35000", typeInto(PORT, "99999"))
        assertEquals(Settings.DEFAULT_PORT, store.flow.value.tcpPort)
    }

    @Test fun aHostWithNothingUsableShowsTheStoredHostAgain() {
        assertEquals(Settings.DEFAULT_HOST, typeInto(HOST, "日本語"))
    }

    @Test fun aValidPortIsKept() {
        assertEquals("35001", typeInto(PORT, "35001"))
        assertEquals(35_001, store.flow.value.tcpPort)
    }

    @Test fun anEmptiedBoxStaysEmptyWhileTheDriverTypes() {
        assertEquals("", typeInto(HOST, "").orEmpty())
    }

    private companion object {
        val HOST = 622f to 484f
        val PORT = 1040f to 484f          // the port box ends at the card's content edge (X + 548, 160 wide)
        const val SETTLE = 300L
        const val PAUSE_STEPS = 15
        const val STEP_MS = 100L
    }
}
