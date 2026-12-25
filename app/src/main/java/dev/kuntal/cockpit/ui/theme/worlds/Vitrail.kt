package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.R
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.SceneArt
import dev.kuntal.cockpit.ui.theme.SceneLayout
import dev.kuntal.cockpit.ui.theme.Skin
import dev.kuntal.cockpit.ui.theme.SkinArt
import dev.kuntal.cockpit.ui.theme.SkinShape
import kotlin.math.min
import kotlin.math.roundToInt

/** Vitrail: a leaded window by moonlight. Gold-rose glass is the one main colour, water glass is data, silver stain yellow only ever warns. */
internal val VitrailPalette = Palette(
    bg = Color(0xFF070912), s1 = Color(0xFF14172F), s2 = Color(0xFF1F2348), s3 = Color(0xFF313878),
    text = Color(0xFFF6F1E2), dim = Color(0xFFABB0D6),
    blue = Color(0xFF6F79DC), sky = Color(0xFFC6B4FF), cyan = Color(0xFF6FE3E1),
    accent = Color(0xFFFF8BA5), onAccent = Color(0xFF22060F),
    warn = Color(0xFFFFBE2E), onWarn = Color(0xFF1C1202),
    hair = Color(0x99 shl 24 or 0x5159B8), hairSoft = Color(0x4F shl 24 or 0x5159B8),
    fordMark = false,
    skin = Skin("Vitrail", PaneShape, font = CockpitFonts.Messiri, wide = true, icons = R.raw.vt_icons, art = VitrailArt, scene = VitrailScene),
)

private val VitrailArt get() = SkinArt(
    R.drawable.vt_emblem, SkinArt.Figures(R.drawable.vt_hero, R.drawable.vt_wide, R.drawable.vt_standby),
    SkinArt.Boot(R.drawable.vt_boot_a, R.drawable.vt_boot_b),
    SkinArt.Gauge(R.drawable.vt_dial, R.drawable.vt_needle, needleLen = 150f),
    SkinArt.Scenery(
        R.drawable.vt_scene, R.drawable.vt_tone, R.drawable.vt_corner, R.drawable.vt_border,
    ),
    SkinArt.Badges(
        R.drawable.vt_heat, R.drawable.vt_battery, R.drawable.vt_fuel,
        R.drawable.vt_route, R.drawable.vt_phone, R.drawable.vt_camera,
    ),
    SkinArt.Companion(R.drawable.vt_meg_idle, R.drawable.vt_meg_listen, R.drawable.vt_meg_think, R.drawable.vt_meg_talk),
)

private val VitrailScene get() = SceneArt(SceneLayout.Halo, R.drawable.vt_back, R.drawable.vt_fore)

/** Vitrail: panes of glass in lead. Two corners are ground soft and two tight, one streak runs through each pane, and bars are small leaning panes. */
internal object PaneShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit =
        pane(fill, p.hair, lerp(fill, p.s2, .5f), 26.dp.toPx(), 14.dp.toPx(), 4.dp.toPx(), foot = true)

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val main = fill == p.accent
        val halo = if (line != Color.Transparent) line else if (main) Color.Transparent else p.hair.copy(alpha = p.hair.alpha * .5f)
        return pane(fill, halo, lerp(fill, Color.White, if (main) .25f else .06f), 16.dp.toPx(), 10.dp.toPx(), 3.dp.toPx(), foot = false)
    }

    /** From the outside in: the light on the lead, the glass, the lead, and the streak where the sheet was pulled. */
    private fun CacheDrawScope.pane(fill: Color, halo: Color, streak: Color, soft: Float, tight: Float, lead: Float, foot: Boolean): DrawScope.() -> Unit {
        val w = size.width; val h = size.height; val glass = cut(soft, tight)
        val pull = Path().apply {
            if (foot) { moveTo(0f, .7f * h); cubicTo(.3f * w, .52f * h, .55f * w, .98f * h, w, .66f * h); lineTo(w, h); lineTo(0f, h) }
            else { moveTo(0f, .42f * h); cubicTo(.3f * w, .2f * h, .6f * w, .62f * h, w, .3f * h); lineTo(w, 0f); lineTo(0f, 0f) }
            close()
        }
        val inside = Path().apply { op(glass, pull, PathOperation.Intersect) }
        val outer = Stroke(lead * 1.8f); val inner = Stroke(lead)
        return {
            if (halo != Color.Transparent) drawPath(glass, halo, style = outer)
            drawPath(glass, fill)
            if (fill.alpha > 0f) drawPath(inside, streak)
            drawPath(glass, LEAD, style = inner)
        }
    }

    private fun CacheDrawScope.cut(soft: Float, tight: Float): Path {
        val w = size.width; val h = size.height; val a = min(soft, size.minDimension * .3f); val b = min(tight, size.minDimension * .2f)
        return Path().apply {
            moveTo(a, 0f); lineTo(w - b, 0f); quadraticTo(w, 0f, w, b); lineTo(w, h - a); quadraticTo(w, h, w - a, h)
            lineTo(b, h); quadraticTo(0f, h, 0f, h - b); lineTo(0f, a); quadraticTo(0f, 0f, a, 0f); close()
        }
    }

    /** Panes leaning like reeds. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val n = (size.width / (.75f * h)).roundToInt().coerceIn(1, REEDS); val step = size.width / n
        val lean = .2f * h; val gap = min(.16f * h, 3.dp.toPx())
        path.rewind()
        for (i in 0 until n) {
            val x = i * step
            if (x + step * .5f < a || x + step * .5f > b) continue
            val end = x + step - gap
            path.moveTo(x + lean, 0f); path.lineTo(end + lean * .5f, 0f); path.lineTo(end - lean * .5f, h); path.lineTo(x, h); path.close()
        }
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = cut(26.dp.toPx(), 14.dp.toPx())

    private val LEAD = Color(0xFF04060D)
    private const val REEDS = 90
}
