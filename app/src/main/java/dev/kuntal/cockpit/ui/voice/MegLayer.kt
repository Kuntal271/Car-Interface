package dev.kuntal.cockpit.ui.voice

import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.ui.components.Para
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.core.MegLevel
import dev.kuntal.cockpit.voice.core.MegLook
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
import kotlinx.coroutines.flow.StateFlow

/**
 * Meg on screen (docs/VOICE.md 3.7a, canvas "Meg voice UX"): no button, only what she heard and what she says. A light line along the
 * bottom edge, captions above it, her mark on the right (both drawn by MegMark.kt), and numbered cards when she asks "which one?". A tap on her caption
 * closes her; only while she offers cards is the screen above dimmed (a tap beside them closes her too).
 * Drawn over the left 1168 px (the dock stays usable). Nothing shows while she is idle.
 *
 * Takes the flow, not its value: the layer collects it itself, so a partial transcript (several a second while she listens)
 * recomposes this layer only, not the whole app shell that hosts it.
 *
 * [turnShown]: the next turn stands in the middle of the status bar, where her light line goes. Then the line is only spoken.
 */
@Composable
fun MegLayer(state: StateFlow<MegUi>, onDismiss: () -> Unit, modifier: Modifier = Modifier, turnShown: Boolean = false, onPick: (Int) -> Unit = {}) {
    val ui by state.collectAsStateWithLifecycle()
    if (!ui.visible) return
    val light = (ui as? MegUi.Speaking)?.takeIf { it.light }
    if (light != null) {
        if (!turnShown) Hello(light.says, modifier)
        return
    }
    val alert = (ui as? MegUi.Speaking)?.alert
    Box(modifier.fillMaxSize()) { MegContent(ui, alert, onDismiss, onPick) }
}

/** Her hello of the day, in the middle of the status bar while no turn stands there: under it is nothing to tap, and it lets every touch through. */
@Composable
private fun Hello(says: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(modifier.fillMaxSize()) {
        Row(
            Modifier.at(HELLO_X, 8).widthIn(max = HELLO_W.dp).height(40.dp).clip(RoundedCornerShape(20.dp)).background(p.s2).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Txt(says, 20, 24, p.text, weight = FontWeight.SemiBold) }
    }
}

/** Between the date and Meg's own mark in the bar. */
private const val HELLO_X = 262
private const val HELLO_W = 660

@Composable
private fun MegContent(ui: MegUi, alert: String?, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    // The cards stay while she listens for the answer: they are what "the second one" refers to.
    val options = (ui as? MegUi.Asking)?.options ?: (ui as? MegUi.Listening)?.options.orEmpty()
    // Only a choice the driver's own words led to holds the screen (dimmed, a tap beside the cards closes her). A question she raises
    // herself ("Heading to Office?") dims nothing and takes no tap beside its cards. While she listens, works or speaks the screen
    // above her caption stays as it is and takes its own taps: she used to dim it all and eat every tap until she was done.
    if (options.isNotEmpty()) {
        if (!ui.hers) Box(Modifier.at(0, 0).size(1168.dp, 800.dp).background(p.bg.copy(alpha = .6f)).pointerInput(Unit) { detectTapGestures { onDismiss() } })
    }
    AboveCaption(options, cards = { if (options.isNotEmpty()) Choices(options, onPick) }) { Box(
        // as high as her words need, no more: a short line used to cover a third of the screen
        Modifier.fillMaxWidth().heightIn(min = BAND_MIN.dp)
            .background(p.s1)          // solid: the screen under a see-through band showed through her words
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },          // a tap on her caption closes her
    ) {
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 32.dp, top = 22.dp, bottom = 34.dp).width(1000.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (alert != null) Row(
                Modifier.clip(RoundedCornerShape(Radius.Tag.dp)).background(p.warn).padding(horizontal = 14.dp, vertical = 6.dp),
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
        // The orb and the line are one mark (MegMark.kt): one clock, one level, so they move together. The line stays
        // 12 px above the bottom edge.
        val motion = rememberMegMotion(MegLook.of(ui), level = { MegLevel.value })
        MegMark(motion, Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = 34.dp).size(80.dp))
        MegLine(motion, Modifier.align(Alignment.BottomStart).padding(start = 24.dp).size(1120.dp, 40.dp))
    } }
}

/**
 * Her [caption] along the bottom edge and the [cards] over it: at their own height, or higher when many words make the caption tall. It is
 * solid and stood over the last lines of the cards. While the same [options] are offered the cards do not come down again, so that they
 * stay under the driver's finger when she goes from asking to listening.
 */
@Composable
private fun AboveCaption(options: List<Option>, cards: @Composable () -> Unit, caption: @Composable () -> Unit) {
    val top = remember(options) { intArrayOf(Int.MAX_VALUE) }          // read and written by the layout only
    Layout(listOf(cards, caption), Modifier.at(0, 0).size(1168.dp, 800.dp)) { (cardParts, captionParts), c ->
        val loose = c.copy(minWidth = 0, minHeight = 0)
        val band = captionParts.first().measure(loose)
        val row = cardParts.firstOrNull()?.measure(loose)
        layout(c.maxWidth, c.maxHeight) {
            val bandTop = c.maxHeight - band.height
            if (row != null) {
                top[0] = minOf(top[0], CARDS_Y.dp.roundToPx(), bandTop - CARDS_GAP.dp.roundToPx() - row.height).coerceAtLeast(0)
                row.place(CARDS_X.dp.roundToPx(), top[0])
            }
            band.place(0, bandTop)
        }
    }
}

private const val CARDS_X = 24
private const val CARDS_Y = 400
private const val CARDS_GAP = 12

@Composable
private fun Quote(heard: String) { if (heard.isNotBlank()) Txt("“$heard”", 20, 24, LocalPalette.current.dim) }

/**
 * The answer cards she offers ("first", "second"), as on the Nav2Choose and Call boards. Three share the width that two have, so their words
 * are smaller, in the plain face, and may take a few lines: on one line at full size most ended in "…" and three stops looked the same.
 */
@Composable
private fun Choices(options: List<Option>, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    val many = options.size > 2
    val size = if (many) 28 else 40
    Row(Modifier.width(1120.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        options.forEachIndexed { i, o ->
            Row(
                // A tap on a card answers with it, as saying "the second one" does; it no longer falls through and closes her.
                Modifier.weight(1f).clip(RoundedCornerShape(Radius.Card.dp)).background(p.s1)
                    .pointerInput(i) { detectTapGestures { onPick(i) } }.padding(28.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(Radius.Key.dp)).background(p.s3), contentAlignment = Alignment.Center) {
                    Txt("${i + 1}", 38, 44, p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt(o.title, size, size + 4, p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold, maxLines = if (many) 3 else 1)
                    if (o.detail.isNotBlank()) Txt(o.detail, 22, 28, p.dim, maxLines = if (many) 2 else 1)
                }
            }
        }
    }
}

/** The least height of her caption band, the only part of the screen she takes while she listens, works or speaks: her mark and its margins. */
private const val BAND_MIN = 136
