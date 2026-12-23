package dev.kuntal.cockpit.data

import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * A guided drive that finished on Cockpit's own map, as the learning sees it. [routerS]: what the router said the drive would take
 * (for an empty road); [drivenS]: what it really took, start to arrival; [stoppedS]: time standing still on the way (a stop for tea);
 * [rerouteFarM]: how far from the route the car went before it was routed again (0 when never); [simulated]: the drive came from the
 * simulator, not the road.
 */
data class GuidedDrive(
    val startMs: Long, val routerS: Double, val drivenS: Double, val stoppedS: Double = 0.0, val rerouteFarM: Double = 0.0,
    val simulated: Boolean = false,
)

/** One hour band of a weekday or of the weekend: the traffic in it is alike from one week to the next. */
data class TimeBand(val band: Int, val weekend: Boolean)

/** An arrival time as Cockpit shows it: [seconds] left; [learned] when the driver's own drives stretched the router's figure. */
data class ShownTime(val seconds: Double, val learned: Boolean)

/**
 * Honest arrival times from the driver's own drives, kept on the unit. The router's time is for an empty road; the real one in Bengaluru
 * at 6 pm is longer. From finished guided drives a factor (real time / router time) is learned per hour band, weekdays and weekends
 * apart, and the arrival time is stretched by it. Never live traffic, and the screen says so ("from your drives"). Pure: the clock and
 * the zone come in.
 *
 * - A band says nothing before [MIN_DRIVES] drives in it; then the median (one jam-day must not move it), held to [MIN_FACTOR] ..
 *   [MAX_FACTOR].
 * - A drive does not count when it came from the simulator, stood still for long ([MAX_STOP_S], or [MAX_STOP_SHARE] of it), was routed
 *   again far from its route ([FAR_REROUTE_M]: another road, another trip), or was too short to tell ([MIN_ROUTER_S]).
 */
object DriveTimes {
    const val MIN_DRIVES = 5
    const val MIN_FACTOR = 0.8
    const val MAX_FACTOR = 3.0
    const val MAX_STOP_S = 600.0
    const val MAX_STOP_SHARE = 0.25
    const val FAR_REROUTE_M = 2_000.0
    const val MIN_ROUTER_S = 180.0
    private const val HALF = 2

    /** Hour bands, by the hour of the day the drive starts: night, the morning rush, midday, the evening rush, late evening. */
    private val BANDS = listOf(0..6, 7..10, 11..15, 16..20, 21..23)

    fun band(atMs: Long, zone: ZoneId): TimeBand {
        val t = Instant.ofEpochMilli(atMs).atZone(zone)
        val b = BANDS.indexOfFirst { t.hour in it }.coerceAtLeast(0)
        return TimeBand(b, t.dayOfWeek == DayOfWeek.SATURDAY || t.dayOfWeek == DayOfWeek.SUNDAY)
    }

    fun counts(d: GuidedDrive): Boolean = !d.simulated && d.routerS >= MIN_ROUTER_S && d.drivenS > 0 && d.drivenS.isFinite() &&
        d.stoppedS <= MAX_STOP_S && d.stoppedS <= d.drivenS * MAX_STOP_SHARE && d.rerouteFarM <= FAR_REROUTE_M

    /** The learned factor for a drive starting at [atMs], or null while the band has fewer than [MIN_DRIVES] drives that count. */
    fun factor(drives: List<GuidedDrive>, atMs: Long, zone: ZoneId): Double? {
        val want = band(atMs, zone)
        val ratios = drives.filter { counts(it) && band(it.startMs, zone) == want }.map { it.drivenS / it.routerS }.sorted()
        if (ratios.size < MIN_DRIVES) return null
        val mid = ratios.size / HALF
        val median = if (ratios.size % HALF == 1) ratios[mid] else (ratios[mid - 1] + ratios[mid]) / HALF
        return median.coerceIn(MIN_FACTOR, MAX_FACTOR)
    }

    /** The seam for the map: [routerS] left as the router says, shown as the driver's own drives say it really goes, now. */
    fun shown(routerS: Double, nowMs: Long, zone: ZoneId, drives: List<GuidedDrive>): ShownTime {
        val f = factor(drives, nowMs, zone) ?: return ShownTime(routerS, false)
        return ShownTime(routerS * f, true)
    }

    /** The words that go with a learned time: never "traffic", which this is not. */
    const val WORDS = "from your drives"

}

/** Where the finished guided drives are kept: on the unit only, wiped with the other things Cockpit learned. */
interface DriveTimeLog {
    fun all(): List<GuidedDrive>
    fun add(d: GuidedDrive)
    fun wipe()
}

class MemoryDriveTimeLog : DriveTimeLog {
    private val l = mutableListOf<GuidedDrive>()
    override fun all() = synchronized(l) { l.toList() }
    override fun add(d: GuidedDrive) { synchronized(l) { l += d; while (l.size > MAX_KEPT) l.removeAt(0) } }
    override fun wipe() = synchronized(l) { l.clear() }

    companion object { const val MAX_KEPT = 400 }
}

/**
 * One line per drive (tab-separated numbers); a damaged line is dropped, never trusted. The newest [MemoryDriveTimeLog.MAX_KEPT].
 * The file is read once and written after each drive on [io] (never the main thread: the map asks for the drives every minute), and
 * written whole through a temporary file and a rename ([TextFiles.write]): an engine cut halfway leaves the old file or the new one.
 * Until the first read is done the book reads as empty, which only means the router's time for a moment.
 */
class FileDriveTimeLog(private val file: File, private val io: (() -> Unit) -> Unit = ::onIoThread) : DriveTimeLog {
    private val lock = Any()
    @Volatile private var kept: List<GuidedDrive> = emptyList()
    @Volatile private var read = false

    init { io { load() } }

    override fun all(): List<GuidedDrive> = kept

    override fun add(d: GuidedDrive) {
        synchronized(lock) { kept = (kept + d).takeLast(MemoryDriveTimeLog.MAX_KEPT) }
        io { load(); save() }
    }

    override fun wipe() {
        synchronized(lock) { kept = emptyList(); read = true }
        io { synchronized(lock) { runCatching { file.delete() } } }
    }

    /** The drives on file, once, merged with any added before the read ended (a drive that finished in the first second). */
    private fun load() = synchronized(lock) {
        if (read) return@synchronized
        read = true
        kept = (TextFiles.lines(file).mapNotNull(::decode) + kept).takeLast(MemoryDriveTimeLog.MAX_KEPT)
    }

    private fun save() = synchronized(lock) { TextFiles.write(file, kept.joinToString("\n", postfix = "\n") { encode(it) }) }

    private fun encode(d: GuidedDrive) = listOf(d.startMs, d.routerS, d.drivenS, d.stoppedS, d.rerouteFarM, if (d.simulated) 1 else 0).joinToString("\t")

    private fun decode(line: String): GuidedDrive? {
        val f = TextFiles.cells(line).takeIf { it.size == FIELDS } ?: return null
        val n = f.drop(1).map { it.toDoubleOrNull() ?: Double.NaN }
        val start = f[0].toLongOrNull()
        if (start == null || n.any { !it.isFinite() || it < 0 }) return null
        return GuidedDrive(start, n[ROUTER], n[DRIVEN], n[STOPPED], n[FAR], n[SIM] == 1.0)
    }

    private companion object {
        const val FIELDS = 6
        const val ROUTER = 0; const val DRIVEN = 1; const val STOPPED = 2; const val FAR = 3; const val SIM = 4
        private val IO = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "drive-times-io").apply { isDaemon = true } }
        fun onIoThread(work: () -> Unit) { IO.execute(work) }
    }
}

/**
 * The seam for the map (team maps' OpenNav): where finished guided drives go ([finished]) and are read from. In memory until the app
 * hands it the unit's file ([useFile]); [wipe] forgets every drive (Settings, with the other things Cockpit learned).
 */
object DriveTimeBook {
    @Volatile var log: DriveTimeLog = MemoryDriveTimeLog()
        private set

    /** The unit's file from now on (read on its own thread); [io] runs the file work (tests run it at once). */
    fun useFile(file: File, io: ((() -> Unit) -> Unit)? = null) {
        if (log !is FileDriveTimeLog) log = if (io == null) FileDriveTimeLog(file) else FileDriveTimeLog(file, io)
    }

    /** A guided drive ended on arrival: remembered when it counts ([DriveTimes.counts]); the others are dropped here. */
    fun finished(d: GuidedDrive) { if (DriveTimes.counts(d)) log.add(d) }

    fun wipe() = log.wipe()

    /** Tests: back to an empty book in memory. */
    fun resetForTest() { log = MemoryDriveTimeLog() }
}

/**
 * Times one guided drive for [DriveTimeBook], fed by the map's navigation (the seam team maps adds to OpenNav): [started] when the first
 * route comes back, [fix] with each GPS fix, [rerouted] when a new route is asked for off the old one, [arrived] at the end. Anything
 * else (stopped, a new destination) [forget]s it. Clocks come in: [nowMs] elapsed-realtime, [wallMs] the wall clock for the hour band.
 */
class DriveTiming {
    private var startedMs = -1L
    private var wallStartMs = 0L
    private var routerS = 0.0
    private var stoppedS = 0.0
    private var lastFixMs = -1L
    private var farM = 0.0

    fun started(nowMs: Long, wallMs: Long, routerSeconds: Double) {
        startedMs = nowMs; wallStartMs = wallMs; routerS = routerSeconds; stoppedS = 0.0; lastFixMs = nowMs; farM = 0.0
    }

    /** A fix at [speedMps] (null: unknown, not counted as standing): standing still adds the time since the last fix. */
    fun fix(nowMs: Long, speedMps: Float?) {
        if (startedMs < 0) return
        if (speedMps != null && speedMps < STILL_MPS && lastFixMs >= 0) stoppedS += (nowMs - lastFixMs).coerceAtLeast(0) / MS_PER_S
        lastFixMs = nowMs
    }

    /** Routed again [offM] metres from the route: the farthest one is kept ([DriveTimes.FAR_REROUTE_M] decides). */
    fun rerouted(offM: Double) { if (startedMs >= 0) farM = maxOf(farM, offM) }

    /** The drive as it went, or null when none was being timed; timing stops either way. */
    fun arrived(nowMs: Long, simulated: Boolean): GuidedDrive? {
        if (startedMs < 0) return null
        val d = GuidedDrive(wallStartMs, routerS, (nowMs - startedMs) / MS_PER_S, stoppedS, farM, simulated)
        forget()
        return d
    }

    fun forget() { startedMs = -1L }

    private companion object {
        const val STILL_MPS = 1.0f
        const val MS_PER_S = 1000.0
    }
}
