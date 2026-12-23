package dev.kuntal.cockpit.daily

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.OverlayBus
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * What every everyday journey of QA B starts from: the default settings (demo data on, automatic night look) with Meg's spoken
 * alerts off, a clean overlay bus, and the real MainActivity through [MonkeyHarness] (it wakes Compose's main dispatcher first).
 */
abstract class DailyBase {
    protected val app: Application get() = ApplicationProvider.getApplicationContext()
    private val harnesses = mutableListOf<MonkeyHarness>()

    /**
     * Says [words] to Meg and waits until her plan is back and carried out. She plans off the main thread ("meg-plan"), on the real
     * clock, so the looper's time alone ([HomeDriver.settle]) passes no time for it: the test looked before the plan came back
     * whenever planning took more than the few real milliseconds a settle happens to last (a cold JVM, a loaded one). For a turn
     * that stays at work after its plan (waiting to hear the music start), keep inject and settle.
     */
    protected fun HomeDriver.tellMeg(words: String) {
        val meg = Meg.get(app)
        meg.inject(words)
        // the plan's thread runs on the real clock: wait on it, step by step, until her answer is in (normally a few ms)
        val until = System.nanoTime() + ANSWER_NS
        while (meg.ui.value is dev.kuntal.cockpit.voice.core.MegUi.Working && System.nanoTime() < until) { Thread.sleep(REAL_STEP_MS); settle(STEP_MS) }
        assertTrue("Meg never answered \"$words\"", meg.ui.value !is dev.kuntal.cockpit.voice.core.MegUi.Working)
        settle()
    }

    @Before fun dailySetUp() {
        freshViewModelFactory()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false) }
        Meg.get(app).cancel()
        OverlayBus.drain()
    }

    @After fun dailyTearDown() {
        shadowOf(app).checkActivities(false)
        harnesses.forEach { runCatching { it.finish() } }
        Meg.get(app).cancel()
        OverlayBus.drain()
        SettingsStore.get(app).update { Settings() }
    }

    /**
     * The ViewModel factory keeps the first Application it was made with for the whole JVM; Robolectric makes a new Application for
     * every test, so from the second test on CockpitViewModel was built on a dead one (its files, its CockpitCore, the crash record of
     * an earlier test). One process has one Application on a unit: forget the stale factory so each journey starts as the app does.
     */
    private fun freshViewModelFactory() = dev.kuntal.cockpit.testing.FreshViewModels.reset()

    /** The settings the journey starts from, on top of the defaults. */
    protected fun settings(change: (Settings) -> Settings) = SettingsStore.get(app).update(change)

    protected val stored: Settings get() = SettingsStore.get(app).flow.value

    /** A warm start on [screen] (no boot splash: the launcher process was already up). */
    protected fun drive(screen: String = "Home"): HomeDriver {
        val m = MonkeyHarness(0)
        harnesses += m
        m.start(screen)
        return HomeDriver(m)
    }

    private companion object {
        /** A ceiling, not a wait: her plan comes back in milliseconds; this only ends a test that would hang. */
        const val ANSWER_NS = 10_000_000_000L
        const val REAL_STEP_MS = 10L
        const val STEP_MS = 50L
    }
}
