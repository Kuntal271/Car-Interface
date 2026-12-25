package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.R
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.SceneArt
import dev.kuntal.cockpit.ui.theme.SceneLayout
import dev.kuntal.cockpit.ui.theme.Skin
import dev.kuntal.cockpit.ui.theme.SkinArt
import dev.kuntal.cockpit.ui.theme.SkinShape
import dev.kuntal.cockpit.ui.theme.leaning
import dev.kuntal.cockpit.ui.theme.outlined
import dev.kuntal.cockpit.ui.theme.panel
import dev.kuntal.cockpit.ui.theme.stroke

/**
 * Night Post: ink, waxed cloth and washi paper by lamplight. Jade is data, marigold is what is selected or pressed, ember only ever a
 * warning (marigold sits too near the usual amber).
 */
internal val NightPostPalette = Palette(
    bg = Color(0xFF0B0D0C), s1 = Color(0xFF151D1B), s2 = Color(0xFF1F2A27), s3 = Color(0xFF2F3D39),
    text = Color(0xFFF3ECDA), dim = Color(0xFFB4B8A8),
    blue = Color(0xFF3FB59A), sky = Color(0xFFB9C9BE), cyan = Color(0xFF5FD9B9),
    accent = Color(0xFFF0A92B), onAccent = Color(0xFF1A1000),
    warn = Color(0xFFFF7143), onWarn = Color(0xFF1D0700),
    hair = Color(0x5C shl 24 or 0xEDE6D3), hairSoft = Color(0x24 shl 24 or 0xEDE6D3),
    fordMark = false,
    skin = Skin(
        "Night Post", InkShape, font = CockpitFonts.Ink, icons = R.raw.ink_icons,
        art = SkinArt(
            R.drawable.np_emblem,
            SkinArt.Figures(hero = R.drawable.np_isha_hero, wide = R.drawable.np_isha_full_lamp, standby = R.drawable.np_corvin_night),
            SkinArt.Boot(R.drawable.np_letter, R.drawable.np_letter_open), SkinArt.Gauge(R.drawable.np_dial, R.drawable.np_needle),
            SkinArt.Scenery(R.drawable.np_ridge, R.drawable.np_halftone),
            // the stoker, the lamp-wright, the cook, the map-maker, the signaller, the lookout
            badges = SkinArt.Badges(
                R.drawable.np_tomas, R.drawable.np_wren, R.drawable.np_bao, R.drawable.np_ilse, R.drawable.np_dev, R.drawable.np_petra,
            ),
            companion = SkinArt.Companion(
                R.drawable.np_pip_idle, R.drawable.np_pip_listen, R.drawable.np_pip_think, R.drawable.np_pip_talk, scale = 1.25f,
            ),
        ),
        // Isha leaps out of the mouth of the night, Pip on the end of her scarf
        scene = SceneArt(SceneLayout.Leap, R.drawable.np_back, R.drawable.np_fore),
    ),
)

/** Night Post: comic panels, leaning keys, brush strokes. */
internal object InkShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val (frame, page) = panel()
        return { drawPath(frame, p.hair); drawPath(page, fill) }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit = outlined(leaning(), fill, line, 2.dp.toPx())
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) = stroke(path, color, a, b, dry = lit)
    override fun CacheDrawScope.page(): Path = panel().second
}
