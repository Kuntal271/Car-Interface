package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.SpeedVolume
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.ToggleSwitch
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.WaitingCard
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.LocalPalette

private const val LOUDER_WIDE = 900          // up to the switch

/**
 * Sound: the music volume, "Louder with speed" and the engine sound, which are Cockpit's own, and the way to the equaliser, balance and
 * fader, which are not: the unit's DSP is a vendor service this app cannot reach.
 */
@Composable
fun SoundScreen(volume: SystemVolume, engine: EngineSoundUi, louder: LouderUi = LouderUi.HIDDEN, onOpenEq: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        WaitingCard(
            24, 80, 1120, 524, Ic.Eq, "Sound is set on the unit",
            "The equaliser, balance and fader are in the unit's own sound settings. Cockpit can open them, not change them.",
        )
        PillBtn(48, 480, 280, "Open sound settings", onOpenEq, ic = Ic.Eq, primary = true)
        VolumeRow(volume, 360, 480, 760)      // the music volume, here too (night M6)
        // ours, not the unit's: it works whatever the unit's sound app does
        if (louder.shown) {
            Txt("Louder with speed", 22, 26, p.text, Modifier.at(48, 552), weight = FontWeight.SemiBold)
            LouderRow(louder, 1032, 554, Modifier.at(48, 578).width(LOUDER_WIDE.dp))
        }
        EngineSoundWide(engine)
    }
}

/**
 * "Louder with speed" (backlog 8) as the Sound screen shows it: the same setting as Settings > Driving, really applied by the app
 * (MusicVolume.kt). The switch turns it on at Low (or keeps High) and off; High is on the Driving page.
 */
class LouderUi(val value: SpeedVolume, val onChange: (SpeedVolume) -> Unit, val shown: Boolean = true) {
    companion object { val HIDDEN = LouderUi(SpeedVolume.Off, {}, shown = false) }
}

/** What the switch does now, in full, and the switch. */
@Composable
private fun LouderRow(l: LouderUi, switchX: Int, switchY: Int, modifier: Modifier = Modifier) {
    if (!l.shown) return
    val p = LocalPalette.current
    val words = when (l.value) {
        SpeedVolume.Off -> "Off: the music stays where you set it"
        SpeedVolume.Low -> "On: a little louder from 50 km/h, back at the light"
        SpeedVolume.High -> "On, High: up to 4 steps louder from 50 km/h"
    }
    Txt(words, 18, 22, p.dim, modifier, weight = FontWeight.Normal)
    ToggleSwitch(switchX, switchY, l.value != SpeedVolume.Off, label = "Louder with speed") {
        l.onChange(if (l.value == SpeedVolume.Off) SpeedVolume.Low else SpeedVolume.Off)
    }
}
