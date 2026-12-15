package dev.kuntal.cockpit.daily

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.OverlayBus
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.After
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
    private fun freshViewModelFactory() {
        androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
            .apply { isAccessible = true }.set(null, null)
    }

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
}
