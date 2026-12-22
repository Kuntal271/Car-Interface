package dev.kuntal.cockpit.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.ui.theme.LocalSettings
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette

/** Dim label with its 22 px line icon in front (8 px gap), as every card label in the design. */
@Composable
fun IconLabelAt(x: Int, y: Int, ic: Ic, text: String, color: Color = LocalPalette.current.dim) {
    Row(Modifier.at(x, y), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(ic, 22, color)
        Txt(text, 19, 26, color)
    }
}

/**
 * The discreet marker every mock-backed screen carries. Hairline pill, dim text, a small dot in the data colour: it reads as a
 * status, not as an alarm (no amber, no red). Hidden in snapshot mode, because the design renders have no such marker.
 */
@Composable
fun DemoMark(x: Int, y: Int, text: String = "Demo data") {
    if (DebugHooks.snapshot) return
    val p = LocalPalette.current
    Row(
        Modifier.at(x, y).height(32.dp).pill(border = p.hair).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(Modifier.size(8.dp)) { drawCircle(p.sky) }
        Txt(text, 18, 22, p.dim, weight = FontWeight.SemiBold)
    }
}

/**
 * A status, not a control: "Stereo", "Connected", "Missed". 28 high, radius 8, a dot in [dot] (the data colour by default, amber
 * for a warning) and no border, so it never looks like the outlined pills that are buttons. Not clickable, by design. Place it with
 * `Modifier.at(x, y)`.
 */
@Composable
fun StatusTag(text: String, modifier: Modifier = Modifier, dot: Color = LocalPalette.current.cyan) {
    val p = LocalPalette.current
    Row(
        modifier.height(28.dp).background(p.chip, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Canvas(Modifier.size(7.dp)) { drawCircle(dot) }
        Txt(text, 17, 22, p.dim, weight = FontWeight.SemiBold)
    }
}

/** The honest empty state: shown instead of numbers when there is no source (and no demo data). */
@Composable
fun WaitingCard(x: Int, y: Int, w: Int, h: Int, ic: Ic, title: String, body: String) {
    val p = LocalPalette.current
    Box(Modifier.at(x, y).size(w.dp, h.dp).card())
    Box(Modifier.at(x, y).size(w.dp, h.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(ic, 56, p.sky)
            androidx.compose.foundation.layout.Spacer(Modifier.height(18.dp))
            Txt(title, 44, 48, p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold)
            androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
            Para(body, 21, 28, p.dim, minOf(w - 120, 640), align = TextAlign.Center)     // under a centred title
        }
    }
}

/**
 * A text pill button: [primary] is solid accent, otherwise the chip tint with a hairline. 56 high by default; whatever [h], the touch
 * area is at least 76 x 76 ([minHit]). Disabled: no fill, a soft hairline and faded text, so it never reads as tappable.
 */
@Composable
fun PillBtn(
    x: Int, y: Int, w: Int, label: String, onClick: () -> Unit,
    h: Int = 56, ic: Ic? = null, primary: Boolean = false, enabled: Boolean = true, size: Int = 21,
) {
    val p = LocalPalette.current
    val fg = when { !enabled -> p.dim.copy(alpha = DISABLED_ALPHA); primary -> p.onAccent; else -> p.text }
    val fill = when { !enabled -> Color.Transparent; primary -> p.accent; else -> p.chip }
    val border = when { !enabled -> p.hairSoft; primary -> Color.Transparent; else -> p.hair }
    // The press feedback wraps the pill (fill included); it used to squeeze only the label inside a fill that stayed put.
    Box(Modifier.at(x, y).size(w.dp, h.dp).minHit().tap(enabled) { onClick() }, contentAlignment = Alignment.Center) {
        Row(
            Modifier.size(w.dp, h.dp).pill(fill = fill, border = border),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (ic != null) Icon(ic, 26, fg)
            Txt(label, size, size + 5, fg, weight = FontWeight.SemiBold)
        }
    }
}

/**
 * A round icon-only button, [size] across (56 by default) with a 76 x 76 touch area. The [label] is required: it is what TalkBack
 * says and what a UI test finds, since there is no visible text. [primary] is solid accent like the play button. Place it with
 * `Modifier.at(x, y)`.
 */
@Composable
fun IconBtn(ic: Ic, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Int = 56, primary: Boolean = false, enabled: Boolean = true) {
    val p = LocalPalette.current
    val fg = when { !enabled -> p.dim.copy(alpha = DISABLED_ALPHA); primary -> p.onAccent; else -> p.text }
    Box(modifier.size(size.dp).minHit().tap(enabled, label = label) { onClick() }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(size.dp).then(if (enabled) Modifier.roundBtn(primary) else Modifier.pill(border = p.hairSoft)), contentAlignment = Alignment.Center) {
            Icon(ic, iconFor(size), fg)
        }
    }
}

/** The icon size that sits well in a round button of [size]: about 45 %, on the icon scale (22, 26, 32). */
private fun iconFor(size: Int) = when { size < 52 -> 22; size < 68 -> 26; else -> 32 }

/**
 * A text action ("Queue ›", "Edit Home ›", "Reset"): 19 SemiBold in the data colour, a trailing chevron when it [nav]igates
 * somewhere, and a touch box at least 76 x 76 however short the text. `Modifier.at(x, y)` places that box; the text is centred in it,
 * so its line box top sits 26 px lower (76 - 23 over 2) and a short label is centred horizontally.
 */
@Composable
fun LinkBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, nav: Boolean = true, enabled: Boolean = true) {
    val p = LocalPalette.current
    val c = if (enabled) p.cyan else p.dim.copy(alpha = DISABLED_ALPHA)
    Box(modifier.minHit().tap(enabled) { onClick() }, contentAlignment = Alignment.Center) {
        Txt(if (nav) "$text \u203A" else text, 19, 23, c, weight = FontWeight.SemiBold)
    }
}

/** A row of text pills (tabs / filters). The pill is [h] high inside a 56 layout box with a 76 high touch area; the selected one is solid accent. */
@Composable
fun <T> TabPills(x: Int, y: Int, options: List<T>, selected: T, label: (T) -> String, h: Int = 48, onSelect: (T) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.at(x - 2, y - (56 - h) / 2), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (o in options) {
            val on = o == selected
            // Taller hit area only: a minimum width as well would widen a short pill's slot and shift the row.
            val hit = Modifier.height(56.dp).padding(horizontal = 2.dp).requiredHeightIn(min = MIN_HIT.dp)
            Box(hit.tapSelect(on) { onSelect(o) }, contentAlignment = Alignment.Center) {
                Row(
                    Modifier.height(h.dp).widthIn(min = MIN_HIT.dp)
                        .pill(fill = if (on) p.accent else p.chip, border = if (on) Color.Transparent else p.hair).padding(horizontal = 26.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) { Txt(label(o), 19, 23, if (on) p.onAccent else p.text, weight = FontWeight.SemiBold) }
            }
        }
    }
}

/** Text right-aligned so its right edge is at design x = [right] and its line box top at [y]. */
@Composable
fun TxtR(text: String, size: Int, h: Int, color: Color, right: Int, y: Int, w: Int = 300, family: androidx.compose.ui.text.font.FontFamily = CockpitFonts.Barlow, weight: FontWeight = FontWeight.Medium, tnum: Boolean = false) {
    Txt(text, size, h, color, Modifier.at(right - w, y).width(w.dp), family, weight, TextAlign.End, tnum = tnum)
}

/**
 * Album-art placeholder: four hairline rings and a round data-colour disc on s2, clipped to a 22 px tile (no artwork source yet).
 * The clip path, stroke and colours are built once per size in the draw cache: Home re-records its static layer on a track change,
 * and a Path allocated per draw was garbage on every one of those.
 */
@Composable
fun AlbumArt(modifier: Modifier) {
    val p = LocalPalette.current
    Spacer(modifier.drawWithCache {
        val tile = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(22.dp.toPx())))
        }
        val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
        val corner = size.width * 0.70710677f                 // farthest-corner distance the design's radial gradient is sized to
        val ring = p.blue.copy(alpha = .25f)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(.01f * corner)
        onDrawBehind {
            clipPath(tile) {
                drawRect(p.s2)
                for (f in ART_RINGS) drawCircle(ring, (f + .005f) * corner, c, style = stroke)
                drawCircle(p.cyan, size.width * .13f, c)
            }
        }
    })
}

private val ART_RINGS = floatArrayOf(.22f, .36f, .52f, .70f)

/**
 * Segmented slider: [n] segments lit up to [frac] (read in the draw phase only), an optional round knob, and a touch strip at
 * least [hit] high (56 by default and never less, whatever is passed: a slider is used while driving; pass [MIN_HIT] where the
 * rows leave room). The strip overflows the bar evenly; nothing clips it. Dragging or tapping calls [onFrac] with 0..1.
 * Pass no [onFrac] for a display-only bar.
 */
@Composable
fun SegSlider(x: Int, y: Int, w: Int, h: Int, n: Int, frac: () -> Float, knob: Boolean = false, hit: Int = 56, onFrac: ((Float) -> Unit)? = null) {
    val p = LocalPalette.current
    val strip = maxOf(h, hit, MIN_SLIDER_HIT)
    val unlit = p.unlit
    val pad = (strip - h) / 2
    // With a knob, its centre travels between knob-radius insets, so at 0 and 100 % it sits inside the slider's box instead of half
    // over the card edge; a touch maps through the same insets, so the knob lands under the finger.
    val inset = if (knob) KNOB_HALO else 0
    var m = Modifier.at(x, y - pad).size(w.dp, strip.dp)
    // Callers pass a fresh lambda on every value they set; keyed on it, the gesture would restart (and the drag die) at each step.
    val latest by rememberUpdatedState(onFrac)
    if (onFrac != null) m = m.pointerInput(inset) {
        val i = inset.dp.toPx()
        fun f(px: Float) = if (size.width <= 2 * i) 0f else ((px - i) / (size.width - 2 * i)).coerceIn(0f, 1f)
        awaitEachGesture {
            val d = awaitFirstDown()
            latest?.invoke(f(d.position.x))
            drag(d.id) { ch -> latest?.invoke(f(ch.position.x)); ch.consume() }
        }
    }
    Canvas(m) {
        // The segments run over the same inset track as the knob, so the knob always marks the end of the lit run.
        val i0 = inset.dp.toPx(); val track = (size.width - 2 * i0).coerceAtLeast(0f)
        val gap = 3.dp.toPx(); val sw = (track - gap * (n - 1)) / n; val hh = h.dp.toPx(); val top = (size.height - hh) / 2
        val raw = frac(); val f = if (raw.isNaN()) 0f else raw.coerceIn(0f, 1f); val lit = Math.round(f * n)
        val corner = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
        for (i in 0 until n) {
            val at = androidx.compose.ui.geometry.Offset(i0 + i * (sw + gap), top)
            drawRoundRect(if (i < lit) p.cyan else unlit, at, androidx.compose.ui.geometry.Size(sw, hh), corner)
        }
        if (knob) {
            // A slider narrower than the knob (it should not happen) gets a centred knob that still fits inside it.
            val c = androidx.compose.ui.geometry.Offset(if (track > 0f) i0 + f * track else size.width / 2, size.height / 2)
            val halo = minOf(KNOB_HALO.dp.toPx(), size.width / 2); val r = minOf(KNOB_R.dp.toPx(), size.width / 2)
            drawCircle(p.cyan.copy(alpha = .22f), halo, c); drawCircle(p.knob, r, c)     // dims at night, white on a light look
        }
    }
}

private const val KNOB_HALO = 24
private const val MIN_SLIDER_HIT = 56
private const val KNOB_R = 17

/**
 * A 44 high toggle / action pill with a small icon in front, in a 56 high layout box with a 76 high touch area ([minHit]).
 * A button that is announced as selected while [on] and as a plain button otherwise (it is used both as a toggle and as an action); [enabled] false greys it
 * out like [PillBtn].
 */
@Composable
fun OptionChip(x: Int, y: Int, w: Int, label: String, ic: Ic?, on: Boolean, onClick: () -> Unit, h: Int = 44, enabled: Boolean = true) {
    val p = LocalPalette.current
    val fg = when { !enabled -> p.dim.copy(alpha = DISABLED_ALPHA); on -> p.onAccent; else -> p.text }
    val fill = when { !enabled -> Color.Transparent; on -> p.accent; else -> p.chip }
    val border = when { !enabled -> p.hairSoft; on -> Color.Transparent; else -> p.hair }
    Box(
        Modifier.at(x, y - (56 - h) / 2).size(w.dp, 56.dp).minHit().tap(enabled, Role.Button) { onClick() }.semantics { if (on) selected = true },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.size(w.dp, h.dp).pill(fill = fill, border = border),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (ic != null) Icon(ic, 20, fg)
            Txt(label, 19, 23, fg, weight = FontWeight.SemiBold)
        }
    }
}

/**
 * On / off switch, 88 x 44 (Ford: a pill, white knob when on), with a 76 high touch area. Off is a hairline track with the knob on
 * the left in the text colour; the knob slides (snaps with reduced motion). Announced as a switch with its state.
 */
@Composable
fun ToggleSwitch(x: Int, y: Int, on: Boolean, onToggle: () -> Unit) = ToggleSwitch(x, y, on, label = null, enabled = true, onToggle = onToggle)

/** [ToggleSwitch] with a spoken [label] (the setting it switches) and a disabled state. */
@Composable
fun ToggleSwitch(x: Int, y: Int, on: Boolean, label: String?, enabled: Boolean = true, onToggle: () -> Unit) {
    val named = if (label != null) Modifier.semantics { contentDescription = label } else Modifier
    Box(
        Modifier.at(x, y - 6).size(88.dp, 56.dp).minHit().tapToggle(on, enabled = enabled) { onToggle() }.then(named),
        contentAlignment = Alignment.Center,
    ) {
        SwitchTrack(on, enabled)
    }
}

/** The switch's drawing alone (88 x 44, track and sliding knob), for a control that owns its own touch area ([SettingToggle]). */
@Composable
internal fun SwitchTrack(on: Boolean, enabled: Boolean = true) {
    val p = LocalPalette.current
    val reduced = LocalSettings.current.motion == MotionMode.Reduced
    val t by animateFloatAsState(if (on) 1f else 0f, if (reduced) snap() else tween(SWITCH_MS), label = "switch")
    Canvas(Modifier.size(88.dp, 44.dp).graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA }) {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(androidx.compose.ui.graphics.lerp(p.unlit, p.accent, t), cornerRadius = r)
        if (t < 1f) {
            val edge = p.hair.copy(alpha = p.hair.alpha * (1f - t))
            drawRoundRect(edge, cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        val knob = androidx.compose.ui.graphics.lerp(p.dim, p.onAccent, t)       // the label colour of a selected pill: legible on any accent
        val cx = 22.dp.toPx() + (size.width - 44.dp.toPx()) * t
        drawCircle(knob, 16.dp.toPx(), androidx.compose.ui.geometry.Offset(cx, size.height / 2))
    }
}

private const val SWITCH_MS = 140
