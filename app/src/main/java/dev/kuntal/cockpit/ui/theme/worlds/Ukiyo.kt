package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import dev.kuntal.cockpit.ui.theme.drift
import dev.kuntal.cockpit.ui.theme.outlined
import kotlin.math.min
import kotlin.math.roundToInt

/** Ukiyo: a snowy post road, cut in wood and printed. Persimmon is the one main colour, pale celadon is data, ochre warns. */
internal val UkiyoPalette = Palette(
    bg = Color(0xFF0A1630), s1 = Color(0xFF122549), s2 = Color(0xFF1C3764), s3 = Color(0xFF2A4E82),
    text = Color(0xFFF6EEDC), dim = Color(0xFFAEBFD2),
    blue = Color(0xFF5585B5), sky = Color(0xFFC3D3DF), cyan = Color(0xFFA8D8C2),
    accent = Color(0xFFF0733A), onAccent = Color(0xFF1A0B06),
    warn = Color(0xFFF4C534), onWarn = Color(0xFF1C1403),
    hair = Color(0x59 shl 24 or 0x5585B5), hairSoft = Color(0x2E shl 24 or 0x5585B5),
    fordMark = false,
    skin = Skin("Ukiyo", BlockShape, font = CockpitFonts.Kaisei, wide = true, icons = R.raw.uk_icons, art = UkiyoArt, scene = UkiyoScene),
)

private val UkiyoArt get() = SkinArt(
    R.drawable.uk_emblem, SkinArt.Figures(R.drawable.uk_hero, R.drawable.uk_wide, R.drawable.uk_standby),
    SkinArt.Boot(R.drawable.uk_boot_a, R.drawable.uk_boot_b),
    SkinArt.Gauge(R.drawable.uk_dial, R.drawable.uk_needle, needleLen = 168f),
    SkinArt.Scenery(
        R.drawable.uk_scene, R.drawable.uk_tone, R.drawable.uk_corner, R.drawable.uk_border,
    ),
    SkinArt.Badges(
        R.drawable.uk_heat, R.drawable.uk_battery, R.drawable.uk_fuel,
        R.drawable.uk_route, R.drawable.uk_phone, R.drawable.uk_camera,
    ),
    SkinArt.Companion(R.drawable.uk_meg_idle, R.drawable.uk_meg_listen, R.drawable.uk_meg_think, R.drawable.uk_meg_talk),
)

private val UkiyoScene get() = SceneArt(SceneLayout.Vista, R.drawable.uk_back, R.drawable.uk_fore)

/** Ukiyo: printed from cut blocks. The key block sits a little out of register, tone comes in flat steps, and snow lies on the one main key. */
internal object BlockShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val block = block(); val ink = lerp(p.bg, Color.Black, .35f); val line = Stroke(2.4.dp.toPx())
        val w = size.width; val h = size.height; val u = 1.dp.toPx(); val big = min(w, h) > BIG * u
        val high = lerp(p.s2, p.blue, .22f); val low = lerp(p.s1, p.s2, .75f); val grain = lerp(p.s1, p.blue, .3f)
        val top = Path().apply { moveTo(2 * u, 1.5f * u); lineTo(w - 2 * u, 1.5f * u); lineTo(w - 1.5f * u, 7 * u); lineTo(w * .5f, 9 * u)
        lineTo(1.5f * u, 8.6f * u); close() }
        val step = Path().apply {
            moveTo(1.5f * u, 8.6f * u); lineTo(w * .5f, 9 * u); lineTo(w - 1.5f * u, 7 * u); lineTo(w - 1.5f * u, 14.5f * u); lineTo(w * .6f, 16 * u)
            lineTo(1.5f * u, 15.6f * u); close()
        }
        return {
            translate(2 * u, 3 * u) { drawPath(block, ink) }
            drawPath(block, fill)
            if (big) {
                drawPath(top, high); drawPath(step, low)
                GRAIN.forEachIndexed { i, l -> val y = h - (26 - 7 * i) * u
                drawLine(grain, Offset(w - 12 * u - w * l, y), Offset(w - (12 + 9 * i) * u, y), 1.4f * u) }
            }
            drawPath(block, ink, style = line)
        }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val block = block(); val w = size.width; val u = 1.dp.toPx(); val main = fill == p.accent
        if (fill.alpha <= SOLID) return outlined(block, fill, if (line != Color.Transparent) line else p.hair, 1.6f * u)
        val ink = lerp(p.bg, Color.Black, .35f); val ring = Stroke(2.2f * u)
        val snow = if (main && w > SNOWY * u) snow(w * .04f, w * .72f, 7 * u) else null
        val glint = p.blue.copy(alpha = .8f); val foot = if (main) lerp(p.accent, Color.Black, .45f) else ink
        return {
            translate(u, 4 * u) { drawPath(block, foot) }
            drawPath(block, fill); drawPath(block, ink, style = ring)
            if (snow != null) { drawPath(snow, p.text)
            drawPath(snow, ink, style = Stroke(1.4f * u)) } else drawLine(glint, Offset(6 * u, 4 * u), Offset(w * .6f, 3.6f * u), 1.6f * u)
            if (line != Color.Transparent) drawPath(block, line, style = ring)
        }
    }

    /** Printed solid with the slash every icon of the set has; what is left is the grain of the block. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val u = 1.dp.toPx()
        if (!lit) {
            for (i in 1..3) drawLine(color, Offset(min(a + 3 * i * u, b), h * .25f * i), Offset(maxOf(a, b - (i % 2) * 7 * u), h * .25f * i), 1.8f * u)
            return
        }
        val slant = min(4 * u, (b - a) * .3f)
        path.rewind(); path.moveTo(a + 2 * u, 0f); path.lineTo(b, 0f); path.lineTo(b - 2 * slant, h); path.lineTo(a, h); path.close()
        drawPath(path, color)
        path.rewind()
        var x = a + 26 * u
        while (x < b - 12 * u) { path.moveTo(x + 4.2f * u, 0f); path.lineTo(x + 6.4f * u, 0f); path.lineTo(x - 1.6f * u, h * .8f); path.close(); x += 30 * u }
        drawPath(path, Color.Black.copy(alpha = .6f))
    }

    override fun CacheDrawScope.page(): Path = block()

    private fun CacheDrawScope.block(): Path {
        val w = size.width; val h = size.height; val c = 4.dp.toPx(); val s = w.roundToInt() * 5 + h.roundToInt()
        fun d(i: Int) = 1.2.dp.toPx() * drift(i, s)
        return Path().apply {
            moveTo(c + d(0), 0f); lineTo(w * .34f, d(1)); lineTo(w * .71f, d(2)); lineTo(w - c + d(3), 0f); lineTo(w, c + d(4)); lineTo(w + d(5), h * .45f)
            lineTo(w, h - c + d(6)); lineTo(w - c + d(7), h); lineTo(w * .62f, h + d(8)); lineTo(w * .27f, h + d(9)); lineTo(c + d(10), h)
            lineTo(0f, h - c + d(11)); lineTo(d(12), h * .55f); lineTo(0f, c + d(13)); close()
        }
    }

    private fun CacheDrawScope.snow(x0: Float, x1: Float, deep: Float): Path {
        val n = ((x1 - x0) / 26.dp.toPx()).roundToInt().coerceAtLeast(3); val s = (x1 - x0) / n; val u = 1.dp.toPx()
        return Path().apply {
            moveTo(x0, 1.5f * u)
            for (i in 0 until n) {
                val top = -deep * (.8f + .3f * drift(i, n)); val x = x0 + s * i
                cubicTo(x + s * .1f, top, x + s * .75f, top, x + s, if (i < n - 1) -deep * .3f else 1.5f * u)
            }
            quadraticTo((x0 + x1) / 2, 4.5f * u, x0, 1.5f * u); close()
        }
    }

    private val GRAIN = floatArrayOf(.34f, .24f, .13f)
    private const val BIG = 90
    private const val SNOWY = 110
    private const val SOLID = .9f
}
