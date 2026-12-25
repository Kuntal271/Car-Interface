package dev.kuntal.cockpit.perf

import androidx.activity.ComponentActivity
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On a cold start the meter begins before the window is attached: the screen's refresh rate must be known all the same (Settings > About). */
@RunWith(RobolectricTestRunner::class)
class FrameMeterStartTest {
    @After fun clear() = Smoothness.clearForTest()

    @Test @Config(sdk = [30]) fun theRefreshRateIsReadBeforeTheWindowIsAttached() = started()
    @Test @Config(sdk = [33]) fun andOnTheOwnersPhone() = started()

    private fun started() {
        Smoothness.clearForTest()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val meter = FrameMeter(c.get().window, log = false)
        meter.start()
        assertTrue("refresh ${Smoothness.refreshHz}", Smoothness.refreshHz > 0f)
        meter.release()
    }
}
