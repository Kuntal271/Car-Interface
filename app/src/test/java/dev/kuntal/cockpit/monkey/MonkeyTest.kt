package dev.kuntal.cockpit.monkey

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness.Companion.HEAD_UNIT
import dev.kuntal.cockpit.monkey.MonkeyHarness.Companion.PHONE
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * Monkey test: the real app, every screen, thousands of random touches, gestures, keys and lifecycle changes, with fixed seeds.
 * Fails on any exception (on the main thread or any other), on a step that takes more than 5 s, and on a wedged UI (the dock no
 * longer changes the screen). A short run is part of the normal suite; a long one is opt-in:
 *
 *   ./gradlew :app:testDebugUnitTest --tests '*MonkeyTest*' -Pmonkey=2000        (events per screen and per form, instead of ~25)
 *   -PmonkeySeed=7                                                              (another seed for the whole run)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MonkeyTest {
    private val n = System.getProperty("monkey")?.toIntOrNull()?.takeIf { it > 0 } ?: DEFAULT_EVENTS
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L
    private val harnesses = mutableListOf<MonkeyHarness>()
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        // Real animation timing: with animations off and no frame spacing Meg's infinite animations turn into a busy loop (DemoFilm.kt).
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings() }
        dev.kuntal.cockpit.voice.android.Meg.get(ApplicationProvider.getApplicationContext()).cancel()      // a process singleton: no layer left over from the last test
    }

    @After fun report() {
        harnesses.forEach { runCatching { it.finish() } }
        val all = harnesses.flatMap { it.failures }
        println("monkey: ${harnesses.sumOf { it.events }} events, ${harnesses.sumOf { it.typed }} texts typed, ${all.size} failures")
        if (all.isNotEmpty()) {
            val grouped = all.groupBy { it.signature }.entries.joinToString("\n") { (sig, fs) ->
                "  ${fs.size}x $sig\n     first: ${fs.first().phase}#${fs.first().step} ${fs.first().action}"
            }
            fail("monkey found ${all.size} failures:\n$grouped")
        }
    }

    private fun monkey(s: Long) = MonkeyHarness(seed * SEED_SPREAD + s).also { harnesses += it }

    /** Every screen the app can show, opened directly, then random input (no lifecycle changes: the input is what is tested). */
    @Test fun everyScreen() {
        val m = monkey(1)
        for (screen in SCREENS) {
            m.phase("screen $screen")
            m.act("open $screen") { m.start(screen) }
            m.chaos(n, lifecycle = false)
            m.probeOutOfReverse(screen)          // the demo car reverses 36-52 s into every 90 s: Parking then keeps the dock away on purpose
        }
        m.phase("boot splash")
        m.act("cold start with splash") { m.start(null) }
        m.chaos(n / 2 + 1, lifecycle = false)
        m.probeOutOfReverse("boot")
    }

    /** Random input mixed with pause/resume, stop/start, recreate, rotation, phone qualifiers, font scale, night mode and process death. */
    @Test fun lifecycleAbuse() {
        val m = monkey(2)
        for (screen in listOf("Home", "Trips", "Settings", "Media", "phone-call")) {
            m.phase("lifecycle $screen")
            m.act("open $screen") { m.start(screen) }
            m.chaos(n, lifecycle = true)
            m.act("back to head unit") { m.configChange(HEAD_UNIT, 1f) }
            m.probeOutOfReverse("lifecycle $screen")
        }
    }

    /** The phone demo build's shape: the head-unit design letterboxed into a phone in landscape. */
    @Test @Config(qualifiers = PHONE) fun phoneShape() {
        val m = monkey(3)
        for (screen in listOf("Home", "Drive", "Media", "phone", "radio", "projection", "Trips", "Settings")) {
            m.phase("phone $screen")
            m.act("open $screen") { m.start(screen) }
            m.chaos(n / 2 + 1, lifecycle = true)
            m.act("back to phone") { m.configChange(PHONE, 1f) }
            m.probeOutOfReverse("phone $screen")
        }
    }

    /** "Demo data" off: the screens with no Canbox, no demo player, no demo trips (the real-data path). */
    @Test fun realDataPath() {
        SettingsStore.get(app).update { it.copy(demoData = false) }
        val m = monkey(4)
        for (screen in listOf("Home", "Car", "Parking", "Media", "Trips", "Diagnostics", "Phone", "Maps", "Apps")) {
            m.phase("real $screen")
            m.act("open $screen") { m.start(screen) }
            m.chaos(n / 2 + 1, lifecycle = false)
            m.probeOutOfReverse("real $screen")
        }
    }

    @Test fun fuelLogForm() {
        val m = monkey(5)
        m.phase("fuel log")
        m.act("open Trips") { m.start("Trips") }
        Forms.fuel(m, n * FORM_FACTOR)
        m.probeOutOfReverse("fuel log")
    }

    @Test fun servicePanel() {
        val m = monkey(6)
        m.phase("service panel")
        m.act("open Diagnostics") { m.start("Diagnostics") }
        Forms.service(m, n * FORM_FACTOR)
        m.probeOutOfReverse("service")
    }

    @Test fun settingsForms() {
        val m = monkey(7)
        m.phase("settings")
        m.act("open Settings") { m.start("Settings") }
        Forms.settings(m, n * FORM_FACTOR)
        m.act("typed") { check(m.typed > 0) { "the form monkey never reached a text field: its coordinates are stale (Forms.kt)" } }
        m.probeOutOfReverse("settings")
    }

    @After fun resetQualifiers() { RuntimeEnvironment.setFontScale(1f) }

    companion object {
        const val DEFAULT_EVENTS = 25
        const val FORM_FACTOR = 2
        const val SEED_SPREAD = 1_000L
        val SCREENS = listOf(
            "Home", "Drive", "drive-boost", "drive-cruise", "Car", "Parking", "Media", "Sound", "Apps", "Settings", "Trips", "Diagnostics",
            "phone", "phone-call", "radio", "projection", "quick", "Standby", "Phone", "Maps", "nonsense\u0000screen",
        )
    }
}
