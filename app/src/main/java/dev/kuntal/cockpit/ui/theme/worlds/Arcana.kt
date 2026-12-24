package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.R
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.SceneArt
import dev.kuntal.cockpit.ui.theme.SceneLayout
import dev.kuntal.cockpit.ui.theme.Skin
import dev.kuntal.cockpit.ui.theme.SkinArt
import dev.kuntal.cockpit.ui.theme.SkinShape
import dev.kuntal.cockpit.ui.theme.rounded
import kotlin.math.min
import kotlin.math.roundToInt

/** Arcana: a living library, inked and gilded. Rose is the one main colour, pale mint is data, lemon yellow only ever warns. */
internal val ArcanaPalette = Palette(
    bg = Color(0xFF1A0D20), s1 = Color(0xFF27162F), s2 = Color(0xFF35213F), s3 = Color(0xFF503460),
    text = Color(0xFFF6EBD7), dim = Color(0xFFC6B4CB),
    blue = Color(0xFF5B9A7B), sky = Color(0xFFD9AC52), cyan = Color(0xFF93DDB8),
    accent = Color(0xFFEE5675), onAccent = Color(0xFF22060F),
    warn = Color(0xFFFFF13A), onWarn = Color(0xFF1C1204),
    hair = Color(0x80 shl 24 or 0xD9AC52), hairSoft = Color(0x42 shl 24 or 0xD9AC52),
    fordMark = false,
    skin = Skin("Arcana", LibraryShape, font = CockpitFonts.Young, wide = true, icons = R.raw.ar_icons, art = ArcanaArt, scene = ArcanaScene),
)

private val ArcanaArt get() = SkinArt(
    R.drawable.ar_emblem, SkinArt.Figures(R.drawable.ar_hero, R.drawable.ar_wide, R.drawable.ar_standby),
    SkinArt.Boot(R.drawable.ar_boot_a, R.drawable.ar_boot_b),
    SkinArt.Gauge(R.drawable.ar_dial, R.drawable.ar_needle, needleLen = 168f),
    SkinArt.Scenery(
        R.drawable.ar_scene, R.drawable.ar_tone, R.drawable.ar_corner, R.drawable.ar_border, at = SkinArt.Corners.All,
    ),
    SkinArt.Badges(
        R.drawable.ar_heat, R.drawable.ar_battery, R.drawable.ar_fuel,
        R.drawable.ar_route, R.drawable.ar_phone, R.drawable.ar_camera,
    ),
    SkinArt.Companion(R.drawable.ar_meg_idle, R.drawable.ar_meg_listen, R.drawable.ar_meg_think, R.drawable.ar_meg_talk),
)

private val ArcanaScene get() = SceneArt(SceneLayout.Halo, R.drawable.ar_back, R.drawable.ar_fore)

/** Arcana: cards are playing cards with a second gilt line inside, keys are books lying with the spine to us, bars are shelves that fill up. */
internal object LibraryShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val u = 1.dp.toPx(); val r = min(14 * u, min(size.width, size.height) * .2f); val box = rounded(r)
        val line = Stroke(1.5f * u); val thin = Stroke(u); val i = 5.5f * u; val inner = Size(size.width - 2 * i, size.height - 2 * i)
        val framed = size.width > FRAMED * u && size.height > FRAMED * u
        return {
            drawPath(box, fill); drawPath(box, p.hair, style = line)
            if (framed) drawRoundRect(p.hairSoft, Offset(i, i), inner, CornerRadius(r - 4 * u), style = thin)
        }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val w = size.width; val h = size.height; val u = 1.dp.toPx(); val b = min(5 * u, w * .06f); val main = fill == p.accent
        val solid = fill.alpha > SOLID
        val spine = Path().apply {
            moveTo(b, 0f); lineTo(w - b, 0f); quadraticTo(w + b, h / 2, w - b, h); lineTo(b, h); quadraticTo(-b, h / 2, b, 0f); close()
        }
        val ring = Stroke(1.5f * u); val edge = if (line != Color.Transparent) line else if (main) Color.Transparent else p.hair
        val gilt = if (main) p.onAccent.copy(alpha = .55f) else p.hair; val k = (w * .055f).coerceIn(6 * u, 13 * u)
        val gap = if (k < 8 * u) 3.5f * u else 5 * u
        return {
            drawPath(spine, fill)
            if (solid && w > WIDE * u) for (x in floatArrayOf(k, k + gap, w - k - gap, w - k)) drawLine(gilt, Offset(x, 3 * u), Offset(x, h - 3 * u), 1.8f * u)
            if (edge != Color.Transparent) drawPath(spine, edge, style = ring)
        }
    }

    /** Books of five heights on one shelf. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val u = 1.dp.toPx(); val foot = h - min(3 * u, h * .25f)
        val n = (size.width / maxOf(12 * u, h * .6f)).roundToInt().coerceAtLeast(1); val step = size.width / n
        path.rewind()
        for (i in 0 until n) {
            val x = i * step
            if (x + step * .5f < a || x + step * .5f > b) continue
            path.addRoundRect(RoundRect(Rect(x, foot - foot * BOOKS[i % BOOKS.size], x + step - 2 * u, foot), CornerRadius(1.5f * u)))
        }
        drawPath(path, color)
        drawLine(color, Offset(a, h - u * .7f), Offset(b, h - u * .7f), 1.4f * u, alpha = if (lit) .8f else .6f)
    }

    override fun CacheDrawScope.page(): Path = rounded(14.dp.toPx())

    private val BOOKS = floatArrayOf(1f, .82f, .94f, .74f, .88f)
    private const val FRAMED = 100
    private const val WIDE = 60
    private const val SOLID = .9f
}
