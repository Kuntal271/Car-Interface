package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Meg speaks up first (docs/VOICE.md, "Proactive alerts"): the car's own readings, said once when something needs the driver.
 * The screen overlays (Overlays.kt) show the same conditions; these are the spoken half, with what to do about it. Pure: every
 * threshold, the once-per-episode rule and the order of a queue are JVM tests.
 */

/** Most urgent first: the order is the order they are said in when several wait. */
enum class AlertKind(val title: String) {
    /** The second step of the engine's heat (115 C): stop and switch off. First of all, no cooldown, not held for a turn. */
    EngineStop("Engine overheating"),
    EngineHot("Engine hot"),
    /** A real fault code that means stop the engine (overheating, oil pressure): beside the engine's heat, above all the rest. */
    FaultStop("Stop the engine"),
    NotCharging("Battery not charging"),
    FuelLow("Fuel low"),
    BatteryLow("Battery low"),
    NewFault("Fault code"),
    Service("Service due"),
}

/** One thing to say. [title] is the amber line on the Meg layer; [says] is spoken and captioned. */
data class CarAlert(val kind: AlertKind, val says: String) { val title: String get() = kind.title }

/** The fault codes Meg has already told the driver about, kept across restarts so a stored code is not announced every morning. */
interface SeenCodes {
    fun load(): Set<String>
    fun save(codes: Set<String>)
}

class MemorySeenCodes(private var codes: Set<String> = emptySet()) : SeenCodes {
    override fun load() = codes
    override fun save(codes: Set<String>) { this.codes = codes }
}

/**
 * Watches the readings and decides what to say. Each condition is an episode: it is announced when it starts, then not again until
 * it has cleared (hysteresis, so a reading on the edge cannot nag) and [COOLDOWN_MS] has passed. Battery conditions must hold for a
 * while first: the voltage dips for a moment when the starter turns or the fan kicks in.
 */
class CarAlerts(private val seen: SeenCodes = MemorySeenCodes()) {
    private val active = mutableSetOf<AlertKind>()
    private val lastSaid = mutableMapOf<AlertKind, Long>()
    private val since = mutableMapOf<AlertKind, Long>()           // when a held condition was first seen
    private var known: Set<String>? = null
    /** The units Settings shows (Settings > Units): the alerts say the engine's heat and the range in them, as the screens do. */
    @Volatile var temp: TempUnit = TempUnit.C
    @Volatile var dist: SpeedUnit = SpeedUnit.KMH

    /** New alerts for this sample. [kmPerL]: the owner's own mileage from the fuel log, for the range ("about 60 km left"). */
    fun check(s: VehicleSample?, nowMs: Long, kmPerL: Double? = null): List<CarAlert> {
        if (s == null) return emptyList()
        val running = (s.rpm.ok(0.0..MAX_RPM) ?: 0.0) >= ENGINE_RUNNING_RPM
        val volts = s.batteryV.ok(0.0..MAX_V)
        val mileage = kmPerL.ok(0.0..FuelStats.MAX_KM_PER_L)?.takeIf { it > 0 }
        val c = s.coolantC.ok(MIN_C..MAX_C)
        return listOfNotNull(
            stop(c, running, nowMs), hot(c, running, nowMs), notCharging(volts, running, nowMs), fuelLow(s.fuelPct.ok(0.0..PCT), mileage, nowMs),
            batteryLow(volts, running, nowMs),
        )
    }

    // A reading no car can give is unknown, not an alarm: Infinity degrees was said as "2147483647 degrees", -5 % as "-5 percent".
    private fun Double?.ok(range: ClosedFloatingPointRange<Double>) = this?.takeIf { it.isFinite() && it in range }

    // Neither with the engine off (under 400 rpm): a hot engine that is switched off is what the driver was told to do.
    private fun hot(c: Double?, running: Boolean, nowMs: Long) =
        episode(AlertKind.EngineHot, nowMs, raise = running && c != null && c >= HOT_C, clear = c != null && c < HOT_CLEAR_C) { AlertWords.hot(c ?: 0.0, temp) }

    /** The second step: its own episode (raised at 115, cleared under 108, so 114-116 says it once), no cooldown. */
    private fun stop(c: Double?, running: Boolean, nowMs: Long): CarAlert? {
        val kind = AlertKind.EngineStop
        if (kind in active) {
            if (c != null && c < STOP_CLEAR_C) active.remove(kind)
            return null
        }
        if (!running || c == null || c < STOP_C) return null
        active += kind
        // the first step is told with it: straight to 116 is one line, not "stop now" and then "running hot"
        if (AlertKind.EngineHot !in active) { active += AlertKind.EngineHot; lastSaid[AlertKind.EngineHot] = nowMs }
        return CarAlert(kind, AlertWords.stop(c, temp))
    }

    private fun notCharging(v: Double?, running: Boolean, nowMs: Long): CarAlert? {
        val low = held(AlertKind.NotCharging, running && v != null && v < NOT_CHARGING_V, nowMs)
        return episode(AlertKind.NotCharging, nowMs, raise = low, clear = !running || (v != null && v >= CHARGING_CLEAR_V)) {
            AlertWords.notCharging(v ?: 0.0)
        }
    }

    private fun fuelLow(f: Double?, kmPerL: Double?, nowMs: Long) =
        episode(AlertKind.FuelLow, nowMs, raise = f != null && f < FUEL_LOW_PCT, clear = f != null && f >= FUEL_CLEAR_PCT) {
            AlertWords.fuel(f ?: 0.0, kmPerL, dist)
        }

    private fun batteryLow(v: Double?, running: Boolean, nowMs: Long): CarAlert? {
        val low = held(AlertKind.BatteryLow, !running && v != null && v < OverlayRules.BATTERY_LOW_V, nowMs)
        return episode(AlertKind.BatteryLow, nowMs, raise = low, clear = running || (v != null && v >= BATTERY_CLEAR_V)) {
            AlertWords.battery(v ?: 0.0)
        }
    }

    /**
     * Codes the driver has not heard about yet, as one alert. Null [codes] (not read) changes nothing; a code that has gone away is
     * forgotten, so it is announced again if it comes back. [prefix] is "" for the car's own codes or [DEMO_PREFIX] for invented ones.
     */
    fun faults(codes: List<Dtc>?, prefix: String = ""): CarAlert? {
        if (codes == null) return null
        val before = known ?: seen.load().also { known = it }
        val now = codes.map { prefix + it.code }.toSet()
        val fresh = codes.filter { prefix + it.code !in before }
        val mine = { c: String -> if (prefix.isEmpty()) !c.startsWith(DEMO_PREFIX) else c.startsWith(prefix) }
        val keep = before.filterNot(mine).toSet() + now
        if (keep != before) { known = keep; seen.save(keep) }
        if (fresh.isEmpty()) return null
        // the most urgent one is named, whatever order the car gave them in: P1299 behind P0456 was never said
        val first = DtcText.byUrgency(fresh).first()
        val what = "${first.code}: ${lowerFirst(first.title)}"
        if (prefix.isEmpty() && DtcText.urgency(first.code, first.status) == DtcUrgency.StopNow) {
            return CarAlert(AlertKind.FaultStop, "Stop when it's safe and switch the engine off. Fault code $what.")
        }
        val says = if (fresh.size == 1) "The engine computer has a new fault code, $what. Details are on the Diagnostics screen."
        else "The engine computer has ${fresh.size} new fault codes. The most urgent is $what. Details are on the Diagnostics screen."
        return CarAlert(AlertKind.NewFault, says)
    }

    private inline fun episode(kind: AlertKind, nowMs: Long, raise: Boolean, clear: Boolean, says: () -> String): CarAlert? {
        if (kind in active) {
            if (clear) active.remove(kind)
            return null
        }
        if (!raise) return null
        // Inside the cooldown the episode is not taken as told: it was marked active and so never said, however long it lasted.
        val last = lastSaid[kind]
        if (last != null && nowMs - last in 0 until COOLDOWN_MS) return null
        active += kind
        lastSaid[kind] = nowMs
        return CarAlert(kind, says())
    }

    /** [cond] has held for [HOLD_MS]: a dip while the starter turns or the fan kicks in is not a battery fault. */
    private fun held(kind: AlertKind, cond: Boolean, nowMs: Long): Boolean {
        if (!cond) {
            since.remove(kind)
            return false
        }
        return nowMs - since.getOrPut(kind) { nowMs } >= HOLD_MS
    }

    companion object {
        const val HOT_C = OverlayRules.COOLANT_HIGH_C.toDouble()
        const val HOT_CLEAR_C = OverlayRules.COOLANT_CLEAR_C.toDouble()
        const val STOP_C = OverlayRules.COOLANT_STOP_C.toDouble()
        const val STOP_CLEAR_C = OverlayRules.COOLANT_STOP_CLEAR_C.toDouble()
        const val NOT_CHARGING_V = 12.6       // a running alternator holds 13.5-14.7 V; under 12.6 the battery is feeding the car
        const val CHARGING_CLEAR_V = 13.2
        const val BATTERY_CLEAR_V = 12.2
        const val FUEL_LOW_PCT = OverlayRules.FUEL_LOW_PCT.toDouble()
        const val FUEL_CLEAR_PCT = 15.0       // a refill, not a slosh
        const val ENGINE_RUNNING_RPM = 400.0
        const val HOLD_MS = 30_000L
        const val COOLDOWN_MS = 15 * 60_000L
        const val DEMO_PREFIX = "demo:"

        /** An alert about a made-up code, said as one: "In the demo data, the engine computer has ...". */
        fun demoSaid(says: String): String = "In the demo data, " + lowerFirst(says)
        const val LITRES_PER_100 = 100.0
        const val MAX_RPM = 12_000.0
        const val MAX_V = 32.0
        const val MIN_C = -40.0
        const val MAX_C = 215.0
        const val PCT = 100.0

        /** "Misfire detected" -> "misfire detected", but "MAP sensor" and "O2 sensor" keep their capitals ("mAP sensor"). */
        private fun lowerFirst(t: String) = if (t.length > 1 && !t[1].isLowerCase()) t else t.replaceFirstChar { it.lowercase(Locale.US) }
    }
}

/** What each alert says: one wording, used when it is raised and again when it is said after a wait (with the reading then). */
object AlertWords {
    private const val ROUND_KM = 5

    fun hot(c: Double, u: TempUnit) = "The engine is running hot, ${deg(c, u)} degrees. Turn the AC off, ease off, and stop when it's safe."
    fun stop(c: Double, u: TempUnit) =
        "The engine is at ${deg(c, u)} degrees. Stop now and switch the engine off. Don't open the coolant cap until it's cold."
    fun notCharging(v: Double) = "The battery isn't charging: ${volts(v)} volts with the engine running. Get the alternator checked soon."
    fun battery(v: Double) = "The battery is low, ${volts(v)} volts. Start the engine soon, or it may not crank next time."
    fun fuel(f: Double, kmPerL: Double?, dist: SpeedUnit): String {
        val unit = if (dist == SpeedUnit.MPH) "miles" else "km"
        val left = kmPerL?.let { FuelEstimate.rangeKm(f, CarAlerts.LITRES_PER_100 / it) }
            ?.let { " About ${roundTo5(Units.distance(it, dist))} $unit left." }.orEmpty()
        return "Fuel is low, ${f.roundToInt()} percent.$left Say \"find a petrol pump\" when you're ready."
    }

    /** [a]'s words again from [s], the reading now: what waited is said with today's figure. Codes and service as they were. */
    fun again(a: CarAlert, s: VehicleSample?, kmPerL: Double?, temp: TempUnit, dist: SpeedUnit): CarAlert {
        if (s == null) return a
        val c = AlertHolds.coolant(s)
        val v = AlertHolds.volts(s)
        val says = when (a.kind) {
            AlertKind.EngineStop -> c?.let { stop(it, temp) }
            AlertKind.EngineHot -> c?.let { hot(it, temp) }
            AlertKind.NotCharging -> v?.let(::notCharging)
            AlertKind.FuelLow -> AlertHolds.fuel(s)?.let { fuel(it, kmPerL?.takeIf { k -> k > 0 && k <= FuelStats.MAX_KM_PER_L }, dist) }
            AlertKind.BatteryLow -> v?.let(::battery)
            AlertKind.FaultStop, AlertKind.NewFault, AlertKind.Service -> null
        }
        return says?.let { CarAlert(a.kind, it) } ?: a
    }

    private fun deg(c: Double, u: TempUnit) = Units.temp(c, u).roundToInt()
    private fun volts(v: Double) = String.format(Locale.US, "%.1f", v)
    private fun roundTo5(km: Double) = (km / ROUND_KM).roundToInt() * ROUND_KM
}

/**
 * Whether an alert said a while ago still holds: a line that waited through a call is dropped once it no longer does ("running
 * hot" about an engine that has cooled, "fuel is low" after a refill). Codes and service hold.
 */
object AlertHolds {
    fun holds(kind: AlertKind, s: VehicleSample?): Boolean {
        if (s == null) return true
        val hot = { at: Double -> running(s) && (coolant(s) ?: 0.0) >= at }
        return when (kind) {
            AlertKind.EngineStop -> hot(CarAlerts.STOP_CLEAR_C)
            AlertKind.EngineHot -> hot(CarAlerts.HOT_CLEAR_C)
            AlertKind.NotCharging -> running(s) && below(volts(s), CarAlerts.CHARGING_CLEAR_V)
            AlertKind.FuelLow -> below(fuel(s) ?: 0.0, CarAlerts.FUEL_CLEAR_PCT)
            AlertKind.BatteryLow -> !running(s) && below(volts(s), CarAlerts.BATTERY_CLEAR_V)
            AlertKind.FaultStop, AlertKind.NewFault, AlertKind.Service -> true
        }
    }

    fun running(s: VehicleSample) = (ok(s.rpm, 0.0, CarAlerts.MAX_RPM) ?: 0.0) >= CarAlerts.ENGINE_RUNNING_RPM
    fun coolant(s: VehicleSample) = ok(s.coolantC, CarAlerts.MIN_C, CarAlerts.MAX_C)
    fun volts(s: VehicleSample) = ok(s.batteryV, 0.0, CarAlerts.MAX_V)
    fun fuel(s: VehicleSample) = ok(s.fuelPct, 0.0, CarAlerts.PCT)
    private fun below(v: Double?, limit: Double) = v != null && v < limit
    private fun ok(v: Double?, lo: Double, hi: Double) = v?.takeIf { it.isFinite() && it in lo..hi }
}

/**
 * What waits to be said: the most urgent first, at most one per kind (a newer one replaces it), and nothing older than [MAX_AGE_MS]:
 * a warning that waited through a long call may no longer be true.
 */
class AlertQueue {
    private val items = ArrayList<Pair<CarAlert, Long>>()

    fun add(a: CarAlert, nowMs: Long) { items.removeAll { it.first.kind == a.kind }; items.add(a to nowMs) }

    fun next(nowMs: Long): CarAlert? {
        items.removeAll { nowMs - it.second > MAX_AGE_MS }
        val best = items.minByOrNull { it.first.kind.ordinal } ?: return null
        items.remove(best)
        last = best
        return best.first
    }

    /** The one [next] would give, left in the queue. */
    fun peek(nowMs: Long): CarAlert? {
        items.removeAll { nowMs - it.second > MAX_AGE_MS }
        return items.minByOrNull { it.first.kind.ordinal }?.first
    }

    /** Takes out what [keep] says no longer holds. */
    fun retain(keep: (CarAlert) -> Boolean) { items.removeAll { !keep(it.first) } }

    private var last: Pair<CarAlert, Long>? = null

    /** The alert given last was cut off: it waits again, as old as it is, unless a newer one of its kind does. */
    fun putBack() {
        val l = last ?: return
        last = null
        if (items.none { it.first.kind == l.first.kind }) items.add(l)
    }

    fun isEmpty() = items.isEmpty()
    fun clear() = items.clear()

    companion object { const val MAX_AGE_MS = 10 * 60_000L }
}
