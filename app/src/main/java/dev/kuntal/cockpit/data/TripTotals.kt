package dev.kuntal.cockpit.data

import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * What a period of driving adds up to, for Trips' Week and Month tabs: the drives, the distance, the time at the wheel, the average
 * drive score (of the drives that have one) and what the fuel bought in the period cost (only fills with a price; null when none had
 * one, so no "₹0" is shown for a week whose fill-ups were logged without a price). [demo] when any of it is demo data.
 */
data class TripTotals(val drives: Int, val km: Double, val seconds: Long, val score: Int?, val rupees: Int?, val demo: Boolean) {
    companion object {
        /**
         * [trips] are the listed trips (their sum is the total, so the total always matches the list); [fills] the whole fuel log,
         * of which the fills on the last [days] days count. A damaged figure (negative, NaN) counts as nothing, never as a minus.
         */
        fun of(trips: List<TripRecord>, fills: List<FuelFill>, nowMs: Long, zone: ZoneId, days: Long): TripTotals {
            val km = trips.sumOf { t -> t.distanceKm.takeIf { it.isFinite() && it > 0 } ?: 0.0 }
            val seconds = trips.sumOf { it.durationSec.toLong() }
            val scores = trips.mapNotNull { DriveScore.of(it)?.total }
            val priced = fills.filter { it.rupees != null && it.rupees > 0 && TripFmt.within(it.atMs, nowMs, zone, days) }
            return TripTotals(
                drives = trips.size, km = km, seconds = seconds,
                score = if (scores.isEmpty()) null else scores.average().roundToInt(),
                rupees = if (priced.isEmpty()) null else priced.sumOf { it.rupees ?: 0 },
                demo = trips.any { it.demo } || priced.any { it.demo },
            )
        }
    }
}
