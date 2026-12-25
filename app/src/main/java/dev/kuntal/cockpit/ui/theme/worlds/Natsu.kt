package dev.kuntal.cockpit.ui.theme.worlds

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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

/** Natsu: a painted summer in the country, light by day. Vermilion is the one main colour; morning-glory violet only ever warns. */
internal val NatsuPalette = Palette(
    bg = Color(0xFFD8CDA2), s1 = Color(0xFFE8DFBF), s2 = Color(0xFFDACFA4), s3 = Color(0xFFCBBD88),
    text = Color(0xFF141B33), dim = Color(0xFF43442F),
    blue = Color(0xFF2E5C86), sky = Color(0xFF1D5380), cyan = Color(0xFF0F6073),
    accent = Color(0xFFB02D12), onAccent = Color(0xFFFFF3DC),
    warn = Color(0xFF64249A), onWarn = Color(0xFFFFF3DC),
    hair = Color(0x33 shl 24 or 0x141B33), hairSoft = Color(0x1A shl 24 or 0x141B33),
    fordMark = false,
    skin = Skin("Natsu", CoatShape, font = CockpitFonts.ZenMaru, wide = true, icons = R.raw.na_icons, art = NatsuArt, scene = NatsuScene,
        night = { NatsuNight }),
)

private val NatsuArt get() = SkinArt(
    R.drawable.na_emblem, SkinArt.Figures(R.drawable.na_hero, R.drawable.na_wide, R.drawable.na_standby),
    SkinArt.Boot(R.drawable.na_boot_a, R.drawable.na_boot_b),
    SkinArt.Gauge(R.drawable.na_dial, R.drawable.na_needle, needleLen = 165f),
    SkinArt.Scenery(
        R.drawable.na_scene, R.drawable.na_tone, R.drawable.na_corner, R.drawable.na_border,
    ),
    SkinArt.Badges(
        R.drawable.na_heat, R.drawable.na_battery, R.drawable.na_fuel,
        R.drawable.na_route, R.drawable.na_phone, R.drawable.na_camera,
    ),
    SkinArt.Companion(R.drawable.na_meg_idle, R.drawable.na_meg_listen, R.drawable.na_meg_think, R.drawable.na_meg_talk),
)

private val NatsuScene get() = SceneArt(SceneLayout.Vista, R.drawable.na_back, R.drawable.na_fore)
private val NatsuNightScene get() = SceneArt(SceneLayout.Vista, R.drawable.na_back_night, R.drawable.na_fore_night, dark = true)

/** The same place after dark. */
private val NatsuNight: Palette by lazy {
    Palette(
        bg = Color(0xFF0E1838), s1 = Color(0xFF1A2C52), s2 = Color(0xFF233963), s3 = Color(0xFF2D4776),
        text = Color(0xFFFBF0DC), dim = Color(0xFFBBC8DE),
        blue = Color(0xFF6787C0), sky = Color(0xFFA6D0EC), cyan = Color(0xFF6CCFDA),
        accent = Color(0xFFFF8A62), onAccent = Color(0xFF200C08),
        warn = Color(0xFFFFD648), onWarn = Color(0xFF1E1604),
        hair = Color(0x2E shl 24 or 0xFBF0DC), hairSoft = Color(0x17 shl 24 or 0xFBF0DC),
        fordMark = false,
        skin = Skin("Natsu", CoatShape, font = CockpitFonts.ZenMaru, wide = true, icons = R.raw.na_icons, art = NatsuNightArt, scene = NatsuNightScene),
    )
}

private val NatsuNightArt get() = SkinArt(
    R.drawable.na_emblem, SkinArt.Figures(R.drawable.na_hero, R.drawable.na_wide, R.drawable.na_standby),
    SkinArt.Boot(R.drawable.na_boot_a, R.drawable.na_boot_b),
    SkinArt.Gauge(R.drawable.na_dial_night, R.drawable.na_needle, needleLen = 165f),
    SkinArt.Scenery(
        R.drawable.na_scene_night, R.drawable.na_tone_night, R.drawable.na_corner_night, R.drawable.na_border_night,
    ),
    SkinArt.Badges(
        R.drawable.na_heat, R.drawable.na_battery, R.drawable.na_fuel,
        R.drawable.na_route, R.drawable.na_phone, R.drawable.na_camera,
    ),
    SkinArt.Companion(R.drawable.na_meg_idle, R.drawable.na_meg_listen, R.drawable.na_meg_think, R.drawable.na_meg_talk),
)

/** Natsu: poster paint. One coat of a wide flat brush for a card, split at the right where the bristles lifted; bars are short leaning dabs. */
internal object CoatShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit = coat(fill, p, lick = .8f)

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        if (fill.alpha > SOLID) return coat(fill, p, lick = if (fill == p.accent) .35f else .6f)
        return outlined(patch(), fill, if (line != Color.Transparent) line else p.hair, 1.5.dp.toPx())
    }

    /** The undercoat a little lower, the colour, and a lick of light along the top that dries out on the way. */
    private fun CacheDrawScope.coat(fill: Color, p: Palette, lick: Float): DrawScope.() -> Unit {
        val patch = patch(); val dx = 2.dp.toPx(); val dy = 4.dp.toPx(); val under = p.blue.copy(alpha = .42f)
        val w = size.width; val u = 1.dp.toPx(); val r = radius(); val end = w * (.55f + .2f * drift(3, seed()))
        val light = Path().apply {
            moveTo(r, 1.2f * u); quadraticTo(end * .5f, .5f * u, end, 1.6f * u); lineTo(end - 14 * u, 2.8f * u); lineTo(end - 4 * u, 3.4f * u)
            quadraticTo(end * .5f, 3.6f * u, r * .75f, 4.6f * u); close()
        }
        val pale = lerp(fill.copy(alpha = 1f), Color.White, .75f).copy(alpha = if (p.bg.luminance() > .3f) lick else lick * .3f)
        return { translate(dx, dy) { drawPath(patch, under) }; drawPath(patch, fill); drawPath(light, pale) }
    }

    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val pitch = maxOf(.8f * h, 8.dp.toPx()); val n = (size.width / pitch).roundToInt().coerceAtLeast(1); val step = size.width / n
        val dab = step * if (lit) .74f else .28f; val lean = h * if (lit) .22f else .09f
        val top = if (lit) 0f else h * .3f; val foot = if (lit) h else h * .7f
        path.rewind()
        for (i in 0 until n) {
            val x = i * step + if (lit) 0f else step * .3f
            if ((i + .5f) * step < a || (i + .5f) * step > b) continue
            path.moveTo(x + lean, top); path.lineTo(x + lean + dab, top); path.lineTo(x + dab, foot); path.lineTo(x, foot); path.close()
        }
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = patch()

    private fun CacheDrawScope.seed() = size.width.roundToInt() * 3 + size.height.roundToInt()
    private fun CacheDrawScope.radius() = min(16.dp.toPx(), min(size.width, size.height) * .26f)

    private fun CacheDrawScope.patch(): Path {
        val w = size.width; val h = size.height; val r = radius(); val u = 1.dp.toPx(); val s = seed()
        fun bow(i: Int) = 3 * u * drift(i, s)
        val split = h * (.5f + .1f * drift(9, s)); val deep = min(5 * u, w * .04f)
        return Path().apply {
            moveTo(r, 0f); quadraticTo(w / 2, bow(0), w - r, 0f); quadraticTo(w, 0f, w, r)
            lineTo(w + u, split); lineTo(w - deep, split + 2.8f * u); lineTo(w + 1.5f * u, split + 4.8f * u); lineTo(w, h - r)
            quadraticTo(w, h, w - r, h); quadraticTo(w / 2, h + bow(1), r, h); quadraticTo(0f, h, 0f, h - r)
            quadraticTo(bow(2) * .5f, h / 2, 0f, r); quadraticTo(0f, 0f, r, 0f); close()
        }
    }

    private const val SOLID = .9f
}
