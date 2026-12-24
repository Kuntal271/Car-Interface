package dev.kuntal.cockpit.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.R
import dev.kuntal.cockpit.ui.theme.Drawing
import dev.kuntal.cockpit.ui.theme.LocalPalette

/** Who in the Night Post looks after what [ic] stands for: the stoker, the lamp-wright, the cook, the map-maker, the signaller, the lookout. */
@DrawableRes
fun crewOf(ic: Ic): Int? = when (ic) {
    Ic.Thermo -> R.drawable.np_tomas
    Ic.Batt, Ic.Bolt -> R.drawable.np_wren
    Ic.Fuel -> R.drawable.np_bao
    Ic.Nav, Ic.Route -> R.drawable.np_ilse
    Ic.Phone -> R.drawable.np_dev
    Ic.Camera, Ic.Rear, Ic.Park -> R.drawable.np_petra
    else -> null
}

/** The icon beside a label; in the Night Post look, the crew member whose job it is, larger than the [size] it is laid out in. */
@Composable
fun LabelIcon(ic: Ic, size: Int, color: Color, modifier: Modifier = Modifier, badge: Int = 40) {
    val crew = if (LocalPalette.current.ink) crewOf(ic) else null
    if (crew == null) Icon(ic, size, color, modifier)
    else Box(modifier.size((badge - 6).dp, size.dp), contentAlignment = Alignment.Center) { Drawing(crew, Modifier.requiredSize(badge.dp).offset(y = (-6).dp)) }
}
