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
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.FuelStats
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.FuelPanel
import dev.kuntal.cockpit.ui.theme.DesignCanvas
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
import java.time.ZoneId

/** The odometer in the fuel form, by touch: from the Canbox's reading with one tap, stored with the fill; lower is refused in words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class FuelOdometerScreenTest {
    private val zone = ZoneId.systemDefault()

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
        idle(); layout(root)
    }
    private fun layout(root: View) {
        root.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, root.width, root.height); idle()
    }

    /** Design coordinates: the odometer stepper's + (x 814 + 64 + 14 + 170 + 14, its centre), and Save. */
    private val plus = 814f + 64 + 14 + 170 + 14 + 32 to 512f + 28
    private val save = 748f to 744f

    private var savedLitres = mutableListOf<Double>()

    private fun form(startOdoKm: Int, saved: MutableList<Int?>, stores: Boolean = true): View {
        ComposeMain.unstick()
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val now = System.currentTimeMillis()
        val fills = listOf(FuelFill(1, now - 86_400_000L, 30.0, 3_200, 52_840))
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent {
            DesignCanvas {
                FuelPanel(fills, FuelStats.of(fills, emptyList(), now, zone), now, zone, demo = false,
                    onSave = { l, _, odo -> savedLitres += l; saved += odo; stores }, onDeleteLatest = {}, startOdoKm = startOdoKm)
            }
        }
        idle()
        return c.get().window.decorView
    }

    @Test fun `one tap takes the odometer to the Canbox's reading, and Save keeps it with the fill`() {
        val saved = mutableListOf<Int?>()
        val root = form(53_000, saved)
        assertTrue(texts(root).toString(), "Odometer" in texts(root))
        tapAt(root, plus.first, plus.second)
        assertTrue(texts(root).toString(), "53,000" in texts(root))
        tapAt(root, plus.first, plus.second)
        assertTrue("10 km a tap: ${texts(root)}", "53,010" in texts(root))
        tapAt(root, save.first, save.second)
        assertEquals(listOf<Int?>(53_010), saved)
    }

    @Test fun `lower than the last fill is refused in words and nothing is lost`() {
        val saved = mutableListOf<Int?>()
        val root = form(52_000, saved)
        tapAt(root, plus.first, plus.second)
        tapAt(root, save.first, save.second)
        assertEquals("not stored", emptyList<Int?>(), saved)
        assertTrue(texts(root).toString(), texts(root).any { "52,840 km" in it && "Delete last and log it again" in it })
        assertTrue("the form keeps its figures: ${texts(root)}", "52,000" in texts(root) && "30" in texts(root))
    }

    @Test fun `left out, the fill is saved as today`() {
        val saved = mutableListOf<Int?>()
        val root = form(53_000, saved)
        tapAt(root, save.first, save.second)
        assertEquals(listOf<Int?>(null), saved)
    }

    /** qa-monkey 27: refused by the app (the clock reads 1970), the fill keeps its odometer, and Save can be tapped again. */
    @Test fun `a fill-up the app refuses keeps what was typed`() {
        val asked = mutableListOf<Int?>()
        val root = form(53_000, asked, stores = false)
        tapAt(root, plus.first, plus.second)
        tapAt(root, save.first, save.second)
        assertEquals(listOf<Int?>(53_000), asked)
        assertTrue("the odometer is still there: ${texts(root)}", "53,000" in texts(root))
        tapAt(root, save.first, save.second)
        assertEquals("Save is not greyed out", listOf<Int?>(53_000, 53_000), asked)
    }

    /** Night review C7: bought by rupees. Paid leads, the litres follow at the last price ("about"), and the fill is saved so. */
    @Test fun `paid by rupees, the litres follow at the last price`() {
        val root = form(53_000, mutableListOf())
        tapAt(root, 814f + 32, 452f + 28)                                       // Paid's minus: 3,200 to 3,150
        assertTrue(texts(root).toString(), "Litres, about" in texts(root) && "29.5" in texts(root))
        tapAt(root, save.first, save.second)
        assertEquals(listOf(29.5), savedLitres)
    }

    private val now = System.currentTimeMillis()
    /** The same form over a log that changes under it; what it saved, as litres and rupees. */
    private fun live(fills: androidx.compose.runtime.MutableState<List<FuelFill>>, saved: MutableList<Pair<Double, Int>>): View {
        ComposeMain.unstick()
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent {
            DesignCanvas {
                FuelPanel(fills.value, FuelStats.of(fills.value, emptyList(), now, zone), now, zone, demo = false,
                    onSave = { l, rs, _ -> saved += l to rs; true }, onDeleteLatest = {})
            }
        }
        idle()
        return c.get().window.decorView
    }
    private val dear = FuelFill(2, now - 86_400_000L, 30.0, 3_600, null)              // 120 a litre
    private val cheap = FuelFill(1, now - 9 * 86_400_000L, 30.0, 3_000, null)         // 100 a litre
    private val litresPlus = 814f + 64 + 14 + 170 + 14 + 32 to 392f + 28

    @Test fun `the last fill deleted with the form open, Paid is for the litres the driver set`() {
        val fills = androidx.compose.runtime.mutableStateOf(listOf(dear, cheap))
        val saved = mutableListOf<Pair<Double, Int>>()
        val root = live(fills, saved)
        repeat(5) { tapAt(root, litresPlus.first, litresPlus.second) }
        assertTrue(texts(root).toString(), "35" in texts(root))
        fills.value = listOf(cheap); idle()
        tapAt(root, save.first, save.second)
        assertEquals(listOf(35.0 to 3_500), saved)
        assertTrue("stored: the form starts again: ${texts(root)}", "30" in texts(root) && "35" !in texts(root))
    }

    @Test fun `the rupees the driver set stay his when the price changes, and the litres follow`() {
        val fills = androidx.compose.runtime.mutableStateOf(listOf(dear, cheap))
        val saved = mutableListOf<Pair<Double, Int>>()
        val root = live(fills, saved)
        tapAt(root, 814f + 32, 452f + 28)                                       // Paid's minus: 3,600 to 3,550
        fills.value = listOf(cheap); idle()
        tapAt(root, save.first, save.second)
        assertEquals(listOf(35.5 to 3_550), saved)
    }
}
