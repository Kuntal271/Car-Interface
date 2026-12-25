package dev.kuntal.cockpit.ui.components

import android.app.Application
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ui.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Night review L5: in seven world fonts the speed shuffled sideways, its digits being of unequal widths. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabularTest {
    private val ctx = ApplicationProvider.getApplicationContext<Application>()
    private val m = TextMeasurer(createFontFamilyResolver(ctx), Density(1f), LayoutDirection.Ltr)

    @Test fun everyWorldsFiguresAreOneWidth() {
        val fonts = Themes.all.mapNotNull { t -> t.palette.skin?.font?.let { t.name to it } }.distinctBy { it.second }
        assertTrue("some worlds have their own lettering", fonts.size > 3)
        var uneven = 0
        for ((name, f) in fonts) {
            val style = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 176.sp, fontFeatureSettings = Tabular.FEATURES)
            val w = Tabular.widths(style, m, Density(1f))
            if (w.max() - w.min() > 1f) uneven++
            val sizes = listOf("111", "188", "100", "47", "11").map { it to m.measure(Tabular.of(it, style, m, Density(1f)), style).size.width }
            val three = sizes.take(3).map { it.second }
            assertTrue("$name: 111, 188 and 100 as wide, $sizes", three.max() - three.min() <= 2)
            val two = sizes.drop(3).map { it.second }
            assertTrue("$name: 47 and 11 as wide, $sizes", two.max() - two.min() <= 2)
        }
        assertTrue("the test sees a font without tabular digits", uneven > 0)
    }

    @Test fun plainWordsAreLeftAlone() {
        val style = TextStyle(fontSize = 40.sp)
        assertEquals("km/h", Tabular.of("km/h", style, m, Density(1f)).text)
        assertTrue(Tabular.of("km/h", style, m, Density(1f)).spanStyles.isEmpty())
    }
}
