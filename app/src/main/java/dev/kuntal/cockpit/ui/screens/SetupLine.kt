package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kuntal.cockpit.ReadyAccess
import dev.kuntal.cockpit.data.ReadyRows
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.LocalPalette

/**
 * Home's one quiet line on the first days (backlog 20): "Microphone and location to set up", above the shortcuts, while the microphone
 * or location is not OK. A tap opens Settings > Ready to drive ([onOpen]). Read again each time Home comes to the front; gone once
 * both are allowed. It covers nothing and asks for nothing.
 */
@Composable
fun SetupLine(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    var reads by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var first = true
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { if (first) first = false else reads++ } }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val line = remember(reads) { ReadyRows.homeLine(ReadyRows.all(ReadyAccess.states(ctx, null))) } ?: return
    Row(
        modifier.at(LINE_X, LINE_Y).size(LINE_W.dp, LINE_H.dp).tap { onOpen() },
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Mic, LINE_ICON, p.text)       // an invitation, not a fault: no warning mark on a new install
        Txt("$line \u203A", 21, 25, p.text)
    }
}

// the free line above the shortcuts, before "Edit Home ›" and its tap area (504..704); the
// header's right side is taken by the trip line ("Engine on · Trip A"), whose width changes
private const val LINE_X = 24
private const val LINE_Y = 624
private const val LINE_W = 470
private const val LINE_H = 42
private const val LINE_ICON = 20
