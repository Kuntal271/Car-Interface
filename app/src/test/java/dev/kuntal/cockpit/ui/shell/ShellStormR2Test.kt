package dev.kuntal.cockpit.ui.shell

import android.view.KeyEvent
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.Meg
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
 * QA breaker #1, round 2: attacks that did NOT break anything, kept as regression guards. The quick panel's Night tile tapped in fast
 * bursts (a frame apart), mixed with activity recreation and process death: the colours on screen always agree with the stored
 * Settings.nightLook, and the stored value is always Always or Never as the last tap left it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ShellStormR2Test {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val store get() = SettingsStore.get(ctx)

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        // no "Heading to Office? You usually leave around 16:04" over the page: run at that hour, the storm took it for wrong colours
        store.update { Settings(spokenAlerts = false, nightLook = NightLook.Never, megRoutines = false) }
        Meg.get(ctx).cancel()
    }

    private fun MonkeyHarness.look() = region(400, 420, 1140, 770)

    /** The page once it has stopped changing: idle() draws one frame, and after other tests in this JVM a part came a frame later. */
    private fun MonkeyHarness.settled(): Long {
        var last = look()
        var same = 0
        val until = System.nanoTime() + PICTURES_MS * 1_000_000
        while (same < STILL_FRAMES && System.nanoTime() < until) {
            Thread.sleep(MonkeyHarness.FRAME_MS); idle(MonkeyHarness.FRAME_MS)
            val now = look()
            same = if (now == last) same + 1 else 0
            last = now
        }
        check(same >= STILL_FRAMES) { "the page never came to rest" }
        return last
    }

    @Test fun nightTileBurstsWithRecreateAndProcessDeathAlwaysAgreeWithSettings() {
        val m = MonkeyHarness(7)
        m.start("Settings")
        val day = m.settled()
        store.update { it.copy(nightLook = NightLook.Always) }; m.idle(SETTLE)
        val night = m.settled()
        check(day != night) { "night colours look like day colours: the region is wrong" }
        store.update { it.copy(nightLook = NightLook.Never) }; m.idle(SETTLE)
        check(m.settled() == day) { "day colours did not come back" }
        val seen = mutableSetOf<NightLook>()
        repeat(ROUNDS) { round ->
            openQuick(m)
            repeat(1 + m.rnd.nextInt(3)) { m.tapDesign(NIGHT_X, NIGHT_Y, holdMs = MonkeyHarness.FRAME_MS); m.idle(MonkeyHarness.FRAME_MS) }
            when (m.rnd.nextInt(4)) { 0 -> m.recreate(); 1 -> m.processDeath(); else -> Unit }
            m.idle(SETTLE)
            if (QUICK in texts(m)) { m.key(KeyEvent.KEYCODE_BACK); m.idle(SETTLE) }
            val stored = store.flow.value.nightLook
            seen += stored
            check(stored == NightLook.Always || stored == NightLook.Never) { "round $round: stored $stored" }
            // the pictures on the page are read on a thread of their own, by the real clock: after a rebuild one may come a moment later
            val meant = if (stored == NightLook.Always) night else day
            val until = System.nanoTime() + PICTURES_MS * 1_000_000
            while (m.look() != meant && System.nanoTime() < until) { Thread.sleep(MonkeyHarness.FRAME_MS); m.idle(MonkeyHarness.FRAME_MS) }
            assertEquals("round $round: the screen disagrees with nightLook=$stored", meant, m.look())
        }
        check(NightLook.Always in seen) { "the Night tile was never hit: the storm proved nothing" }
        m.finish()
    }

    private fun openQuick(m: MonkeyHarness) {
        repeat(3) { m.tapDesign(600f, 28f); m.idle(SETTLE); if (QUICK in texts(m)) return }
        error("the quick panel never opened")
    }

    private fun texts(m: MonkeyHarness): List<String> {
        fun find(v: android.view.View): android.view.View? {
            if (v.javaClass.name.endsWith("AndroidComposeView")) return v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            return null
        }
        val root = find(m.activity.window.decorView) as androidx.compose.ui.node.RootForTest
        val out = mutableListOf<String>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.forEach { out += it.text }
            n.children.forEach(::walk)
        }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    private companion object {
        const val SETTLE = 400L
        const val PICTURES_MS = 3_000L
        const val STILL_FRAMES = 10
        const val ROUNDS = 12
        const val QUICK = "Brightness"
        const val NIGHT_X = 542f + 67f
        const val NIGHT_Y = 92f + 144f + 66f
    }
}
