package dev.kuntal.cockpit.ui.screens

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings > Maps (the page was "Offline maps"): the drive-times row's words fit with room at 15 % larger text, as design asks for the S24. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MapsPageTest {
    private val tm = TextMeasurer(createFontFamilyResolver(ApplicationProvider.getApplicationContext()), Density(1f, 1f), LayoutDirection.Ltr)
    private fun width(text: String, size: Int, weight: FontWeight) =
        tm.measure(text, TextStyle(fontFamily = CockpitFonts.Barlow, fontSize = (size * LARGER).sp, fontWeight = weight), softWrap = false, maxLines = 1).size.width

    @Test fun theNameIsMaps() = assertEquals("Maps", SettingsPage.Maps.label)

    @Test fun theRowFitsAtFifteenPercentLargerText() {
        assertTrue(width("Arrival times from your drives", 21, FontWeight.SemiBold) <= LINE_W)
        assertTrue(width("400 drives kept on this unit", 18, FontWeight.Medium) <= LINE_W)
        for (b in listOf("Forget", "Sure?")) assertTrue(b, width(b, 19, FontWeight.SemiBold) <= BUTTON_TEXT_W)
    }

    private companion object {
        const val LARGER = 1.15f
        const val LINE_W = 460            // the row's text width, left of the Forget button
        const val BUTTON_TEXT_W = 118 - 22 - 8 - 2 * 10      // the pill less its icon, the gap and some room
    }
}
