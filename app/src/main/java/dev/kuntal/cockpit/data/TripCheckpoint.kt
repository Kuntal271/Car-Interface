package dev.kuntal.cockpit.data

import java.io.File
import kotlin.math.max

/**
 * What survives the process being killed mid-drive (ADR-0008 part 4): Trip A's counters for the adapter [sourceKey], and the trip
 * being recorded ([open]: as a record closed at its last checkpoint, under the id the finished trip will have). Written every
 * [VehicleHub.CHECKPOINT_MS] of driving and at once when a trip ends or the engine goes off; read once when the process starts.
 * [savedWallMs]: the wall clock when it was written, to tell a restart within minutes (the same drive goes on) from the next
 * morning (the trip is over).
 */
data class TripCheckpoint(
    val savedWallMs: Long,
    val sourceKey: String,
    val tripA: TripState,
    val open: TripRecord?,
    /** The trip that ended a moment before, in case its history write was cut off. */
    val closed: TripRecord? = null,
    /** The driving time (ms) of the [open] drive at which the break reminder was last said (DriveReminders); 0: not said. */
    val breakSaidMs: Long = 0L,
)

/**
 * The checkpoint in one small file: written through a temporary file, synced and renamed (TextFiles.write), so a power cut leaves
 * the old checkpoint or the new one. A file this build cannot read (damaged, or written by a newer schema) is deleted and reported
 * to [onBad], never a crash and never half-applied.
 */
class TripCheckpointStore(
    private val file: File,
    private val onBad: (String) -> Unit = {},
    /** Each write's size in characters: for counting what a long drive writes. */
    private val onWrite: (Int) -> Unit = {},
) {
    fun read(): TripCheckpoint? {
        if (!file.isFile) return null
        val c = decode(TextFiles.lines(file))
        if (c == null) { onBad("trip checkpoint ${file.name} unreadable or of another version: deleted"); clear() }
        return c
    }

    fun write(c: TripCheckpoint): Boolean = encode(c).let { text -> onWrite(text.length); TextFiles.write(file, text) }

    fun clear() { file.delete() }

    companion object {
        const val VERSION = 1
        private const val MAGIC = "cockpit-trip-checkpoint"

        fun encode(c: TripCheckpoint): String = buildString {
            append(MAGIC).append('\t').append(VERSION).append('\n')
            append("saved\t").append(c.savedWallMs).append('\n')
            append("source\t").append(c.sourceKey.replace('\t', ' ').replace('\n', ' ')).append('\n')
            val a = c.tripA
            val tripA = listOf(a.distanceKm, a.topKmh, a.zeroTo100Best ?: "-", a.peakBoostKpa ?: "-", a.elapsedSec)
            append("tripA\t").append(tripA.joinToString("\t")).append('\n')
            c.open?.let { append("open\t").append(FileTripStore.encode(it)).append('\n') }
            c.closed?.let { append("closed\t").append(FileTripStore.encode(it)).append('\n') }
            if (c.breakSaidMs > 0) append("break\t").append(c.breakSaidMs).append('\n')        // optional: older files have none
        }

        /** Null for anything but a whole checkpoint of this version: a half-written or damaged file is never half-applied. */
        fun decode(lines: List<String>): TripCheckpoint? = try {
            val rows = lines.filter { it.isNotBlank() }
            require(rows.firstOrNull() == "$MAGIC\t$VERSION")
            fun row(key: String) = rows.firstOrNull { it.startsWith("$key\t") }?.substringAfter('\t')
            val saved = requireNotNull(row("saved")?.toLongOrNull())
            val source = requireNotNull(row("source"))
            val tripA = tripState(requireNotNull(row("tripA")).split('\t'))
            val open = row("open")?.let { requireNotNull(FileTripStore.decode(it)) }
            val closed = row("closed")?.let { requireNotNull(FileTripStore.decode(it)) }
            val breakSaid = row("break")?.let { requireNotNull(it.toLongOrNull()?.takeIf { ms -> ms >= 0 }) } ?: 0L
            TripCheckpoint(saved, source, tripA, open, closed, breakSaid)
        } catch (_: IllegalArgumentException) { null }

        private const val TRIP_A_FIELDS = 5

        /** Trip A's figures; anything damaged (NaN, negative, missing) throws, and the whole checkpoint is dropped. */
        private fun tripState(a: List<String>): TripState {
            require(a.size == TRIP_A_FIELDS)
            val f = ArrayDeque(a)                     // distance, top speed, 0-100, peak boost, seconds: in the order written
            val km = requireNotNull(f.removeFirst().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 })
            val top = requireNotNull(f.removeFirst().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 })
            val best = f.removeFirst().takeIf { it != "-" }?.let { requireNotNull(it.toDoubleOrNull()?.takeIf { v -> v.isFinite() && v > 0 }) }
            val boost = f.removeFirst().takeIf { it != "-" }?.let { requireNotNull(it.toDoubleOrNull()?.takeIf { v -> v.isFinite() }) }
            val sec = requireNotNull(f.removeFirst().toLongOrNull()?.takeIf { it >= 0 })
            return TripState(km, if (sec > 0) km / (sec / SEC_PER_H) else 0.0, top, best, boost, sec)
        }

        private const val SEC_PER_H = 3_600.0
    }
}

/** Two parts of one drive, cut by the app being killed: one trip, under the first part's id. */
object TripJoin {
    fun join(a: TripRecord, b: TripRecord): TripRecord {
        val km = a.distanceKm + b.distanceKm
        // Driving time only: the minutes the app was gone are not known, and counting them as standing still lowered the average.
        val drivingMs = max(1L, (a.endMs - a.startMs).coerceAtLeast(0) + (b.endMs - b.startMs).coerceAtLeast(0))
        val offset = ((a.endMs - a.startMs).coerceAtLeast(0) / MS_PER_S).toInt()       // b's events on the joined chart (a's points, then b's)
        val top = maxOf(a.topKmh, b.topKmh)
        val boost = listOfNotNull(a.maxBoostBar, b.maxBoostBar).maxOrNull()
        val events = TripEventKind.entries.mapNotNull { kind -> event(kind, a, b, offset) }
        val fuel = if (a.fuelL != null && b.fuelL != null) a.fuelL + b.fuelL else null      // half a figure is no figure
        val habits = listOfNotNull(a.habits, b.habits).takeIf { it.isNotEmpty() }?.reduce(::plus)
        return TripRecord(
            a.id, a.startMs, maxOf(a.endMs, b.endMs), km, km / (drivingMs / MS_PER_H), top, boost, fuel, a.points + b.points, events,
            demo = false, habits = habits,
            ends = TripEnds(a.ends?.from, b.ends?.to).takeUnless { it.none },     // where the first part began, the last one ended
            look = b.look ?: a.look,
        )
    }

    /** The joined trip's event of [kind]: its top speed and peak boost are the higher part's, its longest stop the first part's. */
    private fun event(kind: TripEventKind, a: TripRecord, b: TripRecord, offset: Int): TripEvent? {
        val ea = a.events.firstOrNull { it.kind == kind }
        val eb = b.events.firstOrNull { it.kind == kind }?.let { it.copy(atSec = it.atSec + offset) }
        val bWins = when (kind) {
            TripEventKind.TopSpeed -> b.topKmh > a.topKmh
            TripEventKind.PeakBoost -> (b.maxBoostBar ?: Double.NEGATIVE_INFINITY) > (a.maxBoostBar ?: Double.NEGATIVE_INFINITY)
            TripEventKind.LongestStop -> false
        }
        return if (bWins) eb ?: ea else ea ?: eb
    }

    private fun plus(x: DriveHabits, y: DriveHabits) =
        DriveHabits(x.hardBrakes + y.hardBrakes, x.hardStarts + y.hardStarts, x.idleSec + y.idleSec, x.fastSec + y.fastSec, x.rpm && y.rpm)

    private const val MS_PER_S = 1_000L
    private const val MS_PER_H = 3_600_000.0
}
