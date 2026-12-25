package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DriveFacts
import dev.kuntal.cockpit.voice.core.DriveHabit
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What the recorder counted on one trip: hard stops and hard starts (a change of speed of more than [DriveScore.BRAKE_KMH_S] or
 * [DriveScore.START_KMH_S] km/h in a second), seconds standing with the engine running, and seconds above [DriveScore.FAST_KMH].
 * [rpm]: the engine speed was read on the trip. Without it (Cockpit Lite: GPS only) a standstill may be with the engine off, so
 * idling was not measured and costs nothing.
 */
data class DriveHabits(val hardBrakes: Int = 0, val hardStarts: Int = 0, val idleSec: Int = 0, val fastSec: Int = 0, val rpm: Boolean = true) {
    // a trip with the engine read is written as before; one without it carries a fifth field
    fun encode(): String = "$hardBrakes,$hardStarts,$idleSec,$fastSec" + if (rpm) "" else ",$NO_RPM"

    companion object {
        /** Null for a trip saved before scores existed ("-" or no field) or a damaged field. */
        fun decode(s: String?): DriveHabits? {
            val parts = s?.split(',') ?: return null
            val rpm = when {
                parts.size == FIELDS -> true
                parts.size == FIELDS + 1 && parts.last() == NO_RPM -> false
                else -> return null
            }
            val n = parts.take(FIELDS).map { it.toIntOrNull()?.takeIf { v -> v >= 0 } ?: return null }
            return DriveHabits(n[0], n[1], n[2], n.last(), rpm)
        }

        private const val FIELDS = 4
        private const val NO_RPM = "gps"
    }
}

/**
 * Points one habit cost, with how much of it there was: stops / starts, or minutes for idling and speed. [measured] false: the trip
 * had no reading for it (idling with no engine speed), so it cost nothing and is shown as not measured.
 */
data class DriveLoss(val habit: DriveHabit, val points: Int, val amount: Int, val measured: Boolean = true)

/**
 * A trip's score out of 100: everyone starts at 100 and loses points for hard stops and starts (per 10 km, so a long drive is not
 * punished for its length), for idling beyond a tenth of the trip, and for time above [FAST_KMH]. Each habit has a cap, so one bad
 * habit cannot take the whole score.
 */
data class DriveScore(val total: Int, val losses: List<DriveLoss>) {
    val grade: String get() = when {
        total >= SMOOTH -> "Smooth"; total >= GOOD -> "Good"; total >= FAIR -> "Fair"; else -> "Rough"
    }

    /** The habit that cost the most points, or null when nothing did. */
    val worst: DriveLoss? get() = losses.filter { it.points > 0 }.maxByOrNull { it.points }

    fun loss(h: DriveHabit): DriveLoss = losses.first { it.habit == h }

    /** What the score is based on, for its card: every habit, or all but idling when the engine speed was not read. */
    val basis: String get() = if (loss(DriveHabit.Idling).measured) "Based on braking, pull-aways, idling and speed."
        else "Based on braking, pull-aways and speed. Idling needs the engine's data."

    /** One line of advice for [worst], or praise when nothing cost a point. */
    fun tip(u: SpeedUnit): String {
        val w = worst ?: return "Smooth drive. No points lost."
        val n = w.amount
        return when (w.habit) {
            DriveHabit.Braking -> "Brake a little earlier. $n hard ${plural(n, "stop")} cost ${w.points} points."
            DriveHabit.Starts -> "Pull away gently. $n hard ${plural(n, "start")} cost ${w.points} points."
            DriveHabit.Idling -> "Switch off when a stop looks long. $n min cost ${w.points} points."
            DriveHabit.Speed -> "Ease off above ${fastLabel(u)}. $n min cost ${w.points} points."
        }
    }

    companion object {
        const val BRAKE_KMH_S = 12.5            // about 3.5 m/s²: a stop the passengers feel
        const val START_KMH_S = 11.0            // about 3 m/s²
        const val FAST_KMH = 120.0              // India's highest limit, on expressways

        private const val SMOOTH = 90
        private const val GOOD = 75
        private const val FAIR = 60
        private const val FULL = 100
        private const val PER_KM = 10.0
        private const val MIN_KM = 5.0          // a 1 km trip with one hard stop is not ten hard stops per 10 km
        private const val BRAKE_POINTS = 6.0
        private const val BRAKE_CAP = 35
        private const val START_POINTS = 4.0
        private const val START_CAP = 25
        private const val IDLE_FREE = 0.10      // traffic lights: the first tenth of a trip standing costs nothing
        private const val SHARE_POINTS = 100.0  // a point per percent
        private const val IDLE_CAP = 20
        private const val SPEED_CAP = 20
        private const val SEC_PER_MIN = 60.0

        /** "120 km/h" or "75 mph": the speed mark in the driver's unit. */
        fun fastLabel(u: SpeedUnit) = "${Fmt.speed(FAST_KMH, u)} ${Units.label(u)}"

        /** Null for a trip without counts (saved before scores, or demo data from an older build). */
        /** Under [MIN_SCORED_KM] no score: moving the car 300 m took the place of the real drive's (night C41). */
        fun of(t: TripRecord): DriveScore? = t.habits?.takeIf { scored(t) }?.let { of(it, t.distanceKm, t.durationSec) }

        /** Long enough to be scored. */
        fun scored(t: TripRecord): Boolean = t.distanceKm.isFinite() && t.distanceKm >= MIN_SCORED_KM

        /** The scores of [trips], each weighed by its distance: a 3 km errand weighs a twentieth of a 60 km drive; null with none. */
        fun average(trips: List<TripRecord>): Int? {
            val scored = trips.mapNotNull { t -> of(t)?.let { it.total to t.distanceKm } }
            val km = scored.sumOf { it.second }
            return if (scored.isEmpty() || km <= 0) null else (scored.sumOf { it.first * it.second } / km).roundToInt()
        }

        const val MIN_SCORED_KM = 2.0

        fun of(h: DriveHabits, km: Double, durationSec: Int): DriveScore {
            val per10 = PER_KM / max(km.takeIf { it.isFinite() } ?: 0.0, MIN_KM)
            val dur = max(durationSec, 1)
            val idleShare = min(h.idleSec, dur).toDouble() / dur
            val moving = max(dur - min(h.idleSec, dur), 1)
            val fastShare = min(h.fastSec, moving).toDouble() / moving
            val losses = listOf(
                DriveLoss(DriveHabit.Braking, min(BRAKE_CAP, (h.hardBrakes * per10 * BRAKE_POINTS).roundToInt()), h.hardBrakes),
                DriveLoss(DriveHabit.Starts, min(START_CAP, (h.hardStarts * per10 * START_POINTS).roundToInt()), h.hardStarts),
                if (h.rpm) DriveLoss(DriveHabit.Idling, min(IDLE_CAP, (max(0.0, idleShare - IDLE_FREE) * SHARE_POINTS).roundToInt()), minutes(h.idleSec))
                else DriveLoss(DriveHabit.Idling, 0, 0, measured = false),
                DriveLoss(DriveHabit.Speed, min(SPEED_CAP, (fastShare * SHARE_POINTS).roundToInt()), minutes(h.fastSec)),
            )
            return DriveScore((FULL - losses.sumOf { it.points }).coerceIn(0, FULL), losses)
        }

        /** The average score of the scored trips in the 7 days to [nowMs], with how many there were; null with none. */
        fun week(trips: List<TripRecord>, nowMs: Long, zone: ZoneId): Pair<Int, Int>? {
            val week = trips.filter { TripFmt.isWeek(it, nowMs, zone) }
            val n = week.count { of(it) != null }
            return average(week)?.let { it to n }
        }

        /** What Meg says about: the newest scored trip and the week. */
        fun facts(trips: List<TripRecord>, nowMs: Long, zone: ZoneId): DriveFacts? {
            val last = trips.firstNotNullOfOrNull { of(it) } ?: return null
            val week = week(trips, nowMs, zone)
            return DriveFacts(last.total, last.worst?.habit, last.worst?.amount ?: 0, week?.first, week?.second ?: 0)
        }

        // at least "1 min" once there is any: 25 s over the limit said "0 min cost 20 points"
        private fun minutes(sec: Int) = if (sec <= 0) 0 else max(1, (sec / SEC_PER_MIN).roundToInt())
        private fun plural(n: Int, word: String) = if (n == 1) word else word + "s"
    }
}

/**
 * Counts [DriveHabits] from live samples for the [TripRecorder]. The rate of change of speed is measured over at least a second
 * (samples arrive several times a second and are noisy), and a hard stop counts once until the braking eases off.
 */
class HabitCounter {
    private var refMs = -1L
    private var refKmh = 0.0
    private var braking = false
    private var starting = false
    private var brakes = 0
    private var starts = 0
    private var idleMs = 0L
    private var stopMs = 0L
    private var fastMs = 0L
    private var sawRpm = false

    fun reset() { refMs = -1L; braking = false; starting = false; brakes = 0; starts = 0; idleMs = 0L; stopMs = 0L; fastMs = 0L; sawRpm = false }

    /**
     * One sample at [tMs] going [kmh], [dtMs] after the last. The engine counts as off only when [rpm] reads 0 (start-stop or engine
     * off at a light): that is not idling. A stop's time counts as idling only once the car moves again, so the standstill that ends
     * the trip is not counted.
     */
    fun accept(tMs: Long, kmh: Double, dtMs: Long, rpm: Double?) {
        standing(kmh, dtMs, rpm)
        if (kmh > DriveScore.FAST_KMH) fastMs += dtMs
        if (refMs < 0 || tMs - refMs > GAP_MS) { refMs = tMs; refKmh = kmh; return }
        val span = tMs - refMs
        if (span < WINDOW_MS) return
        val rate = (kmh - refKmh) / (span / MS_PER_S)
        refMs = tMs; refKmh = kmh
        if (rate <= -DriveScore.BRAKE_KMH_S) {
            if (!braking) brakes++
            braking = true
        } else if (rate > -DriveScore.BRAKE_KMH_S / 2) {
            braking = false
        }
        if (rate >= DriveScore.START_KMH_S) {
            if (!starting) starts++
            starting = true
        } else if (rate < DriveScore.START_KMH_S / 2) {
            starting = false
        }
    }

    /** Time stood still with the engine on, counted once the car moves again; and whether the engine speed is read at all. */
    private fun standing(kmh: Double, dtMs: Long, rpm: Double?) {
        val engineOn = rpm == null || rpm > 0
        if (rpm != null) sawRpm = true
        // a stop counts in full once it was a long one: red lights and a jam's crawl cost nothing (night C24)
        if (kmh < TripRecorder.MOVE_KMH) {
            if (engineOn) stopMs += dtMs
            return
        }
        if (stopMs >= LONG_STOP_MS) idleMs += stopMs
        stopMs = 0L
    }

    /** The counts so far. With no rpm at all (Lite, the GPS alone) a standstill may have the engine off: no idling is claimed. */
    fun habits() = DriveHabits(brakes, starts, if (sawRpm) (idleMs / MS_PER_S).toInt() else 0, (fastMs / MS_PER_S).toInt(), rpm = sawRpm)

    private companion object {
        const val WINDOW_MS = 1_000L
        const val GAP_MS = 3_000L               // a gap in the samples: a jump across it is not braking
        /** A stop with the engine running this long counts as idling, all of it; a shorter one is traffic. */
        const val LONG_STOP_MS = 90_000L
        const val MS_PER_S = 1_000.0
    }
}
