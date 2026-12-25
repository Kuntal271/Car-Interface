package dev.kuntal.cockpit.data

import java.io.File
import java.time.Instant
import java.time.ZoneId

/*
 * Fill-ups, logged by voice ("Hey Meg, filled 30 litres for 3,200") or on the Trips screen's Fuel tab. With the kilometres driven
 * between fills (the recorded trips, or the odometer when the driver gives it) they make the real mileage and running cost, which
 * the speed-density estimate (FuelEstimate) can only guess. Money is whole rupees.
 */

data class FuelFill(
    val id: Long,
    val atMs: Long,
    val litres: Double,
    val rupees: Int? = null,
    /** The odometer at this fill, when the driver said it: beats the trip sum, which misses drives without the adapter. */
    val odoKm: Int? = null,
    val demo: Boolean = false,
) {
    val perLitre: Double? get() = rupees?.takeIf { litres > 0.0 }?.let { it / litres }
}

interface FuelLog {
    fun all(): List<FuelFill>                  // newest first
    fun add(f: FuelFill)
    fun delete(id: Long)
}

class MemoryFuelLog(fills: List<FuelFill> = emptyList()) : FuelLog {
    private val l = fills.toMutableList()
    override fun all() = synchronized(l) { l.sortedByDescending { it.atMs } }
    override fun add(f: FuelFill) { synchronized(l) { l.removeAll { it.id == f.id }; l.add(f) }; StoreChanges.bump() }
    override fun delete(id: Long) { synchronized(l) { l.removeAll { it.id == id } }; StoreChanges.bump() }
}

/** Two invented fill-ups around the demo trips (MockTripStore), so the Fuel tab and "what's my mileage" have something to show. */
class MockFuelLog(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()) : FuelLog {
    private val log by lazy {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        fun at(daysAgo: Long, h: Int) = today.minusDays(daysAgo).atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        MemoryFuelLog(listOf(
            FuelFill(-2, at(3, 20), 38.0, 4_028, demo = true),
            FuelFill(-1, at(1, 12), 6.1, 647, demo = true),      // after the three demo trips of days 2 and 1 (86.6 km): 14.2 km/l
        ))
    }
    override fun all() = log.all()
    override fun add(f: FuelFill) = log.add(f)
    override fun delete(id: Long) = log.delete(id)
}

/** One line per fill in [file]: id, time, litres, rupees, odometer ("-" when unknown). Corrupt lines are skipped. */
class FileFuelLog(
    private val file: File,
    private val writer: java.util.concurrent.Executor = java.util.concurrent.Executor { it.run() },
) : FuelLog {
    private val lock = Any()
    private var cache: List<FuelFill>? = null

    override fun all(): List<FuelFill> = synchronized(lock) { cache ?: load().also { cache = it } }
    // a full log drops its oldest fill, never the one just logged (a fill logged while the clock read 1970 sorts last)
    override fun add(f: FuelFill) = change { l ->
        StoreRules.trim((l.filter { it.id != f.id } + f).sortedByDescending { it.atMs }, MAX_FILLS) { it.id == f.id }
    }
    override fun delete(id: Long) = change { l -> l.filter { it.id != id } }

    /** A copy's fill-ups ([CopyMerge.fuel]) in one write; returns how many are new here. */
    fun addAll(incoming: List<FuelFill>): Int {
        var added = 0
        change { l ->
            val new = CopyMerge.fuel(l, incoming, MAX_FILLS).also { added = it.size }
            if (new.isEmpty()) l else (l + new).sortedByDescending { it.atMs }
        }
        return added
    }

    // One fill per id, the last line winning: a duplicated line counted its litres twice in the mileage.
    private fun load() = TextFiles.lines(file).mapNotNull(::decode).associateBy { it.id }.values.sortedByDescending { it.atMs }

    private fun change(edit: (List<FuelFill>) -> List<FuelFill>) {
        val next = synchronized(lock) {
            val was = all()
            edit(was).takeIf { it !== was }?.also { cache = it } ?: return         // nothing new: no write
        }
        StoreChanges.bump()
        writer.execute { synchronized(file) { TextFiles.write(file, next.joinToString("") { encode(it) + "\n" }) } }
    }

    companion object {
        const val MAX_FILLS = 500
        /** More than any car's tank, rupees or odometer: a bigger number in the file is damage, not a fill (its sums overflowed Int). */
        const val MAX_LITRES = 1_000.0
        const val MAX_RUPEES = 1_000_000
        const val MAX_ODO = 9_999_999
        fun encode(f: FuelFill) = listOf(f.id, f.atMs, f.litres, f.rupees ?: "-", f.odoKm ?: "-").joinToString("\t")
        private const val ID = 0
        private const val AT = 1
        private const val LITRES = 2
        private const val RUPEES = 3
        private const val ODO = 4
        fun decode(line: String): FuelFill? {
            val c = TextFiles.cells(line).takeIf { it.size > ODO } ?: return null
            val litres = c[LITRES].toDoubleOrNull()?.takeIf { it > 0.0 && it <= MAX_LITRES }
            val id = c[ID].toLongOrNull()
            val at = c[AT].toLongOrNull()
            val rupees = c[RUPEES].toIntOrNull()?.takeIf { it in 0..MAX_RUPEES }
            return if (litres == null || id == null || at == null) null else FuelFill(id, at, litres, rupees, c[ODO].toIntOrNull()?.takeIf { it in 0..MAX_ODO })
        }
    }
}

/** The owner's fills plus, with Demo data on, the invented ones. */
class CompositeFuelLog(private val real: FuelLog, private val demo: FuelLog?) : FuelLog {
    // the demo's two invented fills only while the owner has none: averaged with his own they were quoted as his (night C16)
    override fun all() = real.all().ifEmpty { demo?.all().orEmpty() }.sortedByDescending { it.atMs }
    override fun add(f: FuelFill) = real.add(f)
    override fun delete(id: Long) { real.delete(id); demo?.delete(id) }
}

/**
 * What the fills say, by the full-tank method: the fuel of a fill is what was burned since the one before, so mileage and cost per
 * km leave out the oldest fill's litres and rupees. Null where there is not enough to say it honestly.
 */
data class FuelStats(
    val kmPerL: Double?,
    val rupeesPerKm: Double?,
    val lastKmPerL: Double?,
    val monthRupees: Int,
    val monthLitres: Double,
    val lastPerLitre: Double?,
    val kmSinceLast: Double?,
    val fills: Int,
    /** Where [kmPerL]'s kilometres came from: the odometers given with the fills, the recorded trips, or some of each. */
    val from: MileageFrom? = null,
    /** Every figure here is from the demo's invented fills: said and shown as such. */
    val demo: Boolean = false,
) {
    companion object {
        private const val MIN_KM = 20.0                // fewer and the figure is mostly rounding of the litres
        /** No petrol car does better: above it an odometer typo ("528,000" for "52,800") is behind the figure, not the car. */
        const val MAX_KM_PER_L = 100.0

        fun of(fills: List<FuelFill>, allTrips: List<TripRecord>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): FuelStats {
            val f = fills.filter { it.litres.isFinite() && it.litres > 0 }.sortedBy { it.atMs }      // a 0 l fill made Infinity km/l
            val demo = f.isNotEmpty() && f.all { it.demo }
            val trips = drives(allTrips, demo)
            val inMonth = f.filter { sameMonth(it.atMs, nowMs, zone) }
            // A pair with no known distance (no odometer, no trip recorded between) says nothing about mileage: its litres counted
            // against the other pairs' kilometres and the mileage came out far too low.
            // ...and a pair no tank could drive (one mistyped odometer) is left out on its own: it took the whole figure away for months
            val legs = f.zipWithNext().map { it to km(it.first, it.second, trips) }           // each distance worked out once
            val known = legs.filter { (p, km) -> km > 0.0 && km <= p.second.litres * MAX_KM_PER_L }
            val pairs = known.map { it.first }
            val totalKm = known.sumOf { it.second }
            val burned = pairs.sumOf { it.second.litres }
            val from = from(pairs)
            val paid = pairs.mapNotNull { it.second.rupees }
            val enough = totalKm >= MIN_KM && totalKm <= burned * MAX_KM_PER_L
            val last = f.lastOrNull()
            return FuelStats(
                kmPerL = (totalKm / burned).takeIf { enough && burned > 0 },
                // only when every fill in the window has a price: a missing one would make the cost look lower than it is
                rupeesPerKm = (paid.sum() / totalKm).takeIf { enough && paid.isNotEmpty() && paid.size == pairs.size },
                lastKmPerL = legs.lastOrNull()                     // the latest fill, even when its distance is unknown (then null)
                    ?.let { (p, km) -> km.takeIf { it >= MIN_KM }?.let { it / p.second.litres } }?.takeIf { it <= MAX_KM_PER_L },
                monthRupees = inMonth.sumOf { it.rupees ?: 0 },
                monthLitres = inMonth.sumOf { it.litres },
                lastPerLitre = last?.perLitre,
                kmSinceLast = last?.let { l -> TripShare.km(trips, l.atMs, nowMs) },
                fills = f.size,
                from = from,
                demo = demo,
            )
        }

        /**
         * Between two fills: the odometer when both have it and it went up, else the recorded trips that started in between. An odometer
         * that went down is a typo; it made the pair 0 km while its litres still counted, so the mileage came out far too low.
         */
        private fun km(a: FuelFill, b: FuelFill, trips: List<TripRecord>): Double {
            odo(a, b)?.let { return it }
            return TripShare.km(trips, a.atMs, b.atMs)
        }

        /** The owner's own fills go with his own drives only, never the demo's invented trips; the demo's fills with the demo's. */
        private fun drives(trips: List<TripRecord>, demo: Boolean) = if (demo) trips else trips.filter { !it.demo }

        /** Which kilometres the mileage pairs used: each pair's odometers when both fills have one, else its recorded trips. */
        private fun from(pairs: List<Pair<FuelFill, FuelFill>>): MileageFrom? {
            val byOdo = pairs.count { (a, b) -> odo(a, b) != null }
            return when {
                pairs.isEmpty() -> null
                byOdo == pairs.size -> MileageFrom.Odometer
                byOdo == 0 -> MileageFrom.Trips
                else -> MileageFrom.Both
            }
        }

        /** Between two fills by their odometers, when both have one and it went up; else null (then the trips count). */
        private fun odo(a: FuelFill, b: FuelFill): Double? {
            val ao = a.odoKm ?: return null
            val bo = b.odoKm ?: return null
            return if (bo > ao) (bo.toLong() - ao).toDouble() else null
        }

        private fun sameMonth(a: Long, b: Long, zone: ZoneId): Boolean {
            val x = Instant.ofEpochMilli(a).atZone(zone)
            val y = Instant.ofEpochMilli(b).atZone(zone)
            return x.year == y.year && x.monthValue == y.monthValue
        }
    }
}

/** Where a mileage's kilometres came from, as the fuel panel says it. */
enum class MileageFrom(val label: String) { Odometer("odometer"), Trips("trips"), Both("odometer + trips") }

/** What [OdoRule.check] says of an odometer reading given with a fill, by touch or by voice. */
sealed interface OdoCheck {
    data object Ok : OdoCheck
    /** Lower than the last fill's [lastKm]: an odometer only goes up. Refused. */
    data class Lower(val lastKm: Int) : OdoCheck
    /** [byKm] more than the last fill's: a typo more likely than a drive. Asked about; stored once confirmed. */
    data class Jump(val byKm: Int) : OdoCheck
    /** Not an odometer reading at all. Refused. */
    data object OutOfRange : OdoCheck
    /** Lower than [lastKm], which itself looked wrong (a mistyped reading kept): asked about, so the right one can win. */
    data class BelowDoubtful(val lastKm: Int) : OdoCheck
}

/**
 * The one rule for an odometer given with a fill, the fuel form's and Meg's ("filled 30 litres at 52,840 km"): within the range a
 * car's odometer has, never lower than the last fill's, and a jump of more than [MAX_JUMP_KM] since it is asked about first.
 */
object OdoRule {
    const val MIN_KM = 100
    const val MAX_KM = 1_999_999                // a six-digit odometer and then some; more was saved as Int.MAX_VALUE km
    const val MAX_JUMP_KM = 10_000              // a long road trip between two fills, and then some

    /** The newest fill's odometer, the reading a new one is compared with; null when no fill has one. */
    fun last(fills: List<FuelFill>): Int? = fills.filter { it.odoKm != null && !it.demo }.maxByOrNull { it.atMs }?.odoKm

    fun check(km: Int, lastKm: Int?): OdoCheck = check(km, OdoBefore(lastKm, 0.0, doubtful = false))

    /**
     * [km] against what came [before]: lower than the last reading is refused, unless that reading itself looked wrong (then it is
     * asked about, so a right reading can win over a mistyped one); more than [MAX_JUMP_KM] on, or more km than the fuel logged since
     * could drive ([FuelStats.MAX_KM_PER_L]: 58,290 typed for 53,290 is 5,450 km on 30 L), is asked about.
     */
    fun check(km: Int, before: OdoBefore): OdoCheck {
        val last = before.lastKm
        return when {
            km !in MIN_KM..MAX_KM -> OdoCheck.OutOfRange
            last == null -> OdoCheck.Ok
            km < last -> if (before.doubtful) OdoCheck.BelowDoubtful(last) else OdoCheck.Lower(last)
            km - last > MAX_JUMP_KM || before.litresSince > 0 && (km - last) / before.litresSince > FuelStats.MAX_KM_PER_L ->
                OdoCheck.Jump(km - last)
            else -> OdoCheck.Ok
        }
    }

    /**
     * What a new reading is compared with, the fills so far and [newLitres] (the fill being logged): the newest reading, the fuel
     * logged since it (the new fill's included), and whether that reading itself looked wrong against the one before it.
     */
    fun before(fills: List<FuelFill>, newLitres: Double): OdoBefore {
        val byTime = fills.filter { !it.demo }.sortedBy { it.atMs }          // the demo's invented fills are no reference
        val read = byTime.withIndex().mapNotNull { (i, f) -> f.odoKm?.let { i to it } }
        val (ni, nKm) = read.lastOrNull() ?: return OdoBefore(null, 0.0, doubtful = false)
        val since = byTime.drop(ni + 1).sumOf { it.litres } + newLitres
        val doubtful = read.getOrNull(read.size - 2)?.let { (pi, pKm) -> implausible(pKm, nKm, byTime.subList(pi + 1, ni + 1).sumOf { it.litres }) } == true
        return OdoBefore(nKm, since, doubtful)
    }

    private fun implausible(from: Int, to: Int, litres: Double): Boolean =
        to < from || to - from > MAX_JUMP_KM || litres > 0 && (to - from) / litres > FuelStats.MAX_KM_PER_L
}

/** See [OdoRule.before]. */
data class OdoBefore(val lastKm: Int?, val litresSince: Double, val doubtful: Boolean)

/**
 * What came of a fill-up logged by voice (MegCarHost.logFuel): saved, not saved (the clock, the store), or refused for its odometer,
 * with [OdoRefused.check] saying why (lower than the last, a jump to ask about, not a reading), for Meg's words.
 */
sealed interface FuelLogged {
    data object Saved : FuelLogged
    data object NotSaved : FuelLogged
    data class OdoRefused(val check: OdoCheck) : FuelLogged
}

/** What the fuel form does with a Save: store the fill, refuse it (the form keeps everything), or ask about a jump first. */
sealed interface OdoSave {
    data class Store(val odoKm: Int?) : OdoSave
    data class Refuse(val says: String) : OdoSave
    data class Ask(val km: Int, val says: String) : OdoSave
}

/** The fuel form's Save with an odometer, by [OdoRule], in the driver's distance unit. */
object OdoForm {
    /** One tap of the odometer stepper, in the unit shown: 10 km, or 10 miles. */
    fun stepKm(u: SpeedUnit): Int = if (u == SpeedUnit.MPH) Math.round(STEP * Units.KM_PER_MILE).toInt() else STEP

    /** A reading as the form shows it: "52,840" (km), or in miles. */
    fun shown(km: Int, u: SpeedUnit): String = Fmt.grouped(Math.round(Units.distance(km.toDouble(), u)).toInt())

    fun save(km: Int?, lastKm: Int?, confirmed: Int?, u: SpeedUnit): OdoSave = save(km, OdoBefore(lastKm, 0.0, false), confirmed, u)

    /** [km] null: left out. [confirmed]: the reading the driver already saw the question for, and saved again. */
    fun save(typed: Int?, before: OdoBefore, confirmed: Int?, u: SpeedUnit): OdoSave {
        if (typed == null) return OdoSave.Store(null)
        // in miles the shown figure is rounded: the last reading's own figure typed again (or as the pad filled it in) is that reading,
        // not "below" it by the kilometre the rounding lost
        val km = before.lastKm?.takeIf { typed < it && shown(typed, u) == shown(it, u) } ?: typed
        val unit = Fmt.distUnit(u)
        val ask = { says: String -> if (confirmed == km) OdoSave.Store(km) else OdoSave.Ask(km, says) }
        return when (val c = OdoRule.check(km, before)) {
            OdoCheck.Ok -> OdoSave.Store(km)
            // the way out in words: the wrong one is the newest fill, which Delete last takes away
            is OdoCheck.Lower -> OdoSave.Refuse("Below the last ${shown(c.lastKm, u)} $unit. Wrong? Delete last and log it again.")
            OdoCheck.OutOfRange -> OdoSave.Refuse("Not an odometer reading: change it or leave it out.")
            is OdoCheck.BelowDoubtful -> ask("The last ${shown(c.lastKm, u)} $unit looked wrong. Tap Save again to keep this one.")
            is OdoCheck.Jump -> ask("${shown(c.byKm, u)} $unit since the last fill-up? Tap Save again to keep it.")
        }
    }

    /**
     * The pad opens with the reading in it, [fresh]: the first digit typed replaces it (a new figure, not five taps on back), and
     * back edits it instead. After that, as [key].
     */
    fun key(digits: String, key: Char, fresh: Boolean): String = if (fresh && key != BACK) key("", key) else key(digits, key)

    /** The number pad: [digits] typed so far (in the unit shown) after [key] ('0'..'9', or '<' to take one back); 7 digits at most. */
    fun key(digits: String, key: Char): String = when {
        key == BACK -> digits.dropLast(1)
        !key.isDigit() || digits.length >= MAX_DIGITS -> digits
        digits.isEmpty() && key == '0' -> digits                   // no leading zero
        else -> digits + key
    }

    /** What the pad shows: "52,840", or empty. */
    fun typedShown(digits: String): String = digits.toLongOrNull()?.let { String.format(java.util.Locale.US, "%,d", it) }.orEmpty()

    /** [digits] in the unit shown, as km for the store; null when nothing was typed. The rule is applied on Save, as for the steps. */
    fun typedKm(digits: String, u: SpeedUnit): Int? {
        val n = digits.toLongOrNull() ?: return null
        val km = if (u == SpeedUnit.MPH) Math.round(n * Units.KM_PER_MILE) else n
        return km.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /** A stored reading as the pad starts from: its figure in the unit shown, ungrouped. */
    fun digitsOf(km: Int?, u: SpeedUnit): String = km?.let { Math.round(Units.distance(it.toDouble(), u)).toString() }.orEmpty()

    const val BACK = '<'
    const val MAX_DIGITS = 7
    private const val STEP = 10
}

/** A fill bought by rupees ("2,000 ka petrol"): one sum for the form and for Meg (night review C7). */
object FuelPrice {
    private const val TENTHS = 10.0

    /** What [paid] buys at [perLitre], to a tenth of a litre; null when that is no fill of 1 to [max] litres. */
    fun litres(paid: Int, perLitre: Double, max: Double): Double? =
        (paid / perLitre).takeIf { it.isFinite() && perLitre > 0 }?.let { Math.round(it * TENTHS) / TENTHS }?.takeIf { it in 1.0..max }
}

/**
 * The kilometres of recorded trips between two moments (two fill-ups, or the last one and now). A trip that runs across one of them
 * (a drive joined over a short fuel stop, the fill logged at the pump: everyday "Five days" 1) is split there by its own speed
 * points. One whose points do not follow its clock ([TripPlaces.gapped]: joined over a restart) or that has none cannot be split
 * and counts whole on the side it started, as before: never a guess.
 */
object TripShare {
    fun km(trips: List<TripRecord>, fromMs: Long, toMs: Long): Double = trips.sumOf { share(it, fromMs, toMs) }

    private fun share(t: TripRecord, fromMs: Long, toMs: Long): Double {
        val inside = t.startMs >= fromMs && t.endMs <= toMs
        val across = t.startMs < toMs && t.endMs > fromMs
        // only a trip across a fill-up has its points walked: a long history has 100,000 of them, and nearly every trip lies clear of one
        val splits = !inside && across && t.points.isNotEmpty() && !TripPlaces.gapped(t)
        val whole = if (splits) TripPlaces.metres(t, t.startMs, t.endMs) else 0.0
        if (whole <= 0 || !whole.isFinite()) return if (t.startMs >= fromMs && t.startMs < toMs) t.distanceKm else 0.0
        val part = TripPlaces.metres(t, maxOf(fromMs, t.startMs), minOf(toMs, t.endMs))
        return t.distanceKm * (part / whole).coerceIn(0.0, 1.0)
    }
}
