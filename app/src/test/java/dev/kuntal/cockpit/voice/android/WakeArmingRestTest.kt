package dev.kuntal.cockpit.voice.android

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.WakeDuty
import dev.kuntal.cockpit.data.RouteRunning
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * A phone put away after the drive: "Hey Meg" kept the microphone open and the recogniser running all night. With the screen off, no
 * charger and no drive she rests after ten minutes, and listens again by herself. In a car she never rests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class WakeArmingRestTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val wake = MegTurnTest.FakeWake()
    private var turn = false
    private val arming by lazy { WakeArming(Handler(Looper.getMainLooper()), wake, { false }, WakeDuty(app)) { !turn } }

    @Before fun pocket() { screen(false); charger(false); RouteRunning.on.value = false }
    @After fun end() { arming.stop(); RouteRunning.on.value = false; screen(true) }

    private fun screen(on: Boolean) {
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(on)
        if (on) app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        minutes(0)
    }
    private fun charger(on: Boolean) {
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, if (on) BatteryManager.BATTERY_PLUGGED_USB else 0))
        if (on) app.sendBroadcast(Intent(Intent.ACTION_POWER_CONNECTED))
        minutes(0)
    }
    private fun minutes(n: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(n))

    @Test fun putAwayTheMicrophoneClosesAfterTenMinutesAndStaysClosed() {
        arming.arm()
        minutes(9)
        assertTrue("a stop for petrol", wake.listening)
        minutes(2)
        assertFalse("put away", wake.listening)
        val starts = wake.starts
        arming.arm()                                      // an announcement ended: every turn's end arms her
        minutes(60)
        assertFalse(wake.listening)
        assertEquals("not even for a moment", starts, wake.starts)
        assertTrue("and nothing polls the phone", shadowOf(Looper.getMainLooper()).nextScheduledTaskTime.isZero)
        screen(true)
        assertTrue("the screen on: she listens", wake.listening)
    }

    @Test fun theChargerOrARouteWakesHer() {
        for (sign in listOf<() -> Unit>({ charger(true) }, { RouteRunning.on.value = true; minutes(0) })) {
            pocket(); arming.arm(); minutes(11)
            assertFalse(wake.listening)
            sign()
            assertTrue(wake.listening)
            arming.stop()
        }
    }

    @Test fun neverWithTheScreenOnTheChargerInOrARoute() {
        for (sign in listOf<() -> Unit>({ screen(true) }, { charger(true) }, { RouteRunning.on.value = true })) {
            pocket(); sign(); arming.arm(); minutes(120)
            assertTrue(wake.listening)
            arming.stop()
        }
    }

    @Test fun aTurnGoingOnAsTheScreenComesOnIsNotCutInto() {
        arming.arm(); minutes(11)
        val starts = wake.starts
        turn = true
        screen(true)
        assertEquals("her turn has the microphone", starts, wake.starts)
        turn = false
        arming.arm()
        assertTrue(wake.listening)
    }

    /** The notice stays up while she rests, and says so. */
    @Test fun theNoticeSaysWhichItIs() {
        val service = Robolectric.buildService(MegService::class.java).create().startCommand(0, 1)
        fun title() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.lastOrNull()?.extras?.getCharSequence("android.title")?.toString()
            ?: shadowOf(service.get()).lastForegroundNotification?.extras?.getCharSequence("android.title")?.toString()
        MegService.resting(app, true)
        assertEquals("Meg is resting", title())
        MegService.resting(app, false)
        assertEquals("Meg is ready", title())
        service.destroy()
        val left = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.size
        MegService.resting(app, true)
        assertEquals("nothing is posted with no service up", left, shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.size)
    }
}
