package dev.kuntal.cockpit.source

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.kuntal.cockpit.ui.screens.MapInks
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.ui.theme.contrast
import dev.kuntal.cockpit.ui.theme.night
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Night review M1, M4: the car on the real map is our own arrow, readable against its edge in every look, day and night. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarMarkerTest {
    @Test fun theArrowStandsOffItsEdgeInEveryLook() = Themes.all.flatMap { listOf(it.name to it.palette, "${it.name} night" to it.palette.night()) }.forEach { (n, p) ->
        val dark = MapInks.darkMap(p, n.endsWith("night"))
        val ink = MapInks.of(p, !dark)
        assertTrue("$n: arrow on edge ${contrast(ink.car, ink.carEdge)}:1", contrast(ink.car, ink.carEdge) >= 3f)
    }

    @Test fun theBitmapHasTheArrowInTheCarColourAndTheEdgeAndARing() {
        val car = Color(0xFFF2602E); val edge = Color(0xFF0F0F0E)
        val b = CarMarker.bitmap(car.toArgb(), edge.toArgb(), 2f)
        assertEquals(112, b.width)
        val mid = b.width / 2
        assertEquals("the arrow's body is the car colour", car.toArgb(), b.getPixel(mid, mid - 10))
        assertTrue("a soft ring at the rim", android.graphics.Color.alpha(b.getPixel(mid, 3)) in 1..200)
        assertEquals("nothing outside the ring", 0, android.graphics.Color.alpha(b.getPixel(0, 0)))
    }
}
