package dev.kuntal.cockpit.ui.voice

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.NOT_MEASURED
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.SkinArt
import dev.kuntal.cockpit.ui.theme.fitted
import dev.kuntal.cockpit.ui.theme.pictureLight
import dev.kuntal.cockpit.ui.theme.rememberDrawing
import dev.kuntal.cockpit.voice.core.MegLook
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/*
 * Meg's mark (docs/VOICE.md 3.7b): a core inside a ring of short segments (the app's segmented-gauge language, like a lit dial),
 * and its twin, the light line along the bottom of her layer. Both say the same thing the same way, so the driver learns it once:
 *
 *   light drawn IN towards her  = she is taking your words (listening; "your turn" adds light gathering in from outside)
 *   light pushed OUT from her   = she is speaking (bright core, rings moving out)
 *   light turning round         = she is working it out
 *   amber                       = the car needs you (the only time amber is used)
 *
 * Peripheral vision sees brightness, size and motion direction, not colour or detail, so every look differs in those first.
 * Nothing flashes: brightness changes are slow (rings over 1.4-2.4 s) or small (the voice moves size more than brightness).
 *
 * Cost: one frame loop per motion (MegMotion.kt; none while the look is still) writes two floats; the draw lambdas read them, so a
 * frame redraws the mark's own layer and recomposes nothing. Brushes and strokes are built once per size in drawWithCache. Per frame: at most 12
 * arcs and a few circles or rects with cached gradients, no paths, no blur, no allocation.
 */

/** Meg's mark on its own: the status bar button, Settings. [level] makes it follow a mic. */
@Composable
fun MegMark(look: MegLook, modifier: Modifier = Modifier, level: (() -> Float)? = null) = MegMark(rememberMegMotion(look, level), modifier)

/** The mark (square) for a [motion] shared with a [MegLine]. */
@Composable
fun MegMark(motion: MegMotion, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val look = motion.look
    p.skin?.art?.companion?.let { CompanionMark(it, motion, modifier); return }
    val tone = toneOf(look, p)
    val ring = if (look == MegLook.Idle) p.sky else tone
    Spacer(
        modifier.graphicsLayer().drawWithCache {
            val g = Glyph(size, tone, density)
            onDrawBehind { drawGlyph(look, motion.time.floatValue, motion.energy.floatValue, g, tone, ring) }
        },
    )
}

/** Her mark in a look with a cast: the creature she is there, who listens, thinks or talks, and bobs a little with the voice. */
@Composable
private fun CompanionMark(who: SkinArt.Companion, motion: MegMotion, modifier: Modifier = Modifier) {
    var px by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(NOT_MEASURED) }
    val light = pictureLight()
    val pose = rememberDrawing(
        when (motion.look) {
            MegLook.Idle -> who.idle
            MegLook.Listening, MegLook.YourTurn -> who.listen
            MegLook.Thinking -> who.think
            MegLook.Speaking, MegLook.Alert -> who.talk
        },
        if (px == NOT_MEASURED) px else (px * who.scale).toInt(),
    )
    // the last pose stays until the next one is decoded: she used to blink out at every change of pose (night review L9, L15, L27)
    var held by androidx.compose.runtime.remember(who) { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    androidx.compose.runtime.SideEffect { if (pose != null) held = pose }
    val still = dev.kuntal.cockpit.ui.theme.LocalSettings.current.motion == dev.kuntal.cockpit.data.MotionMode.Reduced
    androidx.compose.foundation.Canvas(modifier.onSizeChanged { px = maxOf(it.width, it.height) }.graphicsLayer()) {
        val e = if (still) 0f else motion.energy.floatValue
        val (rock, swell) = companionMove(motion.look, motion.time.floatValue, still)
        val shown = pose ?: held
        translate(top = -size.height * BOB * e) {
            rotate(rock, Offset(size.width / 2, size.height)) { scale(who.scale + BOB * e + swell) { shown?.let { fitted(it, light = light) } } }
        }
    }
}

/**
 * How the companion moves on its own, in degrees of rock and extra scale: thinking, a slow rock on her feet; her turn (she waits
 * for the answer), a gentle swell. She stood still in both (night review L9). Nothing moves under Reduced motion.
 */
internal fun companionMove(look: MegLook, t: Float, still: Boolean): Pair<Float, Float> = when {
    still || t.isNaN() -> 0f to 0f
    look == MegLook.Thinking -> ROCK_DEG * sin(2f * PI.toFloat() * cycle(t, ROCK_S)) to 0f
    look == MegLook.YourTurn -> 0f to SWELL * hump(cycle(t, SWELL_S))
    else -> 0f to 0f
}

private const val ROCK_DEG = 4f
private const val ROCK_S = 2.4f
private const val SWELL = .05f
private const val SWELL_S = 1.6f
private const val BOB = .06f

/**
 * The light line along the bottom of her layer: a [LINE_DP] line on the bottom edge less [LINE_INSET_DP].
 */
@Composable
fun MegLine(motion: MegMotion, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val look = motion.look
    val tone = toneOf(look, p)
    Spacer(
        modifier.graphicsLayer().drawWithCache {
            val l = Line(size, LINE_DP.dp.toPx(), LINE_INSET_DP.dp.toPx(), tone)
            onDrawBehind { drawMegLine(look, motion.time.floatValue, motion.energy.floatValue, l, tone) }
        },
    )
}

private fun toneOf(look: MegLook, p: Palette) = if (look == MegLook.Alert) p.warn else p.cyan

/** 0..1 through a cycle of [period] seconds. */
private fun cycle(t: Float, period: Float): Float { val x = t / period; return x - floor(x) }

/** Rises and falls once over a cycle: 0 at both ends, 1 in the middle. */
private fun hump(ph: Float) = sin(PI.toFloat() * ph)

// ---- The mark --------------------------------------------------------------------------------------------------------------------

/** Everything the mark draws with, made once per size. */
private class Glyph(size: Size, tone: Color, density: Float) {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = size.minDimension / 2f
    val ringR = r * RING_K
    // Small marks (the status bar) get fewer, longer segments: twelve would blur into a grey ring at 28 px.
    val n = if (r * 2f < SMALL_DP * density) SEGMENTS_SMALL else SEGMENTS
    val step = FULL_DEG / n
    private val strokeW = max(r * STROKE_K, MIN_STROKE_DP * density)
    val seg = Stroke(strokeW, cap = StrokeCap.Round)
    val thin = Stroke(strokeW * THIN_K)
    // A round cap reaches half the stroke past each end, so the arc is cut that much shorter to keep the gap the eye sees.
    val sweep = (step * (1f - GAP_K) - Math.toDegrees((strokeW / ringR).toDouble()).toFloat()).coerceAtLeast(1f)
}

private fun DrawScope.drawGlyph(look: MegLook, t: Float, e: Float, g: Glyph, tone: Color, ring: Color) {
    when (look) {
        MegLook.Idle -> {
            segments(g, ring, IDLE_RING + (1f - IDLE_RING) * e, 1f)
            drawCircle(tone, g.r * (CORE_IDLE + CORE_LIVE * e), g.c)
        }
        MegLook.Listening, MegLook.YourTurn -> {
            val breath = .5f + .5f * sin(TAU * t / BREATH_S)
            segments(g, tone, RING_LISTEN + (1f - RING_LISTEN) * e, 1f + RING_SWELL * e)
            drawCircle(tone, g.r * (CORE_LISTEN + CORE_LIVE * e), g.c)
            if (look == MegLook.YourTurn) {
                // A ring closing in from outside onto the segments, over and over: "over to you".
                val ph = cycle(t, GATHER_S)
                drawCircle(tone, g.ringR * (GATHER_FROM - (GATHER_FROM - 1f) * ph), g.c, alpha = GATHER_ALPHA * hump(ph), style = g.thin)
            }
        }
        MegLook.Thinking -> {
            val head = (t * SPIN_DEG_S) % FULL_DEG
            for (i in 0 until g.n) {
                val behind = ((head - i * g.step) % FULL_DEG + FULL_DEG) % FULL_DEG       // degrees this segment trails the head by
                val tail = (1f - behind / TAIL_DEG).coerceAtLeast(0f)
                arc(g, i, tone, THINK_FLOOR + (1f - THINK_FLOOR) * tail * tail)
            }
            drawCircle(tone, g.r * CORE_THINK, g.c, alpha = THINK_CORE_ALPHA)
        }
        MegLook.Speaking, MegLook.Alert -> {
            segments(g, tone, RING_SPEAK + RING_SPEAK_VOICE * e, 1f)
            drawCircle(tone, g.r * (CORE_SPEAK + CORE_SPEAK_VOICE * e), g.c)
            // A ring leaving the segments outward: the opposite of "your turn".
            val ph = cycle(t, if (look == MegLook.Alert) RIPPLE_ALERT_S else RIPPLE_S)
            // It fades in as it leaves, so it never sits on the segments and closes them into a plain ring.
            val a = RIPPLE_ALPHA * (1f - ph) * (ph * RIPPLE_FADE_IN).coerceAtMost(1f)
            drawCircle(tone, g.ringR * (RIPPLE_FROM + RIPPLE_REACH * ph), g.c, alpha = a, style = g.thin)
        }
    }
}

/** The ring of segments, [k] times its size. The arc box is worked out here: Offset and Size are plain values, nothing is allocated. */
private fun DrawScope.segments(g: Glyph, color: Color, alpha: Float, k: Float) { for (i in 0 until g.n) arc(g, i, color, alpha, k) }

private fun DrawScope.arc(g: Glyph, i: Int, color: Color, alpha: Float, k: Float = 1f) {
    val rr = g.ringR * k
    drawArc(color, TOP_DEG + i * g.step - g.sweep / 2f, g.sweep, false, Offset(g.c.x - rr, g.c.y - rr), Size(rr * 2f, rr * 2f), alpha.coerceIn(0f, 1f), g.seg)
}

// ---- The line --------------------------------------------------------------------------------------------------------------------

/** Everything the line draws with, made once per size. */
private class Line(size: Size, lineH: Float, inset: Float, tone: Color) {
    val w = size.width
    val top = size.height - inset - lineH
    val c = Offset(w / 2f, top + lineH / 2f)
    val lineH = lineH
    val corner = CornerRadius(lineH / 2f, lineH / 2f)
    val packetW = w * PACKET_K
    // The lit part fades to nothing at its ends, so scaling it about the centre never shows a hard end. One hue only: a blend from
    // cobalt into Midnight's lime would pass through green (docs/DESIGN.md, rule 2).
    val span = Brush.horizontalGradient(
        0f to tone.copy(alpha = 0f), .2f to tone.copy(alpha = SPAN_EDGE), .5f to tone, .8f to tone.copy(alpha = SPAN_EDGE), 1f to tone.copy(alpha = 0f),
        startX = 0f, endX = w,
    )
    val packet = Brush.horizontalGradient(0f to Color.Transparent, .5f to tone, 1f to Color.Transparent, startX = -packetW / 2f, endX = packetW / 2f)
}

private fun DrawScope.drawMegLine(look: MegLook, t: Float, e: Float, l: Line, tone: Color) {
    drawRoundRect(tone, Offset(0f, l.top), Size(l.w, l.lineH), l.corner, alpha = if (look == MegLook.YourTurn) TRACK_TURN else TRACK)
    when (look) {
        MegLook.Idle -> Unit
        MegLook.Listening, MegLook.YourTurn -> {
            val breath = .5f + .5f * sin(TAU * t / BREATH_S)
            val k = SPAN_LISTEN + SPAN_BREATH * breath + (1f - SPAN_LISTEN - SPAN_BREATH) * e
            span(l, k)
            if (look == MegLook.YourTurn) {
                // Light running in from both ends to the middle: "over to you".
                val ph = cycle(t, GATHER_S)
                packets(l, (1f - ph) * l.w / 2f, hump(ph))
            }
        }
        MegLook.Thinking -> {
            val x = l.w * (SWEEP_FROM + (1f - 2f * SWEEP_FROM) * cycle(t, SWEEP_S))
            packet(l, x, 1f)
        }
        MegLook.Speaking, MegLook.Alert -> {
            val k = SPAN_SPEAK + (1f - SPAN_SPEAK) * e
            span(l, k)
            // Light running out from the middle to both ends: the opposite of "your turn".
            val ph = cycle(t, if (look == MegLook.Alert) RIPPLE_ALERT_S else RIPPLE_S)
            packets(l, ph * l.w / 2f, hump(ph))
        }
    }
}

private fun DrawScope.span(l: Line, k: Float) =
    scale(k.coerceIn(0f, 1f), 1f, l.c) { drawRoundRect(l.span, Offset(0f, l.top), Size(l.w, l.lineH), l.corner) }

/** Two bright packets [d] from the middle, mirrored. */
private fun DrawScope.packets(l: Line, d: Float, alpha: Float) {
    val a = alpha.coerceIn(0f, 1f)
    packet(l, l.c.x - d, a)
    packet(l, l.c.x + d, a)
}

/** A bright packet centred on [x]. The packet brush is made around 0, so it is moved there, not redrawn. */
private fun DrawScope.packet(l: Line, x: Float, alpha: Float) = translate(left = x) {
    drawRect(l.packet, Offset(-l.packetW / 2f, l.top), Size(l.packetW, l.lineH), alpha)
}

// ---- Numbers (fractions of the mark's radius or the line's width unless named otherwise) ----------------------------------------

private const val TAU = 2f * PI.toFloat()

private const val FULL_DEG = 360f
private const val TOP_DEG = -90f
private const val SEGMENTS = 12
private const val SEGMENTS_SMALL = 8
private const val SMALL_DP = 40
private const val GAP_K = .38f                 // of each segment's share of the ring
private const val RING_K = .72f
private const val STROKE_K = .11f
private const val MIN_STROKE_DP = 2.5f
private const val THIN_K = .6f

private const val IDLE_RING = .8f
private const val CORE_IDLE = .2f
private const val CORE_LIVE = .1f
private const val BREATH_S = 2.4f
private const val RING_LISTEN = .6f
private const val RING_SWELL = .1f
private const val CORE_LISTEN = .15f
private const val GATHER_S = 1.8f
private const val GATHER_FROM = 1.38f
private const val GATHER_ALPHA = .85f

private const val SPIN_DEG_S = 300f             // a turn in 1.2 s: clearly moving, never a blur
private const val TAIL_DEG = 160f
private const val THINK_FLOOR = .22f
private const val CORE_THINK = .13f
private const val THINK_CORE_ALPHA = .8f

private const val RING_SPEAK = .4f
private const val RING_SPEAK_VOICE = .35f
private const val CORE_SPEAK = .3f
private const val CORE_SPEAK_VOICE = .12f
private const val RIPPLE_S = 1.4f
private const val RIPPLE_ALERT_S = 2.4f        // amber moves slower than her normal voice: a warning, never a flash
private const val RIPPLE_FROM = 1.1f
private const val RIPPLE_REACH = .3f
private const val RIPPLE_FADE_IN = 4f
private const val RIPPLE_ALPHA = .7f

private const val LINE_DP = 4
private const val LINE_INSET_DP = 12
private const val TRACK = .16f
private const val TRACK_TURN = .26f
private const val PACKET_K = .14f
private const val SPAN_LISTEN = .22f
private const val SPAN_BREATH = .06f
private const val SPAN_SPEAK = .55f
private const val SPAN_EDGE = .45f
private const val SWEEP_S = 1.6f
private const val SWEEP_FROM = .08f
