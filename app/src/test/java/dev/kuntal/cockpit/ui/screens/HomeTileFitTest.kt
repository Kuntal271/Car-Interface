package dev.kuntal.cockpit.ui.screens

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeTiles
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

/** PM #21: every fixed title and subtitle on Home's big tiles fits the tile's text width, measured in the real fonts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeTileFitTest {
    private val tm = TextMeasurer(createFontFamilyResolver(ApplicationProvider.getApplicationContext()), Density(1f, 1f), LayoutDirection.Ltr)

    private fun width(text: String, style: androidx.compose.ui.text.TextStyle) =
        tm.measure(text, style, softWrap = false, maxLines = 1).size.width

    private fun fixed(): List<Shortcut> {
        val zone = ZoneId.of("UTC")
        return listOf(
            HomeContent.EMPTY.maps, HomeContent.EMPTY.radio, HomeContent.EMPTY.climate, HomeContent.RADIO_DEMO,
            HomeContent.EMPTY.tile(HomeTile.Service),
            HomeTiles.service(emptyList()),
            HomeTiles.service(listOf(ServiceLine(ServiceItems.OIL, DueState.Ok, 4000, 200))),
            HomeTiles.mileage(null),
            HomeTiles.mileage(dev.kuntal.cockpit.data.FuelStats(null, null, null, 0, 0.0, null, null, 1)),      // the first fill
            HomeTiles.lastTrip(null, 0, zone, SpeedUnit.KMH),
            HomeTiles.driveScore(emptyList(), 0, zone),
            HomeTiles.sideBySide(null, null), HomeTiles.sideBySide("Spotify", "Waze"), HomeTiles.sideBySide("Spotify", "Google Maps"),
        )
    }

    @Test fun everyFixedTileTextFits() {
        val bad = fixed().flatMap { t ->
            listOfNotNull(
                t.title.takeIf { width(it, HomeTileText.title) > HomeTileText.WIDTH },
                t.subtitle.takeIf { width(it, HomeTileText.subtitle) > HomeTileText.WIDTH },
            )
        }
        assertTrue("cut off on the tile: $bad", bad.isEmpty())
    }

    @Test fun theMeasureIsReal() {      // a long line must fail, or the test above proves nothing
        assertTrue(width("Scores come with each drive", HomeTileText.subtitle) > HomeTileText.WIDTH)
    }
}
