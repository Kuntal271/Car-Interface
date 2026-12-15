package dev.kuntal.cockpit.monkey

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness.Companion.HEAD_UNIT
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
 * Storms on the launcher shell that MonkeyTest's random mix reaches only rarely: HOME intents fired back to back between taps, BACK
 * held down or hammered, split-screen / freeform window sizes and back, process death on every screen, and the launcher left in the
 * background for longer than the simulator's keep-alive. Each storm ends with MonkeyHarness.probe (BACK goes Home, the dock still
 * changes the screen) and the same failure rules as MonkeyTest: any exception, any step over 5 s, a wedged UI.
 *
 * A short run is part of the normal suite; the monkey's own property makes it long:
 *   ./gradlew :app:testDebugUnitTest --tests '*ShellStormTest*' -Pmonkey=300 -PmonkeySeed=7
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ShellStormTest {
    /** Storm rounds per screen: the monkey's events-per-screen property scaled down, since every round is a whole burst. */
    private val n = System.getProperty("monkey")?.toIntOrNull()?.takeIf { it > 0 }?.let { (it / ROUNDS_PER_EVENTS).coerceAtLeast(1) } ?: DEFAULT_ROUNDS
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L
    private val harnesses = mutableListOf<MonkeyHarness>()
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings() }
        dev.kuntal.cockpit.voice.android.Meg.get(app).cancel()
    }

    @After fun report() {
        harnesses.forEach { runCatching { it.finish() } }
        RuntimeEnvironment.setFontScale(1f)
        val all = harnesses.flatMap { it.failures }
        println("storm: ${harnesses.sumOf { it.events }} events, ${all.size} failures")
        if (all.isNotEmpty()) {
            val grouped = all.groupBy { it.signature }.entries.joinToString("\n") { (sig, fs) ->
                "  ${fs.size}x $sig\n     first: ${fs.first().phase}#${fs.first().step} ${fs.first().action}"
            }
            fail("shell storm found ${all.size} failures:\n$grouped")
        }
    }

    private fun monkey(s: Long) = MonkeyHarness(seed * MonkeyTest.SEED_SPREAD + s + SEED_BASE).also { harnesses += it }

    /** HOME intents back to back (a launcher gets one per HOME press, and several when the key bounces) with taps in between. */
    @Test fun homeStorm() {
        val m = monkey(1)
        for (screen in SHELL_SCREENS) {
            m.phase("home storm $screen")
            m.act("open $screen") { m.start(screen) }
            repeat(n) {
                m.act("HOME x burst") { repeat(m.rnd.nextInt(2, BURST)) { m.home(); m.idle(m.rnd.nextLong(0, MonkeyHarness.FRAME_MS * 2)) } }
                m.act("tap between") { repeat(m.rnd.nextInt(1, TAPS)) { m.randomTap(); m.home() } }
                m.act("HOME mid-tap") {
                    // HOME arrives while a finger is still down on a tile (the owner pressed HOME with a thumb on the dock)
                    m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * m.rnd.nextInt(MonkeyHarness.DOCK_SLOTS), 0)
                    m.home(); m.idle(MonkeyHarness.FRAME_MS)
                }
                m.act("idle") { m.idle(m.rnd.nextLong(0, MonkeyHarness.IDLE_MS)) }
            }
            m.probeOutOfReverse("home storm $screen")
        }
    }

    /** HOME, BACK, taps and a resize while the boot splash plays (a cold start straight after a reboot, with the owner impatient). */
    @Test fun bootSplashStorm() {
        val m = monkey(8)
        repeat(n + 1) { round ->
            m.phase("boot storm $round")
            m.act("cold start") { m.start(null) }
            m.act("HOME + BACK on the splash") { m.home(); m.backStorm(BURST, MonkeyHarness.FRAME_MS); m.home() }
            m.act("taps on the splash") { repeat(TAPS) { m.randomTap() } }
            if (round % 2 == 1) m.act("resize on the splash") { m.configChange(SPLIT) }
            m.act("full screen") { m.configChange(HEAD_UNIT) }
            m.probeOutOfReverse("boot storm $round")
        }
    }

    /** BACK hammered and held on every screen: a launcher never finishes, and Home must still answer the dock afterwards. */
    @Test fun backStorm() {
        val m = monkey(2)
        for (screen in SHELL_SCREENS) {
            m.phase("back storm $screen")
            m.act("open $screen") { m.start(screen) }
            repeat(n) {
                m.act("BACK burst") { m.backStorm(m.rnd.nextInt(3, BURST * 2), MonkeyHarness.FRAME_MS) }
                m.act("tap then BACK") { m.randomTap(); m.backStorm(m.rnd.nextInt(1, BURST), 0) }
                m.act("BACK + HOME") { m.backStorm(2, 0); m.home(); m.backStorm(2, 0) }
                m.act("still alive") { check(!m.activity.isFinishing) { "BACK finished the launcher on $screen" } }
            }
            m.probeOutOfReverse("back storm $screen")
        }
    }

    /** Split screen (half of the head unit either way), a small freeform window, then the full screen again, with input in between. */
    @Test fun multiWindowResizes() {
        val m = monkey(3)
        for (screen in SHELL_SCREENS) {
            m.phase("multi-window $screen")
            m.act("open $screen") { m.start(screen) }
            repeat(n) {
                val shape = WINDOWS[m.rnd.nextInt(WINDOWS.size)]
                m.act("resize to $shape") { m.configChange(shape) }
                m.act("taps in $shape") { repeat(m.rnd.nextInt(1, TAPS)) { m.randomTap(); m.idle(MonkeyHarness.FRAME_MS) } }
                m.act("draw in $shape") { m.draw() }
                if (m.rnd.nextBoolean()) m.act("full screen") { m.configChange(HEAD_UNIT) }
            }
            m.probeOutOfReverse("multi-window $screen (in window)")
            m.act("full screen") { m.configChange(HEAD_UNIT) }
            m.probeOutOfReverse("multi-window $screen")
        }
    }

    /** The exact case the brief names: 640x800 and back, many times quickly, with no input at all in between. */
    @Test fun splitScreenFlipFlop() {
        val m = monkey(4)
        m.phase("split flip-flop")
        m.act("open Drive") { m.start("Drive") }
        repeat(n * FLIPS) {
            m.act("split") { m.configChange(SPLIT) }
            m.act("full") { m.configChange(HEAD_UNIT) }
        }
        m.probeOutOfReverse("split flip-flop")
    }

    /** Process death on every screen, after a little input (so there is state to save), then the dock must still work. */
    @Test fun processDeathEveryScreen() {
        val m = monkey(5)
        for (screen in MonkeyTest.SCREENS) {
            m.phase("process death $screen")
            m.act("open $screen") { m.start(screen) }
            repeat(n) {
                m.chaos(CHAOS, lifecycle = false)
                m.act("process death") { m.processDeath() }
            }
            m.probeOutOfReverse("process death $screen")
        }
    }

    /**
     * Stopped for 3 s (inside the keep-alive), 6 s (past the simulator's 5 s), 12 s (past the hub's and the ViewModel's 5 s each) and
     * 61 s, then back: the dock must still work, and the demo car (it moves at 20 Hz on Drive) must move again.
     */
    @Test fun longBackground() {
        val m = monkey(6)
        for (screen in listOf("Drive", "Home", "Car", "Media", "Settings", "Trips", "Split", "Maps")) {
            m.phase("background $screen")
            m.act("open $screen") { m.start(screen) }
            for (ms in BACKGROUNDS) {
                val movedBefore = m.vehicleMoves(LIVE_MS)
                m.act("background ${ms / 1000} s") {
                    if (ms <= QUIET_AFTER_MS) m.background(ms)
                    else check(!m.backgroundWatching(ms, QUIET_AFTER_MS)) { "the vehicle state still ran ${ms / 1000} s behind another app on $screen" }
                }
                m.act("live after ${ms / 1000} s") {
                    val movedAfter = m.vehicleMoves(LIVE_MS)
                    if (movedBefore && !movedAfter) {
                        error("vehicle state frozen after ${ms / 1000} s in the background on $screen: ${m.vehicle().link} ${m.vehicle().sample}")
                    }
                }
                m.act("taps") { repeat(m.rnd.nextInt(1, TAPS)) { m.randomTap() } }
            }
            m.probeOutOfReverse("background $screen")
        }
    }

    /** Backgrounded across the keep-alive with HOME, BACK and resizes queued in between: all of it at once. */
    @Test fun mixedShellStorm() {
        val m = monkey(7)
        for (screen in SHELL_SCREENS) {
            m.phase("mixed $screen")
            m.act("open $screen") { m.start(screen) }
            repeat(n) {
                when (m.rnd.nextInt(6)) {
                    0 -> m.act("background") { m.background(BACKGROUNDS[m.rnd.nextInt(BACKGROUNDS.size)]) }
                    1 -> m.act("HOME burst") { repeat(m.rnd.nextInt(2, BURST)) { m.home() } }
                    2 -> m.act("BACK burst") { m.backStorm(m.rnd.nextInt(2, BURST), 0) }
                    3 -> m.act("resize") { m.configChange(WINDOWS[m.rnd.nextInt(WINDOWS.size)]) }
                    4 -> m.act("process death") { m.processDeath() }
                    else -> m.act("full screen") { m.configChange(HEAD_UNIT) }
                }
                m.act("tap") { m.randomTap() }
            }
            m.act("full screen") { m.configChange(HEAD_UNIT) }
            m.probeOutOfReverse("mixed $screen")
        }
    }

    companion object {
        const val DEFAULT_ROUNDS = 2
        const val ROUNDS_PER_EVENTS = 10
        const val SEED_BASE = 100L
        const val BURST = 8
        const val TAPS = 5
        const val FLIPS = 4
        const val CHAOS = 3
        const val LIVE_MS = 1_000L
        const val QUIET_AFTER_MS = 11_000L
        const val SPLIT = "w640dp-h800dp-port-mdpi"
        val WINDOWS = listOf(SPLIT, "w1280dp-h400dp-land-mdpi", "w640dp-h400dp-land-mdpi", "w400dp-h300dp-land-mdpi", "w960dp-h800dp-land-mdpi")
        val BACKGROUNDS = listOf(3_000L, 6_000L, 12_000L, 61_000L)
        val SHELL_SCREENS = listOf("Home", "Drive", "Car", "Media", "Apps", "Settings", "Trips", "Diagnostics", "phone-call", "radio", "quick", "Maps", "Split", "Parking", "Phone", "projection")
    }
}
