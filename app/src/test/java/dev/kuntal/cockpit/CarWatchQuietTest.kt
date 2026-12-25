package dev.kuntal.cockpit

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.FuelLog
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryFuelLog
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.voice.core.Question
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.Collections

/** What the car watch costs while there is nothing to say: no heavy sums on the main thread, no questions to the phone for reminders that are off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class CarWatchQuietTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val readOn = Collections.synchronizedList(mutableListOf<Thread>())
    private val fuel = object : FuelLog by MemoryFuelLog() {
        override fun all(): List<FuelFill> { readOn += Thread.currentThread(); return emptyList() }
    }
    private var asked = 0
    private var inCall = false
    private val said = mutableListOf<String>()
    private val voice = object : CarVoice {
        override val free: Boolean get() { asked++; return !inCall }
        override fun alert(title: String, says: String, onCut: () -> Unit) { said += says }
        override fun offer(says: String, q: Question, title: String, note: String) = false
        override fun navLog(): List<NavStart>? = null
    }
    private var chosen = Settings(source = SourceKind.ObdBluetooth, demoData = false, spokenAlerts = false, megRoutines = false, speedReminderKmh = 0,
        breakReminderH = 0)
    private var kmh: Double? = 60.0
    private val feed = object : CarFeed {
        override val state get() = VehicleUiState(VehicleSample(tsMs = 1, rpm = 2_000.0, speedKmh = kmh), Link.Connected)
        override val settings get() = chosen
        override val data = CockpitData(false, MemoryTripStore(), realFuel = fuel)
        override val datas = flowOf(data)
        override val odoKm: Int? = null
    }

    @After fun end() = scope.cancel()

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun start() { CarWatch(app, feed, voice).start(scope); idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 1_000) }

    @Test fun `the mileage is worked out off the main thread`() {
        start()
        val until = System.nanoTime() + 5_000_000_000L
        while (readOn.isEmpty() && System.nanoTime() < until) Thread.sleep(10)
        assertTrue("it is worked out", readOn.isNotEmpty())
        idle(3 * CarWatch.MILEAGE_EVERY_MS)
        assertEquals(emptyList<Thread>(), readOn.toList().filter { it === Looper.getMainLooper().thread })
    }

    @Test fun `with both reminders off nobody asks whether Meg is free, and the driving time still counts`() {
        start()
        idle(2 * 3_600_000L - 60_000L)
        assertEquals("times asked", 0, asked)
        chosen = chosen.copy(breakReminderH = 2)                     // switched on two hours into the drive
        idle(2 * 60_000L)
        assertEquals("$said", 1, said.size)
    }

    @Test fun `with a reminder on a call still holds it`() {
        chosen = chosen.copy(speedReminderKmh = 100)
        start()
        inCall = true; kmh = 120.0; idle(30_000)
        assertEquals(emptyList<String>(), said)
        inCall = false; idle(10_000)
        assertEquals("$said", 1, said.size)
    }
}
