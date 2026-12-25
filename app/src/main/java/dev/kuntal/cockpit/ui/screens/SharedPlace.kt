package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.RouteWords
import dev.kuntal.cockpit.data.SharedPin
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import java.util.Locale

/**
 * A place someone sent: its name (or "Pin"), how far it is from where the car last was, and one big Go. Nothing starts before a tap,
 * and nothing is looked up for it here. While our map drives to [onRoute] it can be added as a stop instead: Go would end that drive.
 */
@Composable
internal fun SharedPlace(
    pin: SharedPin.Read.Pin, car: LatLon?, go: () -> Unit, leave: () -> Unit, onRoute: String? = null, addStop: () -> Unit = {},
) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Txt(pin.name ?: "Pin", 52, 60, p.text, Modifier.at(80, 120).width(1100.dp), CockpitFonts.Condensed, maxLines = 2)
    Txt(placeLine(pin.at, car), 26, 32, p.dim, Modifier.at(80, 260).width(1100.dp), maxLines = 1)
    if (onRoute == null) {
        PillBtn(80, 360, 520, "Go", go, h = 120, primary = true, size = 40)
        PillBtn(640, 360, 320, "Not now", leave, h = 120, size = 28)
        return@Box
    }
    PillBtn(80, 360, 440, "Add as a stop", addStop, h = 120, primary = true, size = 34)
    PillBtn(552, 360, 340, "Go there", go, h = 120, size = 34)
    PillBtn(924, 360, 276, "Not now", leave, h = 120, size = 28)
    Txt("Go there ends the drive to $onRoute", 24, 30, p.dim, Modifier.at(80, 510).width(1100.dp), maxLines = 1)
}

/** "2.4 km away · 12.97190, 77.64120"; without a position, the coordinates alone. */
internal fun placeLine(at: LatLon, car: LatLon?): String {
    val where = String.format(Locale.US, "%.5f, %.5f", at.lat, at.lon)
    val d = car?.takeIf { it.valid }?.let { RouteWords.distance(MapMath.distanceM(it, at)) } ?: return where
    return "$d away · $where"
}
