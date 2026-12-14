package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.EngineSoundLevel
import dev.kuntal.cockpit.data.EngineStyle
import dev.kuntal.cockpit.ui.components.Chips
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.IconLabelAt
import dev.kuntal.cockpit.ui.components.OptionChip
import dev.kuntal.cockpit.ui.components.SegSlider
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.TxtR
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.theme.LocalPalette

/** The synthetic engine note on the Sound screen: a style (Off by default) and its level, 0..100. */
class EngineSoundUi(val style: EngineStyle, val level: Int, val onStyle: (EngineStyle) -> Unit, val onLevel: (Int) -> Unit)

/**
 * The level slider's callback, the same object for the whole drag. Each move saves the setting, which builds a new [EngineSoundUi];
 * a new callback every time restarted the slider's touch handling, so a drag stopped after its first step.
 */
@Composable
private fun levelDrag(e: EngineSoundUi): (Float) -> Unit {
    val onLevel by rememberUpdatedState(e.onLevel)
    val last = remember { intArrayOf(-1) }
    return remember {
        { f: Float ->
            val v = Math.round(f * EngineSoundLevel.MAX)
            if (v != last[0]) { last[0] = v; onLevel(v) }        // one settings write per step, not per pixel
        }
    }
}

/** Chip widths for the compact card (Off, Sport 4, V8, Rally): measured to fit 305 px with 8 px gaps. */
private val COMPACT_W = intArrayOf(60, 92, 54, 74)

/** The compact card next to Volume (345 x 150 at 369, 626) when the equaliser takes the rest of the screen. */
@Composable
fun EngineSoundCompact(e: EngineSoundUi, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Box(Modifier.at(369, 626).size(345.dp, 150.dp).card())
    IconLabelAt(393, 643, Ic.Gauge, "Engine sound")
    TxtR("Level ${e.level}", 19, 26, p.dim, right = 690, y = 645, w = 120)
    var x = 389
    EngineStyle.entries.forEachIndexed { i, s ->
        val w = COMPACT_W.getOrElse(i) { 74 }
        OptionChip(x, 682, w, s.label, null, s == e.style, { e.onStyle(s) }, h = 40)
        x += w + 8
    }
    // 44 high to touch: as much as the card leaves under the chips without the two touch areas overlapping
    SegSlider(393, 748, 297, 12, 20, frac = { e.level / EngineSoundLevel.MAX.toFloat() }, hit = 44, onFrac = levelDrag(e))
}

/** The full-width card under the "Sound is set on the unit" panel (1120 x 160 at 24, 616). */
@Composable
fun EngineSoundWide(e: EngineSoundUi, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Box(Modifier.at(24, 616).size(1120.dp, 160.dp).card())
    IconLabelAt(48, 636, Ic.Gauge, "Engine sound")
    Txt("Made live from rpm, throttle and boost · plays over your music", 18, 22, p.dim, Modifier.at(48, 666), weight = FontWeight.Normal)
    Box(Modifier.at(48, 700)) { Chips(EngineStyle.entries, e.style, { it.label }) { e.onStyle(it) } }
    IconLabelAt(700, 636, Ic.Vol, "Level")
    TxtR(e.level.toString(), 23, 28, p.text, right = 1096, y = 636, w = 80, weight = FontWeight.SemiBold)
    SegSlider(700, 717, 396, 22, 20, frac = { e.level / EngineSoundLevel.MAX.toFloat() }, knob = true, onFrac = levelDrag(e))
}
