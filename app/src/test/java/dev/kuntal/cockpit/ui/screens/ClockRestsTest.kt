package dev.kuntal.cockpit.ui.screens

import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.State
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.shell.Brightness
import dev.kuntal.cockpit.ui.shell.QuickControls
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Behind another app (Google Maps full screen, Android's Wi-Fi page) nothing ticks; back in front it is all read again at once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
class ClockRestsTest {
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun theOneSecondClockRestsBehindAnotherApp() {
        ComposeMain.unstick()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        lateinit var clock: State<Long>
        c.get().setContent { clock = rememberElapsed() }
        idle(3_000)
        assertTrue("it ticks in front", SystemClock.elapsedRealtime() - clock.value <= 1_000)
        c.pause().stop()
        val left = clock.value
        idle(5_000)
        assertEquals("it ticked behind another app", left, clock.value)
        c.start().resume()
        idle(50)
        assertTrue("${SystemClock.elapsedRealtime() - clock.value} ms old on coming back", SystemClock.elapsedRealtime() - clock.value <= 100)
        c.pause().stop().destroy()
        idle(16)
    }

    @Test fun theQuickPanelAsksNothingBehindAndroidsWifiPage() {
        ComposeMain.unstick()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val a = c.get()
        var asked = 0
        val counting = object : ContextWrapper(a) {
            override fun getApplicationContext(): Context = this
            override fun getSystemService(name: String): Any? { if (name == Context.WIFI_SERVICE) asked++; return super.getSystemService(name) }
        }
        val controls = QuickControls(counting)
        a.setContent {
            DesignCanvas {
                QuickPanel(
                    Brightness(null, 60), SystemVolume(null, frozen = false), controls, night = false,
                    onNight = {}, onSimulator = {}, onStandby = {}, onSettings = {}, onDashcam = {}, onNotice = {}, onClose = {}, onEditHome = {},
                )
            }
        }
        idle(5_000)
        assertTrue("$asked", asked >= 3)
        c.pause().stop()
        idle(100)
        val before = asked
        idle(10_000)
        assertEquals("asked behind Android's page", before, asked)
        c.start().resume()
        idle(50)
        assertEquals("the new state shows at once", before + 1, asked)
        c.pause().stop().destroy()
        idle(16)
    }
}
