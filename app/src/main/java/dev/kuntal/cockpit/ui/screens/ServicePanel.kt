package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.ServiceDates
import dev.kuntal.cockpit.data.ServiceRow
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Stepper
import java.time.LocalDate
import dev.kuntal.cockpit.data.StoreChanges
import dev.kuntal.cockpit.ui.components.DemoMark
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.minHit
import dev.kuntal.cockpit.ui.components.Para
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.TabPills
import dev.kuntal.cockpit.ui.components.TxtR
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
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
private const val ROW_H = 88
private const val PAD = 8          // a row's words and button below its top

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
internal fun ServicePanel(
    rows: List<ServiceRow>, zone: ZoneId, onMark: (String) -> Unit,
    /** A tap on an item's name sets its date: the day it was done, or the day insurance or the PUC runs out. */
    onDate: (String, LocalDate) -> Unit = { _, _ -> },
    today: LocalDate = LocalDate.now(zone),
    heading: String = "Service",
) {
    val p = LocalPalette.current
    var armed by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableStateOf(firstTab(rows)) }
    Box {
        Txt(heading, 26, 29, p.text, Modifier.at(424, 232), CockpitFonts.Condensed, FontWeight.SemiBold)
        if (rows.any { it.demo }) DemoMark(424, 666, "Demo records")          // under the rows: Lite's longer heading ran into it
        val open = rows.firstOrNull { it.line.item == editing }
        if (open != null) {
            DateEditor(open, zone, today, onSave = { d -> onDate(open.line.item, d); editing = null }, onCancel = { editing = null })
            return@Box
        }
        TabPills(706, 224, ServiceTab.entries, tab, { it.label }) { tab = it; armed = null }
        val shown = rows.filter { it.line.item in tab.items }
        shown.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.at(424, ROW_Y + ROW_H * i - 2).size(696.dp, 1.dp).key(fill = p.hairSoft))
            ServiceRowView(r, ROW_Y + ROW_H * i, zone, armed == r.line.item, onEdit = { editing = r.line.item; armed = null }) {
                if (armed == r.line.item) { onMark(r.line.item); armed = null } else armed = r.line.item
            }
        }
        Txt("Tap an item to set its date · or say “oil change done in October”", 19, 23, p.dim, Modifier.at(424, 727))
    }
}

/** The items on two pages of four rows: eight did not fit the card. */
private enum class ServiceTab(val label: String, val items: List<String>) {
    Bonnet("Under the bonnet", ServiceItems.ENGINE), Papers("Papers and wheels", ServiceItems.PAPERS_AND_WHEELS)
}

/** The page with the most urgent item: the tile that opened the panel names it. */
private fun firstTab(rows: List<ServiceRow>): ServiceTab {
    val lines = rows.map { it.line }
    val first = lines.firstOrNull { it.state == DueState.Due } ?: lines.firstOrNull { it.state == DueState.Soon }
    return ServiceTab.entries.firstOrNull { first?.item in it.items } ?: ServiceTab.Bonnet
}

/**
 * The date of one item in steps of a day and a month, in place of the list. A job's date stops at today (the + goes grey there);
 * insurance and the PUC are set by the day they run out, as printed on the paper, which may be ahead or already gone.
 */
@Composable
private fun DateEditor(r: ServiceRow, zone: ZoneId, today: LocalDate, onSave: (LocalDate) -> Unit, onCancel: () -> Unit) {
    val p = LocalPalette.current
    val item = r.line.item
    val expiry = ServiceDates.byExpiry(item)
    val range = ServiceDates.range(item, today)
    val start = (if (expiry) r.untilMs else r.doneMs)?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today
    var day by remember(item) { mutableStateOf(ServiceDates.clamp(item, start, today)) }
    Box {
        val title = ServiceItems.name(item) + if (expiry) " · runs out on" else " · done on"
        Txt(title, 22, 26, p.dim, Modifier.at(424, ROW_Y + 6), weight = FontWeight.SemiBold)
        Txt(EDIT_DAY.format(day), 48, 52, p.text, Modifier.at(424, ROW_Y + 44), CockpitFonts.Condensed, FontWeight.Bold, tnum = true)
        fun step(d: LocalDate) { day = ServiceDates.clamp(item, d, today) }
        Txt("Day", 21, 25, p.text, Modifier.at(424, ROW_Y + 150), weight = FontWeight.SemiBold)
        Box(Modifier.at(620, ROW_Y + 132)) {
            Stepper(day.dayOfMonth.toString(), "", { step(day.minusDays(1)) }, { step(day.plusDays(1)) },
                canMinus = day.minusDays(1) >= range.start, canPlus = day.plusDays(1) <= range.endInclusive)
        }
        Txt("Month", 21, 25, p.text, Modifier.at(424, ROW_Y + 238), weight = FontWeight.SemiBold)
        Box(Modifier.at(620, ROW_Y + 220)) {
            Stepper(EDIT_MONTH.format(day), "", { step(day.minusMonths(1)) }, { step(day.plusMonths(1)) },
                canMinus = day.minusMonths(1) >= range.start, canPlus = day.plusMonths(1) <= range.endInclusive)
        }
        val hint = if (expiry) "From the paper: the last day it is valid" else "Not later than today"
        Txt(hint, 19, 23, p.dim, Modifier.at(424, ROW_Y + 310))
        PillBtn(424, ROW_Y + 352, 200, "Cancel", onCancel, h = 64)
        PillBtn(640, ROW_Y + 352, 200, "Save", { onSave(day) }, h = 64, primary = true)
    }
}

private val EDIT_DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.US)
private val EDIT_MONTH = DateTimeFormatter.ofPattern("MMM", Locale.US)

/**
 * The service dates on their own, for Cockpit Lite: the full app shows them inside Diagnostics, whose other half (the adapter, live
 * readings, fault codes) that build cannot have. The panel keeps its place, centred by a move of the whole card.
 */
@Composable
internal fun ServiceScreen(rows: () -> List<ServiceRow>, onMark: (String) -> Unit, onDate: (String, LocalDate) -> Unit = { _, _ -> }) {
    val p = LocalPalette.current
    val stored by StoreChanges.changes.collectAsState()           // "oil change done" said with the screen open
    var marked by remember { mutableIntStateOf(0) }
    val list = remember(stored, marked) { rows() }
    Box(Modifier.fillMaxSize()) {
        Txt("Service", 34, 34, p.text, Modifier.at(24, 85), CockpitFonts.Condensed, FontWeight.SemiBold)
        Para("What is due and when. Tap Done once a job is done, and Cockpit counts from that day.", 19, 26, p.dim, 340, Modifier.at(24, 134))
        Box(Modifier.at(400, 212 - UP).size(744.dp, 564.dp).card())
        Box(Modifier.offset(y = -UP.dp).fillMaxSize()) {
            // the page title already says Service: the card says what it lists
            ServicePanel(list, ZoneId.systemDefault(), { onMark(it); marked++ }, { i, d -> onDate(i, d); marked++ }, heading = "Last done and next due")
        }
    }
}

private const val UP = 132

@Composable
private fun ServiceRowView(r: ServiceRow, y: Int, zone: ZoneId, armed: Boolean, onEdit: () -> Unit, onMark: () -> Unit) {
    val p = LocalPalette.current
    val l = r.line
    val tone = when (l.state) { DueState.Due -> p.warn; DueState.Soon -> p.cyan; else -> p.text }
    Box {
        Box(Modifier.at(414, y).size(556.dp, (ROW_H - 4).dp).tap(onEdit))           // the name, the dates and the value: set its date
        Txt(ServiceItems.name(l.item), 22, 26, p.text, Modifier.at(424, y + PAD + 6), weight = FontWeight.SemiBold)
        val value = left(l)
        val subW = if (value == Fmt.DASH) 500 else 330      // clear of the value on the right; a dash leaves room for the whole line
        Txt(sub(r, zone), 18, 22, if (l.byAge) p.warn else p.dim, Modifier.at(424, y + PAD + 36).width(subW.dp), weight = FontWeight.Normal)
        // no lone dash on the right: the line under the name already says why there is no figure
        if (value != Fmt.DASH) TxtR(value, 30, 34, tone, 960, y + PAD + 14, 260, CockpitFonts.Condensed, FontWeight.Bold, tnum = true)
        // 56 to see, 76 to hit (tapped at a light): the hit box overflows evenly around the pill, which keeps its place
        Box(Modifier.at(984, y + PAD + 6).size(136.dp, 56.dp).minHit().tap(onMark), contentAlignment = Alignment.Center) {
            Row(
                Modifier.size(136.dp, 56.dp)
                    .key(fill = if (armed) p.accent else Color.Transparent, border = if (armed) Color.Transparent else p.hair).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ic.Check, 20, if (armed) p.onAccent else p.text)
                Txt(if (armed) "Confirm" else "Done", 19, 23, if (armed) p.onAccent else p.text, weight = FontWeight.SemiBold)
            }
        }
    }
}

/** "Done 14 Feb 2026 · every 10,000 km or 12 months": the date first, as it is the part that ends in "…" when the line is long. */
private fun sub(r: ServiceRow, zone: ZoneId): String {
    val item = r.line.item
    if (r.line.byAge) return "Due by age if never changed. Check the manual."
    val time = ServiceItems.everyMonths(item)?.let { if (it >= TEN_YEARS) "${it / YEAR} years" else "$it months" }
    val every = listOfNotNull(ServiceItems.everyKm(item)?.let { "${Fmt.grouped(it)} km" }, time)
        .joinToString(" or ", prefix = "every ")
    // a paper set by the day it runs out says that day: the date the driver typed in, not one worked back from it
    r.untilMs?.let { return "Runs out " + DAY.format(Instant.ofEpochMilli(it).atZone(zone)) + " · renewed $every" }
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
private const val YEAR = 12
private const val TEN_YEARS = 120
