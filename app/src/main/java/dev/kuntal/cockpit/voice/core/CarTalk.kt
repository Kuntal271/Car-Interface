package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.Units

import java.util.Locale
import kotlin.math.roundToInt

/*
 * Meg on the car itself: "how's the car", "what's my mileage", and logging a fill-up at the pump ("filled 30 litres for 3,200").
 * Pure, like the rest of voice/core: the app hands in plain facts ([CarFacts], [FuelFacts]) and every phrase and reply is a JVM test.
 */

/** The car right now, as far as the adapter knows. Null fields were not read. [faults]: null = not read, empty = none. */
data class CarFacts(
    val coolantC: Double? = null,
    val batteryV: Double? = null,
    val running: Boolean = false,
    val fuelPct: Double? = null,
    val rangeKm: Double? = null,
    val faults: List<String>? = null,
)

/** What the fuel log says. Mileage needs two fills; money is whole rupees. */
data class FuelFacts(
    val fills: Int,
    val kmPerL: Double? = null,
    val rupeesPerKm: Double? = null,
    val monthRupees: Int = 0,
    val monthLitres: Double = 0.0,
)

/** The phrases, tried by [LocalGrammar] before screen names (so "car health" is not the Car screen). Input is already normalised. */
object CarPhrases {
    private const val MIN_LITRES = 1.0                 // "0.0000001 litres" is a mishearing, and its mileage would be millions of km/l
    private const val MAX_LITRES = 200.0
    private const val MIN_RUPEES = 10
    private const val MAX_RUPEES = 100_000
    private const val MIN_ODO = 100
    private const val MAX_ODO = 1_999_999                // a six-digit odometer and then some; more was saved as Int.MAX_VALUE km

    fun parse(s: String): MegCommand? = when (s) {
        in HEALTH -> MegCommand.CarHealth
        in MILEAGE -> MegCommand.FuelReport
        else -> fill(s)
    }

    /**
     * A fill-up: a fuel word ("filled", "petrol", "bharwaya") and a number of litres. The price is the number after "for" / "rs" or
     * before "rupees" / "ka", else the one number left; the odometer is a number before "km". Litres are required: without them the
     * fill cannot count towards mileage, and "find petrol" must stay a search.
     */
    fun fill(s: String): MegCommand.LogFuel? {
        val w = s.split(' ').flatMap(::splitUnit)
        if (w.none { it in FUEL_WORDS }) return null
        val li = w.indices.firstOrNull { i -> w[i] in LITRES && i > 0 && num(w[i - 1]) != null } ?: return null
        val litres = num(w[li - 1])?.takeIf { it in MIN_LITRES..MAX_LITRES } ?: return null
        val used = mutableSetOf(li - 1)
        val odoAt = w.indices.firstOrNull { i -> w.getOrNull(i + 1) in KM && num(w[i]) != null }
        odoAt?.let { used += it }
        val odo = odoAt?.let { num(w[it])?.roundToInt() }?.takeIf { it in MIN_ODO..MAX_ODO }
        val rupees = priceAt(w, used)?.let { num(w[it])?.roundToInt() }?.takeIf { it in MIN_RUPEES..MAX_RUPEES }
        return MegCommand.LogFuel(litres, rupees, odo)
    }

    /** The word that is the price: marked by "for" / "rs" before or "rupees" / "ka" after, else the only number not already used. */
    private fun priceAt(w: List<String>, used: Set<Int>): Int? {
        val free = w.indices.filter { it !in used && num(w[it]) != null }
        return free.firstOrNull { i -> w.getOrNull(i - 1) in BEFORE_PRICE || w.getOrNull(i + 1) in AFTER_PRICE } ?: free.singleOrNull()
    }

    /** "30l", "30ltr", "40km" as two words. */
    private fun splitUnit(t: String): List<String> =
        UNIT_GLUED.matchEntire(t)?.let { listOf(it.groupValues[1], it.groupValues[2]) } ?: listOf(t)

    // Plain decimals only: toDouble also takes "3e1", "30d" and "0x1p3", which are not numbers anyone says.
    private fun num(t: String): Double? = (if (DECIMAL.matches(t)) t.toDoubleOrNull() else null) ?: LocalGrammar.number(t)?.toDouble()

    private val DECIMAL = Regex("\\d{1,12}(?:\\.\\d{1,6})?")
    private val UNIT_GLUED = Regex("^(\\d+(?:\\.\\d+)?)(l|ltr|ltrs|litre|litres|km|kms)$")
    private val LITRES = setOf("l", "litre", "litres", "liter", "liters", "ltr", "ltrs", "lit", "लीटर")
    private val KM = setOf("km", "kms", "kilometre", "kilometres", "kilometer", "kilometers")
    private val BEFORE_PRICE = setOf("for", "rs", "inr", "rupees", "paid", "₹")
    private val AFTER_PRICE = setOf("rupees", "rupee", "rs", "rupaye", "rupay", "rupiya", "ka", "ke", "ki", "bucks")
    private val FUEL_WORDS = setOf(
        "filled", "fill", "filling", "refuelled", "refueled", "refuel", "fuelled", "fueled", "tanked", "topped", "logged", "log",
        "petrol", "diesel", "fuel", "tank", "bhara", "bharaya", "bharwaya", "bharwaaya", "dala", "daala", "dalwaya", "dalwaaya", "dalaya",
    )
    private val HEALTH = setOf(
        "how is the car", "how s the car", "how is my car", "how s my car", "how is the car doing", "how s the car doing",
        "car health", "check the car", "check my car", "car check", "health check", "vehicle health", "status report",
        "is the car okay", "is the car ok", "is my car okay", "is everything okay with the car", "any problems with the car",
        "any problem with the car", "gaadi kaisi hai", "gadi kaisi hai", "gaadi theek hai", "gadi theek hai", "car kaisi hai",
        "gaadi ka haal", "gaadi check karo", "gadi check karo",
    )
    private val MILEAGE = setOf(
        "mileage", "my mileage", "what s my mileage", "what is my mileage", "what mileage am i getting", "fuel economy",
        "fuel stats", "fuel report", "fuel log", "how much did i spend on fuel", "how much have i spent on fuel", "fuel spend",
        "how much did i spend on petrol", "mileage kitna hai", "mileage kya hai", "mileage kitni hai", "average kitna hai",
        "average kitna de rahi hai", "petrol ka kharcha", "petrol ka kharcha kitna hai",
    )
}

/** Meg's replies about the car, one or two sentences, in the turn's language (Hinglish in Latin script, like [Replies]). */
class CarReplies(
    private val lang: Lang,
    /** The units the screens show (Settings > Units): she says the same numbers, not °C and km whatever was picked. */
    private val temp: TempUnit = TempUnit.C,
    private val dist: SpeedUnit = SpeedUnit.KMH,
) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun logged(litres: Double, rupees: Int?): String {
        val l = litres(litres)
        if (rupees == null) return t("Logged $l litres.", "$l litre log kar diya.")
        val per = Fmt1.of(rupees / litres)
        return t("Logged $l litres for ${grouped(rupees)} rupees, $per a litre.", "$l litre, ${grouped(rupees)} rupaye. $per rupaye litre.")
    }

    fun fuelReport(facts: FuelFacts?): String {
        val f = facts?.takeIf { it.fills > 0 }?.clean() ?: return t(
            "You haven't logged a fill-up yet. At the pump, say: filled 30 litres for 3,200.",
            "Abhi koi fill-up log nahi hua. Pump pe boliye: 30 litre bharwaya 3200 ka.",
        )
        val month = if (f.monthRupees > 0) t(" This month: ${grouped(f.monthRupees)} rupees for ${litres(f.monthLitres)} litres.",
            " Is mahine: ${grouped(f.monthRupees)} rupaye, ${litres(f.monthLitres)} litre.") else ""
        val kmpl = f.kmPerL ?: return t("I need one more fill-up to work out your mileage.", "Mileage ke liye ek aur fill-up chahiye.") + month
        val cost = f.rupeesPerKm?.let { t(", ${Fmt1.of(it)} rupees a kilometre", ", ${Fmt1.of(it)} rupaye per kilometre") }.orEmpty()
        return t("You're getting ${Fmt1.of(kmpl)} km a litre$cost.", "Mileage ${Fmt1.of(kmpl)} km per litre$cost.") + month
    }

    /** Problems first; "all good" only when every reading that was read is fine. */
    fun health(c: CarFacts?): String {
        val parts = c?.clean()?.let { listOfNotNull(coolant(it), battery(it), fuel(it), faults(it)) }.orEmpty()
        if (parts.isEmpty()) return t(
            "I can't read the car right now: the OBD adapter isn't connected.", "Abhi gaadi ka data nahi mil raha: OBD adapter connected nahi hai.",
        )
        val (bad, ok) = parts.partition { it.bad }
        val body = sentence((bad + ok).map { it.text })
        return if (bad.isEmpty()) t("All good. ", "Sab theek hai. ") + body.replaceFirstChar { it.uppercase(Locale.US) } + "."
        else t("Heads up: ", "Dhyan dijiye: ") + body + "."
    }

    private class Part(val text: String, val bad: Boolean = false)

    private fun coolant(c: CarFacts): Part? = c.coolantC?.let { v ->
        val d = Units.temp(v, temp).roundToInt()
        when {
            v >= HOT_C -> Part(t("the engine is hot, $d degrees", "engine garam hai, $d degree"), bad = true)
            v < WARM_C -> Part(t("the engine is warming up, $d degrees", "engine garam ho raha hai, $d degree"))
            else -> Part(t("engine $d degrees", "engine $d degree"))
        }
    }

    private fun battery(c: CarFacts): Part? = c.batteryV?.let { v ->
        val s = Fmt1.of(v)
        when {
            c.running && v < NOT_CHARGING_V -> Part(t("the battery isn't charging, $s volts", "battery charge nahi ho rahi, $s volt"), bad = true)
            !c.running && v < LOW_V -> Part(t("the battery is low, $s volts", "battery kam hai, $s volt"), bad = true)
            c.running -> Part(t("battery charging at $s volts", "battery $s volt pe charge ho rahi hai"))
            else -> Part(t("battery $s volts", "battery $s volt"))
        }
    }

    private fun fuel(c: CarFacts): Part? = c.fuelPct?.let { v ->
        val unit = if (dist == SpeedUnit.MPH) "miles" else "km"
        val left = c.rangeKm?.let { Units.distance(it, dist) }
            ?.let { t(", about ${roundTo5(it)} $unit left", ", lagbhag ${roundTo5(it)} $unit bacha") }.orEmpty()
        val p = v.roundToInt()
        if (v < FUEL_LOW_PCT) Part(t("fuel is low, $p percent$left", "petrol kam hai, $p percent$left"), bad = true)
        else Part(t("fuel $p percent$left", "petrol $p percent$left"))
    }

    private fun faults(c: CarFacts): Part? = c.faults?.let { f ->
        when (f.size) {
            0 -> Part(t("no fault codes", "koi fault code nahi"))
            1 -> Part(t("there's a fault code, ${f[0]}", "ek fault code hai, ${f[0]}"), bad = true)
            else -> Part(t("there are ${f.size} fault codes", "${f.size} fault codes hain"), bad = true)
        }
    }

    private fun sentence(parts: List<String>): String {
        val and = t(" and ", " aur ")
        return if (parts.size <= 1) parts.joinToString("") else parts.dropLast(1).joinToString(", ") + "," + and + parts.last()
    }

    private companion object {
        const val HOT_C = 105.0
        const val WARM_C = 70.0
        const val NOT_CHARGING_V = 12.6
        const val LOW_V = 11.8
        const val FUEL_LOW_PCT = 12.0
        const val ROUND_KM = 5
        fun roundTo5(km: Double) = (km / ROUND_KM).roundToInt() * ROUND_KM
        fun grouped(n: Int) = String.format(Locale.US, "%,d", n)
        /** Whole litres without ".0", else one decimal. */
        fun litres(l: Double) = if (l == Math.rint(l)) l.roundToInt().toString() else Fmt1.of(l)
    }
}

// A damaged reading is not read: NaN crashed roundToInt, and Infinity or -5 % were said as numbers.
private const val MAX_V = 32.0
private const val MIN_C = -40.0                       // what OBD-II can encode for coolant
private const val MAX_C = 215.0
private const val PCT = 100.0
private const val MAX_RANGE_KM = 10_000.0
private fun Double?.ok(range: ClosedFloatingPointRange<Double>) = this?.takeIf { it.isFinite() && it in range }
private fun CarFacts.clean() = copy(coolantC = coolantC.ok(MIN_C..MAX_C), batteryV = batteryV.ok(0.0..MAX_V), fuelPct = fuelPct.ok(0.0..PCT),
    rangeKm = rangeKm.ok(0.0..MAX_RANGE_KM))
private fun FuelFacts.clean() = copy(kmPerL = kmPerL.ok(0.0..MAX_RANGE_KM), rupeesPerKm = rupeesPerKm.ok(0.0..MAX_RANGE_KM),
    monthLitres = monthLitres.ok(0.0..MAX_RANGE_KM) ?: 0.0, monthRupees = monthRupees.coerceAtLeast(0))

/**
 * The text as the voice should read it; the caption keeps the written form. A fault code "P0420" is read letter by letter ("P 0 4 2 0"),
 * which a voice otherwise says as "P four hundred and twenty".
 */
object SpokenForm {
    private val DTC = Regex("\\b([PCBU])([0-9A-F]{4})\\b")
    fun of(text: String): String = DTC.replace(text) { m -> m.value.toCharArray().joinToString(" ") }
}

/** One decimal, dot separator: what the voice reads as "fourteen point two". */
private object Fmt1 { fun of(v: Double) = String.format(Locale.US, "%.1f", v) }
