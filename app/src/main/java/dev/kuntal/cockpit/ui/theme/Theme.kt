package dev.kuntal.cockpit.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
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
    val bgTop: Color,       // top of the frame gradient
    val glowA: Color, val glowB: Color, val glowC: Color,   // the three soft glows behind the content
    val fordMark: Boolean = true,                           // Home header: Ford oval + model name, or the neutral Cockpit mark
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

val FordPalette = Palette(
    bg = Color(0xFF050A14), s1 = Color(0xFF0C1628), s2 = Color(0xFF13213C), s3 = Color(0xFF1A2C50),
    text = Color(0xFFF4F8FF), dim = Color(0xFF93A7CE),
    blue = Color(0xFF2B72FF), sky = Color(0xFF6AA6FF), cyan = Color(0xFF5CD8FF),
    accent = Color(0xFF1F63F0), onAccent = Color(0xFFFFFFFF),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x33 shl 24 or 0x96B4FF), hairSoft = Color(0x1A shl 24 or 0x96B4FF),
    bgTop = Color(0xFF071122),
    glowA = Color(0x57 shl 24 or 0x1F63F0), glowB = Color(0x75 shl 24 or 0x003478), glowC = Color(0x24 shl 24 or 0x2B72FF),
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
    bgTop = Color(0xFF0A1226),
    glowA = Color(0x38 shl 24 or 0x2457FF), glowB = Color(0x66 shl 24 or 0x101E5A), glowC = Color(0x1F shl 24 or 0x2457FF),
    fordMark = false,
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
    bgTop = Color(0xFFF4F7FB),
    glowA = Color(0x1F shl 24 or 0x3A6FD8), glowB = Color(0x14 shl 24 or 0x7FA6E6), glowC = Color(0x0F shl 24 or 0x3A6FD8),
)

/** OLED: true black behind everything (black pixels are off on an OLED panel), no glows, mint data, cobalt selection. */
val OledPalette = Palette(
    bg = Color(0xFF000000), s1 = Color(0xFF0B0B0E), s2 = Color(0xFF131317), s3 = Color(0xFF1D1D23),
    text = Color(0xFFF2F2F5), dim = Color(0xFF9C9CA8),
    blue = Color(0xFF3D7BFF), sky = Color(0xFF9AA8C8), cyan = Color(0xFF4FE3C1),
    accent = Color(0xFF2860EC), onAccent = Color(0xFFFFFFFF),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x24 shl 24 or 0xFFFFFF), hairSoft = Color(0x12 shl 24 or 0xFFFFFF),
    bgTop = Color(0xFF000000),
    glowA = Color(0x00000000), glowB = Color(0x00000000), glowC = Color(0x00000000),
    fordMark = false,
)

/** Graphite: neutral charcoal with no blue cast, steel structure and a teal accent; calm, and close to how many dashboards look. */
val GraphitePalette = Palette(
    bg = Color(0xFF0B0C0E), s1 = Color(0xFF15171A), s2 = Color(0xFF1D2024), s3 = Color(0xFF272B31),
    text = Color(0xFFF1F3F5), dim = Color(0xFFA0A7B0),
    blue = Color(0xFF3F8FB0), sky = Color(0xFF8DBBD2), cyan = Color(0xFF8FE3F0),     // pale ice, apart from the teal selection
    accent = Color(0xFF00A0B0), onAccent = Color(0xFF00171A),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x2E shl 24 or 0xC8D2DC), hairSoft = Color(0x17 shl 24 or 0xC8D2DC),
    bgTop = Color(0xFF111316),
    glowA = Color(0x1F shl 24 or 0x3F8FB0), glowB = Color(0x29 shl 24 or 0x1D2A33), glowC = Color(0x12 shl 24 or 0x3FD3E2),
    fordMark = false,
)

/** Aurora: deep indigo, a violet accent and mint data, the most characterful of the dark looks. Warnings stay amber. */
val AuroraPalette = Palette(
    bg = Color(0xFF07051A), s1 = Color(0xFF110D29), s2 = Color(0xFF191437), s3 = Color(0xFF231C49),
    text = Color(0xFFF4F1FF), dim = Color(0xFFA99FD0),
    blue = Color(0xFF6B4DFF), sky = Color(0xFFA48CFF), cyan = Color(0xFF5CF2D6),
    accent = Color(0xFF7353FF), onAccent = Color(0xFFFFFFFF),
    warn = Color(0xFFFFB81C), onWarn = Color(0xFF1A1200),
    hair = Color(0x38 shl 24 or 0x9C88FF), hairSoft = Color(0x1C shl 24 or 0x9C88FF),
    bgTop = Color(0xFF0D0926),
    glowA = Color(0x4D shl 24 or 0x5B3DF0), glowB = Color(0x5C shl 24 or 0x221066), glowC = Color(0x1F shl 24 or 0x8A5CFF),
    fordMark = false,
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
    val Ford = CockpitTheme("Ford", "Ford", "Ford blue on navy, ice-cyan data", FordPalette)
    val Midnight = CockpitTheme("Midnight", "Midnight", "The original Cockpit: navy and lime", MidnightPalette)
    val Daylight = CockpitTheme("Daylight", "Daylight", "Light, for bright sun; dark at night", DaylightPalette, light = true)
    val Oled = CockpitTheme("Oled", "OLED black", "True black, mint data", OledPalette)
    val Graphite = CockpitTheme("Graphite", "Graphite", "Neutral charcoal, teal accent", GraphitePalette)
    val Aurora = CockpitTheme("Aurora", "Aurora", "Deep indigo, violet and mint", AuroraPalette)

    val all: List<CockpitTheme> = listOf(Ford, Midnight, Daylight, Oled, Graphite, Aurora)

    /** The theme with this id (case-insensitive), else the default. */
    fun byId(id: String?): CockpitTheme = all.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: all.first()
}

/** The palette for a stored theme setting. Kept for existing callers; new code resolves through [Themes.byId]. */
fun paletteFor(t: dev.kuntal.cockpit.data.ThemeId): Palette = Themes.byId(themeKey(t.toString())).palette

/** The id inside a ThemeId's text, whether it is an enum ("Midnight") or a value class ("ThemeId(id=Midnight)"). */
internal fun themeKey(raw: String): String = raw.substringAfter("id=").removeSuffix(")")

/**
 * The night colours of [base]: text, data and structure about a quarter dimmer and the background glows mostly off, so the screen
 * does not glare at night. Amber warnings dim less: they must still stand out.
 */
fun Palette.night(): Palette = if (this === DaylightPalette) DaylightNight else dimmedForNight()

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
        bgTop = bg, glowA = glowA.fade(NIGHT_GLOW), glowB = glowB.fade(NIGHT_GLOW), glowC = glowC.fade(NIGHT_GLOW),
        fordMark = fordMark,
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
private const val NIGHT_SURFACE = .8f
private const val NIGHT_WARN = .9f
private const val NIGHT_GLOW = .35f
private const val NIGHT_HAIR = .9f

val LocalPalette = staticCompositionLocalOf { FordPalette }

/** The owner's settings, available to every screen. A change recomposes the tree (rare), telemetry never does. */
val LocalSettings = staticCompositionLocalOf { dev.kuntal.cockpit.data.Settings() }

object CockpitFonts {
    val Barlow = FontFamily(
        Font(R.font.barlow_regular, FontWeight.Normal),
        Font(R.font.barlow_medium, FontWeight.Medium),
        Font(R.font.barlow_semibold, FontWeight.SemiBold),
    )
    val Condensed = FontFamily(
        Font(R.font.barlowcondensed_medium, FontWeight.Medium),
        Font(R.font.barlowcondensed_semibold, FontWeight.SemiBold),
        Font(R.font.barlowcondensed_bold, FontWeight.Bold),
    )
}

/** Design space: every screen is laid out on a 1280 x 800 grid where 1 dp = 1 design px, then scaled to fit the real display. */
const val DESIGN_W = 1280
const val DESIGN_H = 800

@Composable
fun DesignCanvas(palette: Palette = FordPalette, content: @Composable () -> Unit) {
    // The letterbox bars (a display that is not 16:10, the S24) carry the canvas's own background on past its edge: the same gradient
    // and glows, so there is no seam where the canvas stops (they used to be flat bg against the glow). On a 16:10 display nothing is
    // drawn here: the canvas paints every pixel itself.
    BoxWithConstraints(Modifier.fillMaxSize().drawWithCache {
        val s = min(size.width / DESIGN_W, size.height / DESIGN_H)
        val bx = (size.width - DESIGN_W * s) / 2f; val by = (size.height - DESIGN_H * s) / 2f
        val paint = FramePaint(palette, DESIGN_W * s, DESIGN_H * s)
        val w = size.width; val h = size.height       // not `size` inside buildList: that is the list's
        val bars = buildList {
            if (bx > .5f) { add(Rect(0f, 0f, bx + 1f, h)); add(Rect(w - bx - 1f, 0f, w, h)) }
            if (by > .5f) { add(Rect(0f, 0f, w, by + 1f)); add(Rect(0f, h - by - 1f, w, h)) }
        }
        onDrawBehind {
            bars.forEach { r ->
                clipRect(r.left, r.top, r.right, r.bottom) { translate(bx, by) { with(paint) { fill(Offset(-bx, -by), size) } } }
            }
        }
    }) {
        val scale = min(constraints.maxWidth / DESIGN_W.toFloat(), constraints.maxHeight / DESIGN_H.toFloat())
        CompositionLocalProvider(
            LocalDensity provides Density(density = scale, fontScale = 1f),   // sp == dp == design px, whatever the unit's dpi or font scale
            LocalPalette provides palette,
        ) {
            Box(Modifier.align(Alignment.Center).requiredSize(DESIGN_W.dp, DESIGN_H.dp).clipToBounds()) { FrameBackground(); content() }
        }
    }
}

/**
 * The frame's paint for a canvas of [w] x [h] px: a vertical gradient with three soft elliptical glows (the design's frame + ::before +
 * ::after). The canvas draws it over itself; the letterbox bars draw it past the canvas's edge, where it simply carries on.
 */
private class FramePaint(p: Palette, w: Float, h: Float) {
    private val base = Brush.verticalGradient(0f to p.bgTop, .7f to p.bg, 1f to p.bg, startY = 0f, endY = h)
    // The gradient is fully transparent beyond `stop` of the radius, so the circle is drawn only that far (same colours, same
    // interpolation, a smaller area to shade and blend: less fill on a weak GPU).
    private fun glow(c: Color, cx: Float, cy: Float, rx: Float, ry: Float, stop: Float) = Triple(
        Brush.radialGradient(0f to c, 1f to c.copy(alpha = 0f), center = Offset(cx, cy), radius = rx * stop),
        Offset(cx, cy), ry / rx,
    )
    private val glows = listOf(
        glow(p.glowA, .10f * w, 1.12f * h, 1000f * w / DESIGN_W, 560f * w / DESIGN_W, .70f),
        glow(p.glowB, 1.04f * w, -.10f * h, 900f * w / DESIGN_W, 520f * w / DESIGN_W, .72f),
        glow(p.glowC, (-.10f + .35f) * w, (.30f + .35f) * h, .35f * w, .35f * h, 1f),
    )
    private val radii = floatArrayOf(1000f * w / DESIGN_W * .70f, 900f * w / DESIGN_W * .72f, .35f * w)      // x the stops given above (.70, .72, 1)

    /** Paints [size] at [topLeft], in the canvas's coordinates. */
    fun DrawScope.fill(topLeft: Offset, size: Size) {
        drawRect(base, topLeft, size)
        glows.forEachIndexed { i, (brush, center, squash) ->
            withTransform({ scale(1f, squash, pivot = center) }) { drawCircle(brush, radii[i], center) }
        }
    }
}

/** The frame behind every screen. Drawn once into a display list; nothing here changes after the first frame. */
@Composable
private fun FrameBackground() {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxSize().graphicsLayer(compositingStrategy = if (dev.kuntal.cockpit.DebugHooks.flatten) CompositingStrategy.Offscreen else CompositingStrategy.Auto).drawWithCache {
            val paint = FramePaint(p, size.width, size.height)
            onDrawBehind { with(paint) { fill(Offset.Zero, size) } }
        },
    )
}

/**
 * One step of the type scale: size and line box in design px, family and weight. The steps keep the sizes the screens already use
 * most (counted across ui/), so moving a Txt onto a role changes nothing on screen; near-duplicates (19 vs 20, 21 vs 22, 23 vs 24,
 * 30 vs 32) are where a screen should pick the role instead of a new number. Nothing a driver reads is under [Type.Caption] (18).
 */
@Immutable
class TypeRole(val size: Int, val lh: Int, val family: FontFamily, val weight: FontWeight)

object Type {
    val Caption = TypeRole(18, 22, CockpitFonts.Barlow, FontWeight.Medium)         // help lines, units in rows, attributions (the floor)
    val Control = TypeRole(19, 23, CockpitFonts.Barlow, FontWeight.SemiBold)       // chip, tab and small button labels
    val Body = TypeRole(20, 24, CockpitFonts.Barlow, FontWeight.Medium)            // list rows, card labels
    val Title = TypeRole(21, 26, CockpitFonts.Barlow, FontWeight.SemiBold)         // row titles, PillBtn, Label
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

/** Corner radii: a key or small tag, a tile, a card, a large panel. Pills are fully round and take no token. */
object Radius {
    const val Tag = 8
    const val Key = 14
    const val Tile = 22
    const val Card = 24
    const val Panel = 26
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
