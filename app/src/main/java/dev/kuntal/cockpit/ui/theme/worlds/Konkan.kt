package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import dev.kuntal.cockpit.ui.theme.drift
import dev.kuntal.cockpit.ui.theme.outlined
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Konkan: a coast road, screen-printed on unbleached paper. Laterite red is the one main colour; kokum purple is kept for warnings. */
internal val KonkanPalette = Palette(
    bg = Color(0xFFE3D3AE), s1 = Color(0xFFF0E2C2), s2 = Color(0xFFE6D4A9), s3 = Color(0xFFD9C28D),
    text = Color(0xFF14202B), dim = Color(0xFF474334),
    blue = Color(0xFF1D4A63), sky = Color(0xFF1F5A66), cyan = Color(0xFF1B665A),
    accent = Color(0xFFA93419), onAccent = Color(0xFFFBF1DC),
    warn = Color(0xFF96124F), onWarn = Color(0xFFFFF3E0),
    hair = Color(0x38 shl 24 or 0x14202B), hairSoft = Color(0x1D shl 24 or 0x14202B),
    fordMark = false,
    skin = Skin("Konkan", PrintShape, font = CockpitFonts.Righteous, wide = true, icons = R.raw.kk_icons, art = KonkanArt, scene = KonkanScene,
        night = { KonkanNight }),
)

private val KonkanArt get() = SkinArt(
    R.drawable.kk_emblem, SkinArt.Figures(R.drawable.kk_hero, R.drawable.kk_wide, R.drawable.kk_standby, framed = true,
        moon = SkinArt.Moon(232f, 169f, 63f, Color(0xFF1E3850)),
    ),
    SkinArt.Boot(R.drawable.kk_boot_a, R.drawable.kk_boot_b),
    SkinArt.Gauge(R.drawable.kk_dial, R.drawable.kk_needle, needleLen = 140f),
    SkinArt.Scenery(
        R.drawable.kk_scene, R.drawable.kk_tone, R.drawable.kk_corner, R.drawable.kk_border,
    ),
    SkinArt.Badges(
        R.drawable.kk_heat, R.drawable.kk_battery, R.drawable.kk_fuel,
        R.drawable.kk_route, R.drawable.kk_phone, R.drawable.kk_camera,
    ),
    SkinArt.Companion(R.drawable.kk_meg_idle, R.drawable.kk_meg_listen, R.drawable.kk_meg_think, R.drawable.kk_meg_talk),
)

private val KonkanScene get() = SceneArt(SceneLayout.Leap, R.drawable.kk_back, R.drawable.kk_fore)
private val KonkanNightScene get() = SceneArt(SceneLayout.Leap, R.drawable.kk_back_night, R.drawable.kk_fore_night, dark = true)

/** The same place after dark. */
private val KonkanNight: Palette by lazy {
    Palette(
        bg = Color(0xFF0C1D2E), s1 = Color(0xFF17334C), s2 = Color(0xFF1F4059), s3 = Color(0xFF284F69),
        text = Color(0xFFE2D8C2), dim = Color(0xFFB0BFBC),
        blue = Color(0xFF5E93AE), sky = Color(0xFF98C4B8), cyan = Color(0xFF62BCA3),
        accent = Color(0xFFE5835F), onAccent = Color(0xFF1A0F0A),
        warn = Color(0xFFFFCB45), onWarn = Color(0xFF1C1404),
        hair = Color(0x33 shl 24 or 0xF1E3C3), hairSoft = Color(0x1A shl 24 or 0xF1E3C3),
        fordMark = false,
        skin = Skin("Konkan", PrintShape, font = CockpitFonts.Righteous, wide = true, icons = R.raw.kk_icons, art = KonkanNightArt, scene = KonkanNightScene),
    )
}

private val KonkanNightArt get() = SkinArt(
    R.drawable.kk_emblem, SkinArt.Figures(R.drawable.kk_hero, R.drawable.kk_wide, R.drawable.kk_standby, framed = true,
        moon = SkinArt.Moon(232f, 169f, 63f, Color(0xFF1E3850)),
    ),
    SkinArt.Boot(R.drawable.kk_boot_a, R.drawable.kk_boot_b),
    SkinArt.Gauge(R.drawable.kk_dial_night, R.drawable.kk_needle, needleLen = 140f),
    SkinArt.Scenery(
        R.drawable.kk_scene_night, R.drawable.kk_tone_night, R.drawable.kk_corner_night, R.drawable.kk_border_night,
    ),
    SkinArt.Badges(
        R.drawable.kk_heat, R.drawable.kk_battery, R.drawable.kk_fuel,
        R.drawable.kk_route, R.drawable.kk_phone, R.drawable.kk_camera,
    ),
    SkinArt.Companion(R.drawable.kk_meg_idle, R.drawable.kk_meg_listen, R.drawable.kk_meg_think, R.drawable.kk_meg_talk),
)

/** Konkan: a screen print. Every surface is a block cut with a knife, over a second ink pulled a little out of register. */
internal object PrintShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit = printed(block(), fill, p.blue.copy(alpha = .55f), 3.dp.toPx())

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        val b = block()
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        if (fill.alpha > .9f) return printed(b, fill, p.blue.copy(alpha = .6f), 2.5.dp.toPx())
        return outlined(b, fill, if (line != Color.Transparent) line else p.hair, 1.5.dp.toPx())
    }

    private fun printed(b: Path, fill: Color, second: Color, off: Float): DrawScope.() -> Unit =
        { translate(off, off * 1.15f) { drawPath(b, second) }; drawPath(b, fill) }

    /** Kerb stones: the lit ones full height and a little askew, the rest low. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val pitch = STONE.dp.toPx(); val gap = 3.dp.toPx()
        val top = if (lit) 0f else h * .33f; val foot = if (lit) h else h * .67f
        path.rewind()
        var i = (a / pitch).toInt()
        while (i * pitch < b) {
            val l = maxOf(a, i * pitch); val r = min(b, (i + 1) * pitch - gap); val s = drift(i, 3) * 1.2.dp.toPx()
            if (r - l > gap) {
                path.moveTo(l, top); path.lineTo(r, top + abs(s) * .5f)
                path.lineTo((r + s).coerceAtMost(b), foot); path.lineTo((l + s).coerceAtLeast(a), foot); path.close()
            }
            i++
        }
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = block()

    /** Four corners nicked at 45 degrees, and one point in each long edge that drifts. */
    private fun CacheDrawScope.block(): Path {
        val w = size.width; val h = size.height; val seed = w.roundToInt() * 7 + h.roundToInt(); val u = 1.dp.toPx(); val m = min(h * .12f, 8 * u)
        fun nick(i: Int) = m * (.75f + .25f * drift(i, seed))
        fun d(i: Int) = 1.4f * u * drift(i + 8, seed)
        return Path().apply {
            moveTo(nick(0), 0f); lineTo(w * .5f, d(0)); lineTo(w - nick(1), 0f); lineTo(w, nick(2)); lineTo(w + d(1), h * .5f); lineTo(w, h - nick(3))
            lineTo(w - nick(4), h); lineTo(w * .52f, h + d(2)); lineTo(nick(5), h); lineTo(0f, h - nick(6)); lineTo(d(3), h * .4f); lineTo(0f, nick(7))
            close()
        }
    }

    private const val STONE = 20
}
