package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Tyres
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
    /** Tyre pressures in bar, front left, front right, rear left, rear right; from the Canbox, null when it does not send them. */
    val tyresBar: List<Double>? = null,
    /** [faults] are the Demo data's invented codes (labelled "Demo codes" on Diagnostics): said as such, never as a problem. */
    val demoFaults: Boolean = false,
)

/** What the fuel log says. Mileage needs two fills; money is whole rupees. */
data class FuelFacts(
    val fills: Int,
    val kmPerL: Double? = null,
    val rupeesPerKm: Double? = null,
    val monthRupees: Int = 0,
    val monthLitres: Double = 0.0,
    /** The last odometer reading and the fuel logged since (OdoRule.before): one said with a new fill is checked against it. */
    val odo: dev.kuntal.cockpit.data.OdoBefore? = null,
    /** All of it from the demo's invented fills. */
    val demo: Boolean = false,
    /** Rupees a litre at the last fill that had a price: what a fill bought by rupees is worked out from. */
    val perLitre: Double? = null,
)

/** The phrases, tried by [LocalGrammar] before screen names (so "car health" is not the Car screen). Input is already normalised. */
object CarPhrases {
    private const val MIN_LITRES = 1.0                 // "0.0000001 litres" is a mishearing, and its mileage would be millions of km/l
    private const val MAX_LITRES = 200.0
    private const val MIN_RUPEES = 10
    private const val MAX_RUPEES = 100_000
    private const val MIN_ODO = dev.kuntal.cockpit.data.OdoRule.MIN_KM          // one range for the form and the voice (OdoRule)
    private const val MAX_ODO = dev.kuntal.cockpit.data.OdoRule.MAX_KM

    fun parse(s: String): MegCommand? = when (s) {
        in HEALTH -> MegCommand.CarHealth
        in MILEAGE -> MegCommand.FuelReport
        else -> fill(s) ?: paid(s) ?: query(s)
    }

    /**
     * One reading asked about: "how much fuel", "petrol kitna hai", "what's my range", "tyre pressure", "battery voltage", "is the
     * engine hot", "any fault codes". They went to the chat model (which can say a number it never read) or, worded "what's my
     * fuel level", to her notes. Only short questions: a long sentence with "petrol" in it is something else (a search, a message).
     */
    fun query(s: String): MegCommand.CarQuery? {
        val w = s.split(' ')
        if (w.size > MAX_QUERY_WORDS || w.any { it in PLACE }) return null        // "petrol pump kitni door hai" is a place
        // Only the bare question is hers: "enough fuel to reach Pune?", "when should I fill up?" need a judgement, the model's (it
        // has the same readings in its facts), and offline they still get the reading itself ([OfflineAnswers]).
        if (w.any { it in FOLLOW_UP } || w.first() in NAMED_AFTER || w.last() in NAMED_BEFORE) return null
        if (ServicePhrases.parse(s) != null) return null                          // "tyres rotated" is a service done, not a question
        return QUESTIONS.firstOrNull { (_, asks) -> asks(s, w) }?.let { MegCommand.CarQuery(it.first) }
    }

    private fun List<String>.has(set: Set<String>) = any { it in set }

    /** Most specific first: "tyre pressure" before "pressure", the range before the fuel level it is worked out from. */
    private val QUESTIONS: List<Pair<CarTopic, (String, List<String>) -> Boolean>> = listOf(
        CarTopic.Tyres to { s, w -> w.has(TYRE) && (w.has(PRESSURE) || s in BARE_TYRES) },
        CarTopic.Range to { s, _ -> RANGE.containsMatchIn(s) },
        CarTopic.Fuel to { _, w -> w.has(FUEL) && (w.has(ASK) || w.has(LEVEL)) },
        CarTopic.Battery to { _, w -> w.has(BATTERY) && (w.has(ASK) || w.has(BATTERY_ASK) || w.size <= 2) },
        CarTopic.Engine to { s, _ -> ENGINE.containsMatchIn(s) },
        CarTopic.Faults to { s, _ -> FAULTS.containsMatchIn(s) },
    )

    /**
     * A fill-up: a fuel word ("filled", "petrol", "bharwaya") and a number of litres. The price is the number after "for" / "rs" or
     * before "rupees" / "ka", else the one number left; the odometer is a number before "km". Litres are required: without them the
     * fill cannot count towards mileage, and "find petrol" must stay a search.
     */
    fun fill(s: String): MegCommand.LogFuel? {
        // numbers as speech recognition may write them: "forty litres for four thousand", "thirty two point five litres",
        // and in Hindi ("chalis litre chaar hazaar ka")
        val w = NumberWords.collapse(HindiFigures.english(s.split(' ').flatMap(::splitUnit), counted = LITRES))
        if (w.none { it in FUEL_WORDS } || w.any { it in NOT_FUEL } || RX_TANK_SIZE.containsMatchIn(s)) return null
        val li = w.indices.firstOrNull { i -> w[i] in LITRES && i > 0 && num(w[i - 1]) != null } ?: return null
        val litres = num(w[li - 1])?.takeIf { it in MIN_LITRES..MAX_LITRES } ?: return null
        val used = mutableSetOf(li - 1)
        val odoAt = w.indices.firstOrNull { i -> w.getOrNull(i + 1) in KM && num(w[i]) != null }
        odoAt?.let { used += it }
        val odo = odoAt?.let { num(w[it])?.roundToInt() }?.takeIf { it in MIN_ODO..MAX_ODO }
        val rupees = priceAt(w, used)?.let { num(w[it])?.roundToInt() }?.takeIf { it in MIN_RUPEES..MAX_RUPEES }
        return MegCommand.LogFuel(litres, rupees, odo)
    }

    /**
     * "2000 ka petrol", "tank full karwaya, 1800 lage": rupees and no litres. Only a number said as money, with a word that it was done or
     * nothing else at all: a wish ("daal do", "dalwana hai"), a price ("105 a litre"), a month's total or someone else's tank is no fill.
     */
    private fun paid(s: String): MegCommand? {
        val w = NumberWords.collapse(HindiFigures.english(s.split(' ').flatMap(::splitUnit), counted = LITRES))
        if (w.none { it in FUEL_WORDS } || w.any { it in NOT_FUEL + LITRES + PLACE } || !PaidWords.bought(w) { num(it) != null }) return null
        val odoAt = w.indices.firstOrNull { i -> w.getOrNull(i + 1) in KM && num(w[i]) != null }
        return rupeesAt(w, odoAt)?.let { r -> FuelPaid(r, odoAt?.let { num(w[it])?.roundToInt() }?.takeIf { it in MIN_ODO..MAX_ODO }) }
    }

    /** The one number that is money by its own words, the odometer at [odoAt] aside. */
    private fun rupeesAt(w: List<String>, odoAt: Int?): Int? =
        w.indices.singleOrNull { i -> i != odoAt && num(w[i]) != null }
            ?.takeIf { i -> w.getOrNull(i - 1) in BEFORE_PRICE || w.getOrNull(i + 1) in AFTER_PRICE }
            ?.let { num(w[it])?.roundToInt() }?.takeIf { it in PaidWords.LEAST..MAX_RUPEES }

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
    private val AFTER_PRICE = setOf("rupees", "rupee", "rs", "rupaye", "rupay", "rupiya", "ka", "ke", "ki", "bucks", "lage", "lag", "laga", "diye", "diya")
    private val FUEL_WORDS = setOf(
        "filled", "fill", "filling", "put", "refuelled", "refueled", "refuel", "fuelled", "fueled", "tanked", "topped", "logged", "log",
        "petrol", "diesel", "fuel", "tank", "bhara", "bharaya", "bharwaya", "bharwaaya", "dala", "daala", "dalwaya", "dalwaaya", "dalaya",
    )
    /** Litres of something else, or litres wanted: not a fill-up. */
    private val NOT_FUEL = setOf("water", "paani", "pani", "bottle", "milk", "doodh", "juice", "need", "want", "chahiye", "needed", "nahi", "not")
    /** "The tank is 45 litres": how big it is. */
    private val RX_TANK_SIZE = Regex("\\btank (?:is|size|capacity|holds|takes|ki capacity)\\b")
    private const val MAX_QUERY_WORDS = 8
    private val TYRE = setOf("tyre", "tyres", "tire", "tires", "tyre's", "tayar", "tyer")
    private val BARE_TYRES = setOf("tyres", "tyre", "tires", "tire", "my tyres", "my tires", "the tyres", "tyres kaise hain")
    private val PRESSURE = setOf("pressure", "pressures", "air", "hawa", "psi", "pressur")
    private val FUEL = setOf("fuel", "petrol", "diesel", "tank", "tel")
    private val FOLLOW_UP = setOf(
        "reach", "make", "enough", "kaafi", "kafi", "pahunch", "pahuch", "pahunchenge", "pahunchega", "tak", "till", "until", "fill", "refill",
        "refuel", "bharwana", "bharwaun", "bharwau", "bharna", "should", "chahiye", "when", "kab", "trip", "drive", "last",
    )
    private val PLACE = setOf("pump", "pumps", "station", "stations", "bunk", "near", "nearby", "nearest", "find", "navigate")
    private val ASK = setOf("how", "much", "kitna", "kitni", "kitne", "kya", "what", "whats", "left", "bacha", "bachi", "remaining",
        "enough", "check", "status")
    private val LEVEL = setOf("level", "gauge", "percent", "percentage")
    /** What follows or stands before these is a song, a person or a place, whatever words are in it: "play check engine", "range hills chalo". */
    private val NAMED_AFTER = setOf("play", "call", "dial", "take")
    private val NAMED_BEFORE = setOf("bajao", "lagao", "chalao", "sunao", "chalo")
    /** Any of [phrases] as whole words: "orange", "strange" and "arrange" hold no "range". */
    private fun saysAny(vararg phrases: String) = Regex("\\b(?:${phrases.joinToString("|")})\\b")
    private val RANGE = saysAny("range(?! hills?\\b| rover\\b)", "how far can i go", "how far can we go", "how far will it go", "how far can the car go",
        "km left", "kilometres left", "kilometers left", "miles left", "kitna chalegi", "kitna chalega", "kitne km", "kitne kilometre",
        "distance to empty", "how far on this tank")
    private val BATTERY = setOf("battery", "batteri")
    private val BATTERY_ASK = setOf("voltage", "volts", "volt", "charge", "charging", "theek", "ok", "okay")
    private val ENGINE = saysAny("engine temperature", "engine temp", "coolant", "is the engine hot", "engine hot", "engine overheating",
        "is the engine overheating", "engine garam", "engine ka temperature", "how hot is the engine", "engine kitna garam")
    private val FAULTS = saysAny("fault code", "fault codes", "error code", "error codes", "check engine", "engine light", "any faults",
        "any fault", "trouble code", "trouble codes", "dtc")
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
    private val press: PressureUnit = PressureUnit.BAR,
    /** False in Cockpit Lite, which reads nothing from the car: she says that, never "connect the adapter". */
    private val carData: Boolean = true,
) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    /** What she says to any question about the car's readings when there never are any, and what she can answer instead. */
    private val noCar = t(
        "This Cockpit doesn't read the car. I can tell you about your trips, your fuel log and what service is due.",
        "Yeh Cockpit gaadi ka data nahi padhta. Trips, fuel log aur service ka bata sakti hoon.",
    )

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
        val from = if (f.demo) t("From the demo fill-ups: ", "Demo fill-ups se: ") else ""
        val kmpl = f.kmPerL ?: return from + t("I need one more fill-up to work out your mileage.", "Mileage ke liye ek aur fill-up chahiye.") + month
        val cost = f.rupeesPerKm?.let { t(", ${Fmt1.of(it)} rupees a kilometre", ", ${Fmt1.of(it)} rupaye per kilometre") }.orEmpty()
        return from + t("You're getting ${Fmt1.of(kmpl)} km a litre$cost.", "Mileage ${Fmt1.of(kmpl)} km per litre$cost.") + month
    }

    /** Problems first; "all good" only when every reading that was read is fine. */
    fun health(c: CarFacts?): String {
        if (!carData) return noCar
        val parts = c?.clean()?.let { listOfNotNull(coolant(it), battery(it), fuel(it), faults(it)) }.orEmpty()
            .let { p -> if (p.isEmpty()) p else p + listOfNotNull(c?.let { tyres(it.clean(), all = false) }) }
        if (parts.isEmpty()) return t(
            "I can't read the car right now: the OBD adapter isn't connected.", "Abhi gaadi ka data nahi mil raha: OBD adapter connected nahi hai.",
        )
        val (bad, ok) = parts.partition { it.bad }
        val body = sentence((bad + ok).map { it.text }, t(" and ", " aur "))
        return if (bad.isEmpty()) t("All good. ", "Sab theek hai. ") + body.replaceFirstChar { it.uppercase(Locale.US) } + "."
        else t("Heads up: ", "Dhyan dijiye: ") + body + "."
    }

    /**
     * One reading on its own, worded as [health] words it (the same numbers the screens show). With nothing read it says why: no
     * adapter (no [CarFacts] at all), or that this reading in particular is not sent.
     */
    fun topic(topic: CarTopic, c: CarFacts?): String {
        if (!carData) return noCar
        val f = c?.clean()
        val part = f?.let {
            when (topic) {
                CarTopic.Fuel, CarTopic.Range -> fuel(it)
                CarTopic.Tyres -> tyres(it, all = true)
                CarTopic.Battery -> battery(it)
                CarTopic.Engine -> coolant(it)
                CarTopic.Faults -> faults(it)
            }
        } ?: return missing(lang, topic, f)
        val text = part.text.replaceFirstChar { it.uppercase(Locale.US) } + "."
        // the range needs the owner's mileage from the fuel log: say so instead of a bare fuel level
        return if (topic == CarTopic.Range && f.rangeKm == null) text + t(" I need two fill-ups in the fuel log to work out the range.",
            " Range ke liye fuel log mein do fill-up chahiye.") else text
    }

    /** Low or high tyres as a warning; with [all], every pressure (asked for on its own). */
    private fun tyres(c: CarFacts, all: Boolean): Part? {
        val named = c.tyresBar.orEmpty().take(TYRE_NAMES.size)
            .mapIndexedNotNull { i, b -> b.takeIf { it.isFinite() && it > 0 }?.let { TYRE_NAMES[i] to it } }
        val unit = when (press) { PressureUnit.BAR -> "bar"; PressureUnit.PSI -> "psi"; PressureUnit.KPA -> "kilopascal" }
        fun list(l: List<Pair<Pair<String, String>, Double>>, sep: String) = l.joinToString(sep) { (n, b) ->
            "${t(n.first, n.second)} ${Fmt.dec(Units.boost(b * KPA_PER_BAR, press), if (press == PressureUnit.BAR) 1 else 0)}"
        }
        val bad = named.filter { Tyres.warn(it.second) }
        val how = if (bad.all { it.second < Tyres.LOW_BAR }) t("low", "kam") else t("off", "theek nahi")
        return when {
            named.isEmpty() -> null
            bad.isNotEmpty() -> Part(t("tyre pressure is $how: ${list(bad, " and ")} $unit", "tyre pressure $how hai: ${list(bad, " aur ")} $unit"), bad = true)
            all -> Part(t("tyres ${list(named, ", ")} $unit", "tyre ${list(named, ", ")} $unit"))
            else -> null
        }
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
        if (c.demoFaults && f.isNotEmpty()) return Part(t("${f.size} demo fault codes, as on the Diagnostics screen", "${f.size} demo fault codes"))
        when (f.size) {
            0 -> Part(t("no fault codes", "koi fault code nahi"))
            1 -> Part(t("there's a fault code, ${f[0]}", "ek fault code hai, ${f[0]}"), bad = true)
            else -> Part(t("there are ${f.size} fault codes", "${f.size} fault codes hain"), bad = true)
        }
    }

    private companion object {
        const val HOT_C = 105.0
        const val WARM_C = 70.0
        const val NOT_CHARGING_V = 12.6
        const val LOW_V = 11.8
        const val FUEL_LOW_PCT = 12.0
        const val ROUND_KM = 5
        const val KPA_PER_BAR = 100.0
        val TYRE_NAMES = listOf("front left" to "aage left", "front right" to "aage right", "rear left" to "peeche left", "rear right" to "peeche right")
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
    private val SPACES = Regex(" {2,}")
    /** Pictures in a contact's name stay in the caption and out of her mouth ("Calling Mummy ❤️"). */
    fun of(text: String): String = DTC.replace(text.replace(MegBrain.EMOJI, "").replace(SPACES, " ").trim()) { m ->
        m.value.toCharArray().joinToString(" ")
    }
}

/** "a, b, and c": the parts of one spoken sentence. */
internal fun sentence(parts: List<String>, and: String): String =
    if (parts.size <= 1) parts.joinToString("") else parts.dropLast(1).joinToString(", ") + "," + and + parts.last()

/** What she says when the reading asked about is not there: no adapter at all, or this one reading in particular. */
private fun missing(lang: Lang, topic: CarTopic, f: CarFacts?): String {
    fun t(en: String, hi: String) = if (lang == Lang.En) en else hi
    return when {
        topic == CarTopic.Tyres -> t("The car isn't sharing its tyre pressures.", "Gaadi tyre pressure nahi bata rahi.")
        (f == null || f.copy(tyresBar = null) == CarFacts()) && (topic == CarTopic.Fuel || topic == CarTopic.Range) ->
            t("I can't read the fuel level right now: the OBD adapter isn't connected.", "Abhi fuel level nahi padh sakti: OBD adapter connected nahi hai.")
        f == null || f.copy(tyresBar = null) == CarFacts() ->
            t("I can't read the car right now: the OBD adapter isn't connected.", "Abhi gaadi ka data nahi mil raha: OBD adapter connected nahi hai.")
        topic == CarTopic.Faults -> t("The fault codes haven't been read yet.", "Fault codes abhi padhe nahi gaye.")
        topic == CarTopic.Fuel || topic == CarTopic.Range -> t("The car isn't reporting its fuel level right now.", "Gaadi abhi fuel level nahi bata rahi.")
        else -> t("The car isn't reporting that right now.", "Gaadi abhi yeh nahi bata rahi.")
    }
}

/** One decimal, dot separator: what the voice reads as "fourteen point two". */
private object Fmt1 { fun of(v: Double) = String.format(Locale.US, "%.1f", v) }
