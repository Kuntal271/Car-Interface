package dev.kuntal.cockpit

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.MegHost
import dev.kuntal.cockpit.voice.android.MegParts
import dev.kuntal.cockpit.voice.android.MegTurnTest
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import dev.kuntal.cockpit.data.SpeedUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Backlog 7 through the car-alert path: the speed and break reminders, said by Meg over another app like a car alert, from the
 * adapter in the full app and from the GPS in Lite, never from the simulator.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class CarWatchRemindersTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val meg = MegController(app, MegParts(ears, mouth, MegTurnTest.FakeWake(), MegTurnTest.FakeBrain()) { false })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val settings = MutableStateFlow(Settings(source = SourceKind.ObdBluetooth, demoData = false, speedReminderKmh = 100))
    private val state = MutableStateFlow<VehicleUiState?>(null)
    private val log = dev.kuntal.cockpit.data.MemoryServiceLog()
    private val data = CockpitData(false, MemoryTripStore(), realService = log)
    private var wall: () -> Long = System::currentTimeMillis
    private var navSpeaking = false
    private var resumed: Long? = null
    private var resumedSaid = 0L
    private val kept = mutableListOf<Long>()

    private class Host : MegHost {
        override val inFront = false                       // YouTube Music in front
        override fun openScreen(screen: String) = Unit
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = true
        override fun control(ctl: MediaCtl) = true
        override fun car() = CarFacts(running = true)
    }

    private val feed = object : CarFeed {
        override val state get() = this@CarWatchRemindersTest.state.value
        override val settings get() = this@CarWatchRemindersTest.settings.value
        override val data get() = this@CarWatchRemindersTest.data
        override val datas = this@CarWatchRemindersTest.settings.map { data }
        override val odoKm: Int? = null
        override val resumedDriveMs get() = resumed
        override val resumedBreakSaidMs get() = resumedSaid
        override fun breakSaid(ms: Long) { kept += ms }
        override val navSpeaking get() = this@CarWatchRemindersTest.navSpeaking
    }

    /** The line about a belt and coolant never recorded was told before: these tests are about the other alerts. */
    @org.junit.Before fun beltTold() = ServiceTold(app).save(listOf("timing_belt", "coolant").associateWith { dev.kuntal.cockpit.voice.core.ServiceStage(1, 0) })

    @After fun end() { scope.cancel(); meg.shutdown() }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun start() { meg.host = Host(); CarWatch(app, feed, MegOrNotice(app) { meg }, wall = { wall() }).start(scope) }
    private fun at(kmh: Double, link: Link = Link.Connected, rpm: Double? = 2_000.0) =
        VehicleUiState(VehicleSample(tsMs = 1, rpm = rpm, speedKmh = kmh, coolantC = 90.0, fuelPct = 60.0, batteryV = 14.1), link)
    private fun warm() { state.value = at(60.0); idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 2_000) }
    private fun over() = mouth.said.count { it == "You're over 100." }

    @Test fun overTheLimitWithTheAdapterMegSaysItOnceOverTheMusic() {
        start(); warm()
        state.value = at(112.0); idle(3_000)
        assertEquals("a moment over is nothing", 0, over())
        idle(5_000)
        assertEquals(1, over())
        mouth.finish(); idle(MegController.LINGER_MS + 60_000)
        assertEquals("once per episode", 1, over())
    }

    @Test fun liteFromTheGpsSaysItInMph() {
        settings.value = Settings(carData = false, speedUnit = SpeedUnit.MPH, speedReminderKmh = 97).sanitized()
        start(); warm()
        state.value = at(110.0, rpm = null).copy(sourceKey = Settings.GPS_KEY); idle(8_000)
        assertEquals(listOf("You're over 60."), mouth.said)
    }

    @Test fun theSimulatorNeverReminds() {
        settings.value = Settings(source = SourceKind.Simulator, speedReminderKmh = 100, demoData = false, megRoutines = false)
        start()
        state.value = at(150.0, Link.Simulated); idle(MainActivity.MEG_START_DELAY_MS + 3 * 3_600_000L)
        assertEquals(emptyList<String>(), mouth.said.filter { "over" in it || "driving" in it })
    }

    /** Night M19, M22: each reminder has its own Off; "Car alerts" off is about the engine, the codes and the papers. */
    @Test fun carAlertsOffLeavesTheDriversOwnRemindersOn() {
        for (carData in listOf(true, false)) {
            mouth.said.clear()
            settings.value = Settings(source = SourceKind.ObdBluetooth, demoData = false, carData = carData, speedReminderKmh = 100, spokenAlerts = false).sanitized()
            if (carData) start()
            warm(); state.value = at(112.0).copy(sourceKey = settings.value.sourceKey); idle(8_000)
            assertEquals("car data $carData", 1, over())
            mouth.finish(); state.value = at(60.0); idle(10 * 60_000)
        }
    }

    @Test fun eachReminderIsOffByItsOwnSetting() {
        settings.value = settings.value.copy(spokenAlerts = false, speedReminderKmh = 0, breakReminderH = 0)
        start(); state.value = at(120.0); idle(MainActivity.MEG_START_DELAY_MS + 2 * 3_600_000L + 60_000)
        assertEquals(emptyList<String>(), mouth.said)
    }

    private val day1 = java.time.LocalDate.of(2026, 12, 25).atTime(9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    /** The PUC runs out [days] after [day1]. */
    private fun pucIn(days: Int) = log.put(dev.kuntal.cockpit.data.ServiceRecord("puc", day1 - DAY_MS, untilMs = day1 + days * DAY_MS))
    private fun puc() = mouth.said.filter { "PUC" in it }

    /** Night M18: one try per process; a launcher that ran for days never asked again. */
    @Test fun theNextDayInTheSameProcessThePapersAreCheckedAgain() {
        pucIn(8)
        var now = day1
        wall = { now }
        settings.value = settings.value.copy(speedReminderKmh = 0, breakReminderH = 0)
        start(); warm()
        assertEquals("14 days before: ${mouth.said}", 1, puc().size)
        mouth.finish(); idle(60 * 60_000)
        assertEquals("once a day", 1, puc().size)
        now = day1 + DAY_MS; idle(5_000)
        assertEquals("a week before, the next day: ${mouth.said}", 2, puc().size)
    }

    /** Night M12: her own words follow the language the driver last spoke. */
    @Test fun thePapersAreToldInTheDriversLanguage() {
        dev.kuntal.cockpit.data.DriverLang.last = dev.kuntal.cockpit.voice.core.Lang.Hinglish
        try {
            pucIn(3); wall = { day1 }
            start(); warm()
            assertTrue("${mouth.said}", puc().single().let { "3 din mein due" in it && "PUC ho gaya" in it })
        } finally { dev.kuntal.cockpit.data.DriverLang.last = null }
    }

    @Test fun aClockSetLateDoesNotSpendTheCheck() {
        pucIn(3)
        var now = 5_000L                                            // 1970: the unit has not got the time yet
        wall = { now }
        start(); warm()
        assertEquals(emptyList<String>(), puc())
        now = day1; idle(5_000)
        assertEquals("${mouth.said}", 1, puc().size)
    }

    private companion object { const val DAY_MS = 86_400_000L }

    @Test fun aSpokenDirectionHoldsItTenSeconds() {
        start(); warm()
        navSpeaking = true; state.value = at(112.0); idle(8_000)
        navSpeaking = false; idle(8_000)
        assertEquals("within 10 s of the direction", 0, over())
        idle(4_000)
        assertEquals(1, over())
    }

    @Test fun aBreakSaidBeforeARestartIsNotSaidAgainAndWhenSaidItIsKept() {
        settings.value = settings.value.copy(speedReminderKmh = 0)
        resumed = 2 * 3_600_000L + 5 * 60_000L; resumedSaid = 2 * 3_600_000L
        start(); warm()
        idle(30 * 60_000)
        assertEquals("said at 2 h before the petrol stop", emptyList<String>(), mouth.said)
        assertEquals("nothing new to keep", emptyList<Long>(), kept)
    }

    @Test fun aDriveCutByARestartKeepsItsTimeForTheBreak() {
        settings.value = settings.value.copy(speedReminderKmh = 0)
        resumed = 115 * 60_000L
        start(); warm()
        idle(6 * 60_000)
        assertEquals(listOf("Two hours of driving. A chai stop would do you good."), mouth.said)
        assertTrue("kept with the trip checkpoint: $kept", kept.single() >= 2 * 3_600_000L)
    }
}
