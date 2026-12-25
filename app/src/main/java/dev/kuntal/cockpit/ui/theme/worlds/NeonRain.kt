package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import dev.kuntal.cockpit.ui.theme.rounded
import kotlin.math.min

/** Neon Rain: a hillside city by the river, just after the rain. Coral is the one main colour, mint is data, lemon warns. */
internal val NeonRainPalette = Palette(
    bg = Color(0xFF0D0E22), s1 = Color(0xFF1A1735), s2 = Color(0xFF282148), s3 = Color(0xFF472C66),
    text = Color(0xFFFFF2E4), dim = Color(0xFFC6B6D0),
    blue = Color(0xFF6672D6), sky = Color(0xFFFFBFAE), cyan = Color(0xFF5CE0B6),
    accent = Color(0xFFFF6078), onAccent = Color(0xFF2B0413),
    warn = Color(0xFFFFE05A), onWarn = Color(0xFF241A00),
    hair = Color(0x29 shl 24 or 0xFFF2E4), hairSoft = Color(0x15 shl 24 or 0xFFF2E4),
    fordMark = false,
    skin = Skin("Neon Rain", SignShape, font = CockpitFonts.Rounded, wide = true, icons = R.raw.nr_icons, art = NeonRainArt, scene = NeonRainScene),
)

private val NeonRainArt get() = SkinArt(
    R.drawable.nr_emblem, SkinArt.Figures(R.drawable.nr_hero, R.drawable.nr_wide, R.drawable.nr_standby),
    SkinArt.Boot(R.drawable.nr_boot_a, R.drawable.nr_boot_b),
    SkinArt.Gauge(R.drawable.nr_dial, R.drawable.nr_needle, needleLen = 150f),
    SkinArt.Scenery(
        R.drawable.nr_scene, R.drawable.nr_tone, R.drawable.nr_corner, R.drawable.nr_border,
    ),
    SkinArt.Badges(
        R.drawable.nr_heat, R.drawable.nr_battery, R.drawable.nr_fuel,
        R.drawable.nr_route, R.drawable.nr_phone, R.drawable.nr_camera,
    ),
    SkinArt.Companion(R.drawable.nr_meg_idle, R.drawable.nr_meg_listen, R.drawable.nr_meg_think, R.drawable.nr_meg_talk),
)

private val NeonRainScene get() = SceneArt(SceneLayout.Leap, R.drawable.nr_back, R.drawable.nr_fore)

/** Neon Rain: sign boxes on a wet street. An unlit tube with one gap runs round the corner of a card, and every light is mirrored below it in blades. */
internal object SignShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val w = size.width; val h = size.height; val u = 1.dp.toPx(); val r = min(16 * u, min(w, h) * .3f)
        val box = rounded(r); val ink = lerp(p.bg, Color.Black, .4f); val rim = Stroke(3 * u); val glass = lerp(p.s3, p.blue, .3f)
        val tube = Path().apply {
            moveTo(1.5f * u, h * .62f); lineTo(1.5f * u, r); quadraticTo(1.5f * u, 1.5f * u, r, 1.5f * u); lineTo(w * .44f, 1.5f * u)
            moveTo(w * .44f + 14 * u, 1.5f * u); lineTo(w * .44f + 26 * u, 1.5f * u)
        }
        val round = Stroke(3 * u, cap = StrokeCap.Round); val wet = p.s3.copy(alpha = .55f); val blades = Path()
        blades.blade(w * .16f, w * .86f, h + 4 * u, 3 * u); blades.blade(w * .3f, w * .66f, h + 8.5f * u, 2.4f * u)
        return { drawPath(box, ink, style = rim); drawPath(box, fill); drawPath(tube, glass, style = round); drawPath(blades, wet) }
    }

    /** The face stands five above its lip, with a glint that has the same gap. */
    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val w = size.width; val h = size.height; val u = 1.dp.toPx(); val r = min(15 * u, min(w, h) * .3f); val corner = CornerRadius(r)
        val main = fill == p.accent; val lip = if (main) lerp(p.accent, Color.Black, .4f) else lerp(p.bg, Color.Black, .4f)
        val glint = if (main) lerp(p.accent, Color.White, .65f) else lerp(p.s3, p.blue, .3f); val ring = Stroke(1.5f * u)
        val drop = if (fill.alpha > SOLID) 4 * u else 0f; val end = maxOf(r, w * .5f)
        return {
            if (drop > 0) drawRoundRect(lip, cornerRadius = corner)
            drawRoundRect(fill, size = Size(w, h - drop), cornerRadius = corner)
            if (drop > 0 && w > WIDE * u) {
                drawLine(glint, Offset(r, 4 * u), Offset(end, 4 * u), 2.4f * u, StrokeCap.Round)
                drawLine(glint, Offset(end + 9 * u, 4 * u), Offset(end + 15 * u, 4 * u), 2.4f * u, StrokeCap.Round)
            }
            if (line != Color.Transparent) drawRoundRect(line, Offset(u, u), Size(w - 2 * u, h - drop - 2 * u), corner, style = ring)
        }
    }

    /** A lit tube with a pale core and its light on the wet below; the rest is thin dark glass, and the gap between them marks the value. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val y = h * .36f; val t = h * .56f
        if (!lit) {
            val x = if (a > 0f) a + t * .9f else a + t * .3f
            if (b - x > t) drawLine(color, Offset(x, y), Offset(b - t * .3f, y), t * .6f, StrokeCap.Round)
            return
        }
        val x0 = a + t / 2; val x1 = maxOf(x0 + 1f, b - t / 2)
        drawLine(color, Offset(x0, y), Offset(x1, y), t, StrokeCap.Round)
        if (x1 - x0 > t) drawLine(
            Color.White.copy(alpha = .6f), Offset(x0 + t * .2f, y - t * .14f), Offset(x1 - t * .3f, y - t * .14f), t * .24f, StrokeCap.Round)
        val l = b - a
        path.rewind(); path.blade(a + l * .04f, a + l * .98f, h * .74f, h * .13f); drawPath(path, color.copy(alpha = color.alpha * .5f))
        path.rewind(); path.blade(a + l * .2f, a + l * .8f, h * .92f, h * .1f); drawPath(path, color.copy(alpha = color.alpha * .28f))
    }

    override fun CacheDrawScope.page(): Path = rounded(16.dp.toPx())

    /** A thin slice of light with pointed ends. */
    private fun Path.blade(x0: Float, x1: Float, y: Float, h: Float) {
        val m = y + h / 2; val l = x1 - x0
        moveTo(x0, m); cubicTo(x0 + .12f * l, y - .17f * h, x1 - .2f * l, y - .17f * h, x1, m)
        cubicTo(x1 - .2f * l, y + 1.17f * h, x0 + .12f * l, y + 1.17f * h, x0, m); close()
    }

    private const val WIDE = 60
    private const val SOLID = .9f
}
