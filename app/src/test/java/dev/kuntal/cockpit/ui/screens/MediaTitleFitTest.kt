package dev.kuntal.cockpit.ui.screens

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Night M3: the Media card's song title fits its 292 px line in every look's display face, measured in the bundled fonts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaTitleFitTest {
    private val tm = TextMeasurer(createFontFamilyResolver(ApplicationProvider.getApplicationContext()), Density(1f, 1f), LayoutDirection.Ltr)
    private val faces = ThemeChoices.all.map { it.name to (it.palette.skin?.font ?: CockpitFonts.Condensed) }
    private val titles = listOf(
        "Brahmastra", "Raataan Lambiyan", "Ae Dil Hai Mushkil", "Kesariya",
        "Episode 214: The long road from Mumbai to Goa, and what the ghats teach about patience",
    )

    @Test fun noWordIsSplitAndOnlyTheLongEpisodeKeepsAnEllipsis() {
        val bad = faces.flatMap { (look, face) ->
            titles.mapNotNull { t ->
                val s = MediaTitle.pick(tm, t, face, MediaTitle.WIDTH)
                val st = MediaTitle.style(s, face)
                val wordCut = t.split(' ').any { tm.measure(it, st, softWrap = false, maxLines = 1).size.width > MediaTitle.WIDTH }
                val cut = tm.measure(t, st, maxLines = s.lines, constraints = Constraints(maxWidth = MediaTitle.WIDTH)).hasVisualOverflow
                "$look: '$t' at ${s.sp} sp".takeIf { wordCut || (cut && !t.startsWith("Episode")) }
            }
        }
        assertTrue("split or cut on Media: $bad", bad.isEmpty())
    }

    @Test fun theLastStepStaysInsideTheSlot() {
        val last = MediaTitle.SIZES.last()
        assertTrue(last.line * last.lines <= 122)
        assertTrue(MediaTitle.SIZES.all { it.line * it.lines <= 122 })
    }

    @Test fun aShortTitleKeepsTheBigSize() =
        faces.forEach { (look, face) -> assertTrue(look, MediaTitle.pick(tm, "Tum Hi Ho", face, MediaTitle.WIDTH).sp == 64) }

    @Test fun theMeasureIsReal() {      // at the old fixed 64 sp some face splits "Brahmastra", or the first test proves nothing
        val old = MediaTitle.SIZES.first()
        assertFalse(faces.all { (_, face) -> tm.measure("Brahmastra", MediaTitle.style(old, face), softWrap = false).size.width <= MediaTitle.WIDTH })
    }
}
