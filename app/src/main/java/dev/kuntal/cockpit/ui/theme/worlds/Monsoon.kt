package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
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

/** Monsoon: layered cut paper lit from behind, the Western Ghats in the rains. One warm yellow, the umbrella's; hibiscus only ever warns. */
internal val MonsoonPalette = Palette(
    bg = Color(0xFF0A1524), s1 = Color(0xFF12233A), s2 = Color(0xFF1A3049), s3 = Color(0xFF24506A),
    text = Color(0xFFF0F4E8), dim = Color(0xFFA9C1C6),
    blue = Color(0xFF4A93A8), sky = Color(0xFF8FD0CF), cyan = Color(0xFF4FCBB5),
    accent = Color(0xFFF6C02E), onAccent = Color(0xFF1C1505),
    warn = Color(0xFFFF7A59), onWarn = Color(0xFF210A04),
    hair = Color(0x38 shl 24 or 0x8FD0CF), hairSoft = Color(0x1D shl 24 or 0x8FD0CF),
    fordMark = false,
    skin = Skin("Monsoon", PaperShape, font = CockpitFonts.Londrina, icons = R.raw.mo_icons, art = MonsoonArt, scene = MonsoonScene),
)

private val MonsoonArt get() = SkinArt(
    R.drawable.mo_emblem, SkinArt.Figures(R.drawable.mo_hero, R.drawable.mo_wide, R.drawable.mo_standby),
    SkinArt.Boot(R.drawable.mo_boot_a, R.drawable.mo_boot_b),
    SkinArt.Gauge(R.drawable.mo_dial, R.drawable.mo_needle, needleLen = 120f),
    SkinArt.Scenery(
        R.drawable.mo_scene, R.drawable.mo_tone, R.drawable.mo_corner, R.drawable.mo_border,
    ),
    SkinArt.Badges(
        R.drawable.mo_heat, R.drawable.mo_battery, R.drawable.mo_fuel,
        R.drawable.mo_route, R.drawable.mo_phone, R.drawable.mo_camera,
    ),
    SkinArt.Companion(R.drawable.mo_meg_idle, R.drawable.mo_meg_listen, R.drawable.mo_meg_think, R.drawable.mo_meg_talk),
)

private val MonsoonScene get() = SceneArt(SceneLayout.Leap, R.drawable.mo_back, R.drawable.mo_fore)

/** Monsoon: cut paper. Snipped corners, no two alike; a backing sheet shows at the right and bottom; the top and left edges catch the light. */
internal object PaperShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val sheet = snipped(1f); val backing = snipped(1f, grow = 3.dp.toPx())
        val lit = rim(sheet); val shade = Color.Black.copy(alpha = .4f); val under = lerp(p.bg, p.s1, .35f); val edge = p.blue.copy(alpha = .6f)
        val dx = 4.dp.toPx(); val dy = 6.dp.toPx(); val small = size.minDimension < SMALL.dp.toPx()
        return {
            if (!small) { translate(dx, dy) { drawPath(sheet, shade) }; drawPath(backing, under) }
            drawPath(sheet, fill); drawPath(lit, edge)
        }
    }

    /** One end on a slant and one notch in the foot: the notch every icon of the set has too. */
    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        val w = size.width; val h = size.height; val c = h * .1f; val slant = min(h * .11f, 8.dp.toPx())
        val n = min(5.dp.toPx(), h * .09f); val at = w * .82f
        val sheet = Path().apply {
            moveTo(c, 0f); lineTo(w - slant * .6f, h * .02f); lineTo(w, c); lineTo(w - slant, h)
            lineTo(at + n * .6f, h); lineTo(at, h - n); lineTo(at - n * .6f, h)
            lineTo(c * .8f, h * .98f); lineTo(0f, h - c); lineTo(h * .02f, c); close()
        }
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val lit = rim(sheet); val solid = fill.alpha > .9f; val main = fill == p.accent
        val under = if (main) lerp(p.accent, Color.Black, .3f) else Color.Black.copy(alpha = .4f)
        val edge = if (main) lerp(p.accent, Color.White, .6f) else p.sky.copy(alpha = .5f)
        val dy = 4.dp.toPx(); val ring = Stroke(1.5.dp.toPx())
        return {
            if (solid) translate(dy * .5f, dy) { drawPath(sheet, under) }
            drawPath(sheet, fill); drawPath(lit, edge)
            if (line != Color.Transparent) drawPath(sheet, line, style = ring)
        }
    }

    /** A slot cut through the card, and a strip of bright paper laid in it. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val slant = if (lit) min(h * .4f, (b - a) * .5f) else 1.dp.toPx(); val c = min(h * .2f, (b - a) * .2f)
        path.rewind()
        path.moveTo(a + c, 0f); path.lineTo(b, h * .03f); path.lineTo(b - slant, h * .98f); path.lineTo(a + c, h * .96f)
        path.lineTo(a, h * .78f); path.lineTo(a + c * .3f, h * .2f); path.close()
        drawPath(path, color)
        if (lit && b - a > h) drawRect(Color.White.copy(alpha = .55f), Offset(a + c, 0f), Size(b - a - c - 1.dp.toPx(), 1.4.dp.toPx()))
    }

    override fun CacheDrawScope.page(): Path = snipped(1f)

    /** The sheet: each corner one straight snip of its own size, each long edge a pixel off true somewhere along it. */
    private fun CacheDrawScope.snipped(k: Float, grow: Float = 0f): Path {
        val w = size.width + grow; val h = size.height + grow; val u = min(1.dp.toPx(), size.minDimension / 60f) * k; val o = -grow * .2f
        return Path().apply {
            moveTo(o + 9 * u, o); lineTo(w * .37f, 1.2f * u); lineTo(w - 8 * u, o); lineTo(w, 8 * u); lineTo(w - 1.2f * u, h * .46f)
            lineTo(w, h - 10 * u)
            lineTo(w - 11 * u, h); lineTo(w * .57f, h - 1.2f * u); lineTo(7 * u, h); lineTo(o, h - 8 * u); lineTo(1.2f * u, h * .59f)
            lineTo(o, 10 * u); close()
        }
    }

    /** The sliver of a sheet's top and left edges that the light behind catches. */
    private fun CacheDrawScope.rim(sheet: Path): Path = Path().apply {
        op(sheet, Path().apply { addPath(sheet, Offset(1.2.dp.toPx(), 1.5.dp.toPx())) }, PathOperation.Difference)
    }
}


private const val SMALL = 90
