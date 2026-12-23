package dev.kuntal.cockpit.settings

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.kuntal.cockpit.data.CopyMerge
import dev.kuntal.cockpit.data.DriveReminders
import dev.kuntal.cockpit.data.DrivingChoices
import dev.kuntal.cockpit.data.DrivingRow
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.DrivingPage
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** The speed reminder takes the limit the driver says: every 10 km/h from 40 to 140, every 5 mph from 25 to 85. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
open class SpeedLimitsTest {
    @Test fun everyTenFrom40To140KmhAndEveryFiveFrom25To85MphIsALimit() {
        assertEquals((40..140 step 10).toList(), DrivingChoices.speedLimits(SpeedUnit.KMH))
        for (k in listOf(90, 110, 40, 140)) assertEquals("$k", k, Settings(speedReminderKmh = k).sanitized().speedReminderKmh)
        for (mph in 25..85 step 5) {
            val kmh = DrivingChoices.mphToKmh(mph)
            assertEquals("$mph mph is kept", kmh, Settings(speedReminderKmh = kmh).sanitized().speedReminderKmh)
            assertEquals("and reads back as $mph mph", "$mph", DrivingChoices.speedLabel(kmh, SpeedUnit.MPH))
        }
        assertEquals(DrivingChoices.speedLimits(SpeedUnit.MPH), (25..85 step 5).map { DrivingChoices.mphToKmh(it) })
    }

    @Test fun aValueOutsideGoesToOffInAFileADamagedOneAndACopy() {
        for (bad in listOf("95", "35", "150", "999", "-10", "x", "")) {
            assertEquals("file \"$bad\"", DrivingChoices.OFF, Settings.fromMap(mapOf("speedReminder" to bad)).speedReminderKmh)
        }
        assertEquals("an old file's chip value", 100, Settings.fromMap(mapOf("speedReminder" to "100")).speedReminderKmh)
        assertEquals(90, Settings.fromMap(Settings(speedReminderKmh = 90).toMap()).speedReminderKmh)
        assertEquals("a copy brings 90", 90, CopyMerge.settings(Settings(), Settings(speedReminderKmh = 90).toMap()).speedReminderKmh)
        assertEquals("a copy's 95 is Off", DrivingChoices.OFF, CopyMerge.settings(Settings(), mapOf("speedReminder" to "95")).speedReminderKmh)
    }

    @Test fun aLimitThatIsNotAChipTakesTheNearestChipsPlace() {
        assertEquals(listOf(0, 60, 90, 100, 120), DrivingChoices.speedChips(SpeedUnit.KMH, 90))
        assertEquals(listOf(0, 60, 80, 110, 120), DrivingChoices.speedChips(SpeedUnit.KMH, 110))
        assertEquals("a chip stays as it is", DrivingChoices.speedChoices(SpeedUnit.KMH), DrivingChoices.speedChips(SpeedUnit.KMH, 80))
        assertEquals("Off stays first", 0, DrivingChoices.speedChips(SpeedUnit.KMH, 140).first())
        assertEquals(listOf("Off", "40", "50", "55", "75"),
            DrivingChoices.speedChips(SpeedUnit.MPH, DrivingChoices.mphToKmh(55)).map { DrivingChoices.speedLabel(it, SpeedUnit.MPH) })
    }

    @Test fun theReminderSaysTheLimitSet() {
        val r = DriveReminders()
        val said = (1..10).mapNotNull { r.tick(it * 1_000L, 95.0, 90, 0, false, SpeedUnit.KMH)?.says }
        assertEquals(listOf("You're over 90."), said)
    }

    /** The page with 90 set: 90 is the chosen chip in the row, which still fits; Off is one tap. */
    @Test fun thePageShowsTheLimitSaidInItsRowAndOffIsOneTap() {
        ComposeMain.unstick()
        var s = Settings(speedReminderKmh = 90)
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        a.setContent { DesignCanvas { DrivingPage(s, { change -> s = change(s) }, DrivingRow.entries.toSet()) } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        val nodes = textNodes(a.window.decorView)
        val row = nodes.first { it.first == "Speed reminder" }.second.boundsInRoot.center.y
        val words = setOf("Speed reminder", "Said once, above this")                    // the row's title and help line
        val chips = nodes.filter { Math.abs(it.second.boundsInRoot.center.y - row) < ROW_HALF && it.first !in words }
        assertEquals("the row's chips", listOf("Off", "60", "90", "100", "120"), chips.sortedBy { it.second.boundsInRoot.left }.map { it.first })
        assertTrue("fits: ${chips.maxOf { it.second.boundsInRoot.right }} of ${a.window.decorView.width}",
            chips.all { it.second.boundsInRoot.right <= a.window.decorView.width })
        val off = chips.first { it.first == "Off" }.second.boundsInRoot
        a.window.decorView.let { v ->
            val t = android.os.SystemClock.uptimeMillis()
            v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, off.center.x, off.center.y, 0))
            v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_UP, off.center.x, off.center.y, 0))
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertEquals("Off is one tap", DrivingChoices.OFF, s.speedReminderKmh)
    }

    private companion object {
        const val ROW_HALF = 30f
    }
}

/** The same page on the S24's window. */
@Config(sdk = [30], qualifiers = "w780dp-h360dp-land-xxhdpi")
class SpeedLimitsPhoneTest : SpeedLimitsTest()
