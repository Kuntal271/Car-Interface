package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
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
import kotlin.math.min
import kotlin.math.roundToInt

/** Starlite: the desert highway in cut gouache, 1950s style. Tangerine is the one main colour, turquoise is data, flamingo pink warns. */
internal val StarlitePalette = Palette(
    bg = Color(0xFF071B21), s1 = Color(0xFF0D2A32), s2 = Color(0xFF143A43), s3 = Color(0xFF1F505A),
    text = Color(0xFFFFF1D6), dim = Color(0xFFA9C4BC),
    blue = Color(0xFFE0A52E), sky = Color(0xFFBFEDE2), cyan = Color(0xFF35CFC4),
    accent = Color(0xFFFF8A3A), onAccent = Color(0xFF2B1005),
    warn = Color(0xFFFF7295), onWarn = Color(0xFF2A0410),
    hair = Color(0x3D shl 24 or 0xFFF1D6), hairSoft = Color(0x1F shl 24 or 0xFFF1D6),
    fordMark = false,
    skin = Skin("Starlite", TubeShape, font = CockpitFonts.Carter, wide = true, icons = R.raw.sl_icons, art = StarliteArt, scene = StarliteScene),
)

private val StarliteArt get() = SkinArt(
    R.drawable.sl_emblem, SkinArt.Figures(R.drawable.sl_hero, R.drawable.sl_wide, R.drawable.sl_standby,
        moon = SkinArt.Moon(433f, 149f, 78f, Color(0xFF3C3440)),
    ),
    SkinArt.Boot(R.drawable.sl_boot_a, R.drawable.sl_boot_b),
    SkinArt.Gauge(R.drawable.sl_dial, R.drawable.sl_needle, needleLen = 170f),
    SkinArt.Scenery(
        R.drawable.sl_scene, R.drawable.sl_tone, R.drawable.sl_corner, R.drawable.sl_border,
    ),
    SkinArt.Badges(
        R.drawable.sl_heat, R.drawable.sl_battery, R.drawable.sl_fuel,
        R.drawable.sl_route, R.drawable.sl_phone, R.drawable.sl_camera,
    ),
    SkinArt.Companion(R.drawable.sl_meg_idle, R.drawable.sl_meg_listen, R.drawable.sl_meg_think, R.drawable.sl_meg_talk),
)

private val StarliteScene get() = SceneArt(SceneLayout.Leap, R.drawable.sl_back, R.drawable.sl_fore)

/** Starlite: cut gouache. Cards are television tubes whose line slipped off its colour; keys are motel sign panels; bars are rows of tail fins. */
internal object TubeShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val tube = tube(); val dx = 4.dp.toPx(); val dy = 3.5.dp.toPx(); val line = Stroke(1.5.dp.toPx())
        return { drawPath(tube, fill); translate(dx, dy) { drawPath(tube, p.hair, style = line) } }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val panel = panel(); val ring = Stroke(1.5.dp.toPx()); val solid = fill.alpha > SOLID
        val u = 1.dp.toPx(); val ink = Color.Black.copy(alpha = .45f)
        val paper = if (fill == p.accent) p.text else p.hair
        return {
            if (solid) { translate(3 * u, 4 * u) { drawPath(panel, ink) }; translate(-2 * u, -2 * u) { drawPath(panel, paper) } }
            drawPath(panel, fill)
            if (line != Color.Transparent) drawPath(panel, line, style = ring)
        }
    }

    /** Fins leaning the way the value grows. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val fin = .8f * h
        val n = ((size.width - .34f * h) / (.62f * h)).roundToInt().coerceIn(2, FINS); val step = (size.width - fin) / (n - 1)
        path.rewind()
        for (i in 0 until n) {
            val x = i * step
            if (x + step * .5f < a || x + step * .5f > b) continue
            path.moveTo(x, h); path.quadraticTo(x + .12f * h, .4f * h, x + .34f * h, 0f); path.lineTo(x + fin, 0f)
            path.quadraticTo(x + .58f * h, .4f * h, x + .46f * h, h); path.close()
        }
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = tube()

    private fun CacheDrawScope.tube(): Path {
        val w = size.width; val h = size.height; val r = min(18.dp.toPx(), min(w, h) * .3f); val b = 3.dp.toPx()
        return Path().apply {
            moveTo(r, 0f); quadraticTo(w / 2, -b, w - r, 0f); quadraticTo(w, 0f, w, r); quadraticTo(w + b, h / 2, w, h - r)
            quadraticTo(w, h, w - r, h); quadraticTo(w / 2, h + b, r, h); quadraticTo(0f, h, 0f, h - r); quadraticTo(-b, h / 2, 0f, r)
            quadraticTo(0f, 0f, r, 0f); close()
        }
    }

    /** Taller at the left, tapering to the right. */
    private fun CacheDrawScope.panel(): Path {
        val w = size.width; val h = size.height; val u = min(min(h, w), 76.dp.toPx())
        return Path().apply {
            moveTo(.3f * u, 0f); lineTo(w - .22f * u, .06f * u); quadraticTo(w, .07f * u, w - .02f * u, .33f * u)
            lineTo(w - .07f * u, h - .26f * u); quadraticTo(w - .1f * u, h - .06f * u, w - .32f * u, h - .05f * u)
            lineTo(.26f * u, h); quadraticTo(0f, h, .02f * u, h - .26f * u); lineTo(.04f * u, .25f * u); quadraticTo(.06f * u, 0f, .3f * u, 0f); close()
        }
    }

    private const val FINS = 90
    private const val SOLID = .9f
}
