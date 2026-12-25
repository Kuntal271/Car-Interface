package dev.kuntal.cockpit.voice.android

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.data.CallPhase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** How often the phone is asked what it does: every look is two calls into the system on the main thread, all drive long. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class CallDeskFollowTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private var looks = 0
    private var phase = CallPhase.None
    private var front = true
    private var clock = 0L

    @Before fun fresh() { CallDesk.resetForTest(); ShadowSettings.setCanDrawOverlays(true) }
    @After fun over() { CallDesk.resetForTest(); ShadowSettings.setCanDrawOverlays(false) }

    private fun TestScope.follow() {
        backgroundScope.launch {
            CallDesk.follow(app, phone = {
                ShadowSystemClock.advanceBy(Duration.ofMillis(testScheduler.currentTime - clock)); clock = testScheduler.currentTime      // one clock
                looks++; phase
            }) { front }
        }
        runCurrent()
    }

    private fun TestScope.looksIn(ms: Long): Int { looks = 0; advanceTimeBy(ms); runCurrent(); return looks }

    @Test fun hiddenForLongThePhoneIsAskedEveryFiveSecondsNotEverySecond() = runTest {
        follow()
        assertEquals("on the screen, once a second", 10, looksIn(10_000))
        front = false
        looksIn(10_000)
        assertTrue("behind Maps, one in five seconds: ${looksIn(60_000)}", looksIn(60_000) <= 12)
        front = true
        CallDesk.lookNow()
        assertEquals("back on the screen: at once", 1, looksIn(0))
        assertEquals("and once a second again", 5, looksIn(5_000))
    }

    /** The ringing screen itself hides Cockpit: the slower look must not miss that Cockpit was in front as it rang. */
    @Test fun aCallThatHidesCockpitStillBringsItBackOnceAnswered() = runTest {
        follow(); looksIn(5_000)
        front = false; advanceTimeBy(2_500); phase = CallPhase.Ringing             // hidden, and still "in front as it rang"
        looksIn(8_000)
        assertEquals("the ringing screen is left alone", null, shadowOf(app).nextStartedActivity)
        phase = CallPhase.Active
        looksIn(2_000)
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
    }
}
