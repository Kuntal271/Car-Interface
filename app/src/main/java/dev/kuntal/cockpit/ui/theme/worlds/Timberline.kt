package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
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
import dev.kuntal.cockpit.ui.theme.outlined
import kotlin.math.min
import kotlin.math.roundToInt

/** Timberline: a snowed-in forest, cut in lino. Ember is the one main colour, ice is data, lamp yellow only ever warns. */
internal val TimberlinePalette = Palette(
    bg = Color(0xFF0B1412), s1 = Color(0xFF14221F), s2 = Color(0xFF1E302B), s3 = Color(0xFF2B433B),
    text = Color(0xFFF4EAD3), dim = Color(0xFFB4BFB2),
    blue = Color(0xFF5E8F6A), sky = Color(0xFFA9D3DC), cyan = Color(0xFF7CC7E0),
    accent = Color(0xFFF2603A), onAccent = Color(0xFF1C0A05),
    warn = Color(0xFFFFD23F), onWarn = Color(0xFF1E1602),
    hair = Color(0x33 shl 24 or 0xF4EAD3), hairSoft = Color(0x1A shl 24 or 0xF4EAD3),
    fordMark = false,
    skin = Skin("Timberline", LinoShape, font = CockpitFonts.Zilla, wide = true, icons = R.raw.tl_icons, art = TimberlineArt, scene = TimberlineScene),
)

private val TimberlineArt get() = SkinArt(
    R.drawable.tl_emblem, SkinArt.Figures(R.drawable.tl_hero, R.drawable.tl_wide, R.drawable.tl_standby),
    SkinArt.Boot(R.drawable.tl_boot_a, R.drawable.tl_boot_b),
    SkinArt.Gauge(R.drawable.tl_dial, R.drawable.tl_needle, needleLen = 165f),
    SkinArt.Scenery(
        R.drawable.tl_scene, R.drawable.tl_tone, R.drawable.tl_corner, R.drawable.tl_border,
    ),
    SkinArt.Badges(
        R.drawable.tl_heat, R.drawable.tl_battery, R.drawable.tl_fuel,
        R.drawable.tl_route, R.drawable.tl_phone, R.drawable.tl_camera,
    ),
    SkinArt.Companion(R.drawable.tl_meg_idle, R.drawable.tl_meg_listen, R.drawable.tl_meg_think, R.drawable.tl_meg_talk),
)

private val TimberlineScene get() = SceneArt(SceneLayout.Vista, R.drawable.tl_back, R.drawable.tl_fore)

/** Timberline: linocut. Every edge is two straight cuts that do not quite line up, every corner a facet, and light is a gouge taken out. */
internal object LinoShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit = outlined(block(), fill, p.hair, 1.4.dp.toPx())

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val w = size.width; val h = size.height; val u = 1.dp.toPx(); val k = min(min(w, h) * .28f, 16 * u); val ring = Stroke(1.5f * u)
        val key = cuts(
            k, u, .4f * w, 0f, w - .7f * k, 1.4f * u, w, .8f * k, w - 1.4f * u, h - k, w - .8f * k, h, .6f * w, h - 1.2f * u, .9f * k, h, 0f, h - .7f * k,
            1.4f * u, .7f * k,
        )
        val t = min(h, 60 * u)
        val gouge = cuts(.09f * w, .17f * t, .34f * w, .1f * t, .62f * w, .12f * t, .8f * w, .17f * t, .6f * w, .2f * t, .32f * w, .21f * t)
        val light = lerp(fill.copy(alpha = 1f), Color.White, if (fill == p.accent) .4f else .16f); val solid = fill.alpha > SOLID && w > WIDE * u
        return {
            drawPath(key, fill)
            if (solid) drawPath(gouge, light)
            if (line != Color.Transparent) drawPath(key, line, style = ring)
        }
    }

    /** A row of leaning gouges; the last lit one is shorter by what it still lacks. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val n = ((size.width - .19f * h) / (.62f * maxOf(h, 8.dp.toPx()))).roundToInt().coerceAtLeast(1); val q = size.width / (n + .3f)
        path.rewind()
        for (i in 0 until n) {
            val x = i * q; val part = if (lit) ((b - x) / q).coerceIn(0f, 1f) else 1f
            val mid = x + q * .5f
            if (mid < a || part < .1f || mid > maxOf(b, if (lit) size.width else b)) continue
            val s = h * (.35f + .65f * part)
            path.moveTo(x, h); path.lineTo(x + .3f * q, h - .42f * s); path.lineTo(x + .62f * q, h - .98f * s); path.lineTo(x + 1.3f * q, h - s)
            path.lineTo(x + 1.18f * q, h - .52f * s); path.lineTo(x + .62f * q, h - .03f * s); path.close()
        }
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = block()

    private fun CacheDrawScope.block(): Path {
        val w = size.width; val h = size.height; val u = 1.dp.toPx()
        return cuts(
            11 * u, 1.2f * u, .38f * w, 0f, w - 9 * u, 1.4f * u, w, 10 * u, w - 1.4f * u, .6f * h, w, h - 8 * u, w - 12 * u, h,
            .58f * w, h - 1.4f * u, 8 * u, h, 0f, h - 11 * u, 1.4f * u, .4f * h, 0f, 8 * u,
        )
    }

    /** Straight cuts through these x, y pairs. */
    private fun cuts(vararg xy: Float): Path = Path().apply {
        moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
        close()
    }

    private const val WIDE = 60
    private const val SOLID = .9f
}
