package dev.kuntal.cockpit.ui.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.core.Box as ScreenBox
import dev.kuntal.cockpit.voice.core.MegLevel
import dev.kuntal.cockpit.voice.core.MegLook
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
import dev.kuntal.cockpit.voice.core.ScreenRun
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Meg's panel over other apps: what MegLayer shows inside Cockpit (what she heard, what she says, her question and its cards), as a
 * compact card at the bottom edge while another app (YouTube Music, Google Maps) is in front. The words are MegLayer's, the mark is
 * the same MegMark. The card takes no touch; only its close button and its choice cards do (each its own window), so the app below
 * stays usable. The run strip of screen control sits at the top edge, so the two never overlap.
 */

/** When the panel floats: Cockpit not in front, Meg active, and during a screen-control run only when she listens or asks. */
object MegPanelRule {
    fun show(ui: MegUi, cockpitInFront: Boolean, run: ScreenRun?): Boolean = when {
        cockpitInFront || !ui.visible -> false
        run == null -> true
        else -> ui is MegUi.Listening || ui is MegUi.Asking
    }

    /** The cards she offers: on screen while she asks, and while she listens for the answer (they are what "the second one" means). */
    fun options(ui: MegUi): List<Option> = (ui as? MegUi.Asking)?.options ?: (ui as? MegUi.Listening)?.options.orEmpty()
}

/** Where the panel, its close button and its choice cards sit on a screen of [width] x [height] pixels. Pure. */
data class MegPanelLayout(val width: Int, val height: Int, val choices: Int) {
    /** Design px to screen px, as Cockpit's canvas scales its 1280 x 800 design. */
    val scale: Float = min(width / DESIGN_W.toFloat(), height / DESIGN_H.toFloat())

    private fun px(design: Int) = (design * scale).roundToInt()

    val panel: ScreenBox get() {
        val w = px(PANEL_W)
        val h = px(if (choices > 0) TEXT_H + CHOICE_H + PAD else TEXT_H)
        val left = (width - w) / 2
        val bottom = height - px(MARGIN)
        return ScreenBox(left, bottom - h, left + w, bottom)
    }

    val close: ScreenBox get() {
        val p = panel
        val s = px(CLOSE); val i = px(INSET)
        return ScreenBox(p.right - i - s, p.top + i, p.right - i, p.top + i + s)
    }

    /** The choice cards, left to right, along the panel's bottom. */
    val cards: List<ScreenBox> get() {
        if (choices <= 0) return emptyList()
        val p = panel
        val gap = px(GAP); val pad = px(PAD)
        val w = (p.right - p.left - 2 * pad - gap * (choices - 1)) / choices
        val top = p.bottom - pad - px(CHOICE_H)
        return List(choices) { i -> val l = p.left + pad + i * (w + gap); ScreenBox(l, top, l + w, p.bottom - pad) }
    }

    companion object {
        const val DESIGN_W = 1280
        const val DESIGN_H = 800
        const val PANEL_W = 1000
        const val TEXT_H = 128
        const val CHOICE_H = 96
        const val MARGIN = 16
        const val PAD = 16
        const val GAP = 12
        const val CLOSE = 56
        const val INSET = 12
        const val MARK = 56
    }
}

/** The card: Meg's mark, what she heard and what she says, laid out in [layout]'s panel. Fills its own window; takes no touch. */
@Composable
fun MegPanelCard(ui: MegUi, layout: MegPanelLayout, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val d = LocalDensity.current
    fun dp(design: Int): Dp = with(d) { (design * layout.scale).toDp() }
    fun sp(design: Int): TextUnit = with(d) { (design * layout.scale).toSp() }
    Box(modifier.fillMaxSize().background(p.s2, RoundedCornerShape(dp(RADIUS))).border(dp(1), p.hair, RoundedCornerShape(dp(RADIUS)))) {
        Row(
            Modifier.padding(start = dp(MegPanelLayout.PAD), top = dp(MegPanelLayout.PAD), end = dp(MegPanelLayout.CLOSE + 2 * MegPanelLayout.INSET)),
            horizontalArrangement = Arrangement.spacedBy(dp(GAP)),
        ) {
            val motion = rememberMegMotion(MegLook.of(ui), level = { MegLevel.value })
            MegMark(motion, Modifier.size(dp(MegPanelLayout.MARK)))
            Column(verticalArrangement = Arrangement.spacedBy(dp(LINE_GAP))) { Words(ui, ::sp) }
        }
    }
}

/** The same lines MegLayer shows, smaller: the label or the quote, then the main line, then the hint. */
@Composable
private fun Words(ui: MegUi, sp: (Int) -> TextUnit) {
    val p = LocalPalette.current
    val alert = (ui as? MegUi.Speaking)?.alert
    if (alert != null) Line(alert, p.warn, sp(SMALL), FontWeight.SemiBold)
    when (ui) {
        is MegUi.Listening -> {
            Line(ui.asked.ifEmpty { "Listening" }, p.cyan, sp(SMALL), FontWeight.Medium)
            Line(ui.heard.ifEmpty { "\u2026" }, if (ui.heard.isEmpty()) p.dim else p.text, sp(MAIN), FontWeight.SemiBold, lines = 2)
        }
        is MegUi.Working -> { Quote(ui.heard, sp); Line("\u2026", p.dim, sp(MAIN), FontWeight.SemiBold) }
        is MegUi.Speaking -> { Quote(ui.heard, sp); Line(ui.says, p.text, sp(MAIN), FontWeight.SemiBold, lines = 2) }
        is MegUi.Asking -> { Quote(ui.heard, sp); Line(ui.says, p.text, sp(MAIN), FontWeight.SemiBold); Line(ui.hint, p.cyan, sp(SMALL), FontWeight.Medium) }
        MegUi.Idle -> Unit
    }
}

@Composable
private fun Quote(heard: String, sp: (Int) -> TextUnit) {
    if (heard.isNotBlank()) Line("\u201C$heard\u201D", LocalPalette.current.dim, sp(SMALL), FontWeight.Medium)
}

@Composable
private fun Line(text: String, color: Color, size: TextUnit, weight: FontWeight, lines: Int = 1) =
    BasicText(text, style = TextStyle(color = color, fontSize = size, fontWeight = weight, fontFamily = CockpitFonts.Condensed),
        maxLines = lines, overflow = TextOverflow.Ellipsis)

/** The close button, filling its own window: closes her, as a tap on MegLayer's backdrop does inside Cockpit. */
@Composable
fun MegPanelClose(layout: MegPanelLayout, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val size = with(LocalDensity.current) { (CLOSE_SP * layout.scale).toSp() }
    Box(
        modifier.fillMaxSize().background(p.s3, CircleShape).semantics { contentDescription = "Close Meg" }
            .clickable(role = Role.Button, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) { BasicText("\u00D7", style = TextStyle(color = p.text, fontSize = size, fontWeight = FontWeight.SemiBold)) }
}

/** One of her answer cards, filling its own window: a tap answers with it, as saying "the second one" does. */
@Composable
fun MegPanelChoice(index: Int, option: Option, layout: MegPanelLayout, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val d = LocalDensity.current
    fun dp(design: Int): Dp = with(d) { (design * layout.scale).toDp() }
    fun sp(design: Int): TextUnit = with(d) { (design * layout.scale).toSp() }
    Row(
        modifier.fillMaxSize().background(p.s1, RoundedCornerShape(dp(CARD_R))).border(dp(1), p.hair, RoundedCornerShape(dp(CARD_R)))
            .clickable(role = Role.Button) { onPick(index) }.padding(horizontal = dp(MegPanelLayout.PAD)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(dp(GAP)),
    ) {
        Box(Modifier.size(dp(NUMBER)).background(p.blue, CircleShape), contentAlignment = Alignment.Center) {
            val number = TextStyle(color = p.text, fontSize = sp(MAIN), fontWeight = FontWeight.SemiBold, fontFamily = CockpitFonts.Condensed)
            BasicText("${index + 1}", style = number)
        }
        Column {
            Line(option.title, p.text, sp(MAIN), FontWeight.SemiBold)
            Line(option.detail, p.dim, sp(SMALL), FontWeight.Medium)
        }
    }
}

private const val RADIUS = 24
private const val CARD_R = 18
private const val GAP = 14
private const val LINE_GAP = 2
private const val SMALL = 18
private const val MAIN = 26
private const val CLOSE_SP = 30
private const val NUMBER = 48
