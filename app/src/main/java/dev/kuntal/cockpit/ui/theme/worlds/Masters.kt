package dev.kuntal.cockpit.ui.theme.worlds

import androidx.annotation.DrawableRes
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.R
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.SceneArt
import dev.kuntal.cockpit.ui.theme.SceneLayout
import dev.kuntal.cockpit.ui.theme.Skin
import dev.kuntal.cockpit.ui.theme.SkinShape

/*
 * The Masters: real works from museums' open collections (and one photograph by the Webb telescope), each filling Home, with colours taken
 * from it. The museums give all of them free for any use; who made each and where it hangs is in NOTICE.md and art/masters/credits.md.
 */

/** Armor (Gusoku): Samurai armour, Japan, 18th century. */
internal val SunCrestPalette = master(
    "Sun Crest", CockpitFonts.Kaisei, SceneLayout.Halo, R.drawable.mp_suncrest,
    0x07080B, 0x0E0F15, 0x161821, 0x222532, 0xF6F4EE, 0xAEB3BD, 0x6E93AA,
    0xA9CFE0, 0x86C3DE, 0xEDAA2F, 0x07080B, 0xFF6B4A, 0x07080B,
)

/** Recovering the Stolen Jewel from the Palace of the Dragon King: Kuniyoshi, Japan, 1853. */
internal val DragonTidePalette = master(
    "Dragon Tide", CockpitFonts.Young, SceneLayout.Leap, R.drawable.mp_dragontide,
    0x050E0E, 0x091A1A, 0x0E2929, 0x173D3D, 0xF3F5EA, 0xA9BFB9, 0x4F9C9A,
    0x9CDCD2, 0x6BD1CC, 0xF47E5E, 0x050E0E, 0xF4CB45, 0x050E0E,
)

/** Armor for Man and Horse with Völs-Colonna Arms: Armour, Italy, about 1575. */
internal val IronKnightPalette = master(
    "Iron Knight", CockpitFonts.Philosopher, SceneLayout.Leap, R.drawable.mp_ironknight,
    0x0B0908, 0x14110F, 0x201B17, 0x302A24, 0xF7F3EE, 0xB9B1A8, 0x8C8F99,
    0xC6CDD4, 0xA6C3D4, 0xFF5F5C, 0x0B0908, 0xF2C24E, 0x0B0908,
)

/** "Cosmic Cliffs" in the Carina Nebula (NGC 3324): Carina Nebula. NASA, ESA, CSA, STScI. */
internal val CosmicCliffsPalette = master(
    "Cosmic Cliffs", CockpitFonts.Righteous, SceneLayout.Vista, R.drawable.mp_cosmiccliffs,
    0x05070E, 0x090E1A, 0x0E1629, 0x17233D, 0xF4F6FF, 0xA9B4CF, 0x4E86DA,
    0xA9CCFF, 0x62B8FF, 0xF39B4C, 0x05070E, 0xFF7096, 0x05070E,
)

/** Tiger Family: Joseon painter, Korea, late 1800s. */
internal val TigerMountainPalette = master(
    "Tiger Mountain", CockpitFonts.Overlock, SceneLayout.Leap, R.drawable.mp_tigermountain,
    0x0D0906, 0x18110A, 0x261C11, 0x392A1B, 0xFAF0DE, 0xC2B097, 0x8A958A,
    0xCBD3C0, 0x9FCBC2, 0xF7B62C, 0x0D0906, 0xFF7352, 0x0D0906,
)

/** Mount Vesuvius at Midnight: Albert Bierstadt, USA, 1868. */
internal val LavaNightPalette = master(
    "Lava Night", CockpitFonts.Zilla, SceneLayout.Leap, R.drawable.mp_lavanight,
    0x0B0708, 0x160D0E, 0x221517, 0x332123, 0xFBF1EC, 0xBBADAC, 0x74889A,
    0xB5CAD6, 0x92BCD2, 0xFF6B3D, 0x0B0708, 0xFFD75E, 0x0B0708,
)

/** Man’s Audience Robe (Chaofu): Court robe, China, 19th century. */
internal val PearlDragonPalette = master(
    "Pearl Dragon", CockpitFonts.Philosopher, SceneLayout.Halo, R.drawable.mp_pearldragon,
    0x0C0707, 0x160D0E, 0x221516, 0x342022, 0xFAF1E3, 0xBEB0A8, 0x5B8E86,
    0xA9D3C6, 0x79C8B2, 0xE6B65C, 0x0C0707, 0xFF6472, 0x0C0707,
)

/** Wheat Field with Cypresses: Vincent van Gogh, France, 1889. */
internal val WheatStormPalette = master(
    "Wheat Storm", CockpitFonts.Young, SceneLayout.Vista, R.drawable.mp_wheatstorm,
    0x05080E, 0x09101A, 0x0F1928, 0x18273C, 0xF6F6EC, 0xAEBBCB, 0x5486DC,
    0xA9C8F2, 0x68CCC2, 0xF3CF50, 0x05080E, 0xFF7D60, 0x05080E,
)

/** Velvet Textile for a Dragon Robe: Velvet for a robe, China, 17th century. */
internal val RedDragonPalette = master(
    "Red Dragon", CockpitFonts.Overlock, SceneLayout.Leap, R.drawable.mp_reddragon,
    0x0B0807, 0x150F0E, 0x211716, 0x322422, 0xF8F1E2, 0xBDB19F, 0x6A86CC,
    0xB9CBF0, 0x8DB1F0, 0xFF6444, 0x0B0807, 0xE9CB66, 0x0B0807,
)

/** A Horse Frightened by a Lion: George Stubbs, England, 1777. */
internal val WildStallionPalette = master(
    "Wild Stallion", CockpitFonts.Young, SceneLayout.Leap, R.drawable.mp_wildstallion,
    0x08080B, 0x0F1014, 0x171A20, 0x242730, 0xF5F7FB, 0xAAB0BB, 0x7488A6,
    0xC3D0E2, 0x8AB4E4, 0xE6EAF2, 0x08080B, 0xFFAE48, 0x08080B,
)

/** Ghosts of the Taira at Daimotsu Bay: Kuniyoshi, Japan, 1840s. */
internal val GhostSeaPalette = master(
    "Ghost Sea", CockpitFonts.Kaisei, SceneLayout.Leap, R.drawable.mp_ghostsea,
    0x05080D, 0x0A0F19, 0x101827, 0x19263B, 0xF7F1E1, 0xAEB7C6, 0x4F87CE,
    0xA8CBF2, 0x66B6F7, 0xEBD5A2, 0x05080D, 0xFF705E, 0x05080D,
)

/** Moon and Smoke (Enchu no tsuki): Yoshitoshi, Japan, 1886. */
internal val FireWatchPalette = master(
    "Fire Watch", CockpitFonts.Zilla, SceneLayout.Leap, R.drawable.mp_firewatch,
    0x06070C, 0x0B0D17, 0x131624, 0x1D2137, 0xFAF3E2, 0xB7B5B9, 0x6F84C4,
    0xC0CBEC, 0x9DB8F2, 0xF9A636, 0x06070C, 0xFF6658, 0x06070C,
)

/** [inks]: ground, three surfaces, text, labels, lines, icons, data, the main colour and what is written on it, warning and what is written on that. */
private fun master(name: String, font: FontFamily, layout: SceneLayout, @DrawableRes picture: Int, vararg inks: Int): Palette {
    val c = inks.map { Color(0xFF shl 24 or it) }
    return Palette(
        bg = c[0], s1 = c[1], s2 = c[2], s3 = c[3], text = c[4], dim = c[5], blue = c[6], sky = c[7], cyan = c[8],
        accent = c[9], onAccent = c[10], warn = c[11], onWarn = c[12],
        hair = c[4].copy(alpha = .24f), hairSoft = c[4].copy(alpha = .12f),
        fordMark = false, skin = Skin(name, Plate, font = font, scene = SceneArt(layout, picture)),
    )
}

/** A museum's glass: thin edges lit from above, and a gauge that is one fine line with a bright head. The picture does the talking. */
internal object Plate : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit = glass(fill, p.hairSoft, p.hair)

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit =
        glass(fill, if (line == Color.Transparent) p.hairSoft else line, if (fill == p.accent) Color.White.copy(alpha = .55f) else p.hair)

    private fun CacheDrawScope.glass(fill: Color, edge: Color, top: Color): DrawScope.() -> Unit {
        val r = CornerRadius(5.dp.toPx()); val t = 1.dp.toPx(); val inset = t / 2
        val box = Size(size.width - t, size.height - t)
        val light = Brush.horizontalGradient(listOf(Color.Transparent, top, Color.Transparent), 0f, size.width)
        return {
            drawRoundRect(fill, cornerRadius = r)
            drawRoundRect(edge, Offset(inset, inset), box, r, style = Stroke(t))
            drawRect(light, Offset(0f, 0f), Size(size.width, t * 1.6f))
        }
    }

    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height
        if (!lit) return drawRect(color, Offset(a, h * .42f), Size(b - a, h * .16f))
        val head = minOf(h * .28f, b - a)
        drawRect(color, Offset(a, h * .32f), Size(b - a, h * .36f))
        drawRect(color, Offset(b - head, 0f), Size(head, h))
    }

    override fun CacheDrawScope.page(): Path = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(5.dp.toPx()))) }
}
