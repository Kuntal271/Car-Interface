package dev.kuntal.cockpit.ui.voice

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.ui.components.Para
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
import kotlinx.coroutines.flow.StateFlow

/**
 * Meg on screen (docs/VOICE.md 3.7a, canvas "Meg voice UX"): no button, only what she heard and what she says. A glow line along the
 * bottom edge, captions above it, the orb on the right, and numbered cards when she asks "which one?". Tapping anywhere closes her.
 * Drawn over the left 1168 px (the dock stays usable). Nothing shows while she is idle.
 *
 * Takes the flow, not its value: the layer collects it itself, so a partial transcript (several a second while she listens)
 * recomposes this layer only, not the whole app shell that hosts it.
 */
@Composable
fun MegLayer(state: StateFlow<MegUi>, onDismiss: () -> Unit, modifier: Modifier = Modifier, onPick: (Int) -> Unit = {}) {
    val ui by state.collectAsStateWithLifecycle()
    if (!ui.visible) return
    val p = LocalPalette.current
    val alert = (ui as? MegUi.Speaking)?.alert
    val tone = if (alert != null) p.warn else p.cyan
    Box(modifier.fillMaxSize()) { MegContent(ui, alert, tone, onDismiss, onPick) }
}

@Composable
private fun MegContent(ui: MegUi, alert: String?, tone: Color, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.at(0, 0).size(1168.dp, 800.dp).background(p.bg.copy(alpha = .6f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    )
    // The cards stay while she listens for the answer: they are what "the second one" refers to.
    val options = (ui as? MegUi.Asking)?.options ?: (ui as? MegUi.Listening)?.options.orEmpty()
    if (options.isNotEmpty()) Choices(options, onPick)
    Box(
        Modifier.at(0, 560).size(1168.dp, 240.dp)
            .background(Brush.verticalGradient(0f to p.bg.copy(alpha = 0f), .2f to p.bg.copy(alpha = .94f), 1f to p.bg.copy(alpha = .98f))),
    ) {
        Column(Modifier.align(Alignment.BottomStart).padding(start = 32.dp, bottom = 34.dp).width(1000.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (alert != null) Row(
                Modifier.clip(RoundedCornerShape(10.dp)).background(p.warn).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { Txt(alert, 20, 24, p.onWarn, weight = FontWeight.SemiBold) }
            when (ui) {
                is MegUi.Listening -> {
                    Txt(ui.asked.ifEmpty { "Listening" }, 18, 22, p.cyan)
                    Para(ui.heard.ifEmpty { "…" }, 40, 46, if (ui.heard.isEmpty()) p.dim else p.text, 1000)
                }
                is MegUi.Working -> { Quote(ui.heard); Para("…", 36, 42, p.dim, 1000) }
                is MegUi.Speaking -> { Quote(ui.heard); Para(ui.says, 36, 42, p.text, 1000) }
                is MegUi.Asking -> { Quote(ui.heard); Para(ui.says, 36, 42, p.text, 1000); Txt(ui.hint, 20, 24, p.cyan) }
                MegUi.Idle -> Unit
            }
        }
        Orb(ui, tone, Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = 34.dp).size(80.dp))
        GlowLine(tone, Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 12.dp).size(1120.dp, 4.dp))
    }
}

@Composable
private fun Quote(heard: String) { if (heard.isNotBlank()) Txt("“$heard”", 20, 24, LocalPalette.current.dim) }

/** The answer cards she offers ("first", "second"), as on the Nav2Choose and Call boards. */
@Composable
private fun Choices(options: List<Option>, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.at(24, 400).width(1120.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        options.forEachIndexed { i, o ->
            Row(
                // A tap on a card answers with it, as saying "the second one" does; it no longer falls through and closes her.
                Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(p.s1).border(1.dp, p.hair, RoundedCornerShape(28.dp))
                    .pointerInput(i) { detectTapGestures { onPick(i) } }.padding(28.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(p.blue), contentAlignment = Alignment.Center) {
                    Txt("${i + 1}", 38, 44, p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt(o.title, 40, 44, p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold)
                    Txt(o.detail, 22, 28, p.dim)
                }
            }
        }
    }
}

/** The line along the bottom: a slow sweep while she listens or talks, steady otherwise. */
@Composable
private fun GlowLine(tone: Color, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val t = rememberInfiniteTransition(label = "meg-line")
    val shift = t.animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = LinearEasing)), label = "sweep")
    // Own layer: the sweep redraws this strip each frame without re-recording the full-screen layer around it. The gradient is built
    // once per size and slid along with translate; shift is read while drawing, so a frame redraws and nothing recomposes.
    Spacer(
        modifier.graphicsLayer().drawWithCache {
            val w = size.width
            val brush = Brush.horizontalGradient(listOf(p.blue, tone, p.blue), startX = -w / 2, endX = w / 2)
            val track = tone.copy(alpha = .25f)
            onDrawBehind {
                val x = shift.value * w
                drawRoundRect(track, size = size, cornerRadius = LINE_CORNER)
                translate(left = x) { drawRect(brush, topLeft = Offset(-x, 0f), size = size) }
            }
        },
    )
}

/** The orb: rings that breathe while listening, a spinner while working, a steady ring while speaking or asking. */
@Composable
private fun Orb(ui: MegUi, tone: Color, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val t = rememberInfiniteTransition(label = "meg-orb")
    val breathe = t.animateFloat(.85f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "breathe")
    // The spinner only turns while she works: an infinite transition would tick it (and redraw) in every state.
    val spin = remember { Animatable(0f) }
    LaunchedEffect(ui is MegUi.Working) {
        if (ui is MegUi.Working) spin.animateTo(360f, infiniteRepeatable(tween(1_100, easing = LinearEasing))) else spin.snapTo(0f)
    }
    Canvas(modifier.graphicsLayer()) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2
        when (ui) {
            is MegUi.Listening -> {
                drawCircle(tone.copy(alpha = .3f), r * breathe.value, c, style = STROKE_2)
                drawCircle(tone.copy(alpha = .55f), r * .82f * breathe.value, c, style = STROKE_3)
                drawCircle(tone, r * .62f, c)
            }
            is MegUi.Working -> {
                drawCircle(p.hair, r * .85f, c, style = STROKE_4)
                val ring = androidx.compose.ui.geometry.Size(r * 1.7f, r * 1.7f)
                drawArc(tone, spin.value, 90f, false, topLeft = Offset(c.x - r * .85f, c.y - r * .85f), size = ring, style = STROKE_4)
                drawCircle(p.s2, r * .62f, c)
            }
            else -> {
                drawCircle(tone, r * .85f, c, style = STROKE_4)
                drawCircle(p.s2, r * .62f, c)
                for (i in -1..1) drawCircle(tone, r * .09f * (if (ui is MegUi.Speaking) breathe.value else 1f), Offset(c.x + i * r * .24f, c.y))
            }
        }
    }
}

// Drawing constants, made once rather than per animation frame.
private val STROKE_2 = Stroke(2f)
private val STROKE_3 = Stroke(3f)
private val STROKE_4 = Stroke(4f)
private val LINE_CORNER = CornerRadius(2f, 2f)
