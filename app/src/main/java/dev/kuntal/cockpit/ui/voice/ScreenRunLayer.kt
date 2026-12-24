package dev.kuntal.cockpit.ui.voice

import androidx.compose.runtime.getValue
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.core.Box as ScreenBox
import dev.kuntal.cockpit.voice.core.MegLook
import dev.kuntal.cockpit.voice.core.ScreenRun

/*
 * What the driver sees while Meg works another app (ADR-0016). Two parts, drawn in two windows: [ScreenRunInfo] (the pill's words
 * and the highlight on the item she is about to act on) takes no touch at all, so the app below keeps every tap; [ScreenRunStop] is
 * the only touchable part. Both are placed from [ScreenRunLayout], in screen pixels. Colours come from the theme's palette.
 */

/**
 * The pill (app, step, doing) and the highlight on [ScreenRun.target]. [originX] and [originY] are where this layer's top left is
 * on the screen, so the highlight lands on the item whatever the window's offset. Never takes a touch.
 */
@Composable
fun ScreenRunInfo(
    run: ScreenRun, layout: ScreenRunLayout, motion: MotionMode, modifier: Modifier = Modifier,
    stopping: Boolean = false, originX: Int = 0, originY: Int = 0,
) {
    val p = LocalPalette.current
    Box(modifier.fillMaxSize()) {
        ScreenRunLayout.toOverlay(run.target, originX, originY)?.let { Highlight(it, layout.scale, motion) }
        val pill = layout.pill
        val d = LocalDensity.current
        fun dp(px: Int): Dp = with(d) { px.toDp() }
        fun sp(design: Int): TextUnit = with(d) { (design * layout.scale).toSp() }
        val ring = if (run.asking && !stopping) p.accent else p.hair
        Row(
            Modifier.offset { IntOffset(pill.left - originX, pill.top - originY) }
                .size(dp(pill.right - pill.left), dp(pill.bottom - pill.top))
                .background(p.s2, RoundedCornerShape(Radius.Key.dp))
                .border(dp(px(layout, if (run.asking) RING_ASKING else RING)), ring, RoundedCornerShape(Radius.Key.dp))
                .padding(start = dp(px(layout, PAD)), end = dp(layout.stop.right - layout.stop.left + px(layout, PAD + ScreenRunLayout.STOP_INSET))),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dp(px(layout, GAP))),
        ) {
            MegMark(if (run.asking) MegLook.YourTurn else MegLook.Thinking, Modifier.size(dp(px(layout, MARK))))
            Column(verticalArrangement = Arrangement.spacedBy(dp(px(layout, LINE_GAP)))) {
                Row(horizontalArrangement = Arrangement.spacedBy(dp(px(layout, GAP)))) {
                    BasicText(run.app, style = style(p.text, sp(APP_SP), FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(ScreenRunWords.step(run), style = style(p.dim, sp(APP_SP), FontWeight.Medium), maxLines = 1)
                }
                val line = ScreenRunWords.doing(run, stopping)
                val tone = if (stopping) p.dim else p.text
                BasicText(line, style = style(tone, sp(DOING_SP), FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (run.asking && !stopping) BasicText(ScreenRunWords.ASK_HINT, style = style(p.cyan, sp(HINT_SP), FontWeight.Medium), maxLines = 1)
            }
        }
    }
}

/** The stop button, filling its own window ([ScreenRunLayout.stop]): the one part of the overlay that takes a touch. */
@Composable
fun ScreenRunStop(layout: ScreenRunLayout, onStop: () -> Unit, modifier: Modifier = Modifier, stopping: Boolean = false) {
    val p = LocalPalette.current
    val d = LocalDensity.current
    Box(
        modifier.fillMaxSize()
            .background(if (stopping) p.s3 else p.warn, RoundedCornerShape(Radius.Key.dp))
            .semantics { contentDescription = "Stop Meg" }
            .clickable(enabled = !stopping, role = Role.Button, onClick = onStop),
        contentAlignment = Alignment.Center,
    ) {
        val size = with(d) { (STOP_SP * layout.scale).toSp() }
        BasicText(ScreenRunWords.STOP, style = style(if (stopping) p.dim else p.onWarn, size, FontWeight.Bold))
    }
}

/** A ring around the item she is about to act on; it breathes unless the driver chose reduced motion. */
@Composable
private fun Highlight(box: ScreenBox, scale: Float, motion: MotionMode) {
    val p = LocalPalette.current
    val alpha by if (motion == MotionMode.Full) {
        rememberInfiniteTransition(label = "target").animateFloat(
            PULSE_LOW, 1f, infiniteRepeatable(tween(PULSE_MS, easing = LinearEasing), RepeatMode.Reverse), label = "target",
        )
    } else androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    Canvas(Modifier.fillMaxSize()) {
        val stroke = RING_TARGET * scale
        val corner = CornerRadius(CORNER * scale)
        val topLeft = Offset(box.left.toFloat() - stroke, box.top.toFloat() - stroke)
        val size = Size((box.right - box.left) + 2 * stroke, (box.bottom - box.top) + 2 * stroke)
        drawRoundRect(p.cyan.copy(alpha = FILL_ALPHA * alpha), topLeft, size, corner)
        drawRoundRect(p.cyan.copy(alpha = alpha), topLeft, size, corner, style = Stroke(stroke))
    }
}

private fun px(layout: ScreenRunLayout, design: Int): Int = (design * layout.scale).toInt().coerceAtLeast(1)

private fun style(color: androidx.compose.ui.graphics.Color, size: TextUnit, weight: FontWeight) =
    TextStyle(color = color, fontSize = size, fontWeight = weight, fontFamily = CockpitFonts.Condensed)

private const val PAD = 24
private const val GAP = 14
private const val LINE_GAP = 2
private const val MARK = 44
private const val RING = 2
private const val RING_ASKING = 4
private const val RING_TARGET = 4f
private const val CORNER = 10f
private const val APP_SP = 20
private const val DOING_SP = 24
private const val HINT_SP = 18
private const val STOP_SP = 28
private const val FILL_ALPHA = .14f
private const val PULSE_LOW = .45f
private const val PULSE_MS = 700
