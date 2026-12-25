package dev.kuntal.cockpit.settings

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ReadyAccess
import dev.kuntal.cockpit.data.ReadyItem
import dev.kuntal.cockpit.data.ReadyRows
import dev.kuntal.cockpit.data.ReadyState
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

/** A question closed with back or a tap beside it is no refusal: Android asks again, so Cockpit does too. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class PermissionAnswerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val a by lazy { Robolectric.buildActivity(ComponentActivity::class.java).setup().get() }
    private val mic = Manifest.permission.RECORD_AUDIO

    @Before fun clean() { app.getSharedPreferences("ready", 0).edit().clear().commit() }

    private fun asked(tookMs: Long, cancelled: Boolean = false): Boolean {
        ReadyAccess.markAsked(a, listOf(mic))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(tookMs))
        return ReadyAccess.answered(a, cancelled)
    }

    @Test fun whatTheNoMeans() {
        assertTrue("closed, never refused before", ReadyRows.closedUnanswered(before = false, after = false, tookMs = 2_000))
        assertFalse("the first no", ReadyRows.closedUnanswered(before = false, after = true, tookMs = 2_000))
        assertFalse("the second no", ReadyRows.closedUnanswered(before = true, after = false, tookMs = 2_000))
        assertFalse("refused on an earlier day: no at once", ReadyRows.closedUnanswered(before = false, after = false, tookMs = 80))
    }

    @Test fun closedWithoutAnAnswerItIsAskedAgain() {
        assertTrue(asked(tookMs = 2_000))
        assertFalse("Android still asks", ReadyAccess.refused(a, mic))
        assertEquals(ReadyState.Missing, ReadyAccess.states(a, null)[ReadyItem.Mic])
    }

    @Test fun aNoWithNoQuestionOnTheScreenIsForGood() {
        assertFalse(asked(tookMs = 80))
        assertTrue(ReadyAccess.refused(a, mic))
    }

    @Test fun aQuestionAndroidDroppedIsNoAnswer() {
        assertFalse("nothing to tell the driver", asked(tookMs = 2_000, cancelled = true))
        assertFalse(ReadyAccess.refused(a, mic))
    }

    /** A double tap: Android drops the second question at once, and the first one's answer is still to come. */
    @Test fun aSecondTapDoesNotHideTheAnswerToTheFirst() {
        shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(mic, true)      // refused once before
        asked(tookMs = 0, cancelled = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2_000))
        shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(mic, false)     // and now for good
        assertFalse(ReadyAccess.answered(a, cancelled = false))
        assertTrue(ReadyAccess.refused(a, mic))
    }

    /** The first question ever, on a slow unit: until it shows, a tap neither asks twice nor reads as refused for good. */
    @Test fun aQuestionOnItsWayIsNoRefusal() {
        assertTrue(ReadyAccess.markAsked(a, listOf(mic)))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        assertFalse(ReadyAccess.refused(a, mic))
        assertEquals(ReadyState.Missing, ReadyAccess.states(a, null)[ReadyItem.Mic])
        assertFalse("Android would drop the second question", ReadyAccess.markAsked(a, listOf(mic)))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        assertTrue("its answer got lost: the button works again", ReadyAccess.markAsked(a, listOf(mic)))
    }

    @Test fun allowedOnceAndTakenBackByAndroidItIsAskedAgain() {
        ReadyAccess.markAsked(a, listOf(mic)); shadowOf(app).grantPermissions(mic); ReadyAccess.answered(a, cancelled = false)
        shadowOf(app).denyPermissions(mic)
        assertFalse(ReadyAccess.refused(a, mic))
    }

    @Test fun homesLineReadsTheSameFromTheTwoItIsAbout() {
        val fine = Manifest.permission.ACCESS_FINE_LOCATION
        val coarse = Manifest.permission.ACCESS_COARSE_LOCATION
        fun line() {
            val two = ReadyAccess.essentials(a)
            assertEquals(setOf(ReadyItem.Mic, ReadyItem.Location), two.keys)
            assertEquals(ReadyRows.homeLine(ReadyRows.all(ReadyAccess.states(a, null))), ReadyRows.homeLine(ReadyRows.all(two)))
        }
        line()
        ReadyAccess.markAsked(a, listOf(mic, fine)); ReadyAccess.answered(a, cancelled = false); line()      // refused for good
        shadowOf(app).grantPermissions(coarse); line()                                       // approximate
        shadowOf(app).grantPermissions(mic, fine); line()
        shadowOf(app.getSystemService(android.location.LocationManager::class.java)).setLocationEnabled(false); line()
        assertEquals("the unit's own switch is off", "Location to set up", ReadyRows.homeLine(ReadyRows.all(ReadyAccess.essentials(a))))
    }
}
