package dev.kuntal.cockpit.ui.screens

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.data.FuelEstimate
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/** S4 / S17 on Home itself: 62 % with a logged 11 km/L reads about 307 km, the figure Meg says; with no mileage, a dash (it said 409). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeRangeTest {
    private var ctl: ActivityController<ComponentActivity>? = null
    private val sample = VehicleSample(
        tsMs = 1_000L, speedKmh = 40.0, rpm = 1800.0, coolantC = 88.0, mapKpa = 100.0, baroKpa = 101.0,
        fuelPct = 62.0, batteryV = 14.1, loadPct = 30.0, intakeC = 30.0, oilC = 95.0, ambientC = 31.0,
    )

    @After fun tearDown() { ctl?.pause()?.stop()?.destroy() }

    private fun texts(range: (Double?) -> Double?): List<String> {
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ComposeMain.unstick()
        ctl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val car = mutableStateOf(VehicleUiState(sample = sample))
        ctl!!.get().setContent { DesignCanvas { HomeScreen(car, HomeContent.EMPTY, {}, fuelRange = range) } }
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }; n.children.forEach(::walk) }
        fun find(v: android.view.View) {
            if (v is RootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(ctl!!.get().window.decorView)
        return out
    }

    @Test fun theLoggedMileagesRange() {
        val t = texts { FuelEstimate.range(it, 11.0)?.km }
        assertTrue("$t", "\u2248 307 km range" in t)
    }

    @Test fun noMileageNoFigure() {
        val t = texts { null }
        assertTrue("$t", "Range \u2013" in t)
    }
}
