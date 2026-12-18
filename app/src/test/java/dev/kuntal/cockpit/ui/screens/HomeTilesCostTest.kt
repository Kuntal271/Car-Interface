package dev.kuntal.cockpit.ui.screens

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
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

/**
 * What live tiles cost (ADR-0005): a burst of vehicle samples composes no big tile again (the readings are leaves of the live
 * layer), and a record that changes one tile's words composes that tile alone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeTilesCostTest {
    private var ctl: ActivityController<ComponentActivity>? = null
    private val state = mutableStateOf(VehicleUiState())
    private val tiles = listOf(HomeTile.LastTrip, HomeTile.Mileage, HomeTile.DriveScore)
    private val content = mutableStateOf(HomeContent.EMPTY.copy(extra = tiles.associateWith { Shortcut("1", null, it.label, "") }))

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        HomeCounts.reset(); HomeCounts.on = true
        ComposeMain.unstick()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        ctl = c
        val settings = Settings(home = HomeLayout().withTile(0, tiles[0]).withTile(1, tiles[1]).withTile(2, tiles[2]))
        c.get().setContent {
            DesignCanvas { CompositionLocalProvider(LocalSettings provides settings) { HomeScreen(state, content.value, {}) } }
        }
        idle(500)
    }

    @After fun tearDown() { HomeCounts.on = false; ctl?.pause()?.stop()?.destroy(); idle(16) }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun sample(i: Int) = VehicleSample(
        tsMs = 1_000L + i * 100, speedKmh = 40.0 + i, rpm = 1800.0 + i * 10, coolantC = 88.0, mapKpa = 121.0 + i, baroKpa = 101.0,
        fuelPct = 61.0, batteryV = 14.1, loadPct = 30.0 + i, intakeC = 30.0, oilC = 95.0, ambientC = 31.0,
    )

    @Test fun aBurstOfSamplesComposesNoTile() {
        assertTrue("the tiles composed once to start with", (0..2).all { HomeCounts.of(it) >= 1 })
        HomeCounts.reset()
        repeat(SAMPLES) { i -> state.value = VehicleUiState(sample = sample(i)); idle(50) }
        assertEquals("no big tile composed again for ${SAMPLES} samples", listOf(0, 0, 0), (0..2).map(HomeCounts::of))
    }

    @Test fun aNewTripComposesTheLastTripTileAlone() {
        HomeCounts.reset()
        content.value = content.value.copy(extra = content.value.extra + (HomeTile.LastTrip to Shortcut("12.3", "km", "Today · 18:12", "24 min")))
        idle(100)
        assertEquals("Last trip composed again", 1, HomeCounts.of(0))
        assertEquals("Mileage and Drive score did not", listOf(0, 0), listOf(HomeCounts.of(1), HomeCounts.of(2)))
    }

    private companion object { const val SAMPLES = 40 }
}
