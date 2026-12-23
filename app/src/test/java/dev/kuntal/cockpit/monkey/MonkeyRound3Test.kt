package dev.kuntal.cockpit.monkey

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.os.SystemClock
import dev.kuntal.cockpit.CockpitCopyIo
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedVolume
import dev.kuntal.cockpit.data.TripRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor

/** The monkey's round 3 breaks: louder with speed, and the copy of everything (docs/teams/findings/monkey.md). Red until fixed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MonkeyRound3Test : DailyBase() {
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

    /**
     * Cockpit Lite, "Louder with speed" High, the driver's music at 5. On the motorway it rises. The screen is built again there (Android
     * killed Cockpit behind Maps). Parked, the music must be the driver's 5 again: the raised level was taken for the driver's own.
     */
    @Test fun parkedTheMusicIsTheDriversLevelAlsoWhenCockpitWasRestartedOnTheMotorway() = motorwayAndBack { it.m.processDeath() }

    /** The same drive without the restart: the control, so the test above is red for the restart and nothing else. */
    @Test fun parkedTheMusicIsTheDriversLevelAfterTheMotorway() = motorwayAndBack { }

    /**
     * Start-up volume 12 of 30, the driver's music at 5 of 15, raised on the motorway above the start-up level, and Cockpit starts afresh
     * there. "It only ever lowers: a quieter level is kept" (LouderWithSpeed.startLevel): parked, the driver's 5 must be back.
     */
    @Test fun parkedTheMusicIsTheDriversLevelAlsoWithAStartUpVolume() {
        settings { it.copy(startVolume = 12) }
        val once = Class.forName("dev.kuntal.cockpit.StartVolumeOnce")
        motorwayAndBack { d ->
            assertTrue("above the start-up level: $level", d.driveUntil(120f) { it > 6 })
            once.getDeclaredField("done").apply { isAccessible = true }.setBoolean(null, false)       // a new process
            Class.forName("dev.kuntal.cockpit.LouderOnce").getDeclaredField("rule").apply { isAccessible = true }.set(null, null)
            d.m.processDeath()
        }
    }

    private fun motorwayAndBack(there: (HomeDriver) -> Unit) {
        settings { Settings.fromMap(mapOf("alerts" to "false"), carData = false).copy(speedVolume = SpeedVolume.High, startVolume = it.startVolume) }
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

    private fun trip(start: Long, km: Double) = TripRecord(start, start, start + 600_000, km, 40.0, 80.0, null, null, emptyList(), emptyList())
    private fun copyOf(trips: List<TripRecord>): CopyFormat.Read.Ok {
        val text = CopyFormat.write("phone", mapOf("trips" to trips.map(FileTripStore::encode)))
        return CopyFormat.read(text.length.toLong()) { text } as CopyFormat.Read.Ok
    }

    /** The unit's history is full; a copy brings older trips. What she says was added must be there, and the unit's own must stay. */
    @Test fun aCopyBroughtIntoAFullHistoryAddsWhatItSaysAndKeepsTheUnitsOwn() {
        settings { it.copy(demoData = false) }
        val now = System.currentTimeMillis()
        val store = CockpitCore.get(app).trips
        val own = List(FULL) { trip(now - it * DAY / 4, 10.0 + it) }
        own.forEach(store::add)
        val phone = List(20) { trip(now - (100 + it) * DAY, 500.0 + it) }
        val added = CockpitCopyIo.bringIn(app, copyOf(phone))
        val ids = store.all().map { it.id }.toSet()
        assertEquals("the unit's own trips that went", 0, own.count { it.id !in ids })
        assertEquals("said to be added, and there", added.trips, phone.count { it.id in ids })
    }

    /** "Brought in twice it adds nothing the second time" (CopyMerge), also when the history is full. */
    @Test fun aCopyBroughtInTwiceIntoAFullHistoryAddsNothingTheSecondTime() {
        settings { it.copy(demoData = false) }
        val now = System.currentTimeMillis()
        List(FULL) { trip(now - it * DAY / 4, 10.0 + it) }.forEach(CockpitCore.get(app).trips::add)
        val copy = copyOf(List(20) { trip(now - (100 + it) * DAY, 500.0 + it) })
        CockpitCopyIo.bringIn(app, copy)
        assertEquals("the second time", 0, CockpitCopyIo.bringIn(app, copy).trips)
    }

    /** The stores write their files behind the screen; the copy is made from the files. A trip on screen must be in the copy. */
    @Test fun aCopySavedRightAfterADriveHoldsThatDrive() {
        settings { it.copy(demoData = false) }
        val core = CockpitCore.get(app)
        val writer = CockpitCore::class.java.getDeclaredField("writer").apply { isAccessible = true }.get(core) as Executor
        val busy = CountDownLatch(1)
        writer.execute { busy.await() }                   // a slow stick or flash: the write waits its turn
        val t = trip(System.currentTimeMillis() - 700_000, 33.3)
        try {
            core.trips.add(t)
            assertTrue("in the history on screen", core.trips.all().any { it.id == t.id })
            val text = CockpitCopyIo.make(app)
            assertTrue("the copy lacks the last drive", FileTripStore.encode(t) in text)
        } finally { busy.countDown() }
    }

    private companion object {
        const val DRIVERS = 5
        const val DRIVE_MS = 9_000L
        const val FULL = 200
        const val DAY = 86_400_000L
    }
}
