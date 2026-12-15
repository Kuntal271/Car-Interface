package dev.kuntal.cockpit.perf

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.ViewTreeObserver
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.util.concurrent.TimeUnit

/**
 * Per-screen cost under Robolectric, in virtual time: how many frames each screen draws per second and how much main-thread CPU it
 * burns, parked (--ez freeze: adapter connected, nothing changes) and driving (simulator). The JVM numbers are not the unit's, but
 * frame counts are exact and CPU ratios between screens are meaningful. Opt-in: ./gradlew :app:testDebugUnitTest --tests '*ScreenCostProbe*' -PperfProbe=1
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScreenCostProbe {
    private val on = System.getProperty("perfProbe").orEmpty().isNotEmpty()
    // java.lang.management is not on the Android compile classpath; the test JVM has it.
    private val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val cpuNs = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
    private val cpuTime: Long get() = cpuNs.invoke(bean) as Long

    private fun setupClock() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(FRAME_MS))
    }

    private fun measure(screen: String, freeze: Boolean): String {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val intent = Intent(app, MainActivity::class.java).putExtra("screen", screen)
        if (freeze) intent.putExtra("freeze", true) else {
            // driving = the recorded demo drive, replayed on the main looper so it follows virtual time
            java.io.File(app.filesDir, "sessions").mkdirs()
            java.io.File(System.getProperty("user.dir"), "../tools/demo-video/drive.csv").copyTo(java.io.File(app.filesDir, "sessions/probe.csv"), overwrite = true)
            intent.putExtra("replay", "probe.csv")
        }
        val t0 = cpuTime
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        dev.kuntal.cockpit.testing.FreshViewModels.reset()   // and no ViewModel built on an earlier test's Application
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        val looper = shadowOf(Looper.getMainLooper())
        looper.idleFor(SETTLE_MS, TimeUnit.MILLISECONDS)
        val firstMs = (cpuTime - t0) / 1e6
        var draws = 0
        val listener = ViewTreeObserver.OnPreDrawListener { draws++; true }
        val root = controller.get().window.decorView
        root.viewTreeObserver.addOnPreDrawListener(listener)
        val rc0 = recomposes()
        val c0 = cpuTime; val v0 = SystemClock.uptimeMillis()
        var steps = 0
        while (SystemClock.uptimeMillis() - v0 < WINDOW_MS) { looper.idleFor(FRAME_MS, TimeUnit.MILLISECONDS); steps++ }
        val cpu = (cpuTime - c0) / 1e6
        val secs = (SystemClock.uptimeMillis() - v0) / 1000.0
        val rc = recomposes() - rc0
        root.viewTreeObserver.removeOnPreDrawListener(listener)
        controller.pause().stop().destroy()
        return "%-12s %-7s first %6.0f ms   traversals/s %5.1f   recompositions/s %6.1f   main cpu %6.1f ms/s".format(screen, if (freeze) "parked" else "driving", firstMs, draws / secs, rc / secs, cpu / secs)
    }

    private fun recomposes(): Long = androidx.compose.runtime.Recomposer.runningRecomposers.value.sumOf { it.changeCount }

    @Test fun screens() {
        assumeTrue("pass -PperfProbe=1", on)
        setupClock()
        val only = System.getProperty("perfProbe.screens").orEmpty().split(',').filter { it.isNotBlank() }
        val screens = Dest.entries.map { it.name }.filter { it != "Boot" && (only.isEmpty() || it in only) }
        // warm the JIT once so the first screen is not charged for class loading of the whole app
        measure("Home", true)
        for (s in screens) for (f in listOf(true, false)) println("probe: " + measure(s, f))
    }

    @Test fun megLatency() {
        assumeTrue("pass -PperfProbe=1", on)
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val meg = Meg.get(app)
        val lines = listOf("volume ten", "open the drive screen", "next song", "find a petrol pump", "call mom", "navigate to the airport",
            "play arijit singh", "shuffle karo", "forward 30 seconds", "what's the coolant temperature", "take me home", "garbage words here")
        repeat(2) { round ->
            for (l in lines) {
                val t0 = System.nanoTime()
                meg.inject(l)
                while (meg.ui.value !is MegUi.Speaking && meg.ui.value !is MegUi.Asking && System.nanoTime() - t0 < 5e9) {
                    shadowOf(Looper.getMainLooper()).idle(); Thread.yield()
                }
                val ms = (System.nanoTime() - t0) / 1e6
                if (round == 1) println("probe: meg %-34s %6.2f ms  %s".format("\"$l\"", ms, meg.ui.value::class.simpleName))
                meg.cancel(); shadowOf(Looper.getMainLooper()).idle()
            }
        }
    }

    private companion object {
        const val FRAME_MS = 16L
        const val SETTLE_MS = 3_000L
        const val WINDOW_MS = 10_000L
    }
}
