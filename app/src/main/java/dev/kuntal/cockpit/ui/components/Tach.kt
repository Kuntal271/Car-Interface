package dev.kuntal.cockpit.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.displayFont
import dev.kuntal.cockpit.ui.theme.fitted
import dev.kuntal.cockpit.ui.theme.rememberDrawing
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 270 degree tachometer, geometry from the design (700-unit viewBox scaled to the composable's size).
 * Layer 1 (cached): track, amber redline, ticks, numerals, caption. Never redrawn after the first frame.
 * Layer 2 (per frame): the lit arc and the needle, driven by [rpm], read in the draw phase only.
 */
@Composable
fun Tach(rpm: State<Float>, modifier: Modifier = Modifier.size(600.dp), maxRpm: Float = 7000f, redRpm: Float = 6000f) {
    Box(modifier) {
        TachFace(Modifier.fillMaxSize(), maxRpm, redRpm)
        TachArc(rpm, Modifier.fillMaxSize(), maxRpm)
    }
}

/** The tach's fixed furniture (track, redline, ticks, numerals, caption). Put it in a static layer: it never changes. [bare]: the band alone. */
@Composable
fun TachFace(modifier: Modifier = Modifier.size(600.dp), maxRpm: Float = 7000f, redRpm: Float = 6000f, bare: Boolean = false) {
    val p = LocalPalette.current
    val top = safeMax(maxRpm); val redLine = safeRed(redRpm, top)
    val measurer = rememberTextMeasurer()
    val face = displayFont()
    val road = p.skin?.art?.gauge?.face?.takeIf { !bare }?.let { rememberDrawing(it) }
    Box(
        modifier.drawWithCache {
            val s = size.width / 700f
            val c = Offset(350f * s, 350f * s)
            val r1 = (BAND_R - BAND_W / 2) * s; val rm = BAND_R * s; val sw = BAND_W * s
            val tl = Offset(c.x - rm, c.y - rm); val sz = Size(2 * rm, 2 * rm)
            val redDeg = redLine / top * 270f
            fun pol(r: Float, aDeg: Float): Offset {
                val a = Math.toRadians(aDeg.toDouble())
                return Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat())
            }
            val noPad = PlatformTextStyle(includeFontPadding = false)
            val steps = (top / 500f).roundToInt()
            val numerals = numerals(measurer, face, top, redLine, p.text, p.warn)
            val caption = measurer.measure(
                "rpm \u00D7 1000",
                TextStyle(fontFamily = CockpitFonts.Sans, fontWeight = FontWeight.Medium, fontSize = (24f * s).toSp(), color = p.dim, platformStyle = noPad),
            )
            onDrawBehind {
                if (road != null) clipPath(openBelow(c), ClipOp.Difference) { fitted(road) }
                else if (!bare) drawArc(p.unlit, 135f, redDeg, false, tl, sz, style = Stroke(sw))
                if (bare) drawArc(p.bg.copy(alpha = .55f), 135f, 270f, false, tl, sz, style = Stroke(sw * 1.7f))
                if (bare) drawArc(p.unlit, 135f, redDeg, false, tl, sz, style = Stroke(sw))
                // the red zone at 45 %: visible before the needle gets there, and the lit arc past the redline stands out on it
                drawArc(p.warn.copy(alpha = RED_ZONE), 135f + redDeg, 270f - redDeg, false, tl, sz, style = Stroke(sw))
                if (bare) return@onDrawBehind
                for (k in 0..steps) {
                    val a = -135f + k * 500f / top * 270f
                    val major = k % 2 == 0
                    val red = k * 500f >= redLine
                    drawLine(
                        if (red) p.warn else p.dim,
                        pol(r1 - 8f * s, a), pol(r1 - (if (major) 32f else 20f) * s, a),
                        strokeWidth = (if (major) 5f else 2.5f) * s,
                    )
                }
                for (n in numerals) drawText(n.layout, topLeft = n.at)
                drawText(caption, topLeft = Offset(c.x - caption.size.width / 2f, 642f * s - caption.firstBaseline))
            }
        },
    )
}

/** The lit arc and the needle; [rpm] is read in the draw phase, so a new value redraws only the layer this sits in. */
@Composable
fun TachArc(
    rpm: State<Float>, modifier: Modifier = Modifier.size(600.dp), maxRpm: Float = 7000f, redRpm: Float = Float.NaN,
    numerals: Boolean = false,                  // the face under it carries numerals: the one under the needle is drawn again on top
    needle: State<Float> = rpm,                 // where the needle stands, if not at [rpm]: its start-up sweep (NeedleSweep)
) {
    val p = LocalPalette.current
    val top = safeMax(maxRpm)
    val redFrac = if (redRpm.isNaN()) 1f else safeRed(redRpm, top) / top
    val staffLen = p.skin?.art?.gauge?.needleLen ?: 0f
    val staff = p.skin?.art?.gauge?.needle?.let { rememberDrawing(it) }
    val measurer = rememberTextMeasurer()
    val face = displayFont()
    Box(
        modifier.drawWithCache {
            val s = size.width / 700f
            val c = Offset(350f * s, 350f * s)
            val rm = BAND_R * s; val sw = BAND_W * s
            val tl = Offset(c.x - rm, c.y - rm); val sz = Size(2 * rm, 2 * rm)
            val shown = if (numerals) numerals(measurer, face, top, redFrac * top, p.text, p.warn) else emptyList()
            val halo = Stroke(HALO * s, join = StrokeJoin.Round)
            onDrawBehind {
                val raw = rpm.value / top
                val v = if (raw.isNaN()) 0f else raw.coerceIn(0f, 1f)       // a NaN reading parks the needle instead of a NaN transform
                // cyan up to the redline, the warning colour past it: the lit arc used to stay calm in the red (night review L8)
                val (calm, hot) = litSplit(v, redFrac)
                if (calm > 0f) rotate(135f, c) { drawArc(p.cyan, 0f, calm * 270f, false, tl, sz, style = Stroke(sw)) }
                if (hot > 0f) rotate(135f + calm * 270f, c) { drawArc(p.warn, 0f, hot * 270f, false, tl, sz, style = Stroke(sw)) }
                val n = (needle.value / top).let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) }
                rotate(-135f + n * 270f, c) {
                    if (staff != null) {
                        val h = staffLen * s; val w = h * staff.width / staff.height
                        val at = IntOffset((c.x - w / 2).toInt(), (c.y - (BAND_R + STAFF_OUT) * s).toInt())
                        drawImage(staff, dstOffset = at, dstSize = IntSize(w.toInt(), h.toInt()))
                    } else drawRect(p.accent, Offset(c.x - NEEDLE_W / 2 * s, c.y - (BAND_R + NEEDLE_OUT) * s), Size(NEEDLE_W * s, NEEDLE_LEN * s))
                }
                // the numeral the needle points at is drawn again over it, ringed in the background: the needle hid it (night review L24)
                nearNumeral(n, top)?.let { i -> shown.getOrNull(i) }?.let { num ->
                    drawText(num.layout, color = p.bg, topLeft = num.at, drawStyle = halo)
                    drawText(num.layout, topLeft = num.at)
                }
            }
        },
    )
}

/**
 * How much of the lit arc is calm and how much is past the redline, both as fractions of the dial, for a needle at [v] (0..1) and
 * a redline at [red] (0..1): (0.5, 0) below it, (0.8, 0.1) for 0.9 against a redline at 0.8.
 */
internal fun litSplit(v: Float, red: Float): Pair<Float, Float> {
    val n = if (v.isNaN()) 0f else v.coerceIn(0f, 1f); val r = if (red.isNaN()) 1f else red.coerceIn(0f, 1f)
    return minOf(n, r) to (n - r).coerceAtLeast(0f)
}

private const val RED_ZONE = .45f

/** A dial numeral, measured once, and where its top left goes in the dial's box. */
private class Numeral(val layout: TextLayoutResult, val at: Offset)

/** The numerals 0, 1, 2... (thousands of rpm) on a dial of [top] rpm, in the box being drawn; those from [red] up in [warn]. */
private fun CacheDrawScope.numerals(m: TextMeasurer, face: FontFamily, top: Float, red: Float, text: Color, warn: Color): List<Numeral> {
    val s = size.width / 700f
    val c = Offset(350f * s, 350f * s)
    val r = (BAND_R - BAND_W / 2 - NUMERAL_IN) * s
    val noPad = PlatformTextStyle(includeFontPadding = false)
    val style = TextStyle(fontFamily = face, fontWeight = FontWeight.SemiBold, fontSize = (40f * s).toSp(), platformStyle = noPad)
    return (0..(top / 500f).roundToInt() step 2).map { k ->
        val a = Math.toRadians((-135f + k * 500f / top * 270f).toDouble())
        val layout = m.measure((k / 2).toString(), style.copy(color = if (k * 500f >= red) warn else text))
        val x = c.x + r * sin(a).toFloat(); val y = c.y - r * cos(a).toFloat()
        Numeral(layout, Offset(x - layout.size.width / 2f, y + 13f * s - layout.firstBaseline))
    }
}

/** Which numeral (0 for "0", 1 for "1"...) a needle at [v] (0..1 of a [top] rpm dial) lies across, if any: within [NEAR_DEG] of it. */
internal fun nearNumeral(v: Float, top: Float): Int? {
    if (v.isNaN()) return null
    val perThousand = 1000f / safeMax(top) * 270f
    val i = (v * 270f / perThousand).roundToInt()
    return i.takeIf { abs(v * 270f - i * perThousand) <= NEAR_DEG && i * 1000f <= safeMax(top) }
}

private const val NUMERAL_IN = 62f
private const val NEAR_DEG = 9f
private const val HALO = 7f

/** The scale the dial is drawn for: a broken setting (0, negative, NaN, absurdly high) falls back to a 1000..20000 rpm dial. */
private fun safeMax(maxRpm: Float) = if (maxRpm.isNaN()) DEFAULT_MAX else maxRpm.coerceIn(MIN_SCALE, MAX_SCALE)
private fun safeRed(redRpm: Float, maxRpm: Float) = if (redRpm.isNaN()) maxRpm else redRpm.coerceIn(0f, maxRpm)
private const val DEFAULT_MAX = 7000f
private const val MIN_SCALE = 1000f
private const val MAX_SCALE = 20000f
// In the 700-unit dial: the band's middle radius and width, and the needle across it (how far it reaches out, its length and width).
private const val BAND_R = 310f
private const val BAND_W = 20f
private const val NEEDLE_OUT = 18f
private const val NEEDLE_LEN = 84f
private const val NEEDLE_W = 9f
private const val STAFF_OUT = 34f

/** The quarter under the dial, where the gear and the scale's unit stand: the drawn road stops short of it. */
private fun DrawScope.openBelow(c: Offset) = Path().apply {
    moveTo(c.x, c.y); lineTo(c.x - size.height * .4f, size.height); lineTo(c.x + size.height * .4f, size.height); close()
}
