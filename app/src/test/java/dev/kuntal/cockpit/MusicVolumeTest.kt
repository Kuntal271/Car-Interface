package dev.kuntal.cockpit

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.State
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.DrivingChoices
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.SpeedVolume
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.vehicle.MonotonicClock
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration

/**
 * Backlog 8 end to end on Android: the app's loop ([MusicVolumeByDriving]) reads the car's speed (a connected adapter here) and
 * moves the unit's real music volume (AudioManager), and start-up volume lowers it once per cold start. Device-only: how the
 * steps sound on the unit's amplifier, and the GPS speed on the S24.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@LooperMode(LooperMode.Mode.PAUSED)
class MusicVolumeTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val am = ctx.getSystemService(AudioManager::class.java)
    private var host: ActivityController<ComponentActivity>? = null
    private var kmh: Double? = 95.0

    /** The live state as the adapter gives it: connected, the speed read just now. */
    private val live = object : State<VehicleUiState> {
        override val value get() = VehicleUiState(VehicleSample(MonotonicClock(), speedKmh = kmh), Link.Connected, sourceKey = "adapter")
    }

    private fun run(setting: SpeedVolume, start: Int = DrivingChoices.LEAVE_IT) {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        host = c
        val vol = SystemVolume(am, frozen = false)
        c.get().setContent { MusicVolumeByDriving(ctx, vol, live, LocationFeed.of(ctx), setting, start, tickMs = TICK_MS) }
        idle(1)
    }

    private fun idle(secs: Long) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        // Compose's delay counts real time and the rule's clock is Android's: both move, a second of the drive in a few real ms
        repeat(secs.toInt()) { Thread.sleep(TICK_MS * 3); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)) }
    }

    private val level get() = am.getStreamVolume(AudioManager.STREAM_MUSIC)

    private companion object { const val TICK_MS = 10L }

    @After fun tearDown() { host?.let { runCatching { it.pause().stop().destroy() } }; host = null }

    @Test fun `on Low at 95 the music is two steps of 15 louder, and back exactly at the light`() {
        StartVolumeOnce.done = true
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0)
        kmh = 0.0                                       // set off: a start already at speed takes the level as the driver's own
        run(SpeedVolume.Low)
        idle(3)
        kmh = 95.0
        idle(10)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        assertEquals(6 + Math.round(2 * max / 15.0).toInt().coerceAtLeast(1), level)
        kmh = 0.0
        idle(10)
        assertEquals(6, level)
    }

    @Test fun `off changes nothing at any speed`() {
        StartVolumeOnce.done = true
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0)
        run(SpeedVolume.Off)
        idle(10)
        assertEquals(6, level)
    }

    @Test fun `no speed reading changes nothing`() {
        StartVolumeOnce.done = true
        kmh = null
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0)
        run(SpeedVolume.High)
        idle(10)
        assertEquals(6, level)
    }

    @Test fun `start-up volume lowers once per cold start and never raises`() {
        StartVolumeOnce.done = false
        kmh = 0.0
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
        run(SpeedVolume.Off, start = 12)
        assertEquals(Math.round(12 * max / 30.0).toInt(), level)
        tearDown()
        am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
        run(SpeedVolume.Off, start = 12)                     // the activity again, same process: not lowered a second time
        assertEquals(max, level)
    }
}
