package dev.kuntal.cockpit.monkey

import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.After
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
 * BACK and HOME are keys, not touches: leaving Standby with them used to leave the idle clock where it was, so the unit went back to
 * sleep within ten seconds of being woken.
 *
 * Why the first draft of this test could not fail: CockpitApp's standby loop waits with `delay(10_000)` inside a LaunchedEffect. Compose's
 * AndroidUiDispatcher is not a kotlinx `Delay`, so that delay runs on kotlinx's DefaultExecutor thread in REAL time; Robolectric's
 * `idleFor` only moves the virtual clock (SystemClock, the idle clock the loop compares against). Idling six virtual minutes takes well
 * under ten real seconds, so the loop never woke up once during the test. Here the virtual clock does the "idle for minutes" part and
 * [pumpRealTime] then lets more than one real 10 s delay go by (the main looper pumped meanwhile, the virtual clock moving only a few
 * seconds), so the loop really runs its check after the key. A control step proves the loop is alive: past five idle minutes it does
 * put the unit to sleep.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class StandbyWakeTest {
    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        // an adapter that never answers: no speed, so nothing but the idle clock decides when the unit sleeps
        SettingsStore.get(ApplicationProvider.getApplicationContext()).update {
            Settings(spokenAlerts = false, standbyMin = 5, source = SourceKind.ObdTcp, tcpHost = "")
        }
        dev.kuntal.cockpit.voice.android.Meg.get(ApplicationProvider.getApplicationContext()).cancel()
    }

    // The settings store and Meg are process-wide: standby left at 5 min put every later UI test in the same JVM to sleep part way.
    @After fun tearDown() {
        SettingsStore.get(ApplicationProvider.getApplicationContext()).update { Settings() }
        dev.kuntal.cockpit.voice.android.Meg.get(ApplicationProvider.getApplicationContext()).cancel()
    }

    private fun MonkeyHarness.dock() = region(1168, 56, 1280, 800)

    /** Real time passes (so the standby loop's real-time delay can end) while the main looper runs; virtual time moves 16 ms a step. */
    private fun MonkeyHarness.pumpRealTime(ms: Long) {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { Thread.sleep(PUMP_SLEEP_MS); idle(MonkeyHarness.FRAME_MS) }
    }

    private fun wakesAndStaysAwake(wake: MonkeyHarness.() -> Unit) {
        val m = MonkeyHarness(0)
        try { run(m, wake) } finally { m.finish() }
    }

    private fun run(m: MonkeyHarness, wake: MonkeyHarness.() -> Unit) {
        m.start("Standby", mapOf("set" to "standbyMin=5,source=ObdTcp,tcpHost=,spokenAlerts=false"))
        val asleep = m.dock()
        m.idle(LONG_ASLEEP_MS)                                 // well past the five minutes: the idle clock has run out
        m.wake(); m.idle(SETTLE)
        val awake = m.dock()
        assertNotEquals("the key woke the unit", asleep, awake)
        m.pumpRealTime(LOOP_REAL_MS)                           // the standby loop checks at least once, a few virtual seconds after the key
        assertEquals("still awake right after the key (the idle clock was not restarted)", awake, m.dock())
        // control: the loop is alive, and once five idle minutes have really passed it does put the unit to sleep
        m.idle(LONG_ASLEEP_MS)
        m.pumpRealTime(LOOP_REAL_MS)
        assertNotEquals("control: the standby loop never ran, so this test proves nothing", awake, m.dock())
    }

    @Test fun backOutOfStandbyStaysAwake() = wakesAndStaysAwake { key(KeyEvent.KEYCODE_BACK) }

    // HOME out of Standby: covered by HomeKeyTest (the HOME key goes through CockpitApp's home(key = true), which wakes first)

    private companion object {
        const val SETTLE = 400L
        const val LONG_ASLEEP_MS = 6 * 60_000L
        const val LOOP_REAL_MS = 12_500L                      // > the loop's 10 s real-time delay
        const val PUMP_SLEEP_MS = 40L
    }
}
