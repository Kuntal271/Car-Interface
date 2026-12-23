package dev.kuntal.cockpit.monkey

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.os.SystemClock
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * qa-monkey 14, taken from MonkeyRound3Test (team qa-monkey, 6e3c6ac) with its helpers: "Louder with speed" must not leave the
 * music louder after Cockpit is restarted on the motorway. A Robolectric process death keeps the JVM's statics, so the true restart
 * (a new process) is in data/LouderWithSpeedTest, over the kept memory.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LouderRestartTest : DailyBase() {
    private val gps get() = shadowOf(app.getSystemService(LocationManager::class.java))
    private val am get() = app.getSystemService(AudioManager::class.java)
    private val level get() = am.getStreamVolume(AudioManager.STREAM_MUSIC)

    private fun fix(kmh: Float) = gps.simulateLocation(
        Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 12.97; longitude = 77.6; accuracy = 5f; speed = kmh / 3.6f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        },
    )

    /** Drives at [kmh] until the music is at [want], or the time is up. */
    private fun HomeDriver.driveUntil(kmh: Float, want: (Int) -> Boolean): Boolean = waitReal(DRIVE_MS) { fix(kmh); settle(100); want(level) }

    @Test fun parkedTheMusicIsTheDriversLevelAlsoWhenCockpitWasRestartedOnTheMotorway() = motorwayAndBack { it.m.processDeath() }

    /** The same drive without the restart: the control, so the test above is red for the restart and nothing else. */
    @Test fun parkedTheMusicIsTheDriversLevelAfterTheMotorway() = motorwayAndBack { }

    private fun motorwayAndBack(there: (HomeDriver) -> Unit) {
        settings { Settings.fromMap(mapOf("alerts" to "false"), carData = false).copy(speedVolume = SpeedVolume.High) }
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        gps.setLocationEnabled(true); gps.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, DRIVERS, 0)
        val d = drive("Home")
        d.driveUntil(0f) { false }.let { assertEquals("parked at the start", DRIVERS, level) }
        assertTrue("louder at 120 km/h: $level", d.driveUntil(120f) { it > DRIVERS + 1 })
        there(d)
        d.driveUntil(120f) { false }
        d.driveUntil(0f) { it == DRIVERS }
        assertEquals("parked again", DRIVERS, level)
    }

    private companion object {
        const val DRIVERS = 5
        const val DRIVE_MS = 9_000L
    }
}
