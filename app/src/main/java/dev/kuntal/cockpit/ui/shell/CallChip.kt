package dev.kuntal.cockpit.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.CallPhase
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.screens.CallNow
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.Radius

/**
 * The call going on, in the status bar beside the clock: it covers nothing. Who, and one button: End, or Answer while it rings. Its tap
 * opens the Phone screen. [narrow]: the next turn is in the middle of the bar and keeps its place, so only the button shows.
 */
@Composable
fun CallChip(call: CallNow, narrow: Boolean, onOpen: () -> Unit, onButton: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val ringing = call.phase == CallPhase.Ringing
    val button = if (ringing) "Answer" else "End"
    val w = if (narrow) NARROW else WIDE
    val shape = RoundedCornerShape(Radius.Key.dp)
    Box(modifier.at(CHIP_X, 0).size(w.dp, 56.dp)) {
        Box(Modifier.at(0, 5).size(w.dp, 46.dp).background(p.s2, shape))
        if (!narrow) Box(Modifier.width((w - BUTTON).dp).fillMaxHeight().tap(true, label = "Phone", onClick = onOpen)) {
            Icon(Ic.Phone, 22, p.cyan, Modifier.at(14, 17))
            val who = call.who ?: if (ringing) "Incoming" else "On a call"
            Txt(who, 21, 26, p.text, Modifier.at(46, 15).width((w - BUTTON - 54).dp), weight = FontWeight.SemiBold)
        }
        Box(Modifier.at(w - BUTTON, 0).size(BUTTON.dp, 56.dp).tap(true, label = "$button call", onClick = onButton), contentAlignment = Alignment.Center) {
            Box(Modifier.size(BUTTON.dp, 46.dp).background(if (ringing) p.accent else p.warn, shape), contentAlignment = Alignment.Center) {
                Txt(button, 21, 26, if (ringing) p.onAccent else p.onWarn, weight = FontWeight.SemiBold)
            }
        }
    }
}

private const val CHIP_X = 290
private const val WIDE = 272
private const val NARROW = 104
private const val BUTTON = 104
