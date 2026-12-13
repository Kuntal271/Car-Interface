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
    override fun add(f: FuelFill) { synchronized(l) { l.removeAll { it.id == f.id }; l.add(f) } }
    override fun delete(id: Long) { synchronized(l) { l.removeAll { it.id == id } } }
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
    override fun add(f: FuelFill) = change { l -> (l.filter { it.id != f.id } + f).sortedByDescending { it.atMs }.take(MAX_FILLS) }
    override fun delete(id: Long) = change { l -> l.filter { it.id != id } }

    private fun load() = if (!file.exists()) emptyList() else file.readLines().mapNotNull(::decode).sortedByDescending { it.atMs }

    private fun change(edit: (List<FuelFill>) -> List<FuelFill>) {
        val next = synchronized(lock) { edit(all()).also { cache = it } }
        writer.execute {
            synchronized(file) {
                file.parentFile?.mkdirs()
                val tmp = File(file.path + ".tmp")
                tmp.writeText(next.joinToString("") { encode(it) + "\n" })
                if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
            }
        }
    }

    companion object {
        const val MAX_FILLS = 500
        fun encode(f: FuelFill) = listOf(f.id, f.atMs, f.litres, f.rupees ?: "-", f.odoKm ?: "-").joinToString("\t")
        private const val ID = 0
        private const val AT = 1
        private const val LITRES = 2
        private const val RUPEES = 3
        private const val ODO = 4
        fun decode(line: String): FuelFill? {
            val c = line.split('\t').takeIf { it.size > ODO } ?: return null
            val litres = c[LITRES].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            val id = c[ID].toLongOrNull()
            val at = c[AT].toLongOrNull()
            return if (litres == null || id == null || at == null) null else FuelFill(id, at, litres, c[RUPEES].toIntOrNull(), c[ODO].toIntOrNull())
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

        fun of(fills: List<FuelFill>, trips: List<TripRecord>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): FuelStats {
            val f = fills.sortedBy { it.atMs }
            val inMonth = f.filter { sameMonth(it.atMs, nowMs, zone) }
            val pairs = f.zipWithNext()
            val totalKm = pairs.sumOf { (a, b) -> km(a, b, trips) ?: 0.0 }
            val burned = pairs.sumOf { it.second.litres }
            val paid = pairs.mapNotNull { it.second.rupees }
            val enough = totalKm >= MIN_KM
            val last = f.lastOrNull()
            return FuelStats(
                kmPerL = (totalKm / burned).takeIf { enough && burned > 0 },
                // only when every fill in the window has a price: a missing one would make the cost look lower than it is
                rupeesPerKm = (paid.sum() / totalKm).takeIf { enough && paid.isNotEmpty() && paid.size == pairs.size },
                lastKmPerL = pairs.lastOrNull()?.let { (a, b) -> km(a, b, trips)?.takeIf { it >= MIN_KM }?.let { it / b.litres } },
                monthRupees = inMonth.sumOf { it.rupees ?: 0 },
                monthLitres = inMonth.sumOf { it.litres },
                lastPerLitre = last?.perLitre,
                kmSinceLast = last?.let { l -> trips.filter { it.startMs >= l.atMs && it.startMs <= nowMs }.sumOf { it.distanceKm } },
                fills = f.size,
            )
        }

        /** Between two fills: the odometer when both have it, else the recorded trips that started in between. */
        private fun km(a: FuelFill, b: FuelFill, trips: List<TripRecord>): Double? {
            val ao = a.odoKm
            val bo = b.odoKm
            if (ao != null && bo != null) return (bo - ao).toDouble().takeIf { it > 0 }
            return trips.filter { it.startMs >= a.atMs && it.startMs < b.atMs }.sumOf { it.distanceKm }
        }

        private fun sameMonth(a: Long, b: Long, zone: ZoneId): Boolean {
            val x = Instant.ofEpochMilli(a).atZone(zone)
            val y = Instant.ofEpochMilli(b).atZone(zone)
            return x.year == y.year && x.monthValue == y.monthValue
        }
    }
}
