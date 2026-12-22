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

    // One fill per id, the last line winning: a duplicated line counted its litres twice in the mileage.
    private fun load() = TextFiles.lines(file).mapNotNull(::decode).associateBy { it.id }.values.sortedByDescending { it.atMs }

    private fun change(edit: (List<FuelFill>) -> List<FuelFill>) {
        val next = synchronized(lock) { edit(all()).also { cache = it } }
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
    override fun all() = (real.all() + demo?.all().orEmpty()).sortedByDescending { it.atMs }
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
) {
    companion object {
        private const val MIN_KM = 20.0                // fewer and the figure is mostly rounding of the litres
        /** No petrol car does better: above it an odometer typo ("528,000" for "52,800") is behind the figure, not the car. */
        const val MAX_KM_PER_L = 100.0

        fun of(fills: List<FuelFill>, trips: List<TripRecord>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): FuelStats {
            val f = fills.filter { it.litres.isFinite() && it.litres > 0 }.sortedBy { it.atMs }      // a 0 l fill made Infinity km/l
            val inMonth = f.filter { sameMonth(it.atMs, nowMs, zone) }
            // A pair with no known distance (no odometer, no trip recorded between) says nothing about mileage: its litres counted
            // against the other pairs' kilometres and the mileage came out far too low.
            val pairs = f.zipWithNext().filter { (a, b) -> km(a, b, trips) > 0.0 }
            val totalKm = pairs.sumOf { (a, b) -> km(a, b, trips) }
            val burned = pairs.sumOf { it.second.litres }
            val paid = pairs.mapNotNull { it.second.rupees }
            val enough = totalKm >= MIN_KM && totalKm <= burned * MAX_KM_PER_L
            val last = f.lastOrNull()
            return FuelStats(
                kmPerL = (totalKm / burned).takeIf { enough && burned > 0 },
                // only when every fill in the window has a price: a missing one would make the cost look lower than it is
                rupeesPerKm = (paid.sum() / totalKm).takeIf { enough && paid.isNotEmpty() && paid.size == pairs.size },
                lastKmPerL = f.zipWithNext().lastOrNull()          // the latest fill, even when its distance is unknown (then null)
                    ?.let { (a, b) -> km(a, b, trips).takeIf { it >= MIN_KM }?.let { it / b.litres } }?.takeIf { it <= MAX_KM_PER_L },
                monthRupees = inMonth.sumOf { it.rupees ?: 0 },
                monthLitres = inMonth.sumOf { it.litres },
                lastPerLitre = last?.perLitre,
                kmSinceLast = last?.let { l -> trips.filter { it.startMs >= l.atMs && it.startMs <= nowMs }.sumOf { it.distanceKm } },
                fills = f.size,
            )
        }

        /**
         * Between two fills: the odometer when both have it and it went up, else the recorded trips that started in between. An odometer
         * that went down is a typo; it made the pair 0 km while its litres still counted, so the mileage came out far too low.
         */
        private fun km(a: FuelFill, b: FuelFill, trips: List<TripRecord>): Double {
            val ao = a.odoKm
            val bo = b.odoKm
            if (ao != null && bo != null && bo > ao) return (bo.toLong() - ao).toDouble()
            return trips.filter { it.startMs >= a.atMs && it.startMs < b.atMs }.sumOf { it.distanceKm }
        }

        private fun sameMonth(a: Long, b: Long, zone: ZoneId): Boolean {
            val x = Instant.ofEpochMilli(a).atZone(zone)
            val y = Instant.ofEpochMilli(b).atZone(zone)
            return x.year == y.year && x.monthValue == y.monthValue
        }
    }
}
