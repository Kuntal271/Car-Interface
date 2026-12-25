package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import dev.kuntal.cockpit.ui.theme.scooped
import kotlin.math.min
import kotlin.math.roundToInt

/** Highway: the enamel painting of India's lorries, on oxblood. Chrome yellow is the one main colour, turquoise is data, vermilion warns. */
internal val HighwayPalette = Palette(
    bg = Color(0xFF180A0E), s1 = Color(0xFF28111A), s2 = Color(0xFF371A25), s3 = Color(0xFF4C2633),
    text = Color(0xFFFFF3D9), dim = Color(0xFFD2B3A6),
    blue = Color(0xFF2F8F93), sky = Color(0xFF8FDCCB), cyan = Color(0xFF42C4B4),
    accent = Color(0xFFFFC629), onAccent = Color(0xFF2A1206),
    warn = Color(0xFFFF6B4A), onWarn = Color(0xFF240806),
    hair = Color(0x38 shl 24 or 0xFFF3D9), hairSoft = Color(0x1D shl 24 or 0xFFF3D9),
    fordMark = false,
    skin = Skin("Highway", EnamelShape, font = CockpitFonts.Yatra, wide = true, icons = R.raw.hw_icons, art = HighwayArt, scene = HighwayScene),
)

private val HighwayArt get() = SkinArt(
    R.drawable.hw_emblem, SkinArt.Figures(R.drawable.hw_hero, R.drawable.hw_wide, R.drawable.hw_standby,
        moon = SkinArt.Moon(195.5f, 95f, 31f, Color(0xFF3A2A36)),
    ),
    SkinArt.Boot(R.drawable.hw_boot_a, R.drawable.hw_boot_b),
    SkinArt.Gauge(R.drawable.hw_dial, R.drawable.hw_needle, needleLen = 150f),
    SkinArt.Scenery(
        R.drawable.hw_scene, R.drawable.hw_tone, R.drawable.hw_corner, R.drawable.hw_border, at = SkinArt.Corners.All,
    ),
    SkinArt.Badges(
        R.drawable.hw_heat, R.drawable.hw_battery, R.drawable.hw_fuel,
        R.drawable.hw_route, R.drawable.hw_phone, R.drawable.hw_camera,
    ),
    SkinArt.Companion(R.drawable.hw_meg_idle, R.drawable.hw_meg_listen, R.drawable.hw_meg_think, R.drawable.hw_meg_talk),
)

private val HighwayScene get() = SceneArt(SceneLayout.Vista, R.drawable.hw_back, R.drawable.hw_fore)

/** Highway: enamel, brushed on. Panels with scooped corners and a thin line inside; keys are one press of a flat brush; bars strings of petals. */
internal object EnamelShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val r = min(14.dp.toPx(), size.minDimension * .14f)
        val panel = scooped(0f, r); val liner = scooped(5.dp.toPx(), r * .86f)
        val thin = Stroke(1.4.dp.toPx()); val small = size.minDimension < SMALL.dp.toPx()
        return { drawPath(panel, fill); if (!small) drawPath(liner, p.hair, style = thin) }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        val w = size.width; val h = size.height; val e = min(h * .36f, w * .3f); val c = min(h, w)
        val press = Path().apply {
            moveTo(e, h * .02f); cubicTo(w * .35f, -h * .02f, w * .7f, h * .01f, w - e, h * .04f)
            cubicTo(w - c * .08f, h * .06f, w, h * .25f, w, h * .5f); cubicTo(w, h * .79f, w - c * .1f, h * .96f, w - e, h * .98f)
            cubicTo(w * .65f, h * 1.02f, w * .3f, h, e * .9f, h * .97f); cubicTo(c * .08f, h * .94f, 0f, h * .76f, 0f, h * .5f)
            cubicTo(0f, h * .2f, c * .12f, h * .03f, e, h * .02f); close()
        }
        val gloss = Path().apply {
            moveTo(c * .13f, h * .52f); cubicTo(c * .12f, h * .24f, c * .24f, h * .13f, min(c * .5f, w * .4f), h * .12f)
            cubicTo(w * .35f, h * .08f, w * .5f, h * .09f, w * .62f, h * .12f)
            cubicTo(w * .45f, h * .14f, w * .3f, h * .15f, min(c * .55f, w * .42f), h * .19f)
            cubicTo(c * .3f, h * .21f, c * .2f, h * .32f, c * .13f, h * .52f); close()
        }
        val second = lerp(fill.copy(alpha = 1f), Color.White, if (fill == p.accent) .6f else .28f).copy(alpha = if (fill.alpha > .9f) .85f else .16f)
        val ring = Stroke(1.5.dp.toPx())
        return {
            drawPath(press, fill)
            if (fill.alpha > 0f) drawPath(gloss, second)
            if (line != Color.Transparent) drawPath(press, line, style = ring)
        }
    }

    /** One-stroke petals, all pointing the way the value grows. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height
        val n = (size.width / (h * 1.1f)).roundToInt().coerceIn(1, PETALS); val step = size.width / n
        path.rewind()
        var i = (a / step).toInt()
        while (i * step < b - 1f) {
            val x = maxOf(a, i * step - if (i == 0) 0f else step * .3f)
            petal(path, x, min(b, (i + 1) * step) - x, h, ((b - i * step) / step).coerceIn(.45f, 1f)); i++
        }
        drawPath(path, color)
        if (lit && b - a > h) drawRect(Color.White.copy(alpha = .32f), Offset(a + h * .4f, h * .2f), Size(b - a - h * .9f, h * .1f))
    }

    private fun petal(path: Path, x: Float, l: Float, tall: Float, k: Float) {
        val y = tall / 2; val h = tall * k
        path.moveTo(x, y); path.cubicTo(x + l * .25f, y - h * .1f, x + l * .4f, y - h * .5f, x + l * .7f, y - h * .5f)
        path.cubicTo(x + l * .9f, y - h * .5f, x + l, y - h * .28f, x + l, y)
        path.cubicTo(x + l, y + h * .28f, x + l * .9f, y + h * .5f, x + l * .7f, y + h * .5f)
        path.cubicTo(x + l * .4f, y + h * .5f, x + l * .25f, y + h * .1f, x, y); path.close()
    }

    override fun CacheDrawScope.page(): Path = scooped(0f, 14.dp.toPx())
    private const val PETALS = 60
}


private const val SMALL = 90
