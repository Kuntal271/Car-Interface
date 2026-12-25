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
 * Car alerts and usual trips decided in the process (ADR-0008 part 3): they go out while another app is in front, through Meg when
 * a screen hosts her and as a notification when none does, and once only however often Cockpit comes back to the front.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class CarWatchTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val meg = MegController(app, MegParts(ears, mouth, MegTurnTest.FakeWake(), MegTurnTest.FakeBrain()) { false })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val settings = MutableStateFlow(Settings(source = SourceKind.ObdBluetooth, demoData = false))
    private val state = MutableStateFlow<VehicleUiState?>(null)
    private val data = CockpitData(false, MemoryTripStore())

    /** A screen hosting Meg; [inFront] false: YouTube Music or Maps is in front of Cockpit. */
    private class Host(override val inFront: Boolean) : MegHost {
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
        override val state get() = this@CarWatchTest.state.value
        override val settings get() = this@CarWatchTest.settings.value
        override val data get() = this@CarWatchTest.data
        override val datas = this@CarWatchTest.settings.map { data }
        override val odoKm: Int? = null
    }

    /** The line about a belt and coolant never recorded was told before: these tests are about the other alerts. */
    @org.junit.Before fun beltTold() = ServiceTold(app).save(listOf("timing_belt", "coolant").associateWith { dev.kuntal.cockpit.voice.core.ServiceStage(1, 0) })

    @After fun end() { scope.cancel(); meg.shutdown() }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    /** The navigation log is read on IO: its answer comes back to the main thread a moment later in real time. */
    private fun settle(ok: () -> Boolean) {
        val until = System.nanoTime() + 5_000_000_000L
        while (!ok() && System.nanoTime() < until) { Thread.sleep(10); idle(0) }
    }
    private fun startWatch(megNow: () -> MegController?) = CarWatch(app, feed, MegOrNotice(app, megNow)).start(scope)
    private fun driving(coolantC: Double, rpm: Double = 900.0) =
        VehicleUiState(VehicleSample(tsMs = 1, rpm = rpm, coolantC = coolantC, fuelPct = 60.0, batteryV = 14.1), Link.Connected)
    private fun notices() = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications
    private fun hot() = mouth.said.count { it.startsWith("The engine is running hot") }

    @Test fun drivingWithTheAdapterYouTubeMusicInFrontCoolantGoesHotSpokenOverTheMusicAndShownOnThePanel() {
        meg.host = Host(inFront = false)                  // the activity is stopped: Cockpit is behind YouTube Music
        startWatch { meg }
        state.value = driving(coolantC = 92.0)
        idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 2_000)
        assertEquals(0, hot())
        state.value = driving(coolantC = 112.0)
        idle(2_000)
        assertEquals("The engine is running hot, 112 degrees. Turn the AC off, ease off, and stop when it's safe.", mouth.said.single())
        val ui = meg.ui.value
        assertTrue("the panel shows her with the alert: $ui", ui is MegUi.Speaking && ui.alert == "Engine hot")
        assertTrue("Meg spoke, so no notification", notices().isEmpty())
    }

    @Test fun aHotEngineIsToldInTheDriversLanguageAndTheBannerStays() {
        dev.kuntal.cockpit.data.DriverLang.last = dev.kuntal.cockpit.voice.core.Lang.Hinglish
        try {
            meg.host = Host(inFront = false)
            startWatch { meg }
            state.value = driving(coolantC = 112.0)
            idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 2_000)
            assertEquals("Dheere chalaiye aur AC band kijiye, engine garam hai: 112 degree. Safe jagah dekh kar rukiye.", mouth.said.single())
            assertEquals("Engine hot", (meg.ui.value as MegUi.Speaking).alert)
        } finally { dev.kuntal.cockpit.data.DriverLang.last = null }
    }

    /** A phone whose voice cannot read Hinglish: a warning in plain English is better than one nobody can follow. */
    @Test fun withNoVoiceForItSheWarnsInEnglish() {
        dev.kuntal.cockpit.data.DriverLang.last = dev.kuntal.cockpit.voice.core.Lang.Hinglish
        mouth.hinglish = false
        try {
            meg.host = Host(inFront = false)
            startWatch { meg }
            state.value = driving(coolantC = 112.0)
            idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 2_000)
            assertEquals(1, hot())
        } finally { dev.kuntal.cockpit.data.DriverLang.last = null }
    }

    @Test fun comingBackToTheFrontSaysNothingTwice() {
        meg.host = Host(inFront = false)
        startWatch { meg }
        state.value = driving(coolantC = 112.0)
        idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 2_000)
        assertEquals(1, hot())
        mouth.finish(); idle(MegController.LINGER_MS + 1_000)
        // back to the front: the activity is recreated, a new screen hosts Meg, the engine still hot
        meg.host = null; idle(500)
        meg.host = Host(inFront = true)
        idle(2 * 60_000)
        assertEquals("one hot engine, said once", 1, hot())
        assertTrue(notices().isEmpty())
    }

    @Test fun withTheActivityDestroyedTheAlertIsANotificationAndMegIsNotCalled() {
        meg.host = null                                    // Android destroyed the activity behind Maps: nobody hosts Meg
        startWatch { meg }
        state.value = driving(coolantC = 112.0)
        idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 2_000)
        assertTrue("Meg said ${mouth.said}", mouth.said.isEmpty())
        assertEquals(MegUi.Idle, meg.ui.value)
        val n = notices().single()
        assertEquals("Engine hot", n.extras.getString("android.title"))
        assertTrue(n.extras.getCharSequence("android.text").toString().startsWith("The engine is running hot, 112 degrees"))
        assertEquals(CarNotice.CHANNEL, n.channelId)
        assertTrue("a tap opens Cockpit", n.contentIntent != null)
        idle(60_000)
        assertEquals("posted once", 1, notices().size)
    }

    @Test fun withNoMegAtAllInTheProcessTheAlertIsStillANotificationAndNothingCrashes() {
        startWatch { null }
        state.value = driving(coolantC = 115.0)
        idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 2_000)
        assertEquals("115 degrees is the second step", "Engine overheating", notices().single().extras.getString("android.title"))
    }

    @Test fun alertsSwitchedOffSayNothingAndPostNothing() {
        settings.value = settings.value.copy(spokenAlerts = false)
        meg.host = null
        startWatch { meg }
        state.value = driving(coolantC = 112.0)
        idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 5_000)
        assertTrue(mouth.said.isEmpty())
        assertTrue(notices().isEmpty())
    }

    @Test fun noSourceRunningMeansNothingIsReadOrSaid() {
        meg.host = Host(inFront = false)
        startWatch { meg }
        state.value = null                                 // the simulator with no screen: the hub runs nothing
        idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS + 5_000)
        assertTrue(mouth.said.isEmpty())
    }

    @Test fun theUsualTripIsOfferedBehindAnotherAppAndAsANotificationWithNoScreen() {
        settings.value = settings.value.copy(demoData = true, source = SourceKind.Simulator)   // a made-up week of trips to Office (the simulator: night C2)
        meg.host = Host(inFront = false)
        startWatch { meg }
        state.value = driving(coolantC = 90.0)
        idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_OFFER_AFTER_MS + 1_000)
        settle { mouth.said.isNotEmpty() }
        assertTrue("she asks: ${mouth.said}", mouth.said.any { it.startsWith("Heading to Office?") && it.endsWith("Shall I start navigation?") })
        assertTrue(meg.ui.value is MegUi.Asking)
        assertFalse(notices().any { it.channelId == CarNotice.CHANNEL })
    }

    @Test fun theUsualTripWithNoScreenIsANotificationThatDoesNotPretendToAsk() {
        settings.value = settings.value.copy(demoData = true, source = SourceKind.Simulator)
        meg.host = null
        startWatch { meg }
        state.value = driving(coolantC = 90.0)
        idle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_OFFER_AFTER_MS + 1_000)
        settle { notices().isNotEmpty() }
        val n = notices().single { it.extras.getString("android.title") == "Your usual trip" }
        val text = n.extras.getCharSequence("android.text").toString()
        assertTrue(text, text.startsWith("Heading to Office?") && text.endsWith("Open Cockpit to start it."))
        assertTrue(mouth.said.isEmpty())
        repeat(2) { idle(CarWatch.CHECK_MS); Thread.sleep(200); idle(0) }      // two more checks, their log reads back
        assertEquals("offered once a day", 1, notices().count { it.extras.getString("android.title") == "Your usual trip" })
    }
}
