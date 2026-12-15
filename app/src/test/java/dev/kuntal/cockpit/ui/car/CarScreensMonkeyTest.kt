package dev.kuntal.cockpit.ui.car

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.Climate
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DiagSource
import dev.kuntal.cockpit.data.Door
import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.data.Dtc
import dev.kuntal.cockpit.data.DtcStatus
import dev.kuntal.cockpit.data.FreezeFrame
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryFuelLog
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.Radar
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.TripState
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.screens.CarScreen
import dev.kuntal.cockpit.ui.screens.DiagnosticsScreen
import dev.kuntal.cockpit.ui.screens.DriveExtras
import dev.kuntal.cockpit.ui.screens.DriveHost
import dev.kuntal.cockpit.ui.screens.ParkingScreen
import dev.kuntal.cockpit.ui.screens.StandbyScreen
import dev.kuntal.cockpit.ui.screens.TripsScreen
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.night
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * QA breaker for the car screens: every screen hosted on its own, fed readings that flip between missing, damaged (NaN, Infinity,
 * negative, absurd) and normal several times a second, with units and the night look switching underneath, while random taps land
 * anywhere on the canvas. Nothing may throw.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class CarScreensMonkeyTest {
    init {
        // frames follow the looper's virtual clock, so a state change is recomposed and drawn as the app would (otherwise only the first
        // composition ever ran and the storm tested nothing)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        // A crash while recomposing lands on the recomposer's coroutine, not the test thread: it went to stderr, the screen froze and
        // the test passed. Collect them here and fail on any.
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crashes += e }
    }
    private val crashes = java.util.Collections.synchronizedList(mutableListOf<Throwable>())

    private val rnd = Random(7)
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = 1_765_000_000_000L
    private val junk = listOf(null, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1e9, -1.0, 0.0, 1e9, 50.0, 99.5, 250.0)
    private fun d(): Double? = junk[rnd.nextInt(junk.size)]
    private fun i(): Int? = listOf(null, Int.MIN_VALUE, -1, 0, 3, 7, 99, Int.MAX_VALUE)[rnd.nextInt(8)]
    private fun levels(): List<Int> = List(listOf(0, 2, 4, 4, 4, 9)[rnd.nextInt(6)]) { listOf(-1, 0, 1, 2, 3, 7, 255)[rnd.nextInt(7)] }

    private fun sample() = VehicleSample(
        tsMs = rnd.nextLong(-1_000_000, 1_000_000_000), rpm = d(), speedKmh = d(), coolantC = d(), intakeC = d(), ambientC = d(), oilC = d(),
        mapKpa = d(), baroKpa = d(), throttlePct = d(), loadPct = d(), fuelPct = d(), batteryV = d(),
    )
    private fun state() = VehicleUiState(
        sample = if (rnd.nextInt(4) == 0) null else sample(), link = Link.entries[rnd.nextInt(Link.entries.size)],
        trip = TripState(d() ?: 0.0, d() ?: 0.0, d() ?: 0.0, d(), d(), rnd.nextLong(-5, 10_000_000)), gear = i(),
    )
    private fun canbox(): CanboxState? = if (rnd.nextInt(5) == 0) null else CanboxState(
        doorsOpen = Door.entries.filter { rnd.nextBoolean() }.toSet(), fog = rnd.nextBoolean(), driverBelt = listOf(true, false, null)[rnd.nextInt(3)],
        steeringDeg = i(), odometerKm = i(), outsideC = d(),
        climate = if (rnd.nextBoolean()) null else Climate(rnd.nextBoolean(), d(), i(), fanMax = i() ?: 7, lo = rnd.nextBoolean(), hi = rnd.nextBoolean()),
        tyresBar = if (rnd.nextBoolean()) null else List(rnd.nextInt(6)) { d() ?: 2.2 },
        radar = if (rnd.nextBoolean()) null else Radar(levels(), levels()), reverse = rnd.nextBoolean(), batteryV = d(), locked = rnd.nextBoolean(),
    )
    private fun settings() = Settings(
        speedUnit = SpeedUnit.entries.random(rnd), pressureUnit = PressureUnit.entries.random(rnd), tempUnit = TempUnit.entries.random(rnd),
    )

    private val longTitle = "बूस्ट प्रेशर सेंसर 🚗 circuit range/performance problem with a very long description that keeps going"
    private val diag = object : DiagSource {
        override val demo = false
        override fun faults() = List(40) { k ->
            Dtc("P%04d".format(k), if (k % 3 == 0) longTitle else "MAP sensor $k", DtcStatus.entries[k % 3], longTitle.repeat(k % 4),
                if (k % 2 == 0) null else FreezeFrame(Int.MAX_VALUE, -40, 215, 255, -100, Double.NaN))
        }
    }
    private fun trips() = MemoryTripStore().apply {
        add(TripRecord(1, now - 3_600_000, now, 1e6, 999.0, 400.0, Double.NaN, -3.0, emptyList(), emptyList()))
        add(TripRecord(2, now - 7_200_000, now - 7_200_000, 0.0, 0.0, 0.0, null, null, listOf(TripPoint(Double.NaN, Double.NaN)), emptyList()))
        add(TripRecord(3, now - 90_000_000, now - 80_000_000, 12.0, 40.0, 300.0, 2.5, 1.0, List(500) { TripPoint(it % 320.0, (it % 7) - 3.0, it * 20) }, emptyList()))
    }

    private fun tapStorm(a: ComponentActivity, n: Int, flip: () -> Unit) {
        val root = a.window.decorView
        repeat(n) {
            val x = rnd.nextInt(0, 1280).toFloat(); val y = rnd.nextInt(0, 800).toFloat(); val t = SystemClock.uptimeMillis()
            root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
            if (rnd.nextInt(4) == 0) root.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x + rnd.nextInt(-400, 400), y, 0))
            root.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
            flip()
            Snapshot.sendApplyNotifications()          // writes from the test thread reach the composition (the app's flows do this for us)
            shadowOf(Looper.getMainLooper()).idleFor(rnd.nextLong(5, 700), TimeUnit.MILLISECONDS)
        }
    }

    // the states live outside composition (as the app's view model holds them); the screens read them as they do in the app
    private val st = mutableStateOf(state())
    private val cb = mutableStateOf(canbox())
    private val radar = derivedStateOf { cb.value?.radar }
    private val reverse = derivedStateOf { cb.value?.reverse == true }

    /**
     * One activity for every screen, switched by state: under Robolectric only the first activity of a run gets frames from the paused
     * choreographer, so a second activity would sit on its first composition and the storm would test nothing.
     */
    @Test fun everyCarScreenSurvivesGarbageTapsAndFlips() {
        var s by mutableStateOf(Settings())
        var dark by mutableStateOf(false)
        var gen by mutableIntStateOf(0)
        var which by mutableIntStateOf(0)
        var view by mutableStateOf(DriveVariant.Cluster)
        val extras = DriveExtras()
        val fuel = MemoryFuelLog(listOf(FuelFill(1, now - 5, 1_000.0, 1_000_000, Int.MAX_VALUE), FuelFill(2, now, 0.001, 0, 0)))
        val data = CockpitData(demo = false, realTrips = trips(), nowMs = now, zone = zone, realFuel = fuel)
        val screens: List<@Composable () -> Unit> = listOf(
            { DriveHost(st, view, { view = it }, extras) },
            { CarScreen(cb) },
            { ParkingScreen(radar, reverse, {}, {}) },
            { DiagnosticsScreen(st, diag) },
            { TripsScreen(st, data, now, zone, { "" }, {}, { now }) },
            { StandbyScreen(st, cb, Double.NaN) {} },
        )
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent {
            CompositionLocalProvider(LocalSettings provides s) {
                DesignCanvas(if (dark) FordPalette.night() else FordPalette) { key(which, gen) { composed++; screens[which]() } }
            }
        }
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        for (k in screens.indices) {
            which = k
            if (k == 0) for (v in DriveVariant.entries) { view = v; storm(c.get(), STEPS / 3, { s = it }, { dark = !dark }, { gen++ }) }
            else storm(c.get(), STEPS, { s = it }, { dark = !dark }, { gen++ })
            crashes.firstOrNull()?.let { throw AssertionError("screen $k crashed while recomposing", it) }
        }
        println("monkey: $composed screen builds")
        crashes.firstOrNull()?.let { throw AssertionError("crashed while recomposing", it) }
        assertTrue("the storm must really rebuild the screens ($composed)", composed > STEPS)
        c.pause().stop().destroy()
    }

    private var composed = 0

    private fun storm(a: ComponentActivity, n: Int, settings: (Settings) -> Unit, flipDark: () -> Unit, rebuild: () -> Unit) =
        tapStorm(a, n) {
            st.value = state(); cb.value = canbox()
            if (rnd.nextInt(10) == 0) settings(settings())
            if (rnd.nextInt(15) == 0) flipDark()
            if (rnd.nextInt(3) == 0) rebuild()                 // a third of the steps build the screen afresh on the new readings
        }

    private companion object { const val STEPS = 250 }
}
