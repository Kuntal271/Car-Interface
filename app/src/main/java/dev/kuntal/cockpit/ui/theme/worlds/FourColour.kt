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
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Four Colour: the newsstand comic page. The four inks do four jobs: magenta to press, cyan for data, yellow to warn, black for the ground. */
internal val FourColourPalette = Palette(
    bg = Color(0xFF0B0F22), s1 = Color(0xFF161C36), s2 = Color(0xFF222B52), s3 = Color(0xFF33407A),
    text = Color(0xFFFFF3D6), dim = Color(0xFFB7C0DC),
    blue = Color(0xFF4C74D6), sky = Color(0xFF9BE3F5), cyan = Color(0xFF35C9EE),
    accent = Color(0xFFFF4C9A), onAccent = Color(0xFF22031A),
    warn = Color(0xFFFFD21F), onWarn = Color(0xFF1E1600),
    hair = Color(0x57 shl 24 or 0xFFF3D6), hairSoft = Color(0x2D shl 24 or 0xFFF3D6),
    fordMark = false,
    skin = Skin("Four Colour", PanelShape, font = CockpitFonts.Paytone, wide = true, icons = R.raw.fc_icons, art = FourColourArt, scene = FourColourScene),
)

private val FourColourArt get() = SkinArt(
    R.drawable.fc_emblem, SkinArt.Figures(R.drawable.fc_hero, R.drawable.fc_wide, R.drawable.fc_standby),
    SkinArt.Boot(R.drawable.fc_boot_a, R.drawable.fc_boot_b),
    SkinArt.Gauge(R.drawable.fc_dial, R.drawable.fc_needle, needleLen = 160f),
    SkinArt.Scenery(
        R.drawable.fc_scene, R.drawable.fc_tone, R.drawable.fc_corner, R.drawable.fc_border,
    ),
    SkinArt.Badges(
        R.drawable.fc_heat, R.drawable.fc_battery, R.drawable.fc_fuel,
        R.drawable.fc_route, R.drawable.fc_phone, R.drawable.fc_camera,
    ),
    SkinArt.Companion(R.drawable.fc_meg_idle, R.drawable.fc_meg_listen, R.drawable.fc_meg_think, R.drawable.fc_meg_talk),
)

private val FourColourScene get() = SceneArt(SceneLayout.Leap, R.drawable.fc_back, R.drawable.fc_fore)

/** Four Colour: comic panels cut a little out of square over solid black shadow, keys that lean into the page, bars of halftone dots that swell. */
internal object PanelShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val panel = panel(0f); val u = 1.dp.toPx(); val ink = lerp(p.bg, Color.Black, .5f); val line = Stroke(2 * u)
        return { translate(5 * u, 6 * u) { drawPath(panel, ink) }; drawPath(panel, fill); drawPath(panel, p.hair, style = line) }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val w = size.width; val h = size.height; val u = 1.dp.toPx(); val key = panel(min(7 * u, w * .08f)); val ring = Stroke(1.6f * u)
        val ink = lerp(p.bg, Color.Black, .5f); val solid = fill.alpha > SOLID
        val shine = (if (fill == p.accent) lerp(p.accent, Color.White, .62f) else p.blue).copy(alpha = .9f)
        val wedge = Path().apply { moveTo(11.5f * u, 5 * u); lineTo(w * .42f, 5.8f * u); lineTo(12 * u, 9 * u); lineTo(8.4f * u, min(h * .62f, 40 * u))
        close() }
        return {
            if (solid) translate(4 * u, 5 * u) { drawPath(key, ink) }
            drawPath(key, fill)
            if (solid && w > WIDE * u) drawPath(wedge, shine)
            if (line != Color.Transparent) drawPath(key, line, style = ring)
        }
    }

    /** Small dots where there is nothing yet, full ones where there is; the last one swells as the value reaches it. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val n = (size.width / maxOf(h, 6.dp.toPx())).roundToInt().coerceAtLeast(1); val step = size.width / n; val y = h / 2
        for (i in 0 until n) {
            val part = if (lit) ((b - i * step) / step).coerceIn(0f, 1f) else 0f
            val seen = if (lit) (i + 1) * step > a && part > 0f else (i + .5f) * step in a..b
            if (seen) drawCircle(color, min(h, step) * (SEED + if (lit) (.48f - SEED) * sqrt(part) else 0f), Offset((i + .5f) * step, y))
        }
    }

    override fun CacheDrawScope.page(): Path = panel(0f)

    private fun CacheDrawScope.panel(lean: Float): Path {
        val w = size.width; val h = size.height; val u = 1.dp.toPx(); val o = min(3 * u, h * .05f)
        return Path().apply { moveTo(2 * u + lean, 0f); lineTo(w, o); lineTo(w - o - lean, h); lineTo(0f, h - o); close() }
    }

    private const val SEED = .19f
    private const val WIDE = 60
    private const val SOLID = .9f
}
