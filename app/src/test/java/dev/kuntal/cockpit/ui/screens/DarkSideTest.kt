package dev.kuntal.cockpit.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The dark part of the standby moon covers what it does in the sky: all of a new moon, none of a full one, the left half at first quarter. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DarkSideTest {
    private val r = 100f
    private fun region(phase: Float) = android.graphics.Region().apply {
        setPath(darkSide(phase, Offset(r, r), r).asAndroidPath(), android.graphics.Region(0, 0, 200, 200))
    }

    private fun dark(phase: Float): Float {
        val reg = region(phase)
        val inside = (0 until 200).flatMap { x -> (0 until 200).map { x to it } }.filter { (x, y) -> (x - 99.5f) * (x - 99.5f) + (y - 99.5f) * (y - 99.5f) < 98 * 98 }
        return inside.count { (x, y) -> reg.contains(x, y) } / inside.size.toFloat()
    }

    @Test fun asMuchIsDarkAsInTheSky() {
        for ((phase, share) in listOf(0f to 1f, .125f to .854f, .25f to .5f, .375f to .146f, .5f to 0f, .625f to .146f, .75f to .5f, .999f to 1f)) {
            assertEquals("at $phase", share, dark(phase), .02f)
        }
    }

    @Test fun aGrowingMoonIsLitOnItsRightAndAShrinkingOneOnItsLeft() {
        region(.25f).let { assertTrue(it.contains(40, 100)); assertFalse(it.contains(160, 100)) }
        region(.75f).let { assertFalse(it.contains(40, 100)); assertTrue(it.contains(160, 100)) }
    }
}
