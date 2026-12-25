package dev.kuntal.cockpit.daily

import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** S22: typing a place, then Meg: the field lets go (the keyboard goes with it), so she is not hidden behind the keyboard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyMegOverKeyboardTest : DriveWeekRig() {
    @After fun quiet() = Meg.get(app).cancel()

    private fun HomeDriver.anyFocused(): Boolean {
        val root = generateSequence(listOf<android.view.View>(m.activity.window.decorView)) { vs ->
            vs.flatMap { v -> (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).map(g::getChildAt) }.orEmpty() }.ifEmpty { null }
        }.flatten().firstOrNull { it is RootForTest } as RootForTest
        fun any(n: SemanticsNode): Boolean = n.config.getOrNull(SemanticsProperties.Focused) == true || n.children.any(::any)
        return any(root.semanticsOwner.unmergedRootSemanticsNode)
    }

    @Test fun megTakesTheFocusAwayFromTheSearchField() {
        lite(); gpsOn()
        val d = drive("Split")
        fix(0f); d.settle(800)
        d.tap("Where to?")
        assertTrue("${d.texts()}", d.waitFor { d.has("Search a place or address") })
        d.tap("Search a place or address")
        assertTrue("typing: the field has the focus", d.waitFor { d.anyFocused() })
        Meg.get(app).begin(); d.settle(800)
        assertFalse("Meg is up: nothing keeps the keyboard", d.anyFocused())
    }
}
