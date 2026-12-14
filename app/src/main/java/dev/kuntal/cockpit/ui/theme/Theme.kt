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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.withTransform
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
}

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

fun paletteFor(t: dev.kuntal.cockpit.data.ThemeId): Palette = if (t == dev.kuntal.cockpit.data.ThemeId.Midnight) MidnightPalette else FordPalette

/**
 * The night colours of [base]: text, data and structure about a quarter dimmer and the background glows mostly off, so the screen
 * does not glare at night. Amber warnings dim less: they must still stand out.
 */
fun Palette.night(): Palette {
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
        accent = accent.scaled(NIGHT_DATA), onAccent = onAccent,
        warn = warn.night(NIGHT_WARN, LABEL_FLOOR), onWarn = onWarn,
        hair = hair.fade(NIGHT_HAIR), hairSoft = hairSoft.fade(NIGHT_HAIR),     // row and card edges already sit near 1.2:1
        bgTop = bg, glowA = glowA.fade(NIGHT_GLOW), glowB = glowB.fade(NIGHT_GLOW), glowC = glowC.fade(NIGHT_GLOW),
        fordMark = fordMark,
    )
}

private fun Color.scaled(k: Float) = Color(red * k, green * k, blue * k, alpha)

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
    // The letterbox bars (a display that is not 16:10) get the background colour; on a 16:10 display nothing is drawn here, because the canvas
    // paints its own opaque background over every pixel anyway. It used to be one more full-screen fill underneath (overdraw).
    BoxWithConstraints(Modifier.fillMaxSize().drawBehind {
        val s = min(size.width / DESIGN_W, size.height / DESIGN_H)
        val bx = (size.width - DESIGN_W * s) / 2f; val by = (size.height - DESIGN_H * s) / 2f
        if (bx > .5f) { drawRect(palette.bg, Offset.Zero, Size(bx + 1f, size.height)); drawRect(palette.bg, Offset(size.width - bx - 1f, 0f), Size(bx + 1f, size.height)) }
        if (by > .5f) { drawRect(palette.bg, Offset.Zero, Size(size.width, by + 1f)); drawRect(palette.bg, Offset(0f, size.height - by - 1f), Size(size.width, by + 1f)) }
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
 * The frame behind every screen: a vertical gradient with three soft elliptical glows (the design's frame + ::before + ::after).
 * Drawn once into a display list; nothing here changes after the first frame.
 */
@Composable
private fun FrameBackground() {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxSize().graphicsLayer(compositingStrategy = if (dev.kuntal.cockpit.DebugHooks.flatten) CompositingStrategy.Offscreen else CompositingStrategy.Auto).drawWithCache {
            val w = size.width; val h = size.height
            val base = Brush.verticalGradient(0f to p.bgTop, .7f to p.bg, 1f to p.bg)
            // The gradient is fully transparent beyond `stop` of the radius, so the circle is drawn only that far (same colours, same
            // interpolation, a smaller area to shade and blend: less fill on a weak GPU).
            fun glow(c: Color, cx: Float, cy: Float, rx: Float, ry: Float, stop: Float) = Triple(
                Brush.radialGradient(0f to c, 1f to c.copy(alpha = 0f), center = Offset(cx, cy), radius = rx * stop),
                Offset(cx, cy), ry / rx,
            )
            val glows = listOf(
                glow(p.glowA, .10f * w, 1.12f * h, 1000f * w / DESIGN_W, 560f * w / DESIGN_W, .70f),
                glow(p.glowB, 1.04f * w, -.10f * h, 900f * w / DESIGN_W, 520f * w / DESIGN_W, .72f),
                glow(p.glowC, (-.10f + .35f) * w, (.30f + .35f) * h, .35f * w, .35f * h, 1f),
            )
            val radii = floatArrayOf(1000f * w / DESIGN_W * .70f, 900f * w / DESIGN_W * .72f, .35f * w)      // x the stops given above (.70, .72, 1)
            onDrawBehind {
                drawRect(base)
                glows.forEachIndexed { i, (brush, center, squash) ->
                    withTransform({ scale(1f, squash, pivot = center) }) { drawCircle(brush, radii[i], center) }
                }
            }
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
