package dev.kuntal.cockpit.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.TwoTapDelete
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.FuelStats
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.TripFmt
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Stepper
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.TxtR
import dev.kuntal.cockpit.ui.components.ValueUnit
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.pill
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.data.Units
import java.time.ZoneId
import kotlin.math.roundToInt

/** Rupees as written in India's English: "₹3,200". */
internal fun rupees(n: Int) = "₹" + Fmt.grouped(n)

private const val LITRES_DEFAULT = 30
private const val LITRES_MAX = 100
private const val RUPEES_STEP = 50
private const val RUPEES_MAX = 20_000
private const val RUPEES_ROUND = 10
private const val STEPPER_X = 814           // a stepper is 306 wide: right edge on the card's inner margin
private const val SAVE_AGAIN_MS = 2_000L     // a second Save sooner than this is the same tap bouncing, not another tank
private const val PRICE_GUESS = 105.0          // ₹ a litre of petrol, only to pre-fill the form before the first logged price

/**
 * The fuel log on the right of Trips (the same three cards as a trip's detail): mileage and cost from the fills, a form to log one
 * by touch, and the latest fills. Logging by voice ("Hey Meg, filled 30 litres for 3,200") lands in the same log.
 */
@Composable
internal fun FuelPanel(
    fills: List<FuelFill>, stats: FuelStats, nowMs: Long, zone: ZoneId, demo: Boolean,
    onSave: (litres: Int, rupees: Int) -> Unit, onDeleteLatest: (id: Long) -> Unit,
) {
    val price = stats.lastPerLitre ?: PRICE_GUESS
    var litres by remember { mutableIntStateOf(LITRES_DEFAULT) }
    var amount by remember(price) { mutableIntStateOf(guess(LITRES_DEFAULT, price)) }
    var touchedAmount by remember { mutableStateOf(false) }
    // the fill-up the first tap armed: Confirm deletes that one, never a fill-up logged in between (Meg, another tap) (TwoTapDelete)
    var armedId by remember { mutableStateOf<Long?>(null) }
    val armed = armedId != null && armedId == fills.firstOrNull()?.id
    var savedAt by remember { mutableLongStateOf(-SAVE_AGAIN_MS) }
    Box {
        FuelFigures(stats, demo)
        FuelForm(litres, amount, onLitres = { l ->
            litres = l
            if (!touchedAmount) amount = guess(l, price)
        }, onAmount = { a -> amount = a; touchedAmount = true })
        LatestFills(fills, nowMs, zone)
        PillBtn(518, 712, 461, "Save fill-up", {
            // a bump on the forecourt landed the finger twice and logged the tank twice: one save per tap burst
            val at = SystemClock.uptimeMillis()
            if (at - savedAt >= SAVE_AGAIN_MS) { savedAt = at; onSave(litres, amount); touchedAmount = false; armedId = null }
        }, h = 64, ic = Ic.Check, primary = true)
        DeleteLatest(enabled = fills.isNotEmpty(), armed = armed) {
            val tap = TwoTapDelete.tap(armedId, fills.firstOrNull()?.id)
            armedId = tap.armed
            tap.delete?.let(onDeleteLatest)
        }
    }
}

/** Card 1: what the fills say. */
@Composable
private fun FuelFigures(stats: FuelStats, demo: Boolean) {
    val p = LocalPalette.current
    Box {
        Txt("Fuel log", 26, 29, p.text, Modifier.at(542, 101), CockpitFonts.Condensed, FontWeight.SemiBold)
        Row(
            Modifier.at(924, 100).height(32.dp).width(196.dp).pill(border = p.hair),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            val count = if (demo) "Includes demo fills" else if (stats.fills == 1) "1 fill-up" else "${stats.fills} fill-ups"
            Txt(count, 18, 22, p.dim, weight = FontWeight.SemiBold)
        }
        Label(560, 144, "Mileage"); Label(781, 144, "Cost"); Label(960, 144, "This month")
        Stat(560, 235, stats.kmPerL?.let { Fmt.dec(it, 1) }, "km/L", big = true)
        Stat(781, 235, stats.rupeesPerKm?.let { "\u20B9" + Fmt.dec(it, 1) }, "/ km")
        Stat(960, 235, stats.monthRupees.takeIf { it > 0 }?.let(::rupees), "")
        Box(Modifier.at(542, 252).size(578.dp, 1.dp).background(p.hairSoft))
        Label(560, 265, "Since last fill"); Label(781, 265, "Last price"); Label(960, 265, "Fuel this month")
        // in the chosen unit, as Trip B beside it ("62 mi since last fill-up" next to "100 km")
        val u = LocalSettings.current.speedUnit
        Stat(560, 328, stats.kmSinceLast?.let { Fmt.dec(Units.distance(it, u), 0) }, Fmt.distUnit(u))
        Stat(781, 328, stats.lastPerLitre?.let { "\u20B9" + Fmt.dec(it, 1) }, "/ L")
        Stat(960, 328, stats.monthLitres.takeIf { it > 0 }?.let { Fmt.dec(it, 0) }, "L")
    }
}

/** Card 2: log one by touch. The price follows the litres (at the last price paid) until the driver sets it. */
@Composable
private fun FuelForm(litres: Int, amount: Int, onLitres: (Int) -> Unit, onAmount: (Int) -> Unit) {
    val p = LocalPalette.current
    Box {
        Label(542, 370, "Log a fill-up")
        Txt("Litres", 23, 28, p.text, Modifier.at(542, 408), weight = FontWeight.SemiBold)
        Box(Modifier.at(STEPPER_X, 392)) {
            Stepper("$litres", "L", { onLitres((litres - 1).coerceAtLeast(1)) }) { onLitres((litres + 1).coerceAtMost(LITRES_MAX)) }
        }
        Txt("Paid", 23, 28, p.text, Modifier.at(542, 468), weight = FontWeight.SemiBold)
        Box(Modifier.at(STEPPER_X, 452)) {
            Stepper(rupees(amount), "", { onAmount((amount - RUPEES_STEP).coerceAtLeast(0)) }) { onAmount((amount + RUPEES_STEP).coerceAtMost(RUPEES_MAX)) }
        }
        Txt("Or say \u201CHey Meg, filled 30 litres for 3,200\u201D", 19, 23, p.dim, Modifier.at(542, 520))
    }
}

/** Card 3: the two latest fills. */
@Composable
private fun LatestFills(fills: List<FuelFill>, nowMs: Long, zone: ZoneId) {
    val p = LocalPalette.current
    Box {
        if (fills.isEmpty()) Txt("No fill-ups yet. Log one above at the pump.", 21, 25, p.dim, Modifier.at(542, 619))
        fills.take(2).forEachIndexed { i, f ->
            val y = 580 + i * 56
            Icon(Ic.Fuel, 24, p.cyan, Modifier.at(542, y + 14))
            Txt(TripFmt.title(f.atMs, nowMs, zone, LocalSettings.current.clock), 21, 25, p.text, Modifier.at(584, y + 13), weight = FontWeight.SemiBold)
            TxtR(fillLine(f), 24, 30, p.text, 1120, y + 10, 330, CockpitFonts.Condensed, FontWeight.SemiBold, tnum = true)
        }
    }
}

/** Deletes the newest fill, after a second tap ("Confirm"), like a trip's Delete. */
@Composable
private fun DeleteLatest(enabled: Boolean, armed: Boolean, onTap: () -> Unit) {
    val p = LocalPalette.current
    val fg = when { armed -> p.onWarn; enabled -> p.text; else -> p.dim }
    Row(
        Modifier.at(991, 712).size(153.dp, 64.dp).pill(fill = if (armed) p.warn else Color.Transparent, border = if (armed) Color.Transparent else p.hair)
            .then(if (enabled) Modifier.tap(onTap) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Trash, 24, fg)
        Txt(if (armed) "Confirm" else "Delete last", 21, 26, fg, weight = FontWeight.SemiBold)
    }
}

/** The note after a fill is saved by touch: "Logged 30 L for ₹3,200". */
internal fun loggedNotice(litres: Int, rupees: Int) = "Logged $litres L" + if (rupees > 0) " for ${rupees(rupees)}" else ""

/** "30 L · ₹3,200 · ₹106.7/L" */
private fun fillLine(f: FuelFill) = listOfNotNull(
    "${Fmt.dec(f.litres, if (f.litres % 1.0 == 0.0) 0 else 1)} L", f.rupees?.let(::rupees), f.perLitre?.let { "\u20B9${Fmt.dec(it, 1)}/L" },
).joinToString(" \u00B7 ")

@Composable
private fun Label(x: Int, y: Int, text: String) = Txt(text, 19, 21, LocalPalette.current.dim, Modifier.at(x, y))

@Composable
private fun Stat(x: Int, baseline: Int, value: String?, unit: String, big: Boolean = false) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val (size, h) = if (big) 72 to 65 else 40 to 36
    ValueUnit(
        x, baseline,
        value = { Txt(value ?: Fmt.DASH, size, h, if (value == null) p.dim else p.text, family = cond, weight = FontWeight.Bold, tnum = true) },
        unit = { if (unit.isNotEmpty()) Txt(unit, 23, 28, p.dim, family = cond) },
    )
}

/** What [litres] would cost at [perLitre], to the nearest ₹10: a starting point the driver nudges to the receipt. */
// held to the form's own range: one mis-logged fill (1 L for 3,200) pre-filled "96,000", and a damaged one wrapped negative
private fun guess(litres: Int, perLitre: Double) =
    ((litres * perLitre).takeIf { it.isFinite() }?.coerceIn(0.0, RUPEES_MAX.toDouble()) ?: 0.0).let { (it / RUPEES_ROUND).roundToInt() * RUPEES_ROUND }

