package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.TwoTapDelete
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.FuelStats
import dev.kuntal.cockpit.data.OdoForm
import dev.kuntal.cockpit.data.OdoRule
import dev.kuntal.cockpit.data.OdoSave
import dev.kuntal.cockpit.data.SpeedUnit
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
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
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
// the number pad: three keys of 96 x 64 a row, right-aligned on the card (x 816 to 1120), four rows from y 384 to 668
private const val PAD_CARD_X = 518          // Trips' form card (y 357, 193 high) and fills card (y 562, 138 high), as one
private const val PAD_CARD_Y = 357
private const val PAD_CARD_W = 626
private const val PAD_CARD_H = 343
private const val PAD_X = 816
private const val PAD_Y = 384
private const val PAD_KEY_W = 96
private const val PAD_KEY_H = 64
private const val PAD_GAP = 8
private const val PAD_COLS = 3
// the odometer stepper's figure, between its - and + (64 + 14 in, 170 wide)
private const val ODO_VALUE_X = 78
private const val ODO_VALUE_W = 170
private const val PRICE_GUESS = 105.0          // ₹ a litre of petrol, only to pre-fill the form before the first logged price

/**
 * The fuel log on the right of Trips (the same three cards as a trip's detail): mileage and cost from the fills, a form to log one
 * by touch, and the latest fills. Logging by voice ("Hey Meg, filled 30 litres for 3,200") lands in the same log.
 */
@Composable
internal fun FuelPanel(
    fills: List<FuelFill>, stats: FuelStats, nowMs: Long, zone: ZoneId, demo: Boolean,
    /** True when the fill was stored; false (the clock not set) keeps everything in the form. */
    onSave: (litres: Double, rupees: Int, odoKm: Int?) -> Boolean, onDeleteLatest: (id: Long) -> Unit,
    /** The odometer to start the form's from: the Canbox's reading when there is one, else the last fill's. */
    startOdoKm: Int? = null,
) {
    val price = stats.lastPerLitre ?: PRICE_GUESS
    val sums = remember { FillSums() }
    LaunchedEffect(price) { sums.follow(stats.lastPerLitre) }
    // One tank, one entry: after a save the button rests until the form changes, so a double tap (or a tap while the first one is
    // still landing) logs it once. A second fill-up of the very same amount is one change of a figure away (or say it to Meg).
    var saved by remember { mutableStateOf(false) }
    // the fill-up the first tap armed: Confirm deletes that one, never a fill-up logged in between (Meg, another tap) (TwoTapDelete)
    var armedId by remember { mutableStateOf<Long?>(null) }
    val armed = armedId != null && armedId == fills.firstOrNull()?.id
    // The odometer, optional (backlog: Lite records no drive with the app closed, so the trips alone make the mileage too low)
    val u = LocalSettings.current.speedUnit
    val last = OdoRule.last(fills)
    val start = startOdoKm?.takeIf { it in OdoRule.MIN_KM..OdoRule.MAX_KM } ?: last
    var odo by remember { mutableStateOf<Int?>(null) }
    var said by remember { mutableStateOf<String?>(null) }            // why Save did not store, in words; nothing is lost
    var asked by remember { mutableStateOf<Int?>(null) }              // a jump the driver was asked about
    var typing by remember { mutableStateOf<String?>(null) }          // the number pad, open: the digits typed so far
    var typedIn by remember { mutableStateOf(SpeedUnit.KMH) }          // ...in this unit: "switch to miles" with it open changes no figure
    var fresh by remember { mutableStateOf(false) }                    // still the reading it opened with: a digit replaces it
    val setOdo = { v: Int? -> odo = v; saved = false; said = null; asked = null }
    Box {
        FuelFigures(stats, demo)
        val pad = typing
        if (pad != null) {
            // in place of the form and the latest fills: nothing covers the screen or Meg, and no system keyboard comes up
            OdoPad(
                // to the digits as they are now, not as the last frame drew them: fast fingers within one frame lost all but the last
                pad, typedIn, said, onKey = { k -> typing = OdoForm.key(typing.orEmpty(), k, fresh); fresh = false; saved = false },
                onEnter = { setOdo(OdoForm.typedKm(typing.orEmpty(), typedIn)); typing = null },
                onCancel = { typing = null }, onLeaveOut = { setOdo(null); typing = null },
            )
        } else {
            FuelForm(sums.litres, sums.paid(price), sums.paidLeads, onLitres = { l -> sums.litres(l); saved = false },
                onAmount = { a -> sums.paid(a, stats.lastPerLitre); saved = false })
            val open = { typedIn = u; typing = OdoForm.digitsOf(odo ?: start, u).also { fresh = it.isNotEmpty() } }
            OdoRow(odo, start, u, said, onOdo = setOdo, onType = open)
            LatestFills(fills, nowMs, zone)
        }
        PillBtn(518, 712, 461, "Save fill-up", {
            // Save with the pad open takes what it shows
            typing?.let { odo = OdoForm.typedKm(it, typedIn); typing = null; asked = asked.takeIf { a -> a == odo } }
            // against the last reading and the fuel logged since, this fill's litres too (5,450 km on 30 L is asked about)
            if (!saved) when (val r = OdoForm.save(odo, OdoRule.before(fills, sums.litres), asked, u)) {
                // stored: the form starts again; refused (the clock not set) it keeps all that was typed
                is OdoSave.Store -> if (onSave(sums.litres, sums.paid(price), r.odoKm)) {
                    sums.clear(); saved = true; armedId = null; odo = null; said = null
                } else odo = r.odoKm
                is OdoSave.Refuse -> said = r.says
                is OdoSave.Ask -> { said = r.says; asked = r.km }
            }
        }, h = 64, ic = Ic.Check, primary = true, enabled = !saved)
        DeleteLatest(enabled = fills.isNotEmpty(), armed = armed) {
            val tap = TwoTapDelete.tap(armedId, fills.firstOrNull()?.id)
            armedId = tap.armed
            tap.delete?.let(onDeleteLatest)
        }
    }
}

/** The form's litres and rupees: whichever row was touched last leads, and the other follows at the last price (night review C7). */
private class FillSums {
    var litres by mutableDoubleStateOf(LITRES_DEFAULT.toDouble())
        private set
    /** Bought by rupees ("2,000 ka petrol"): the litres follow, "about", until Litres is touched. */
    var paidLeads by mutableStateOf(false)
        private set
    private var typed by mutableStateOf<Int?>(null)

    /** As the driver set it; until then what the litres shown cost. The price can change with the form open (Delete last, a fill Meg logs). */
    fun paid(price: Double): Int = typed ?: guess(litres, price)
    fun litres(l: Double) { litres = l; paidLeads = false; typed = null }
    fun paid(rupees: Int, perLitre: Double?) { typed = rupees; buys(rupees, perLitre)?.let { litres = it; paidLeads = true } }

    /** The price is now [perLitre]. */
    fun follow(perLitre: Double?) { typed?.takeIf { paidLeads }?.let { buys(it, perLitre) }?.let { litres = it } }
    fun clear() = litres(LITRES_DEFAULT.toDouble())

    private fun buys(rupees: Int, perLitre: Double?) = perLitre?.let { litresFor(rupees, it) }
}

/** Card 1: what the fills say. */
@Composable
private fun FuelFigures(stats: FuelStats, demo: Boolean) {
    val p = LocalPalette.current
    Box {
        Txt("Fuel log", 26, 29, p.text, Modifier.at(542, 101), CockpitFonts.Condensed, FontWeight.SemiBold)
        Row(
            Modifier.at(924, 100).height(32.dp).width(196.dp).key(border = p.hair),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            val count = if (demo && stats.demo) "Demo fill-ups" else if (stats.fills == 1) "1 fill-up" else "${stats.fills} fill-ups"
            Txt(count, 18, 22, p.dim, weight = FontWeight.SemiBold)
        }
        // which kilometres the mileage is from: the odometers given, the recorded trips, or some of each
        Label(560, 144, stats.from?.let { "Mileage \u00B7 ${it.label}" } ?: "Mileage"); Label(781, 144, "Cost"); Label(960, 144, "This month")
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
private fun FuelForm(litres: Double, amount: Int, about: Boolean, onLitres: (Double) -> Unit, onAmount: (Int) -> Unit) {
    val p = LocalPalette.current
    Box {
        Label(542, 370, "Log a fill-up")
        Txt(if (about) "Litres, about" else "Litres", 23, 28, p.text, Modifier.at(542, 408), weight = FontWeight.SemiBold)
        Box(Modifier.at(STEPPER_X, 392)) {
            // from "about 18.9" a tap goes to the whole litre either side
            Stepper(litresShown(litres), "L", { onLitres(stepLitres(litres, -1)) }) { onLitres(stepLitres(litres, +1)) }
        }
        Txt("Paid", 23, 28, p.text, Modifier.at(542, 468), weight = FontWeight.SemiBold)
        Box(Modifier.at(STEPPER_X, 452)) {
            Stepper(rupees(amount), "", { onAmount((amount - RUPEES_STEP).coerceAtLeast(0)) }) { onAmount((amount + RUPEES_STEP).coerceAtMost(RUPEES_MAX)) }
        }
    }
}

/**
 * Card 2's third row: the odometer, optional. Left out it shows a dash, and the first tap takes it to [start] (the Canbox's or the
 * last fill's reading); then 10 km (or 10 mi) a tap. [said]: why the last Save did not store, under the rows.
 */
@Composable
private fun OdoRow(odo: Int?, start: Int?, u: SpeedUnit, said: String?, onOdo: (Int?) -> Unit, onType: () -> Unit) {
    val p = LocalPalette.current
    val step = OdoForm.stepKm(u)
    Box {
        Txt("Odometer", 23, 28, p.text, Modifier.at(542, 528), weight = FontWeight.SemiBold)
        if (odo != null) Txt("Leave out", 19, 23, p.cyan, Modifier.at(670, 532).tap { onOdo(null) }, weight = FontWeight.SemiBold)
        Box(Modifier.at(STEPPER_X, 512)) {
            val known = odo ?: start
            Stepper(
                odo?.let { OdoForm.shown(it, u) } ?: Fmt.DASH, Fmt.distUnit(u),
                { onOdo(if (odo == null) known else (odo - step).coerceAtLeast(OdoRule.MIN_KM)) },
                { onOdo(if (odo == null) known else (odo + step).coerceAtMost(OdoRule.MAX_KM)) },
                canMinus = known != null, canPlus = known != null,
            )
            // the figure itself opens the number pad: any reading in a few taps, the first one too
            Box(Modifier.at(ODO_VALUE_X, 0).size(ODO_VALUE_W.dp, 56.dp).tap(enabled = true, label = "Type the odometer", onClick = onType))
        }
        val line = said ?: if (start == null && odo == null) "Tap the odometer to type it, or say it to Meg"
            else "Or say \u201CHey Meg, filled 30 litres for 3,200\u201D"
        Txt(line, 19, 23, if (said != null) p.warn else p.dim, Modifier.at(542, 572), weight = if (said != null) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/**
 * The odometer's number pad, in place of the form inside the fuel panel: the figure being typed in the driver's unit on the left
 * with Cancel and Leave out, large keys on the right (1 to 9, back, 0, done). At most 7 digits; [OdoRule] decides on Save.
 */
@Composable
private fun OdoPad(
    digits: String, u: SpeedUnit, said: String?, onKey: (Char) -> Unit, onEnter: () -> Unit, onCancel: () -> Unit, onLeaveOut: () -> Unit,
) {
    val p = LocalPalette.current
    Box {
        // one card over the form's and the fills' while the pad is open: the border between them ran through its keys
        Box(Modifier.at(PAD_CARD_X, PAD_CARD_Y).size(PAD_CARD_W.dp, PAD_CARD_H.dp).card())
        Label(542, 370, "Odometer")
        val shown = OdoForm.typedShown(digits)
        val fg = if (shown.isEmpty()) p.dim else p.text
        Txt(shown.ifEmpty { Fmt.DASH }, 46, 52, fg, Modifier.at(542, 404), CockpitFonts.Condensed, FontWeight.Bold, tnum = true)
        Txt(Fmt.distUnit(u), 23, 28, p.dim, Modifier.at(542, 460), family = CockpitFonts.Condensed)
        PillBtn(542, 524, 230, "Cancel", onCancel, h = 64)
        PillBtn(542, 600, 230, "Leave out", onLeaveOut, h = 64)
        val keys = "123456789"
        for (i in keys.indices) Key(i % PAD_COLS, i / PAD_COLS, keys[i].toString()) { onKey(keys[i]) }
        PillBtn(PAD_X, padY(3), PAD_KEY_W, "", { onKey(OdoForm.BACK) }, h = PAD_KEY_H, ic = Ic.Backspace)
        Key(1, 3, "0") { onKey('0') }
        PillBtn(PAD_X + 2 * (PAD_KEY_W + PAD_GAP), padY(3), PAD_KEY_W, "", onEnter, h = PAD_KEY_H, ic = Ic.Check, primary = true)
        if (said != null) Txt(said, 19, 23, p.warn, Modifier.at(542, 680), weight = FontWeight.SemiBold)
    }
}

@Composable
private fun Key(col: Int, row: Int, label: String, onTap: () -> Unit) =
    PillBtn(PAD_X + col * (PAD_KEY_W + PAD_GAP), padY(row), PAD_KEY_W, label, onTap, h = PAD_KEY_H, size = 30)

private fun padY(row: Int) = PAD_Y + row * (PAD_KEY_H + PAD_GAP)

/** Card 3: the two latest fills. */
@Composable
private fun LatestFills(fills: List<FuelFill>, nowMs: Long, zone: ZoneId) {
    val p = LocalPalette.current
    Box {
        if (fills.isEmpty()) Txt("No fill-ups yet. Log one above at the pump.", 21, 25, p.dim, Modifier.at(542, 625))
        fills.take(2).forEachIndexed { i, f ->
            val y = 604 + i * 52            // under the form's third row (the odometer) and its line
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
        Modifier.at(991, 712).size(153.dp, 64.dp).key(fill = if (armed) p.warn else Color.Transparent, border = if (armed) Color.Transparent else p.hair)
            .then(if (enabled) Modifier.tap(onTap) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Trash, 24, fg)
        Txt(if (armed) "Confirm" else "Delete last", 21, 26, fg, weight = FontWeight.SemiBold)
    }
}

/** The note after a fill is saved by touch: "Logged 30 L for ₹3,200". */
internal fun loggedNotice(litres: Double, rupees: Int) = "Logged ${litresShown(litres)} L" + if (rupees > 0) " for ${rupees(rupees)}" else ""

/** "30" or "18.9". */
internal fun litresShown(l: Double) = Fmt.dec(l, if (l % 1.0 == 0.0) 0 else 1)

/** What [paid] buys at [perLitre], to a tenth of a litre, within the form's range; null when that is no fill. */
internal fun litresFor(paid: Int, perLitre: Double): Double? = dev.kuntal.cockpit.data.FuelPrice.litres(paid, perLitre, LITRES_MAX.toDouble())

/** One tap of the litres stepper: a whole litre, or from a fraction to the whole litre on that side. */
internal fun stepLitres(l: Double, dir: Int): Double {
    val next = if (l % 1.0 == 0.0) l + dir else if (dir > 0) Math.ceil(l) else Math.floor(l)
    return next.coerceIn(1.0, LITRES_MAX.toDouble())
}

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
private fun guess(litres: Double, perLitre: Double) =
    ((litres * perLitre).takeIf { it.isFinite() }?.coerceIn(0.0, RUPEES_MAX.toDouble()) ?: 0.0).let { (it / RUPEES_ROUND).roundToInt() * RUPEES_ROUND }

