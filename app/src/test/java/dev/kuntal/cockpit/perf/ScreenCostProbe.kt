package dev.kuntal.cockpit.perf

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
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

/**
 * Per-screen cost under Robolectric, for each reading of the car: frames drawn, composables run, memory made ([ScreenMeter]) and
 * main-thread CPU, parked (the same reading again and again) and driving. The counts are exact, and [ScreenWorkTest] holds them to limits
 * in every run; the CPU is this machine's, not the unit's, and only ratios between screens mean anything.
 * Opt-in: ./gradlew :app:testDebugUnitTest --tests '*ScreenCostProbe*' -PperfProbe=1
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScreenCostProbe {
    private val on = System.getProperty("perfProbe").orEmpty().isNotEmpty()
    @Test fun screens() {
        assumeTrue("pass -PperfProbe=1", on)
        val only = System.getProperty("perfProbe.screens").orEmpty().split(',').filter { it.isNotBlank() }
        val screens = Dest.entries.map { it.name }.filter { it != "Boot" && (only.isEmpty() || it in only) }
        ScreenMeter.screen("Home", driving = true)       // once, so the first screen is not charged for loading the whole app's classes
        for (s in screens) for (driving in listOf(false, true)) {
            val w = ScreenMeter.screen(s, driving)
            val ms = w.cpuNs / 1e6 / w.readings
            println("probe: %-12s %-7s %6.2f ms cpu %s".format(s, if (driving) "driving" else "parked", ms, w))
        }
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
}
