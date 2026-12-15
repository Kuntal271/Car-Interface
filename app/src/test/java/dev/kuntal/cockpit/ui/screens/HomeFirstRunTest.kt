package dev.kuntal.cockpit.ui.screens

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.NowPlaying
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** Design round 2: Home before the first reading (no adapter yet), live streams, and Settings > Home's missing app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeFirstRunTest {
    private val actions = mutableListOf<HomeAction>()
    private var connects = 0
    private var ctl: ActivityController<ComponentActivity>? = null

    private fun host(sample: VehicleSample?, content: HomeContent = HomeContent.EMPTY, connect: Boolean = true) {
        ctl?.let { it.pause().stop().destroy(); idle(16) }
        dev.kuntal.cockpit.testing.ComposeMain.unstick()      // an earlier Compose test can leave the main dispatcher asleep
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        ctl = c
        val s = mutableStateOf(VehicleUiState(sample = sample))
        c.get().setContent {
            DesignCanvas {
                CompositionLocalProvider(LocalSettings provides Settings()) {
                    HomeScreen(s, content, { actions += it }, onConnect = if (connect) ({ connects++ }) else null)
                }
            }
        }
        idle()
    }

    @After fun tearDown() { ctl?.pause()?.stop()?.destroy(); idle(16) }

    private fun idle(ms: Long = 300) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun tap(x: Float, y: Float) {
        val root = ctl!!.get().window.decorView
        val t = SystemClock.uptimeMillis()
        MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0).also { root.dispatchTouchEvent(it); it.recycle() }
        idle(60)
        MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0).also { root.dispatchTouchEvent(it); it.recycle() }
        idle()
    }

    private fun composeView(v: View): View? {
        if (v.javaClass.name.endsWith("AndroidComposeView")) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeView(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun texts(): List<String> {
        val root = composeView(ctl!!.get().window.decorView) as RootForTest
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.children.forEach(::walk)
        }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    private val sample = VehicleSample(tsMs = 0, rpm = 850.0, speedKmh = 40.0, coolantC = 90.0, mapKpa = 100.0, baroKpa = 100.0, fuelPct = 60.0, loadPct = 20.0)

    @Test fun withoutAReadingTheSpeedCardOpensConnections() {
        host(null)
        tap(900f, 200f)
        assertEquals(1, connects)
        assertEquals(emptyList<HomeAction>(), actions)
    }

    @Test fun withoutAConnectHandlerItOpensSettings() {
        host(null, connect = false)
        tap(900f, 200f)
        assertEquals(listOf<HomeAction>(HomeAction.Go(Dest.Settings)), actions)
    }

    @Test fun withAReadingTheSpeedCardOpensDrive() {
        host(sample)
        tap(900f, 200f)
        assertEquals(listOf<HomeAction>(HomeAction.Go(Dest.Drive)), actions)
        assertEquals(0, connects)
    }

    @Test fun withoutAReadingNoUnitsAndNoGearPill() {
        host(null)
        val t = texts()
        assertTrue("the caption is the action: $t", "Tap to connect the OBD adapter" in t)
        for (unit in listOf("rpm", "%", "Gear")) assertFalse("'$unit' beside a dash: $t", unit in t)
        host(sample)
        val live = texts()
        for (unit in listOf("rpm", "%", "Gear")) assertTrue("'$unit' with a reading: $live", unit in live)
    }

    @Test fun aLiveStreamHasNoElapsedCounter() {
        val live = NowPlaying("BBC Radio 6 Music", "Live", "", "Bluetooth audio", 61, 0, playing = true)
        host(sample, HomeContent.EMPTY.copy(media = live))
        val t = texts()
        assertTrue("Live" in t)
        assertFalse("no counting clock on a stream: $t", t.any { Regex("""^\d+:\d\d$""").matches(it) })
    }

    @Test fun aMissingAppSaysMissingInSettingsHome() {
        assertEquals("Missing", homeLinkLabel("app:com.gone", listOf(AppEntry("Music", "com.music", ""))))
        assertEquals("Music", homeLinkLabel("app:com.music", listOf(AppEntry("Music", "com.music", ""))))
        assertEquals("Loading…", homeLinkLabel("app:com.music", null))
        assertEquals("Trips", homeLinkLabel("Trips", null))
    }
}
