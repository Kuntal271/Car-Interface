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
import dev.kuntal.cockpit.ui.theme.worlds.ArcanaPalette
import dev.kuntal.cockpit.ui.theme.worlds.CosmicCliffsPalette
import dev.kuntal.cockpit.ui.theme.worlds.DragonTidePalette
import dev.kuntal.cockpit.ui.theme.worlds.FireWatchPalette
import dev.kuntal.cockpit.ui.theme.worlds.FourColourPalette
import dev.kuntal.cockpit.ui.theme.worlds.GhostSeaPalette
import dev.kuntal.cockpit.ui.theme.worlds.HedgerowPalette
import dev.kuntal.cockpit.ui.theme.worlds.HighwayPalette
import dev.kuntal.cockpit.ui.theme.worlds.IronKnightPalette
import dev.kuntal.cockpit.ui.theme.worlds.JantarPalette
import dev.kuntal.cockpit.ui.theme.worlds.KonkanPalette
import dev.kuntal.cockpit.ui.theme.worlds.LavaNightPalette
import dev.kuntal.cockpit.ui.theme.worlds.MonsoonPalette
import dev.kuntal.cockpit.ui.theme.worlds.NatsuPalette
import dev.kuntal.cockpit.ui.theme.worlds.NeonRainPalette
import dev.kuntal.cockpit.ui.theme.worlds.NightPostPalette
import dev.kuntal.cockpit.ui.theme.worlds.PearlDragonPalette
import dev.kuntal.cockpit.ui.theme.worlds.RedDragonPalette
import dev.kuntal.cockpit.ui.theme.worlds.ShanShuiPalette
import dev.kuntal.cockpit.ui.theme.worlds.StarlitePalette
import dev.kuntal.cockpit.ui.theme.worlds.SunCrestPalette
import dev.kuntal.cockpit.ui.theme.worlds.TigerMountainPalette
import dev.kuntal.cockpit.ui.theme.worlds.TimberlinePalette
import dev.kuntal.cockpit.ui.theme.worlds.UkiyoPalette
import dev.kuntal.cockpit.ui.theme.worlds.VitrailPalette
import dev.kuntal.cockpit.ui.theme.worlds.WheatStormPalette
import dev.kuntal.cockpit.ui.theme.worlds.WildStallionPalette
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

    /** A look after dark: the pictures that fill Home are veiled with it. */
    var after: Boolean = false
        private set
    internal fun afterDark() = apply { after = true }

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
    skin = Skin("EcoSport", backdrop = Rays, night = { DaylightNight }),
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
    val Dial = CockpitTheme("Dial", "Dial", "Charcoal and cream, one orange needle",
        DialPalette)
    val Own = CockpitTheme("Own", "My picture", "Any picture you like, on the whole of Home",
        OwnLook.colours.value)
    val Ukiyo = CockpitTheme("Ukiyo", "Ukiyo", "Woodblock snow on the lantern-lit post road",
        UkiyoPalette)
    val SunCrest = CockpitTheme("SunCrest", "Sun Crest", "A masked samurai under a golden sun. Samurai armour, Japan, 18th century",
        SunCrestPalette)
    val FourColour = CockpitTheme("FourColour", "Four Colour", "A night courier above an inked city",
        FourColourPalette)
    val DragonTide = CockpitTheme("DragonTide", "Dragon Tide", "The dragon king storms up from the sea. Kuniyoshi, Japan, 1853",
        DragonTidePalette)
    val Arcana = CockpitTheme("Arcana", "Arcana", "A library that folds itself round the road",
        ArcanaPalette)
    val IronKnight = CockpitTheme("IronKnight", "Iron Knight", "Steel, a red plume and a warhorse. Armour, Italy, about 1575",
        IronKnightPalette)
    val NeonRain = CockpitTheme("NeonRain", "Neon Rain", "Lit signs and wet streets after the rain",
        NeonRainPalette)
    val TigerMountain = CockpitTheme("TigerMountain", "Tiger Mountain", "A huge Korean tiger guards her cubs. Joseon painter, Korea, late 1800s",
        TigerMountainPalette)
    val ShanShui = CockpitTheme("ShanShui", "Shan Shui", "Blue-green mountains and one lantern's road",
        ShanShuiPalette)
    val CosmicCliffs = CockpitTheme("CosmicCliffs", "Cosmic Cliffs", "Star-born mountains seen by Webb. Carina Nebula. NASA, ESA, CSA, STScI",
        CosmicCliffsPalette)
    val Timberline = CockpitTheme("Timberline", "Timberline", "Cut in lino: snow, spruce and a warm stove",
        TimberlinePalette)
    val LavaNight = CockpitTheme("LavaNight", "Lava Night", "Vesuvius erupts beneath a cold moon. Albert Bierstadt, USA, 1868",
        LavaNightPalette)
    val PearlDragon = CockpitTheme("PearlDragon", "Pearl Dragon", "A gold-thread dragon inside a cloud ring. Court robe, China, 19th century",
        PearlDragonPalette)
    val WheatStorm = CockpitTheme("WheatStorm", "Wheat Storm", "Van Gogh sky rolling over dark cypresses. Vincent van Gogh, France, 1889",
        WheatStormPalette)
    val RedDragon = CockpitTheme("RedDragon", "Red Dragon", "A velvet dragon hunts the flaming pearl. Velvet for a robe, China, 17th century",
        RedDragonPalette)
    val WildStallion = CockpitTheme("WildStallion", "Wild Stallion", "A white horse faces a lion in the dark. George Stubbs, England, 1777",
        WildStallionPalette)
    val GhostSea = CockpitTheme("GhostSea", "Ghost Sea", "A warship fights ghosts and a giant wave. Kuniyoshi, Japan, 1840s",
        GhostSeaPalette)
    val FireWatch = CockpitTheme("FireWatch", "Fire Watch", "A fire chief walks into the blaze. Yoshitoshi, Japan, 1886",
        FireWatchPalette)
    val NightPost = CockpitTheme("NightPost", "Night Post", "Hand-inked couriers by lamplight",
        NightPostPalette)
    val Highway = CockpitTheme("Highway", "Highway", "Enamel, marigolds and the ghat road at night",
        HighwayPalette)
    val Natsu = CockpitTheme("Natsu", "Natsu", "Cloud towers, rice fields, one slow train",
        NatsuPalette, light = true)
    val Starlite = CockpitTheme("Starlite", "Starlite", "Neon, chrome and the desert road at night",
        StarlitePalette)
    val Monsoon = CockpitTheme("Monsoon", "Monsoon", "Cut paper hills in the first rains",
        MonsoonPalette)
    val Jantar = CockpitTheme("Jantar", "Jantar", "Engraved brass under a wheeling night sky",
        JantarPalette)
    val Konkan = CockpitTheme("Konkan", "Konkan", "Red cliffs, palms, a sea breeze; for bright sun",
        KonkanPalette, light = true)
    val Hedgerow = CockpitTheme("Hedgerow", "Hedgerow", "Lanes at dusk, a lit pub, rain on the hills",
        HedgerowPalette)
    val Vitrail = CockpitTheme("Vitrail", "Vitrail", "Leaded glass: garden and road by moonlight",
        VitrailPalette)
    val Ford = CockpitTheme("Ford", "Ford", "Ford blue on navy, ice-cyan data",
        FordPalette)
    val Midnight = CockpitTheme("Midnight", "Midnight", "The original Cockpit: navy and lime",
        MidnightPalette)
    val Daylight = CockpitTheme("Daylight", "Daylight", "Light, for bright sun; dark at night",
        DaylightPalette, light = true)
    val Oled = CockpitTheme("Oled", "OLED black", "True black, mint data",
        OledPalette)
    val Graphite = CockpitTheme("Graphite", "Graphite", "Neutral charcoal, teal accent",
        GraphitePalette)
    val Aurora = CockpitTheme("Aurora", "Aurora", "Deep indigo, violet and mint",
        AuroraPalette)

    val all: List<CockpitTheme> = listOf(
        Dial, Own, Ukiyo, SunCrest, FourColour, DragonTide, Arcana, IronKnight, NeonRain, TigerMountain, ShanShui, CosmicCliffs,
        Timberline, LavaNight, PearlDragon, WheatStorm, RedDragon, WildStallion, GhostSea, FireWatch, NightPost, Highway, Natsu,
        Starlite, Monsoon, Jantar, Konkan, Hedgerow, Vitrail, Ford, Midnight, Daylight, Oled, Graphite, Aurora,
    )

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
fun Palette.night(): Palette = (skin?.night?.invoke() ?: dimmedForNight()).afterDark()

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
    val Carter = lettering(R.font.carterone_regular)
    val ZenMaru = lettering(R.font.zenmarugothic_black)
    val Kaisei = lettering(R.font.kaiseitokumin_extrabold)
    val Rounded = lettering(R.font.mplusrounded_extrabold)
    val Paytone = lettering(R.font.paytoneone_regular)
    val Overlock = lettering(R.font.overlock_black)
    val Zilla = lettering(R.font.zillaslab_bold)
    val Young = lettering(R.font.youngserif_regular)
    val Cabin = lettering(R.font.cabin_bold)
    val Messiri = lettering(R.font.elmessiri_bold)

    /** One weight, named for each that is asked for: Android would otherwise smear it into a false bold. */
    private fun lettering(id: Int) =
        FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { Font(id, it) })
}

/** Design space: every screen is laid out on a 1280 x 800 grid where 1 dp = 1 design px, then scaled to fit the real display. */
/** The light map's land (OpenFreeMap Liberty) and the dark map's, as near as the tiles are: what a route's colour must stand out from. */
object MapLand {
    val LIGHT = Color(0xFFF8F4F0)
    val DARK = Color(0xFF111111)
}

const val DESIGN_W = 1280
const val DESIGN_H = 800

@Composable
fun DesignCanvas(palette: Palette = DialPalette, open: Boolean = false, bar: Boolean = false, plain: Boolean = false, content: @Composable () -> Unit) {
    // One flat colour to the display's edges, so the letterbox bars of a wider screen (the S24) are the same surface as the canvas.
    BoxWithConstraints(Modifier.fillMaxSize().background(palette.bg)) {
        val scale = min(constraints.maxWidth / DESIGN_W.toFloat(), constraints.maxHeight / DESIGN_H.toFloat())
        palette.skin?.let { CompositionLocalProvider(LocalPalette provides palette) { SkinBackdrop(it, palette, if (open) DESIGN_W * scale else 0f, plain) } }
        // the strip under the status bar goes on to the display's edges, past the 1280 the bar itself has
        if (bar && !open) palette.skin?.art?.scenery?.border?.let { BorderWings(it, scale) }
        CompositionLocalProvider(
            LocalDensity provides Density(density = scale, fontScale = 1f),   // sp == dp == design px, whatever the unit's dpi or font scale
            LocalPalette provides palette,
        ) {
            Box(Modifier.align(Alignment.Center).requiredSize(DESIGN_W.dp, DESIGN_H.dp).clipToBounds()) { content() }
        }
    }
}

/**
 * Behind every screen of a look with a skin. [canvas]: how wide the picture on Home stands (0 on the other screens), so that on a wider
 * display it goes on, mirrored and fading, to both edges. Else its own pattern, or its scenery along the bottom and a texture from the top right corner.
 * [plain]: standby without the look's picture (asleep, or beside the driver's own one): its sides must not stand there alone.
 */
@Composable
private fun SkinBackdrop(skin: Skin, palette: Palette, canvas: Float, plain: Boolean) {
    remember(skin) { skin.also(SkinArtCache::entered) }
    skin.backdrop?.let { b -> Spacer(Modifier.fillMaxSize().drawWithCache { val draw = with(b) { behind(palette) }; onDrawBehind { draw() } }) }
    val scene = homeScene()
    if (plain && scene != null) return
    val world = scene?.back
    if (world != null) return androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        if (canvas > 0) wings(scene, canvas, palette.bg) else filling(world, palette.scenery)
    }
    val art = skin.art ?: return
    val ridge = rememberDrawing(art.scenery.scene)
    val tone = rememberDrawing(art.scenery.tone)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        ridge?.let {
            val h = (size.width * it.height / it.width).toInt()
            drawImage(it, dstOffset = androidx.compose.ui.unit.IntOffset(0, size.height.toInt() - h),
                dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), h), alpha = palette.scenery)
        }
        tone?.let {
            val w = (size.width * .4f).toInt(); val h = w * it.height / it.width
            val at = androidx.compose.ui.unit.IntOffset(size.width.toInt() - w, 0)
            drawImage(it, dstSize = androidx.compose.ui.unit.IntSize(w, h), dstOffset = at, alpha = TONE_ALPHA)
        }
    }
}

/** How strong the look's picture stands behind the screens other than Home: after dark it goes down with the words that lie on it. */
internal val Palette.scenery: Float get() = (skin?.scenery ?: 0f) * if (after) SCENERY_AFTER_DARK else 1f
private const val SCENERY_AFTER_DARK = .65f
internal const val TONE_ALPHA = .16f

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
