package dev.kuntal.cockpit

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.vehicle.VehicleSample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The night version driven as one day (docs/teams/findings/night/everyday.md): what Cockpit says on its own, cut off by a call. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class EverydayNightCallTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var sample = VehicleSample(tsMs = 1, rpm = 2_000.0, speedKmh = 60.0, coolantC = 90.0, fuelPct = 60.0, batteryV = 14.1)
    private var calling = false
    private val said = mutableListOf<String>()
    private var cut: () -> Unit = {}

    private val voice = object : CarVoice {
        override val free get() = !calling
        override fun alert(title: String, says: String, onCut: () -> Unit) { said += says; cut = onCut }
        override fun offer(says: String, q: dev.kuntal.cockpit.voice.core.Question, title: String, note: String) = false
        override fun navLog() = null
    }
    private val feed = object : CarFeed {
        override val state get() = VehicleUiState(sample, Link.Connected)
        override val settings = Settings(source = SourceKind.ObdBluetooth, demoData = false, breakReminderH = 2, megRoutines = false)
        override val data = CockpitData(false, MemoryTripStore())
        override val datas = flowOf(data)
        override val odoKm: Int? = null
    }

    @Before fun beltTold() = ServiceTold(app).save(listOf("timing_belt", "coolant").associateWith { dev.kuntal.cockpit.voice.core.ServiceStage(1, 0) })
    @After fun end() = scope.cancel()
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    /** A call comes in the middle of the words, and lasts two minutes. */
    private fun call() { calling = true; cut(); idle(120_000); calling = false; idle(30_000) }

    @Test fun aLowFuelAlertCutOffByACallIsSaidAfterIt() {
        CarWatch(app, feed, voice).start(scope); idle(60_000)
        sample = sample.copy(fuelPct = 9.0); idle(90_000)
        val fuel = { said.count { it.startsWith("Fuel is low") } }
        assertEquals("$said", 1, fuel())
        call()
        assertEquals("$said", 2, fuel())
    }

    @Test fun theBreakCutOffByACallIsSaidAfterIt() {
        CarWatch(app, feed, voice).start(scope); idle(2 * 3_600_000L + 60_000)
        val breaks = { said.count { "of driving" in it } }
        assertEquals("$said", 1, breaks())
        call()
        assertEquals("the next is two hours away: $said", 2, breaks())
        idle(30 * 60_000L)
        assertEquals("and then not again: $said", 2, breaks())
    }
}
