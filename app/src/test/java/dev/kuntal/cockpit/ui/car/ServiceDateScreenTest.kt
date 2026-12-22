package dev.kuntal.cockpit.ui.car

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.data.ServiceDue
import dev.kuntal.cockpit.data.ServiceRecord
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.ServiceScreen
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/** Item 2, by touch: tap an item, step its date back, save; the date can never go past today, and the row shows it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class ServiceDateScreenTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)

    private fun nodes(root: View): List<SemanticsNode> {
        fun find(v: View): ViewRootForTest? = (v as? ViewRootForTest)
            ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(root)?.semanticsOwner?.getAllSemanticsNodes(mergingEnabled = false).orEmpty()
    }
    private fun texts(root: View) = nodes(root).flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

    private fun tapAt(root: View, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
        idle()
        layout(root)
    }
    /** A layout pass now: under the paused looper the new composition is measured only at the next traversal. */
    private fun layout(root: View) {
        root.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, root.width, root.height); idle()
    }
    private val DAY = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.US)

    @Test fun `oil change dated a month back by touch, and the day after today cannot be reached`() {
        ComposeMain.unstick()
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val log = mutableListOf<ServiceRecord>()
        var saved: Pair<String, LocalDate>? = null
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent {
            DesignCanvas {
                ServiceScreen({ ServiceDue.rows(log, null, emptyList(), System.currentTimeMillis(), zone) }, {}, { item, d -> saved = item to d })
            }
        }
        idle()
        val root = c.get().window.decorView
        assertTrue(texts(root).toString(), "Never recorded · every 10,000 km or 12 months" in texts(root))
        // design coordinates (1280 x 800 at 1:1): ServiceScreen lifts the panel 132 px, the rows start at 286, 72 apart
        tapAt(root, 692f, 286f - 132 + 34)                                       // the oil change row: opens its date
        assertTrue(texts(root).toString(), "Oil change · done on" in texts(root))
        assertTrue("today is the latest day", "Not later than today" in texts(root))
        tapAt(root, 620f + 64 + 14 + 170 + 14 + 32, 286f + 132 - 132 + 28)   // the day's +: greyed at today, nothing moves
        assertTrue(texts(root).toString(), today.format(DAY) in texts(root))
        tapAt(root, 620f + 32, 286f + 220 - 132 + 28)                             // the month's -
        assertTrue(texts(root).toString(), today.minusMonths(1).format(DAY) in texts(root))
        tapAt(root, 640f + 100, 286f + 352 - 132 + 32)                            // Save
        assertEquals(ServiceItems.OIL to today.minusMonths(1), saved)
        c.pause().stop().destroy()
    }
}
