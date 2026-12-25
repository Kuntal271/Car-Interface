package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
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

/** Hedgerow: a stone lithograph of the lanes, in the manner of the 1930s British travel poster. Amber is the one main colour, poppy only ever warns. */
internal val HedgerowPalette = Palette(
    bg = Color(0xFF0A1618), s1 = Color(0xFF12292A), s2 = Color(0xFF1A3938), s3 = Color(0xFF2A5450),
    text = Color(0xFFF6E9C6), dim = Color(0xFFB3C6B6),
    blue = Color(0xFF5C909A), sky = Color(0xFFA9CFC6), cyan = Color(0xFF8FD3CB),
    accent = Color(0xFFF2A93B), onAccent = Color(0xFF1C1206),
    warn = Color(0xFFFF7A62), onWarn = Color(0xFF1F0805),
    hair = Color(0x2E shl 24 or 0xF5E6BC), hairSoft = Color(0x17 shl 24 or 0xF5E6BC),
    fordMark = false,
    skin = Skin("Hedgerow", HedgeShape, font = CockpitFonts.Cabin, wide = true, icons = R.raw.hg_icons, art = HedgerowArt, scene = HedgerowScene),
)

private val HedgerowArt get() = SkinArt(
    R.drawable.hg_emblem, SkinArt.Figures(R.drawable.hg_hero, R.drawable.hg_wide, R.drawable.hg_standby,
        moon = SkinArt.Moon(185f, 107f, 48f, Color(0xFF2A3A44)),
    ),
    SkinArt.Boot(R.drawable.hg_boot_a, R.drawable.hg_boot_b),
    SkinArt.Gauge(R.drawable.hg_dial, R.drawable.hg_needle, needleLen = 150f),
    SkinArt.Scenery(
        R.drawable.hg_scene, R.drawable.hg_tone, R.drawable.hg_corner, R.drawable.hg_border,
    ),
    SkinArt.Badges(
        R.drawable.hg_heat, R.drawable.hg_battery, R.drawable.hg_fuel,
        R.drawable.hg_route, R.drawable.hg_phone, R.drawable.hg_camera,
    ),
    SkinArt.Companion(R.drawable.hg_meg_idle, R.drawable.hg_meg_listen, R.drawable.hg_meg_think, R.drawable.hg_meg_talk),
)

private val HedgerowScene get() = SceneArt(SceneLayout.Vista, R.drawable.hg_back, R.drawable.hg_fore)

/** Hedgerow: flat ink with one light plane, thick in the top left corner and running out to nothing. Bars are a hedge grown along a fence. */
internal object HedgeShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit =
        sheet(fill, if (fill == p.accent) BUTTER else p.blue.copy(alpha = .9f), 12.dp.toPx(), 4.dp.toPx(), shadow = fill.alpha > SOLID)

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val main = fill == p.accent
        val body = sheet(fill, if (main) BUTTER else p.sky.copy(alpha = .55f), 10.dp.toPx(), (if (main) 4.5f else 3.5f).dp.toPx(), shadow = false)
        val edge = rounded(10.dp.toPx()); val ring = Stroke(1.5.dp.toPx())
        return { body(); if (line != Color.Transparent) drawPath(edge, line, style = ring) }
    }

    private fun CacheDrawScope.sheet(fill: Color, plane: Color, radius: Float, thick: Float, shadow: Boolean): DrawScope.() -> Unit {
        val r = min(radius, size.minDimension / 2); val k = min(thick, r * .5f); val w = size.width; val h = size.height
        val body = rounded(r); val q = r - .4f * k; val c = k + .6f * k
        val light = Path().apply {
            moveTo(0f, h - r); lineTo(0f, r); arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false); lineTo(w - r, 0f); lineTo(r + .6f * k, k)
            quadraticTo(c, c, k, k + q); close()
        }
        val dx = 4.dp.toPx(); val dy = 5.dp.toPx()
        return {
            if (shadow) translate(dx, dy) { drawPath(body, SHADE) }
            drawPath(body, fill)
            drawPath(light, plane)
        }
    }

    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val n = (size.width / h).roundToInt().coerceIn(1, BUSHES); val step = size.width / n
        path.rewind()
        for (i in 0 until n) {
            val x = i * step
            if (x + step * .5f < a || x + step * .5f > b) continue
            if (lit) bush(path, x, step, h) else path.addRect(Rect(x + step * .42f, h * .3f, x + step * .56f, h))
        }
        drawPath(path, color)
        if (!lit) for (y in RAILS) drawRect(color, Offset(a, h * y), Size(b - a, h * .1f))
    }

    /** Two round heads, the right one taller. */
    private fun bush(path: Path, x: Float, w: Float, h: Float) {
        path.moveTo(x, h); path.lineTo(x, .62f * h); path.quadraticTo(x + .02f * w, .24f * h, x + .35f * w, .24f * h)
        path.quadraticTo(x + .42f * w, 0f, x + .68f * w, .01f * h); path.quadraticTo(x + .98f * w, .06f * h, x + .96f * w, .5f * h)
        path.lineTo(x + .96f * w, h); path.close()
    }

    override fun CacheDrawScope.page(): Path = rounded(12.dp.toPx())

    private val BUTTER = Color(0xFFFFE9B8)
    private val SHADE = Color(0xCC050C0D)
    private val RAILS = floatArrayOf(.45f, .75f)
    private const val BUSHES = 60
    private const val SOLID = .9f
}
