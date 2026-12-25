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
import dev.kuntal.cockpit.ui.theme.Drawing
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.SkinArt

/** The small picture this look has for what [ic] stands for, if any. */
@DrawableRes
fun SkinArt.badgeOf(ic: Ic): Int? = when (ic) {
    Ic.Thermo -> badges.heat
    Ic.Batt -> badges.battery              // only the battery: Bolt and Turbo (boost) are not a battery (night review L7)
    Ic.Fuel -> badges.fuel
    Ic.Nav, Ic.Route -> badges.route
    Ic.Phone -> badges.phone
    Ic.Camera, Ic.Rear, Ic.Park -> badges.camera
    else -> null
}

/** The icon beside a label; in a look with drawings its badge instead, larger than the [size] it is laid out in. */
@Composable
fun LabelIcon(ic: Ic, size: Int, color: Color, modifier: Modifier = Modifier, badge: Int = 40) {
    val drawn = LocalPalette.current.skin?.art?.badgeOf(ic)
    if (drawn == null) Icon(ic, size, color, modifier)
    else Box(modifier.size((badge - 6).dp, size.dp), contentAlignment = Alignment.Center) {
        Drawing(drawn, Modifier.requiredSize(badge.dp).offset(y = (-6).dp))
    }
}
