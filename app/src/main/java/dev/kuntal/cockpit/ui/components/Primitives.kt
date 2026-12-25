package dev.kuntal.cockpit.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.ui.theme.LocalSettings
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.absoluteOffset
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.TypeRole
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.displayFont
import dev.kuntal.cockpit.ui.theme.corners
import dev.kuntal.cockpit.ui.theme.rememberDrawing
import dev.kuntal.cockpit.ui.theme.Radius

/** Place a child at design coordinates (x, y) of its parent box. */
fun Modifier.at(x: Int, y: Int): Modifier = absoluteOffset(x.dp, y.dp)

/** Text with the line box fixed to [h] design px (like the CSS boxes the screens were measured from); glyphs centred in it. */
@Composable
fun Txt(
    text: String, size: Int, h: Int, color: Color,
    modifier: Modifier = Modifier,
    family: FontFamily = CockpitFonts.Sans,
    weight: FontWeight = FontWeight.Medium,
    align: TextAlign = TextAlign.Start,
    letterSpacing: TextUnit = 0.em,
    tnum: Boolean = false,                     // tabular figures for live values (digits keep one width, so numbers do not jitter)
    maxLines: Int = 1,                         // 2 for labels that may wrap (app names); a line that still does not fit ends in "…"
) {
    val style = TextStyle(
        color = color, fontSize = size.sp, fontFamily = if (family === CockpitFonts.Condensed) displayFont(size) else family,
        fontWeight = weight, lineHeight = h.sp, textAlign = align,
        letterSpacing = letterSpacing, fontFeatureSettings = if (tnum) Tabular.FEATURES else null,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    if (!tnum) {
        BasicText(text, modifier, style, maxLines = maxLines, softWrap = maxLines > 1, overflow = TextOverflow.Ellipsis)
        return
    }
    // live figures: one width per digit even in a world font without tabular digits (Tabular.kt)
    val m = rememberTextMeasurer()
    val d = LocalDensity.current
    val shown = remember(text, style, d) { Tabular.of(text, style, m, d) }
    BasicText(shown, modifier, style, maxLines = maxLines, softWrap = maxLines > 1, overflow = TextOverflow.Ellipsis)
}

/** [Txt] on a step of the type scale ([dev.kuntal.cockpit.ui.theme.Type]); [h] may still widen the line box for placement. */
@Composable
fun Txt(
    text: String, role: TypeRole, color: Color, modifier: Modifier = Modifier,
    h: Int = role.lh, align: TextAlign = TextAlign.Start, tnum: Boolean = false, maxLines: Int = 1,
) = Txt(text, role.size, h, color, modifier, role.family, role.weight, align, tnum = tnum, maxLines = maxLines)

/** Wrapping paragraph for notices and help text: width is fixed by the caller, height follows the lines. Never truncates. */
@Composable
fun Para(
    text: String, size: Int, h: Int, color: Color, width: Int,
    modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Medium, align: TextAlign = TextAlign.Start,
) {
    BasicText(
        text = text,
        modifier = modifier.width(width.dp),
        style = TextStyle(
            color = color, fontSize = size.sp, fontFamily = CockpitFonts.Sans, fontWeight = weight, lineHeight = h.sp,
            textAlign = align, letterSpacing = 0.em, platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ),
    )
}

/** Text whose string is computed from state. Only recomposes when the *string* changes, not on every telemetry sample. */
@Composable
fun LiveTxt(
    read: () -> String, size: Int, h: Int, color: Color,
    modifier: Modifier = Modifier,
    family: FontFamily = CockpitFonts.Sans,
    weight: FontWeight = FontWeight.Medium,
    align: TextAlign = TextAlign.Start,
    letterSpacing: TextUnit = 0.em,
    tnum: Boolean = false,
) {
    val r by rememberUpdatedState(read)
    val s by remember { derivedStateOf { r() } }
    Txt(s, size, h, color, modifier, family, weight, align, letterSpacing, tnum)
}

/** A card: one flat surface. No outline, sheen or shadow: the step from the background to it is the edge. */
@Composable
fun Modifier.card(fillAlpha: Float = 1f, radius: Dp = Radius.Card.dp, s2: Boolean = false): Modifier {
    val p = LocalPalette.current
    val shape = p.skin?.shape
    if (shape != null) {
        val corner = p.skin.art?.scenery?.corner?.let { rememberDrawing(it) }
        return drawWithCache {
            val surface = with(shape) { card(if (s2) p.s2 else p.s1, p) }
            onDrawBehind { surface(); corner?.let { corners(it, p.skin.art.scenery.at) } }
        }
    }
    return drawBehind { drawRoundRect((if (s2) p.s2 else p.s1).copy(alpha = fillAlpha), cornerRadius = CornerRadius(radius.toPx())) }
}

/** The surface of a key or button: [fill], and an outline only where there is no fill to show its edge (or a [border] is asked for). */
@Composable
fun Modifier.key(fill: Color = Color.Transparent, border: Color? = null): Modifier {
    val line = border ?: if (fill == Color.Transparent) LocalPalette.current.hair else Color.Transparent
    val p = LocalPalette.current
    val shape = p.skin?.shape
    if (shape != null) return drawWithCache {
        val surface = with(shape) { key(fill, line, p) }
        onDrawBehind { surface() }
    }
    return drawBehind {
        val r = CornerRadius(Radius.Key.dp.toPx())
        drawRoundRect(fill, cornerRadius = r)
        val hw = 1.dp.toPx()
        if (line != Color.Transparent) {
            drawRoundRect(line, Offset(hw / 2, hw / 2), Size(size.width - hw, size.height - hw), CornerRadius(r.x - hw / 2), style = Stroke(hw))
        }
    }
}

/** Centre a child of fixed size inside the available space (used for badges that hug their text). */
fun Modifier.fixedSize(w: Int, h: Int): Modifier = layout { m, c ->
    val p = m.measure(c.copy(minWidth = w.dp.roundToPx(), maxWidth = w.dp.roundToPx(), minHeight = h.dp.roundToPx(), maxHeight = h.dp.roundToPx()))
    layout(p.width, p.height) { p.place(0, 0) }
}

/** Place a text so its first baseline lands on design y = [y] (and its left edge on x). Pixel-faithful regardless of font metrics. */
fun Modifier.baselineAt(x: Int, y: Int): Modifier = layout { m, c ->
    val p = m.measure(c)
    val bl = p[FirstBaseline]
    layout(p.width, 0) { p.place(x.dp.roundToPx(), y.dp.roundToPx() - bl) }
}

/** A value and its unit on one shared baseline at design y = [baseline], with a 6 px gap (what the design's flex baseline row does). */
@Composable
fun ValueUnit(x: Int, baseline: Int, value: @Composable () -> Unit, unit: @Composable () -> Unit, gap: Int = 6) {
    Layout({ value(); unit() }, Modifier) { ms, _ ->
        val v = ms[0].measure(Constraints())
        val u = ms.getOrNull(1)?.measure(Constraints())          // a tile may have no unit
        val gp = if (u == null) 0 else gap.dp.roundToPx()
        layout(v.width + gp + (u?.width ?: 0), 0) {
            v.place(x.dp.roundToPx(), baseline.dp.roundToPx() - v[FirstBaseline])
            u?.place(x.dp.roundToPx() + v.width + gp, baseline.dp.roundToPx() - u[FirstBaseline])
        }
    }
}

/** Recents / app tile surface: the same flat card. */
@Composable
fun Modifier.tile(): Modifier = card()

/** Transport / action button: chip tint; the primary one is solid accent. */
@Composable
fun Modifier.roundBtn(primary: Boolean = false): Modifier {
    val p = LocalPalette.current
    return if (primary) key(fill = p.accent) else key(fill = p.chip)
}

/**
 * Children laid out left to right on one shared baseline at design y = [baseline]. Anchored by their left edge at [x],
 * by their right edge when [alignEnd] (x is then the right edge), or by their middle when [center]. [gap] design px between children.
 */
@Composable
fun BaselineRow(x: Int, baseline: Int, gap: Int = 6, alignEnd: Boolean = false, center: Boolean = false, content: @Composable () -> Unit) {
    Layout(content, Modifier) { ms, _ ->
        val ps = ms.map { it.measure(Constraints()) }
        val gp = gap.dp.roundToPx()
        val total = ps.sumOf { it.width } + gp * (ps.size - 1)
        val x0 = x.dp.roundToPx() - when { center -> total / 2; alignEnd -> total; else -> 0 }
        layout(total, 0) {
            var cx = x0
            for (pl in ps) { pl.place(cx, baseline.dp.roundToPx() - pl[FirstBaseline]); cx += pl.width + gp }
        }
    }
}

/**
 * Tap target with press feedback and no ripple: while a finger is down the control shrinks 4 % and dims to 80 %, so a press reads
 * at a glance even on a pill whose fill is drawn outside this modifier. Min touch size is the caller's job (56 dp, [minHit] for 76).
 * Clickables made here say they are buttons (TalkBack, UI tests).
 */
@Composable
fun Modifier.tap(onClick: () -> Unit): Modifier = tap(enabled = true, onClick = onClick)

/**
 * [tap] with a disabled state (no press feedback, no click, announced as disabled), a semantics [role] and, for an icon-only
 * control, a spoken [label].
 */
@Composable
fun Modifier.tap(enabled: Boolean, role: Role? = Role.Button, label: String? = null, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    return pressFeedback(src, enabled)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
        .clickable(interactionSource = src, indication = null, enabled = enabled, role = role, onClick = onClick)
}

/** [tap] whose long press does something else ([onHold], announced as [holdLabel]); without [onHold] a long press is a plain tap. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.tapOrHold(holdLabel: String, onHold: (() -> Unit)?, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    return pressFeedback(src, true).combinedClickable(
        interactionSource = src, indication = null, role = Role.Button,
        onLongClickLabel = holdLabel.takeIf { onHold != null }, onLongClick = onHold, onClick = onClick,
    )
}

/** One of N: a tab, chip or segment. Announced as selected / not selected; pressing a selected one still calls [onClick]. */
@Composable
fun Modifier.tapSelect(selected: Boolean, role: Role = Role.Tab, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    return pressFeedback(src, enabled).selectable(selected, src, null, enabled, role, onClick)
}

/** An on / off control (switch, toggle chip). Announced with its state. */
@Composable
fun Modifier.tapToggle(on: Boolean, role: Role = Role.Switch, enabled: Boolean = true, onToggle: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    return pressFeedback(src, enabled).toggleable(on, src, null, enabled, role) { onToggle() }
}

/**
 * The shared press look: a short squeeze and dim while held. Reduced motion snaps instead of animating (the change still shows).
 * The press is followed in an effect and read only in the layer's draw block, so a press re-draws this control and recomposes
 * nothing (reading it in composition used to recompose the whole screen that built the button, twice per tap).
 */
@Composable
private fun Modifier.pressFeedback(src: MutableInteractionSource, enabled: Boolean): Modifier {
    val reduced = LocalSettings.current.motion == MotionMode.Reduced
    val k = remember { Animatable(0f) }
    LaunchedEffect(src, enabled, reduced) {
        if (!enabled) { k.snapTo(0f); return@LaunchedEffect }
        var down = 0
        src.interactions.collectLatest { i ->
            when (i) { is PressInteraction.Press -> down++; is PressInteraction.Release, is PressInteraction.Cancel -> down = maxOf(0, down - 1) }
            val target = if (down > 0) 1f else 0f
            if (reduced) k.snapTo(target) else k.animateTo(target, tween(PRESS_MS))
        }
    }
    return graphicsLayer {
        val v = k.value
        val sc = 1f - (1f - PRESS_SCALE) * v
        scaleX = sc; scaleY = sc; alpha = 1f - (1f - PRESS_ALPHA) * v
    }
}

private const val PRESS_MS = 90
private const val PRESS_SCALE = .96f
private const val PRESS_ALPHA = .8f
