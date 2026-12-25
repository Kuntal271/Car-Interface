package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.Lang
import kotlin.math.abs
import kotlin.math.max

/** A reminder to say now: over the chosen speed, or time for a break. */
sealed interface DriveReminder {
    val says: String
    data class Speed(val limitKmh: Int, override val says: String) : DriveReminder
    data class Break(val hours: Int, override val says: String) : DriveReminder
}

/**
 * Backlog 7: "You're over 100" once the car has been above the chosen limit for [OVER_MS], and "Two hours of driving. A chai stop
 * would do you good." after that long at the wheel. Pure, on a clock given in (elapsed milliseconds, never the wall clock: midnight
 * and a clock set mid-drive change nothing). Fed once a second by CarWatch, with the speed of a real source only: the simulator's
 * drive never reminds anyone ([tick]'s kmh is null for it, as for a tunnel or a lost adapter).
 *
 * - One reminder per episode. Another only once the car has been [UNDER_KMH] under the limit and [AGAIN_MS] have gone by.
 * - A single spike says nothing: [OVER_MS] above it without a reading under it, and a jump no car makes is not a reading at all.
 * - A tunnel (no reading) neither ends an episode nor starts one, and its time counts as driving unless it lasts [REST_MS].
 * - Driving time starts again after a stop of [REST_MS]; the break is said once per [Settings.breakReminderH] hours of it.
 * - [quiet] (a turn, a call, Meg talking, a spoken direction): it waits, and is said once it is quiet if it is still true.
 */
class DriveReminders {
    /** The language they are said in, as the car alerts' ([CarAlerts.lang]). */
    var lang: Lang = Lang.En
    private var lastAt = Long.MIN_VALUE
    private var lastKmh: Double? = null
    private var lastRaw: Double? = null
    // speed
    private var overSince: Long? = null
    private var saidAt: Long? = null
    private var wentUnder = true
    private var limitWas = DrivingChoices.OFF      // the limit the three above belong to: a new one starts afresh (night round S50)
    // break
    private var driveFrom: Long? = null
    private var movedAt = Long.MIN_VALUE
    private var breakSaidAt = 0L          // the driving time (ms) at which the break line was last said; 0: not this drive
    private var saidBefore = 0L           // ... and the time before that, should this one be cut off
    private var carried = 0L
    private var carriedSaidAt = 0L
    private var resumed = false           // a drive carried over a restart, and the car has not yet moved a minute since
    private var movedSinceResume = 0L

    /**
     * A drive that ran before Cockpit restarted (the trip checkpoint): its time at the wheel counts, and a break line already said
     * at [breakSaidAtMs] of it is not said again (a short petrol stop with the ignition off). Before the first [tick].
     */
    fun resume(drivenMs: Long, breakSaidAtMs: Long = 0L) {
        if (driveFrom != null || drivenMs <= 0) return
        carried = drivenMs; carriedSaidAt = breakSaidAtMs.coerceIn(0L, drivenMs); resumed = true
    }

    /** The driving time (ms) at which the break line was last said in this drive, for the trip checkpoint; 0 when it was not. */
    val breakSaidAtMs: Long get() = breakSaidAt

    /** A call cut the break line off before its end: it is due again as soon as it is quiet, not two hours later. */
    fun breakCutOff() { breakSaidAt = saidBefore }

    /**
     * One reading at [nowMs]: [kmh] from a real source (null: none now), the limit in km/h ([DrivingChoices.OFF] for none), the break
     * in hours (0 for none). Returns what to say now, or null.
     */
    fun tick(nowMs: Long, kmh: Double?, limitKmh: Int, breakH: Int, quiet: Boolean, unit: SpeedUnit): DriveReminder? {
        val dt = if (lastAt == Long.MIN_VALUE) 0L else nowMs - lastAt
        lastAt = nowMs
        // an impossible jump is dropped, unless the next reading agrees with it (the speed really is that now)
        val v = kmh?.takeIf { it.isFinite() && it >= 0 && it <= MAX_KMH && (plausible(it, dt) || agrees(it)) }
        if (kmh != null) { lastKmh = v ?: lastKmh; lastRaw = kmh }
        if (dt < 0 || dt > REST_MS) { overSince = null; driveFrom = null }       // the clock went back, or a long gap: a new start
        drove(nowMs, v)
        val speed = speed(nowMs, v, limitKmh, quiet, unit)
        return speed ?: rest(nowMs, breakH, quiet)
    }

    private fun plausible(v: Double, dt: Long): Boolean {
        val before = lastKmh ?: return true
        if (dt <= 0 || dt > GAP_MS) return true
        return abs(v - before) / (dt / MS_PER_S) <= MAX_KMH_PER_S
    }

    private fun agrees(v: Double) = lastRaw?.let { abs(v - it) <= AGREE_KMH } == true

    private fun speed(nowMs: Long, v: Double?, limit: Int, quiet: Boolean, unit: SpeedUnit): DriveReminder? {
        if (limit != limitWas) { limitWas = limit; overSince = null; saidAt = null; wentUnder = true }
        if (limit == DrivingChoices.OFF) { overSince = null; return null }
        if (v != null) {
            if (v <= limit - UNDER_KMH) wentUnder = true
            overSince = if (v > limit) overSince ?: nowMs else null
        }
        // said on a reading only: 3 s over and then a tunnel does not finish the 5 s in the dark
        val since = overSince?.takeIf { v != null } ?: return null
        val again = saidAt?.let { wentUnder && nowMs - it >= AGAIN_MS } ?: true
        if (nowMs - since < OVER_MS || !again || quiet) return null
        saidAt = nowMs; wentUnder = false
        return DriveReminder.Speed(limit, DriveWords.over(DrivingChoices.speedLabel(limit, unit), lang))
    }

    private fun drove(nowMs: Long, v: Double?) {
        val moving = v != null && v >= TripRecorder.MOVE_KMH
        val resting = movedAt != Long.MIN_VALUE && nowMs - movedAt >= REST_MS
        if (moving && (driveFrom == null || resting)) {
            val fresh = driveFrom == null && carried > 0
            driveFrom = nowMs - (if (fresh) carried else 0L)
            breakSaidAt = if (fresh) carriedSaidAt else 0L
            if (!fresh) resumed = false
            carried = 0L; carriedSaidAt = 0L
        }
        // no reading (a tunnel, or the ignition off with the adapter) does not move the car: under REST_MS it ends nothing
        if (moving) {
            if (nowMs - movedAt in 1..GAP_MS) movedSinceResume += nowMs - movedAt          // moving on from the last reading
            movedAt = nowMs
        }
        if (resting && !moving) { driveFrom = null; breakSaidAt = 0L; resumed = false }
    }

    private fun rest(nowMs: Long, breakH: Int, quiet: Boolean): DriveReminder? {
        val from = driveFrom ?: return null
        // after a restart, not the greeting: the car moves a minute first
        if (resumed && movedSinceResume < RESUME_MOVE_MS) return null
        resumed = false
        val every = breakH * HOUR_MS
        val driven = nowMs - from
        val due = if (breakH <= 0 || quiet) 0L else driven / every
        if (due == 0L || due <= breakSaidAt / every) return null
        saidBefore = breakSaidAt
        breakSaidAt = driven
        val h = max(1L, due * breakH).toInt()
        return DriveReminder.Break(h, DriveWords.rest(h, lang))
    }

    companion object {
        /**
         * Google Maps' distance to its next turn ("200 m", "0.1 km", "500 ft", "0.1 mi") is close enough that the turn is under way.
         * Null or unread: not near.
         */
        /** [metres] to the next turn is close enough that the turn is under way. */
        fun nearTurnM(metres: Double): Boolean = metres.isFinite() && metres <= TURN_NEAR_M

        fun nearTurn(distance: String?): Boolean {
            val m = distance?.let { DISTANCE.find(it.lowercase()) } ?: return false
            val t = m.groupValues[1]
            val n = (if (THOUSANDS.matches(t)) t.replace(",", "") else t.replace(',', '.')).toDoubleOrNull() ?: return false
            return nearTurnM(n * (UNIT_M[m.groupValues[2]] ?: 1.0))
        }
        private val DISTANCE = Regex("(\\d+(?:[.,]\\d+)*)\\s*(km|mi|ft|m)\\b")
        const val TURN_NEAR_M = 150.0
        private val THOUSANDS = Regex("\\d{1,3}(?:,\\d{3})+")           // "2,000 ft", not 2.0
        private val UNIT_M = mapOf("km" to 1_000.0, "mi" to 1_609.344, "ft" to 0.3048, "m" to 1.0)
        const val RESUME_MOVE_MS = 60_000L
        const val OVER_MS = 5_000L
        const val UNDER_KMH = 5
        const val AGAIN_MS = 5 * 60_000L
        const val REST_MS = 10 * 60_000L
        const val HOUR_MS = 3_600_000L
        private const val MAX_KMH = 300.0
        private const val MAX_KMH_PER_S = 30.0            // harder than any car accelerates or brakes for long: a reading error
        private const val GAP_MS = 5_000L
        private const val AGREE_KMH = 5.0
        private const val MS_PER_S = 1_000.0
    }
}

/** What the two reminders say; in Hinglish what to do comes first, as in [AlertWords]. */
object DriveWords {
    private val EN = listOf("", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten")
    private val HI = listOf("", "ek", "do", "teen", "chaar", "paanch", "chhe", "saat", "aath", "nau", "das")

    /** [limit] as the driver's unit says it ("100"). */
    fun over(limit: String, lang: Lang) = if (lang == Lang.En) "You're over $limit." else "Speed kam kijiye, aap $limit se upar hain."

    fun rest(h: Int, lang: Lang) =
        if (lang == Lang.En) "${EN.getOrNull(h) ?: h} ${if (h == 1) "hour" else "hours"} of driving. A chai stop would do you good."
        else "Thoda ruk kar chai pee lijiye, ${HI.getOrNull(h) ?: h} ${if (h == 1) "ghanta ho gaya" else "ghante ho gaye"} gaadi chalate hue."
}
