package dev.kuntal.cockpit.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * Numbers the Cruise and Boost faces derive from the OBD readings. Everything here is a pure function or a tiny state machine,
 * so it is unit-tested; none of it is mock data. What it estimates is said so on screen.
 */

/** Fuel use by the speed-density method (this car has no fuel-rate PID): air mass from MAP, rpm and intake temperature, fuel at stoich. */
object FuelEstimate {
    const val DISPLACEMENT_M3 = 0.000999        // 1.0 EcoBoost
    const val VOLUMETRIC_EFFICIENCY = 0.85      // a flat guess; real VE moves with rpm and boost, so the figure is an estimate
    const val AFR = 14.7
    const val FUEL_G_PER_L = 745.0
    const val TANK_L = 45.0                     // assumed tank size; to become a setting

    /** The fuel log's mileage as the app last read it (null while too few fills), for the low-fuel banner's range. */
    @Volatile var logKmPerL: Double? = null

    /** Litres per hour, or null when a reading is missing or the engine is not running. */
    fun litresPerHour(rpm: Double?, mapKpa: Double?, intakeC: Double?): Double? {
        if (rpm == null || mapKpa == null || intakeC == null || rpm < 300.0) return null
        val airKgPerS = (mapKpa * 1000.0) * DISPLACEMENT_M3 * (rpm / 120.0) * VOLUMETRIC_EFFICIENCY / (287.05 * (intakeC + 273.15))
        val fuelGPerS = airKgPerS * 1000.0 / AFR
        return fuelGPerS * 3600.0 / FUEL_G_PER_L
    }

    /** A range and where its consumption came from: the owner's fuel log, or this estimate (no fuel-rate PID on this car). */
    data class Range(val km: Double, val fromLog: Boolean)

    /**
     * The one range the Cruise face shows and Meg says: by the fuel log's real mileage ([logKmPerL]) when there is one, else by the
     * speed-density estimate ([estLPer100], which only the Cruise face has; Meg then says she needs fill-ups). They were two figures.
     */
    fun range(fuelPct: Double?, logKmPerL: Double?, estLPer100: Double? = null): Range? {
        val log = logKmPerL?.takeIf { it.isFinite() && it > 0 }
        log?.let { k -> rangeKm(fuelPct, LITRES_PER_100 / k)?.let { return Range(it, fromLog = true) } }
        return rangeKm(fuelPct, estLPer100)?.let { Range(it, fromLog = false) }
    }
    private const val LITRES_PER_100 = 100.0

    /** Range from the fuel level and the average use; null while either is unknown. */
    fun rangeKm(fuelPct: Double?, avgLPer100: Double?): Double? =
        if (fuelPct == null || avgLPer100 == null || avgLPer100 <= 0.0) null else fuelPct / 100.0 * TANK_L / avgLPer100 * 100.0

    /** Integrates litres and kilometres over time; the average is only offered after half a kilometre. */
    class Meter(private var litres: Double = 0.0, private var km: Double = 0.0) {
        private var lastMs: Long? = null
        fun reset() { litres = 0.0; km = 0.0; lastMs = null }
        fun add(tsMs: Long, speedKmh: Double?, lPerHour: Double?) {
            val prev = lastMs; lastMs = tsMs
            if (prev == null || speedKmh == null) return
            val dtH = ((tsMs - prev).coerceIn(0, 5_000)) / 3_600_000.0
            // Only stretches with both numbers count: km without litres (MAP or intake dropped out) made the average too low and the
            // range far too high.
            if (lPerHour == null || !lPerHour.isFinite() || !speedKmh.isFinite()) return
            km += speedKmh * dtH
            litres += lPerHour * dtH
        }
        val distanceKm get() = km
        fun avgLPer100(): Double? = if (km >= 0.5) litres / km * 100.0 else null
    }
}

/**
 * A 0-100 score for how gently the car is driven: the mean change of acceleration (jerk) over the last window of one-second
 * samples. 100 is perfectly smooth; harsh stop-start driving scores in the 40s.
 */
class Smoothness(private val window: Int = 60) {
    private val speeds = ArrayDeque<Double>()
    /** Forget the window: after a pause the next speed is not one second after the last, and the jump read as a harsh stop. */
    fun clear() = speeds.clear()
    fun add(speedKmh: Double?) { if (speedKmh == null) return; speeds.addLast(speedKmh); while (speeds.size > window + 2) speeds.removeFirst() }
    fun score(): Int? {
        if (speeds.size < 12) return null
        val v = speeds.map { it / 3.6 }                         // m/s, one sample per second
        val a = v.zipWithNext { x, y -> y - x }                 // m/s^2
        val jerk = a.zipWithNext { x, y -> Math.abs(y - x) }.average()
        return Math.round(100.0 - 30.0 * jerk).toInt().coerceIn(0, 100)
    }
}

/** Times a 0-100 km/h run: armed at a standstill, running from the first movement, finished at 100 (crossing interpolated). */
class ZeroTo100(startArmed: Boolean = false) {
    enum class Phase { Waiting, Armed, Running }
    var phase = if (startArmed) Phase.Armed else Phase.Waiting; private set
    private var startMs = 0L; private var lastMs = 0L; private var lastKmh = 0.0

    /** Returns the run time in seconds when this sample completes a run. */
    fun accept(tsMs: Long, kmh: Double): Double? {
        if (!kmh.isFinite() || kmh < 0.0) return null                     // a damaged reading is not a speed
        // nor is one no car can reach from the last (a damaged byte listed "Run 1 · 0.3 s"); the same limit as Trip A
        if (impossible(tsMs, kmh)) return null
        // A run that has gone on longer than any car needs, or lost its readings for a while (adapter gone, clock stepped), is no
        // longer a 0-100: pulling out of the drive and joining the highway twenty minutes later was saved as "0-100 in 1,200 s".
        if (phase == Phase.Running && void(tsMs)) phase = Phase.Waiting
        var done: Double? = null
        when (phase) {
            Phase.Waiting -> if (kmh < 1.0) phase = Phase.Armed
            // a start that cannot be timed (readings were away, or the car is already past 100) waits for the next standstill
            Phase.Armed -> if (kmh >= 1.0) start(tsMs, kmh)
            Phase.Running -> when {
                kmh >= 100.0 -> {
                    val f = if (kmh > lastKmh) (100.0 - lastKmh) / (kmh - lastKmh) else 1.0
                    done = ((lastMs + (tsMs - lastMs) * f - startMs) / MS_PER_S).takeIf { it >= MIN_RUN_S }
                    phase = Phase.Waiting
                }
                kmh < 1.0 -> phase = Phase.Armed
            }
        }
        lastMs = tsMs; lastKmh = kmh
        return done
    }
    private fun impossible(tsMs: Long, kmh: Double) =
        lastMs > 0 && tsMs - lastMs in 1..MAX_GAP_MS && Math.abs(kmh - lastKmh) * MS_PER_S / (tsMs - lastMs) > MAX_KMH_PER_SEC

    private fun start(tsMs: Long, kmh: Double) {
        val fresh = lastMs <= 0 || tsMs - lastMs in 0..MAX_GAP_MS
        phase = if (fresh && kmh < 100.0) Phase.Running else Phase.Waiting
        startMs = if (lastMs > 0) lastMs else tsMs
    }

    private fun void(tsMs: Long) = tsMs - startMs > MAX_RUN_MS || tsMs - lastMs !in 0..MAX_GAP_MS

    fun elapsedSec(nowMs: Long): Double? = if (phase == Phase.Running && nowMs - startMs in 0..MAX_RUN_MS) (nowMs - startMs) / 1000.0 else null

    companion object {
        const val MAX_RUN_MS = 30_000L        // the slowest car on sale does 0-100 in about 20 s
        const val MAX_GAP_MS = 5_000L         // more than this between readings and the crossing cannot be timed
        const val MIN_RUN_S = 3.0             // no road car is quicker
        private const val MAX_KMH_PER_SEC = 60.0
        private const val MS_PER_S = 1000.0
    }
}

/** One finished 0-100 run: the [n]th since the app started, made on [day]. */
data class Run(val seconds: Double, val n: Int, val day: LocalDate) {
    /** "Run 5 · yesterday": the number it was given stays its own when older runs are let go; the days are the calendar's, not hours. */
    fun label(today: LocalDate): String {
        val ago = ChronoUnit.DAYS.between(day, today)
        val on = when { ago <= 0 -> "today"; ago == 1L -> "yesterday"; ago <= MANY_DAYS -> "$ago days ago"; else -> "earlier" }
        return "Run $n \u00B7 $on"
    }

    /** Past this the unit's clock was more likely wrong when it was made than right. */
    private companion object { const val MANY_DAYS = 60L }
}
