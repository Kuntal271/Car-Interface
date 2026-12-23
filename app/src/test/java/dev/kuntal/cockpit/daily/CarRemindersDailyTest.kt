package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.Context
import dev.kuntal.cockpit.CarWatch
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Backlog 7 through the real MainActivity: Lite told it is over its limit from the GPS alone, and the full app's simulator drive,
 * however fast, never reminding anyone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CarRemindersDailyTest : DriveWeekRig() {
    @Before fun clean() = cleanRecords()

    /** What reached the driver: Meg's words (on her panel) or the car-alert notification when no screen hosts her. */
    private fun told(d: HomeDriver): List<String> {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notes = shadowOf(nm).allNotifications.map { it.extras.getCharSequence("android.text").toString() }
        val meg = (dev.kuntal.cockpit.voice.android.Meg.current()?.ui?.value as? MegUi.Speaking)?.says
        return notes + listOfNotNull(meg) + d.texts()
    }

    @Test fun liteOverTheLimitByTheGpsIsTold() {
        settings { Settings.fromMap(mapOf("speedReminder" to "100"), carData = false) }
        gpsOn()
        val d = drive("Home")
        d.settle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS)
        repeat(4) { fix(60f); d.settle(1_000) }
        repeat(12) { fix(110f); d.settle(1_000) }
        val over = told(d).filter { it.startsWith("You're over") }
        assertTrue("told: ${told(d)}", over.isNotEmpty())
        assertEquals("in its own words", "You're over 100.", over.first())
    }

    @Test fun theSimulatorsDriveNeverReminds() {
        settings { it.copy(source = SourceKind.Simulator, speedReminderKmh = 60, breakReminderH = 2, demoData = false, megRoutines = false) }
        val d = drive("Home")
        repeat(60) { d.settle(1_000) }
        assertEquals(emptyList<String>(), told(d).filter { it.startsWith("You're over") || "of driving" in it })
    }
}
