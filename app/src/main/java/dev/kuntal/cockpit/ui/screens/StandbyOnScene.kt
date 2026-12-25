package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.ui.components.ScenePicture
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.shell.DATE_FORMAT
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.HomeScene
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import java.time.LocalDateTime

/** Standby in a look with a full-screen picture: the car stands in its world, and the time is small at the foot of it, like a caption. */
@Composable
internal fun SceneClock(scene: HomeScene, now: LocalDateTime, night: Boolean, colon: Boolean, modifier: Modifier = Modifier) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    ScenePicture(scene)
    Canvas(Modifier.fillMaxSize()) {
        if (night) drawRect(p.bg.copy(alpha = AT_NIGHT))
        val from = size.height * FOOT
        val dark = Brush.verticalGradient(listOf(Color.Transparent, p.bg.copy(alpha = .82f), p.bg.copy(alpha = .94f)), from, size.height)
        drawRect(dark, Offset(0f, from), Size(size.width, size.height - from))
    }
    val face = if (night) p.dim else p.text
    val time = Fmt.clock(now.hour, now.minute, LocalSettings.current.clock)
    Box(modifier.fillMaxSize()) {
        Txt(DATE_FORMAT.format(now), 26, 30, face, Modifier.at(94, 418))
        Row(Modifier.at(88, 444)) {
            Digits(time.substringBefore(':'), face)
            Digits(":", face.copy(alpha = if (colon) 1f else .25f), Modifier.padding(horizontal = 5.dp).offset(y = (-10).dp))
            Digits(time.substringAfter(':'), face)
        }
    }
}

@Composable
private fun Digits(text: String, color: Color, modifier: Modifier = Modifier) =
    Txt(text, 132, 140, color, modifier, CockpitFonts.Condensed, FontWeight.Bold)

private const val AT_NIGHT = .3f
private const val FOOT = .42f
