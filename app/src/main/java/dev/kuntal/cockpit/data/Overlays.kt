package dev.kuntal.cockpit.data

import kotlin.math.roundToInt

/*
 * System overlays: everything that can interrupt the screen (design: overlays.html). A small pure queue decides what is visible;
 * the host composable only draws it. Lower [priority] wins; priority 1 interrupts everything.
 *
 * Overlays live in [Lane]s, one per place on screen, and each lane shows its best overlay at the same time as the others: a volume
 * toast at the top does not wait for a fuel banner at the bottom. Safety banners (a door open while moving, coolant still high after
 * the driver acknowledged it) have their own lane, so an incoming call can never hide them.
 */

/** Where an overlay is drawn, in drawing order (later lanes cover earlier ones: a modal card covers a notice). */
enum class Lane { Bottom, Hint, Toast, Notice, Card, Safety }

sealed class Overlay(val priority: Int, val ttlMs: Long?, val kind: String) {
    data class Volume(val level: Int, val max: Int, val muted: Boolean = false) : Overlay(5, 1_500, "volume")
    data class ClimateChange(val setC: Double) : Overlay(5, 2_000, "climate")
    data class DoorMoving(val door: String, val kmh: Int) : Overlay(1, null, "door")
    data class CoolantHigh(val tempC: Int) : Overlay(1, null, "coolant")
    /** What stays after the driver acknowledges [CoolantHigh]: a banner, until the temperature is back under the clear limit. */
    data class CoolantReminder(val tempC: Int) : Overlay(1, null, "coolant")
    data class LowBattery(val volts: Double) : Overlay(2, 30_000, "battery")
    data class LowFuel(val pct: Int, val rangeKm: Int?) : Overlay(3, 8_000, "fuel")
    data class IncomingCall(val name: String, val initials: String) : Overlay(2, null, "call")
    data class ShiftUp(val gear: Int) : Overlay(4, 400, "shift")
    data object Reverse : Overlay(1, 1_500, "reverse")
    data class Notice(val text: String) : Overlay(6, 2_500, "notice")

    /** A modal overlay needs a tap to go away (coolant). */
    val modal: Boolean get() = this is CoolantHigh

    /** Safety banners: drawn in their own lane, never hidden behind another overlay, gone only when the cause is. */
    val safetyBanner: Boolean get() = this is DoorMoving || this is CoolantReminder

    val lane: Lane get() = when (this) {
        is Volume, is ClimateChange -> Lane.Toast
        is Notice -> Lane.Notice
        is LowBattery, is LowFuel -> Lane.Bottom
        is ShiftUp -> Lane.Hint
        is CoolantHigh, is IncomingCall, is Reverse -> Lane.Card
        is DoorMoving, is CoolantReminder -> Lane.Safety
    }
}

/**
 * What is on screen: in each lane, the best priority (then a modal card, then the newest) among those not expired. A new overlay of
 * the same kind replaces the old one. A timed overlay's clock runs only while it is on screen: a low-fuel banner pushed off by a
 * low-battery one waits its turn instead of running out unseen.
 */
class OverlayQueue {
    private val items = ArrayList<QueueEntry>()
    private val held = mutableSetOf<Lane>()
    private var seq = 0L

    fun show(o: Overlay, nowMs: Long) {
        items.settle(nowMs, held)
        items.removeAll { it.o.kind == o.kind }
        items.add(QueueEntry(o, seq++, o.ttlMs))
        items.settle(nowMs, held)
    }

    /** Fresher values for an overlay already up, keeping its clock (a drifting reading must not keep a banner up). False when none is. */
    fun update(o: Overlay, nowMs: Long): Boolean {
        items.settle(nowMs, held)
        val i = items.indexOfFirst { it.o.kind == o.kind }
        if (i < 0) return false
        val e = items[i]
        items[i] = QueueEntry(o, e.seq, e.left, e.until, (listOf(e.o) + e.was).take(UPDATES_KEPT))
        return true
    }

    /** Removes [kind]. With [nowMs], what comes on screen in its place starts its clock then (else at the next call that has a time). */
    fun clear(kind: String, nowMs: Long? = null, only: (Overlay) -> Boolean = { true }) {
        nowMs?.let { items.settle(it, held) }
        items.removeAll { it.o.kind == kind && only(it.o) }
        nowMs?.let { items.settle(it, held) }
    }

    /**
     * The driver tapped a button on [target]'s card: act on that card only, whatever else arrived in the same frame (a Decline on a
     * call that has already gone never declines the next call). An acknowledged
     * coolant warning turns into its reminder banner instead of disappearing; a safety banner never goes by a tap.
     */
    fun dismiss(target: Overlay, nowMs: Long) {
        items.settle(nowMs, held)
        // the card itself, as drawn (or as it was a moment ago, if a fresh reading updated it since): never another card of its kind
        val e = items.firstOrNull { !it.o.safetyBanner && (it.o == target || target in it.was) } ?: return
        // a fuel or battery banner lies over Home's shortcut row: a tap in its first moments is a finger on its way to a shortcut,
        // not a dismiss (it is swallowed, and the warning, raised once per episode, is not lost unread)
        if (e.o.lane == Lane.Bottom && e.onScreenFor(nowMs) < BANNER_READ_MS) return
        val o = e.o
        if (o is Overlay.CoolantHigh) show(Overlay.CoolantReminder(o.tempC), nowMs) else clear(o.kind, nowMs)
    }


    /** Everything on screen except the safety lane, one per lane, in drawing order. Also drops what has run out by [nowMs]. */
    fun shown(nowMs: Long): List<Overlay> { items.settle(nowMs, held); return items.winners(held).filterNot { it.o.safetyBanner }.map { it.o } }

    /** The most important overlay on screen (never a safety banner). */
    fun visible(nowMs: Long): Overlay? {
        items.settle(nowMs, held)
        return items.winners(held).filterNot { it.o.safetyBanner }.minWithOrNull(QueueEntry.ORDER)?.o
    }

    /** The safety banner to show in its own lane, if any (a door beats the coolant reminder: it is the one to act on now). */
    fun banner(nowMs: Long): Overlay? {
        items.settle(nowMs, held)
        return items.map { it.o }.filter { it.safetyBanner }.minByOrNull { if (it is Overlay.DoorMoving) 0 else 1 }
    }

    /** Nothing queued, on screen or waiting (of [kind], when given). */
    fun isEmpty(kind: String? = null) = items.none { kind == null || it.o.kind == kind }

    /**
     * Holds a whole lane off screen (the quick panel covers the toast lane while it is open): its overlays wait, and their clocks
     * with them, instead of running out unseen.
     */
    fun hold(lane: Lane, on: Boolean, nowMs: Long) {
        items.settle(nowMs, held)
        if (on) held += lane else held -= lane
        items.settle(nowMs, held)
    }
    /** When the next overlay on screen runs out (one waiting behind another has no deadline yet). */
    fun nextExpiry(): Long? = items.mapNotNull { it.until }.minOrNull()
}

/** The coolant card's OK when the caller cannot say which card: acknowledges a coolant warning and never touches anything else. */
fun OverlayQueue.dismiss(nowMs: Long) { shown(nowMs).firstOrNull { it is Overlay.CoolantHigh }?.let { dismiss(it, nowMs) } }

/** One queued overlay: [left] is its remaining time while it waits off screen, [until] its deadline while it is on screen. */
/** [was] holds the last few values an [OverlayQueue.update] replaced: a tap on the card as drawn a moment ago still finds it. */
private class QueueEntry(val o: Overlay, val seq: Long, var left: Long?, var until: Long? = null, val was: List<Overlay> = emptyList()) {
    /** How long it has been on screen so far (a timed overlay; an untimed one counts as long seen). */
    fun onScreenFor(nowMs: Long): Long {
        val ttl = o.ttlMs ?: return Long.MAX_VALUE
        return ttl - (until?.let { it - nowMs } ?: left ?: ttl)
    }

    companion object {
        val ORDER = compareBy<QueueEntry> { it.o.priority }.thenBy { if (it.o.modal) 0 else 1 }.thenByDescending { it.seq }
    }
}

/** A banner must have been on screen this long before a tap can put it away. */
private const val BANNER_READ_MS = 1_500L

private const val UPDATES_KEPT = 3

private fun List<QueueEntry>.winners(held: Set<Lane>): List<QueueEntry> =
    Lane.entries.filterNot { it in held }.mapNotNull { l -> filter { it.o.lane == l }.minWithOrNull(QueueEntry.ORDER) }

/** A winner coming on screen at [at] starts its clock; one pushed off keeps what it had left. */
private fun QueueEntry.arm(onScreen: Boolean, at: Long) {
    val l = left; val u = until
    if (onScreen && u == null && l != null) until = at + l
    if (!onScreen && u != null) { left = u - at; until = null }
}

/**
 * Runs the clocks up to [nowMs], one expiry at a time, so what an expiry uncovers starts its own clock at that moment. A clock that
 * would overflow (a time near Long.MAX) gives a deadline in the past: the overlay goes at once instead of staying for good.
 */
private fun MutableList<QueueEntry>.settle(nowMs: Long, held: Set<Lane>) {
    var at = nowMs
    while (true) {
        val w = winners(held)
        forEach { it.arm(it in w, at) }
        val next = w.mapNotNull { it.until }.minOrNull()
        if (next == null || next > nowMs) return
        removeAll { e -> e.until.let { it != null && it <= next } }
        at = next
    }
}

/** When overlays fire: pure comparisons of the previous and the new reading, so the thresholds are testable. */
object OverlayRules {
    const val COOLANT_HIGH_C = 105
    const val COOLANT_CLEAR_C = 100
    /**
     * The second step: stop and switch off. Cleared under [COOLANT_STOP_CLEAR_C]. To be checked against a recorded drive in hot
     * traffic (night review C5).
     */
    const val COOLANT_STOP_C = 115
    const val COOLANT_STOP_CLEAR_C = 108
    /** An acknowledged coolant warning goes after this long without a reading: the engine was switched off, as it said to. */
    const val COOLANT_UNKNOWN_MS = 10 * 60_000L

    /** What the engine-hot card and banner say, the same as Meg (CarAlerts): ease off at the first step, stop at the second. */
    fun coolantAdvice(tempC: Int): String =
        if (tempC >= COOLANT_STOP_C) "Stop now. Switch the engine off." else "Turn the AC off, ease off, and stop when it's safe."

    /** The banner pulses, like the door's, at the second step. */
    fun coolantUrgent(tempC: Int): Boolean = tempC >= COOLANT_STOP_C
    const val BATTERY_LOW_V = 11.8
    const val FUEL_LOW_PCT = 12
    const val MOVING_KMH = 5
    /** Low battery clears only once the voltage is back over this (charging, or a fresh battery), so it is raised once per episode. */
    const val BATTERY_CLEAR_V = 12.2
    /** After a low-fuel warning, the next one needs a refill over this first: a gauge sloshing around 12 % warns once. */
    const val FUEL_REARM_PCT = 15
    /** A door banner never shows more than this: a garbage frame (1e12, infinity) must not overflow into a negative speed. */
    const val MAX_SHOWN_KMH = 300.0
    const val ENGINE_RUNNING_RPM = 400.0

    /** Hysteresis: raised at 105, cleared only once back under 100, so it cannot flicker. No reading (a link blip) keeps the state. */
    fun coolantHigh(now: Double?, active: Boolean): Boolean = when {
        now == null -> active
        active -> now > COOLANT_CLEAR_C
        else -> now >= COOLANT_HIGH_C
    }
    fun doorMoving(open: Set<Door>, kmh: Double?): Overlay.DoorMoving? =
        if (open.isNotEmpty() && kmh != null && kmh > MOVING_KMH) Overlay.DoorMoving(open.first().label, kmh.coerceAtMost(MAX_SHOWN_KMH).roundToInt()) else null
    fun lowBattery(volts: Double?, rpm: Double?): Boolean = volts != null && volts < BATTERY_LOW_V && (rpm ?: 0.0) < ENGINE_RUNNING_RPM
    /** [lowBattery] with hysteresis: once raised, it holds until the voltage is back over [BATTERY_CLEAR_V]. No reading keeps the state. */
    fun lowBatteryHeld(volts: Double?, rpm: Double?, active: Boolean): Boolean = when {
        volts == null || !volts.isFinite() -> active
        active -> volts < BATTERY_CLEAR_V
        else -> lowBattery(volts, rpm)
    }
    /** Fires when fuel falls through the limit (not every sample). An unreadable previous sample counts as none. */
    fun lowFuel(prevPct: Double?, nowPct: Double?): Boolean =
        nowPct != null && nowPct < FUEL_LOW_PCT && (prevPct == null || !prevPct.isFinite() || prevPct >= FUEL_LOW_PCT)
    fun shiftUp(rpm: Double?, shiftRpm: Int, gear: Int?): Overlay.ShiftUp? = if (rpm != null && rpm >= shiftRpm && gear != null && gear in 1..5) Overlay.ShiftUp(gear + 1) else null
}


/** Low fuel warns once, then again only after a refill over [OverlayRules.FUEL_REARM_PCT]. Unreadable samples change nothing. */
class FuelLatch(armed: Boolean = true) {
    var armed = armed
        private set
    fun step(pct: Double?): Boolean {
        val f = pct?.takeIf { it.isFinite() } ?: return false
        if (armed && OverlayRules.lowFuel(null, f)) { armed = false; return true }
        if (f >= OverlayRules.FUEL_REARM_PCT) armed = true
        return false
    }
}

/**
 * The rules above applied to the live readings, with the memory each one needs: raised once per episode, and a missing or unreadable
 * reading (an OBD link blip, a source switch) changes nothing, so an acknowledged coolant warning stays acknowledged.
 */
class OverlayWatch(private val queue: OverlayQueue, saved: List<Boolean>? = null) {
    private var coolantOn = saved?.getOrNull(0) ?: false
    /** Only for after a restore: whether the coolant warning had been acknowledged (the queue, rebuilt empty, no longer knows). */
    private val coolantAcked = saved?.getOrNull(1) ?: false
    private var batteryOn = saved?.getOrNull(2) ?: false
    private val fuel = FuelLatch(saved?.getOrNull(3) ?: true)

    /**
     * The memory to keep across an activity rebuild or a process death (a Bundle holds it): an acknowledged coolant warning comes
     * back as its reminder, not as a second full-screen card, and low battery and fuel are not raised again in the same episode.
     */
    fun saved(nowMs: Long): List<Boolean> = listOf(coolantOn, queue.banner(nowMs) is Overlay.CoolantReminder, batteryOn, fuel.armed)

    fun coolant(c: Double?, nowMs: Long) {
        val t = c?.takeIf { it.isFinite() } ?: return
        val on = OverlayRules.coolantHigh(t, coolantOn)
        val deg = t.roundToInt()
        when {
            on && !coolantOn -> queue.show(Overlay.CoolantHigh(deg), nowMs)                     // once per episode
            on -> if (!queue.update(fresh(queue.banner(nowMs), deg), nowMs)) queue.show(restoredCoolant(deg), nowMs)
            coolantOn -> queue.clear("coolant", nowMs)
        }
        coolantOn = on
    }

    /**
     * No reading for [OverlayRules.COOLANT_UNKNOWN_MS]: the reminder goes (it stayed for good, over every screen, with a temperature
     * from before the engine went off). A card nobody has tapped yet stays. Still hot when the readings come back, it is a new warning.
     */
    fun coolantUnknown(nowMs: Long) {
        queue.clear("coolant", nowMs) { it.safetyBanner }
        if (queue.isEmpty("coolant")) coolantOn = false
    }

    /** Still high after a restore, with the queue rebuilt empty: the card again, or its reminder if the driver had acknowledged it. */
    private fun restoredCoolant(deg: Int): Overlay = if (coolantAcked) Overlay.CoolantReminder(deg) else Overlay.CoolantHigh(deg)
    // keep the shown temperature live
    private fun fresh(banner: Overlay?, deg: Int): Overlay = if (banner is Overlay.CoolantReminder) Overlay.CoolantReminder(deg) else Overlay.CoolantHigh(deg)

    fun battery(volts: Double?, rpm: Double?, nowMs: Long) {
        val v = volts?.takeIf { it.isFinite() } ?: return
        val on = OverlayRules.lowBatteryHeld(v, rpm, batteryOn)
        when {
            on && !batteryOn -> queue.show(Overlay.LowBattery(v), nowMs)
            on -> queue.update(Overlay.LowBattery(v), nowMs)                    // the value stays live; its 30 s are not restarted
            batteryOn -> queue.clear("battery", nowMs)
        }
        batteryOn = on
    }

    /**
     * True when it put the warning up; every other reading changes nothing on screen. With the fuel log's mileage ([kmPerL]) the banner
     * says about how far is left, rounded to 5 km as Meg says it (the same range as Home and Cruise); without it, no figure.
     */
    fun fuel(pct: Double?, nowMs: Long, kmPerL: Double? = null): Boolean {
        if (!fuel.step(pct) || pct == null) return false
        val left = kmPerL?.takeIf { it.isFinite() && it > 0 }?.let { FuelEstimate.rangeKm(pct, LITRES_PER_100 / it) }
        queue.show(Overlay.LowFuel(pct.roundToInt(), left?.let { (it / ROUND_KM).roundToInt() * ROUND_KM }), nowMs)
        return true
    }
}

private const val LITRES_PER_100 = 100.0
private const val ROUND_KM = 5
