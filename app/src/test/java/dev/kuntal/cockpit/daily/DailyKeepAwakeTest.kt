package dev.kuntal.cockpit.daily

import android.view.View
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** S2, S3, S5 through the real app: our map guiding keeps the screen on; parked with nothing on, the phone's own timeout decides. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyKeepAwakeTest : DriveWeekRig() {
    private fun HomeDriver.kept(): Boolean {
        fun any(v: View): Boolean = v.keepScreenOn || (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).any { any(g.getChildAt(it)) } } == true
        return any(m.activity.window.decorView)
    }

    @Test fun guidingKeepsTheScreenOn() {
        lite(); gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f)
        assertTrue("on while our map guides", d.waitReal(KEEP_WAIT_MS) { fix(40f); d.kept() })
    }

    @Test fun parkedWithNothingOnLeavesItToThePhone() {
        lite()
        val d = drive("Home")
        d.waitReal(KEEP_WAIT_MS) { false }
        assertFalse("nothing keeps it on", d.kept())
    }

    private companion object { const val KEEP_WAIT_MS = 7_000L }
}
