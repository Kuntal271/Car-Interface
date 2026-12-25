package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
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
import dev.kuntal.cockpit.ui.theme.chamfered
import dev.kuntal.cockpit.ui.theme.outlined
import dev.kuntal.cockpit.ui.theme.scooped
import kotlin.math.min

/** Jantar: an open-air observatory engraved in brass on night-blue enamel. Vermilion is the one thing to press, blued steel is data. */
internal val JantarPalette = Palette(
    bg = Color(0xFF070C1A), s1 = Color(0xFF0F1A33), s2 = Color(0xFF182748), s3 = Color(0xFF263B69),
    text = Color(0xFFF7EFDA), dim = Color(0xFFA9B6D3),
    blue = Color(0xFF5675BC), sky = Color(0xFFE3BC69), cyan = Color(0xFF86B9F2),
    accent = Color(0xFFF2542D), onAccent = Color(0xFF160905),
    warn = Color(0xFFFFE45C), onWarn = Color(0xFF1A1503),
    hair = Color(0x6B shl 24 or 0xC99C4E), hairSoft = Color(0x37 shl 24 or 0xC99C4E),
    fordMark = false,
    skin = Skin("Jantar", EngravedShape, font = CockpitFonts.Philosopher, wide = true, icons = R.raw.jt_icons, art = JantarArt, scene = JantarScene),
)

private val JantarArt get() = SkinArt(
    R.drawable.jt_emblem, SkinArt.Figures(R.drawable.jt_hero, R.drawable.jt_wide, R.drawable.jt_standby),
    SkinArt.Boot(R.drawable.jt_boot_a, R.drawable.jt_boot_b),
    SkinArt.Gauge(R.drawable.jt_dial, R.drawable.jt_needle, needleLen = 170f),
    SkinArt.Scenery(
        R.drawable.jt_scene, R.drawable.jt_tone, R.drawable.jt_corner, R.drawable.jt_border,
    ),
    SkinArt.Badges(
        R.drawable.jt_heat, R.drawable.jt_battery, R.drawable.jt_fuel,
        R.drawable.jt_route, R.drawable.jt_phone, R.drawable.jt_camera,
    ),
    SkinArt.Companion(R.drawable.jt_meg_idle, R.drawable.jt_meg_listen, R.drawable.jt_meg_think, R.drawable.jt_meg_talk),
)

private val JantarScene get() = SceneArt(SceneLayout.Halo, R.drawable.jt_back, R.drawable.jt_fore)

/** Jantar: engraved brass and enamel. Corners step in by a quarter circle; keys carry one cut groove; bars are divided scales with an index. */
internal object EngravedShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val r = min((if (size.minDimension < ORNATE.dp.toPx()) 11 else 19).dp.toPx(), size.minDimension * .16f)
        return outlined(scooped(0f, r, bow = 0f), fill, p.hair, 1.6.dp.toPx())
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        val w = size.width; val h = size.height; val c = min(12.dp.toPx(), h * .21f); val i = min(5.5.dp.toPx(), h * .1f)
        val plate = chamfered(0f, c)
        val groove = Path().apply { moveTo(c * 1.3f, h - i); lineTo(w - c - i * .4f, h - i); lineTo(w - i, h - c - i * .4f); lineTo(w - i, c * 1.3f) }
        val cut = Stroke(1.8.dp.toPx()); val ring = Stroke(1.6.dp.toPx())
        val main = fill == p.accent
        val edge = if (line != Color.Transparent) line else if (main) Color.Transparent else p.hair.copy(alpha = p.hair.alpha * .7f)
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val engraved = if (main) p.onAccent.copy(alpha = .5f) else p.hair.copy(alpha = p.hair.alpha * .8f)
        return {
            drawPath(plate, fill)
            if (edge != Color.Transparent) drawPath(plate, edge, style = ring)
            drawPath(groove, engraved, style = cut)
        }
    }

    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val u = 1.dp.toPx()
        if (!lit) {
            drawRect(color, Offset(a, h - 2 * u), Size(b - a, 2 * u))
            val gap = DIVISION * u
            var i = 0
            while (a + i * gap < b) { val t = h * if (i % FIFTH == 0) .8f else .42f; drawRect(color, Offset(a + i * gap, h - t), Size(1.8f * u, t)); i++ }
            return
        }
        drawRect(color, Offset(a, h * .2f), Size(b - a, h * .8f))
        if (b - a < h) return
        drawRect(Color.Black.copy(alpha = .5f), Offset(a + 3 * u, h * .72f), Size((b - a) * .7f, 1.6f * u))
        // the index: a roof-topped slip of the same colour, cut free of the fill
        drawRect(Color.Black.copy(alpha = .6f), Offset(b - 9 * u, 0f), Size(2 * u, h))
        path.rewind(); path.moveTo(b - 7 * u, h * .16f); path.lineTo(b - 3.5f * u, 0f); path.lineTo(b, h * .16f); path.lineTo(b, h)
        path.lineTo(b - 7 * u, h); path.close()
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = scooped(0f, 19.dp.toPx(), bow = 0f)
    private const val DIVISION = 10
    private const val FIFTH = 5
    private const val ORNATE = 160
}
