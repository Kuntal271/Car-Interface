package dev.kuntal.cockpit.ui.components

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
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

/** Place a child at design coordinates (x, y) of its parent box. */
fun Modifier.at(x: Int, y: Int): Modifier = absoluteOffset(x.dp, y.dp)

/** Text with the line box fixed to [h] design px (like the CSS boxes the screens were measured from); glyphs centred in it. */
@Composable
fun Txt(
    text: String, size: Int, h: Int, color: Color,
    modifier: Modifier = Modifier,
    family: FontFamily = CockpitFonts.Barlow,
    weight: FontWeight = FontWeight.Medium,
    align: TextAlign = TextAlign.Start,
    letterSpacing: TextUnit = 0.012.em,       // Ford sets .012em on all text; numerals pass 0
    tnum: Boolean = false,                     // tabular figures for live values (digits keep one width, so numbers do not jitter)
    maxLines: Int = 1,                         // 2 for labels that may wrap (app names); a line that still does not fit ends in "…"
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color, fontSize = size.sp, fontFamily = family, fontWeight = weight, lineHeight = h.sp, textAlign = align,
            letterSpacing = letterSpacing, fontFeatureSettings = if (tnum) "tnum" else null,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ),
        maxLines = maxLines, softWrap = maxLines > 1, overflow = TextOverflow.Ellipsis,
    )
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
            color = color, fontSize = size.sp, fontFamily = CockpitFonts.Barlow, fontWeight = weight, lineHeight = h.sp,
            textAlign = align, letterSpacing = 0.012.em, platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ),
    )
}

/** Text whose string is computed from state. Only recomposes when the *string* changes, not on every telemetry sample. */
@Composable
fun LiveTxt(
    read: () -> String, size: Int, h: Int, color: Color,
    modifier: Modifier = Modifier,
    family: FontFamily = CockpitFonts.Barlow,
    weight: FontWeight = FontWeight.Medium,
    align: TextAlign = TextAlign.Start,
    letterSpacing: TextUnit = 0.012.em,
    tnum: Boolean = false,
) {
    val r by rememberUpdatedState(read)
    val s by remember { derivedStateOf { r() } }
    Txt(s, size, h, color, modifier, family, weight, align, letterSpacing, tnum)
}

/** Glass card: Ford-surface fill, soft top sheen, 1 px hairline and a 1 px top highlight. Radius 24. */
@Composable
fun Modifier.card(fillAlpha: Float = 1f, radius: Dp = 24.dp, flat: Boolean = false, s2: Boolean = false): Modifier {
    val p = LocalPalette.current
    return drawBehind {
        val r = CornerRadius(radius.toPx())
        drawRoundRect((if (s2) p.s2 else p.s1).copy(alpha = fillAlpha), cornerRadius = r)
        if (!flat) drawRoundRect(
            Brush.verticalGradient(0f to Color.White.copy(alpha = .06f), .45f to Color.White.copy(alpha = .016f)),
            cornerRadius = r,
        )
        val hw = 1.dp.toPx()
        drawRoundRect(
            p.hair, topLeft = Offset(hw / 2, hw / 2), size = Size(size.width - hw, size.height - hw),
            cornerRadius = CornerRadius(r.x - hw / 2), style = Stroke(hw),
        )
        clipRect(top = 0f, bottom = 26.dp.toPx()) {
            drawRoundRect(
                Color.White.copy(alpha = .08f), topLeft = Offset(0f, hw), size = Size(size.width, size.height),
                cornerRadius = r, style = Stroke(hw),
            )
        }
    }
}

/** Fully round glass chip. */
@Composable
fun Modifier.pill(fill: Color = Color.Transparent, border: Color? = null): Modifier {
    val p = LocalPalette.current
    return drawBehind {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(fill, cornerRadius = r)
        val hw = 1.dp.toPx()
        drawRoundRect(border ?: p.hair, topLeft = Offset(hw / 2, hw / 2), size = Size(size.width - hw, size.height - hw), cornerRadius = CornerRadius(r.x - hw / 2), style = Stroke(hw))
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

/** Recents / app tile surface: s1 with a soft sheen and a soft hairline, radius 22. */
@Composable
fun Modifier.tile(): Modifier {
    val p = LocalPalette.current
    return drawBehind {
        val r = CornerRadius(22.dp.toPx())
        drawRoundRect(p.s1, cornerRadius = r)
        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .06f), Color.White.copy(alpha = .02f))), cornerRadius = r)
        val hw = 1.dp.toPx()
        drawRoundRect(p.hairSoft, topLeft = Offset(hw / 2, hw / 2), size = Size(size.width - hw, size.height - hw), cornerRadius = CornerRadius(r.x - hw / 2), style = Stroke(hw))
    }
}

/** Transport / action button: round, chip tint with a hairline; the primary one is solid Ford blue. */
@Composable
fun Modifier.roundBtn(primary: Boolean = false): Modifier {
    val p = LocalPalette.current
    return if (primary) pill(fill = p.accent, border = Color.Transparent) else pill(fill = p.chip)
}

/**
 * Children laid out left to right on one shared baseline at design y = [baseline]. Anchored by their left edge at [x],
 * or by their right edge when [alignEnd] (x is then the right edge). [gap] design px between children.
 */
@Composable
fun BaselineRow(x: Int, baseline: Int, gap: Int = 6, alignEnd: Boolean = false, content: @Composable () -> Unit) {
    Layout(content, Modifier) { ms, _ ->
        val ps = ms.map { it.measure(Constraints()) }
        val gp = gap.dp.roundToPx()
        val total = ps.sumOf { it.width } + gp * (ps.size - 1)
        val x0 = if (alignEnd) x.dp.roundToPx() - total else x.dp.roundToPx()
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
