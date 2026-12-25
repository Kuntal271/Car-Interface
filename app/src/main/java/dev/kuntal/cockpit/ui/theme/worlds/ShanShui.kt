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
import dev.kuntal.cockpit.ui.theme.outlined
import kotlin.math.min

/** Shan Shui: mineral colour and gold line on dark silk. Cinnabar is the one main colour, malachite is data, pale orpiment yellow warns. */
internal val ShanShuiPalette = Palette(
    bg = Color(0xFF16130C), s1 = Color(0xFF221D12), s2 = Color(0xFF302919), s3 = Color(0xFF4B3F22),
    text = Color(0xFFF4E9CD), dim = Color(0xFFC3AE82),
    blue = Color(0xFF3F82BE), sky = Color(0xFFDDB566), cyan = Color(0xFF5CC795),
    accent = Color(0xFFE8553A), onAccent = Color(0xFF1A0703),
    warn = Color(0xFFFFE27A), onWarn = Color(0xFF1D1604),
    hair = Color(0x47 shl 24 or 0xD9AE5F), hairSoft = Color(0x24 shl 24 or 0xD9AE5F),
    fordMark = false,
    skin = Skin("Shan Shui", ScrollShape, font = CockpitFonts.Overlock, wide = true, icons = R.raw.ss_icons, art = ShanShuiArt, scene = ShanShuiScene),
)

private val ShanShuiArt get() = SkinArt(
    R.drawable.ss_emblem, SkinArt.Figures(R.drawable.ss_hero, R.drawable.ss_wide, R.drawable.ss_standby,
        moon = SkinArt.Moon(451.5f, 150f, 74f, Color(0xFF2C3A4C)),
    ),
    SkinArt.Boot(R.drawable.ss_boot_a, R.drawable.ss_boot_b),
    SkinArt.Gauge(R.drawable.ss_dial, R.drawable.ss_needle, needleLen = 150f),
    SkinArt.Scenery(
        R.drawable.ss_scene, R.drawable.ss_tone, R.drawable.ss_corner, R.drawable.ss_border, at = SkinArt.Corners.TopRight,
    ),
    SkinArt.Badges(
        R.drawable.ss_heat, R.drawable.ss_battery, R.drawable.ss_fuel,
        R.drawable.ss_route, R.drawable.ss_phone, R.drawable.ss_camera,
    ),
    SkinArt.Companion(R.drawable.ss_meg_idle, R.drawable.ss_meg_listen, R.drawable.ss_meg_think, R.drawable.ss_meg_talk),
)

private val ShanShuiScene get() = SceneArt(SceneLayout.Halo, R.drawable.ss_back, R.drawable.ss_fore)

/** Shan Shui: cards are opened scrolls, an azurite roller on the left and a gold stroke that thins out to the right; keys and bars are one brush stroke. */
internal object ScrollShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val u = 1.dp.toPx(); val h = size.height; val silk = silk(); val head = thread(1.5f * u, -1); val foot = thread(h - 1.5f * u, 1)
        if (size.width < ROLLED * u || h < ROLLED * u) return { drawPath(silk, fill); drawPath(head, p.sky); drawPath(foot, p.sky, alpha = .7f) }
        val roll = lerp(p.blue, Color.Black, .22f); val lit = lerp(p.blue, Color.White, .28f); val shade = lerp(p.blue, Color.Black, .55f)
        val knob = lerp(p.cyan, Color.Black, .22f); val gold = lerp(p.sky, Color.White, .4f)
        return {
            drawPath(silk, fill); drawPath(head, p.sky); drawPath(foot, p.sky, alpha = .7f)
            for (y in floatArrayOf(-4 * u, h + 4 * u)) drawOval(knob, Offset(-1.5f * u, y - 4 * u), Size(12 * u, 8 * u))
            drawRect(roll, Offset.Zero, Size(9 * u, h)); drawRect(lit, Offset(1.5f * u, 0f), Size(2.5f * u, h))
            drawRect(shade, Offset(7.5f * u, 0f), Size(1.5f * u, h))
            for (y in floatArrayOf(5 * u, h - 6.6f * u)) drawRect(gold, Offset(0f, y), Size(9 * u, 1.6f * u))
        }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val w = size.width; val h = size.height; val u = 1.dp.toPx(); val dab = dab(); val main = fill == p.accent
        if (fill.alpha <= SOLID) return outlined(dab, fill, if (line != Color.Transparent) line else p.hair, 1.5f * u)
        val deep = if (main) 7 * u else 2.6f * u
        val base = if (main) lerp(p.accent, Color.Black, .32f) else p.sky.copy(alpha = if (fill == p.s3) 1f else .55f)
        val foot = Path().apply { moveTo(2 * u, h - deep); quadraticTo(w * .4f, h - deep + 2 * u, w - 3 * u, h - deep); lineTo(w - u, h - 3 * u)
        quadraticTo(w / 2, h + u, u, h - u); close() }
        val sheen = Path().apply { moveTo(9 * u, 7 * u); quadraticTo(w * .4f, 3 * u, w * .8f, 5 * u); quadraticTo(w * .4f, 6 * u, 10 * u, 11 * u); close() }
        val ring = Stroke(1.5f * u); val light = lerp(p.accent, Color.White, .3f)
        return {
            drawPath(dab, fill); drawPath(foot, base)
            if (main) drawPath(sheen, light)
            if (line != Color.Transparent) drawPath(dab, line, style = ring)
        }
    }

    /** A loaded brush travelling along a thread with knots in it. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val u = 1.dp.toPx(); val y = h / 2
        if (!lit) {
            drawLine(color, Offset(a, y), Offset(b, y), 1.4f * u)
            var x = a + 16 * u
            while (x < b) { drawCircle(color, 1.8f * u, Offset(x, y)); x += 16 * u }
            return
        }
        val k = h / 20f; val l = b - a; val tip = min(16 * k, l * .4f); val head = min(18 * k, l * .4f)
        path.rewind(); path.moveTo(a, 11 * k); path.cubicTo(a + head * .06f, 3 * k, a + head * .5f, k, a + head, 3.5f * k)
        path.quadraticTo(a + l * .55f, 5 * k, b - tip, 5.5f * k); path.quadraticTo(b - tip * .25f, 7 * k, b + 5 * k, 10 * k)
        path.quadraticTo(b - tip * .35f, 14 * k, b - tip, 15 * k); path.quadraticTo(a + l * .5f, 16.5f * k, a + head, 17 * k)
        path.cubicTo(a + head * .5f, 20 * k, a + head * .06f, 18 * k, a, 11 * k); path.close()
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = silk()

    private fun CacheDrawScope.silk(): Path {
        val w = size.width; val h = size.height; val u = 1.dp.toPx()
        return Path().apply {
            moveTo(3 * u, 2 * u); quadraticTo(w / 2, 0f, w - u, 1.5f * u); quadraticTo(w - 3 * u, h / 2, w, h - u)
            quadraticTo(w / 2, h + u, 3 * u, h - 2 * u); close()
        }
    }

    /** One gold stroke from the roller, thick there and gone at the right edge. */
    private fun CacheDrawScope.thread(y: Float, side: Int): Path {
        val w = size.width; val u = 1.dp.toPx()
        return Path().apply { moveTo(6 * u, y - 1.5f * u); quadraticTo(w * .35f, y - 1.6f * u, w, y)
        quadraticTo(w * .35f, y + 1.4f * u + side * .4f * u, 6 * u, y + 1.7f * u); close() }
    }

    private fun CacheDrawScope.dab(): Path {
        val w = size.width; val h = size.height; val u = 1.dp.toPx()
        return Path().apply {
            moveTo(3 * u, 4 * u); quadraticTo(w / 2, -u, w - 2 * u, 2 * u); quadraticTo(w - 6 * u, h / 2, w - u, h - 3 * u)
            quadraticTo(w / 2, h + u, u, h - u); quadraticTo(7 * u, h / 2, 3 * u, 4 * u); close()
        }
    }

    private const val ROLLED = 88
    private const val SOLID = .9f
}
