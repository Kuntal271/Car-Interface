package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** One point of a trip's speed / boost history, every [TripRecord.STEP_SEC] seconds. */
data class TripPoint(val speedKmh: Double, val boostBar: Double?, val rpm: Int? = null)

enum class TripEventKind { PeakBoost, TopSpeed, LongestStop }
data class TripEvent(val kind: TripEventKind, val text: String, val atSec: Int)

data class TripRecord(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val distanceKm: Double,
    val avgKmh: Double,
    val topKmh: Double,
    val maxBoostBar: Double?,
    val fuelL: Double?,                       // estimated: there is no fuel-rate PID
    val points: List<TripPoint>,
    val events: List<TripEvent>,
    val demo: Boolean = false,
    /** What the drive score is worked out from; null for trips saved before scores existed. */
    val habits: DriveHabits? = null,
    /** The saved places it began and ended at ("Home to Work", data/TripPlaces.kt); null when neither was seen. */
    val ends: TripEnds? = null,
    /** The look ([ThemeId.id]) it was driven in, for its emblem in the history (night C48); null for older trips. Unknown: shown as none. */
    val look: String? = null,
) {
    val durationSec: Int get() = ((endMs - startMs) / 1000).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()      // a damaged span wrapped Int
    val avgLPer100: Double? get() = if (fuelL != null && distanceKm > 0.5) fuelL / distanceKm * 100.0 else null
    companion object { const val STEP_SEC = 5 }
}

interface TripStore {
    fun all(): List<TripRecord>                // newest first
    fun add(t: TripRecord)
    fun delete(id: Long)
    /** [t] so far, still being driven: in the list at once, in the file with the next [add] or [delete]. */
    fun note(t: TripRecord) = add(t)
}

/** Trip titles and durations as the design writes them: "Today · 18:12", "Thu 29 Oct · 19:30", "1 h 08" (or "8 min" under an hour). */
object TripFmt {
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
    fun at(ms: Long, zone: ZoneId): LocalDateTime = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
    /** Times follow the clock chosen in Settings ([f]): they used to be 24-hour whatever was picked. */
    fun title(startMs: Long, nowMs: Long, zone: ZoneId, f: ClockFormat = ClockFormat.H24): String {
        val s = at(startMs, zone); val n = at(nowMs, zone)
        val day = if (s.toLocalDate() == n.toLocalDate()) "Today" else DAY.format(s)
        return "$day \u00B7 ${named(s.hour, s.minute, f)}"
    }
    fun range(startMs: Long, endMs: Long, zone: ZoneId, f: ClockFormat = ClockFormat.H24): String {
        val s = at(startMs, zone); val e = at(endMs, zone)
        return "${Fmt.clock(s.hour, s.minute, f)} \u2013 ${named(e.hour, e.minute, f)}"
    }
    /** A trip's own time in its title: on the 12-hour clock with AM / PM, since "6:12" alone could be either end of the day. */
    private fun named(h: Int, m: Int, f: ClockFormat): String =
        Fmt.clock(h, m, f) + if (f == ClockFormat.H12) (if (h < NOON) " AM" else " PM") else ""
    private const val NOON = 12

    /** "8 min" under an hour, "1 h 08" from an hour up. */
    fun duration(sec: Int): String =
        if (sec < 3600) "${sec / 60} min" else "${sec / 3600} h ${((sec % 3600) / 60).toString().padStart(2, '0')}"
    fun sub(t: TripRecord, u: SpeedUnit): String = "${duration(t.durationSec)} \u00B7 avg ${Fmt.speed(t.avgKmh, u)} ${Units.label(u)}"
    fun clockAt(t: TripRecord, offsetSec: Int, zone: ZoneId, f: ClockFormat = ClockFormat.H24): String {
        val e = at(t.startMs + offsetSec * 1000L, zone); return Fmt.clock(e.hour, e.minute, f)
    }
    /** The event line as the design words it; the rpm comes from the trip's own series when it has one. */
    fun eventText(t: TripRecord, e: TripEvent, boostLabel: (Double) -> String, speed: (Double) -> String): String = when (e.kind) {
        TripEventKind.PeakBoost -> t.points.getOrNull(e.atSec / TripRecord.STEP_SEC)?.rpm?.let { "Peak boost at ${Fmt.grouped(it)} rpm" } ?: t.maxBoostBar?.let { "Peak boost ${boostLabel(it)}" } ?: e.text
        TripEventKind.TopSpeed -> "Top speed ${speed(t.topKmh)}"
        TripEventKind.LongestStop -> e.text
    }
    fun isWeek(t: TripRecord, nowMs: Long, zone: ZoneId): Boolean = within(t.startMs, nowMs, zone, WEEK_DAYS)
    /** [ms] falls on one of the last [days] calendar days, today included (as Week always counted: a later date counts too). */
    fun within(ms: Long, nowMs: Long, zone: ZoneId, days: Long): Boolean =
        at(ms, zone).toLocalDate().isAfter(at(nowMs, zone).toLocalDate().minusDays(days))
    const val WEEK_DAYS = 7L
    const val MONTH_DAYS = 30L                 // Trips' Month tab: the last 30 days, today included
}

/** A readable history for demos: six trips built from a seed, newest first. */
class MockTripStore(private val nowMs: Long, private val zone: ZoneId = ZoneId.systemDefault(), seed: Long = 1L) : TripStore {
    // Built on first use, not at start: the app builds its data on the UI thread while it starts, and only Trips and Standby read this.
    private val trips by lazy { mutableListOf<TripRecord>().apply {
        // (days ago, start hour, start minute, duration min, distance in 0.1 km, avg km/h, top km/h)
        val rows = listOf(
            intArrayOf(0, 18, 12, 68, 428, 38, 131), intArrayOf(0, 9, 5, 41, 196, 29, 96), intArrayOf(1, 19, 30, 82, 601, 44, 118),
            intArrayOf(1, 8, 50, 38, 172, 27, 88), intArrayOf(2, 18, 40, 91, 470, 31, 104), intArrayOf(2, 9, 12, 44, 224, 30, 92),
        )
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        rows.forEachIndexed { n, r ->
            val start = today.minusDays(r[0].toLong()).atTime(r[1], r[2]).atZone(zone).toInstant().toEpochMilli()
            add(synth(n + 1L, start, r[3] * 60, r[4] / 10.0, r[5].toDouble(), r[6].toDouble(), seed + n, PEAKS[n]).copy(look = LOOKS[n % LOOKS.size]))
        }
        forEachIndexed { i, t -> this[i] = t.copy(habits = HABITS[i]) }
        removeAll { it.endMs > nowMs }          // at 08:15 the demo listed today's 09:05 and 18:12 drives: none that hasn't happened yet
    } }

    override fun all(): List<TripRecord> = trips.toList()
    override fun add(t: TripRecord) { trips.add(0, t); StoreChanges.bump() }
    override fun delete(id: Long) { trips.removeAll { it.id == id }; StoreChanges.bump() }

    companion object {
        private val PEAKS = doubleArrayOf(1.04, .92, .98, .85, .90, .88)
        private val LOOKS = listOf("Highway", "Natsu", "Vitrail", "Ukiyo", "Starlite", "NeonRain")
        // hard stops, hard starts, idling and over-120 seconds: mostly good drives, one fair one to show what a tip looks like
        private val HABITS = "2,1,240,180 5,3,360,0 4,3,300,480 1,0,420,0 3,2,720,0 0,0,180,0".split(' ').map { DriveHabits.decode(it) }

        // The shape of the design's example trip (80 points, svg y: 111 = standing, 41 = top speed; boost 84.1 = 0 bar, 56 = +1.04 bar).
        private val TEMPLATE_Y_SPEED = intArrayOf(
            111, 111, 109, 107, 105, 103, 101, 99, 97, 95, 94, 92, 90, 88, 86, 84, 82, 80, 78, 76, 74, 72, 70, 68, 66, 64, 62, 60, 58, 56, 54, 52, 51, 49, 47, 45,
            43, 41, 41, 41, 41, 41, 41, 41, 41, 41, 41, 41, 41, 41, 44, 48, 51, 55, 58, 62, 65, 69, 72, 76, 79, 83, 86, 90, 94, 97, 100, 104, 108, 111, 111, 111,
            111, 111, 111, 111, 111, 111, 111, 111,
        )
        private val TEMPLATE_Y_BOOST = intArrayOf(
            84, 84, 83, 74, 66, 57, 56, 56, 64, 59, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56, 56,
            56, 92, 92, 92, 92, 92, 92, 92, 92, 92, 92, 92, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102, 102,
            102, 101, 101, 101, 101, 101, 101, 101, 101, 101, 101, 101,
        )
        private fun lerp(a: IntArray, f: Double): Double {
            val x = f.coerceIn(0.0, 1.0) * (a.size - 1); val i = x.toInt().coerceAtMost(a.size - 2)
            return a[i] + (a[i + 1] - a[i]) * (x - i)
        }

        /**
         * A plausible speed / boost series for a trip: accelerate, cruise with wiggles, brake to a stop. Deterministic in [seed].
         * The peak boost, top speed and longest stop sit at fixed fractions of the trip (the design's 6, 31 and 59 minutes of 68).
         */
        fun synth(id: Long, startMs: Long, durSec: Int, km: Double, avg: Double, top: Double, seed: Long, peakBar: Double = 1.04): TripRecord {
            val n = max(8, durSec / TripRecord.STEP_SEC)
            val peakI = Math.round(n * 0.088).toInt(); val topI = Math.round(n * 0.456).toInt(); val stopI = Math.round(n * 0.868).toInt()
            val pts = List(n) { i ->
                val f = i / (n - 1.0)
                val v0 = lerp(TEMPLATE_Y_SPEED, f)
                var v = top * ((111.0 - v0) / 70.0).coerceIn(0.0, 1.0)
                if (seed != 1L && v > 5) v = (v + 2.5 * Math.sin(i * 0.9 + seed)).coerceIn(0.0, top)
                if (i == topI) v = top else if (v > top - .5) v = top - .5
                var boost = (84.1 - lerp(TEMPLATE_Y_BOOST, f)) / 27.0
                if (boost > 0) boost *= peakBar / 1.04
                var rpm = if (v < 5) 0 else 1_500 + (v * 22).toInt()
                if (i == peakI) { boost = peakBar; rpm = 4_800 } else if (boost > peakBar - .005) boost = peakBar - .005
                TripPoint(((v * 10).roundToInt() / 10.0), ((boost * 100).roundToInt() / 100.0), rpm)
            }
            val events = listOf(
                TripEvent(TripEventKind.PeakBoost, "Peak boost", peakI * TripRecord.STEP_SEC),
                TripEvent(TripEventKind.TopSpeed, "Top speed ${top.roundToInt()} km/h", topI * TripRecord.STEP_SEC),
                TripEvent(TripEventKind.LongestStop, "Longest stop \u00B7 9 min", stopI * TripRecord.STEP_SEC),
            )
            return TripRecord(id, startMs, startMs + durSec * 1000L, km, avg, top, pts.maxOfOrNull { it.boostBar ?: -9.0 }, km * 0.068, pts, events, demo = true)
        }
    }
}

/**
 * Trips on disk: one tab-separated line per trip in [file] (no JSON library needed, so it runs in JVM tests). Corrupt lines are
 * skipped, never fatal. Only trips from a real vehicle connection are meant to land here; the recorder never feeds it simulated data.
 */
class FileTripStore(
    private val file: File,
    private val maxTrips: Int = MAX_TRIPS,
    /** Where the file is written. Callers on the UI thread pass a background executor; tests run it inline. */
    private val writer: java.util.concurrent.Executor = java.util.concurrent.Executor { it.run() },
) : TripStore {
    // The history is parsed once and then served from memory: a full history is about 1 MB and 70k objects, too much to parse on
    // the UI thread at every visit to Trips or Standby (PERF-16). add/delete update the list under the lock and hand the file
    // write to [writer], which writes whole snapshots in order, so a trip saved while one is deleted is never lost.
    private val lock = Any()
    private var cache: List<TripRecord>? = null

    override fun all(): List<TripRecord> = synchronized(lock) { cache ?: load().also { cache = it } }

    // One trip per id, the first line winning: the same line twice in the file (a copy brought in twice, a write repeated) was two
    // trips with one id, and deleting one deleted both.
    private fun load(): List<TripRecord> = TextFiles.lines(file).mapNotNull { decode(it) }.distinctBy { it.id }.sortedByDescending { it.startMs }

    // A full history drops its oldest trip, never the one just saved (a drive that ended while the clock read 1970 sorts last).
    // Past the newest [CHART_TRIPS] a trip keeps its record and loses its chart (night C9, C26): the kilometres since a service and
    // a month's totals need every trip, the chart only the recent ones.
    override fun add(t: TripRecord) = change { list -> merged(t, list) }

    private fun merged(t: TripRecord, list: List<TripRecord>): List<TripRecord> =
        TripCharts.thin(StoreRules.trim((listOf(t) + list.filter { it.id != t.id }).sortedByDescending { it.startMs }, maxTrips) { it.id == t.id }, t.id)

    override fun note(t: TripRecord) { edit { list -> merged(t, list) } }

    override fun delete(id: Long) = change { list -> list.filter { it.id != id } }

    /**
     * The trips of a copy brought in ([CopyMerge.trips]: never one of this history's own pushed out), in one write: added one at a time,
     * each trip wrote and synced the whole file again. Returns how many are new here.
     */
    fun addAll(incoming: List<TripRecord>): Int {
        var added = 0
        change { list ->
            val new = CopyMerge.trips(list, incoming, maxTrips).also { added = it.size }
            if (new.isEmpty()) list else TripCharts.thin((list + new).sortedByDescending { it.startMs })
        }
        return added
    }

    /** An edit that gives its list back as it was changes nothing: no write, nobody told. */
    private fun change(by: (List<TripRecord>) -> List<TripRecord>) {
        val next = edit(by) ?: return
        writer.execute { write(next) }
    }

    private fun edit(by: (List<TripRecord>) -> List<TripRecord>): List<TripRecord>? {
        val next = synchronized(lock) {
            val was = all()
            by(was).takeIf { it !== was }?.also { cache = it } ?: return null
        }
        StoreChanges.bump()
        return next
    }

    private fun write(list: List<TripRecord>) = synchronized(file) { TextFiles.write(file, list.joinToString("") { encode(it) + "\n" }) }

    companion object {
        /** The history keeps this many trips; a full one drops its oldest ([StoreRules.trim]). Years of driving, under 1 MB thinned. */
        const val MAX_TRIPS = 5_000
        /** The newest this many keep their speed chart and events ([TripCharts]). */
        const val CHART_TRIPS = TripCharts.KEPT
        private const val HABITS_FIELD = 10          // added later: older lines have ten fields and no score
        private const val ENDS_FIELD = 11            // added later still: older lines have no saved places
        private const val LOOK_FIELD = 12            // and the look: written only when known, after the places ("-" with none)
        private fun d(v: Double?) = v?.toString() ?: "-"
        private fun clean(s: String) = s.replace('\t', ' ').replace(';', ' ').replace(',', ' ').replace('\n', ' ')
        fun encode(t: TripRecord): String = listOf(
            t.id, t.startMs, t.endMs, t.distanceKm, t.avgKmh, t.topKmh, d(t.maxBoostBar), d(t.fuelL),
            t.points.joinToString(";") { "${it.speedKmh},${d(it.boostBar)},${it.rpm ?: "-"}" },
            t.events.joinToString(";") { "${it.kind.name},${it.atSec},${clean(it.text)}" },
            t.habits?.encode() ?: "-",
        ).let { cells -> if (t.ends == null && t.look == null) cells else cells + (t.ends?.encode() ?: "-") }
            .let { cells -> t.look?.let { cells + lookCell(it) } ?: cells }.joinToString("\t")

        /** A look's name as one cell: no separator of the line, nothing empty. */
        private fun lookCell(id: String) = clean(id).trim().ifEmpty { "-" }

        /** "NaN" and "-5.0" parse as doubles and showed as "NaN km" or a negative average; an end before the start, a negative time. */
        private fun sane(t: TripRecord) = t.endMs >= t.startMs && listOf(t.distanceKm, t.avgKmh, t.topKmh).all { it.isFinite() && it >= 0 }

        fun decode(line: String): TripRecord? = parse(line)?.takeIf(::sane)

        /** One event; one this build does not know (written by a newer one) or a damaged one is dropped, not the whole trip with it. */
        private fun event(e: String): TripEvent? {
            val q = e.split(',', limit = 3)
            val kind = TripEventKind.entries.firstOrNull { it.name == q[0] } ?: return null
            val at = q.getOrNull(1)?.toIntOrNull() ?: return null
            return TripEvent(kind, q.getOrNull(2).orEmpty(), at)
        }

        /** One chart point; a damaged speed ("NaN", "-3") drops the point (it drew the chart's line off the card), a damaged boost is a gap. */
        private fun point(p: String): TripPoint? {
            val q = p.split(',')
            val v = q[0].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return null
            return TripPoint(v, q.getOrNull(1)?.toDoubleOrNull()?.takeIf { it.isFinite() }, q.getOrNull(2)?.toIntOrNull()?.takeIf { it >= 0 })
        }

        private fun parse(line: String): TripRecord? = try {
            val f = TextFiles.cells(line)
            if (f.size < 10) null else TripRecord(
                id = f[0].toLong(), startMs = f[1].toLong(), endMs = f[2].toLong(), distanceKm = f[3].toDouble(), avgKmh = f[4].toDouble(), topKmh = f[5].toDouble(),
                maxBoostBar = f[6].toDoubleOrNull()?.takeIf { it.isFinite() }, fuelL = f[7].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 },
                points = f[8].split(';').filter { it.isNotEmpty() }.mapNotNull(::point),
                events = f[9].split(';').filter { it.isNotEmpty() }.mapNotNull(::event),
                demo = false,
                habits = DriveHabits.decode(f.getOrNull(HABITS_FIELD)),
                ends = TripEnds.decode(f.getOrNull(ENDS_FIELD)),
                look = f.getOrNull(LOOK_FIELD)?.trim()?.takeIf { it.isNotEmpty() && it != "-" },
            )
        } catch (_: Exception) { null }
    }
}

/** The charts of a long history (night C9, C26): the newest [KEPT] trips keep speed points and events; older ones the record alone. */
object TripCharts {
    const val KEPT = 200

    /** [sorted] (newest first) with the charts of all but the newest [KEPT] dropped; never that of [keepId] (just saved). */
    fun thin(sorted: List<TripRecord>, keepId: Long? = null): List<TripRecord> = sorted.mapIndexed { i, t ->
        val bare = t.points.isEmpty() && t.events.isEmpty()
        if (i < KEPT || t.id == keepId || bare) t else t.copy(points = emptyList(), events = emptyList())
    }

    /** A trip whose chart was dropped for age ([thin]): long enough to have had one. */
    fun dropped(t: TripRecord): Boolean = t.points.isEmpty() && t.distanceKm >= TripRecorder.MIN_KM
}

/** Real trips plus, when demo data is on, the mock history (marked demo). Newest first. */
class CompositeTripStore(private val real: TripStore, private val demo: TripStore?) : TripStore {
    override fun all(): List<TripRecord> = (real.all() + (demo?.all() ?: emptyList())).sortedByDescending { it.startMs }
    override fun add(t: TripRecord) = real.add(t)
    override fun delete(id: Long) { real.delete(id); demo?.delete(id) }
}

/**
 * When a trip began, by the wall clock. A unit can start with its clock wrong (1970, or the day its software was built) and have it
 * set minutes into the drive: the trip kept the wrong date for good, was missing from the totals and cleared the parked spot. So a
 * clock that jumps forward is taken for the start too; one that falls back never spoils a good date. [bootNow] counts the unit's
 * sleep, which the samples' clock does not: a night asleep with a trip open is no jump.
 */
class TripClock(private val wallNow: () -> Long, private val bootNow: (() -> Long)?) {
    var wallMs = 0L
        private set
    private var bootMs = 0L

    /** What the trip's dates are ahead of the time since the unit started: not the clock's own lead once that was put right by minutes. */
    val aheadMs: Long get() = wallMs - bootMs

    /** The trip begins with the sample at [t]. */
    fun start(t: Long) { wallMs = wallNow(); bootMs = bootNow?.invoke() ?: t }

    fun check(t: Long) {
        val now = wallNow() - ((bootNow?.invoke() ?: t) - bootMs)
        if (now - wallMs > JUMP_MS) wallMs = now
    }

    private companion object { const val JUMP_MS = 3_600_000L }
}

/**
 * Turns the live speed samples of a real connection into [TripRecord]s: a trip starts when the car moves, ends after
 * [STOP_END_SEC] of standstill, and is dropped if shorter than [MIN_KM]. The caller must not feed it simulated samples.
 *
 * Samples are stamped on the monotonic clock (time since boot), but a [TripRecord] is dated on the wall clock: the trip's start is
 * [wallNow] when it began, and its end that plus the monotonic span. Using the sample stamps as dates saved every real trip in 1970.
 */
class TripRecorder(
    private val wallNow: () -> Long = { System.currentTimeMillis() },
    private val nextId: () -> Long = { System.currentTimeMillis() },
    /** No readings for this long: the adapter was gone and the trip closes. Longer for the GPS, which is only in a tunnel. */
    private val awayMs: Long = AWAY_MS,
    /**
     * A trip that never went faster than this is no drive: with the GPS as the source (Lite) a walk of 300 m after parking was a
     * trip, in the list and as the parked spot (night C14, S16). 0 with an adapter, whose speed is the car's own.
     */
    private val minTopKmh: Double = 0.0,
    /** Milliseconds since the unit started, its sleep included ([TripClock]); null: the samples' own times. */
    bootNow: (() -> Long)? = null,
) {
    companion object {
        /** As long as the hub waits for an adapter that went quiet with the car moving ([VehicleHub.BLIP_MS]): the drive goes on. */
        const val AWAY_MS = 2 * 60_000L
        const val STOP_END_SEC = 180; const val MIN_KM = 0.3; const val MOVE_KMH = 3.0; private const val MAX_KMH = 400.0
        private const val MAX_KMH_PER_SEC = 60.0      // as TripTracker: about 1.7 g
        private const val MAX_GAP_MS = 5_000L
        const val CHECKPOINT_MS = 5 * 60_000L
    }

    private val began = TripClock(wallNow, bootNow)

    /** Added to a time since the unit started: that moment on the clock of the trip open now, or the last one ([TripFixes.take]). */
    val aheadMs: Long get() = began.aheadMs

    private var startMs = 0L
    private var lastMs = 0L
    private var lastKmh = 0.0
    private var km = 0.0
    private var top = 0.0
    private var maxBoost: Double? = null
    private var stopSec = 0.0
    private var longestStop = 0.0
    private var active = false
    private var tripId = 0L
    private var savedAt = 0L
    private var nextPointMs = 0L
    private val points = ArrayList<TripPoint>()
    private var peakAt = 0
    private var topAt = 0
    private var stopAt = 0
    private var longestAt = 0
    private var unchecked = false             // lastKmh is a reading nothing has been checked against yet
    private val habits = HabitCounter()
    private val fuel = TripFuel()

    /** Returns a finished trip when this sample closes one. */
    fun accept(s: VehicleSample): TripRecord? {
        val v = speedOf(s) ?: return null
        val t = s.tsMs
        if (!active) {
            if (v < MOVE_KMH) return null
            reset(); active = true; startMs = t; lastMs = t; lastKmh = v; nextPointMs = t; began.start(t); unchecked = true
            tripId = nextId(); savedAt = t
        }
        began.check(t)
        val dt = (t - lastMs).coerceAtLeast(0)
        if (dt > awayMs) { val r = finish(lastMs); active = false; return r }          // adapter was gone: close what we have
        // Some seconds without readings: nothing to integrate across, and this reading has nothing to be checked against yet.
        if (dt > MAX_GAP_MS) { unchecked = true; lastMs = t; lastKmh = v; return null }
        // One damaged speed byte (a 240 between two 60s) is no car's acceleration: Trip A drops it, so the saved trip must too, or
        // its top speed, hard-start count and distance disagree with what the driver saw. If the earlier reading was never checked
        // (the first of the trip, or after a gap) it is the suspect, and this one becomes the reference: the same rule as Trip A.
        if (glitch(dt, v)) {
            if (unchecked) { lastMs = t; lastKmh = v }
            return null
        }
        if (dt > 0) unchecked = false
        habits.accept(t, v, dt, s.rpm?.takeIf { it.isFinite() })
        km += (v + lastKmh) / 2.0 * dt / 3_600_000.0
        fuel.accept(s, dt)
        stop(v, dt, t)
        // A speed counts for the top once a reading after it passes the rate check: a lone first reading cannot be it.
        if (dt > 0 && maxOf(v, lastKmh) > top) { top = maxOf(v, lastKmh); topAt = ((t - startMs) / 1000).toInt() }
        s.boostKpa?.let { peak(it / 100.0, t) }
        if (t >= nextPointMs) { points.add(point(v, s)); nextPointMs += TripRecord.STEP_SEC * 1000L }
        lastMs = t; lastKmh = v
        if (stopSec >= STOP_END_SEC) { val r = finish(t - (stopSec * 1000).toLong()); active = false; return r }
        return null
    }

    private fun point(v: Double, s: VehicleSample) =
        TripPoint(
            Math.round(v * 10) / 10.0, s.boostKpa?.takeIf { it.isFinite() }?.let { Math.round(it) / 100.0 }, s.rpm?.takeIf { it.isFinite() }?.roundToInt(),
        )

    /** Standstill bookkeeping. A stop counts towards the longest once the car moves off again, so the parking that ends a trip is not one. */
    private fun stop(v: Double, dt: Long, t: Long) {
        if (v < MOVE_KMH) {
            if (stopSec == 0.0) stopAt = ((t - dt - startMs) / 1000).toInt()
            stopSec += dt / 1000.0
            return
        }
        if (stopSec > longestStop) { longestStop = stopSec; longestAt = stopAt }
        stopSec = 0.0
    }

    private fun peak(bar: Double, t: Long) {
        if (bar.isFinite() && maxBoost.let { m -> m == null || bar > m }) { maxBoost = bar; peakAt = ((t - startMs) / 1000).toInt() }
    }

    private fun glitch(dt: Long, v: Double) = dt in 1..MAX_GAP_MS && Math.abs(v - lastKmh) * 1000.0 / dt > MAX_KMH_PER_SEC

    /** A speed a car can have, else null: a NaN started a trip of NaN km that was then saved. */
    private fun speedOf(s: VehicleSample) = s.speedKmh?.takeIf { it.isFinite() && it in 0.0..MAX_KMH }

    /** Close the trip now (ignition off, app stopping). */
    fun flush(): TripRecord? { if (!active) return null; val r = finish(lastMs); active = false; return r }

    /**
     * The trip so far, every [CHECKPOINT_MS] of driving, under the id the finished trip will have (which then replaces it). The trip
     * lived only in memory until it ended: the app killed mid-drive (memory, an update, a crash) lost every kilometre of it.
     */
    fun checkpoint(): TripRecord? {
        if (!active || lastMs - savedAt < CHECKPOINT_MS) return null
        savedAt = lastMs
        return finish(lastMs)
    }

    /** A trip is being recorded (the car has moved since the last one ended). */
    val open: Boolean get() = active

    /** The trip so far, as it would be saved if it ended now, without ending it; null when none is open or it is still too short. */
    val soFar: TripRecord? get() = if (active) finish(lastMs) else null

    private fun finish(endMs: Long): TripRecord? {
        if (km < MIN_KM || top <= minTopKmh) return null
        val durH = max(1L, endMs - startMs) / 3_600_000.0
        val ev = buildList {
            if (maxBoost != null) add(TripEvent(TripEventKind.PeakBoost, "Peak boost", peakAt))
            add(TripEvent(TripEventKind.TopSpeed, "Top speed ${top.roundToInt()} km/h", topAt))
            if (longestStop >= 60) add(TripEvent(TripEventKind.LongestStop, "Longest stop \u00B7 ${(longestStop / 60).roundToInt()} min", longestAt))
        }
        return TripRecord(
            tripId, began.wallMs, began.wallMs + (endMs - startMs).coerceAtLeast(0), km, km / durH, top, maxBoost, fuel.litres(), points.toList(), ev,
            habits = habits.habits(),
        )
    }

    private fun reset() {
        km = 0.0; top = 0.0; maxBoost = null; stopSec = 0.0; longestStop = 0.0; points.clear(); peakAt = 0; topAt = 0; habits.reset(); fuel.reset()
        stopAt = 0; longestAt = 0
    }
}

/**
 * The litres a trip used, by the speed-density estimate ([FuelEstimate.litresPerHour]) the Cruise face uses live, summed over the
 * readings (night C11: every real trip showed a dash). An engine at rest (under 300 rpm) uses none; a figure only when at least
 * [COVER] of the trip's time had the readings for it, so a car without manifold pressure or intake temperature shows none.
 */
class TripFuel {
    private var litres = 0.0
    private var coveredMs = 0L
    private var timedMs = 0L

    fun accept(s: VehicleSample, dt: Long) {
        if (dt <= 0) return
        timedMs += dt
        val lph = FuelEstimate.litresPerHour(s.rpm, s.mapKpa, s.intakeC)?.takeIf { it.isFinite() }
        if (lph != null) { litres += lph * dt / MS_PER_H; coveredMs += dt }
        else if (s.rpm?.let { it.isFinite() && it < RESTING_RPM } == true) coveredMs += dt
    }

    fun litres(): Double? = litres.takeIf { timedMs > 0 && coveredMs >= COVER * timedMs }

    fun reset() { litres = 0.0; coveredMs = 0L; timedMs = 0L }

    private companion object {
        const val COVER = 0.9
        const val RESTING_RPM = 300.0
        const val MS_PER_H = 3_600_000.0
    }
}

/** CSV for "Export": one row per trip, then nothing fancy. Units are fixed (km, km/h, bar) so the file means the same everywhere. */
object TripCsv {
    /**
     * Times carry their UTC offset and always the same shape ("2026-10-25T01:30:00+02:00"): LocalDateTime.toString() dropped the
     * seconds when they were zero and added milliseconds when not, and without an offset the repeated hour of a DST change was ambiguous.
     */
    private val STAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX", Locale.US)
    private fun stamp(ms: Long, zone: ZoneId) = STAMP.format(Instant.ofEpochMilli(ms).atZone(zone))
    /** A damaged stored trip (NaN, Infinity) is an empty cell, never "NaN" or "-Infinity" (which a spreadsheet reads as a formula). */
    private fun num(v: Double?, d: Int) = v?.takeIf { it.isFinite() }?.let { Fmt.dec(it, d) }.orEmpty()

    fun build(trips: List<TripRecord>, zone: ZoneId): String = buildString {
        append("start,end,distance_km,avg_kmh,top_kmh,max_boost_bar,fuel_l_est,demo,route\n")
        for (t in trips) append(listOf(
            stamp(t.startMs, zone), stamp(t.endMs, zone), num(t.distanceKm, 2), num(t.avgKmh, 1), num(t.topKmh, 1),
            num(t.maxBoostBar, 2), num(t.fuelL, 2), t.demo.toString(), t.ends?.label().orEmpty(),
        ).joinToString(",")).append('\n')
    }
}

/**
 * The trips waiting for the system "save as" dialog, kept as ids: a Bundle-safe LongArray that rememberSaveable keeps across rotation,
 * configuration changes and process death (the trips themselves are re-read from the store when the dialog answers).
 */
object TripSelection {
    fun ids(trips: List<TripRecord>): LongArray = trips.map { it.id }.distinct().toLongArray()

    /** The trips of [ids] still in [store], in the order of [ids]; ids of trips deleted meanwhile are skipped. */
    fun resolve(ids: LongArray, store: TripStore): List<TripRecord> {
        if (ids.isEmpty()) return emptyList()
        val byId = store.all().associateBy { it.id }
        return ids.distinct().mapNotNull { byId[it] }
    }
}
