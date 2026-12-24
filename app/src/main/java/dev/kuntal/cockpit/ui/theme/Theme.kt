package dev.kuntal.cockpit.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.kuntal.cockpit.R
import kotlin.math.min

/** One token set. Colours are never written into screens: they come from here (design spec v2). */
@Immutable
class Palette(
    val bg: Color, val s1: Color, val s2: Color, val s3: Color,
    val text: Color,        // white: measured values and titles
    val dim: Color,         // labels, units, annotation tags
    val blue: Color,        // Ford blue / cobalt: structure
    val sky: Color,         // lighter blue: icons, unlit-segment tint
    val cyan: Color,        // ice-cyan: data fills, links/actions, live indicators
    val accent: Color,      // selected controls
    val onAccent: Color,
    val warn: Color,        // amber: warnings only
    val onWarn: Color,
    val hair: Color,
    val hairSoft: Color,
    val fordMark: Boolean = true,                           // Home header: Ford oval + model name, or the neutral Cockpit mark
    val skin: Skin? = null,                                 // what the look changes besides colours (Skin.kt)
) {
    /** The off segments of every bar, slider and radar arc: as faint as it can be while the scale stays visible (night included). */
    val unlit: Color = sky.copy(alpha = alphaKeeping(sky, s1, UNLIT_ALPHA, UNLIT_FLOOR))

    /** Fill of a secondary (not selected, not primary) pill or button. */
    val chip: Color = sky.copy(alpha = CHIP_ALPHA)

    /** A slider knob or the tach tip: the text colour on a dark look, the accent on a light one (a navy disc on white read as a hole). */
    val knob: Color = if (bg.luminance() > LIGHT_BG) accent else text
}

private const val LIGHT_BG = .5f

private const val UNLIT_ALPHA = .24f
private const val CHIP_ALPHA = .12f

/** WCAG contrast ratio of two opaque colours (1..21). */
fun contrast(a: Color, b: Color): Float {
    val la = a.luminance(); val lb = b.luminance()
    return (maxOf(la, lb) + .05f) / (minOf(la, lb) + .05f)
}

/**
 * Dial: the colours of a car's own instruments. Charcoal, cream markings, and one orange, kept for the needle and for what is
 * selected. Amber is only ever a warning.
 */
val DialPalette = Palette(
    bg = Color(0xFF0F0F0E), s1 = Color(0xFF1B1B19), s2 = Color(0xFF262623), s3 = Color(0xFF32322E),
    text = Color(0xFFF5F2E9), dim = Color(0xFFADA99E),
    blue = Color(0xFF9C988C), sky = Color(0xFFC9C5B8), cyan = Color(0xFFEDE7D6),
    accent = Color(0xFFF2602E), onAccent = Color(0xFF140600),
    warn = Color(0xFFFFC21A), onWarn = Color(0xFF1A1200),
    hair = Color(0x26 shl 24 or 0xF5F2E9), hairSoft = Color(0x14 shl 24 or 0xF5F2E9),
    skin = Skin("Cockpit", backdrop = InstrumentArcs),
)

val FordPalette = Palette(
    bg = Color(0xFF050A14), s1 = Color(0xFF0C1628), s2 = Color(0xFF13213C), s3 = Color(0xFF1A2C50),
    text = Color(0xFFF4F8FF), dim = Color(0xFF93A7CE),
    blue = Color(0xFF2B72FF), sky = Color(0xFF6AA6FF), cyan = Color(0xFF5CD8FF),
    accent = Color(0xFF1F63F0), onAccent = Color(0xFFFFFFFF),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x33 shl 24 or 0x96B4FF), hairSoft = Color(0x1A shl 24 or 0x96B4FF),
    skin = Skin("EcoSport", backdrop = Grille),
)

/**
 * Midnight: the original Cockpit colours (midnight navy, cobalt structure, lime for live data) on the same layout and fonts as Ford.
 * Warnings stay amber so they never read as data. No red.
 */
val MidnightPalette = Palette(
    bg = Color(0xFF05070D), s1 = Color(0xFF0A0F1E), s2 = Color(0xFF101830), s3 = Color(0xFF162244),
    text = Color(0xFFEAF0FF), dim = Color(0xFF8190B8),
    blue = Color(0xFF2457FF), sky = Color(0xFF3D6BFF), cyan = Color(0xFFC8FF00),
    accent = Color(0xFFC8FF00), onAccent = Color(0xFF05070D),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x57 shl 24 or 0x2457FF), hairSoft = Color(0x29 shl 24 or 0x2457FF),
    fordMark = false,
    skin = Skin("Cockpit", backdrop = Contours),
)

/**
 * Daylight: a light look for bright sun, dark navy text on white cards. Links, data and warnings are darker than in the dark looks so
 * they keep 4.5:1 on white. At night it does not just dim (a white screen still glares): [night] switches it to the dark Ford night look.
 */
val DaylightPalette = Palette(
    bg = Color(0xFFE9EEF5), s1 = Color(0xFFFFFFFF), s2 = Color(0xFFEDF1F7), s3 = Color(0xFFE4EAF3),
    text = Color(0xFF0B1830), dim = Color(0xFF4A5A78),
    blue = Color(0xFF2457D6), sky = Color(0xFF3A6FD8), cyan = Color(0xFF007087),     // teal, so data never looks like selection
    accent = Color(0xFF1F5FD6), onAccent = Color(0xFFFFFFFF),
    warn = Color(0xFFA64B07), onWarn = Color(0xFFFFFFFF),
    hair = Color(0x29 shl 24 or 0x1B3A6B), hairSoft = Color(0x17 shl 24 or 0x1B3A6B),
    skin = Skin("EcoSport", backdrop = Rays),
)

/** OLED: true black behind everything (black pixels are off on an OLED panel), no glows, mint data, cobalt selection. */
val OledPalette = Palette(
    bg = Color(0xFF000000), s1 = Color(0xFF0B0B0E), s2 = Color(0xFF131317), s3 = Color(0xFF1D1D23),
    text = Color(0xFFF2F2F5), dim = Color(0xFF9C9CA8),
    blue = Color(0xFF3D7BFF), sky = Color(0xFF9AA8C8), cyan = Color(0xFF4FE3C1),
    accent = Color(0xFF2860EC), onAccent = Color(0xFFFFFFFF),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x24 shl 24 or 0xFFFFFF), hairSoft = Color(0x12 shl 24 or 0xFFFFFF),
    fordMark = false,
    skin = Skin("Cockpit", backdrop = Stars),
)

/** Graphite: neutral charcoal with no blue cast, steel structure and a teal accent; calm, and close to how many dashboards look. */
val GraphitePalette = Palette(
    bg = Color(0xFF0B0C0E), s1 = Color(0xFF15171A), s2 = Color(0xFF1D2024), s3 = Color(0xFF272B31),
    text = Color(0xFFF1F3F5), dim = Color(0xFFA0A7B0),
    blue = Color(0xFF3F8FB0), sky = Color(0xFF8DBBD2), cyan = Color(0xFF8FE3F0),     // pale ice, apart from the teal selection
    accent = Color(0xFF00A0B0), onAccent = Color(0xFF00171A),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x2E shl 24 or 0xC8D2DC), hairSoft = Color(0x17 shl 24 or 0xC8D2DC),
    fordMark = false,
    skin = Skin("Cockpit", backdrop = Drafting),
)

/** Aurora: deep indigo, a violet accent and mint data, the most characterful of the dark looks. Warnings stay amber. */
val AuroraPalette = Palette(
    bg = Color(0xFF07051A), s1 = Color(0xFF110D29), s2 = Color(0xFF191437), s3 = Color(0xFF231C49),
    text = Color(0xFFF4F1FF), dim = Color(0xFFA99FD0),
    blue = Color(0xFF6B4DFF), sky = Color(0xFFA48CFF), cyan = Color(0xFF5CF2D6),
    accent = Color(0xFF7353FF), onAccent = Color(0xFFFFFFFF),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x38 shl 24 or 0x9C88FF), hairSoft = Color(0x1C shl 24 or 0x9C88FF),
    fordMark = false,
    skin = Skin("Cockpit", backdrop = Curtains),
)

/**
 * Night Post: ink, waxed cloth and washi paper by lamplight. Jade is data, marigold is what is selected or pressed, ember only ever a
 * warning (marigold sits too near the usual amber).
 */
val NightPostPalette = Palette(
    bg = Color(0xFF0B0D0C), s1 = Color(0xFF151D1B), s2 = Color(0xFF1F2A27), s3 = Color(0xFF2F3D39),
    text = Color(0xFFF3ECDA), dim = Color(0xFFB4B8A8),
    blue = Color(0xFF3FB59A), sky = Color(0xFFB9C9BE), cyan = Color(0xFF5FD9B9),
    accent = Color(0xFFF0A92B), onAccent = Color(0xFF1A1000),
    warn = Color(0xFFFF7143), onWarn = Color(0xFF1D0700),
    hair = Color(0x5C shl 24 or 0xEDE6D3), hairSoft = Color(0x24 shl 24 or 0xEDE6D3),
    fordMark = false,
    skin = Skin(
        "Night Post", InkShape, font = CockpitFonts.Ink, icons = R.raw.ink_icons,
        art = SkinArt(
            R.drawable.np_emblem,
            SkinArt.Figures(hero = R.drawable.np_isha_hero, wide = R.drawable.np_isha_full_lamp, standby = R.drawable.np_corvin_night),
            SkinArt.Boot(R.drawable.np_letter, R.drawable.np_letter_open), SkinArt.Gauge(R.drawable.np_dial, R.drawable.np_needle),
            SkinArt.Scenery(R.drawable.np_ridge, R.drawable.np_halftone),
            // the stoker, the lamp-wright, the cook, the map-maker, the signaller, the lookout
            badges = SkinArt.Badges(
                R.drawable.np_tomas, R.drawable.np_wren, R.drawable.np_bao, R.drawable.np_ilse, R.drawable.np_dev, R.drawable.np_petra,
            ),
            companion = SkinArt.Companion(
                R.drawable.np_pip_idle, R.drawable.np_pip_listen, R.drawable.np_pip_think, R.drawable.np_pip_talk, scale = 1.25f,
            ),
        ),
    ),
)

/** Highway: the enamel painting of India's lorries, on oxblood. Chrome yellow is the one main colour, turquoise is data, vermilion warns. */
val HighwayPalette = Palette(
    bg = Color(0xFF180A0E), s1 = Color(0xFF28111A), s2 = Color(0xFF371A25), s3 = Color(0xFF4C2633),
    text = Color(0xFFFFF3D9), dim = Color(0xFFD2B3A6),
    blue = Color(0xFF2F8F93), sky = Color(0xFF8FDCCB), cyan = Color(0xFF42C4B4),
    accent = Color(0xFFFFC629), onAccent = Color(0xFF2A1206),
    warn = Color(0xFFFF6B4A), onWarn = Color(0xFF240806),
    hair = Color(0x38 shl 24 or 0xFFF3D9), hairSoft = Color(0x1C shl 24 or 0xFFF3D9),
    fordMark = false,
    skin = Skin("Highway", EnamelShape, font = CockpitFonts.Yatra, wide = true, icons = R.raw.hw_icons, art = HighwayArt),
)

private val HighwayArt get() = SkinArt(
    R.drawable.hw_emblem, SkinArt.Figures(R.drawable.hw_hero, R.drawable.hw_wide, R.drawable.hw_standby),
    SkinArt.Boot(R.drawable.hw_boot_a, R.drawable.hw_boot_b),
    SkinArt.Gauge(R.drawable.hw_dial, R.drawable.hw_needle, needleLen = 150f),
    SkinArt.Scenery(R.drawable.hw_scene, R.drawable.hw_tone, R.drawable.hw_corner, R.drawable.hw_border, allCorners = true),
    SkinArt.Badges(
        R.drawable.hw_heat, R.drawable.hw_battery, R.drawable.hw_fuel,
        R.drawable.hw_route, R.drawable.hw_phone, R.drawable.hw_camera,
    ),
    SkinArt.Companion(R.drawable.hw_meg_idle, R.drawable.hw_meg_listen, R.drawable.hw_meg_think, R.drawable.hw_meg_talk),
)

/** Jantar: an open-air observatory engraved in brass on night-blue enamel. Vermilion is the one thing to press, blued steel is data. */
val JantarPalette = Palette(
    bg = Color(0xFF070C1A), s1 = Color(0xFF0F1A33), s2 = Color(0xFF182748), s3 = Color(0xFF263B69),
    text = Color(0xFFF7EFDA), dim = Color(0xFFA9B6D3),
    blue = Color(0xFF5675BC), sky = Color(0xFFE3BC69), cyan = Color(0xFF86B9F2),
    accent = Color(0xFFF2542D), onAccent = Color(0xFF160905),
    warn = Color(0xFFFFE45C), onWarn = Color(0xFF1A1503),
    hair = Color(0x6B shl 24 or 0xC99C4E), hairSoft = Color(0x33 shl 24 or 0xC99C4E),
    fordMark = false,
    skin = Skin("Jantar", EngravedShape, font = CockpitFonts.Philosopher, wide = true, icons = R.raw.jt_icons, art = JantarArt),
)

private val JantarArt get() = SkinArt(
    R.drawable.jt_emblem, SkinArt.Figures(R.drawable.jt_hero, R.drawable.jt_wide, R.drawable.jt_standby),
    SkinArt.Boot(R.drawable.jt_boot_a, R.drawable.jt_boot_b),
    SkinArt.Gauge(R.drawable.jt_dial, R.drawable.jt_needle, needleLen = 170f),
    SkinArt.Scenery(R.drawable.jt_scene, R.drawable.jt_tone, R.drawable.jt_corner, R.drawable.jt_border),
    SkinArt.Badges(
        R.drawable.jt_heat, R.drawable.jt_battery, R.drawable.jt_fuel,
        R.drawable.jt_route, R.drawable.jt_phone, R.drawable.jt_camera,
    ),
    SkinArt.Companion(R.drawable.jt_meg_idle, R.drawable.jt_meg_listen, R.drawable.jt_meg_think, R.drawable.jt_meg_talk),
)

/** Monsoon: layered cut paper lit from behind, the Western Ghats in the rains. One warm yellow, the umbrella's; hibiscus only ever warns. */
val MonsoonPalette = Palette(
    bg = Color(0xFF0A1524), s1 = Color(0xFF12233A), s2 = Color(0xFF1A3049), s3 = Color(0xFF24506A),
    text = Color(0xFFF0F4E8), dim = Color(0xFFA9C1C6),
    blue = Color(0xFF4A93A8), sky = Color(0xFF8FD0CF), cyan = Color(0xFF4FCBB5),
    accent = Color(0xFFF6C02E), onAccent = Color(0xFF1C1505),
    warn = Color(0xFFFF7A59), onWarn = Color(0xFF210A04),
    hair = Color(0x38 shl 24 or 0x8FD0CF), hairSoft = Color(0x1E shl 24 or 0x8FD0CF),
    fordMark = false,
    skin = Skin("Monsoon", PaperShape, font = CockpitFonts.Londrina, icons = R.raw.mo_icons, art = MonsoonArt),
)

private val MonsoonArt get() = SkinArt(
    R.drawable.mo_emblem, SkinArt.Figures(R.drawable.mo_hero, R.drawable.mo_wide, R.drawable.mo_standby),
    SkinArt.Boot(R.drawable.mo_boot_a, R.drawable.mo_boot_b),
    SkinArt.Gauge(R.drawable.mo_dial, R.drawable.mo_needle, needleLen = 120f),
    SkinArt.Scenery(R.drawable.mo_scene, R.drawable.mo_tone, R.drawable.mo_corner, R.drawable.mo_border),
    SkinArt.Badges(
        R.drawable.mo_heat, R.drawable.mo_battery, R.drawable.mo_fuel,
        R.drawable.mo_route, R.drawable.mo_phone, R.drawable.mo_camera,
    ),
    SkinArt.Companion(R.drawable.mo_meg_idle, R.drawable.mo_meg_listen, R.drawable.mo_meg_think, R.drawable.mo_meg_talk),
)

/** Konkan: a coast road, screen-printed on unbleached paper. Laterite red is the one main colour; kokum purple is kept for warnings. */
val KonkanPalette = Palette(
    bg = Color(0xFFE3D3AE), s1 = Color(0xFFF0E2C2), s2 = Color(0xFFE6D4A9), s3 = Color(0xFFD9C28D),
    text = Color(0xFF14202B), dim = Color(0xFF474334),
    blue = Color(0xFF1D4A63), sky = Color(0xFF1F5A66), cyan = Color(0xFF1B665A),
    accent = Color(0xFFA93419), onAccent = Color(0xFFFBF1DC),
    warn = Color(0xFF96124F), onWarn = Color(0xFFFFF3E0),
    hair = Color(0x38 shl 24 or 0x14202B), hairSoft = Color(0x1F shl 24 or 0x14202B),
    fordMark = false,
    skin = Skin("Konkan", PrintShape, font = CockpitFonts.Righteous, wide = true, icons = R.raw.kk_icons, art = KonkanArt),
)

private val KonkanArt get() = SkinArt(
    R.drawable.kk_emblem, SkinArt.Figures(R.drawable.kk_hero, R.drawable.kk_wide, R.drawable.kk_standby, framed = true),
    SkinArt.Boot(R.drawable.kk_boot_a, R.drawable.kk_boot_b),
    SkinArt.Gauge(R.drawable.kk_dial, R.drawable.kk_needle, needleLen = 140f),
    SkinArt.Scenery(R.drawable.kk_scene, R.drawable.kk_tone, R.drawable.kk_corner, R.drawable.kk_border),
    SkinArt.Badges(
        R.drawable.kk_heat, R.drawable.kk_battery, R.drawable.kk_fuel,
        R.drawable.kk_route, R.drawable.kk_phone, R.drawable.kk_camera,
    ),
    SkinArt.Companion(R.drawable.kk_meg_idle, R.drawable.kk_meg_listen, R.drawable.kk_meg_think, R.drawable.kk_meg_talk),
)

/** The same coast after dark: ink-blue paper, cream words, lamp yellow for warnings. */
private val KonkanNight: Palette by lazy {
    Palette(
        bg = Color(0xFF0C1D2E), s1 = Color(0xFF17334C), s2 = Color(0xFF1F4059), s3 = Color(0xFF284F69),
        text = Color(0xFFE2D8C2), dim = Color(0xFFB0BFBC),
        blue = Color(0xFF5E93AE), sky = Color(0xFF98C4B8), cyan = Color(0xFF62BCA3),
        accent = Color(0xFFE5835F), onAccent = Color(0xFF1A0F0A),
        warn = Color(0xFFFFCB45), onWarn = Color(0xFF1C1404),
        hair = Color(0x33 shl 24 or 0xF1E3C3), hairSoft = Color(0x1C shl 24 or 0xF1E3C3),
        fordMark = false,
    skin = Skin("Konkan", PrintShape, font = CockpitFonts.Righteous, wide = true, icons = R.raw.kk_icons, art = KonkanNightArt),
    )
}

private val KonkanNightArt get() = SkinArt(
    R.drawable.kk_emblem, SkinArt.Figures(R.drawable.kk_hero, R.drawable.kk_wide, R.drawable.kk_standby, framed = true),
    SkinArt.Boot(R.drawable.kk_boot_a, R.drawable.kk_boot_b),
    SkinArt.Gauge(R.drawable.kk_dial_night, R.drawable.kk_needle, needleLen = 140f),
    SkinArt.Scenery(R.drawable.kk_scene_night, R.drawable.kk_tone_night, R.drawable.kk_corner_night, R.drawable.kk_border_night),
    SkinArt.Badges(
        R.drawable.kk_heat, R.drawable.kk_battery, R.drawable.kk_fuel,
        R.drawable.kk_route, R.drawable.kk_phone, R.drawable.kk_camera,
    ),
    SkinArt.Companion(R.drawable.kk_meg_idle, R.drawable.kk_meg_listen, R.drawable.kk_meg_think, R.drawable.kk_meg_talk),
)

/**
 * One look the driver can pick: a stable [id] (what Settings stores; never rename one), the [name] on the picker, a one-line
 * [description], the day [palette] (the night look comes from [night]), and [swatches] for a picker card: background, card,
 * selection, data, text. [light] is true for a light look (a picker may draw its card border differently).
 */
@Immutable
class CockpitTheme(val id: String, val name: String, val description: String, val palette: Palette, val light: Boolean = false) {
    val swatches: List<Color> get() = listOf(palette.bg, palette.s2, palette.accent, palette.cyan, palette.text)
    val nightPalette: Palette get() = palette.night()
}

/**
 * Every look on offer, in picker order; the first is the default. How a choice is applied: Settings stores [CockpitTheme.id], the app
 * draws [byId] (its palette, or `.night()` of it when the night look is on). An id this version does not know falls back to the
 * first, so a downgrade never leaves the screen without colours.
 */
object Themes {
    val Dial = CockpitTheme("Dial", "Dial", "Charcoal and cream, one orange needle", DialPalette)
    val NightPost = CockpitTheme("NightPost", "Night Post", "Hand-inked couriers by lamplight; redraws everything", NightPostPalette)
    val Highway = CockpitTheme("Highway", "Highway", "Enamel, marigolds and the ghat road at night", HighwayPalette)
    val Jantar = CockpitTheme("Jantar", "Jantar", "Engraved brass under a wheeling night sky", JantarPalette)
    val Monsoon = CockpitTheme("Monsoon", "Monsoon", "Cut paper hills in the first rains", MonsoonPalette)
    val Konkan = CockpitTheme("Konkan", "Konkan", "Red cliffs, palms, a sea breeze; for bright sun", KonkanPalette, light = true)
    val Ford = CockpitTheme("Ford", "Ford", "Ford blue on navy, ice-cyan data", FordPalette)
    val Midnight = CockpitTheme("Midnight", "Midnight", "The original Cockpit: navy and lime", MidnightPalette)
    val Daylight = CockpitTheme("Daylight", "Daylight", "Light, for bright sun; dark at night", DaylightPalette, light = true)
    val Oled = CockpitTheme("Oled", "OLED black", "True black, mint data", OledPalette)
    val Graphite = CockpitTheme("Graphite", "Graphite", "Neutral charcoal, teal accent", GraphitePalette)
    val Aurora = CockpitTheme("Aurora", "Aurora", "Deep indigo, violet and mint", AuroraPalette)

    val all: List<CockpitTheme> = listOf(Dial, NightPost, Highway, Monsoon, Jantar, Konkan, Ford, Midnight, Daylight, Oled, Graphite, Aurora)

    /** The theme with this id (case-insensitive), else the default. */
    fun byId(id: String?): CockpitTheme = all.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: all.first()
}

/** The palette for a stored theme setting. Kept for existing callers; new code resolves through [Themes.byId]. */
fun paletteFor(t: dev.kuntal.cockpit.data.ThemeId): Palette = Themes.byId(themeKey(t.toString())).palette

/** The id inside a ThemeId's text, whether it is an enum ("Midnight") or a value class ("ThemeId(id=Midnight)"). */
internal fun themeKey(raw: String): String = raw.substringAfter("id=").removeSuffix(")")

/**
 * The night colours of [base]: text, data and structure about a quarter dimmer, so the screen
 * does not glare at night. Amber warnings dim less: they must still stand out.
 */
fun Palette.night(): Palette = when (this) {
    DaylightPalette -> DaylightNight
    KonkanPalette -> KonkanNight
    else -> dimmedForNight()
}

/** Daylight's night look: a light screen at night glares however much it is dimmed, so it becomes the dark Ford night look. */
private val DaylightNight: Palette by lazy { FordPalette.dimmedForNight() }

private fun Palette.dimmedForNight(): Palette {
    fun Color.fade(k: Float) = copy(alpha = alpha * k)
    val s1n = s1.scaled(NIGHT_SURFACE); val s2n = s2.scaled(NIGHT_SURFACE)
    // The lightest place text sits on at night is a secondary chip (the sky tint over a raised card), here with the undimmed sky so
    // the reference is never darker than the real chip: every role is dimmed by its factor, but never below its legibility floor
    // against that. Midnight's dim text and blue icons used to fall to 3.5:1 and 2.1:1.
    val ref = sky.copy(alpha = CHIP_ALPHA).compositeOver(s2n)
    fun Color.night(k: Float, floor: Float) = dimKeeping(k, ref, floor)
    val skyN = sky.night(NIGHT_DATA, ICON_FLOOR)
    return Palette(
        bg = bg, s1 = s1n, s2 = s2n, s3 = s3.scaled(NIGHT_SURFACE),
        text = text.night(NIGHT_TEXT, TEXT_FLOOR), dim = dim.night(NIGHT_TEXT, LABEL_FLOOR),
        blue = blue.night(NIGHT_DATA, ICON_FLOOR), sky = skyN, cyan = cyan.night(NIGHT_DATA, LABEL_FLOOR),
        accent = nightAccent(accent, s1n, onAccent), onAccent = onAccent,
        warn = warn.night(NIGHT_WARN, LABEL_FLOOR), onWarn = onWarn,
        hair = hair.fade(NIGHT_HAIR), hairSoft = hairSoft.fade(NIGHT_HAIR),     // row and card edges already sit near 1.2:1
        fordMark = fordMark, skin = skin,
    )
}

private fun Color.scaled(k: Float) = Color(red * k, green * k, blue * k, alpha)

/**
 * The night fill of a selected pill: dimmed like the data colours, but less if it would stop standing out from its card (3:1) or its
 * label ([on]) would drop under 4.5:1. Graphite's dark label on teal fell to 3.3:1. At worst it stays the day colour, which passes.
 */
private fun nightAccent(day: Color, card: Color, on: Color): Color {
    var f = NIGHT_DATA
    while (f < 1f && (contrast(day.scaled(f), card) < ICON_FLOOR || contrast(on, day.scaled(f)) < LABEL_FLOOR)) f = minOf(1f, f + DIM_STEP)
    return day.scaled(f)
}

/** This colour dimmed by [k], or by less if that would put it under [floor]:1 against [against] (never brighter than it was). */
fun Color.dimKeeping(k: Float, against: Color, floor: Float): Color {
    var f = k
    while (f < 1f && contrast(scaled(f), against) < floor) f = minOf(1f, f + DIM_STEP)
    return scaled(f)
}

/** The smallest alpha from [start] up that lifts [c] over [on] to [floor]:1 against [on] (capped, it is a hint, not a fill). */
internal fun alphaKeeping(c: Color, on: Color, start: Float, floor: Float): Float {
    var a = start
    while (a < MAX_UNLIT_ALPHA && contrast(c.copy(alpha = a).compositeOver(on), on) < floor) a += DIM_STEP
    return minOf(a, MAX_UNLIT_ALPHA)
}

private const val TEXT_FLOOR = 7f          // values and titles: WCAG AAA
private const val LABEL_FLOOR = 4.5f       // labels, units, links, warnings: WCAG AA
private const val ICON_FLOOR = 3f          // icons and graphics: WCAG non-text
private const val UNLIT_FLOOR = 1.45f      // an off segment: visible as a scale, never mistaken for lit
private const val MAX_UNLIT_ALPHA = .6f
private const val DIM_STEP = .02f

private const val NIGHT_TEXT = .78f
private const val NIGHT_DATA = .72f
private const val NIGHT_SURFACE = .96f
private const val NIGHT_WARN = .9f
private const val NIGHT_HAIR = .9f

val LocalPalette = staticCompositionLocalOf { DialPalette }

/** The owner's settings, available to every screen. A change recomposes the tree (rare), telemetry never does. */
val LocalSettings = staticCompositionLocalOf { dev.kuntal.cockpit.data.Settings() }

/**
 * One typeface in two widths: Fira Sans Condensed for words, Extra Condensed for numbers and titles. A humanist face with open shapes,
 * the kind drivers read fastest at a glance (docs/DESIGN.md 5). The heaviest cut is SemiBold: bold numerals close up at speed.
 */
object CockpitFonts {
    val Sans = FontFamily(
        Font(R.font.firasanscondensed_regular, FontWeight.Normal),
        Font(R.font.firasanscondensed_medium, FontWeight.Medium),
        Font(R.font.firasanscondensed_semibold, FontWeight.SemiBold),
    )
    val Condensed = FontFamily(
        Font(R.font.firasansextracondensed_regular, FontWeight.Normal),
        Font(R.font.firasansextracondensed_medium, FontWeight.Medium),
        Font(R.font.firasansextracondensed_semibold, FontWeight.SemiBold),
    )
    /** The lettering of the looks that have their own, in place of [Condensed] for big words and numbers. */
    val Ink = lettering(R.font.bangers_regular)
    val Yatra = lettering(R.font.yatraone_regular)
    val Philosopher = lettering(R.font.philosopher_bold)
    val Londrina = lettering(R.font.londrinasolid_black)
    val Righteous = lettering(R.font.righteous_regular)

    /** One weight, named for each that is asked for: Android would otherwise smear it into a false bold. */
    private fun lettering(id: Int) =
        FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { Font(id, it) })
}

/** Design space: every screen is laid out on a 1280 x 800 grid where 1 dp = 1 design px, then scaled to fit the real display. */
const val DESIGN_W = 1280
const val DESIGN_H = 800

@Composable
fun DesignCanvas(palette: Palette = DialPalette, content: @Composable () -> Unit) {
    // One flat colour to the display's edges, so the letterbox bars of a wider screen (the S24) are the same surface as the canvas.
    BoxWithConstraints(Modifier.fillMaxSize().background(palette.bg)) {
        val scale = min(constraints.maxWidth / DESIGN_W.toFloat(), constraints.maxHeight / DESIGN_H.toFloat())
        palette.skin?.let { SkinBackdrop(it, palette) }
        CompositionLocalProvider(
            LocalDensity provides Density(density = scale, fontScale = 1f),   // sp == dp == design px, whatever the unit's dpi or font scale
            LocalPalette provides palette,
        ) {
            Box(Modifier.align(Alignment.Center).requiredSize(DESIGN_W.dp, DESIGN_H.dp).clipToBounds()) { content() }
        }
    }
}

/** Behind every screen of a look with a skin: its own pattern, or its scenery along the bottom and a texture from the top right corner. */
@Composable
private fun SkinBackdrop(skin: Skin, palette: Palette) {
    remember(skin) { SkinArtCache.entered(skin) }
    skin.backdrop?.let { b -> Spacer(Modifier.fillMaxSize().drawWithCache { val draw = with(b) { behind(palette) }; onDrawBehind { draw() } }) }
    val art = skin.art ?: return
    val ridge = rememberDrawing(art.scenery.scene)
    val tone = rememberDrawing(art.scenery.tone)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        ridge?.let {
            val h = (size.width * it.height / it.width).toInt()
            drawImage(it, dstOffset = androidx.compose.ui.unit.IntOffset(0, size.height.toInt() - h),
                dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), h), alpha = RIDGE_ALPHA)
        }
        tone?.let {
            val w = (size.width * .4f).toInt(); val h = w * it.height / it.width
            val at = androidx.compose.ui.unit.IntOffset(size.width.toInt() - w, 0)
            drawImage(it, dstSize = androidx.compose.ui.unit.IntSize(w, h), dstOffset = at, alpha = TONE_ALPHA)
        }
    }
}

private const val RIDGE_ALPHA = .4f
private const val TONE_ALPHA = .16f

/**
 * The face numbers and titles of [size] are set in: [CockpitFonts.Condensed], or the look's own lettering. Brush capitals are for big
 * words only: under [INK_MIN] a glance cannot read them, so units, bylines and captions keep the plain face.
 */
@Composable
fun displayFont(size: Int = INK_MIN): FontFamily = LocalPalette.current.skin?.font?.takeIf { size >= INK_MIN } ?: CockpitFonts.Condensed

private const val INK_MIN = 30

/**
 * One step of the type scale: size and line box in design px, family and weight. The steps keep the sizes the screens already use
 * most (counted across ui/), so moving a Txt onto a role changes nothing on screen; near-duplicates (19 vs 20, 21 vs 22, 23 vs 24,
 * 30 vs 32) are where a screen should pick the role instead of a new number. Nothing a driver reads is under [Type.Caption] (18).
 */
@Immutable
class TypeRole(val size: Int, val lh: Int, val family: FontFamily, val weight: FontWeight)

object Type {
    val Caption = TypeRole(18, 22, CockpitFonts.Sans, FontWeight.Medium)         // help lines, units in rows, attributions (the floor)
    val Control = TypeRole(19, 23, CockpitFonts.Sans, FontWeight.SemiBold)       // chip, tab and small button labels
    val Body = TypeRole(20, 24, CockpitFonts.Sans, FontWeight.Medium)            // list rows, card labels
    val Title = TypeRole(21, 26, CockpitFonts.Sans, FontWeight.SemiBold)         // row titles, PillBtn, Label
    val ValueS = TypeRole(23, 28, CockpitFonts.Condensed, FontWeight.Medium)       // small values and units beside big ones
    val ValueM = TypeRole(28, 32, CockpitFonts.Condensed, FontWeight.SemiBold)     // section and card titles
    val ValueL = TypeRole(34, 38, CockpitFonts.Condensed, FontWeight.Bold)         // stepper and tile values
    val DisplayS = TypeRole(44, 48, CockpitFonts.Condensed, FontWeight.SemiBold)   // empty-state titles, card heroes
    val DisplayM = TypeRole(56, 56, CockpitFonts.Condensed, FontWeight.Bold)
    val DisplayL = TypeRole(72, 72, CockpitFonts.Condensed, FontWeight.Bold)
}

/** Spacing on the 4 px grid the screens use. Margin / CardPad / ContentTop are the layout grid of every screen. */
object Space {
    const val XS = 6        // value-to-unit gap on a baseline
    const val S = 8
    const val M = 12
    const val L = 16
    const val XL = 24
    const val PillInset = 26
    const val Margin = 24
    const val CardPad = 24
    const val ContentTop = 80
}

/** Corner radii: a small tag, a key or button, and every card, tile and panel. Nothing is a pill. */
object Radius {
    const val Tag = 4
    const val Key = 6
    const val Card = 8
}

/** Icon sizes: label, inline, button, dock / transport, tile, hero (empty states). */
object IconSize {
    const val XS = 20
    const val S = 22
    const val M = 26
    const val L = 32
    const val XL = 40
    const val Hero = 56
}

/** Segment heights for SegBar / SegSlider: a hint under a value, a standard bar, a gauge-like bar (fuel). */
object BarH {
    const val S = 8
    const val M = 14
    const val L = 24
}

/** Touch targets in design px: the visual floor for anything tapped while driving, and the hit area every shared control gets. */
object Touch {
    const val Min = 56
    const val Hit = 76
}
