package dev.kuntal.cockpit.source

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedSource
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.screenSpeedGpsWanted
import dev.kuntal.cockpit.vehicle.MonotonicClock
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.voice.android.Brain
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.MegHost
import dev.kuntal.cockpit.voice.android.MegParts
import dev.kuntal.cockpit.voice.android.MegTurnTest
import dev.kuntal.cockpit.voice.android.ScreenParts
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.FakeHands
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenFixtures
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import dev.kuntal.cockpit.voice.core.ScreenRuns
import dev.kuntal.cockpit.voice.core.ScriptBrain
import dev.kuntal.cockpit.voice.core.StepChoice
import dev.kuntal.cockpit.voice.core.field
import dev.kuntal.cockpit.voice.core.id
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Screen control's "parked only" without an OBD adapter (team maps' GPS speed fallback), end to end as the phone runs it: the GPS
 * fix as Android's LocationManager delivers it -> LocationFeed (the process's one feed, held as CockpitApp holds it while parked only
 * is chosen) -> SpeedFeed's pick, read by the host as CockpitApp's is -> Meg's screen run (MegController + MegScreen + ScreenLoop)
 * -> what she says and what she did. Only the microphone, her voice, the chat model, the step model and the screen are fakes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ScreenSpeedDailyTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val feed = LocationFeed.of(app)
    @Volatile private var vehicle = VehicleUiState(link = Link.Off)          // no adapter chosen: the phone on its own

    private inner class Host : MegHost {
        override fun openScreen(screen: String) = Unit
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = true
        override fun control(ctl: MediaCtl) = true
        override val speedKmh get() = SpeedFeed.read(vehicle, feed).kmh            // as CockpitApp's host
        override val speedSource get() = SpeedFeed.read(vehicle, feed).source
    }

    private class Brain2 : Brain {
        override var hasKey = true
        var answer: (String) -> BrainAnswer = { BrainAnswer.Unreachable }
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer = answer(said)
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? = null
        override fun remember(said: String, meg: String, nowMs: Long) = Unit
        override fun cancel() = Unit
    }

    private val chats = ScreenFixtures.look("whatsapp_chats")
    private val chat = ScreenFixtures.look("whatsapp_chat_rahul")
    private val typed = ScreenFixtures.look("whatsapp_chat_rahul_typed")
    private val sent = ScreenFixtures.look("whatsapp_chat_rahul_sent")
    private val hands = FakeHands(chats).tap(chats, "Rahul", chat).type(chat, typed).tap(typed, "Send", sent)
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val brain = Brain2()
    private val host = Host()
    private val prefs = ScreenPrefs(whileMoving = false)                       // the driver chose "Parked only"

    private val stepBrain = ScriptBrain { c ->
        when (c.look) {
            chats -> StepChoice.Act(ScreenAct.Tap(chats.id("Rahul")))
            chat -> StepChoice.Act(ScreenAct.Type(chat.field(), "running late"))
            typed -> StepChoice.Act(ScreenAct.Tap(typed.id("Send")))
            sent -> StepChoice.Done("Sent.")
            else -> StepChoice.GiveUp("unexpected screen")
        }
    }

    private val meg by lazy {
        val screen = ScreenParts(hands = { hands }, prefs = { prefs }, brain = stepBrain, hasKey = { true },
            apps = { if (it.equals("WhatsApp", true)) "com.whatsapp" else null }, appName = { "WhatsApp" })
        MegController(app, MegParts(ears, mouth, MegTurnTest.FakeWake(), brain, screen = screen, online = { true }) { false })
            .also { it.host = host }
    }

    @Before fun fresh() {
        ScreenRuns.show(null); ScreenRuns.takeStop()
        brain.answer = { BrainAnswer.Said(BrainTurn(null, listOf("in WhatsApp: reply to Rahul saying running late")), listOf(BrainMessage("user", it))) }
    }

    @After fun end() { meg.shutdown(); feed.release(HOLDER) }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun settle(what: String, until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle(POLL_MS) }
        assertTrue("timed out waiting for $what; ui=${meg.ui.value} said=${mouth.said}", until())
    }

    private fun allowLocation(on: Boolean) {
        val perms = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (on) shadowOf(app).grantPermissions(*perms) else shadowOf(app).denyPermissions(*perms)
    }

    /** The GPS chip reports [mps], as Android hands a fix to the listener; [agoMs]: how long before now it was taken. */
    private fun gpsFix(mps: Float, agoMs: Long = 0) {
        val l = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 12.9716; longitude = 77.5946; speed = mps; accuracy = 6f; time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - agoMs * 1_000_000
        }
        shadowOf(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager).simulateLocation(l)
        idle()
    }

    /** "Parked only" chosen in Settings: CockpitApp holds the GPS from then on (rememberScreenSpeedGps). */
    private fun parkedOnlyChosen(): Boolean {
        assertTrue(Settings(screenControl = true, screenWhileMoving = false).screenSpeedGpsWanted())
        return feed.hold(HOLDER)
    }

    private fun askOnWhatsApp(): String {
        meg.inject("yaar Rahul ko whatsapp pe reply kar do ki running late hoon")
        settle("on it") { mouth.said.isNotEmpty() }
        mouth.finish()
        settle("what came of it") { mouth.said.size >= 2 }
        return mouth.said[1]
    }

    @Test fun parkedWithNoAdapterAndParkedOnlySheDoesTheTask() {
        allowLocation(true)
        assertTrue(parkedOnlyChosen())
        gpsFix(0.6f)                                          // 2.2 km/h: the GPS's jitter in a parked car, not driving
        assertEquals(SpeedSource.GPS, host.speedSource)
        assertEquals("Rahul ko 'running late' bhej doon?", askOnWhatsApp())
        mouth.finish(); idle()
        ears.hear("haan bhej do"); idle()
        settle("the run's last words") { mouth.said.size >= 3 }
        assertEquals("WhatsApp mein ho gaya.", mouth.said[2])
        assertTrue(hands.acts.last() is ScreenAct.Tap)
    }

    @Test fun drivingAt40WithGpsOnlySheRefusesAndSaysWhy() {
        allowLocation(true)
        assertTrue(parkedOnlyChosen())
        gpsFix(11.1f)                                         // 40 km/h on the Outer Ring Road
        assertEquals(SpeedSource.GPS, host.speedSource)
        assertEquals(40.0, host.speedKmh!!, 0.1)
        assertEquals("Main screen sirf gaadi rukne par chalati hoon. Settings mein badal sakte ho.", askOnWhatsApp())
        assertTrue("nothing was done", hands.acts.isEmpty())
    }

    @Test fun noLocationPermissionAndNoAdapterSheSaysWhatIsMissing() {
        allowLocation(false)
        assertFalse("location not allowed: nothing to hold, and never asked from here", parkedOnlyChosen())
        assertEquals(SpeedSource.NONE, host.speedSource)
        val said = askOnWhatsApp()
        assertTrue(said, said.startsWith("Gaadi ki speed pata nahi chal rahi"))
        assertTrue(said, said.contains("Car adapter connect karo ya location allow karo"))
        assertTrue("nothing was done", hands.acts.isEmpty())
    }

    @Test fun aGpsFixFromBeforeTheBasementIsNoSpeed() {
        allowLocation(true)
        assertTrue(parkedOnlyChosen())
        gpsFix(0f, agoMs = 30_000)                            // the last fix was half a minute ago, before driving underground
        assertEquals(SpeedSource.NONE, host.speedSource)
        assertTrue(askOnWhatsApp().startsWith("Gaadi ki speed pata nahi chal rahi"))
    }

    @Test fun aRealAdapterWinsOverTheGpsAndTheDemoSimulatorLosesToIt() {
        allowLocation(true)
        assertTrue(parkedOnlyChosen())
        gpsFix(0f)
        vehicle = VehicleUiState(VehicleSample(MonotonicClock(), speedKmh = 35.0), Link.Connected)
        assertEquals(SpeedSource.CAR, host.speedSource)
        // the phone demo's simulator says 60 km/h while the phone lies still on a desk: the GPS is the truth
        vehicle = VehicleUiState(VehicleSample(MonotonicClock(), speedKmh = 60.0), Link.Simulated)
        assertEquals(SpeedSource.GPS, host.speedSource)
        assertEquals(0.0, host.speedKmh!!, 0.0)
    }

    @Test fun theGpsIsHeldOnlyWhileParkedOnlyIsChosen() {
        assertTrue(Settings(screenControl = true, screenWhileMoving = false).screenSpeedGpsWanted())
        assertFalse("moving allowed: the speed is never read", Settings(screenControl = true, screenWhileMoving = true).screenSpeedGpsWanted())
        assertFalse("screen control off", Settings(screenControl = false, screenWhileMoving = false).screenSpeedGpsWanted())
    }

    private companion object {
        const val HOLDER = "screen-speed"
        const val WAIT_MS = 5_000L
        const val POLL_MS = 5L
    }
}
