package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.ServiceRow
import dev.kuntal.cockpit.ui.components.DemoMark
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.TxtR
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.pill
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private const val ROW_Y = 286
private const val ROW_H = 72

/** Diagnostics' Service tile: how many items are due or close, and the first of them. A button, like the Faults tile. */
@Composable
internal fun ServiceTile(rows: List<ServiceRow>, open: Boolean, onTap: () -> Unit) {
    val p = LocalPalette.current
    val urgent = rows.map { it.line }.filter { it.state == DueState.Due || it.state == DueState.Soon }
        .sortedBy { if (it.state == DueState.Due) 0 else 1 }
    Box {
        Box(Modifier.at(778, 80).size(177.dp, 120.dp).tap(onTap))
        Icon(if (open) Ic.Close else Ic.ChevR, 22, p.dim, Modifier.at(909, 99))
        // "OK" only when every item is known to be fine: with five of six never recorded it said OK
        val unset = rows.count { it.line.state == DueState.Unknown }
        val big = when {
            urgent.any { it.state == DueState.Due } -> "${urgent.count { it.state == DueState.Due }} due"
            urgent.isNotEmpty() -> "${urgent.size} soon"                      // "2 due" when nothing was due yet
            rows.all { it.doneMs == null } -> "Not set"
            unset > 0 -> "$unset not set"
            else -> "OK"
        }
        val bigTone = if (urgent.any { it.state == DueState.Due }) p.warn else p.text
        Txt(big, 34, 31, bigTone, Modifier.at(802, 124), CockpitFonts.Condensed, FontWeight.Bold)
        val first = urgent.firstOrNull()?.let { ServiceItems.name(it.item) } ?: "Tap to see"
        Txt(first, 18, 22, p.dim, Modifier.at(802, 158).width(140.dp), weight = FontWeight.Normal)
    }
}

/**
 * The service items in the big Diagnostics card: what each needs next, when it was last done, and a Done button (a second tap
 * confirms, as Delete does on Trips) that records it as done today at the current odometer.
 */
@Composable
internal fun ServicePanel(rows: List<ServiceRow>, zone: ZoneId, onMark: (String) -> Unit) {
    val p = LocalPalette.current
    var armed by remember { mutableStateOf<String?>(null) }
    Box {
        Txt("Service", 26, 29, p.text, Modifier.at(424, 232), CockpitFonts.Condensed, FontWeight.SemiBold)
        if (rows.any { it.demo }) DemoMark(540, 230, "Demo records")
        rows.forEachIndexed { i, r ->
            ServiceRowView(r, ROW_Y + ROW_H * i, zone, armed == r.line.item) {
                if (armed == r.line.item) { onMark(r.line.item); armed = null } else armed = r.line.item
            }
        }
        Txt("Or say “Hey Meg, oil change done” · “what’s due?”", 19, 23, p.dim, Modifier.at(424, 727))
    }
}

@Composable
private fun ServiceRowView(r: ServiceRow, y: Int, zone: ZoneId, armed: Boolean, onMark: () -> Unit) {
    val p = LocalPalette.current
    val l = r.line
    val tone = when (l.state) { DueState.Due -> p.warn; DueState.Soon -> p.cyan; else -> p.text }
    Box {
        Txt(ServiceItems.name(l.item), 22, 26, p.text, Modifier.at(424, y + 6), weight = FontWeight.SemiBold)
        Txt(sub(r, zone), 18, 22, p.dim, Modifier.at(424, y + 36).width(330.dp), weight = FontWeight.Normal)      // clear of the value on the right
        TxtR(left(l), 30, 34, tone, 960, y + 14, 260, CockpitFonts.Condensed, FontWeight.Bold, tnum = true)
        Row(
            Modifier.at(984, y + 6).size(136.dp, 56.dp)                      // 56: tapped at a light
                .pill(fill = if (armed) p.accent else Color.Transparent, border = if (armed) Color.Transparent else p.hair)
                .tap(onMark).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Check, 20, if (armed) p.onAccent else p.text)
            Txt(if (armed) "Confirm" else "Done", 19, 23, if (armed) p.onAccent else p.text, weight = FontWeight.SemiBold)
        }
        if (y + ROW_H < ROW_Y + ROW_H * ServiceItems.ALL.size) Box(Modifier.at(424, y + ROW_H - 4).size(696.dp, 1.dp).height(1.dp).pill(fill = p.hairSoft))
    }
}

/** "Done 14 Feb 2026 · every 10,000 km or 12 months": the date first, as it is the part that ends in "…" when the line is long. */
private fun sub(r: ServiceRow, zone: ZoneId): String {
    val item = r.line.item
    val every = listOfNotNull(ServiceItems.everyKm(item)?.let { "${Fmt.grouped(it)} km" }, ServiceItems.everyMonths(item)?.let { "$it months" })
        .joinToString(" or ", prefix = "every ")
    val done = r.doneMs?.let { "Done " + DAY.format(Instant.ofEpochMilli(it).atZone(zone)) } ?: "Never recorded"
    return "$done · $every"
}

/** "286 km", "14 days", "30 days over", or a dash: whichever of distance and date comes first. */
private fun left(l: ServiceLine): String {
    val km = l.kmLeft
    val days = l.daysLeft
    val byKm = km != null && (days == null || km / KM_PER_DAY < days)
    return when {
        l.state == DueState.Unknown -> Fmt.DASH
        byKm && km != null -> if (km < 0) "${Fmt.grouped(-km)} km over" else "${Fmt.grouped(km)} km"
        days != null -> if (days < 0) "${-days} days over" else if (days == 1) "1 day" else "$days days"
        else -> Fmt.DASH
    }
}

private const val KM_PER_DAY = 40
