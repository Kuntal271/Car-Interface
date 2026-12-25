package dev.kuntal.cockpit

import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DriverLang
import dev.kuntal.cockpit.data.GoodStart
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryServiceLog
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.data.RoutineFinder
import dev.kuntal.cockpit.data.ServiceRecord
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Routine
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * A week of starts (docs/teams/findings/night/everyday.md): everything Cockpit says by itself as the car starts, together. The car
 * watch and the hello are the app's own, with one fake voice that takes three seconds a sentence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class EverydayWeekTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val zone = ZoneId.systemDefault()
    private val zero = SystemClock.elapsedRealtime()
    private val monday = ZonedDateTime.of(2026, 12, 21, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val wall get() = monday + SystemClock.elapsedRealtime() - zero
    private val settings = Settings(source = SourceKind.ObdBluetooth, demoData = false)
    private var sample = VehicleSample(tsMs = 1, rpm = 900.0, speedKmh = 0.0, coolantC = 80.0, fuelPct = 60.0, batteryV = 14.1)
    private var link = Link.Connected
    private var log = emptyList<NavStart>()
    private val said = mutableListOf<String>()
    private var talkingUntil = 0L
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val free get() = SystemClock.elapsedRealtime() >= talkingUntil

    private fun say(s: String) { said += s; talkingUntil = SystemClock.elapsedRealtime() + 3_000 }

    private val voice = object : CarVoice {
        override val free get() = this@EverydayWeekTest.free
        override fun alert(title: String, says: String, onCut: () -> Unit) = say(says)
        override fun offer(says: String, q: dev.kuntal.cockpit.voice.core.Question, title: String, note: String): Boolean { say(says); return true }
        override fun navLog() = log
    }
    private val state get() = VehicleUiState(sample, link)
    private val service = MemoryServiceLog()
    private val car = object : CarFeed {
        override val state get() = this@EverydayWeekTest.state
        override val settings get() = this@EverydayWeekTest.settings
        override val data = CockpitData(false, MemoryTripStore(), realService = service)
        override val datas = flowOf(data)
        override val odoKm: Int? = null
    }
    private val hello = object : GoodStartWatch.Feed {
        override val state get() = this@EverydayWeekTest.state
        override val settings get() = this@EverydayWeekTest.settings
        override val service: List<ServiceLine> get() = MegCar.service(car.data, null, wall)
        override val music = false
        override val guiding = false
        override val reversing = false
        override val routine: Routine? get() = RoutineFinder.suggest(log, wall, zone)
        override val megFree get() = free
        override fun say(text: String, lang: Lang) = this@EverydayWeekTest.say(text)
    }

    @Before fun clean() {
        app.getSharedPreferences(GoodStartWatch.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        ServiceTold(app).save(listOf("timing_belt", "coolant").associateWith { dev.kuntal.cockpit.voice.core.ServiceStage(1, 0) })
        GoodStartWatch.touchedAt = Long.MIN_VALUE
    }
    @After fun end() { scope.cancel(); GoodStartWatch.touchedAt = Long.MIN_VALUE; DriverLang.onHeard = null; DriverLang.last = null }

    /** The process comes up: the first time, or after it was killed. */
    private fun process() {
        scope.cancel(); scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        CarWatch(app, car, voice, wall = { wall }, io = Dispatchers.Main).start(scope)
        GoodStartWatch(app.getSharedPreferences(GoodStartWatch.PREFS, Context.MODE_PRIVATE), hello, wall = { wall }).start(scope)
    }
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun engine(on: Boolean) { link = if (on) Link.Connected else Link.Lost }
    private fun hellos() = said.count { s -> GoodStart.lines(en = true).any { s.startsWith(it) } }

    @Test fun lowFuelIsSaidOnceAtTheStart() {
        sample = sample.copy(fuelPct = 8.0)
        process(); idle(60_000)
        assertTrue("$said", said.any { it.startsWith("Fuel is low, 8 percent") })
        assertEquals("$said", 1, said.count { "8 percent" in it })
        assertEquals("the hello still comes: $said", 1, hellos())
    }

    @Test fun theUsualTripIsSaidOnceAtTheStart() {
        log = (1L..14L).filter { it % 7 !in 1L..2L }.map { NavStart(monday - it * DAY + 60_000, "office", "Office") }
        process(); idle(90_000)
        assertTrue("$said", said.any { "Heading to Office" in it })
        assertEquals("$said", 1, said.count { "usually leave" in it })
    }

    /** A head unit that sleeps with the ignition keeps its process for days, and the driver uses the screen every day. */
    @Test fun theHelloComesEachMorningInAProcessThatLivesForDays() {
        engine(true); process(); idle(60_000)
        assertEquals("$said", 1, hellos())
        GoodStartWatch.touchedAt = SystemClock.elapsedRealtime()
        engine(false); idle(DAY - 60_000)
        engine(true); idle(60_000)
        assertEquals("Tuesday: $said", 2, hellos())
        engine(false); idle(3_600_000); engine(true); idle(60_000)
        assertEquals("not on Tuesday's second drive: $said", 2, hellos())
    }

    @Test fun aProcessKilledOnTheFirstDriveDoesNotGreetAgain() {
        process(); idle(60_000); process(); idle(60_000)
        assertEquals("$said", 1, hellos())
    }

    /** Seven mornings, the insurance out on Friday, the process killed on Wednesday and on Saturday, a touch of the screen each day. */
    @Test fun sevenStartsWithTheInsuranceOutOnFriday() {
        service.put(ServiceRecord(ServiceItems.INSURANCE, monday - 361 * DAY, untilMs = monday + 4 * DAY + 3 * 3_600_000L))
        val told = mutableListOf<List<String>>()
        engine(true); process()
        repeat(7) { day ->
            assertEquals("said to a parked car in the night before day ${day + 1}", emptyList<String>(), said)
            if (day == 2 || day == 5) process()
            engine(true); idle(120_000)
            told += said.toList()
            assertEquals("day ${day + 1}: $said", 1, hellos())
            assertTrue("day ${day + 1}, never twice: $said", said.count { "insurance" in it.lowercase() } <= 1)
            GoodStartWatch.touchedAt = SystemClock.elapsedRealtime()
            said.clear()
            engine(false); idle(DAY - 120_000)
        }
        assertTrue("on Friday it is said: $told", told[4].any { "insurance" in it.lowercase() })
        assertEquals("another hello each day: $told", 7, told.map { d -> d.first { s -> GoodStart.lines(en = true).any { s.startsWith(it) } } }.toSet().size)
    }

    private companion object { const val DAY = 24 * 3_600_000L }
}
