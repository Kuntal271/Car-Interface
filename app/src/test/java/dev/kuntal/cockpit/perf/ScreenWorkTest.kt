package dev.kuntal.cockpit.perf

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.shell.Dest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * Guards smoothness (guard G-15): what each screen may do for one reading of the car, parked and driving. A screen that rebuilds itself
 * at every reading, animates with nothing to show for it, or makes garbage at every frame goes over; so does one that stops drawing the
 * drive at all. Only counts are held to a limit, never times, so a busy machine fails nothing. What it cannot see is slow code that makes
 * no garbage, and the GPU: those are measured on the unit (docs/PERF.md).
 *
 * Over a limit? The message names the composables that ran most. A state read in a draw or a leaf text runs little; the same read higher
 * up runs everything under it. Raise a limit only for a screen that really shows more.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScreenWorkTest {
    /** The most a screen may do for each reading: frames, composables run and KB made on the main thread. */
    private class Limit(val frames: Double, val composables: Double, val kb: Double) {
        fun broken(w: ScreenWork): String? = listOfNotNull(
            "frames".takeIf { w.framesEach > frames }, "composables".takeIf { w.composables > composables }, "memory".takeIf { w.kb > kb },
        ).takeIf { it.isNotEmpty() }?.joinToString(" and ")
    }

    private val parked = Limit(frames = 0.3, composables = 2.0, kb = 15.0)
    /** Screens that show nothing of the drive, or only something slow. */
    private val still = Limit(frames = 0.3, composables = 2.0, kb = 30.0)
    /** The ones that show it. Home's and Drive's bars and arc glide, so a frame at every vsync (3 a reading) is right there. */
    private val live = mapOf(
        Dest.Home to Limit(frames = 3.0, composables = 12.0, kb = 80.0),
        Dest.Drive to Limit(frames = 3.0, composables = 4.0, kb = 80.0),
        Dest.Diagnostics to Limit(frames = 1.5, composables = 12.0, kb = 55.0),
    )
    /** Drive's two other faces: figures and bars that step with the reading, so one frame for it. */
    private val face = Limit(frames = 1.5, composables = 4.0, kb = 45.0)

    @After fun clock() = ShadowChoreographer.setPaused(false)

    @Test fun everyScreenStaysWithinItsWork() {
        val over = mutableListOf<String>()
        // Maps opens as Split, measured under that name; Boot is the splash
        for (d in Dest.entries - setOf(Dest.Boot, Dest.Maps)) for (driving in listOf(false, true)) {
            val w = ScreenMeter.screen(d.name, driving)
            val limit = if (driving) live[d] ?: still else parked
            if (DebugHooks.shown != d.name) over += "$d is not what was on screen: ${DebugHooks.shown}"
            println("work: %-12s %-7s %s".format(d, if (driving) "driving" else "parked", w))
            limit.broken(w)?.let { over += "$d ${if (driving) "driving" else "parked"}: too much $it, $w" }
            // the meter itself: a drive that shows no frame means nothing was measured, which is what went unseen before
            if (driving && d in live && w.framesEach < SEEN) over += "$d driving: hardly a frame, so nothing is measured, $w"
        }
        assertEquals("", over.joinToString("\n"))
    }

    @Test fun theBoostAndCruiseFacesStayWithinTheirWork() {
        val over = mutableListOf<String>()
        for (screen in listOf("drive-boost", "drive-cruise")) for (driving in listOf(false, true)) {
            val w = ScreenMeter.screen(screen, driving)
            if (DebugHooks.shown != Dest.Drive.name) over += "$screen is not what was on screen: ${DebugHooks.shown}"
            println("work: %-12s %-7s %s".format(screen, if (driving) "driving" else "parked", w))
            (if (driving) face else parked).broken(w)?.let { over += "$screen ${if (driving) "driving" else "parked"}: too much $it, $w" }
            if (driving && w.framesEach < SEEN) over += "$screen driving: hardly a frame, so nothing is measured, $w"
        }
        assertEquals("", over.joinToString("\n"))
    }

    /** A fuel level that only drifts shows nothing, so it must cost next to nothing: the overlays redid their work at each reading of it. */
    @Test fun aDriftingFuelLevelCostsNothing() {
        ScreenMeter.screen("Phone", driving = true)                  // the classes loaded, for both alike
        val still = ScreenMeter.screen("Phone", driving = true, readings = LONG) { it.copy(fuelPct = 50.0) }
        val drifting = ScreenMeter.screen("Phone", driving = true, readings = LONG) { it.copy(fuelPct = 50.0 - it.speedKmh!! / 100) }
        println("work: fuel still %.1f KB, drifting %.1f KB".format(still.kb, drifting.kb))
        assertTrue("still ${still.kb} KB, drifting ${drifting.kb} KB a reading", drifting.kb - still.kb < DRIFT_KB)
    }

    // ---------------------------------------------------------------- the meter sees what it must: slow screens, made on purpose

    private val reading = mutableIntStateOf(0)

    private fun measure(content: @Composable () -> Unit): ScreenWork {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ComposeMain.unstick()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            c.get().setContent { content() }
            ScreenMeter.watch(c.get().window.decorView, SETTLE) { reading.intValue++ }
            return ScreenMeter.watch(c.get().window.decorView, ScreenMeter.READINGS) { reading.intValue++ }
        } finally {
            c.pause().stop().destroy()
        }
    }

    @Test fun aReadingDrawnInItsPlaceIsWithinTheLimit() {
        val w = measure { Box(Modifier.size(200.dp).drawBehind { drawCircle(Color.Red, reading.intValue % 50f, Offset.Zero) }) }
        assertEquals("$w", null, live.getValue(Dest.Drive).broken(w))
        assertEquals("one frame a reading, no composable: $w", 1.0 to 0.0, w.framesEach to w.composables)
    }

    @Test fun aScreenRebuiltAtEveryReadingIsSeen() {
        val w = measure { val n = reading.intValue; Column { repeat(12) { BasicText("$it: $n") } } }
        for (l in live.values) assertTrue("$w", "composables" in l.broken(w).orEmpty())
    }

    @Test fun anAnimationNobodyNeedsIsSeen() {
        val w = measure {
            val turn by rememberInfiniteTransition(label = "spin").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "t")
            Box(Modifier.size(200.dp).drawBehind { drawCircle(Color.Red, 50f * turn, Offset.Zero) })
        }
        for (l in listOf(parked, still)) assertTrue("$w", "frames" in l.broken(w).orEmpty())
    }

    @Test fun garbageAtEveryFrameIsSeen() {
        val w = measure { Box(Modifier.size(200.dp).drawBehind { drawCircle(Color.Red, IntArray(BIG) { it + reading.intValue }.last() % 50f, Offset.Zero) }) }
        for (l in live.values) assertTrue("$w", "memory" in l.broken(w).orEmpty())
    }

    private companion object {
        const val SEEN = 0.5
        const val LONG = 300
        const val DRIFT_KB = 2.0
        const val SETTLE = 20
        const val BIG = 50_000              // 200 KB
    }
}
